package app.sounddownloader

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** Where the user is. Kept over a change of language, which rebuilds the activity. */
sealed interface Screen {
    data object Home : Screen
    data object SettingsPage : Screen
    data object Logs : Screen
    data class LogFile(val name: String) : Screen
    data class Login(val site: Site, val from: Screen) : Screen
    data object Bank : Screen
}

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf<Screen>(Screen.Home)
    private var dialog by mutableStateOf<Dialog?>(null)
    private var logVersion by mutableIntStateOf(0)
    private val snackbar = SnackbarHostState()
    private var fileToSave: File? = null

    private sealed interface Dialog {
        data object Reset : Dialog
        data object Exit : Dialog
        data class SignIn(val site: Site, val count: Int, val others: Boolean) : Dialog
    }

    private val pickLists = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { load(it) }
    private val pickZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) DownloadService.import(this, uri)
    }
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            graph.settings.update { it.copy(folderUri = uri.toString()) }
        }
    }
    private val saveLog = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val file = fileToSave
        if (uri != null && file != null) lifecycleScope.launch(Dispatchers.IO) {
            runCatching { contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } }
        }
    }
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { DownloadService.start(this) }

    override fun attachBaseContext(base: Context) {
        // The application may not be ready for its settings yet, so read the language directly.
        val language = base.getSharedPreferences("settings", MODE_PRIVATE).getString("language", null) ?: BuildConfig.DEFAULT_LANGUAGE
        super.attachBaseContext(Languages.wrap(base, language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            graph.log.startSession()
            graph.engine.clearResult()
            graph.accounts.refresh()
            receive(intent)
        } else {
            screen = when (savedInstanceState.getString(KEY_SCREEN)) {
                "settings" -> Screen.SettingsPage
                "logs" -> Screen.Logs
                else -> Screen.Home
            }
        }
        setContent { AppTheme { Content() } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val shown = (screen as? Screen.Login)?.from ?: screen
        outState.putString(
            KEY_SCREEN,
            when (shown) {
                Screen.SettingsPage -> "settings"
                Screen.Logs, is Screen.LogFile -> "logs"
                else -> "home"
            },
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    /** A list opened with the app or shared to it. */
    private fun receive(intent: Intent?) {
        val uris = when (intent?.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            screen = Screen.Home
            load(uris)
        }
    }

    // ---- Lists ---------------------------------------------------------------------------------

    private fun load(uris: List<Uri>) {
        if (uris.isEmpty()) return
        lifecycleScope.launch {
            var added = 0
            var found = 0
            var ignored = 0
            for (uri in uris) {
                val parsed = withContext(Dispatchers.IO) {
                    runCatching {
                        ListParser.parse(contentResolver.openInputStream(uri)!!.use { readLimited(it) }, nameOf(uri))
                    }.onFailure { graph.log.error(R.string.log_error, it) }.getOrNull()
                } ?: continue
                found += parsed.items.size
                ignored += parsed.ignored
                added += graph.store.add(parsed.items)
                graph.log.i(R.string.log_list, parsed.title, parsed.items.size, parsed.ignored)
            }
            if (added > 0) graph.engine.clearResult()
            snackbar.showSnackbar(
                when {
                    found == 0 -> getString(R.string.list_nothing)
                    added < found || ignored > 0 -> getString(R.string.list_loaded_partly, added, found - added, ignored)
                    else -> getString(R.string.list_loaded, added)
                },
            )
        }
    }

    /** A list is a small text file; anything beyond the limit is not one. */
    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() < MAX_LIST_BYTES) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun nameOf(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "list.html"

    // ---- Screens -------------------------------------------------------------------------------

    @Composable
    private fun Content() {
        val settings by graph.settings.flow.collectAsStateWithLifecycle()
        val accounts by graph.accounts.flow.collectAsStateWithLifecycle()
        if (!settings.languageChosen) {
            LanguageScreen(settings.language, ::changeLanguage) { graph.settings.update { it.copy(languageChosen = true) } }
            return
        }
        when (val current = screen) {
            Screen.Home -> Home(accounts)
            Screen.SettingsPage -> SettingsPage(settings, accounts)
            Screen.Logs -> {
                BackHandler { screen = Screen.SettingsPage.takeIf { logsFromSettings } ?: Screen.Home }
                val files by produceState(emptyList<File>(), logVersion) { value = withContext(Dispatchers.IO) { graph.log.files() } }
                LogListScreen(files, logActions)
            }
            is Screen.LogFile -> {
                BackHandler { screen = Screen.Logs }
                val file = File(graph.log.folder, current.name)
                val text by produceState("", current) { value = withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrDefault("") } }
                LogFileScreen(file, text, logActions)
            }
            Screen.Bank -> {
                val page = graph.bankPage
                if (page == null) screen = Screen.Home else BankScreen(page, onStarted = ::takeBankFile, onClose = ::closeBank)
            }
            is Screen.Login -> LoginScreen(current.site, graph.homes.getValue(current.site), graph.userAgent, onPage = { checkLogin(current) }, onClose = { closeLogin(current) })
        }
        dialog?.let { Question(it) }
    }

    @Composable
    private fun Home(accounts: Map<Site, Account>) {
        val items by graph.store.flow.collectAsStateWithLifecycle()
        val run by graph.engine.flow.collectAsStateWithLifecycle()
        LaunchedEffect(run.zipUri) {
            run.zipUri?.let {
                graph.engine.zipShared()
                share(Uri.parse(it), "application/zip")
            }
        }
        HomeScreen(items, run, accounts, graph.storage.describe(), snackbar, homeActions)
    }

    @Composable
    private fun SettingsPage(settings: SettingsData, accounts: Map<Site, Account>) {
        BackHandler { screen = Screen.Home }
        // The end of the logging period passes without any event, so look at the clock now and then.
        val now by produceState(System.currentTimeMillis(), logVersion) {
            while (true) {
                value = System.currentTimeMillis()
                delay(5000)
            }
        }
        val version = logVersion
        SettingsScreen(
            settings, accounts, remember(settings) { graph.storage.describe() },
            manualLog = remember(version) { graph.log.manual }, logActive = remember(version, now, settings) { graph.log.isActive() },
            logUntil = remember(version, now, settings) { graph.log.activeUntil() }, actions = settingsActions,
        )
    }

    @Composable
    private fun Question(question: Dialog) {
        val close = { dialog = null }
        when (question) {
            Dialog.Reset -> Confirm(R.string.reset_question, R.string.reset_text, R.string.reset, close) {
                graph.engine.stop()
                graph.store.clear()
                graph.engine.clearResult()
                graph.log.i(R.string.log_reset)
                lifecycleScope.launch {
                    // The stopped run may still report its end; clear that as well.
                    delay(1500)
                    if (graph.store.items.isEmpty()) graph.engine.clearResult()
                }
            }
            Dialog.Exit -> Confirm(R.string.exit_question, R.string.exit_text, R.string.exit, close) { exit() }
            is Dialog.SignIn -> AlertDialog(
                onDismissRequest = close,
                title = { Text(stringResource(R.string.sign_in_needed, question.site.label)) },
                text = { Text(stringResource(R.string.sign_in_needed_text, question.count, question.site.label)) },
                confirmButton = {
                    TextButton({
                        close()
                        openLogin(question.site)
                    }) { Text(stringResource(R.string.sign_in)) }
                },
                dismissButton = {
                    if (question.others) TextButton({
                        close()
                        launchDownload()
                    }) { Text(stringResource(R.string.start_anyway)) } else TextButton(close) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
    }

    @Composable
    private fun Confirm(title: Int, text: Int, button: Int, close: () -> Unit, action: () -> Unit) = AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(text)) },
        confirmButton = {
            TextButton({
                close()
                action()
            }) { Text(stringResource(button)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
    )

    // ---- Actions -------------------------------------------------------------------------------

    private val homeActions = object : HomeActions {
        override fun openList() = pick { pickLists.launch(arrayOf("text/*", "application/xhtml+xml", "application/octet-stream")) }
        override fun start() = prepareStart()
        override fun stop() = graph.engine.stop()
        override fun reset() {
            dialog = Dialog.Reset
        }

        override fun exit() {
            if (graph.engine.flow.value.running) dialog = Dialog.Exit else this@MainActivity.exit()
        }

        override fun signIn(site: Site) = openLogin(site)
        override fun settings() {
            screen = Screen.SettingsPage
        }

        override fun log() {
            logsFromSettings = false
            screen = Screen.Logs
        }

        override fun zip() = DownloadService.zip(this@MainActivity)
        override fun importZip() = pick { pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
        override fun openBank() = this@MainActivity.openBank()
        override fun select(keys: Set<String>, selected: Boolean) =
            graph.store.updateAll { if (it.key in keys) it.copy(selected = selected) else it }
    }

    private val settingsActions = object : SettingsActions {
        override fun back() {
            screen = Screen.Home
        }

        override fun signIn(site: Site) = openLogin(site)
        override fun signOut(site: Site) = graph.accounts.signOut(site)
        override fun pickFolder() = pick { this@MainActivity.pickFolder.launch(null) }
        override fun defaultFolder() = graph.settings.update { it.copy(folderUri = null) }
        override fun language(code: String) = changeLanguage(code)
        override fun manualLog(on: Boolean) {
            graph.log.setManual(on)
            logVersion++
        }

        override fun log() {
            logsFromSettings = true
            screen = Screen.Logs
        }

        override fun update(change: (SettingsData) -> SettingsData) = graph.settings.update(change)
    }

    private val logActions = object : LogActions {
        override fun back() {
            screen = if (screen is Screen.LogFile) Screen.Logs else Screen.SettingsPage.takeIf { logsFromSettings } ?: Screen.Home
        }

        override fun open(file: File) {
            screen = Screen.LogFile(file.name)
        }

        override fun share(file: File) =
            share(FileProvider.getUriForFile(this@MainActivity, "$packageName.files", file), "text/plain")

        override fun save(file: File) {
            fileToSave = file
            pick { saveLog.launch(file.name) }
        }

        override fun deleteAll() {
            graph.log.deleteAll()
            logVersion++
        }
    }

    private var logsFromSettings = false

    private fun pick(open: () -> Unit) = try {
        open()
    } catch (e: ActivityNotFoundException) {
        graph.log.error(R.string.log_error, e)
    }

    private fun changeLanguage(code: String) {
        if (code == graph.settings.value.language) return
        graph.settings.update { it.copy(language = code) }
        graph.log.i(R.string.log_language, Languages.byCode(code).nativeName)
        recreate()
    }

    /** Asks for a missing sign-in first instead of letting dozens of sounds fail. */
    private fun prepareStart() {
        lifecycleScope.launch {
            val todo = graph.store.items.filter { it.selected && it.status != Status.DONE }
            for (site in Site.entries) {
                val count = todo.count { it.site == site }
                if (count == 0) continue
                val account = graph.accounts.flow.value[site].takeIf { it is Account.SignedIn } ?: graph.accounts.check(site)
                if (account is Account.SignedOut) {
                    dialog = Dialog.SignIn(site, count, others = todo.size > count)
                    return@launch
                }
            }
            launchDownload()
        }
    }

    private fun launchDownload() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Works without the permission, too; the answer only decides about the notification.
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            DownloadService.start(this)
        }
    }

    private fun openLogin(site: Site) {
        graph.log.i(R.string.log_login_open, site.label)
        screen = Screen.Login(site, screen)
    }

    private fun openBank() {
        val items = graph.store.items.filter { it.waitsForPage }
        try {
            graph.bankPage?.close()
            graph.bankPage = BankPage(
                this, graph.homes.getValue(Site.BIGSOUNDBANK), graph.userAgent, items.map { it.heart }, graph.settings.value.bankFormat,
                openOutside = { uri -> pick { startActivity(Intent(Intent.ACTION_VIEW, uri)) } },
            )
            graph.log.i(R.string.log_bank_open, items.size)
            screen = Screen.Bank
        } catch (e: RuntimeException) {
            graph.log.error(R.string.log_error, e)
            lifecycleScope.launch { snackbar.showSnackbar(getString(R.string.problem_browser)) }
        }
    }

    /** The user has started the download on the page; from here the service takes over. */
    private fun takeBankFile() {
        graph.bankPage?.detach()
        screen = Screen.Home
        DownloadService.bank(this)
    }

    private fun closeBank() {
        graph.bankPage?.close()
        graph.bankPage = null
        screen = Screen.Home
    }

    override fun onDestroy() {
        // A page nobody looks at any more is closed; one that hands over a file has already been detached.
        if (screen == Screen.Bank) {
            graph.bankPage?.close()
            graph.bankPage = null
        }
        super.onDestroy()
    }

    private fun checkLogin(login: Screen.Login) {
        lifecycleScope.launch {
            if (graph.accounts.check(login.site) is Account.SignedIn && screen == login) {
                screen = login.from
                snackbar.showSnackbar(getString(R.string.login_done, login.site.label))
            }
        }
    }

    private fun closeLogin(login: Screen.Login) {
        screen = login.from
        lifecycleScope.launch { graph.accounts.check(login.site) }
    }

    private fun share(uri: Uri, type: String) {
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        pick { startActivity(Intent.createChooser(send, null)) }
    }

    private fun exit() {
        graph.log.i(R.string.log_exit)
        graph.engine.stop()
        stopService(Intent(this, DownloadService::class.java))
        graph.store.flush()
        graph.log.flush()
        finishAndRemoveTask()
    }

    companion object {
        private const val KEY_SCREEN = "screen"
        private const val MAX_LIST_BYTES = 10 * 1024 * 1024
    }
}
