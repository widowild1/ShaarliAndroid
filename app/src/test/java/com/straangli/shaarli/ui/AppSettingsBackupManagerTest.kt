package com.straangli.shaarli.ui

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsBackupManagerTest {
    private fun sampleBundle() = AppSettingsBundle(
        instanceUrl = "https://shaarli.example.org",
        shaarliToken = "shaarli-secret",
        aiEngine = "https://api.openai.com/v1/chat/completions",
        aiVersion = "gpt-4o-mini",
        aiToken = "ai-secret",
        defaultPrivateLinks = true,
        cacheAllMode = true,
        autoDateTagEnabled = true,
        autoDateTagPattern = "yyyy-MM-dd",
        hiddenTagEnabled = true,
        hiddenTagName = "archive",
        appLanguage = "fr"
    )

    @Test
    fun exportWithoutSecretsOmitsTokensAndMarksThemAbsent() {
        val json = AppSettingsBackupManager.exportJson(sampleBundle())
        val root = JSONObject(json)

        assertFalse(json.contains("shaarli-secret"))
        assertFalse(json.contains("ai-secret"))
        assertFalse(root.getJSONObject("instance").has("token"))
        assertFalse(root.getJSONObject("ai").has("token"))
        assertEquals(3, root.getInt("version"))

        val imported = AppSettingsBackupManager.importJson(json).getOrThrow()
        assertFalse(imported.shaarliTokenPresent)
        assertFalse(imported.aiTokenPresent)
        assertEquals("", imported.shaarliToken)
        assertEquals("", imported.aiToken)
    }

    @Test
    fun exportWithoutSecretsRoundTripsAllSettings() {
        val original = sampleBundle()
        val imported = AppSettingsBackupManager.importJson(
            AppSettingsBackupManager.exportJson(original)
        ).getOrThrow()

        assertEquals(
            original.copy(
                shaarliToken = "",
                aiToken = "",
                shaarliTokenPresent = false,
                aiTokenPresent = false
            ),
            imported
        )
    }

    @Test
    fun exportWithExplicitSecretsRoundTripsAllFields() {
        val original = sampleBundle()
        val json = AppSettingsBackupManager.exportJson(original, includeSecrets = true)

        assertTrue(json.contains("shaarli-secret"))
        assertTrue(json.contains("ai-secret"))
        assertEquals(original, AppSettingsBackupManager.importJson(json).getOrThrow())
    }

    @Test
    fun explicitEmptySecretsAreDifferentFromAbsentSecrets() {
        val original = sampleBundle().copy(shaarliToken = "", aiToken = "")
        val json = AppSettingsBackupManager.exportJson(original, includeSecrets = true)
        val imported = AppSettingsBackupManager.importJson(json).getOrThrow()

        assertTrue(imported.shaarliTokenPresent)
        assertTrue(imported.aiTokenPresent)
        assertEquals("", imported.shaarliToken)
        assertEquals("", imported.aiToken)
    }

    @Test
    fun versionOneBackupRemainsImportable() {
        val raw = """
            {
              "format": "shaarli_android_app_settings",
              "version": 1,
              "instance": {
                "url": "https://v1.shaarli.example.org",
                "token": "v1-shaarli-token"
              },
              "ai": {
                "engine": "https://api.openai.com/v1/chat/completions",
                "version": "gpt-4o-mini",
                "token": "v1-ai-token"
              }
            }
        """.trimIndent()

        val imported = AppSettingsBackupManager.importJson(raw).getOrThrow()
        assertEquals("https://v1.shaarli.example.org", imported.instanceUrl)
        assertEquals("v1-shaarli-token", imported.shaarliToken)
        assertEquals("v1-ai-token", imported.aiToken)
    }

    @Test
    fun versionTwoBackupRemainsImportable() {
        val raw = """
            {
              "format": "shaarli_android_app_settings",
              "version": 2,
              "instance": {
                "url": "https://old.shaarli.example.org",
                "token": "old-shaarli-token"
              },
              "ai": {
                "engine": "https://api.mistral.ai/v1/chat/completions",
                "version": "mistral-small-latest",
                "token": "old-ai-token"
              },
              "preferences": {
                "default_private_links": true,
                "hidden_tag_enabled": true,
                "hidden_tag_name": "#archive"
              }
            }
        """.trimIndent()

        val imported = AppSettingsBackupManager.importJson(raw).getOrThrow()
        assertEquals("https://old.shaarli.example.org", imported.instanceUrl)
        assertEquals("old-shaarli-token", imported.shaarliToken)
        assertEquals("old-ai-token", imported.aiToken)
        assertEquals("archive", imported.hiddenTagName)
        assertTrue(imported.hiddenTagEnabled)
        assertTrue(imported.shaarliTokenPresent)
        assertTrue(imported.aiTokenPresent)
    }

    @Test
    fun legacyFlatBackupRemainsImportable() {
        val raw = """
            {
              "instanceUrl": "legacy.shaarli.example.org",
              "shaarliToken": "legacy-shaarli-token",
              "aiEngine": "http://localhost:11434/v1/chat/completions",
              "aiVersion": "llama3.2",
              "aiToken": "legacy-ai-token",
              "hiddenTagEnabled": true,
              "hiddenTagName": "#brouillon"
            }
        """.trimIndent()

        val imported = AppSettingsBackupManager.importJson(raw).getOrThrow()
        assertEquals("https://legacy.shaarli.example.org", imported.instanceUrl)
        assertEquals("legacy-shaarli-token", imported.shaarliToken)
        assertEquals("legacy-ai-token", imported.aiToken)
        assertEquals("brouillon", imported.hiddenTagName)
        assertTrue(imported.hiddenTagEnabled)
    }

    @Test
    fun minimalAndTruncatedCurrentBackupsAreRejected() {
        val minimal = """
            {"format":"shaarli_android_app_settings","version":3}
        """.trimIndent()
        val truncated = """
            {
              "format":"shaarli_android_app_settings",
              "version":3,
              "instance":{"url":"https://shaarli.example.org"},
              "ai":{"engine":"https://api.openai.com/v1/chat/completions","version":"gpt-4o-mini"},
              "preferences":{"default_private_links":true}
        """.trimIndent()

        assertTrue(AppSettingsBackupManager.importJson(minimal).isFailure)
        assertTrue(AppSettingsBackupManager.importJson(truncated).isFailure)
    }

    @Test
    fun currentBackupRejectsMissingSectionsAndRequiredFields() {
        val sections = listOf("instance", "ai", "preferences")
        for (section in sections) {
            val root = JSONObject(AppSettingsBackupManager.exportJson(sampleBundle()))
            root.remove(section)
            assertTrue(
                "Section $section should be required",
                AppSettingsBackupManager.importJson(root.toString()).isFailure
            )
        }

        val requiredFields = listOf(
            "instance" to "url",
            "ai" to "engine",
            "ai" to "version",
            "preferences" to "default_private_links",
            "preferences" to "cache_all_mode",
            "preferences" to "auto_date_tag_enabled",
            "preferences" to "auto_date_tag_pattern",
            "preferences" to "hidden_tag_enabled",
            "preferences" to "hidden_tag_name",
            "preferences" to "app_language"
        )
        for ((section, field) in requiredFields) {
            val root = JSONObject(AppSettingsBackupManager.exportJson(sampleBundle()))
            root.getJSONObject(section).remove(field)
            assertTrue(
                "Field $section.$field should be required",
                AppSettingsBackupManager.importJson(root.toString()).isFailure
            )
        }
    }

    @Test
    fun invalidFormatVersionUrlAndFieldTypesAreRejected() {
        val invalidFormat = AppSettingsBackupManager.importJson(
            """{"format":"another_format","version":3}"""
        )
        val invalidVersion = AppSettingsBackupManager.importJson(
            """{"format":"shaarli_android_app_settings","version":99}"""
        )
        val missingFormat = AppSettingsBackupManager.importJson(
            """{"version":3,"instance":{"url":"https://shaarli.example.org"}}"""
        )
        val missingVersion = AppSettingsBackupManager.importJson(
            """{"format":"shaarli_android_app_settings","instance":{"url":"https://shaarli.example.org"}}"""
        )
        val invalidUrl = AppSettingsBackupManager.importJson(
            """{"format":"shaarli_android_app_settings","version":3,"instance":{"url":"not-a-url"}}"""
        )
        val invalidField = AppSettingsBackupManager.importJson(
            """{"format":"shaarli_android_app_settings","version":3,"preferences":{"cache_all_mode":"yes"}}"""
        )

        assertTrue(invalidFormat.isFailure)
        assertTrue(invalidVersion.isFailure)
        assertTrue(missingFormat.isFailure)
        assertTrue(missingVersion.isFailure)
        assertTrue(invalidUrl.isFailure)
        assertTrue(invalidField.isFailure)
    }
}
