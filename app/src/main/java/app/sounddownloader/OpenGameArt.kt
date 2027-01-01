package app.sounddownloader

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.File
import java.net.URLDecoder

/**
 * OpenGameArt: the page of a submission lists its files, often a single ZIP. No account is needed.
 * The structure follows the published source code of the site (github.com/OpenGameArt).
 */
class OpenGameArt(private val web: Web, private val base: String = Site.OPENGAMEART.home) : SoundPages {

    override suspend fun open(item: SoundItem): SoundPage {
        val page = web.page(address(item))
        return parse(page.body, page.url, item)
    }

    private fun address(item: SoundItem) = base + item.url.removePrefix(Site.OPENGAMEART.home)

    fun parse(body: String, pageUrl: String, item: SoundItem): SoundPage {
        val doc = Jsoup.parse(body, pageUrl)
        val links = doc.select(".field-name-field-art-files a[href]").ifEmpty {
            // Attachments of comments look the same but do not belong to the submission.
            doc.select("a[data-fid][href]").filter { it.closest("#comments, .comment") == null }
        }
        val files = links.map(::file).distinctBy { it.url }
        if (files.isEmpty()) {
            throw SiteException(if (asksForPerson(doc)) Problem.CHECK else Problem.LAYOUT, "no files: " + Answers.pageSummary(pageUrl, body))
        }
        // "Owl calls (owls.zip)": a list may name the one file it means.
        val named = files.filter { file -> named(file, item.title) || named(file, item.note) }
        val licenses = doc.select(".license-icon a[href]").associate { it.text().trim() to it.attr("href") }.filterKeys { it.isNotEmpty() }
        val submitter = doc.selectFirst(".field-name-author-submitter .field-item, .field-name-author-submitter .username")?.text().orEmpty()
        return SoundPage(
            files = named.ifEmpty { files },
            // The list may know more than the name of the account, for example where a recording comes from.
            author = if (submitter in item.author) item.author else submitter,
            license = licenses.keys.joinToString(", "),
            licenseUrl = licenses.values.distinct().joinToString(", "),
            notice = field(doc, "Copyright/Attribution"),
        )
    }

    private fun file(link: Element): SoundFile {
        val url = link.absUrl("href")
        // Old pages use http:// or www.; the browser may only load from the address it is on.
        val own = hostOf(url).removePrefix("www.") == hostOf(Site.OPENGAMEART.home)
        return SoundFile(
            url = if (own) base + url.substringAfter("://").substringAfter('/').let { "/$it" } else url,
            name = link.attr("download").ifBlank { lastPart(url) },
            bytes = Regex("""length=(\d+)""").find(link.attr("type"))?.groupValues?.get(1)?.toLongOrNull() ?: 0L,
        )
    }

    private fun lastPart(url: String): String {
        val raw = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        return runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw)
    }

    private fun named(file: SoundFile, text: String): Boolean = listOf(file.name, lastPart(file.url)).any {
        Regex("""(?<![\w.-])${Regex.escape(it)}(?![\w-])""", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }

    private fun field(doc: Document, label: String): String =
        doc.select(".field").firstOrNull { it.selectFirst(".field-label")?.text().orEmpty().startsWith(label, ignoreCase = true) }
            ?.select(".field-item")?.joinToString(" ") { it.text() }.orEmpty().trim()

    /** A page that lets a browser prove itself before the real one appears. */
    private fun asksForPerson(doc: Document): Boolean =
        doc.selectFirst("script[id^=anubis], script[src*=challenge-platform], .cf-turnstile, #challenge-form, .h-captcha, .g-recaptcha") != null ||
            listOf("not a bot", "just a moment").any { it in doc.title().lowercase() }

    override suspend fun download(file: SoundFile, item: SoundItem, target: File, onProgress: (Long, Long?) -> Unit): Downloaded =
        web.download(file.url, target, referer = address(item), onProgress = onProgress) { answer ->
            throw SiteException(if (asksForPerson(Jsoup.parse(answer.body))) Problem.CHECK else Problem.LAYOUT, answer.path)
        }
}
