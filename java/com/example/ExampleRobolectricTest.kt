package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.HybridAiRepository
import com.example.data.ai.If10AssistantGuide
import com.example.data.local.AppDatabase
import com.example.data.local.CaiImporter
import com.example.data.local.CharacterEntity
import com.example.data.local.LlmProviderEntity
import com.example.data.local.RoomEntity
import com.example.data.repository.AuthResult
import com.example.data.repository.HygRepository
import com.example.ui.theme.AppThemeConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  private fun createTestRepo(): Pair<AppDatabase, HygRepository> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    return db to HygRepository(context, db, HybridAiRepository())
  }

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("IF10", appName)
  }

  @Test
  fun `parseHtmlDocument extracts __NEXT_DATA__ character fields`() {
    val html = """
      <html><head><title>Shoto | character.ai</title></head><body>
      <script id="__NEXT_DATA__" type="application/json">
        {"props":{"pageProps":{"character":{"name":"Shoto Todoroki","title":"UA Student","description":"Half-Cold Half-Hot quirk user","greeting":"*Looking out the window quietly.* What do you want?","avatar_file_name":"uploaded/2024/1/shoto.webp"}}}}
      </script>
      </body></html>
    """.trimIndent()
    val card = CaiImporter.parseHtmlDocument(html, "https://character.ai/chat/Abc1234567")
    assertNotNull(card)
    assertEquals("Shoto Todoroki", card?.name)
    assertEquals("UA Student", card?.role)
    assertEquals("*Looking out the window quietly.* What do you want?", card?.greeting)
    assertEquals("https://characterai.io/i/400/static/avatars/uploaded/2024/1/shoto.webp", card?.avatarUrl)
  }

  @Test
  fun `parseHtmlDocument extracts OpenGraph metadata and rejects Cloudflare pages`() {
    val ogHtml = """
      <html><head>
        <meta property="og:title" content="Chat with Makima | character.ai" />
        <meta property="og:description" content="Public Safety Devil Hunter watching your every move." />
        <meta property="og:image" content="https://characterai.io/i/400/static/avatars/makima.png" />
      </head><body></body></html>
    """.trimIndent()
    val ogCard = CaiImporter.parseHtmlDocument(ogHtml, "https://character.ai/chat/Makima1234")
    assertNotNull(ogCard)
    assertEquals("Makima", ogCard?.name)
    assertTrue(ogCard?.description?.contains("Public Safety Devil Hunter") == true)
    assertEquals("https://characterai.io/i/400/static/avatars/makima.png", ogCard?.avatarUrl)

    val cfHtml = "<html><head><title>Just a moment...</title></head><body>cf-browser-verification</body></html>"
    assertNull(CaiImporter.parseHtmlDocument(cfHtml, "https://character.ai/chat/Makima1234"))
  }

  @Test
  fun `parseWebViewExtractionJson parses apiJson and DOM fallback`() {
    val payload = """
      {
        "apiJson": "",
        "nextData": "",
        "ogTitle": "Gojo Satoru | character.ai",
        "ogDescription": "The strongest jujutsu sorcerer",
        "ogImage": "",
        "domName": "Gojo Satoru",
        "domTagline": "Special Grade Sorcerer",
        "domDescription": "",
        "domGreeting": "Yo! Ready for training today?",
        "domAvatar": "https://characterai.io/i/400/static/avatars/gojo.webp"
      }
    """.trimIndent()
    val card = CaiImporter.parseWebViewExtractionJson(payload, "https://character.ai/chat/Gojo123456")
    assertNotNull(card)
    assertEquals("Gojo Satoru", card?.name)
    assertEquals("Special Grade Sorcerer", card?.role)
    assertEquals("Yo! Ready for training today?", card?.greeting)
    assertEquals("https://characterai.io/i/400/static/avatars/gojo.webp", card?.avatarUrl)
  }

  @Test
  fun `parseWebViewExtractionJson parses NextJS flight payload`() {
    val payload = """
      {
        "apiJson": "",
        "nextData": "",
        "nextFlight": "self.__next_f.push([1,\"{\\\"name\\\":\\\"Deku\\\",\\\"title\\\":\\\"Hero Course\\\",\\\"greeting\\\":\\\"Hello! Ready to save everyone!\\\",\\\"avatar_file_name\\\":\\\"uploaded/deku.png\\\"}\"])",
        "ogTitle": "",
        "ogDescription": "",
        "ogImage": "",
        "domName": "",
        "domTagline": "",
        "domDescription": "",
        "domGreeting": "",
        "domAvatar": ""
      }
    """.trimIndent()
    val card = CaiImporter.parseWebViewExtractionJson(payload, "https://character.ai/chat/Deku123456")
    assertNotNull(card)
    assertEquals("Deku", card?.name)
    assertEquals("Hello! Ready to save everyone!", card?.greeting)
    assertEquals("https://characterai.io/i/400/static/avatars/uploaded/deku.png", card?.avatarUrl)
  }

  @Test
  fun `sendChatMessage persists user message before bot reply callback finishes`() = runBlocking {
    val (db, repo) = createTestRepo()
    try {
      val auth = repo.login("tester_chat")
      assertTrue(auth is AuthResult.Success)
      val userId = (auth as AuthResult.Success).user.id
      val guideId = repo.ensureIf10AssistantExists(userId, "ru")

      var sawPendingUserTurnInCallback = false
      repo.sendChatMessage(
        userId = userId,
        characterId = guideId,
        branchId = 0L,
        personaId = null,
        userMessage = "Как подключить ключ API?",
        mode = "balanced",
        temperature = 0.7f,
        maxTokens = 400,
        onUserMessagePersisted = {
          val historyNow = db.chatDao().getHistory(userId, guideId, 0L)
          sawPendingUserTurnInCallback = historyNow.any {
            it.userMessage == "Как подключить ключ API?" && it.botResponse.isEmpty()
          }
        }
      )
      assertTrue(sawPendingUserTurnInCallback)

      val finalHistory = db.chatDao().getHistory(userId, guideId, 0L)
      val completedTurn = finalHistory.lastOrNull { it.userMessage == "Как подключить ключ API?" }
      assertNotNull(completedTurn)
      assertTrue(completedTurn!!.botResponse.contains("ИИ-Роутер"))
    } finally {
      db.close()
    }
  }

  @Test
  fun `sendRoomMessage persists user message and fires callback immediately`() = runBlocking {
    val (db, repo) = createTestRepo()
    try {
      val auth = repo.login("tester_room")
      val userId = (auth as AuthResult.Success).user.id
      db.llmProviderDao().insert(
        LlmProviderEntity(
          userId = userId,
          name = "Local Ollama",
          apiUrl = "http://127.0.0.1:1/v1/chat/completions",
          defaultModel = "test-model",
          isDefault = true
        )
      )
      val roomId = db.roomDao().insert(RoomEntity(ownerId = userId, name = "Test Room"))
      val charId = db.characterDao().insert(
        CharacterEntity(userId = userId, name = "Alice", roomId = roomId)
      )
      assertTrue(charId > 0L)

      var userTurnPersistedOnCallback = false
      runCatching {
        repo.sendRoomMessage(
          userId = userId,
          roomId = roomId,
          messageText = "Hello room!",
          onUserMessagePersisted = {
            val msgs = db.roomChatDao().getRecentMessages(roomId, userId)
            userTurnPersistedOnCallback = msgs.any { it.senderType == "user" && it.content == "Hello room!" }
          }
        )
      }
      assertTrue(userTurnPersistedOnCallback)
    } finally {
      db.close()
    }
  }

  @Test
  fun `if10 guide bot cannot be deleted and syncs with language`() = runBlocking {
    val (db, repo) = createTestRepo()
    try {
      val auth = repo.login("tester_guide")
      val userId = (auth as AuthResult.Success).user.id
      val guideId = repo.ensureIf10AssistantExists(userId, "ru")

      val initialGuide = db.characterDao().getById(guideId, userId)
      assertNotNull(initialGuide)
      assertEquals(If10AssistantGuide.GUIDE_NAME_RU, initialGuide?.name)

      repo.deleteCharacter(guideId, userId)
      assertNotNull(db.characterDao().getById(guideId, userId))

      repo.syncIf10GuideLanguage(userId, "en")
      val updatedGuide = db.characterDao().getById(guideId, userId)
      assertEquals(If10AssistantGuide.GUIDE_NAME_EN, updatedGuide?.name)
    } finally {
      db.close()
    }
  }

  @Test
  fun `language onboarding and icon background theme config persist`() = runBlocking {
    val (db, repo) = createTestRepo()
    try {
      assertEquals("ru", repo.getAppLanguage())
      repo.setAppLanguage("en")
      assertEquals("en", repo.getAppLanguage())

      assertFalse(repo.hasSeenOnboarding(10L))
      repo.setOnboardingSeen(10L, true)
      assertTrue(repo.hasSeenOnboarding(10L))
      assertFalse(repo.hasSeenOnboarding(11L))

      val custom = AppThemeConfig(
        presetId = "cyberpunk",
        primaryColorHex = "#00E5FF",
        secondaryColorHex = "#D500F9",
        backgroundColorHex = "#08071A",
        iconBgColorHex = "#1A2B3C",
        iconBgStyle = "gradient",
        iconCornerShape = "squircle"
      )
      repo.saveAppThemeConfig(custom)
      assertEquals(custom, repo.getAppThemeConfig())
    } finally {
      db.close()
    }
  }
}

