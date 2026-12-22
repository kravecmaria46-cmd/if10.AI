package com.example

import com.example.data.ai.If10AssistantGuide
import com.example.data.ai.LlmRouter
import com.example.data.local.CaiImporter
import com.example.data.local.CharacterEntity
import com.example.data.local.LlmTaskType
import com.example.data.local.WorldMode
import com.example.data.security.SecureKeyStore
import com.example.ui.i18n.localizedMoodLabel
import com.example.ui.i18n.localizedShortTitle
import com.example.ui.i18n.localizedSubtitle
import com.example.ui.i18n.localizedTitle
import com.example.ui.i18n.trFor
import com.example.ui.theme.AppThemeConfig
import com.example.ui.theme.THEME_PRESETS
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun sanitizeApiKey_stripsBearerQuotesAndWhitespace() {
    assertEquals("sk-test-123", SecureKeyStore.sanitizeApiKey("  Bearer sk-test-123 \n"))
    assertEquals("sk-test-123", SecureKeyStore.sanitizeApiKey("bearer \"sk-test-123\""))
    assertEquals("sk-or-v1-abc", SecureKeyStore.sanitizeApiKey("  'sk-or-v1-abc' "))
    assertEquals("", SecureKeyStore.sanitizeApiKey("   \n\t  "))
  }

  @Test
  fun validateAndNormalizeChatUrl_handlesBaseDomainsAndKnownProviders() {
    assertEquals(
      "https://polza.ai/api/v1/chat/completions",
      LlmRouter.validateAndNormalizeChatUrl("polza.ai")
    )
    assertEquals(
      "https://polza.ai/api/v1/chat/completions",
      LlmRouter.validateAndNormalizeChatUrl("https://polza.ai/api/")
    )
    assertEquals(
      "https://openrouter.ai/api/v1/chat/completions",
      LlmRouter.validateAndNormalizeChatUrl("https://openrouter.ai/api/v1/models")
    )
    assertEquals(
      "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
      LlmRouter.validateAndNormalizeChatUrl("https://generativelanguage.googleapis.com/v1beta")
    )
    assertEquals(
      "https://api.groq.com/openai/v1/chat/completions",
      LlmRouter.validateAndNormalizeChatUrl("https://api.groq.com")
    )
    assertEquals(
      "https://api.openai.com/v1/chat/completions",
      LlmRouter.validateAndNormalizeChatUrl("https://api.openai.com/v1/responses")
    )
    assertEquals(
      "http://10.0.2.2:11434/v1/chat/completions",
      LlmRouter.validateAndNormalizeChatUrl("10.0.2.2:11434/v1")
    )
    assertTrue(LlmRouter.isLocalKeylessUrl("10.0.2.2:11434/v1"))
    assertFalse(LlmRouter.isLocalKeylessUrl("https://polza.ai/api/v1/chat/completions"))
  }

  @Test
  fun deriveModelsUrl_preservesPrefix() {
    assertEquals(
      "https://polza.ai/api/v1/models",
      LlmRouter.deriveModelsUrl("https://polza.ai/api/v1/chat/completions")
    )
    assertEquals(
      "https://generativelanguage.googleapis.com/v1beta/openai/models",
      LlmRouter.deriveModelsUrl("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions")
    )
  }

  @Test
  fun extractCaiLinkInfo_supportsAllCaiUrlVariantsAndShareText() {
    val chatLink = CaiImporter.extractCaiLinkInfo("https://character.ai/chat/AbCdEf123456")
    assertNotNull(chatLink)
    assertEquals("AbCdEf123456", chatLink?.externalId)
    assertEquals("https://character.ai/chat/AbCdEf123456", chatLink?.normalizedUrl)

    val shortC = CaiImporter.extractCaiLinkInfo("c.ai/c/XyZ987654321")
    assertNotNull(shortC)
    assertEquals("XyZ987654321", shortC?.externalId)
    assertEquals("https://c.ai/c/XyZ987654321", shortC?.normalizedUrl)

    val betaQuery = CaiImporter.extractCaiLinkInfo("https://beta.character.ai/chat2?char=CharId998877")
    assertNotNull(betaQuery)
    assertEquals("CharId998877", betaQuery?.externalId)
    assertEquals("", betaQuery?.slugHint)

    val slugLink = CaiImporter.extractCaiLinkInfo("Пообщайся с героем: https://character.ai/character/author/shoto-todoroki")
    assertNotNull(slugLink)
    assertEquals("Shoto Todoroki", slugLink?.slugHint)

    val shareLink = CaiImporter.extractCaiLinkInfo("https://share.character.ai/Wv9R/abc123def")
    assertNotNull(shareLink)
    assertTrue(CaiImporter.isCaiUrl("share.character.ai/Wv9R/abc123def"))

    assertFalse(CaiImporter.isCaiUrl("{\"name\":\"Test\"}"))
  }

  @Test
  fun parse_betaChat2UrlDoesNotProduceChat2StubName() {
    val card = CaiImporter.parse("https://beta.character.ai/chat2?char=abc123xyz")
    assertNotNull(card)
    assertNotEquals("Chat2", card?.name)
    assertEquals("Персонаж Character.AI", card?.name)
  }

  @Test
  fun themePresets_haveAtLeastEighteenUniqueBilingualPresets() {
    assertTrue(THEME_PRESETS.size >= 18)
    assertEquals(THEME_PRESETS.size, THEME_PRESETS.map { it.id }.distinct().size)
    THEME_PRESETS.forEach { preset ->
      assertTrue(preset.title.isNotBlank())
      assertTrue(preset.titleEn.isNotBlank())
      assertEquals(preset.titleEn, preset.localizedTitle("en"))
      assertEquals(preset.title, preset.localizedTitle("ru"))
    }
  }

  @Test
  fun appThemeConfig_hasExpectedIconBackgroundDefaults() {
    val config = AppThemeConfig()
    assertEquals("", config.iconBgColorHex)
    assertEquals("tinted", config.iconBgStyle)
    assertEquals("rounded", config.iconCornerShape)
  }

  @Test
  fun if10AssistantGuide_identificationAndBilingualOfflineAnswersWork() {
    val guideChar = If10AssistantGuide.buildDefaultCharacter(userId = 1L, language = "en")
    val normalChar = CharacterEntity(userId = 1L, name = "Hero", keyTraits = "brave")

    assertTrue(If10AssistantGuide.isSystemIf10Guide(guideChar))
    assertFalse(If10AssistantGuide.isSystemIf10Guide(normalChar))
    assertFalse(If10AssistantGuide.isSystemIf10Guide(null))
    assertEquals(If10AssistantGuide.GUIDE_NAME_EN, guideChar.name)

    val ruKeyHelp = If10AssistantGuide.answerOffline("Как подключить api ключ?", "ru", hasMissingKeyProvider = true)
    assertTrue(ruKeyHelp.contains("ИИ-Роутер"))
    assertTrue(ruKeyHelp.contains("уже добавлен провайдер"))

    val enThemeHelp = If10AssistantGuide.answerOffline("How to change icon background theme?", "en")
    assertTrue(enThemeHelp.contains("18 themes"))
    assertTrue(enThemeHelp.contains("Icon Background"))
  }

  @Test
  fun appStrings_bilingualHelpersReturnExpectedStrings() {
    assertEquals("Русский", trFor("ru", "Русский", "English"))
    assertEquals("English", trFor("en", "Русский", "English"))
    assertEquals("Story", WorldMode.STORY.localizedShortTitle("en"))
    assertEquals("Песочница", WorldMode.SANDBOX.localizedShortTitle("ru"))
    assertEquals("Warm", localizedMoodLabel("Тёплый", "en"))
    assertEquals("Спокойный", localizedMoodLabel("Спокойный", "ru"))
    LlmTaskType.entries.forEach { task ->
      assertTrue(task.localizedTitle("en").isNotBlank())
      assertTrue(task.localizedSubtitle("en").isNotBlank())
    }
  }
}

