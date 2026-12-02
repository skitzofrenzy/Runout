package com.runout.app.storage

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

private const val SETUP_PREFS_NAME: String = "runout_setup_prefs"

@Composable
actual fun rememberSetupPreferencesStore(): SetupPreferencesStore {
    val appContext = LocalContext.current.applicationContext
    return remember(appContext) {
        val prefs = appContext.getSharedPreferences(SETUP_PREFS_NAME, Context.MODE_PRIVATE)
        object : SetupPreferencesStore {
            override fun load(): SavedSetupPreferences? {
                if (!prefs.contains(SavedSetupPreferences.KEY_SETUP_COMPLETED)) return null
                val map = buildMap {
                    for (key in SavedSetupPreferences.ALL_KEYS + SavedSetupPreferences.LEGACY_KEYS) {
                        prefs.getString(key, null)?.let { put(key, it) }
                    }
                }
                val (preferences, didMigrate) = SavedSetupPreferences.migrateIfNeeded(map) ?: return null
                if (didMigrate) {
                    save(preferences)
                }
                return preferences
            }

            override fun save(preferences: SavedSetupPreferences) {
                val editor = prefs.edit()
                val encoded = preferences.toKeyValueMap()
                for ((key, value) in encoded) {
                    editor.putString(key, value)
                }
                for (key in SavedSetupPreferences.LEGACY_KEYS) {
                    editor.remove(key)
                }
                // Optional values left out of the map (no speed preference, plan length by skill) are cleared.
                for (key in SavedSetupPreferences.ALL_KEYS) {
                    if (key !in encoded) editor.remove(key)
                }
                editor.apply()
            }

            override fun loadAcceptedTermsVersion(): String? {
                if (prefs.getString(TermsAcceptanceKeys.KEY_TERMS_ACCEPTED, null) != "true") return null
                return prefs.getString(TermsAcceptanceKeys.KEY_TERMS_VERSION, null)
            }

            override fun saveAcceptedTermsVersion(version: String) {
                prefs.edit()
                    .putString(TermsAcceptanceKeys.KEY_TERMS_ACCEPTED, "true")
                    .putString(TermsAcceptanceKeys.KEY_TERMS_VERSION, version)
                    .apply()
            }

            override fun loadWorkingTableJson(): String? = prefs.getString(WorkingTableKeys.KEY_WORKING_TABLE, null)

            override fun saveWorkingTableJson(json: String?) {
                val editor = prefs.edit()
                if (json == null) {
                    editor.remove(WorkingTableKeys.KEY_WORKING_TABLE)
                } else {
                    editor.putString(WorkingTableKeys.KEY_WORKING_TABLE, json)
                }
                editor.apply()
            }

            override fun loadPathChipPositionText(): String? = prefs.getString(PathChipKeys.KEY_PATH_CHIP_POSITION, null)

            override fun savePathChipPositionText(text: String?) {
                val editor = prefs.edit()
                if (text == null) {
                    editor.remove(PathChipKeys.KEY_PATH_CHIP_POSITION)
                } else {
                    editor.putString(PathChipKeys.KEY_PATH_CHIP_POSITION, text)
                }
                editor.apply()
            }

            override fun loadPracticeStageText(): String? = prefs.getString(PracticeStageKeys.KEY_PRACTICE_STAGE, null)

            override fun savePracticeStageText(text: String?) {
                val editor = prefs.edit()
                if (text == null) {
                    editor.remove(PracticeStageKeys.KEY_PRACTICE_STAGE)
                } else {
                    editor.putString(PracticeStageKeys.KEY_PRACTICE_STAGE, text)
                }
                editor.apply()
            }
        }
    }
}
