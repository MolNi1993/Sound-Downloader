package app.sounddownloader

import org.jsoup.Jsoup
import java.io.File

/** Result of asking a site who is signed in. */
sealed interface Account {
    data object Unknown : Account
    data object Checking : Account
    data object SignedOut : Account
    data object NotNeeded : Account
    data class SignedIn(val name: String) : Account
    data class Failed(val problem: Problem) : Account
}

/** A file on a sound page. [bytes] is 0 if the page does not tell the size. */
data class SoundFile(val url: String, val name: String, val bytes: Long)

/** What a sound page says about its sound. */
data class SoundPage(
    val files: List<SoundFile>,
    val author: String,
    val license: String,
    val licenseUrl: String,
    val notice: String = "",
)

/** A site where every sound has its own page that leads to the file. */
interface SoundPages {
    suspend fun open(item: SoundItem): SoundPage
    suspend fun download(file: SoundFile, item: SoundItem, target: File, onProgress: (Long, Long?) -> Unit): Downloaded
}

/** Freesound: one sound page, then the download button of that page, with the user's own session. */
class Freesound(private val web: Web, private val base: String = Site.FREESOUND.home) : SoundPages {

    /** /home/ leads to the user's own page when signed in, otherwise to the sign-in page. */
    suspend fun account(): Account {
        val target = web.page("$base/home/").path
        val name = Regex("""/people/([^/?#]+)""").find(target)?.groupValues?.get(1)
        return when {
            name != null -> Account.SignedIn(name)
            "/login" in target -> Account.SignedOut
            else -> throw SiteException(Problem.LAYOUT, "home leads to '$target'")
        }
    }

    override suspend fun open(item: SoundItem): SoundPage {
        val page = web.page(address(item))
        return parse(page.body, page.url, item.id)
    }

    private fun address(item: SoundItem) = base + item.url.removePrefix(Site.FREESOUND.home)

    fun parse(body: String, pageUrl: String, id: String): SoundPage {
        val doc = Jsoup.parse(body, pageUrl)
        val button = doc.select("a[href*=/sounds/$id/download/]").firstOrNull() ?: throw SiteException(
            // Once the daily limit is reached, the button no longer leads to the file but to a note about the limit.
            if (limitNote.containsMatchIn(body)) Problem.LIMIT else Problem.LAYOUT,
            "no download link: ${Answers.pageSummary(pageUrl, body)}",
        )
        val url = button.absUrl("href")
        val license = doc.selectFirst("a[href*=creativecommons.org]")
        val size = doc.getElementsMatchingOwnText("""^[\d.,]+\s*[KMG]?B$""").firstOrNull()?.text().orEmpty()
        return SoundPage(
            files = listOf(SoundFile(url, pathOf(url).substringAfterLast('/').ifEmpty { "freesound-$id" }, ListParser.parseSize(size))),
            author = Regex("""/people/([^/]+)/""").find(url)?.groupValues?.get(1).orEmpty(),
            license = license?.text().orEmpty(),
            licenseUrl = license?.attr("href").orEmpty(),
        )
    }

    override suspend fun download(file: SoundFile, item: SoundItem, target: File, onProgress: (Long, Long?) -> Unit): Downloaded =
        try {
            web.download(file.url, target, referer = address(item), onProgress = onProgress) { answer ->
                // Without a session Freesound answers with its sign-in page.
                throw SiteException(if ("/login" in answer.path) Problem.LOGIN else Problem.LAYOUT, answer.path)
            }
        } catch (e: SiteException) {
            // The same code means "too fast" and "enough for today"; the page of the sound tells which one it is.
            if (e.problem == Problem.BUSY) open(item)
            throw e
        }

    companion object {
        private val limitNote = Regex("download[-_ ]?limit", RegexOption.IGNORE_CASE)
        private const val DAY_MS = 24 * 60 * 60 * 1000L

        /** Freesound counts downloads per day in UTC (utils/download_limit.py in its source code). */
        fun nextDay(now: Long): Long = (now / DAY_MS + 1) * DAY_MS
    }
}
