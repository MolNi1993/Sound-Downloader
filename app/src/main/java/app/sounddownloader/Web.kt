package app.sounddownloader

import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder

/** A failure with a reason the user can act on. [detail] is technical and goes to the log only. */
class SiteException(
    val problem: Problem,
    val detail: String = "",
    val retryAfterSeconds: Long? = null,
) : IOException("$problem $detail")

/** An answer of a site. [url] is the address after all redirects. */
class Page(val url: String, val body: String) {
    val path: String get() = pathOf(url)
}

class Downloaded(val fileName: String?, val bytes: Long)

/** Access to one site with the session of the user. */
interface Web {
    suspend fun page(url: String, referer: String? = null, form: Map<String, String>? = null): Page

    /**
     * Saves an answer to [target]. If an earlier attempt left a part behind, only the missing rest is
     * loaded. A page instead of a file is handed to [onPage].
     */
    suspend fun download(
        url: String,
        target: File,
        referer: String? = null,
        form: Map<String, String>? = null,
        onProgress: (done: Long, total: Long?) -> Unit,
        onPage: suspend (Page) -> Downloaded,
    ): Downloaded

    /** Aborts everything that is running. */
    fun cancel()
}

fun hostOf(url: String): String = runCatching { URI(url).host }.getOrNull().orEmpty()
fun pathOf(url: String): String = runCatching { URI(url).path }.getOrNull().orEmpty()

object Answers {
    /** Turns a status code into a reason; does nothing if the answer is fine. */
    fun check(code: Int, challenge: String?, retryAfter: String?) {
        if (challenge == "challenge") throw SiteException(Problem.CHECK, "HTTP $code")
        val problem = when (code) {
            in 200..299 -> return
            401 -> Problem.LOGIN
            403 -> Problem.REFUSED
            404, 410 -> Problem.GONE
            429, 503 -> Problem.BUSY
            in 500..599 -> Problem.SERVER
            else -> Problem.LAYOUT
        }
        throw SiteException(problem, "HTTP $code", retryAfter?.trim()?.toLongOrNull())
    }

    fun isPage(contentType: String, disposition: String): Boolean =
        contentType.substringBefore(';').trim().equals("text/html", ignoreCase = true) && !disposition.contains("attachment", ignoreCase = true)

    /** Structure of an unexpected page for the log: title, forms, buttons and headings, but no field values. */
    fun pageSummary(url: String, body: String): String {
        val doc = org.jsoup.Jsoup.parse(body, url)
        val forms = doc.select("form").map { form ->
            "form ${form.id()} ${form.attr("action").substringBefore('?')} [${form.select("[name]").joinToString(",") { it.attr("name") }}]"
        }
        val buttons = doc.select("button, a[class*=btn]").map { it.text().take(40) }.filter { it.isNotBlank() }.distinct().take(8)
        return (listOf(pathOf(url), doc.title()) + forms + buttons.joinToString(",", "buttons [", "]") + doc.select("h1, h2").map { it.text().take(60) }).filter { it.isNotBlank() }.joinToString("; ").take(600)
    }

    private val extended = Regex("""filename\*\s*=\s*([\w-]+)'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
    private val quoted = Regex("filename\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val plain = Regex("""filename\s*=\s*([^;"]+)""", RegexOption.IGNORE_CASE)

    fun fileName(disposition: String): String? {
        extended.find(disposition)?.let { m ->
            runCatching { URLDecoder.decode(m.groupValues[2].trim().replace("+", "%2B"), m.groupValues[1]) }.getOrNull()?.let { return it }
        }
        return (quoted.find(disposition) ?: plain.find(disposition))?.groupValues?.get(1)?.trim()?.ifEmpty { null }
    }
}
