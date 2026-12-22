package com.example

import com.example.data.ai.ResolvedEndpoint
import com.example.data.network.AuthFailedException
import com.example.data.network.ErrorSanitizer
import com.example.data.network.HttpStatusException
import com.example.data.network.NetworkChangedException
import com.example.data.network.NetworkErrorKind
import com.example.data.network.NetworkManager
import com.example.data.network.NetworkMode
import com.example.data.network.ProviderManager
import com.example.data.network.ProviderProbeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class NetworkManagerUnitTest {

    private fun endpoint(id: Long, name: String, url: String, model: String = "deepseek/deepseek-chat") =
        ResolvedEndpoint(
            providerId = id,
            providerName = name,
            apiUrl = url,
            apiKey = "sk-secret-$id-1234567890",
            model = model,
            topP = 0.9f,
            timeoutSec = 30,
            streaming = true,
            inputPricePer1M = 0.27,
            outputPricePer1M = 1.10
        )

    @Test
    fun errorSanitizer_stripsApiKeysAndBearerTokens() {
        val raw = "Failed auth with Authorization: Bearer sk-live-9876543210 and ?api_key=my_token_value"
        val clean = ErrorSanitizer.sanitize(raw, secretToMask = "sk-live-9876543210")
        assertFalse(clean.contains("sk-live-9876543210"))
        assertFalse(clean.contains("my_token_value"))
        assertTrue(clean.contains("[СКРЫТО]"))
    }

    @Test
    fun classifyError_handlesAllRequiredHttpCodesAndNetworkErrors() {
        assertEquals(NetworkErrorKind.HTTP_AUTH, NetworkManager.classifyError(HttpStatusException(401, "unauth")))
        assertEquals(NetworkErrorKind.HTTP_AUTH, NetworkManager.classifyError(HttpStatusException(403, "forbidden")))
        assertEquals(NetworkErrorKind.TIMEOUT, NetworkManager.classifyError(HttpStatusException(408, "timeout")))
        assertEquals(NetworkErrorKind.HTTP_RATE_LIMIT, NetworkManager.classifyError(HttpStatusException(429, "limit")))
        assertEquals(NetworkErrorKind.HTTP_SERVER, NetworkManager.classifyError(HttpStatusException(500, "err")))
        assertEquals(NetworkErrorKind.HTTP_SERVER, NetworkManager.classifyError(HttpStatusException(502, "gw")))
        assertEquals(NetworkErrorKind.HTTP_SERVER, NetworkManager.classifyError(HttpStatusException(503, "busy")))
        assertEquals(NetworkErrorKind.HTTP_SERVER, NetworkManager.classifyError(HttpStatusException(504, "gw to")))
        assertEquals(NetworkErrorKind.DNS_FAILURE, NetworkManager.classifyError(UnknownHostException("polza.ai")))
        assertEquals(NetworkErrorKind.TLS_ERROR, NetworkManager.classifyError(SSLHandshakeException("cert")))
        assertEquals(NetworkErrorKind.TIMEOUT, NetworkManager.classifyError(SocketTimeoutException("read")))
        assertEquals(NetworkErrorKind.VPN_ROUTING, NetworkManager.classifyError(ConnectException("refused"), isVpnActive = true))
        assertEquals(NetworkErrorKind.NO_INTERNET, NetworkManager.classifyError(ConnectException("refused"), isVpnActive = false))
    }

    @Test
    fun retryPolicy_retriesTransientErrorsAndStopsOnAuth() {
        assertTrue(NetworkManager.isRetryableHttpCode(408))
        assertTrue(NetworkManager.isRetryableHttpCode(429))
        assertTrue(NetworkManager.isRetryableHttpCode(500))
        assertTrue(NetworkManager.isRetryableHttpCode(502))
        assertTrue(NetworkManager.isRetryableHttpCode(503))
        assertTrue(NetworkManager.isRetryableHttpCode(504))
        assertFalse(NetworkManager.isRetryableHttpCode(401))
        assertFalse(NetworkManager.isRetryableHttpCode(403))
        assertFalse(NetworkManager.isRetryableHttpCode(404))

        val b0 = NetworkManager.computeBackoffMs(0, baseDelayMs = 500L, maxDelayMs = 4000L, jitterFraction = 0.0)
        val b1 = NetworkManager.computeBackoffMs(1, baseDelayMs = 500L, maxDelayMs = 4000L, jitterFraction = 0.0)
        val b4 = NetworkManager.computeBackoffMs(4, baseDelayMs = 500L, maxDelayMs = 4000L, jitterFraction = 0.0)
        assertEquals(500L, b0)
        assertEquals(1000L, b1)
        assertEquals(4000L, b4)
    }

    @Test
    fun providerManager_neverSilentlySwitchesOnAuthOrNetworkChange() {
        val pm = ProviderManager()
        assertFalse(pm.shouldSwitchProviderOnError(AuthFailedException(401, "Polza.ai", "Bad key")))
        assertFalse(pm.shouldSwitchProviderOnError(HttpStatusException(403, "Forbidden")))
        assertFalse(pm.shouldSwitchProviderOnError(NetworkChangedException()))
        assertTrue(pm.shouldSwitchProviderOnError(UnknownHostException("polza.ai")))
        assertTrue(pm.shouldSwitchProviderOnError(SocketTimeoutException("timeout")))
        assertTrue(pm.shouldSwitchProviderOnError(HttpStatusException(503, "overloaded")))
        assertTrue(pm.shouldSwitchProviderOnError(HttpStatusException(429, "rate limit")))
    }

    @Test
    fun providerManager_preventsCyclesAndRecoversPrimaryInAutoMode() {
        val pm = ProviderManager()
        val polza = endpoint(1L, "Polza.ai", "https://polza.ai/api/v1/chat/completions")
        val backup = endpoint(2L, "OpenRouter", "https://openrouter.ai/api/v1/chat/completions")
        val custom = endpoint(3L, "Custom", "https://custom.example/v1/chat/completions")

        // Duplicate entries must be deduplicated (cycle protection)
        val initial = pm.buildCandidateChain(
            primary = polza,
            explicitFallback = polza,
            additionalProviders = listOf(backup, polza, backup, custom),
            mode = NetworkMode.AUTO,
            nowMs = 1_000L
        )
        assertEquals(listOf(polza, backup, custom), initial)

        // When Polza fails temporarily, Auto mode puts Backup first during cooldown
        pm.recordFailure(polza, SocketTimeoutException("timeout"), NetworkMode.AUTO, nowMs = 1_000L)
        val duringCooldown = pm.buildCandidateChain(polza, backup, listOf(custom), NetworkMode.AUTO, nowMs = 5_000L)
        assertEquals(backup, duringCooldown.first())
        assertEquals(polza, duringCooldown.last())

        // After cooldown expires, Polza is automatically restored to primary position
        val afterRecovery = pm.buildCandidateChain(polza, backup, listOf(custom), NetworkMode.AUTO, nowMs = 20_000L)
        assertEquals(polza, afterRecovery.first())
    }

    @Test
    fun providerManager_whitelistAndVpnModesBehaveCorrectly() {
        val pm = ProviderManager()
        val polza = endpoint(1L, "Polza.ai", "https://polza.ai/api/v1/chat/completions")
        val backup = endpoint(2L, "Backup", "https://backup.example/v1/chat/completions")

        // Whitelist mode skips unreachable Polza and promotes confirmed-available backup
        pm.recordFailure(polza, UnknownHostException("blocked"), NetworkMode.WHITELIST, nowMs = 1_000L)
        pm.recordSuccess(backup, latencyMs = 120L, nowMs = 1_000L)
        val wlChain = pm.buildCandidateChain(polza, backup, emptyList(), NetworkMode.WHITELIST, nowMs = 5_000L)
        assertEquals(listOf(backup), wlChain)

        // Auth error marks AUTH_ERROR state without putting provider in network cooldown
        pm.recordFailure(polza, AuthFailedException(401, "Polza.ai", "bad key"), NetworkMode.VPN, nowMs = 2_000L)
        val polzaHealth = pm.getHealth(polza.providerId, polza.apiUrl)
        assertEquals(ProviderProbeState.AUTH_ERROR, polzaHealth?.state)
        assertFalse(polzaHealth?.isInCooldown(2_500L) == true)

        // VPN mode keeps all distinct providers available for actual-route probing
        val vpnChain = pm.buildCandidateChain(polza, backup, emptyList(), NetworkMode.VPN, nowMs = 2_500L)
        assertEquals(listOf(polza, backup), vpnChain)
    }

    @Test
    fun networkMode_parsesSafelyWithAutoDefault() {
        assertEquals(NetworkMode.AUTO, NetworkMode.fromId(null))
        assertEquals(NetworkMode.AUTO, NetworkMode.fromId("unknown"))
        assertEquals(NetworkMode.WHITELIST, NetworkMode.fromId("whitelist"))
        assertEquals(NetworkMode.VPN, NetworkMode.fromId("VPN"))
    }
}
