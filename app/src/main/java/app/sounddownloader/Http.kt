package app.sounddownloader

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

/** A failure with a reason the user can act on. [detail] is technical and goes to the log only. */
class SiteException(
    val problem: Problem,
    val detail: String = "",
    val retryAfterSeconds: Long? = null,
) : IOException("$problem $detail")

/** Shares the session of the sign-in browser with the downloads. The app itself never sees a password. */
class WebViewCookies : CookieJar {
    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        CookieManager.getInstance().getCookie(url.toString()).orEmpty().split(';').mapNotNull { pair ->
            val name = pair.substringBefore('=').trim()
            if (name.isEmpty() || '=' !in pair) return@mapNotNull null
            runCatching {
                Cookie.Builder().name(name).value(pair.substringAfter('=').trim()).hostOnlyDomain(url.host).build()
            }.getOrNull()
        }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val manager = CookieManager.getInstance()
        cookies.forEach { manager.setCookie(url.toString(), it.toString()) }
    }
}

class Page(val code: Int, val url: HttpUrl, val location: String?, val body: String)

class Downloaded(val fileName: String?, val contentType: String, val bytes: Long, val url: HttpUrl)

class Http(cookies: CookieJar, private val userAgent: () -> String) {
    private val client = OkHttpClient.Builder()
        .cookieJar(cookies)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val direct = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    /** Aborts everything that is running. */
    fun cancel() = client.dispatcher.cancelAll()

    private fun request(url: String, referer: String?, body: RequestBody?): Request =
        Request.Builder().url(url).header("User-Agent", userAgent()).apply {
            referer?.let { header("Referer", it) }
            body?.let { post(it) }
        }.build()

    private suspend fun <T> execute(http: OkHttpClient, request: Request, use: suspend (Response) -> T): T =
        withContext(Dispatchers.IO) {
            try {
                http.newCall(request).execute().use { use(it) }
            } catch (e: SiteException) {
                throw e
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                throw SiteException(Problem.NETWORK, e.toString())
            }
        }

    /** Loads a page. With [follow] = false a redirect is returned instead of being followed. */
    suspend fun page(url: String, referer: String? = null, body: RequestBody? = null, follow: Boolean = true): Page =
        execute(if (follow) client else direct, request(url, referer, body)) { response ->
            if (follow || !response.isRedirect) check(response)
            Page(response.code, response.request.url, response.header("Location"), response.body.string())
        }

    /**
     * Saves an answer to [target]. If an earlier attempt left a part behind and the server supports it,
     * only the missing rest is loaded. A page instead of a file is handed to [onPage].
     */
    suspend fun download(
        url: String,
        target: File,
        referer: String? = null,
        body: RequestBody? = null,
        onProgress: (done: Long, total: Long?) -> Unit,
        onPage: suspend (Page) -> Downloaded,
    ): Downloaded {
        val tagFile = File(target.path + ".tag")
        val tag = tagFile.takeIf { it.isFile && target.length() > 0 && body == null }?.readText().orEmpty()
        val offset = if (tag.isEmpty()) 0L else target.length()
        val request = request(url, referer, body).newBuilder().apply {
            header("Accept-Encoding", "identity")
            if (offset > 0) header("Range", "bytes=$offset-").header("If-Range", tag)
        }.build()
        var page: Page? = null
        val result = execute<Downloaded?>(client, request) { response ->
            if (response.code == 416) {
                target.delete()
                tagFile.delete()
                throw SiteException(Problem.NETWORK, "HTTP 416")
            }
            check(response)
            val type = response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
            val disposition = response.header("Content-Disposition").orEmpty()
            if (type == "text/html" && !disposition.contains("attachment", ignoreCase = true)) {
                page = Page(response.code, response.request.url, null, response.body.string())
                return@execute null
            }
            val append = response.code == 206 && offset > 0
            val length = response.body.contentLength().takeIf { it >= 0 }
            val total = length?.let { if (append) it + offset else it }
            tagFile.delete()
            response.header("ETag")?.takeIf { !it.startsWith("W/") }?.let { tagFile.writeText(it) }
            var done = if (append) offset else 0L
            onProgress(done, total)
            FileOutputStream(target, append).use { out ->
                val input = response.body.byteStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    try {
                        out.write(buffer, 0, n)
                    } catch (e: IOException) {
                        throw SiteException(Problem.STORAGE, e.toString())
                    }
                    done += n
                    onProgress(done, total)
                }
            }
            if (total != null && done != total) throw SiteException(Problem.NETWORK, "$done of $total bytes")
            if (done == 0L) throw SiteException(Problem.SERVER, "empty file")
            Downloaded(fileName(disposition), type, done, response.request.url)
        }
        if (result == null) return onPage(checkNotNull(page))
        tagFile.delete()
        return result
    }

    private fun check(response: Response) {
        if (response.header("cf-mitigated") == "challenge") throw SiteException(Problem.CHECK, "HTTP ${response.code}")
        val problem = when (response.code) {
            in 200..299 -> return
            401 -> Problem.LOGIN
            403 -> Problem.REFUSED
            404, 410 -> Problem.GONE
            429, 503 -> Problem.BUSY
            in 500..599 -> Problem.SERVER
            else -> Problem.LAYOUT
        }
        throw SiteException(problem, "HTTP ${response.code}", response.header("Retry-After")?.trim()?.toLongOrNull())
    }

    companion object {
        private val extended = Regex("""filename\*\s*=\s*([\w-]+)'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
        private val quoted = Regex("filename\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
        private val plain = Regex("""filename\s*=\s*([^;"]+)""", RegexOption.IGNORE_CASE)

        fun fileName(disposition: String): String? {
            extended.find(disposition)?.let { m ->
                runCatching { URLDecoder.decode(m.groupValues[2].trim().replace("+", "%2B"), m.groupValues[1]) }
                    .getOrNull()?.let { return it }
            }
            return (quoted.find(disposition) ?: plain.find(disposition))?.groupValues?.get(1)?.trim()?.ifEmpty { null }
        }
    }
}
