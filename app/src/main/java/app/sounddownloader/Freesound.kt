package app.sounddownloader

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.Jsoup
import java.io.File

/** Result of asking a site who is signed in. */
sealed interface Account {
    data object Unknown : Account
    data object Checking : Account
    data object SignedOut : Account
    data class SignedIn(val name: String) : Account
    data class Failed(val problem: Problem) : Account
}

/** What a sound page says about its sound. */
data class SoundPage(
    val downloadUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val author: String,
    val license: String,
    val licenseUrl: String,
)

/** Freesound: one sound page, then the download button of that page, with the user's own session. */
class Freesound(private val http: Http, private val base: String = Site.FREESOUND.home) {

    /** /home/ leads to the user's own page when signed in, otherwise to the sign-in page. */
    suspend fun account(): Account {
        val target = http.page("$base/home/", follow = false).location.orEmpty()
        val name = Regex("""/people/([^/?#]+)""").find(target)?.groupValues?.get(1)
        return when {
            name != null -> Account.SignedIn(name)
            "/login" in target -> Account.SignedOut
            else -> throw SiteException(Problem.LAYOUT, "home leads to '$target'")
        }
    }

    suspend fun open(item: SoundItem): SoundPage {
        val page = http.page(address(item))
        return parse(page.body, page.url.toString(), item.id)
    }

    private fun address(item: SoundItem) = base + item.url.removePrefix(Site.FREESOUND.home)

    fun parse(body: String, pageUrl: String, id: String): SoundPage {
        val doc = Jsoup.parse(body, pageUrl)
        val button = doc.select("a[href*=/sounds/$id/download/]").firstOrNull()
            ?: throw SiteException(Problem.LAYOUT, "no download link")
        val url = button.absUrl("href")
        val license = doc.selectFirst("a[href*=creativecommons.org]")
        val size = doc.getElementsMatchingOwnText("""^[\d.,]+\s*[KMG]?B$""").firstOrNull()?.text().orEmpty()
        return SoundPage(
            downloadUrl = url,
            fileName = url.toHttpUrl().pathSegments.last { it.isNotEmpty() },
            sizeBytes = ListParser.parseSize(size),
            author = Regex("""/people/([^/]+)/""").find(url)?.groupValues?.get(1).orEmpty(),
            license = license?.text().orEmpty(),
            licenseUrl = license?.attr("href").orEmpty(),
        )
    }

    suspend fun download(page: SoundPage, item: SoundItem, target: File, onProgress: (Long, Long?) -> Unit): Downloaded =
        http.download(page.downloadUrl, target, referer = address(item), onProgress = onProgress) { answer ->
            // Without a session Freesound answers with its sign-in page.
            throw SiteException(if ("/login" in answer.url.encodedPath) Problem.LOGIN else Problem.LAYOUT, answer.url.encodedPath)
        }
}
