package app.sounddownloader

import android.content.Context
import android.util.Base64
import android.webkit.WebView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/** Headers of an answer. */
class Info(json: JSONObject) {
    val code = json.optInt("code")
    val url: String = json.optString("url")
    val type: String = json.optString("type")
    val length = json.optString("length").toLongOrNull()?.takeIf { json.optString("encoding").isEmpty() }
    val disposition: String = json.optString("disposition")
    val retry: String = json.optString("retry")
    val challenge: String = json.optString("challenge")
}

/** No answer at all: no network, or the browser was not allowed to follow a redirect to another server. */
class NoAnswer(detail: String) : IOException(detail)

/** Collects what web.js has received inside [view]. The page cannot call the app; the app asks for the data. */
class PageJobs(val view: WebView) {
    @Volatile var closed = false
        private set

    /** Main thread only. */
    fun close() {
        if (closed) return
        closed = true
        view.destroy()
    }

    suspend fun evaluate(code: String): String = withContext(Dispatchers.Main) {
        if (closed) throw SiteException(Problem.BROWSER, "view closed")
        val result = CompletableDeferred<String>()
        view.evaluateJavascript(code) { result.complete(it ?: "null") }
        try {
            withTimeout(60_000) { result.await() }
        } catch (e: TimeoutCancellationException) {
            close()
            throw SiteException(Problem.BROWSER, "no answer from the view: ${e.message}")
        }
    }

    /** Follows a job of web.js to its end. [begin] sees the headers first and returns where the content goes. */
    suspend fun collect(job: String, stopped: () -> Boolean, begin: (Info) -> OutputStream, onData: (Long) -> Unit): Info {
        val id = JSONObject.quote(job)
        var info: Info? = null
        var out: OutputStream? = null
        var finished = false
        var quietSince = System.nanoTime()
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                if (stopped()) throw SiteException(Problem.NETWORK, "canceled")
                val answer = JSONObject(evaluate("soundDownloader.take($id)"))
                if (info == null) answer.optJSONObject("info")?.let { json ->
                    info = Info(json)
                    out = begin(info)
                }
                val data = answer.optString("data")
                if (data.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        val bytes = Base64.decode(data, Base64.NO_WRAP)
                        try {
                            checkNotNull(out).write(bytes)
                        } catch (e: IOException) {
                            throw SiteException(Problem.STORAGE, e.toString())
                        }
                        onData(bytes.size.toLong())
                    }
                    quietSince = System.nanoTime()
                }
                if (answer.optBoolean("end")) {
                    finished = true
                    val error = answer.optString("error")
                    if (error.isEmpty()) return checkNotNull(info)
                    if (info == null) throw NoAnswer(error)
                    throw SiteException(Problem.NETWORK, error)
                }
                if (data.isEmpty()) {
                    // Packing a large ZIP file takes the site a while before the first byte arrives.
                    if (System.nanoTime() - quietSince > QUIET_NS) throw SiteException(Problem.NETWORK, "no data for too long")
                    delay(50)
                }
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { out?.close() }
                if (!finished) runCatching { evaluate("soundDownloader.stop($id)") }
            }
        }
    }

    /** Saves the answer of a job from the beginning. A page instead of a file is an error. */
    suspend fun save(job: String, target: File, stopped: () -> Boolean, onProgress: (Long, Long?) -> Unit): Downloaded {
        var done = 0L
        var total: Long? = null
        var isPage = false
        val body = ByteArrayOutputStream()
        val info = try {
            collect(
                job, stopped,
                begin = { info ->
                    Answers.check(info.code, info.challenge, info.retry)
                    isPage = Answers.isPage(info.type, info.disposition)
                    total = info.length
                    if (isPage) body else FileOutputStream(target)
                },
                onData = {
                    done += it
                    if (!isPage) onProgress(done, total)
                },
            )
        } catch (e: NoAnswer) {
            throw SiteException(Problem.NETWORK, e.message.orEmpty())
        }
        if (isPage) throw SiteException(Problem.LAYOUT, "page instead of file: ${Answers.pageSummary(info.url, body.toString("UTF-8"))}")
        total?.let { if (done != it) throw SiteException(Problem.NETWORK, "$done of $it bytes") }
        if (done == 0L) throw SiteException(Problem.SERVER, "empty file")
        return Downloaded(Answers.fileName(info.disposition), done)
    }

    companion object {
        private const val QUIET_NS = 180_000_000_000L

        fun script(context: Context, name: String): String = context.assets.open(name).bufferedReader().use { it.readText() }
    }
}
