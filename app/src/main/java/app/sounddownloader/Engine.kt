package app.sounddownloader

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class Phase(@param:StringRes val text: Int) {
    IDLE(R.string.phase_idle),
    PREPARE(R.string.phase_prepare),
    OPEN(R.string.phase_open),
    DOWNLOAD(R.string.phase_download),
    HEARTS(R.string.phase_hearts),
    WAIT_ZIP(R.string.phase_wait_zip),
    UNPACK(R.string.phase_unpack),
    TIDY(R.string.phase_tidy),
    PAUSE(R.string.phase_pause),
    RETRY(R.string.phase_retry),
    ZIP(R.string.phase_zip),
}

enum class Outcome { NONE, FINISHED, STOPPED, TIME_LIMIT, NETWORK, STORAGE }

data class RunState(
    val running: Boolean = false,
    val phase: Phase = Phase.IDLE,
    val percent: Float = 0f,
    val elapsedMs: Long = 0,
    val remainingMs: Long? = null,
    val title: String = "",
    val done: Int = 0,
    val failed: Int = 0,
    val total: Int = 0,
    val waitSeconds: Long = 0,
    val outcome: Outcome = Outcome.NONE,
    /** Sounds that have to wait because a site allows no more downloads today, and until when. */
    val limited: Int = 0,
    val limitedUntil: Long = 0,
    /** Address of a ZIP file that has just been made and is to be shared. */
    val zipUri: String? = null,
)

/** Works through the list. Runs inside [DownloadService] so that it continues in the background. */
class Engine(
    private val context: Context,
    private val settings: Settings,
    private val store: ListStore,
    private val log: DebugLog,
    private val webs: List<Web>,
    private val freesound: Freesound,
    private val bank: BigSoundBank,
    private val gameArt: OpenGameArt,
    private val storage: Storage,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Lets tests run without real waiting. */
    private val timeFactor: Double = 1.0,
) {
    private val state = MutableStateFlow(RunState())
    val flow: StateFlow<RunState> = state

    private var job: Job? = null
    private var stopReason = Outcome.STOPPED
    private var meter: ProgressMeter? = null
    @Volatile private var bankFile: BankFile? = null
    private val temp = File(context.cacheDir, "parts")

    /** The whole site is out for this run, for example because the session has ended. */
    private class SiteDown(val problem: Problem) : Exception()

    /** The run cannot go on at all. */
    private class RunOver(val outcome: Outcome) : Exception()

    fun start(scope: CoroutineScope): Job = launch(scope) { downloadAll() }
    fun startZip(scope: CoroutineScope): Job = launch(scope) { makeZip() }
    fun startImport(scope: CoroutineScope, uri: Uri): Job = launch(scope) { importZip(uri) }

    /** Takes over the file that the user has started on the page of BigSoundBank. */
    fun startBankFile(scope: CoroutineScope, file: BankFile): Job {
        bankFile = file
        return launch(scope) { receiveBankFile(file) }
    }

    @Synchronized
    private fun launch(scope: CoroutineScope, work: suspend () -> Unit): Job {
        val previous = job
        if (state.value.running && previous != null) return previous
        stopReason = Outcome.STOPPED
        state.value = RunState(running = true, phase = Phase.PREPARE)
        return scope.launch(Dispatchers.Default) {
            // The last run may already have reported its end but still be closing down.
            previous?.join()
            guarded(work)
        }.also { job = it }
    }

    fun stop(reason: Outcome = Outcome.STOPPED) {
        stopReason = reason
        job?.cancel()
        webs.forEach { it.cancel() }
        bankFile?.stop()
    }

    fun clearResult() = state.update { if (it.running) it else RunState() }
    fun zipShared() = state.update { it.copy(zipUri = null) }

    private suspend fun guarded(work: suspend () -> Unit) {
        val outcome = try {
            coroutineScope {
                val ticker = launch {
                    while (isActive) {
                        tick()
                        delay(1000)
                    }
                }
                try {
                    work()
                } finally {
                    ticker.cancel()
                }
            }
            Outcome.FINISHED
        } catch (e: CancellationException) {
            stopReason
        } catch (e: RunOver) {
            e.outcome
        } catch (e: SiteException) {
            log.error(R.string.log_error, e)
            if (e.problem == Problem.STORAGE) Outcome.STORAGE else Outcome.NETWORK
        }
        store.updateAll { if (it.status == Status.RUNNING) it.copy(status = Status.WAITING) else it }
        tick()
        meter = null
        val smooth = outcome in setOf(Outcome.FINISHED, Outcome.STOPPED) && state.value.failed == 0 && state.value.limited == 0
        if (smooth) log.i(R.string.log_run_end, outcome, state.value.done, state.value.failed)
        else log.problem(R.string.log_run_end, outcome, state.value.done, state.value.failed)
        state.update { it.copy(running = false, phase = Phase.IDLE, outcome = outcome, waitSeconds = 0, title = "") }
    }

    private fun tick() {
        val m = meter ?: return
        state.update { it.copy(percent = m.percent(), elapsedMs = m.elapsed(), remainingMs = m.remaining()) }
    }

    private fun phase(phase: Phase, title: String = state.value.title) =
        state.update { it.copy(phase = phase, title = title, waitSeconds = 0) }

    // ---- Downloading ---------------------------------------------------------------------------

    private suspend fun downloadAll() {
        val todo = store.items.filter { it.selected && it.status != Status.DONE }
        store.updateAll { if (it.selected && (it.status == Status.FAILED || it.problem == Problem.LIMIT)) it.copy(status = Status.WAITING, problem = Problem.NONE) else it }
        val freesoundItems = todo.filter { it.site == Site.FREESOUND }
        val gameArtItems = todo.filter { it.site == Site.OPENGAMEART }
        val bankItems = todo.filter { it.site == Site.BIGSOUNDBANK }
        temp.mkdirs()
        temp.listFiles().orEmpty().filter { it.lastModified() < clock() - 7 * 24 * 3600_000L }.forEach { it.delete() }

        meter = ProgressMeter(todo.map { ProgressMeter.Part(it.key, it.sizeBytes) }, clock)
        state.update { it.copy(total = todo.size) }
        log.i(R.string.log_run_start, freesoundItems.size, bankItems.size, gameArtItems.size, storage.describe())

        val needed = todo.sumOf { it.sizeBytes }
        if (context.cacheDir.usableSpace in 1 until needed + SPARE_BYTES) {
            log.problem(R.string.log_space, needed / 1_000_000, context.cacheDir.usableSpace / 1_000_000)
            throw RunOver(Outcome.STORAGE)
        }

        try {
            siteRun(freesoundItems) { runPages(freesound, freesoundItems) }
            siteRun(gameArtItems) { runPages(gameArt, gameArtItems) }
            siteRun(bankItems) { markForBank(bankItems) }
        } finally {
            // Also after a stop: whatever has been saved gets its credits.
            withContext(NonCancellable) { writeCredits() }
        }
    }

    /** Runs [work]; if the site drops out, its remaining sounds get the reason. */
    private suspend fun siteRun(items: List<SoundItem>, work: suspend () -> Unit) {
        if (items.isEmpty()) return
        try {
            work()
        } catch (e: SiteDown) {
            val keys = items.mapTo(HashSet()) { it.key }
            val left = store.items.filter { it.key in keys && it.status in setOf(Status.WAITING, Status.RUNNING) }
            if (e.problem == Problem.LIMIT) {
                // Nothing has failed: these sounds stay in the list for the next day.
                val until = Freesound.nextDay(clock())
                left.forEach { item -> store.update(item.key) { it.copy(status = Status.WAITING, problem = Problem.LIMIT) } }
                state.update { it.copy(limited = left.size, limitedUntil = until) }
                log.problem(R.string.log_limit, items.first().site.label, left.size, SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(until)))
            } else {
                log.problem(R.string.log_site_down, items.first().site.label, e.problem)
                left.forEach { fail(it, e.problem) }
            }
        }
    }

    private suspend fun runPages(pages: SoundPages, items: List<SoundItem>) {
        var failedInARow = 0
        items.forEachIndexed { index, item ->
            if (index > 0 && item.site.restSeconds == 0) {
                phase(Phase.PAUSE)
                pause(settings.value.pauseSeconds * 1000L)
            }
            phase(Phase.OPEN, item.title)
            store.update(item.key) { it.copy(status = Status.RUNNING, problem = Problem.NONE) }
            log.i(R.string.log_item, index + 1, items.size, item.title, item.url)
            try {
                val page = retrying(item.site) { pages.open(item) }
                phase(Phase.DOWNLOAD)
                val files = load(pages, page, item)
                // Only now, when everything is there, so that a sound never counts as saved by halves.
                val saved = ArrayList<Saved>()
                for ((name, part) in files) {
                    saved += withContext(Dispatchers.IO) { storage.save(foldersOf(item), freeName(item, name, saved), part, others(item) + saved.map { it.uri }) }
                    part.delete()
                    log.i(R.string.log_saved, saved.last().name, saved.last().bytes)
                }
                store.update(item.key) {
                    it.copy(
                        status = Status.DONE, saved = saved, notice = page.notice, author = page.author.ifEmpty { it.author },
                        license = page.license.ifEmpty { it.license }, licenseUrl = page.licenseUrl.ifEmpty { it.licenseUrl },
                    )
                }
                state.update { it.copy(done = it.done + 1) }
                failedInARow = 0
            } catch (e: SiteException) {
                handle(item, e, ++failedInARow)
            }
            meter?.finish(item.key)
            tick()
        }
    }

    /** Loads the files of a page one after the other; returns their names and where they are for now. */
    private suspend fun load(pages: SoundPages, page: SoundPage, item: SoundItem): List<Pair<String, File>> {
        var before = 0L
        return page.files.mapIndexed { index, file ->
            val part = File(temp, "${item.site.name.lowercase()}-${item.id}-${Integer.toHexString(file.url.hashCode())}")
            val ready = File(part.path + ".ready")
            var name: String? = null
            // A complete file can be left from a run that was stopped before the last file of the page.
            if (!ready.isFile) {
                val after = page.files.drop(index + 1).sumOf { it.bytes }
                name = retrying(item.site) {
                    pages.download(file, item, part) { done, total -> meter?.transfer(item.key, before + done, before + (total ?: file.bytes) + after) }
                }.fileName
                if (!part.renameTo(ready)) throw SiteException(Problem.STORAGE, "cannot rename ${part.name}")
            }
            before += maxOf(file.bytes, ready.length())
            (name ?: file.name) to ready
        }
    }

    /** Decides what a failure means for the run: only this sound, the whole site, or everything. */
    private fun handle(item: SoundItem, e: SiteException, inARow: Int) {
        if (e.problem == Problem.LIMIT) throw SiteDown(e.problem)
        log.problem(R.string.log_item_failed, item.title, e.problem, e.detail)
        when (e.problem) {
            Problem.LOGIN, Problem.CHECK, Problem.BUSY -> throw SiteDown(e.problem)
            Problem.NETWORK -> throw RunOver(Outcome.NETWORK)
            Problem.STORAGE -> throw RunOver(Outcome.STORAGE)
            Problem.REFUSED, Problem.LAYOUT, Problem.SERVER, Problem.BROWSER -> {
                fail(item, e.problem)
                if (inARow >= 3) throw SiteDown(e.problem)
            }
            else -> fail(item, e.problem)
        }
    }

    private fun fail(item: SoundItem, problem: Problem) {
        store.update(item.key) { it.copy(status = Status.FAILED, problem = problem) }
        state.update { it.copy(failed = it.failed + 1) }
    }

    /** Sets the hearts. The rest is up to the user, on the page of the site. */
    private suspend fun markForBank(items: List<SoundItem>) {
        phase(Phase.HEARTS, Site.BIGSOUNDBANK.label)
        log.i(R.string.log_bank_start, items.size)
        var marked = 0
        try {
            items.forEachIndexed { index, item ->
                if (index > 0) pause(1500)
                phase(Phase.HEARTS, item.title)
                store.update(item.key) { it.copy(status = Status.RUNNING, problem = Problem.NONE) }
                try {
                    val heart = retrying(item.site) { bank.heart(item) }
                    if (!heart.active) {
                        if (!bank.press(heart)) throw SiteException(Problem.LAYOUT, "heart stays empty")
                        log.i(R.string.log_heart_added, item.title)
                    }
                    store.update(item.key) {
                        it.copy(status = Status.WAITING, heart = heart.sent, heartByApp = it.heartByApp || !heart.active)
                    }
                    marked++
                } catch (e: SiteException) {
                    if (e.problem != Problem.GONE && e.problem != Problem.LAYOUT) throw e
                    log.problem(R.string.log_item_failed, item.title, e.problem, e.detail)
                    fail(item, e.problem)
                }
            }
            log.i(R.string.log_bank_ready, marked)
        } catch (e: SiteException) {
            throw bankFailure(e)
        }
    }

    private fun bankFailure(e: SiteException): Exception {
        log.problem(R.string.log_item_failed, Site.BIGSOUNDBANK.label, e.problem, e.detail)
        return when (e.problem) {
            Problem.NETWORK -> RunOver(Outcome.NETWORK)
            Problem.STORAGE -> RunOver(Outcome.STORAGE)
            else -> SiteDown(e.problem)
        }
    }

    private suspend fun receiveBankFile(file: BankFile) {
        val items = store.items.filter { it.waitsForPage }
        meter = ProgressMeter(listOf(ProgressMeter.Part("bank", items.sumOf { it.sizeBytes })), clock)
        state.update { it.copy(total = items.size) }
        phase(Phase.WAIT_ZIP, Site.BIGSOUNDBANK.label)
        log.i(R.string.log_bank_caught, items.size)
        temp.mkdirs()
        val zip = File(temp, "bigsoundbank.zip")
        try {
            siteRun(items) {
                try {
                    val expected = items.sumOf { it.sizeBytes }.takeIf { it > 0 }
                    val result = file.receive(zip) { done, total ->
                        if (done > 0 && state.value.phase != Phase.DOWNLOAD) phase(Phase.DOWNLOAD)
                        meter?.transfer("bank", done, total ?: expected?.let { maxOf(it, done) })
                    }
                    phase(Phase.UNPACK)
                    unpack(zip, result.fileName.orEmpty(), items)
                } catch (e: SiteException) {
                    throw bankFailure(e)
                }
            }
            meter?.finish("bank")
            tick()
        } finally {
            bankFile = null
            zip.delete()
            withContext(NonCancellable) {
                withContext(Dispatchers.Main) { file.close() }
                writeCredits()
            }
        }
        tidyHearts()
    }

    /** Removes the hearts the app has set, but only of sounds that have arrived. */
    private suspend fun tidyHearts() {
        val items = store.items.filter { it.status == Status.DONE && it.heartByApp }
        if (!settings.value.removeHearts || items.isEmpty()) return
        phase(Phase.TIDY, Site.BIGSOUNDBANK.label)
        var removed = 0
        for (item in items) {
            pause(800)
            try {
                val heart = bank.heart(item)
                if (heart.active) bank.press(heart)
                store.update(item.key) { it.copy(heart = "", heartByApp = false) }
                removed++
            } catch (e: SiteException) {
                log.problem(R.string.log_heart_stays, item.title, e.problem)
                if (e.problem != Problem.GONE) break
            }
        }
        log.i(R.string.log_hearts_removed, removed)
    }

    /** Sorts the files of a BigSoundBank ZIP into the folders of the list. */
    private suspend fun unpack(file: File, fileName: String, items: List<SoundItem>) = withContext(Dispatchers.IO) {
        val isZip = file.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }
        if (!isZip) {
            // A single favorite may arrive as it is, without a ZIP around it.
            val item = BigSoundBank.match(listOf(fileName), items)[fileName] ?: throw SiteException(Problem.LAYOUT, "not a ZIP: $fileName")
            complete(item, storage.save(foldersOf(item), freeName(item, fileName), file, others(item)))
            return@withContext
        }
        BigSoundBank.openZip(file).use { zip ->
            val entries = zip.entries().asSequence().filter { !it.isDirectory }.associateBy { it.name }
            val matches = BigSoundBank.match(entries.keys.toList(), items)
            for ((name, entry) in entries) {
                currentCoroutineContext().ensureActive()
                val item = matches[name] ?: continue
                val target = freeName(item, name.substringAfterLast('/'))
                complete(item, storage.write(foldersOf(item), target, others(item)) { out -> zip.getInputStream(entry).use { it.copyTo(out) } })
            }
            val found = matches.values.mapTo(HashSet()) { it.key }
            items.filter { it.key !in found }.forEach { fail(it, Problem.NOT_IN_ZIP) }
            log.i(R.string.log_unpacked, entries.size, found.size, items.size - found.size)
        }
    }

    private fun complete(item: SoundItem, saved: Saved) {
        log.i(R.string.log_saved, saved.name, saved.bytes)
        store.update(item.key) {
            it.copy(
                status = Status.DONE, problem = Problem.NONE, saved = listOf(saved),
            )
        }
        state.update { it.copy(done = it.done + 1) }
    }

    /** A ZIP the user got from BigSoundBank in the browser. */
    private suspend fun importZip(uri: Uri) {
        val open = store.items.filter { it.site == Site.BIGSOUNDBANK && it.status != Status.DONE }
        val zip = File(temp.apply { mkdirs() }, "import.zip")
        meter = ProgressMeter(listOf(ProgressMeter.Part("import", 1)), clock)
        state.update { it.copy(total = open.size) }
        phase(Phase.UNPACK, Site.BIGSOUNDBANK.label)
        log.i(R.string.log_import, open.size)
        try {
            withContext(Dispatchers.IO) { storage.open(uri.toString()).use { input -> zip.outputStream().use { input.copyTo(it) } } }
            unpack(zip, "", open)
        } catch (e: SiteException) {
            throw e
        } catch (e: java.io.IOException) {
            throw SiteException(Problem.STORAGE, e.toString())
        } finally {
            zip.delete()
        }
        meter?.finish("import")
        writeCredits()
        tidyHearts()
    }

    // ---- Results -------------------------------------------------------------------------------

    private fun foldersOf(item: SoundItem) =
        listOfNotNull(cleanName(item.list), item.category.takeIf { settings.value.categoryFolders && it.isNotBlank() }?.let { cleanName(it) })

    private fun others(item: SoundItem): Set<String> =
        store.items.filter { it.key != item.key && it.status == Status.DONE }.flatMapTo(HashSet()) { item -> item.saved.map { it.uri } }

    /** Two different sounds must never overwrite each other. */
    private fun freeName(item: SoundItem, wanted: String, own: List<Saved> = emptyList()): String {
        var name = cleanName(wanted, "${item.site.label}-${item.id}")
        if (own.any { it.name.equals(name, true) }) name = "${own.size + 1}_$name"
        val taken = store.items.any {
            it.key != item.key && it.status == Status.DONE && it.saved.any { file -> file.name.equals(name, true) } && foldersOf(it) == foldersOf(item)
        }
        return if (taken) "${item.id}_$name" else name
    }

    private fun texts() = Languages.wrap(context, settings.value.language)

    private fun creditsText(items: List<SoundItem>): String = buildString {
        val c = texts()
        append('\uFEFF').append(c.getString(R.string.credits_title, items.first().list)).append("\r\n\r\n")
        items.forEach { item ->
            append(item.saved.joinToString("\r\n") { it.name }).append("\r\n  „").append(item.title).append('“')
            if (item.author.isNotEmpty()) append(" – ").append(item.author)
            append(" (").append(item.site.label).append(")\r\n")
            if (item.license.isNotEmpty() || item.licenseUrl.isNotEmpty()) {
                append("  ").append(c.getString(R.string.credits_license)).append(' ')
                append(listOf(item.license, item.licenseUrl).filter { it.isNotEmpty() }.joinToString(" – ")).append("\r\n")
            }
            if (item.notice.isNotEmpty()) append("  ").append(c.getString(R.string.credits_notice)).append(' ').append(item.notice).append("\r\n")
            append("  ").append(item.url).append("\r\n\r\n")
        }
    }

    /** Author, license and source of every sound: CC BY requires naming them. */
    private suspend fun writeCredits() = withContext(Dispatchers.IO) {
        store.items.filter { it.status == Status.DONE }.groupBy { it.list }.forEach { (list, items) ->
            try {
                storage.write(listOf(cleanName(list)), CREDITS) { it.write(creditsText(items).toByteArray()) }
            } catch (e: SiteException) {
                log.problem(R.string.log_item_failed, CREDITS, e.problem, e.detail)
            }
        }
    }

    private suspend fun makeZip() {
        val items = store.items.filter { it.status == Status.DONE }
        if (items.isEmpty()) return
        val m = ProgressMeter(items.map { ProgressMeter.Part(it.key, it.savedBytes) }, clock).also { meter = it }
        state.update { it.copy(total = items.size) }
        phase(Phase.ZIP)
        val lists = items.groupBy { it.list }
        log.i(R.string.log_zip_start, items.size)
        val coroutine = currentCoroutineContext()
        val saved = withContext(Dispatchers.IO) {
            storage.write(listOf(cleanName(lists.keys.first())), cleanName(lists.keys.first()) + ".zip") { out ->
                ZipOutputStream(out).use { zip ->
                    zip.setLevel(Deflater.BEST_SPEED)
                    for ((list, sounds) in lists) {
                        val top = if (lists.size > 1) cleanName(list) + "/" else ""
                        for (item in sounds) {
                            val folder = top + foldersOf(item).drop(1).joinToString("") { "$it/" }
                            var before = 0L
                            var missing = false
                            for (file in item.saved) {
                                coroutine.ensureActive()
                                state.update { it.copy(title = file.name) }
                                val input = try {
                                    storage.open(file.uri)
                                } catch (e: Exception) {
                                    // Moved or deleted by the user since the download.
                                    log.problem(R.string.log_zip_missing, file.name)
                                    missing = true
                                    continue
                                }
                                input.use {
                                    zip.putNextEntry(ZipEntry(folder + file.name))
                                    val buffer = ByteArray(256 * 1024)
                                    while (true) {
                                        coroutine.ensureActive()
                                        val n = it.read(buffer)
                                        if (n < 0) break
                                        zip.write(buffer, 0, n)
                                        before += n
                                        m.transfer(item.key, before, item.savedBytes)
                                    }
                                    zip.closeEntry()
                                }
                            }
                            m.finish(item.key)
                            state.update { if (missing) it.copy(failed = it.failed + 1) else it.copy(done = it.done + 1) }
                        }
                        zip.putNextEntry(ZipEntry(top + CREDITS))
                        zip.write(creditsText(sounds).toByteArray())
                        zip.closeEntry()
                    }
                }
            }
        }
        log.i(R.string.log_saved, saved.name, saved.bytes)
        state.update { it.copy(zipUri = saved.uri) }
    }

    // ---- Waiting -------------------------------------------------------------------------------

    private suspend fun pause(ms: Long) = delay((ms * timeFactor).toLong())

    private val quietUntil = HashMap<Site, Long>()

    /** Waits before a request if the site asks for a minimum time between two of them. */
    private suspend fun rest(site: Site) {
        if (site.restSeconds == 0) return
        val length = site.restSeconds * 1000L
        val wait = ((quietUntil[site] ?: 0L) - clock()).coerceAtMost(length)
        if (wait > 0) {
            val before = state.value.phase
            phase(Phase.PAUSE)
            pause(wait)
            phase(before)
        }
        quietUntil[site] = clock() + length
    }

    /** Repeats a step after a disturbance: short waits for the network, longer ones if the site asks for it. */
    private suspend fun <T> retrying(site: Site, block: suspend () -> T): T {
        var attempt = 0
        val before = state.value.phase
        while (true) {
            try {
                rest(site)
                return block()
            } catch (e: SiteException) {
                attempt++
                val seconds = when (e.problem) {
                    Problem.NETWORK -> listOf(3L, 10L, 30L, 60L).getOrNull(attempt - 1)
                    Problem.SERVER, Problem.BROWSER -> listOf(5L, 20L).getOrNull(attempt - 1)
                    Problem.BUSY -> if (attempt <= 3) (e.retryAfterSeconds ?: (30L shl (attempt - 1))) else null
                    else -> null
                }
                if (seconds == null || seconds > MAX_WAIT_SECONDS) throw e
                log.i(R.string.log_retry, e.problem, e.detail, seconds.toInt(), attempt)
                state.update { it.copy(phase = Phase.RETRY, waitSeconds = seconds) }
                for (left in seconds downTo 1) {
                    state.update { it.copy(waitSeconds = left) }
                    pause(1000)
                }
                phase(before)
            }
        }
    }

    companion object {
        const val CREDITS = "Credits.txt"
        private const val SPARE_BYTES = 50_000_000L
        private const val MAX_WAIT_SECONDS = 600L
    }
}
