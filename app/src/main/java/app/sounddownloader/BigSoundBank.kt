package app.sounddownloader

import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipFile

/**
 * BigSoundBank asks scripts not to fetch its audio files one by one (robots.txt, ai.txt) and offers
 * another way for many sounds: mark them with the heart, then "Download favorites" in the account,
 * which builds one ZIP file. This class sets and removes the hearts in the user's own account. The
 * download itself is started by the user on the page of the site, see [BankPage].
 */
class BigSoundBank(private val web: Web, private val base: String = Site.BIGSOUNDBANK.home) {

    /** The heart of a sound page. [sent] is the number as the site writes it. */
    data class Heart(val sent: String, val type: String, val active: Boolean, val token: String, val pageUrl: String)

    suspend fun account(): Account {
        val page = web.page("$base/account/")
        return if (isSignedOut(Jsoup.parse(page.body, page.url))) Account.SignedOut else Account.SignedIn("")
    }

    /** Only the sign-in form counts: other password fields may belong to the settings of an account. */
    private fun isSignedOut(doc: Document) =
        doc.selectFirst("#form-connexion, form[action*='mode=connexion'], .favori-btn-login") != null

    suspend fun heart(item: SoundItem): Heart {
        val page = web.page(base + item.url.removePrefix(Site.BIGSOUNDBANK.home))
        val doc = Jsoup.parse(page.body, page.url)
        val hearts = doc.select(".favori-btn")
        if (hearts.any { it.hasClass("favori-btn-login") }) throw SiteException(Problem.LOGIN, "heart asks for sign-in")
        val heart = hearts.firstOrNull { sameNumber(it.attr("data-id"), item.id) }
            ?: throw SiteException(Problem.LAYOUT, "no heart for ${item.id}")
        return Heart(
            sent = heart.attr("data-id"),
            type = heart.attr("data-type"),
            active = heart.attr("data-fav") == "1" || heart.hasClass("active"),
            token = doc.selectFirst("meta[name=csrf-token]")?.attr("content").orEmpty(),
            pageUrl = page.url,
        )
    }

    /** Presses the heart; returns whether the sound is a favorite afterwards. */
    suspend fun press(heart: Heart): Boolean {
        val form = mapOf("action" to "toggle", "content_type" to heart.type, "content_id" to heart.sent, "csrf_token" to heart.token)
        val answer = web.page("$base/modules/favoris_api.php", referer = heart.pageUrl, form = form).body
        val json = runCatching { JSONObject(answer) }.getOrNull()
        if (json?.optBoolean("ok") != true) throw SiteException(Problem.LAYOUT, "heart: ${answer.take(120)}")
        return json.optBoolean("favorited")
    }

    companion object {
        fun sameNumber(a: String, b: String) = a.trimStart('0') == b.trimStart('0') && a.isNotEmpty()

        /** Names in ZIP files are UTF-8, or an old single-byte code page. */
        fun openZip(file: File): ZipFile =
            runCatching { ZipFile(file).also { zip -> zip.entries().asSequence().forEach { it.name } } }
                .getOrElse { ZipFile(file, Charset.forName("ISO-8859-1")) }

        private fun letters(text: String) = text.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

        /** Assigns the files of a ZIP to sounds: by number, then by title, then by exclusion. */
        fun match(names: List<String>, items: List<SoundItem>): Map<String, SoundItem> {
            val audio = names.filter { extension(it) in AUDIO }
            val result = LinkedHashMap<String, SoundItem>()
            fun free(item: SoundItem) = result.values.none { it.key == item.key }
            for (name in audio) {
                val numbers = Regex("""\d+""").findAll(name.substringAfterLast('/').substringBeforeLast('.')).map { it.value }
                items.firstOrNull { item -> free(item) && numbers.any { sameNumber(it, item.id) } }?.let { result[name] = it }
            }
            for (name in audio - result.keys) {
                val plain = letters(name.substringAfterLast('/').substringBeforeLast('.'))
                items.filter { free(it) && letters(it.title).length > 3 && letters(it.title) in plain }
                    .maxByOrNull { it.title.length }?.let { result[name] = it }
            }
            val rest = audio - result.keys
            val open = items.filter { free(it) }
            if (rest.size == 1 && open.size == 1) result[rest.single()] = open.single()
            return result
        }

        fun extension(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

        val AUDIO = setOf("wav", "mp3", "flac", "ogg", "m4a", "aac", "aif", "aiff", "bwf", "opus")
    }
}
