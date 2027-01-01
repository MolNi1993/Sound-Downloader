package app.sounddownloader

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.webkit.WebSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** Everything the screens and the service share. Tests replace the addresses of the sites and the way to them. */
class Graph(
    context: Context,
    val homes: Map<Site, String> = Site.entries.associateWith { it.home },
    access: ((home: String) -> Web)? = null,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = Settings(context)
    val log = DebugLog(context, settings)
    val store = ListStore(context)

    /** The built-in browser names the app openly. */
    val userAgent: String by lazy {
        runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("Mozilla/5.0 (Linux; Android)") +
            " SoundDownloader/${BuildConfig.VERSION_NAME}"
    }
    private val webs = homes.mapValues { (_, home) -> access?.invoke(home) ?: BrowserWeb(context, home, { userAgent }, scope) }
    private val freesound = Freesound(webs.getValue(Site.FREESOUND), homes.getValue(Site.FREESOUND))
    private val bank = BigSoundBank(webs.getValue(Site.BIGSOUNDBANK), homes.getValue(Site.BIGSOUNDBANK))
    private val gameArt = OpenGameArt(webs.getValue(Site.OPENGAMEART), homes.getValue(Site.OPENGAMEART))
    val storage: Storage = DeviceStorage(context, settings)
    val accounts = Accounts(scope, freesound, bank, log, homes)
    /** The page of BigSoundBank while it is open or still handing over a file. */
    @Volatile var bankPage: BankPage? = null
    val engine = Engine(context, settings, store, log, webs.values.toList(), freesound, bank, gameArt, storage)
}

class SoundApp : Application() {
    lateinit var graph: Graph

    override fun onCreate() {
        super.onCreate()
        graph = Graph(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            graph.log.crash(error)?.let { runCatching { copyToDownloads(it) } }
            previous?.uncaughtException(thread, error)
        }
    }

    /** So that the report can be reached even if the app no longer opens. */
    private fun copyToDownloads(file: File) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/${DeviceStorage.ROOT}/")
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
    }
}

val Context.graph: Graph get() = (applicationContext as SoundApp).graph
