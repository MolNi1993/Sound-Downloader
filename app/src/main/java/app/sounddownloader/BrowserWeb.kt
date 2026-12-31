package app.sounddownloader

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/**
 * Loads pages and files inside the built-in browser, in which the user has signed in. The session stays
 * in the browser: the app never asks for its cookies, it only receives the answers (see web.js).
 *
 * The invisible browser view is created when needed and closed again after a while without work.
 */
class BrowserWeb(
    private val context: Context,
    private val home: String,
    private val userAgent: () -> String,
    private val scope: CoroutineScope,
) : Web {
    private val opening = Mutex()
    private var session: PageJobs? = null
    private var closing: Job? = null
    private val users = AtomicInteger()
    private val counter = AtomicInteger()
    @Volatile private var generation = 0
    private val script by lazy { PageJobs.script(context, "web.js") }

    override fun cancel() {
        generation++
    }

    // ---- The browser view ----------------------------------------------------------------------

    private suspend fun <T> withSession(work: suspend (PageJobs) -> T): T {
        users.incrementAndGet()
        try {
            return work(open())
        } finally {
            if (users.decrementAndGet() == 0) closeLater()
        }
    }

    private suspend fun open(): PageJobs = opening.withLock {
        withContext(Dispatchers.Main) {
            closing?.cancel()
            session?.takeIf { !it.closed } ?: create().also { session = it }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun create(): PageJobs {
        val loaded = CompletableDeferred<Unit>()
        val view = try {
            WebView(context)
        } catch (e: RuntimeException) {
            throw SiteException(Problem.BROWSER, e.toString())
        }
        val created = PageJobs(view)
        view.settings.javaScriptEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.userAgentString = userAgent()
        view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        view.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String?) {
                loaded.complete(Unit)
            }

            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) loaded.completeExceptionally(SiteException(Problem.NETWORK, "${error.errorCode} ${error.description}"))
            }

            override fun onReceivedHttpError(v: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (!request.isForMainFrame) return
                val headers = response.responseHeaders.orEmpty().mapKeys { it.key.lowercase() }
                runCatching { Answers.check(response.statusCode, headers["cf-mitigated"], headers["retry-after"]) }
                    .exceptionOrNull()?.let { loaded.completeExceptionally(it) }
            }

            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                loaded.completeExceptionally(SiteException(Problem.BROWSER, "renderer gone"))
                discard(created)
                return true
            }
        }
        try {
            // A tiny text file of the site: same address, same session, but no scripts or advertising.
            view.loadUrl("$home/robots.txt")
            withTimeout(60_000) { loaded.await() }
            created.evaluate(script)
            return created
        } catch (e: TimeoutCancellationException) {
            discard(created)
            throw SiteException(Problem.NETWORK, "timeout: ${e.message}")
        } catch (e: Throwable) {
            discard(created)
            throw e
        }
    }

    private fun discard(old: PageJobs) {
        old.close()
        if (session === old) session = null
    }

    private fun closeLater() {
        closing?.cancel()
        closing = scope.launch(Dispatchers.Main) {
            CookieManager.getInstance().flush()
            delay(IDLE_MS)
            if (users.get() == 0) session?.let { discard(it) }
        }
    }

    // ---- Requests ------------------------------------------------------------------------------

    private suspend fun request(
        session: PageJobs, url: String, referer: String?, form: Map<String, String>?, headers: Map<String, String>,
        begin: (Info) -> OutputStream, onData: (Long) -> Unit,
    ): Info {
        val started = generation
        val job = "job${counter.incrementAndGet()}"
        val options = JSONObject().put("headers", JSONObject(headers))
        referer?.let { options.put("referer", it) }
        form?.let { options.put("form", JSONObject(it)) }
        session.evaluate("soundDownloader.start(${JSONObject.quote(job)}, ${JSONObject.quote(url)}, $options)")
        return session.collect(job, { generation != started }, begin, onData)
    }

    override suspend fun page(url: String, referer: String?, form: Map<String, String>?): Page = withSession { session ->
        val body = ByteArrayOutputStream()
        val info = try {
            request(session, url, referer, form, emptyMap(), { body }, {})
        } catch (e: NoAnswer) {
            throw SiteException(Problem.NETWORK, e.message.orEmpty())
        }
        Answers.check(info.code, info.challenge, info.retry)
        Page(info.url, body.toString("UTF-8"))
    }

    override suspend fun download(
        url: String, target: File, referer: String?, form: Map<String, String>?,
        onProgress: (done: Long, total: Long?) -> Unit, onPage: suspend (Page) -> Downloaded,
    ): Downloaded {
        // The expected size is kept next to a part so that a later attempt can check whether it still fits.
        val sizeFile = File(target.path + ".size")
        val expected = sizeFile.takeIf { it.isFile && form == null }?.readText()?.toLongOrNull() ?: 0L
        val offset = if (expected > 0 && target.length() in 1 until expected) target.length() else 0L
        val headers = if (offset > 0) mapOf("Range" to "bytes=$offset-") else emptyMap()
        var done = 0L
        var total: Long? = null
        val body = ByteArrayOutputStream()
        var isPage = false
        val info = try {
            withSession { session ->
                request(
                    session, url, referer, form, headers,
                    begin = { info ->
                        Answers.check(info.code, info.challenge, info.retry)
                        isPage = Answers.isPage(info.type, info.disposition)
                        if (isPage) return@request body
                        val append = info.code == 206 && offset > 0
                        if (append && info.length != null && offset + info.length != expected) {
                            sizeFile.delete()
                            throw SiteException(Problem.NETWORK, "file has changed")
                        }
                        done = if (append) offset else 0L
                        total = info.length?.let { it + done } ?: expected.takeIf { append }
                        if (total == null) sizeFile.delete() else sizeFile.writeText(total.toString())
                        onProgress(done, total)
                        FileOutputStream(target, append)
                    },
                    onData = {
                        done += it
                        if (!isPage) onProgress(done, total)
                    },
                )
            }
        } catch (e: NoAnswer) {
            if (form != null) throw SiteException(Problem.NETWORK, e.message.orEmpty())
            return outside(url, target, onProgress, e.message.orEmpty())
        }
        if (isPage) return onPage(Page(info.url, body.toString("UTF-8")))
        total?.let { if (done != it) throw SiteException(Problem.NETWORK, "$done of $it bytes") }
        if (done == 0L) throw SiteException(Problem.SERVER, "empty file")
        sizeFile.delete()
        return Downloaded(Answers.fileName(info.disposition), done)
    }

    // ---- Files on another server ---------------------------------------------------------------

    /**
     * Some sites answer a download with a redirect to a separate file server. If the browser may not read
     * from there, it is asked to open the link like a normal click; it then reports the final address as
     * a download, and that address works without any session.
     */
    private suspend fun outside(url: String, target: File, onProgress: (Long, Long?) -> Unit, reason: String): Downloaded {
        val address = withSession { session ->
            withContext(Dispatchers.Main) {
                val found = CompletableDeferred<String?>()
                val client = session.view.webViewClient
                session.view.setDownloadListener { final, _, _, _, _ -> found.complete(final) }
                session.view.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView, address: String?) {
                        found.complete(null)
                    }

                    override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) found.complete(null)
                    }

                    override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail) = client.onRenderProcessGone(v, detail)
                }
                session.view.loadUrl(url)
                try {
                    withTimeout(30_000) { found.await() }
                } catch (e: TimeoutCancellationException) {
                    null
                } finally {
                    // The view has moved on; the next request starts with a fresh one.
                    discard(session)
                }
            }
        }
        if (address == null || hostOf(address) == hostOf(home)) throw SiteException(Problem.NETWORK, reason)
        return withContext(Dispatchers.IO) {
            try {
                plainDownload(address, target, onProgress)
            } catch (e: SiteException) {
                throw e
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                throw SiteException(Problem.NETWORK, e.toString())
            }
        }
    }

    private suspend fun plainDownload(address: String, target: File, onProgress: (Long, Long?) -> Unit): Downloaded {
        val started = generation
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.setRequestProperty("User-Agent", userAgent())
            connection.setRequestProperty("Accept-Encoding", "identity")
            Answers.check(connection.responseCode, connection.getHeaderField("cf-mitigated"), connection.getHeaderField("Retry-After"))
            val total = connection.contentLengthLong.takeIf { it > 0 }
            var done = 0L
            connection.inputStream.use { input ->
                FileOutputStream(target).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (generation != started) throw SiteException(Problem.NETWORK, "canceled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
            if (total != null && done != total) throw SiteException(Problem.NETWORK, "$done of $total bytes")
            return Downloaded(Answers.fileName(connection.getHeaderField("Content-Disposition").orEmpty()), done)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val IDLE_MS = 45_000L
    }
}
