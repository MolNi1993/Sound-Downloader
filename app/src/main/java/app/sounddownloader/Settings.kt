package app.sounddownloader

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SettingsData(
    val language: String,
    val languageChosen: Boolean,
    /** Minutes of logging after every start of the app once the first 24 hours are over. */
    val logMinutes: Int,
    val logPermanent: Boolean,
    /** Tree address of a folder picked by the user, or null for the Downloads folder. */
    val folderUri: String?,
    val categoryFolders: Boolean,
    val bankFormat: String,
    val removeHearts: Boolean,
    /** Seconds between two sounds. */
    val pauseSeconds: Int,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val flow: StateFlow<SettingsData> = state
    val value: SettingsData get() = state.value

    /** Time of the very first start; the log is on for 24 hours from here. */
    val firstStart: Long = prefs.getLong("firstStart", 0L).takeIf { it > 0 }
        ?: System.currentTimeMillis().also { now -> prefs.edit { putLong("firstStart", now) } }

    private fun load() = SettingsData(
        language = prefs.getString("language", null) ?: BuildConfig.DEFAULT_LANGUAGE,
        languageChosen = prefs.getBoolean("languageChosen", !BuildConfig.ASK_LANGUAGE),
        logMinutes = prefs.getInt("logMinutes", 1),
        logPermanent = prefs.getBoolean("logPermanent", false),
        folderUri = prefs.getString("folderUri", null),
        categoryFolders = prefs.getBoolean("categoryFolders", true),
        bankFormat = prefs.getString("bankFormat", null) ?: "wav",
        removeHearts = prefs.getBoolean("removeHearts", true),
        pauseSeconds = prefs.getInt("pauseSeconds", 3).coerceIn(PAUSE_RANGE),
    )

    fun update(change: (SettingsData) -> SettingsData) {
        val next = change(state.value)
        prefs.edit {
            putString("language", next.language)
            putBoolean("languageChosen", next.languageChosen)
            putInt("logMinutes", next.logMinutes)
            putBoolean("logPermanent", next.logPermanent)
            putString("folderUri", next.folderUri)
            putBoolean("categoryFolders", next.categoryFolders)
            putString("bankFormat", next.bankFormat)
            putBoolean("removeHearts", next.removeHearts)
            putInt("pauseSeconds", next.pauseSeconds)
        }
        state.value = next
    }

    companion object {
        /** At least two seconds: Freesound allows 30 downloads a minute. */
        val PAUSE_RANGE = 2..30
        val LOG_MINUTES = 1..1440
        val BANK_FORMATS = listOf("wav", "mp3", "flac", "ogg", "m4a", "aac", "aiff", "bwf-en")
    }
}
