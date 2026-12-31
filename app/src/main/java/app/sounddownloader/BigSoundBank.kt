package app.sounddownloader

import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.File
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipFile

/**
 * BigSoundBank asks scripts not to fetch its audio files one by one (robots.txt, ai.txt) and offers
 * another way for many sounds: mark them with the heart, then "Download favorites" in the account,
 * which builds one ZIP file. This class does exactly those steps in the user's own account. It never
 * uses the download button of a single sound and never loads single files from /UPLOAD/.
 */
class BigSoundBank(private val http: Http, private val base: String = Site.BIGSOUNDBANK.home) {

    /** The heart of a sound page. [sent] is the number as the site writes it. */
    data class Heart(val sent: String, val type: String, val active: Boolean, val token: String, val pageUrl: String)

    class DownloadForm(val action: String, val fields: Map<String, String>, val formats: List<String>)

    suspend fun account(): Account {
        val page = http.page("$base/account/")
        return if (isSignedOut(Jsoup.parse(page.body, page.url.toString()))) Account.SignedOut else Account.SignedIn("")
    }

    /** Only the sign-in form counts: other password fields may belong to the settings of an account. */
    private fun isSignedOut(doc: Document) =
        doc.selectFirst("#form-connexion, form[action*='mode=connexion'], .favori-btn-login") != null

    suspend fun heart(item: SoundItem): Heart {
        val page = http.page(base + item.url.removePrefix(Site.BIGSOUNDBANK.home))
        val doc = Jsoup.parse(page.body, page.url.toString())
        val hearts = doc.select(".favori-btn")
        if (hearts.any { it.hasClass("favori-btn-login") }) throw SiteException(Problem.LOGIN, "heart asks for sign-in")
        val heart = hearts.firstOrNull { sameNumber(it.attr("data-id"), item.id) }
            ?: throw SiteException(Problem.LAYOUT, "no heart for ${item.id}")
        return Heart(
            sent = heart.attr("data-id"),
            type = heart.attr("data-type"),
            active = heart.attr("data-fav") == "1" || heart.hasClass("active"),
            token = doc.selectFirst("meta[name=csrf-token]")?.attr("content").orEmpty(),
            pageUrl = page.url.toString(),
        )
    }

    /** Presses the heart; returns whether the sound is a favorite afterwards. */
    suspend fun press(heart: Heart): Boolean {
        val form = FormBody.Builder().add("action", "toggle").add("content_type", heart.type)
            .add("content_id", heart.sent).add("csrf_token", heart.token).build()
        val answer = http.page("$base/modules/favoris_api.php", referer = heart.pageUrl, body = form).body
        val json = runCatching { JSONObject(answer) }.getOrNull()
        if (json?.optBoolean("ok") != true) throw SiteException(Problem.LAYOUT, "heart: ${answer.take(120)}")
        return json.optBoolean("favorited")
    }

    /** Finds the "Download favorites" form of the account and fills it in for [numbers] only. */
    suspend fun favoritesForm(numbers: List<String>, format: String): DownloadForm {
        val page = http.page("$base/account/")
        val doc = Jsoup.parse(page.body, page.url.toString())
        if (isSignedOut(doc)) throw SiteException(Problem.LOGIN, "account page")
        findForm(doc, numbers, format)?.let { return it }
        // Should the list ever move to a page of its own, follow the link to it once.
        val link = doc.select("a[href*=favori]").map { it.absUrl("href") }
            .firstOrNull { it.startsWith(base) && it != page.url.toString() }
        if (link != null) {
            val second = http.page(link)
            findForm(Jsoup.parse(second.body, second.url.toString()), numbers, format)?.let { return it }
        }
        throw SiteException(Problem.LAYOUT, "no favorites form")
    }

    fun findForm(doc: Document, numbers: List<String>, format: String): DownloadForm? {
        val form = doc.selectFirst("form#favoris-download-form")
            ?: doc.select("form").firstOrNull { it.selectFirst("input[name=files]") != null }
            ?: return null
        val formats = form.select("select[name=format] option").map { it.attr("value") }
        val fields = LinkedHashMap<String, String>()
        form.select("input[name], button[name]").forEach { field: Element -> fields[field.attr("name")] = field.attr("value") }
        fields["files"] = numbers.joinToString(",")
        fields["format"] = if (format in formats || formats.isEmpty()) format else formats.first()
        val action = form.absUrl("action").ifEmpty { doc.location() }
        if (action.toHttpUrl().host != base.toHttpUrl().host) throw SiteException(Problem.LAYOUT, "form leads elsewhere")
        return DownloadForm(action, fields, formats)
    }

    suspend fun download(form: DownloadForm, target: File, onProgress: (Long, Long?) -> Unit): Downloaded {
        val body = FormBody.Builder().apply { form.fields.forEach { (k, v) -> add(k, v) } }.build()
        return http.download(form.action, target, referer = "$base/account/", body = body, onProgress = onProgress) { page ->
            // The site may show a page first that then starts the download.
            val next = nextAddress(page) ?: throw SiteException(Problem.LAYOUT, "page instead of ZIP: ${page.url.encodedPath}")
            http.download(next, target, referer = page.url.toString(), onProgress = onProgress) {
                throw SiteException(Problem.LAYOUT, "second page instead of ZIP: ${it.url.encodedPath}")
            }
        }
    }

    /** Address of the finished ZIP file on a "your download starts shortly" page. */
    fun nextAddress(page: Page): String? {
        val doc = Jsoup.parse(page.body, page.url.toString())
        if (isSignedOut(doc)) throw SiteException(Problem.LOGIN, page.url.encodedPath)
        val found = buildList {
            doc.select("meta[http-equiv=refresh]").forEach { add(it.attr("content").substringAfter("url=", "").trim('\'', '"', ' ')) }
            doc.select("a[href], iframe[src]").forEach { add(it.attr("href").ifEmpty { it.attr("src") }) }
            Regex("""location(?:\.href)?\s*=\s*["']([^"']+)["']""").findAll(page.body).forEach { add(it.groupValues[1]) }
        }
        return found.mapNotNull { page.url.resolve(it) }
            .firstOrNull {
                it.host == page.url.host && (it.encodedPath.endsWith(".zip", ignoreCase = true) ||
                    it.encodedPath.endsWith("/download.php") && it.querySize > 0)
            }?.toString()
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
