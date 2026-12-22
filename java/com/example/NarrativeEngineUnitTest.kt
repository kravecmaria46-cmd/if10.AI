package com.example

import com.example.data.ai.NarrativeEngine
import com.example.data.ai.NarrativeIntensity
import com.example.data.ai.NarrativeModule
import com.example.data.ai.NarrativeSettings
import com.example.data.ai.NarrativeStyle
import com.example.data.ai.PromptComposer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrativeEngineUnitTest {

    @Test
    fun defaultsMatchV1Specification() {
        val d = NarrativeSettings.DEFAULT
        assertTrue(d.enabled)
        assertEquals(NarrativeStyle.ADAPTIVE.id, d.style)
        assertEquals(NarrativeIntensity.MAXIMUM.id, d.intensity)
        assertEquals(NarrativeSettings.CHARACTER_VOICE_MODE, d.characterVoice)
        NarrativeModule.entries.forEach { module ->
            assertTrue("Expected module ${module.id} enabled by default", d.isModuleEnabled(module))
        }
        assertEquals(6, d.enabledModulesCount())
        assertEquals("ADAPTIVE • MAXIMUM", d.summaryBadge())
    }

    @Test
    fun encodeDecodeRoundTripAndLegacyMigration() {
        val custom = NarrativeSettings(
            enabled = true,
            style = NarrativeStyle.DETAILED_ACTION.id,
            intensity = NarrativeIntensity.LOW.id,
            characterVoice = "CHARACTER",
            environmentDetail = true,
            actionDetail = false,
            emotionalDetail = true,
            sensoryDetail = false,
            spatialContinuity = true,
            antiCliche = false
        )
        val decoded = NarrativeSettings.decode(custom.encode())
        assertEquals(custom, decoded)
        assertEquals(3, decoded.enabledModulesCount())

        // Legacy ID migration from earlier version
        assertEquals(NarrativeStyle.RICH_LITERARY, NarrativeStyle.fromId("LITERARY"))
        assertEquals(NarrativeStyle.DETAILED_ACTION, NarrativeStyle.fromId("DETAILED"))
        assertEquals(NarrativeStyle.ADAPTIVE, NarrativeStyle.fromId("CINEMATIC"))

        val legacyEncoded = "enabled=true;style=LITERARY;intensity=RICH;environmentDescription=false;actionDescription=true;emotionalExpression=false;sensoryDetails=true"
        val migrated = NarrativeSettings.decode(legacyEncoded)
        assertEquals(NarrativeStyle.RICH_LITERARY.id, migrated.style)
        assertEquals(NarrativeIntensity.RICH.id, migrated.intensity)
        assertFalse(migrated.environmentDetail)
        assertTrue(migrated.actionDetail)
        assertFalse(migrated.emotionalDetail)
        assertTrue(migrated.sensoryDetail)
        assertTrue(migrated.spatialContinuity)
        assertTrue(migrated.antiCliche)

        // Invalid inputs fall back safely to defaults
        assertEquals(NarrativeSettings.DEFAULT, NarrativeSettings.decode(null))
        assertEquals(NarrativeSettings.DEFAULT, NarrativeSettings.decode(""))
        assertEquals(NarrativeSettings.DEFAULT, NarrativeSettings.decode("garbage=data;unknown=123"))

        val partial = NarrativeSettings.decode("style=UNKNOWN_STYLE;intensity=EXTREME;enabled=false")
        assertFalse(partial.enabled)
        assertEquals(NarrativeStyle.ADAPTIVE.id, partial.style)
        assertEquals(NarrativeIntensity.MAXIMUM.id, partial.intensity)
        assertEquals("OFF", partial.summaryBadge())
    }

    @Test
    fun disabledEngineProducesEmptyInstructionsAndKeepsBasePromptUntouched() {
        val disabled = NarrativeSettings.DEFAULT.copy(enabled = false)
        assertEquals("", NarrativeEngine.buildInstructions(disabled))

        val base = "BASE_SYSTEM_PROMPT\nCHARACTER_PROMPT"
        val composed = PromptComposer.composeSystemPrompt(
            baseCharacterAndContextPrompt = base,
            narrativeSettings = disabled
        )
        assertEquals(base, composed)
    }

    @Test
    fun allFourModesAreExclusiveAndIncludeCharacterVoice() {
        assertEquals(4, NarrativeStyle.entries.size)
        val seen = mutableSetOf<String>()
        NarrativeStyle.entries.forEach { style ->
            val prompt = NarrativeEngine.stylePrompt(style)
            assertTrue("Prompt for ${style.id} should be non-blank", prompt.isNotBlank())
            assertTrue("Prompt for ${style.id} must be unique", seen.add(prompt))

            val full = NarrativeEngine.buildInstructions(
                NarrativeSettings.DEFAULT.copy(style = style.id)
            )
            // Selected mode present
            assertTrue(full.contains("[РЕЖИМ ПОВЕСТВОВАНИЯ: ${style.id}]"))
            assertTrue(full.contains(prompt))
            // Mandatory Character Voice always preserved
            assertTrue(full.contains("ЧАСТЬ II. CHARACTER VOICE"))
            // No other modes leaked into prompt
            NarrativeStyle.entries.filter { it != style }.forEach { other ->
                assertFalse(
                    "Other mode ${other.id} must not appear when ${style.id} is selected",
                    full.contains("[РЕЖИМ ПОВЕСТВОВАНИЯ: ${other.id}]")
                )
            }
        }
    }

    @Test
    fun allFourIntensitiesAreIndependentFromStyle() {
        val seen = mutableSetOf<String>()
        NarrativeIntensity.entries.forEach { intensity ->
            val p = NarrativeEngine.intensityPrompt(intensity)
            assertTrue(p.contains("(${intensity.id})"))
            assertTrue("Intensity prompt for ${intensity.id} must be unique", seen.add(p))
        }

        val lowRich = NarrativeEngine.buildInstructions(
            NarrativeSettings.DEFAULT.copy(style = NarrativeStyle.RICH_LITERARY.id, intensity = NarrativeIntensity.LOW.id)
        )
        val maxRich = NarrativeEngine.buildInstructions(
            NarrativeSettings.DEFAULT.copy(style = NarrativeStyle.RICH_LITERARY.id, intensity = NarrativeIntensity.MAXIMUM.id)
        )
        assertNotEquals(lowRich, maxRich)
        assertTrue(lowRich.contains("НАСЫЩЕННОСТЬ (LOW)"))
        assertTrue(maxRich.contains("НАСЫЩЕННОСТЬ (MAXIMUM)"))
        assertTrue(lowRich.contains("[РЕЖИМ ПОВЕСТВОВАНИЯ: RICH_LITERARY]"))
        assertTrue(maxRich.contains("[РЕЖИМ ПОВЕСТВОВАНИЯ: RICH_LITERARY]"))
    }

    @Test
    fun disablingEachOptionalModuleOmitsItCompletely() {
        NarrativeModule.entries.forEach { disabledModule ->
            val settings = NarrativeSettings.DEFAULT.withModuleEnabled(disabledModule, false)
            val instructions = NarrativeEngine.buildInstructions(settings, compactForLocal = false)
            assertFalse(
                "Disabled module ${disabledModule.id} must be absent from prompt",
                instructions.contains("[${disabledModule.id}]")
            )
            // All other modules must still be present
            NarrativeModule.entries.filter { it != disabledModule }.forEach { enabled ->
                assertTrue(
                    "Enabled module ${enabled.id} should remain in prompt",
                    instructions.contains("[${enabled.id}]")
                )
            }
            // Mandatory blocks must remain even when optional modules are off
            assertTrue(instructions.contains("ЧАСТЬ II. CHARACTER VOICE"))
            assertTrue(instructions.contains("ЧАСТЬ V. СОХРАНЕНИЕ РОЛЕВОЙ ПЕРСПЕКТИВЫ"))
            assertTrue(instructions.contains("ЧАСТЬ VII. ПРИОРИТЕТЫ СИСТЕМЫ"))
        }
    }

    @Test
    fun compactForLocalReducesSizeWhileKeepingCharacterVoiceAndAntiGodmoding() {
        val full = NarrativeEngine.buildInstructions(NarrativeSettings.DEFAULT, compactForLocal = false)
        val compact = NarrativeEngine.buildInstructions(NarrativeSettings.DEFAULT, compactForLocal = true)
        assertTrue("Compact prompt should be shorter than full prompt", compact.length < full.length)
        assertTrue(compact.contains("CHARACTER VOICE"))
        assertTrue(compact.contains("Не управляй персонажем пользователя"))
        assertTrue(compact.contains("[РЕЖИМ ПОВЕСТВОВАНИЯ: ADAPTIVE]"))
        assertTrue(compact.contains("НАСЫЩЕННОСТЬ (MAXIMUM)"))
    }

    @Test
    fun promptComposerPreservesExactOrderWithoutDuplication() {
        val base = "IF10_BASE_INSTR\nCHARACTER_SYSTEM_PROMPT\nROLEPLAY_CONTEXT_BLOCK"
        val extra = "AUTONOMOUS_TURN_INSTRUCTION"
        val result = PromptComposer.composeSystemPrompt(
            baseCharacterAndContextPrompt = base,
            narrativeSettings = NarrativeSettings.DEFAULT,
            additionalInstructions = extra,
            compactForLocal = false
        )

        val idxBase = result.indexOf("IF10_BASE_INSTR")
        val idxChar = result.indexOf("CHARACTER_SYSTEM_PROMPT")
        val idxCtx = result.indexOf("ROLEPLAY_CONTEXT_BLOCK")
        val idxRole = result.indexOf("# ЧАСТЬ I. ГЛОБАЛЬНЫЙ СИСТЕМНЫЙ ПРОМПТ")
        val idxVoice = result.indexOf("# ЧАСТЬ II. CHARACTER VOICE")
        val idxStyle = result.indexOf("[РЕЖИМ ПОВЕСТВОВАНИЯ: ADAPTIVE]")
        val idxIntensity = result.indexOf("НАСЫЩЕННОСТЬ (MAXIMUM)")
        val idxPerspective = result.indexOf("# ЧАСТЬ V. СОХРАНЕНИЕ РОЛЕВОЙ ПЕРСПЕКТИВЫ")
        val idxContinuity = result.indexOf("# ЧАСТЬ VI. КОНТЕКСТ И НЕПРЕРЫВНОСТЬ ИСТОРИИ")
        val idxPriorities = result.indexOf("# ЧАСТЬ VII. ПРИОРИТЕТЫ СИСТЕМЫ")
        val idxAntiCliche = result.indexOf("# ЧАСТЬ VIII. ЗАПРЕТ НА ШАБЛОННУЮ ГЕНЕРАЦИЮ")
        val idxExtra = result.indexOf(extra)

        assertTrue(idxBase in 0 until idxChar)
        assertTrue(idxChar < idxCtx)
        assertTrue(idxCtx < idxRole)
        assertTrue(idxRole < idxVoice)
        assertTrue(idxVoice < idxStyle)
        assertTrue(idxStyle < idxIntensity)
        assertTrue(idxIntensity < idxPerspective)
        assertTrue(idxPerspective < idxContinuity)
        assertTrue(idxContinuity < idxPriorities)
        assertTrue(idxPriorities < idxAntiCliche)
        assertTrue(idxAntiCliche < idxExtra)

        // Verify zero duplication of core headers
        assertEquals(idxRole, result.lastIndexOf("# ЧАСТЬ I. ГЛОБАЛЬНЫЙ СИСТЕМНЫЙ ПРОМПТ"))
        assertEquals(idxVoice, result.lastIndexOf("# ЧАСТЬ II. CHARACTER VOICE"))
        assertEquals(idxStyle, result.lastIndexOf("[РЕЖИМ ПОВЕСТВОВАНИЯ: ADAPTIVE]"))
    }
}
