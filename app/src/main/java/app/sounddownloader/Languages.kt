package app.sounddownloader

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** A user interface language: its code and its own name. */
data class Language(val code: String, val nativeName: String)

object Languages {
    val all = listOf(
        Language("de", "Deutsch"),
        Language("en", "English"),
        Language("zh", "中文（普通话）"),
        Language("hi", "हिन्दी"),
        Language("es", "Español"),
        Language("fr", "Français"),
        Language("ar", "العربية الفصحى"),
        Language("bn", "বাংলা"),
        Language("pt", "Português"),
        Language("ru", "Русский"),
        Language("ur", "اردو"),
    )

    fun byCode(code: String): Language = all.firstOrNull { it.code == code } ?: all.first { it.code == "en" }

    /** A context whose resources, number format and text direction belong to [code]. */
    fun wrap(context: Context, code: String): Context {
        val locale = if (code == "zh") Locale.SIMPLIFIED_CHINESE else Locale.forLanguageTag(code)
        // Only the language is fixed; size, rotation and dark mode keep following the device.
        val config = Configuration()
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return context.createConfigurationContext(config)
    }
}
