package app.sounddownloader

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

/**
 * The site's own sign-in page. The password goes straight to the site; the app only uses the session
 * that results from it. [onPage] is called after every loaded page so that the caller can check it.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(site: Site, home: String, userAgent: String, onPage: () -> Unit, onClose: () -> Unit) {
    val homeAddress = remember(home) { Uri.parse(home) }
    var host by remember { mutableStateOf(homeAddress.host.orEmpty()) }
    var progress by remember { mutableFloatStateOf(0f) }
    var view by remember { mutableStateOf<WebView?>(null) }
    BackHandler { view?.takeIf { it.canGoBack() }?.goBack() ?: onClose() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackBar(host, onClose) { TextButton(onClose) { Text(stringResource(R.string.done)) } } },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    stringResource(
                        when (site) {
                            Site.FREESOUND -> R.string.login_hint_freesound
                            Site.BIGSOUNDBANK -> R.string.login_hint_bank
                            Site.OPENGAMEART -> R.string.check_hint
                        },
                    ),
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            if (progress < 1f) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.userAgentString = userAgent
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(v: WebView, newProgress: Int) {
                                progress = newProgress / 100f
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean = request.url.scheme != homeAddress.scheme

                            override fun onPageStarted(v: WebView, url: String?, favicon: Bitmap?) {
                                host = runCatching { Uri.parse(url).host }.getOrNull() ?: host
                            }

                            override fun onPageFinished(v: WebView, url: String?) {
                                CookieManager.getInstance().flush()
                                if (host.endsWith(homeAddress.host.orEmpty())) onPage()
                            }

                            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                                onClose()
                                return true
                            }
                        }
                        loadUrl(home + (site.loginPath ?: "/"))
                        view = this
                    }
                },
                onRelease = {
                    CookieManager.getInstance().flush()
                    it.destroy()
                },
            )
        }
    }
}

/** The account page of BigSoundBank, where the user starts the download. */
@Composable
fun BankScreen(page: BankPage, onStarted: () -> Unit, onClose: () -> Unit) {
    val host by page.host.collectAsStateWithLifecycle()
    val progress by page.progress.collectAsStateWithLifecycle()
    BackHandler { if (!page.closed && page.view.canGoBack()) page.view.goBack() else onClose() }
    LaunchedEffect(page) {
        while (true) {
            delay(300)
            val started = try {
                page.started()
            } catch (e: SiteException) {
                onClose()
                return@LaunchedEffect
            }
            if (started) {
                onStarted()
                return@LaunchedEffect
            }
        }
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = { BackBar(host, onClose) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    stringResource(R.string.bank_hint), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            if (progress < 1f) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    page.view.apply {
                        (parent as? ViewGroup)?.removeView(this)
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    }
                },
            )
        }
    }
}
