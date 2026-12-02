package com.runout.app.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSUserDefaults

private const val SETUP_KEY_PREFIX: String = "runout_setup_"

@Composable
actual fun rememberSetupPreferencesStore(): SetupPreferencesStore = remember {
    val defaults = NSUserDefaults.standardUserDefaults
    object : SetupPreferencesStore {
        override fun load(): SavedSetupPreferences? {
            if (defaults.objectForKey("$SETUP_KEY_PREFIX${SavedSetupPreferences.KEY_SETUP_COMPLETED}") == null) {
                return null
            }
            val map = buildMap {
                for (key in SavedSetupPreferences.ALL_KEYS + SavedSetupPreferences.LEGACY_KEYS) {
                    defaults.stringForKey("$SETUP_KEY_PREFIX$key")?.let { put(key, it) }
                }
            }
            val (preferences, didMigrate) = SavedSetupPreferences.migrateIfNeeded(map) ?: return null
            if (didMigrate) {
                save(preferences)
            }
            return preferences
        }

        override fun save(preferences: SavedSetupPreferences) {
            val encoded = preferences.toKeyValueMap()
            for ((key, value) in encoded) {
                defaults.setObject(value, forKey = "$SETUP_KEY_PREFIX$key")
            }
            for (key in SavedSetupPreferences.LEGACY_KEYS) {
                defaults.removeObjectForKey("$SETUP_KEY_PREFIX$key")
            }
            // Optional values left out of the map (no speed preference, plan length by skill) are cleared.
            for (key in SavedSetupPreferences.ALL_KEYS) {
                if (key !in encoded) defaults.removeObjectForKey("$SETUP_KEY_PREFIX$key")
            }
        }

        override fun loadAcceptedTermsVersion(): String? {
            val accepted = defaults.stringForKey("$SETUP_KEY_PREFIX${TermsAcceptanceKeys.KEY_TERMS_ACCEPTED}")
            if (accepted != "true") return null
            return defaults.stringForKey("$SETUP_KEY_PREFIX${TermsAcceptanceKeys.KEY_TERMS_VERSION}")
        }

        override fun saveAcceptedTermsVersion(version: String) {
            defaults.setObject("true", forKey = "$SETUP_KEY_PREFIX${TermsAcceptanceKeys.KEY_TERMS_ACCEPTED}")
            defaults.setObject(version, forKey = "$SETUP_KEY_PREFIX${TermsAcceptanceKeys.KEY_TERMS_VERSION}")
        }

        override fun loadWorkingTableJson(): String? =
            defaults.stringForKey("$SETUP_KEY_PREFIX${WorkingTableKeys.KEY_WORKING_TABLE}")

        override fun saveWorkingTableJson(json: String?) {
            if (json == null) {
                defaults.removeObjectForKey("$SETUP_KEY_PREFIX${WorkingTableKeys.KEY_WORKING_TABLE}")
            } else {
                defaults.setObject(json, forKey = "$SETUP_KEY_PREFIX${WorkingTableKeys.KEY_WORKING_TABLE}")
            }
        }

        override fun loadPathChipPositionText(): String? =
            defaults.stringForKey("$SETUP_KEY_PREFIX${PathChipKeys.KEY_PATH_CHIP_POSITION}")

        override fun savePathChipPositionText(text: String?) {
            if (text == null) {
                defaults.removeObjectForKey("$SETUP_KEY_PREFIX${PathChipKeys.KEY_PATH_CHIP_POSITION}")
            } else {
                defaults.setObject(text, forKey = "$SETUP_KEY_PREFIX${PathChipKeys.KEY_PATH_CHIP_POSITION}")
            }
        }

        override fun loadPracticeStageText(): String? =
            defaults.stringForKey("$SETUP_KEY_PREFIX${PracticeStageKeys.KEY_PRACTICE_STAGE}")

        override fun savePracticeStageText(text: String?) {
            if (text == null) {
                defaults.removeObjectForKey("$SETUP_KEY_PREFIX${PracticeStageKeys.KEY_PRACTICE_STAGE}")
            } else {
                defaults.setObject(text, forKey = "$SETUP_KEY_PREFIX${PracticeStageKeys.KEY_PRACTICE_STAGE}")
            }
        }
    }
}
