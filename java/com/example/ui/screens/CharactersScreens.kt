package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.ai.ArtPromptBuilder
import com.example.data.ai.CharacterDraft
import com.example.data.ai.GoalCodec
import com.example.data.ai.GoalPromptFormatter
import com.example.data.ai.GoalSecrecyLevel
import com.example.data.ai.GoalStatus
import com.example.data.ai.RelationshipCodec
import com.example.data.ai.RelationshipEngine
import com.example.data.ai.RelationshipPromptFormatter
import com.example.data.ai.If10AssistantGuide
import com.example.data.ai.VoiceEngine
import com.example.data.local.*
import com.example.ui.components.*
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.localizedRelationshipTypes
import com.example.ui.i18n.tr
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.EmeraldPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

val RELATIONSHIP_TYPES = listOf(
    "friend" to "Друг",
    "best_friend" to "Лучший друг",
    "enemy" to "Враг",
    "rival" to "Соперник",
    "family" to "Семья",
    "love" to "Любовь",
    "crush" to "Влюблённость",
    "mentor" to "Наставник",
    "student" to "Ученик",
    "ally" to "Союзник",
    "neutral" to "Нейтральный"
)

@Composable
fun CharactersListScreen(
    characters: List<CharacterEntity>,
    worlds: List<WorldEntity>,
    rooms: List<RoomEntity>,
    isImportingCai: Boolean = false,
    caiImportError: String? = null,
    caiWebFallbackUrl: String? = null,
    onCreate: () -> Unit,
    onImportCai: (String, () -> Unit) -> Unit,
    onOpenCaiWebFallback: (String) -> Unit = {},
    onDismissCaiWebFallback: () -> Unit = {},
    onImportCaiFromWebView: (pageUrl: String, jsonPayload: String, onCompleted: () -> Unit) -> Unit = { _, _, _ -> },
    onClearCaiImportState: () -> Unit = {},
    onEdit: (Long) -> Unit,
    onChat: (Long) -> Unit,
    onOpenRoom: (Long) -> Unit,
    onDelete: (Long) -> Unit
) {
    var pendingDelete by remember { mutableStateOf<CharacterEntity?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    val worldMap = remember(worlds) { worlds.associateBy { it.id } }
    val roomMap = remember(rooms) { rooms.associateBy { it.id } }
    val orderedCharacters = remember(characters) {
        val guides = characters.filter { If10AssistantGuide.isSystemIf10Guide(it) }
        val others = characters.filterNot { If10AssistantGuide.isSystemIf10Guide(it) }
        guides + others
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tr("Персонажи", "Characters"), style = MaterialTheme.typography.headlineMedium)
                Text(
                    tr("Твои герои (${characters.size})", "Your characters (${characters.size})"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        onClearCaiImportState()
                        showImportDialog = true
                    },
                    modifier = Modifier.testTag("import_cai_btn")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("CAI")
                }
                Button(
                    onClick = onCreate,
                    modifier = Modifier.testTag("create_character_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("Создать", "Create"))
                }
            }
        }

        if (orderedCharacters.isEmpty()) {
            Box(modifier = Modifier.padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.Default.Face,
                    title = tr("Персонажей пока нет", "No characters yet"),
                    subtitle = tr(
                        "Создай героя вручную, сгенерируй с ИИ или импортируй карточку Character.AI.",
                        "Create a character manually, generate with AI, or import a Character.AI card."
                    ),
                    actionLabel = tr("+ Создать персонажа", "+ Create Character"),
                    onAction = onCreate
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(orderedCharacters, key = { it.id }) { char ->
                    val isGuide = If10AssistantGuide.isSystemIf10Guide(char)
                    val worldName = char.worldId?.let { worldMap[it]?.name }
                    val roomName = char.roomId?.let { roomMap[it]?.name }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isGuide) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isGuide) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onChat(char.id) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (isGuide && char.avatar.isNullOrBlank()) {
                                    ThemedIconBox(
                                        icon = Icons.Default.SupportAgent,
                                        size = 56.dp,
                                        iconSize = 28.dp,
                                        contentDescription = char.name
                                    )
                                } else {
                                    PortalAvatar(char.avatar, "✦", size = 56.dp)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            char.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isGuide) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    tr("Гид IF 10", "IF 10 Guide"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        char.role ?: tr("Без роли", "No role"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (worldName != null) {
                                            IconLabelRow(
                                                icon = Icons.Default.Public,
                                                text = worldName,
                                                tint = MaterialTheme.colorScheme.primary,
                                                textColor = MaterialTheme.colorScheme.primary,
                                                textStyle = MaterialTheme.typography.labelSmall,
                                                iconSize = 13.dp,
                                                spacing = 4.dp
                                            )
                                        }
                                        if (roomName != null && char.roomId != null) {
                                            IconLabelRow(
                                                icon = Icons.Default.MeetingRoom,
                                                text = roomName,
                                                tint = CobaltSecondary,
                                                textColor = CobaltSecondary,
                                                textStyle = MaterialTheme.typography.labelSmall,
                                                iconSize = 13.dp,
                                                spacing = 4.dp,
                                                modifier = Modifier.clickable { onOpenRoom(char.roomId) }
                                            )
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    IconButton(
                                        onClick = { onChat(char.id) },
                                        modifier = Modifier.testTag("chat_char_btn_${char.id}")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.Chat,
                                            contentDescription = tr("Чат", "Chat"),
                                            tint = EmeraldPrimary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onEdit(char.id) },
                                        modifier = Modifier.testTag("edit_char_btn_${char.id}")
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = tr("Редактировать и связи", "Edit & relationships"))
                                    }
                                    if (!isGuide) {
                                        IconButton(
                                            onClick = { pendingDelete = char },
                                            modifier = Modifier.testTag("delete_char_btn_${char.id}")
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = tr("Удалить", "Delete"),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var importText by remember { mutableStateOf("") }
        val context = LocalContext.current
        val jsonFilePicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()?.let { content ->
                    importText = content
                }
            }
        }
        val looksLikeCaiLink = remember(importText) { CaiImporter.isCaiUrl(importText) }

        AlertDialog(
            onDismissRequest = {
                if (!isImportingCai) {
                    onClearCaiImportState()
                    showImportDialog = false
                }
            },
            title = {
                IconLabelRow(
                    Icons.Default.Download,
                    tr("Импорт из Character.AI", "Import from Character.AI"),
                    textStyle = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        tr(
                            "Вставьте ссылку character.ai / c.ai / share.character.ai, JSON карточки или текстовое описание.",
                            "Paste a character.ai / c.ai / share.character.ai link, card JSON, or text description."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { jsonFilePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        enabled = !isImportingCai,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Выбрать .json файл с устройства", "Pick .json file from device"))
                    }
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        enabled = !isImportingCai,
                        label = { Text(tr("Ссылка C.ai / JSON / текст", "C.ai Link / JSON / Text")) },
                        placeholder = { Text(tr("https://character.ai/chat/... или https://c.ai/... или {\"name\":...}", "https://character.ai/chat/... or https://c.ai/... or {\"name\":...}")) },
                        minLines = 3,
                        maxLines = 7,
                        modifier = Modifier.fillMaxWidth().testTag("cai_import_input")
                    )
                    if (isImportingCai) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                tr("Загружаем профиль и аватар персонажа из Character.AI...", "Fetching character profile & avatar from Character.AI..."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (!caiImportError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                caiImportError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (looksLikeCaiLink) {
                        OutlinedButton(
                            onClick = { onOpenCaiWebFallback(importText) },
                            enabled = !isImportingCai,
                            modifier = Modifier.fillMaxWidth().testTag("open_cai_webview_btn")
                        ) {
                            Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("Открыть C.ai во встроенном окне", "Open C.ai in built-in browser"))
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportCai(importText) {
                            showImportDialog = false
                        }
                    },
                    enabled = importText.isNotBlank() && !isImportingCai,
                    modifier = Modifier.testTag("confirm_import_cai_btn")
                ) {
                    Text(if (isImportingCai) tr("Загрузка...", "Loading...") else tr("Импортировать", "Import"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onClearCaiImportState()
                        showImportDialog = false
                    },
                    enabled = !isImportingCai
                ) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }

    if (!caiWebFallbackUrl.isNullOrBlank()) {
        CaiWebImportDialog(
            initialUrl = caiWebFallbackUrl,
            isImporting = isImportingCai,
            errorMessage = caiImportError,
            onDismiss = onDismissCaiWebFallback,
            onExtracted = { pageUrl, payload ->
                onImportCaiFromWebView(pageUrl, payload) {
                    showImportDialog = false
                }
            }
        )
    }

    pendingDelete?.let { target ->
        ConfirmDeleteDialog(
            title = tr("Удалить персонажа?", "Delete character?"),
            message = tr(
                "Персонаж «${target.name}», его диалоги и воспоминания будут удалены из локальной БД.",
                "Character \"${target.name}\", its chats and memories will be deleted from the local database."
            ),
            onConfirm = {
                onDelete(target.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

private class CaiWebJsBridge(
    private val mainHandler: Handler,
    private val onResultCallback: (pageUrl: String, payloadJson: String) -> Unit,
    private val onErrorCallback: (String) -> Unit
) {
    @JavascriptInterface
    fun onExtractResult(pageUrl: String?, payloadJson: String?) {
        val safeUrl = pageUrl.orEmpty()
        val safeJson = payloadJson.orEmpty()
        mainHandler.post {
            onResultCallback(safeUrl, safeJson)
        }
    }

    @JavascriptInterface
    fun onExtractError(error: String?) {
        val msg = error ?: "Не удалось прочитать страницу"
        mainHandler.post {
            onErrorCallback(msg)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CaiWebImportDialog(
    initialUrl: String,
    isImporting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onExtracted: (pageUrl: String, jsonPayload: String) -> Unit
) {
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var isExtracting by remember { mutableStateOf(false) }
    var localError by remember(errorMessage) { mutableStateOf(errorMessage) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val latestOnExtracted by rememberUpdatedState(onExtracted)

    val timeoutMsg = tr(
        "Страница отвечает слишком долго. Попробуйте обновить её и нажать «Забрать персонажа» снова.",
        "Page is taking too long to respond. Try reloading and tapping \"Grab Character\" again."
    )
    val notLoadedMsg = tr(
        "Страница ещё не загрузилась. Подождите пару секунд и нажмите снова.",
        "Page is not loaded yet. Wait a couple of seconds and tap again."
    )
    val browserNotReadyMsg = tr("Окно браузера не готово", "Browser window is not ready")

    LaunchedEffect(isExtracting) {
        if (isExtracting) {
            delay(12_000)
            if (isExtracting) {
                isExtracting = false
                localError = timeoutMsg
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                wv.removeJavascriptInterface("IF10CaiBridge")
                wv.stopLoading()
                wv.destroy()
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = { if (!isImporting && !isExtracting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("Открыть Character.AI", "Open Character.AI"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            currentUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { webViewRef?.reload() },
                            enabled = !isImporting && !isExtracting
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = tr("Обновить", "Reload"))
                        }
                        IconButton(
                            onClick = onDismiss,
                            enabled = !isImporting && !isExtracting
                        ) {
                            Icon(Icons.Default.Close, contentDescription = tr("Закрыть", "Close"))
                        }
                    }
                }

                if (pageProgress in 1..99 || isImporting || isExtracting) {
                    LinearProgressIndicator(
                        progress = { if (pageProgress in 1..99) pageProgress / 100f else 1f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        tr(
                            "Дождитесь загрузки профиля/чата персонажа (при необходимости пройдите проверку или войдите в аккаунт C.ai), затем нажмите «Забрать персонажа».",
                            "Wait for the character profile or chat to load (complete any verification or sign in to C.ai if needed), then tap \"Grab Character\"."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                if (!localError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            localError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.loadsImagesAutomatically = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.userAgentString =
                                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                                val bridge = CaiWebJsBridge(
                                    mainHandler = mainHandler,
                                    onResultCallback = { url, payload ->
                                        isExtracting = false
                                        if (payload.isBlank()) {
                                            localError = notLoadedMsg
                                        } else {
                                            latestOnExtracted(url.ifBlank { currentUrl }, payload)
                                        }
                                    },
                                    onErrorCallback = { err ->
                                        isExtracting = false
                                        localError = err
                                    }
                                )
                                addJavascriptInterface(bridge, "IF10CaiBridge")

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        pageProgress = newProgress
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                        return scheme != "http" && scheme != "https"
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        if (!url.isNullOrBlank()) currentUrl = url
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        if (!url.isNullOrBlank()) currentUrl = url
                                        pageProgress = 100
                                    }
                                }

                                loadUrl(initialUrl)
                                webViewRef = this
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isImporting && !isExtracting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("Отмена", "Cancel"))
                    }
                    Button(
                        onClick = {
                            localError = null
                            isExtracting = true
                            val wv = webViewRef
                            if (wv == null) {
                                isExtracting = false
                                localError = browserNotReadyMsg
                            } else {
                                wv.evaluateJavascript(CaiImporter.WEBVIEW_EXTRACTION_JS, null)
                            }
                        },
                        enabled = !isImporting && !isExtracting,
                        modifier = Modifier.weight(1.6f).testTag("extract_cai_webview_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isImporting || isExtracting) tr("Читаем...", "Reading...") else tr("Забрать персонажа", "Grab Character"))
                    }
                }
            }
        }
    }
}

private data class CharacterEditorDefaults(
    val name: String = "",
    val role: String = "",
    val description: String = "",
    val personality: String = "",
    val temperament: String = "",
    val backstory: String = "",
    val appearance: String = "",
    val voice: String = "",
    val speechStyle: String = "",
    val goals: String = "",
    val fearsAndSecrets: String = "",
    val userRelation: String = "",
    val greeting: String = "",
    val keyTraits: String = "",
    val avatar: String = "",
    val worldId: Long? = null,
    val roomId: Long? = null,
    val isPublic: Boolean = false,
    val autonomousEnabled: Boolean = true,
    val showAdvancedProfile: Boolean = false,
    val faceHairEyes: String = "",
    val bodyBuild: String = "",
    val distinguishingFeatures: String = "",
    val baseOutfit: String = "",
    val referenceImages: List<String> = emptyList(),
    val showVisualProfile: Boolean = false,
    val voiceEnabled: Boolean = true,
    val voiceProviderType: String = "system",
    val voiceId: String = "",
    val voiceName: String = "Системный голос",
    val voicePitch: Float = 1.0f,
    val voiceRate: Float = 1.0f,
    val voiceIntonation: String = "natural",
    val voiceEmotionalColoring: Float = 0.7f
) {
    companion object {
        fun from(c: CharacterEntity?): CharacterEditorDefaults {
            if (c == null) return CharacterEditorDefaults()
            val refs = ArtPromptBuilder.decodeReferences(c.referenceImagesJson)
            return CharacterEditorDefaults(
                name = c.name,
                role = c.role ?: "",
                description = c.description ?: "",
                personality = c.personality ?: "",
                temperament = c.temperament ?: "",
                backstory = c.backstory ?: "",
                appearance = c.appearance ?: "",
                voice = c.voice ?: "",
                speechStyle = c.speechStyle ?: "",
                goals = c.goals ?: "",
                fearsAndSecrets = c.fearsAndSecrets ?: "",
                userRelation = c.userRelation ?: "",
                greeting = c.greeting ?: "",
                keyTraits = c.keyTraits ?: "",
                avatar = c.avatar ?: "",
                worldId = c.worldId,
                roomId = c.roomId,
                isPublic = c.isPublic,
                autonomousEnabled = c.autonomousEnabled,
                showAdvancedProfile = !c.temperament.isNullOrBlank() ||
                    !c.speechStyle.isNullOrBlank() ||
                    !c.goals.isNullOrBlank() ||
                    !c.fearsAndSecrets.isNullOrBlank() ||
                    !c.userRelation.isNullOrBlank() ||
                    !c.voice.isNullOrBlank(),
                faceHairEyes = c.faceHairEyes ?: "",
                bodyBuild = c.bodyBuild ?: "",
                distinguishingFeatures = c.distinguishingFeatures ?: "",
                baseOutfit = c.baseOutfit ?: "",
                referenceImages = refs,
                showVisualProfile = !c.faceHairEyes.isNullOrBlank() ||
                    !c.bodyBuild.isNullOrBlank() ||
                    !c.baseOutfit.isNullOrBlank() ||
                    refs.isNotEmpty(),
                voiceEnabled = c.voiceEnabled,
                voiceProviderType = c.voiceProviderType,
                voiceId = c.voiceId,
                voiceName = c.voiceName,
                voicePitch = c.voicePitch,
                voiceRate = c.voiceRate,
                voiceIntonation = c.voiceIntonation,
                voiceEmotionalColoring = c.voiceEmotionalColoring
            )
        }
    }
}

@Composable
fun CharacterEditorScreen(
    existingCharacter: CharacterEntity?,
    allCharacters: List<CharacterEntity>,
    worlds: List<WorldEntity>,
    rooms: List<RoomEntity>,
    relationships: List<CharacterRelationshipEntity>,
    goalsList: List<CharacterGoalEntity> = emptyList(),
    isGenerating: Boolean,
    isUsingSampleAi: Boolean,
    voiceEngine: VoiceEngine? = null,
    personas: List<PersonaEntity> = emptyList(),
    onPickImageUri: suspend (Uri) -> String?,
    onGenerateDraft: (String, Boolean, (CharacterDraft) -> Unit) -> Unit,
    onAddRelationship: (Long, Long, String, String, Int) -> Unit,
    onAddPersonaRelationship: (Long, Long?, String, String, Int) -> Unit = { _, _, _, _, _ -> },
    onToggleRelationshipLock: (CharacterRelationshipEntity) -> Unit = {},
    onDeleteRelationship: (Long) -> Unit,
    onToggleGoalPause: (Long) -> Unit = {},
    onAdjustGoalPriority: (Long, Int) -> Unit = { _, _ -> },
    onAbandonGoal: (Long) -> Unit = {},
    onDeleteGoal: (Long) -> Unit = {},
    onOpenDevelopment: (Long) -> Unit = {},
    onSave: (
        existingId: Long,
        name: String,
        role: String,
        description: String,
        personality: String,
        temperament: String,
        backstory: String,
        appearance: String,
        voice: String,
        speechStyle: String,
        goals: String,
        fearsAndSecrets: String,
        userRelation: String,
        greeting: String,
        keyTraits: String,
        avatar: String,
        worldId: Long?,
        roomId: Long?,
        isPublic: Boolean,
        autonomousEnabled: Boolean,
        faceHairEyes: String,
        bodyBuild: String,
        distinguishingFeatures: String,
        baseOutfit: String,
        referenceImagesJson: String,
        voiceEnabled: Boolean,
        voiceProviderType: String,
        voiceId: String,
        voiceName: String,
        voicePitch: Float,
        voiceRate: Float,
        voiceIntonation: String,
        voiceEmotionalColoring: Float
    ) -> Unit,
    onBack: () -> Unit
) {
    val charKey = existingCharacter?.id ?: -1L
    val defaults = remember(charKey) { CharacterEditorDefaults.from(existingCharacter) }

    var name by remember(charKey) { mutableStateOf(defaults.name) }
    var role by remember(charKey) { mutableStateOf(defaults.role) }
    var description by remember(charKey) { mutableStateOf(defaults.description) }
    var personality by remember(charKey) { mutableStateOf(defaults.personality) }
    var temperament by remember(charKey) { mutableStateOf(defaults.temperament) }
    var backstory by remember(charKey) { mutableStateOf(defaults.backstory) }
    var appearance by remember(charKey) { mutableStateOf(defaults.appearance) }
    var voice by remember(charKey) { mutableStateOf(defaults.voice) }
    var speechStyle by remember(charKey) { mutableStateOf(defaults.speechStyle) }
    var goals by remember(charKey) { mutableStateOf(defaults.goals) }
    var fearsAndSecrets by remember(charKey) { mutableStateOf(defaults.fearsAndSecrets) }
    var userRelation by remember(charKey) { mutableStateOf(defaults.userRelation) }
    var greeting by remember(charKey) { mutableStateOf(defaults.greeting) }
    var keyTraits by remember(charKey) { mutableStateOf(defaults.keyTraits) }
    var avatar by remember(charKey) { mutableStateOf(defaults.avatar) }
    var worldId by remember(charKey) { mutableStateOf(defaults.worldId) }
    var roomId by remember(charKey) { mutableStateOf(defaults.roomId) }
    var isPublic by remember(charKey) { mutableStateOf(defaults.isPublic) }
    var autonomousEnabled by remember(charKey) { mutableStateOf(defaults.autonomousEnabled) }
    var showAdvancedProfile by remember(charKey) { mutableStateOf(defaults.showAdvancedProfile) }

    // Visual Profile (for Art Engine consistency)
    var faceHairEyes by remember(charKey) { mutableStateOf(defaults.faceHairEyes) }
    var bodyBuild by remember(charKey) { mutableStateOf(defaults.bodyBuild) }
    var distinguishingFeatures by remember(charKey) { mutableStateOf(defaults.distinguishingFeatures) }
    var baseOutfit by remember(charKey) { mutableStateOf(defaults.baseOutfit) }
    var referenceImages by remember(charKey) { mutableStateOf(defaults.referenceImages) }
    var showVisualProfile by remember(charKey) { mutableStateOf(defaults.showVisualProfile) }

    // Voice Engine Profile
    var voiceEnabled by remember(charKey) { mutableStateOf(defaults.voiceEnabled) }
    var voiceProviderType by remember(charKey) { mutableStateOf(defaults.voiceProviderType) }
    var voiceId by remember(charKey) { mutableStateOf(defaults.voiceId) }
    var voiceName by remember(charKey) { mutableStateOf(defaults.voiceName) }
    var voicePitch by remember(charKey) { mutableFloatStateOf(defaults.voicePitch) }
    var voiceRate by remember(charKey) { mutableFloatStateOf(defaults.voiceRate) }
    var voiceIntonation by remember(charKey) { mutableStateOf(defaults.voiceIntonation) }
    var voiceEmotionalColoring by remember(charKey) { mutableFloatStateOf(defaults.voiceEmotionalColoring) }
    var showVoiceProfile by remember(charKey) { mutableStateOf(false) }

    val tts = rememberTtsController(voiceEngine)
    val scope = rememberCoroutineScope()
    val refPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val path = onPickImageUri(uri)
                if (!path.isNullOrBlank() && referenceImages.size < 6) {
                    referenceImages = (referenceImages + path).distinct()
                }
            }
        }
    }

    val lang = LocalAppLanguage.current
    val isGuideBot = remember(existingCharacter?.id, existingCharacter?.keyTraits) {
        If10AssistantGuide.isSystemIf10Guide(existingCharacter)
    }
    var aiPrompt by remember { mutableStateOf("") }
    var fastGenMode by remember { mutableStateOf(true) }
    var showAddRelDialog by remember { mutableStateOf(false) }

    val noWorldLabel = tr("Без мира", "No world")
    val noRoomLabel = tr("Без комнаты", "No room")
    val worldOptions = remember(worlds, noWorldLabel) { listOf<Pair<Long?, String>>(null to noWorldLabel) + worlds.map { it.id to it.name } }
    val roomOptions = remember(rooms, noRoomLabel) { listOf<Pair<Long?, String>>(null to noRoomLabel) + rooms.map { it.id to it.name } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (existingCharacter == null) tr("Создать персонажа", "Create Character") else tr("Редактировать", "Edit Character"),
                style = MaterialTheme.typography.headlineMedium
            )
            OutlinedButton(onClick = onBack) { Text(tr("Назад", "Back")) }
        }

        if (isGuideBot) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ThemedIconBox(icon = Icons.Default.SupportAgent, size = 40.dp, iconSize = 22.dp)
                    Text(
                        tr(
                            "Это встроенный помощник по работе с IF 10. Вы можете настроить аватар и голос, но его системная роль справки сохранится.",
                            "This is the built-in IF 10 specialist bot. You can customize its avatar or voice, while its guide role remains active."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Quick AI Generator Card
        if (!isGuideBot) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr("Генерация персонажа", "AI Character Generator"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = fastGenMode,
                                onClick = { fastGenMode = true },
                                leadingIcon = {
                                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(tr("Быстро", "Quick")) },
                                modifier = Modifier.testTag("char_gen_fast_chip")
                            )
                            FilterChip(
                                selected = !fastGenMode,
                                onClick = { fastGenMode = false },
                                leadingIcon = {
                                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(tr("Подробно", "Detailed")) },
                                modifier = Modifier.testTag("char_gen_detailed_chip")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = aiPrompt,
                            onValueChange = { aiPrompt = it },
                            placeholder = {
                                Text(
                                    if (fastGenMode) tr("Шерлок Холмс, киберпанк хакер...", "Sherlock Holmes, cyberpunk hacker...")
                                    else tr("Подробное описание персонажа...", "Detailed character prompt...")
                                )
                            },
                            minLines = if (fastGenMode) 1 else 2,
                            maxLines = 4,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("char_ai_prompt_input")
                        )
                        Button(
                            onClick = {
                                onGenerateDraft(aiPrompt, fastGenMode) { draft ->
                                    name = draft.name
                                    role = draft.role
                                    description = draft.description
                                    personality = draft.personality
                                    temperament = draft.temperament
                                    backstory = draft.backstory
                                    appearance = draft.appearance
                                    voice = draft.voice
                                    speechStyle = draft.speechStyle
                                    goals = draft.goals
                                    fearsAndSecrets = draft.fearsAndSecrets
                                    userRelation = draft.userRelation
                                    greeting = draft.greeting
                                    keyTraits = draft.keyTraits
                                    faceHairEyes = draft.faceHairEyes
                                    bodyBuild = draft.bodyBuild
                                    distinguishingFeatures = draft.distinguishingFeatures
                                    baseOutfit = draft.baseOutfit
                                    showAdvancedProfile = true
                                    showVisualProfile = true
                                }
                            },
                            enabled = !isGenerating,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("char_ai_generate_btn")
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("Создать", "Create"))
                            }
                        }
                    }
                }
            }
        }

        if (avatar.isNotBlank()) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PortalAvatar(avatar, "✦", size = 84.dp)
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(tr("Имя *", "Name *")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("char_name_input")
        )
        OutlinedTextField(
            value = role,
            onValueChange = { role = it },
            label = { Text(tr("Роль", "Role")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text(tr("Описание", "Description")) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = personality,
            onValueChange = { personality = it },
            label = { Text(tr("Характер", "Personality")) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = backstory,
            onValueChange = { backstory = it },
            label = { Text(tr("Предыстория", "Backstory")) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = appearance,
            onValueChange = { appearance = it },
            label = { Text(tr("Внешность", "Appearance")) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        if (!isGuideBot) {
            OutlinedTextField(
                value = keyTraits,
                onValueChange = { keyTraits = it },
                label = { Text(tr("Черты канона и границы (через запятую)", "Canon Traits & Limits (comma separated)")) },
                placeholder = { Text(tr("честный, смелый, не врёт, не предаёт", "honest, brave, never lies, never betrays")) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        OutlinedTextField(
            value = greeting,
            onValueChange = { greeting = it },
            label = { Text(tr("Приветствие (первое сообщение бота)", "Greeting (first message)")) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        // Advanced Character Creator
        if (!isGuideBot) Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showAdvancedProfile = !showAdvancedProfile },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        IconLabelRow(
                            icon = Icons.Default.Tune,
                            text = tr("Character Intelligence и глубокий профиль", "Character Intelligence & Deep Profile"),
                            tint = CobaltSecondary,
                            textColor = CobaltSecondary,
                            textStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            iconSize = 18.dp,
                            spacing = 6.dp
                        )
                        Text(
                            tr("Необязательно: темперамент, манера речи, мотивация, ограничения и инициатива", "Optional: temperament, speech voice, motivation, limits, and initiative"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        if (showAdvancedProfile) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = tr("Раскрыть расширенный профиль", "Expand advanced profile")
                    )
                }

                if (showAdvancedProfile) {
                    OutlinedTextField(
                        value = temperament,
                        onValueChange = { temperament = it },
                        label = { Text(tr("Темперамент", "Temperament")) },
                        placeholder = { Text(tr("Холерик, сдержанный интроверт, импульсивный...", "Choleric, reserved introvert, impulsive...")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("char_temperament_input")
                    )
                    OutlinedTextField(
                        value = voice,
                        onValueChange = { voice = it },
                        label = { Text(tr("Голос и интонации", "Voice & Intonation")) },
                        placeholder = { Text(tr("Низкий хрипловатый баритон, лёгкая насмешка...", "Low raspy baritone, slight smirk...")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = speechStyle,
                        onValueChange = { speechStyle = it },
                        label = { Text(tr("Стиль речи и манеры", "Speech Style & Mannerisms")) },
                        placeholder = { Text(tr("Короткие рубленые фразы, ирония...", "Short clipped phrases, dry irony...")) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("char_speech_style_input")
                    )
                    OutlinedTextField(
                        value = goals,
                        onValueChange = { goals = it },
                        label = { Text(tr("Цели и желания персонажа", "Character Goals & Desires")) },
                        placeholder = { Text(tr("Чего добивается герой прямо сейчас и в жизни...", "What drives this character right now and in life...")) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("char_goals_input")
                    )
                    OutlinedTextField(
                        value = fearsAndSecrets,
                        onValueChange = { fearsAndSecrets = it },
                        label = { Text(tr("Страхи, слабости и секреты", "Fears, Flaws & Secrets")) },
                        placeholder = { Text(tr("Что скрывает от игрока и остальных героев...", "What they hide from the user and others...")) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("char_secrets_input")
                    )
                    OutlinedTextField(
                        value = userRelation,
                        onValueChange = { userRelation = it },
                        label = { Text(tr("Отношение к пользователю на старте", "Initial Attitude to User")) },
                        placeholder = { Text(tr("Настороженный союзник, старый должник...", "Cautious ally, old debtor...")) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { autonomousEnabled = !autonomousEnabled },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        IconLabelRow(
                            icon = Icons.Default.Bolt,
                            text = tr("Автономная инициатива", "Autonomous Initiative"),
                            textStyle = MaterialTheme.typography.bodyMedium,
                            iconSize = 16.dp,
                            spacing = 6.dp
                        )
                        Text(
                            tr("Персонаж может сам начинать сцены, возвращаться к темам и преследовать цели", "Character can proactively initiate scenes and pursue goals"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autonomousEnabled,
                        onCheckedChange = { autonomousEnabled = it },
                        modifier = Modifier.testTag("char_autonomous_switch")
                    )
                }
            }
        }

        // Visual Profile (Art Engine Consistency)
        if (!isGuideBot) Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showVisualProfile = !showVisualProfile },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        IconLabelRow(
                            icon = Icons.Default.Palette,
                            text = tr("Визуальный профиль (для артов)", "Visual Profile (for Art)"),
                            tint = MaterialTheme.colorScheme.primary,
                            textColor = MaterialTheme.colorScheme.primary,
                            textStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            iconSize = 18.dp,
                            spacing = 6.dp
                        )
                        Text(
                            tr("Внешность, одежда, приметы и референсы (${referenceImages.size}/6)", "Appearance, outfit, traits & references (${referenceImages.size}/6)"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        if (showVisualProfile) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = tr("Раскрыть визуальный профиль", "Expand visual profile")
                    )
                }

                if (showVisualProfile) {
                    OutlinedTextField(
                        value = faceHairEyes,
                        onValueChange = { faceHairEyes = it },
                        label = { Text(tr("Лицо, волосы, глаза", "Face, Hair & Eyes")) },
                        placeholder = { Text(tr("Пепельное каре, янтарные глаза, мягкие черты...", "Ash bob hair, amber eyes, soft features...")) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("char_visual_face_input")
                    )
                    OutlinedTextField(
                        value = bodyBuild,
                        onValueChange = { bodyBuild = it },
                        label = { Text(tr("Телосложение и рост", "Build & Height")) },
                        placeholder = { Text(tr("Высокий, стройный, спортивные плечи...", "Tall, slender, athletic shoulders...")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = distinguishingFeatures,
                        onValueChange = { distinguishingFeatures = it },
                        label = { Text(tr("Особые приметы", "Distinguishing Features")) },
                        placeholder = { Text(tr("Шрам над бровью, серёжка с изумрудом, тату...", "Scar above eyebrow, emerald earring, tattoo...")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = baseOutfit,
                        onValueChange = { baseOutfit = it },
                        label = { Text(tr("Базовая одежда и аксессуары", "Base Outfit & Accessories")) },
                        placeholder = { Text(tr("Тёмное пальто, кожаные перчатки, серебряная брошь...", "Dark coat, leather gloves, silver brooch...")) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(tr("Референсы внешности (до 6 фото)", "Appearance References (up to 6 photos)"), style = MaterialTheme.typography.labelMedium)
                    if (referenceImages.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            referenceImages.forEach { path ->
                                Box(modifier = Modifier.size(76.dp)) {
                                    AsyncImage(
                                        model = if (path.startsWith("http")) path else File(path),
                                        contentDescription = tr("Референс персонажа", "Character reference"),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    IconButton(
                                        onClick = { referenceImages = referenceImages - path },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(24.dp)
                                            .background(
                                                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                                RoundedCornerShape(12.dp)
                                            )
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = tr("Удалить референс", "Remove reference"),
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            refPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = referenceImages.size < 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("char_add_reference_btn")
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (referenceImages.size < 6) tr("Добавить фото-референс", "Add Reference Photo")
                            else tr("Достигнут лимит (6 фото)", "Limit reached (6 photos)")
                        )
                    }
                }
            }
        }

        // Voice Engine Profile
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showVoiceProfile = !showVoiceProfile },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        IconLabelRow(
                            icon = Icons.Default.RecordVoiceOver,
                            text = tr("Голос персонажа (Voice Engine)", "Character Voice (Voice Engine)"),
                            tint = CobaltSecondary,
                            textColor = CobaltSecondary,
                            textStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            iconSize = 18.dp,
                            spacing = 6.dp
                        )
                        Text(
                            if (voiceEnabled) {
                                "${if (voiceProviderType == "cloud") tr("Облачный", "Cloud") else tr("Системный", "System")} • $voiceName"
                            } else {
                                tr("Озвучка отключена", "Voice disabled")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        if (showVoiceProfile) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = tr("Раскрыть настройки голоса", "Expand voice settings")
                    )
                }

                if (showVoiceProfile) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { voiceEnabled = !voiceEnabled },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr("Разрешить озвучку реплик", "Enable TTS speech"), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = voiceEnabled,
                            onCheckedChange = { voiceEnabled = it },
                            modifier = Modifier.testTag("char_voice_enabled_switch")
                        )
                    }

                    if (voiceEnabled) {
                        Text(tr("Движок озвучки", "Voice Engine"), style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val defaultSysVoiceLabel = tr("Системный голос", "System Voice")
                            FilterChip(
                                selected = voiceProviderType == "system",
                                onClick = {
                                    voiceProviderType = "system"
                                    if (voiceId.isBlank() || VoiceEngine.CLOUD_VOICE_PRESETS.any { it.id == voiceId }) {
                                        voiceId = ""
                                        voiceName = defaultSysVoiceLabel
                                    }
                                },
                                label = { Text(tr("Системный TTS", "System TTS")) },
                                modifier = Modifier.testTag("char_voice_system_chip")
                            )
                            FilterChip(
                                selected = voiceProviderType == "cloud",
                                onClick = {
                                    voiceProviderType = "cloud"
                                    if (VoiceEngine.CLOUD_VOICE_PRESETS.none { it.id == voiceId }) {
                                        val first = VoiceEngine.CLOUD_VOICE_PRESETS.first()
                                        voiceId = first.id
                                        voiceName = first.label
                                    }
                                },
                                label = { Text(tr("Облачный (AI)", "Cloud (AI)")) },
                                modifier = Modifier.testTag("char_voice_cloud_chip")
                            )
                        }

                        if (voiceProviderType == "system") {
                            val deviceVoices = remember(tts.getAvailableVoices().size) {
                                tts.getAvailableVoices()
                            }
                            val defaultDeviceLabel = tr("По умолчанию устройства", "Device Default")
                            val sysLabel = tr("Системный голос", "System Voice")
                            val voiceOptions = remember(deviceVoices, defaultDeviceLabel) {
                                listOf("" to defaultDeviceLabel) +
                                    deviceVoices.map { it.id to "${it.displayName} (${it.localeTag})" }
                            }
                            DropdownPicker(
                                label = sysLabel,
                                selectedLabel = voiceOptions.find { it.first == voiceId }?.second ?: voiceName,
                                options = voiceOptions,
                                onSelected = { selectedId ->
                                    voiceId = selectedId
                                    voiceName = voiceOptions.find { it.first == selectedId }?.second ?: sysLabel
                                }
                            )
                        } else {
                            val cloudOptions = remember {
                                VoiceEngine.CLOUD_VOICE_PRESETS.map { it.id to "${it.label} — ${it.hint}" }
                            }
                            DropdownPicker(
                                label = tr("Облачный пресет голоса", "Cloud Voice Preset"),
                                selectedLabel = VoiceEngine.CLOUD_VOICE_PRESETS.find { it.id == voiceId }?.label ?: voiceName,
                                options = cloudOptions,
                                onSelected = { selectedId ->
                                    voiceId = selectedId
                                    voiceName = VoiceEngine.CLOUD_VOICE_PRESETS.find { it.id == selectedId }?.label ?: selectedId
                                }
                            )
                        }

                        Column {
                            Text(tr("Тон (Pitch): ${"%.2f".format(voicePitch)}", "Pitch: ${"%.2f".format(voicePitch)}"), style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = voicePitch,
                                onValueChange = { voicePitch = it },
                                valueRange = 0.6f..1.5f
                            )
                        }
                        Column {
                            Text(tr("Скорость речи: ${"%.2f".format(voiceRate)}", "Speech Rate: ${"%.2f".format(voiceRate)}"), style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = voiceRate,
                                onValueChange = { voiceRate = it },
                                valueRange = 0.65f..1.55f
                            )
                        }

                        val intonations = listOf(
                            "natural" to tr("Живой", "Natural"),
                            "calm" to tr("Спокойный", "Calm"),
                            "energetic" to tr("Энергичный", "Energetic"),
                            "dramatic" to tr("Драматичный", "Dramatic"),
                            "whisper" to tr("Шёпот", "Whisper")
                        )
                        Text(tr("Базовая интонация", "Base Intonation"), style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            intonations.forEach { (id, label) ->
                                FilterChip(
                                    selected = voiceIntonation == id,
                                    onClick = { voiceIntonation = id },
                                    label = { Text(label) }
                                )
                            }
                        }

                        Column {
                            Text(
                                tr(
                                    "Эмоциональная окраска от настроения: ${(voiceEmotionalColoring * 100).roundToInt()}%",
                                    "Mood Emotional Coloring: ${(voiceEmotionalColoring * 100).roundToInt()}%"
                                ),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = voiceEmotionalColoring,
                                onValueChange = { voiceEmotionalColoring = it },
                                valueRange = 0f..1f
                            )
                        }

                        val previewCharacter = CharacterEntity(
                            id = existingCharacter?.id ?: 0L,
                            userId = existingCharacter?.userId ?: 0L,
                            name = name.ifBlank { tr("Персонаж", "Character") },
                            voiceEnabled = voiceEnabled,
                            voiceProviderType = voiceProviderType,
                            voiceId = voiceId,
                            voiceName = voiceName,
                            voicePitch = voicePitch,
                            voiceRate = voiceRate,
                            voiceIntonation = voiceIntonation,
                            voiceEmotionalColoring = voiceEmotionalColoring
                        )
                        val defaultSample = tr(
                            "Привет! Меня зовут ${name.ifBlank { "Герой" }}, и я рад нашей встрече.",
                            "Hello! My name is ${name.ifBlank { "Hero" }}, nice to meet you."
                        )
                        FilledTonalButton(
                            onClick = {
                                val sampleText = greeting.ifBlank { defaultSample }
                                tts.toggleSpeak(
                                    id = "preview_voice",
                                    rawText = sampleText,
                                    character = previewCharacter,
                                    userId = existingCharacter?.userId ?: 0L
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("char_voice_test_btn")
                        ) {
                            Icon(
                                if (tts.speakingId == "preview_voice") Icons.Default.Stop else Icons.Default.VolumeUp,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (tts.speakingId == "preview_voice") tr("Остановить тест", "Stop Test") else tr("Тест голоса", "Test Voice"))
                        }
                        tts.lastError?.let { err ->
                            Text(
                                err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        ImagePickerField(
            currentPathOrUrl = avatar,
            onPathOrUrlChange = { avatar = it },
            onPickImageUri = onPickImageUri
        )

        if (!isGuideBot) {
            DropdownPicker(
                label = tr("Мир", "World"),
                selectedLabel = worldOptions.find { it.first == worldId }?.second ?: noWorldLabel,
                options = worldOptions,
                onSelected = { worldId = it }
            )
            DropdownPicker(
                label = tr("Комната", "Room"),
                selectedLabel = roomOptions.find { it.first == roomId }?.second ?: noRoomLabel,
                options = roomOptions,
                onSelected = { roomId = it }
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isPublic, onCheckedChange = { isPublic = it })
                Text(tr("Публичный профиль персонажа", "Public character profile"))
            }
        }

        Button(
            onClick = {
                val finalKeyTraits = if (isGuideBot && !keyTraits.contains(If10AssistantGuide.GUIDE_KEY_TRAIT)) {
                    If10AssistantGuide.GUIDE_KEY_TRAIT
                } else {
                    keyTraits
                }
                onSave(
                    existingCharacter?.id ?: 0L,
                    name, role, description, personality, temperament, backstory, appearance,
                    voice, speechStyle, goals, fearsAndSecrets, userRelation,
                    greeting, finalKeyTraits, avatar, worldId, roomId, isPublic, autonomousEnabled,
                    faceHairEyes, bodyBuild, distinguishingFeatures, baseOutfit,
                    ArtPromptBuilder.encodeReferences(referenceImages),
                    voiceEnabled, voiceProviderType, voiceId, voiceName,
                    voicePitch, voiceRate, voiceIntonation, voiceEmotionalColoring
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("save_character_btn")
        ) {
            Text(if (existingCharacter == null) tr("Сохранить персонажа", "Save Character") else tr("Сохранить изменения", "Save Changes"))
        }

        // Character Relationships Section (when editing an existing character)
        if (existingCharacter != null && !isGuideBot) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconLabelRow(
                    icon = Icons.Default.Link,
                    text = tr("Отношения персонажа", "Character Relationships"),
                    textStyle = MaterialTheme.typography.titleMedium
                )
                FilledTonalButton(
                    onClick = { showAddRelDialog = true },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("+ Добавить", "+ Add"))
                }
            }

            if (relationships.isEmpty()) {
                Text(
                    tr("Связей пока нет — они сформируются по ходу диалогов или вручную.", "No relationships yet — they will evolve naturally or can be added manually."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val charMap = remember(allCharacters) { allCharacters.associateBy { it.id } }
                val personaMap = remember(personas) { personas.associateBy { it.id } }
                val typeMap = remember(lang) { localizedRelationshipTypes(lang).toMap() }
                relationships.forEach { rel ->
                    val isPersonaTarget = rel.targetType == RelationshipEngine.TARGET_PERSONA
                    val otherChar = if (!isPersonaTarget) charMap[rel.relatedCharacterId] else null
                    val otherPersona = if (isPersonaTarget) rel.targetPersonaId?.let { personaMap[it] } else null
                    val targetDisplayName = when {
                        isPersonaTarget && otherPersona != null -> "${otherPersona.name} (${tr("Персона", "Persona")})"
                        isPersonaTarget -> tr("Игрок", "Player")
                        otherChar != null -> otherChar.name
                        else -> tr("Удалённый персонаж", "Deleted Character")
                    }
                    val targetAvatar = if (isPersonaTarget) otherPersona?.avatar else otherChar?.avatar
                    val stateSummary = remember(rel, lang) { RelationshipPromptFormatter.summarizeForUi(rel, lang) }
                    val recentHistory = remember(rel.historyJson) { RelationshipCodec.decodeHistory(rel.historyJson).takeLast(2) }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PortalAvatar(targetAvatar, if (isPersonaTarget) "◉" else "✦", size = 40.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(targetDisplayName, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${typeMap[rel.relationshipType] ?: rel.relationshipType}" +
                                            (rel.description?.let { " • $it" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        stateSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = { onToggleRelationshipLock(rel) }) {
                                    Icon(
                                        imageVector = if (rel.isManualOverride) Icons.Default.Lock else Icons.Default.AutoAwesome,
                                        contentDescription = tr(
                                            if (rel.isManualOverride) "Ручной приоритет (нажмите, чтобы разрешить авторазвитие)"
                                            else "Динамическое развитие (нажмите, чтобы закрепить вручную)",
                                            if (rel.isManualOverride) "Manual lock active (tap to allow dynamic evolution)"
                                            else "Dynamic evolution (tap to lock manually)"
                                        ),
                                        tint = if (rel.isManualOverride) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = { onDeleteRelationship(rel.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = tr("Удалить связь", "Delete relationship"), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            LinearProgressIndicator(
                                progress = { (rel.strength / 10f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                            if (recentHistory.isNotEmpty()) {
                                recentHistory.forEach { ev ->
                                    Text(
                                        "• ${ev.reason.take(96)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Autonomous Character Goals Section
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            IconLabelRow(
                icon = Icons.Default.Flag,
                text = tr("Автономные цели и намерения", "Autonomous Goals & Intentions"),
                textStyle = MaterialTheme.typography.titleMedium
            )
            if (goalsList.isEmpty()) {
                Text(
                    tr(
                        "Активных целей пока нет — они формируются из явных целей профиля, фактов биографии и подтверждённых событий.",
                        "No goals yet — they form from explicit character goals, backstory facts, and confirmed events."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("goals_empty_state")
                )
            } else {
                goalsList.forEach { goal ->
                    val status = GoalStatus.fromId(goal.status)
                    val secrecy = GoalSecrecyLevel.fromId(goal.secrecyLevel)
                    val activeObstacles = remember(goal.obstaclesJson) {
                        GoalCodec.decodeObstacles(goal.obstaclesJson).filter { !it.resolved }
                    }
                    val recentGoalHistory = remember(goal.historyJson) {
                        GoalCodec.decodeHistory(goal.historyJson).takeLast(2)
                    }
                    val summaryLine = remember(goal, lang) {
                        GoalPromptFormatter.summarizeForUi(goal, lang)
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("goal_card_${goal.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (secrecy == GoalSecrecyLevel.SECRET) Icons.Default.VisibilityOff else Icons.Default.TrackChanges,
                                    contentDescription = secrecy.label(lang),
                                    tint = when (status) {
                                        GoalStatus.COMPLETED -> MaterialTheme.colorScheme.primary
                                        GoalStatus.BLOCKED, GoalStatus.FAILED -> MaterialTheme.colorScheme.error
                                        GoalStatus.PAUSED -> MaterialTheme.colorScheme.outline
                                        else -> MaterialTheme.colorScheme.secondary
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(goal.title, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        summaryLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            if (goal.currentIntention.isNotBlank() && !status.isTerminal) {
                                Text(
                                    "${tr("Намерение", "Intention")}: ${goal.currentIntention}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (activeObstacles.isNotEmpty()) {
                                Text(
                                    "${tr("Препятствие", "Obstacle")}: ${activeObstacles.first().description}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            LinearProgressIndicator(
                                progress = { (goal.progress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!status.isTerminal) {
                                    IconButton(
                                        onClick = { onAdjustGoalPriority(goal.id, -1) },
                                        enabled = goal.importance > 1,
                                        modifier = Modifier.testTag("goal_priority_down_${goal.id}")
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowDownward,
                                            contentDescription = tr("Понизить приоритет", "Lower priority")
                                        )
                                    }
                                    IconButton(
                                        onClick = { onAdjustGoalPriority(goal.id, 1) },
                                        enabled = goal.importance < 10,
                                        modifier = Modifier.testTag("goal_priority_up_${goal.id}")
                                    ) {
                                        Icon(
                                            Icons.Default.ArrowUpward,
                                            contentDescription = tr("Повысить приоритет", "Raise priority")
                                        )
                                    }
                                    IconButton(
                                        onClick = { onToggleGoalPause(goal.id) },
                                        modifier = Modifier.testTag("goal_pause_btn_${goal.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (status == GoalStatus.PAUSED) Icons.Default.PlayCircle else Icons.Default.PauseCircle,
                                            contentDescription = if (status == GoalStatus.PAUSED) {
                                                tr("Возобновить цель", "Resume goal")
                                            } else {
                                                tr("Поставить цель на паузу", "Pause goal")
                                            },
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onAbandonGoal(goal.id) },
                                        modifier = Modifier.testTag("goal_abandon_btn_${goal.id}")
                                    ) {
                                        Icon(
                                            Icons.Default.Cancel,
                                            contentDescription = tr("Отменить цель", "Abandon goal"),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = { onDeleteGoal(goal.id) },
                                        modifier = Modifier.testTag("goal_delete_btn_${goal.id}")
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = tr("Удалить цель из списка", "Remove goal"),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }

                            if (recentGoalHistory.isNotEmpty()) {
                                recentGoalHistory.forEach { ev ->
                                    Text(
                                        "• ${ev.reason.take(96)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Long-term Character Development Section Entry Point
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            OutlinedCard(
                onClick = { onOpenDevelopment(existingCharacter.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_character_development_btn")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Развитие личности", "Character Development"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = tr(
                                "Ядро, убеждения, ценности, привычки, навыки, конфликты и история",
                                "Core, beliefs, values, habits, skills, conflicts, and history"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = tr("Открыть", "Open")
                    )
                }
            }
        }
    }

    if (showAddRelDialog && existingCharacter != null) {
        val otherChars = allCharacters.filter { it.id != existingCharacter.id && !If10AssistantGuide.isSystemIf10Guide(it) }
        val relOptions = remember(lang) { localizedRelationshipTypes(lang) }
        // Encode target key as positive id for character, or negative (-10000 - personaId, or -1L for generic player) for persona
        val playerCurrentLabel = tr("Игрок (текущий собеседник)", "Player (current)")
        val personaLabelSuffix = tr("Персона", "Persona")
        val targetOptions = remember(otherChars, personas, playerCurrentLabel, personaLabelSuffix) {
            buildList {
                otherChars.forEach { add(it.id to it.name) }
                if (personas.isEmpty()) {
                    add(-1L to playerCurrentLabel)
                } else {
                    personas.forEach { p ->
                        add((-10000L - p.id) to "${p.name} ($personaLabelSuffix)")
                    }
                }
            }
        }
        var selectedTargetKey by remember(targetOptions) { mutableStateOf(targetOptions.firstOrNull()?.first) }
        var selectedType by remember { mutableStateOf(relOptions.first().first) }
        var relDesc by remember { mutableStateOf("") }
        var strength by remember { mutableFloatStateOf(5f) }

        AlertDialog(
            onDismissRequest = { showAddRelDialog = false },
            title = { IconLabelRow(Icons.Default.Link, tr("Новая связь", "New Relationship"), textStyle = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DropdownPicker(
                        label = tr("К кому", "Target"),
                        selectedLabel = targetOptions.find { it.first == selectedTargetKey }?.second ?: "",
                        options = targetOptions,
                        onSelected = { selectedTargetKey = it }
                    )
                    DropdownPicker(
                        label = tr("Тип связи", "Relationship Type"),
                        selectedLabel = relOptions.find { it.first == selectedType }?.second ?: "",
                        options = relOptions,
                        onSelected = { selectedType = it }
                    )
                    OutlinedTextField(
                        value = relDesc,
                        onValueChange = { relDesc = it },
                        label = { Text(tr("Описание", "Description")) },
                        singleLine = true
                    )
                    Text(tr("Сила связи: ${strength.toInt()}/10", "Bond Strength: ${strength.toInt()}/10"))
                    Slider(
                        value = strength,
                        onValueChange = { strength = it },
                        valueRange = 1f..10f,
                        steps = 8
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    selectedTargetKey?.let { key ->
                        if (key > 0L) {
                            onAddRelationship(existingCharacter.id, key, selectedType, relDesc, strength.toInt())
                        } else if (key == -1L) {
                            onAddPersonaRelationship(existingCharacter.id, null, selectedType, relDesc, strength.toInt())
                        } else {
                            val personaId = (-key - 10000L).takeIf { it > 0L }
                            onAddPersonaRelationship(existingCharacter.id, personaId, selectedType, relDesc, strength.toInt())
                        }
                    }
                    showAddRelDialog = false
                }) {
                    Text(tr("Сохранить", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRelDialog = false }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }
}
