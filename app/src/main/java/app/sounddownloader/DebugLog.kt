package app.sounddownloader

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Debug log: one text file per use of the app. It never receives passwords, cookies or tokens.
 *
 * Active for 24 hours after the first start, later for the set number of minutes after each start,
 * permanently if the user wants that, or at once when switched on by hand.
 *
 * Failures are written at any time, together with the last steps before them. Otherwise a download that
 * goes wrong after an hour would leave no trace of the reason.
 */
class DebugLog(
    private val context: Context,
    private val settings: Settings,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val folder = File(context.filesDir, "logs")
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "log").apply { isDaemon = true } }

    @Volatile private var sessionStart = clock()
    @Volatile private var file: File? = null

    /** The last lines from the time the log was off. Only [writer] touches them. */
    private val unwritten = ArrayDeque<String>()

    /** Switched on by hand, until the app is closed or the switch is turned off. */
    @Volatile var manual = false
        private set

    fun startSession() {
        sessionStart = clock()
        manual = false
        file = null
        writer.execute { unwritten.clear() }
        i(R.string.log_start)
    }

    fun setManual(on: Boolean) {
        if (on) {
            manual = true
            i(R.string.log_manual_on)
        } else {
            i(R.string.log_manual_off)
            manual = false
        }
    }

    fun isActive(now: Long = clock()): Boolean {
        val s = settings.value
        return manual || s.logPermanent ||
            now - settings.firstStart < FIRST_PERIOD_MS ||
            now - sessionStart < s.logMinutes * 60_000L
    }

    /** End of the current automatic period, or null if the log is on without a limit or already off. */
    fun activeUntil(now: Long = clock()): Long? {
        if (manual || settings.value.logPermanent) return null
        val end = maxOf(settings.firstStart + FIRST_PERIOD_MS, sessionStart + settings.value.logMinutes * 60_000L)
        return end.takeIf { it > now }
    }

    /** Context in the language of the log: fixed by the edition, or the language of the interface. */
    private fun textContext(): Context =
        Languages.wrap(context, BuildConfig.LOG_LANGUAGE.ifEmpty { settings.value.language })

    fun i(@StringRes text: Int, vararg args: Any) = write(line(textContext(), text, args), isActive())

    /** For failures: also written while the log is off. */
    fun problem(@StringRes text: Int, vararg args: Any) = write(line(textContext(), text, args), true)

    /** Reasons and results appear in the language of the log, too. */
    private fun line(c: Context, @StringRes text: Int, args: Array<out Any>): String {
        val words = args.map { arg ->
            when (arg) {
                is Problem -> "${c.getString(arg.text())} [${arg.name}]"
                is Outcome -> if (arg == Outcome.FINISHED) c.getString(R.string.done) + "." else c.outcomeText(RunState(outcome = arg))
                is Account.SignedIn -> c.getString(R.string.account_signed_in)
                is Account.SignedOut -> c.getString(R.string.account_signed_out)
                is Account.Failed -> c.getString(arg.problem.text())
                else -> arg
            }
        }
        return c.getString(text, *words.toTypedArray())
    }

    fun error(@StringRes text: Int, error: Throwable, vararg args: Any) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        write(line(textContext(), text, args) + "\n" + trace.lineSequence().take(25).joinToString("\n"), true)
    }

    private fun write(text: String, wanted: Boolean) {
        val now = clock()
        val line = "${stamp(now)}  $text\n"
        writer.execute {
            if (!wanted) {
                unwritten.addLast(line)
                if (unwritten.size > LAST_STEPS) unwritten.removeFirst()
                return@execute
            }
            runCatching {
                val target = file ?: create(now).also { file = it }
                if (target.length() < MAX_BYTES) {
                    if (unwritten.isNotEmpty()) target.appendText("\n" + textContext().getString(R.string.log_gap) + "\n" + unwritten.joinToString(""))
                    target.appendText(line)
                }
            }
            unwritten.clear()
        }
    }

    private fun create(now: Long): File {
        folder.mkdirs()
        folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(KEEP - 1).forEach { it.delete() }
        val name = "debug_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date(now)) + ".txt"
        return File(folder, name).apply {
            val c = textContext()
            writeText(
                buildString {
                    append(c.getString(R.string.log_header, c.getString(R.string.app_name))).append('\n')
                    append(c.getString(R.string.log_header_version, BuildConfig.VERSION_NAME)).append('\n')
                    append(c.getString(R.string.log_header_system, Build.VERSION.RELEASE, Build.VERSION.SDK_INT.toString()))
                    append('\n').append(c.getString(R.string.log_header_note)).append("\n\n")
                },
            )
        }
    }

    fun files(): List<File> {
        flush()
        return folder.listFiles().orEmpty().filter { it.extension == "txt" }.sortedByDescending { it.lastModified() }
    }

    fun deleteAll() {
        flush()
        folder.listFiles().orEmpty().forEach { it.delete() }
        file = null
        writer.execute { unwritten.clear() }
    }

    /** Waits until everything logged so far is on disk. */
    fun flush() {
        runCatching { writer.submit {}.get(2, TimeUnit.SECONDS) }
    }

    /** Writes a crash report even if the log is switched off. */
    fun crash(error: Throwable): File? = runCatching {
        folder.mkdirs()
        val now = clock()
        val name = "crash_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date(now)) + ".txt"
        File(folder, name).apply {
            writeText(
                "Sound Downloader ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE} " +
                    "(API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n${stamp(now)}\n\n" +
                    StringWriter().also { error.printStackTrace(PrintWriter(it)) },
            )
        }
    }.getOrNull()

    private fun stamp(time: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date(time))

    companion object {
        const val FIRST_PERIOD_MS = 24 * 60 * 60 * 1000L
        private const val MAX_BYTES = 8L * 1024 * 1024
        private const val KEEP = 20
        private const val LAST_STEPS = 30
    }
}
