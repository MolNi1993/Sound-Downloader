package app.sounddownloader

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A file the site is handing over. */
interface BankFile {
    suspend fun receive(target: File, onProgress: (Long, Long?) -> Unit): Downloaded
    fun stop()

    /** Main thread only. */
    fun close()
}

/**
 * The account page of BigSoundBank, visible to the user. The site wants a person to start the download
 * (and shows its request for donations at that point), so the user taps its buttons. The app only
 * preselects the sounds of the list and the format, and takes the file that the site then sends.
 */
@SuppressLint("SetJavaScriptEnabled")
class BankPage(
    activity: Context,
    private val home: String,
    userAgent: String,
    private val numbers: List<String>,
    private val format: String,
    private val openOutside: (Uri) -> Unit,
    /** Makes scripts run before those of the page. */
    prepare: (WebView, List<String>) -> Boolean = { view, scripts -> atDocumentStart(view, home, scripts) },
) : BankFile {
    private val base = MutableContextWrapper(activity)
    private val appContext = activity.applicationContext
    private val scripts = listOf("web.js", "bank.js").map { PageJobs.script(activity, it) }
    private val jobs = PageJobs(WebView(base))
    @Volatile private var stopped = false
    val view: WebView get() = jobs.view
    val host = MutableStateFlow(hostOf(home))
    val progress = MutableStateFlow(0f)
    val closed: Boolean get() = jobs.closed

    init {
        val prepared = prepare(view, scripts)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.userAgentString = userAgent
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, newProgress: Int) {
                progress.value = newProgress / 100f
            }
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme != Uri.parse(home).scheme) return true
                // Leaving the page would interrupt the download, so donations open in the normal browser.
                if (url.host != hostOf(home) || url.path.orEmpty().startsWith("/donation")) {
                    openOutside(url)
                    return true
                }
                return false
            }

            override fun onPageStarted(v: WebView, url: String?, favicon: Bitmap?) {
                host.value = hostOf(url.orEmpty()).ifEmpty { host.value }
                if (!prepared) scripts.forEach { v.evaluateJavascript(it, null) }
            }

            override fun onPageFinished(v: WebView, url: String?) {
                if (!prepared) scripts.forEach { v.evaluateJavascript(it, null) }
                if (pathOf(url.orEmpty()).startsWith("/account")) v.evaluateJavascript(preselect(), null)
            }

            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                jobs.close()
                return true
            }
        }
        view.loadUrl("$home/account/")
    }

    /** The same form field that the site itself fills with the favorites, reduced to the sounds of the list. */
    private fun preselect() = """(() => {
        const form = document.getElementById('favoris-download-form');
        if (!form) return false;
        const files = form.querySelector('input[name=files]');
        const wanted = ${JSONArray(numbers)}.map(Number);
        if (files) {
            const chosen = files.value.split(',').filter((n) => wanted.includes(Number(n)));
            if (chosen.length) files.value = chosen.join(',');
        }
        const format = form.querySelector('select[name=format]');
        if (format && [...format.options].some((o) => o.value === ${JSONObject.quote(format)})) format.value = ${JSONObject.quote(format)};
        form.scrollIntoView({ block: 'center' });
        return true;
    })()"""

    /** Whether the user has started the download on the page. */
    suspend fun started(): Boolean = jobs.evaluate("!!(window.soundDownloader && window.soundDownloader.caught)") == "true"

    /** The page keeps running without the screen it was shown on. */
    fun detach() {
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        base.baseContext = appContext
    }

    override suspend fun receive(target: File, onProgress: (Long, Long?) -> Unit): Downloaded = jobs.save("file", target, { stopped }, onProgress)

    override fun stop() {
        stopped = true
    }

    override fun close() = jobs.close()

    companion object {
        private fun atDocumentStart(view: WebView, home: String, scripts: List<String>): Boolean {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
            scripts.forEach { WebViewCompat.addDocumentStartJavaScript(view, it, setOf(home)) }
            return true
        }
    }
}
