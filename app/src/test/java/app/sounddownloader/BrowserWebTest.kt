package app.sounddownloader

import android.app.Application
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.DownloadListener
import android.webkit.ValueCallback
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowWebView
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tests [BrowserWeb] and web.js with a real Chromium, the engine of Android's WebView. The shadow below
 * hands the calls of the app over to it. Runs only with -Pchromium=<path to a headless Chromium>.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, shadows = [ChromiumWebView::class])
class BrowserWebTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val sites = FakeSites()
    private val server = MockWebServer()
    private val fileServer = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var base: String
    private lateinit var web: BrowserWeb

    @Before
    fun setUp() {
        assumeTrue(Chromium.path != null)
        Chromium.start()
        server.dispatcher = sites
        server.start()
        fileServer.dispatcher = sites
        fileServer.start()
        base = "http://localhost:${server.port}"
        sites.fileServer = "http://127.0.0.1:${fileServer.port}"
        web = BrowserWeb(context, base, { "Test" }, scope)
    }

    @After
    fun tearDown() {
        server.close()
        fileServer.close()
        Chromium.stop()
    }

    /** Runs [work] while the main thread of the simulated Android keeps working. */
    private fun <T> background(seconds: Long = 60, work: suspend () -> T): T {
        val result = scope.async { work() }
        val end = System.nanoTime() + seconds * 1_000_000_000
        while (!result.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
            check(System.nanoTime() < end) { "too slow; requests: ${sites.requests.takeLast(5)}" }
        }
        return runBlocking { withTimeout(1000) { result.await() } }
    }

    private fun engine(settings: Settings, store: ListStore, factor: Double = 0.001) = Engine(
        context, settings, store, DebugLog(context, settings), listOf(web), Freesound(web, base), BigSoundBank(web, base), OpenGameArt(web, base), FolderStorage(folder.root), timeFactor = factor,
    )

    private fun download(url: String, target: File = File(folder.root, "part"), onPage: suspend (Page) -> Downloaded = { error("page ${it.url}") }): ByteArray {
        val seen = ArrayList<Long>()
        background { web.download("$base$url", target, onProgress = { done, _ -> seen += done }, onPage = onPage) }
        assertEquals("progress never runs backwards", seen.sorted(), seen)
        return target.readBytes()
    }

    @Test
    fun wholeRunWithSignInAndAllSites() {
        sites.realSignIn = true
        val freesound = Freesound(web, base)
        val bank = BigSoundBank(web, base)
        assertEquals(Account.SignedOut, background { freesound.account() })
        assertEquals(Account.SignedOut, background { bank.account() })
        // The user signs in on the pages of the sites; the test sends the same forms inside the browser.
        background { web.page("$base/home/login/", form = mapOf("username" to "tester")) }
        background { web.page("$base/account/", form = mapOf("mode" to "connexion")) }
        assertEquals(Account.SignedIn("tester"), background { freesound.account() })
        assertTrue(background { bank.account() } is Account.SignedIn)
        assertEquals(setOf("7"), sites.hearts.toSet())

        val settings = Settings(context)
        val store = ListStore(context).apply { clear() }
        store.add(
            listOf("11", "12").map { SoundItem(Site.FREESOUND, it, "https://freesound.org/people/user$it/sounds/$it/", "Sound $it", "My list", "Bells", sizeBytes = 200_000) } +
                listOf("0042", "7").map { SoundItem(Site.BIGSOUNDBANK, it.trimStart('0'), "https://bigsoundbank.com/s$it.html", "Bank $it", "My list", "Wood", sizeBytes = 200_000) } +
                SoundItem(Site.OPENGAMEART, "owl-calls", "https://opengameart.org/content/owl-calls", "Owl calls (owl.zip)", "My list", "Owls", sizeBytes = 200_000),
        )
        val engine = engine(settings, store)
        background(120) { engine.start(scope).join() }
        assertEquals(store.items.toString(), 3, engine.flow.value.done)
        assertArrayEquals(sites.audio("11"), File(folder.root, "My list/Bells/11__user11__sound.wav").readBytes())
        assertArrayEquals(sites.audio("owl_0.zip"), File(folder.root, "My list/Owls/owl.zip").readBytes())
        assertEquals(setOf("7", "42"), sites.hearts.toSet())

        for (automatic in listOf(false, true)) {
            // As on the real site: in apps only the user's tap starts the file, otherwise the page itself.
            sites.startsAfter = if (automatic) 0 else null
            store.updateAll { if (it.site == Site.BIGSOUNDBANK) it.copy(status = Status.WAITING, heart = it.id, heartByApp = it.id == "42") else it }
            sites.zipRequests = 0
            val page = openPage(store.items.filter { it.waitsForPage }.map { it.heart })
            tap(page, "#favoris-download-form button")
            if (!automatic) {
                waitFor("download page") { background { page.jobsForTest("!!document.getElementById('lien-manuel')") } == "true" }
                assertFalse("nothing happens before the tap", background { page.started() })
                tap(page, "#lien-manuel")
            }
            waitFor("start") { background { page.started() } }
            background(120) { engine.startBankFile(scope, page).join() }
            assertEquals(store.items.toString(), 2, engine.flow.value.done)
            assertArrayEquals(sites.audio("42"), File(folder.root, "My list/Wood/42-sound.wav").readBytes())
            assertEquals("only the sounds of the list", setOf("42", "7"), sites.lastFiles.split(',').toSet())
            assertEquals("mp3", sites.lastFormat)
            assertEquals("requested once", 1, sites.zipRequests)
            assertEquals("the user's own favorites stay", setOf("7", "500"), sites.hearts.toSet())
            sites.hearts += "42"
        }
        assertFalse(sites.requests.any { "UPLOAD" in it })
    }

    private fun openPage(numbers: List<String>): BankPage {
        sites.hearts += "500" // a favorite that is not in the list
        val page = BankPage(context, base, "Test", numbers, "mp3", openOutside = { error("opened $it") }) { view, scripts ->
            scripts.forEach { shadowOf(view).let { shadow -> (shadow as ChromiumWebView).atDocumentStart(it) } }
            true
        }
        waitFor("account page") { background { page.jobsForTest("(document.querySelector('#favoris-download-form select')||{}).value || ''") } == "\"mp3\"" }
        return page
    }

    private suspend fun BankPage.jobsForTest(code: String): String = PageJobs(view).evaluate(code)

    private fun tap(page: BankPage, selector: String) {
        background { page.jobsForTest("setTimeout(() => document.querySelector('$selector').click(), 0); 1") }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "$what: ${sites.requests.takeLast(6)}" }
            Thread.sleep(20)
        }
    }

    @Test
    fun largeFile() {
        sites.audioSize = 24_000_000
        assertArrayEquals(sites.audio("11"), download("/people/user11/sounds/11/download/11__user11__sound.wav"))
    }

    @Test
    fun brokenDownloadIsResumed() {
        sites.audioSize = 6_000_000
        sites.dropAfter = 3_000_000
        val path = "/people/user11/sounds/11/download/11__user11__sound.wav"
        val error = runCatching { download(path) }.exceptionOrNull()
        assertTrue("$error", error is SiteException && error.problem == Problem.NETWORK)
        val kept = File(folder.root, "part").length()
        assertTrue("kept $kept bytes", kept > 0)
        assertArrayEquals(sites.audio("11"), download(path))
        assertEquals(listOf("bytes=$kept-"), sites.rangeRequests)
    }

    @Test
    fun fileServerThatLetsTheBrowserRead() {
        sites.redirectToFileServer = true
        sites.fileServerAllowsReading = true
        assertArrayEquals(sites.audio("11"), download("/people/user11/sounds/11/download/11__user11__sound.wav"))
    }

    @Test
    fun fileServerThatDoesNot() {
        sites.redirectToFileServer = true
        sites.fileServerAllowsReading = false
        assertArrayEquals(sites.audio("11"), download("/people/user11/sounds/11/download/11__user11__sound.wav"))
        // And the view works again afterwards.
        sites.redirectToFileServer = false
        assertArrayEquals(sites.audio("12"), download("/people/user12/sounds/12/download/12__user12__sound.wav", File(folder.root, "second")))
    }

    @Test
    fun failuresHaveReasons() {
        fun problem(work: suspend () -> Any) = (runCatching { background { work() } }.exceptionOrNull() as? SiteException)?.problem
        assertEquals(Problem.GONE, problem { web.page("$base/people/x/sounds/404/") })
        assertEquals(Problem.SERVER, problem { web.page("$base/unknown") })
        sites.busyOnce = true
        val busy = runCatching { background { web.page("$base/people/user1/sounds/1/download/x.wav") } }.exceptionOrNull() as SiteException
        assertEquals(Problem.BUSY, busy.problem)
        assertEquals(2L, busy.retryAfterSeconds)
        sites.freesoundIn = false
        val page = arrayOfNulls<Page>(1)
        runCatching {
            download("/people/user1/sounds/1/download/x.wav") {
                page[0] = it
                Downloaded(null, 0)
            }
        }
        assertEquals("/home/login/", page[0]?.path)
        server.close()
        assertEquals(Problem.NETWORK, problem { web.page("$base/home/") })
    }

    @Test
    fun stoppingEndsARunningDownload() {
        sites.audioSize = 6_000_000
        sites.slow = true
        val job = scope.async { runCatching { web.download("$base/people/user1/sounds/1/download/x.wav", File(folder.root, "p"), onProgress = { _, _ -> }, onPage = { error("page") }) } }
        val end = System.nanoTime() + 5_000_000_000
        while (System.nanoTime() < end && File(folder.root, "p").length() == 0L) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        web.cancel()
        val result = background(10) { job.await() }
        assertTrue(result.exceptionOrNull() is SiteException)
    }
}

/** A headless Chromium, controlled through its debugging interface. Every browser view gets its own tab. */
object Chromium {
    val path: String? = System.getProperty("chromium")
    private var process: Process? = null
    private var port = ""
    val client: OkHttpClient = OkHttpClient.Builder().readTimeout(0, TimeUnit.SECONDS).build()
    private lateinit var profile: File
    private val tabs = java.util.concurrent.CopyOnWriteArrayList<Tab>()

    fun start() {
        profile = File.createTempFile("chromium", "").apply {
            delete()
            mkdirs()
        }
        process = ProcessBuilder(path, "--headless", "--no-sandbox", "--disable-gpu", "--no-proxy-server", "--remote-debugging-port=0", "--user-data-dir=$profile", "about:blank")
            .redirectErrorStream(true).redirectOutput(File(profile, "log.txt")).start()
        val portFile = File(profile, "DevToolsActivePort")
        val end = System.nanoTime() + 120_000_000_000
        while (!portFile.isFile || portFile.readLines().size < 2) {
            check(System.nanoTime() < end) { "Chromium did not start: " + File(profile, "log.txt").readText() }
            Thread.sleep(50)
        }
        port = portFile.readLines().first()
    }

    fun open(): Tab {
        val request = Request.Builder().url("http://127.0.0.1:$port/json/new?about:blank").put(okhttp3.RequestBody.EMPTY).build()
        val answer = JSONObject(client.newCall(request).execute().use { it.body.string() })
        return Tab(answer.getString("webSocketDebuggerUrl")).also { tabs += it }
    }

    fun stop() {
        tabs.forEach { it.close() }
        tabs.clear()
        process?.destroyForcibly()?.waitFor(5, TimeUnit.SECONDS)
        profile.deleteRecursively()
    }

    class Tab(address: String) {
        private val ids = AtomicInteger()
        private val answers = ConcurrentHashMap<Int, (JSONObject) -> Unit>()
        @Volatile var onEvent: (String, JSONObject) -> Unit = { _, _ -> }
        private val socket: WebSocket = client.newWebSocket(
            Request.Builder().url(address).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val json = JSONObject(text)
                    if (json.has("id")) answers.remove(json.getInt("id"))?.invoke(json) else onEvent(json.getString("method"), json.optJSONObject("params") ?: JSONObject())
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = Unit
            },
        )

        init {
            send("Page.enable")
            send("Browser.setDownloadBehavior", JSONObject().put("behavior", "deny").put("eventsEnabled", true))
        }

        fun send(method: String, params: JSONObject = JSONObject(), answer: (JSONObject) -> Unit = {}) {
            val id = ids.incrementAndGet()
            answers[id] = answer
            socket.send(JSONObject().put("id", id).put("method", method).put("params", params).toString())
        }

        fun close() = socket.cancel()
    }
}

@Implements(WebView::class)
class ChromiumWebView : ShadowWebView() {
    @RealObject private lateinit var view: WebView
    private val main = Handler(Looper.getMainLooper())
    private var listener: DownloadListener? = null
    private val tab by lazy {
        // Not on the simulated main thread's strict watch: a plain local request.
        java.util.concurrent.CompletableFuture.supplyAsync { Chromium.open() }.get().also { it.onEvent = ::event }
    }
    @Volatile private var address = ""

    fun atDocumentStart(script: String) = tab.send("Page.addScriptToEvaluateOnNewDocument", JSONObject().put("source", script))

    private fun event(method: String, params: JSONObject) {
        when (method) {
            "Page.frameNavigated" -> params.getJSONObject("frame").let { frame ->
                if (!frame.has("parentId")) {
                    address = frame.getString("url")
                    main.post { view.webViewClient.onPageStarted(view, address, null as Bitmap?) }
                }
            }
            "Page.loadEventFired" -> main.post { view.webViewClient.onPageFinished(view, address) }
            "Browser.downloadWillBegin", "Page.downloadWillBegin" -> main.post { listener?.onDownloadStart(params.getString("url"), "", "", "", 0) }
        }
    }

    @Implementation
    override fun setDownloadListener(listener: DownloadListener?) {
        this.listener = listener
    }

    @Implementation
    override fun loadUrl(url: String) {
        tab.send("Page.navigate", JSONObject().put("url", url)) { answer ->
            val error = answer.optJSONObject("result")?.optString("errorText").orEmpty()
            if (error.isNotEmpty() && error != "net::ERR_ABORTED") main.post {
                val request = object : android.webkit.WebResourceRequest {
                    override fun getUrl() = android.net.Uri.parse(url)
                    override fun isForMainFrame() = true
                    override fun isRedirect() = false
                    override fun hasGesture() = false
                    override fun getMethod() = "GET"
                    override fun getRequestHeaders() = emptyMap<String, String>()
                }
                view.webViewClient.onReceivedError(view, request, android.webkit.LoadError(error))
            }
        }
    }

    @Implementation
    override fun evaluateJavascript(script: String, callback: ValueCallback<String>?) {
        tab.send("Runtime.evaluate", JSONObject().put("expression", script).put("returnByValue", true)) { answer ->
            val value = answer.optJSONObject("result")?.optJSONObject("result")?.opt("value")
            val text = when (value) {
                null, JSONObject.NULL -> "null"
                is String -> JSONObject.quote(value)
                else -> value.toString()
            }
            main.post { callback?.onReceiveValue(text) }
        }
    }
}
