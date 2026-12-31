package app.sounddownloader

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Same rules as [BrowserWeb], but without a browser: for tests on a computer. */
class PlainWeb : Web {
    private val client = OkHttpClient()

    override fun cancel() = client.dispatcher.cancelAll()

    private suspend fun <T> execute(url: String, form: Map<String, String>?, range: Long, use: suspend (Response) -> T): T = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).apply {
            form?.let { post(FormBody.Builder().apply { it.forEach { (k, v) -> add(k, v) } }.build()) }
            if (range > 0) header("Range", "bytes=$range-")
        }.build()
        try {
            client.newCall(request).execute().use {
                Answers.check(it.code, it.header("cf-mitigated"), it.header("Retry-After"))
                use(it)
            }
        } catch (e: SiteException) {
            throw e
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw SiteException(Problem.NETWORK, e.toString())
        }
    }

    override suspend fun page(url: String, referer: String?, form: Map<String, String>?): Page =
        execute(url, form, 0) { Page(it.request.url.toString(), it.body.string()) }

    override suspend fun download(
        url: String, target: File, referer: String?, form: Map<String, String>?,
        onProgress: (Long, Long?) -> Unit, onPage: suspend (Page) -> Downloaded,
    ): Downloaded {
        var page: Page? = null
        val offset = if (form == null && target.isFile) target.length() else 0L
        val result = execute<Downloaded?>(url, form, offset) { response ->
            val disposition = response.header("Content-Disposition").orEmpty()
            if (Answers.isPage(response.header("Content-Type").orEmpty(), disposition)) {
                page = Page(response.request.url.toString(), response.body.string())
                return@execute null
            }
            var done = if (response.code == 206) offset else 0L
            val total = response.body.contentLength().takeIf { it >= 0 }?.plus(done)
            FileOutputStream(target, response.code == 206).use { out ->
                val buffer = ByteArray(16 * 1024)
                val input = response.body.byteStream()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    done += n
                    onProgress(done, total)
                }
            }
            Downloaded(Answers.fileName(disposition), done)
        }
        return result ?: onPage(checkNotNull(page))
    }
}
