package app.sounddownloader

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class EngineTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val sites = FakeSites()
    private val server = MockWebServer()
    private lateinit var settings: Settings
    private lateinit var store: ListStore
    private lateinit var log: DebugLog
    private lateinit var bank: BigSoundBank
    private lateinit var freesound: Freesound
    private lateinit var gameArt: OpenGameArt
    private lateinit var engine: Engine
    private val scope = CoroutineScope(Dispatchers.Default)

    @Before
    fun setUp() {
        server.dispatcher = sites
        server.start()
        val base = server.url("/").toString().removeSuffix("/")
        settings = Settings(context)
        store = ListStore(context).apply { clear() }
        log = DebugLog(context, settings)
        val web = PlainWeb()
        freesound = Freesound(web, base)
        bank = BigSoundBank(web, base)
        gameArt = OpenGameArt(web, base)
        engine = engine(0.001, web)
    }

    private fun engine(factor: Double, web: Web = PlainWeb()) =
        Engine(context, settings, store, log, listOf(web), freesound, bank, gameArt, FolderStorage(folder.root), timeFactor = factor)

    @After
    fun tearDown() = server.close()

    private fun fs(id: String, category: String = "Bells") =
        SoundItem(Site.FREESOUND, id, "https://freesound.org/people/user$id/sounds/$id/", "Sound $id", "My list", category, author = "user$id", sizeBytes = 200_000)

    private fun bsb(id: String, category: String = "Wood") =
        SoundItem(Site.BIGSOUNDBANK, id.trimStart('0'), "https://bigsoundbank.com/s$id.html", "Bank $id", "My list", category, sizeBytes = 200_000)

    private fun oga(id: String, title: String = "Art $id", category: String = "Owls") =
        SoundItem(Site.OPENGAMEART, id, "https://opengameart.org/content/$id", title, "My list", category, sizeBytes = 200_000)

    private fun run(): RunState = runBlocking {
        withTimeout(30_000) { engine.start(scope).join() }
        engine.flow.value
    }

    private fun file(path: String) = File(folder.root, path)
    private fun item(key: String) = store.items.first { it.key == key }

    /** Stands for the page on which the user starts the download. */
    private inner class PageFile(private val content: ByteArray, private val name: String = "favorites.zip") : BankFile {
        var closed = false
        override suspend fun receive(target: File, onProgress: (Long, Long?) -> Unit): Downloaded {
            target.writeBytes(content)
            onProgress(content.size.toLong(), content.size.toLong())
            return Downloaded(name, content.size.toLong())
        }

        override fun stop() = Unit
        override fun close() {
            closed = true
        }
    }

    private fun takeFile(file: PageFile): RunState {
        val job = engine.startBankFile(scope, file)
        val end = System.nanoTime() + 30_000_000_000
        while (!job.isCompleted) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(2)
            check(System.nanoTime() < end)
        }
        assertTrue(file.closed)
        return engine.flow.value
    }

    @Test
    fun downloadsFromBothSites() {
        store.add(listOf(fs("11"), fs("12", "Rain"), bsb("0042"), bsb("1300", "Bells")))
        val result = run()
        assertEquals(Outcome.FINISHED, result.outcome)
        assertEquals(2, result.done)
        assertEquals(0, result.failed)
        assertEquals("half of it is still to come", 50f, result.percent, 1f)
        assertArrayEquals(sites.audio("11"), file("My list/Bells/11__user11__sound.wav").readBytes())
        assertTrue(file("My list/Rain/12__user12__sound.wav").isFile)
        assertEquals(listOf("42", "1300"), store.items.filter { it.waitsForPage }.map { it.heart })
        assertEquals("the app never starts the download itself", 0, sites.requests.count { "download.php" in it || "telecharger" in it })

        val second = takeFile(PageFile(sites.zip("42,1300,7")))
        assertEquals(2, second.done)
        assertEquals(100f, second.percent, 0.01f)
        assertArrayEquals(sites.audio("42"), file("My list/Wood/42-sound.wav").readBytes())
        assertTrue(file("My list/Bells/1300-sound.wav").isFile)
        val credits = file("My list/Credits.txt").readText()
        assertTrue(credits, "user11" in credits && "Attribution 4.0 – http://creativecommons.org/licenses/by/4.0/" in credits)
        assertTrue("https://bigsoundbank.com/s0042.html" in credits)
    }

    @Test
    fun dailyLimitOfFreesound() {
        sites.freesoundLeft = 2
        store.add(listOf(fs("11"), fs("12"), fs("13"), fs("14"), fs("15"), oga("owl-calls"), bsb("0042")))
        val first = run()
        assertEquals(Outcome.FINISHED, first.outcome)
        assertEquals("the other sites go on", 3, first.done)
        assertEquals("nothing has failed", 0, first.failed)
        assertEquals(3, first.limited)
        val now = System.currentTimeMillis()
        assertTrue(first.limitedUntil in now..now + 24 * 3_600_000L)
        assertEquals("midnight in UTC", 0, first.limitedUntil % (24 * 3_600_000L))
        assertEquals("one look at the next page is enough", 3, sites.requests.count { "/people/" in it && "download" !in it })
        val open = store.items.filter { it.id in setOf("13", "14", "15") }
        assertTrue(open.all { it.status == Status.WAITING && it.problem == Problem.LIMIT && it.selected })
        assertEquals("survives a restart of the app", open, soundItemsFromJson(open.toJson()))
        assertTrue("credits for what is there", "user12" in file("My list/Credits.txt").readText())
        val text = context.outcomeText(first)
        assertTrue(text, context.momentText(first.limitedUntil) in text && context.getString(R.string.outcome_finished, 3) !in text)
        log.flush()
        assertTrue(log.files().first().readText().let { "Daily limit of Freesound reached. Still open: 3" in it || "Tageslimit von Freesound erreicht. Noch offen: 3" in it })

        val again = run()
        assertEquals("still the same day", 3, again.limited)
        sites.freesoundLeft = 100
        val next = run()
        assertEquals(3, next.done)
        assertEquals(0, next.limited)
        assertTrue(store.items.filter { it.site == Site.FREESOUND }.all { it.status == Status.DONE && it.problem == Problem.NONE })
    }

    @Test
    fun dailyLimitReachedBetweenPageAndDownload() {
        sites.freesoundLeft = 0
        sites.limitOnPage = false
        store.add(listOf(fs("11"), fs("12")))
        val result = run()
        assertEquals(2, result.limited)
        assertEquals(0, result.failed)
        assertEquals("no pointless repetitions", 1, sites.requests.count { "/download/" in it })
    }

    @Test
    fun openGameArtNeedsNoAccount() {
        sites.freesoundIn = false
        sites.bankIn = false
        store.add(listOf(oga("owl-calls"), oga("gone")))
        val result = run()
        assertEquals(Outcome.FINISHED, result.outcome)
        assertEquals(1, result.done)
        assertEquals(Problem.GONE, item("OPENGAMEART:gone").problem)
        assertEquals("the name is the one the site shows", sites.audio("owl_0.zip").toList(), file("My list/Owls/owl.zip").readBytes().toList())
        assertEquals("nothing else is loaded, above all no previews or comments", listOf("/content/owl-calls", "/sites/default/files/owl_0.zip", "/content/gone"), sites.requests.map { it.substringAfter(' ') })
        val credits = file("My list/Credits.txt").readText()
        assertTrue(credits, "owl.zip\r\n" in credits && "tester_d (OpenGameArt)" in credits && "CC-BY 3.0 – http://creativecommons.org/licenses/by/3.0/" in credits)
        assertTrue(credits, "Please name the test forest." in credits && "https://opengameart.org/content/owl-calls" in credits)
    }

    @Test
    fun theListCanNameOneFileOfThePage() {
        sites.artFiles = listOf("owl.flac" to "owl.flac", "owl_0.zip" to "owl.zip", "big-owl.zip" to "big-owl.zip")
        store.add(listOf(oga("owl-calls", "Owl calls (owl.zip)")))
        assertEquals(1, run().done)
        assertEquals(listOf("owl.zip"), item("OPENGAMEART:owl-calls").saved.map { it.name })
        assertEquals(1, sites.requests.count { "/files/" in it })
    }

    @Test
    fun severalFilesOfOnePage() {
        sites.artServer = ""
        sites.artFiles = listOf("owl.wav" to "owl.wav", "owl_0.wav" to "owl.wav", "owl_1.wav" to "third.wav")
        sites.artBroken = "owl_1.wav"
        store.add(listOf(oga("owl-calls"), fs("11", "Owls")))
        val first = run()
        assertEquals(1, first.failed)
        assertEquals(Problem.SERVER, item("OPENGAMEART:owl-calls").problem)
        assertFalse("nothing by halves", file("My list/Owls/owl.wav").exists())
        sites.artBroken = ""
        val second = run()
        assertEquals(1, second.done)
        assertEquals(100f, second.percent, 0.01f)
        assertEquals("what was there already is not loaded again", 1, sites.requests.count { it.endsWith("/owl.wav") })
        assertEquals(listOf("owl.wav", "2_owl.wav", "third.wav"), item("OPENGAMEART:owl-calls").saved.map { it.name })
        assertArrayEquals(sites.audio("owl.wav"), file("My list/Owls/owl.wav").readBytes())
        assertArrayEquals(sites.audio("owl_0.wav"), file("My list/Owls/2_owl.wav").readBytes())
        runBlocking { engine.startZip(scope).join() }
        assertEquals(2, engine.flow.value.done)
        ZipFile(engine.flow.value.zipUri!!).use { z ->
            assertEquals(
                setOf("Owls/owl.wav", "Owls/2_owl.wav", "Owls/third.wav", "Owls/11__user11__sound.wav", "Credits.txt"),
                z.entries().asSequence().map { it.name }.toSet(),
            )
        }
    }

    @Test
    fun restsBetweenRequestsToOpenGameArt() {
        store.add(listOf(oga("one"), oga("two")))
        engine = engine(0.02)
        assertEquals(2, run().done)
        val gaps = sites.artTimes.zipWithNext { a, b -> b - a }
        assertEquals(3, gaps.size)
        assertTrue("10 s are 200 ms here: $gaps", gaps.all { it >= 180 })
    }

    @Test
    fun openGameArtMayAskForAPerson() {
        sites.artCheck = true
        store.add(listOf(oga("one"), oga("two"), fs("11")))
        val result = run()
        assertEquals("the other site is not affected", 1, result.done)
        assertTrue(store.items.filter { it.site == Site.OPENGAMEART }.all { it.problem == Problem.CHECK })
        assertEquals("the app stops right there", 1, sites.artTimes.size)
    }

    @Test
    fun readsPagesOfOpenGameArt() {
        fun page(files: String, author: String = "") =
            gameArt.parse("""<div class="field field-name-author-submitter"><div class="field-items"><div class="field-item">tester_d</div></div></div>$files""", "${server.url("/")}content/x", oga("x").copy(author = author))
        val base = server.url("/").toString()
        val old = page("""<div class="field-name-field-art-files"><a href="http://www.opengameart.org/sites/default/files/a%20b%2B1.ogg">first</a></div>""", "Museum, uploaded by tester_d")
        assertEquals(listOf(SoundFile(base + "sites/default/files/a%20b%2B1.ogg", "a b+1.ogg", 0)), old.files)
        assertEquals("the list knows more than the page", "Museum, uploaded by tester_d", old.author)
        assertEquals("tester_d", page("""<p><a data-fid="3" href="/sites/default/files/c.ogg" type="audio/ogg; length=12">c</a></p>""", "somebody").author)
        val problem = runCatching { page("<h2>Forum</h2>") }.exceptionOrNull() as SiteException
        assertEquals(Problem.LAYOUT, problem.problem)
    }

    @Test
    fun theAccountIsLeftAsItWas() {
        store.add(listOf(bsb("0042"), bsb("7"), bsb("1300")))
        run()
        assertEquals(setOf("7", "42", "1300"), sites.hearts.toSet())
        takeFile(PageFile(sites.zip("42,7,1300")))
        assertEquals("only the user's own favorite is left", setOf("7"), sites.hearts.toSet())
        assertFalse(sites.requests.any { "UPLOAD" in it })
    }

    @Test
    fun heartsStayIfTheUserWantsThat() {
        settings.update { it.copy(removeHearts = false) }
        store.add(listOf(bsb("0042")))
        run()
        takeFile(PageFile(sites.zip("42")))
        assertTrue("42" in sites.hearts)
    }

    @Test
    fun heartsOfMissingSoundsStayForAnotherTry() {
        store.add(listOf(bsb("0042"), bsb("0043")))
        run()
        val result = takeFile(PageFile(sites.zip("42")))
        assertEquals(1, result.failed)
        assertEquals(Problem.NOT_IN_ZIP, item("BIGSOUNDBANK:43").problem)
        assertEquals(setOf("7", "43"), sites.hearts.toSet())
        run()
        takeFile(PageFile(sites.zip("43")))
        assertTrue(store.items.all { it.status == Status.DONE })
        assertEquals("the app still knows that this heart was its own", setOf("7"), sites.hearts.toSet())
    }

    @Test
    fun singleFileInsteadOfAZip() {
        store.add(listOf(bsb("0042"), bsb("0043")))
        run()
        assertEquals(1, takeFile(PageFile(sites.audio("42"), "0042-bank.wav")).done)
        assertArrayEquals(sites.audio("42"), file("My list/Wood/0042-bank.wav").readBytes())
    }

    @Test
    fun zipFilesAreMatchedByTitleToo() {
        sites.zipNames = { if (it == "42") "Bank_0042.wav" else "track.wav" }
        store.add(listOf(bsb("0042"), bsb("0043")))
        run()
        assertEquals(2, takeFile(PageFile(sites.zip("42,43"))).done)
        assertTrue(file("My list/Wood/track.wav").isFile)
    }

    @Test
    fun missingSoundDoesNotStopTheRest() {
        store.add(listOf(fs("404"), fs("13")))
        val result = run()
        assertEquals(1, result.done)
        assertEquals(1, result.failed)
        assertEquals(Problem.GONE, item("FREESOUND:404").problem)
        assertEquals(Status.DONE, item("FREESOUND:13").status)
    }

    @Test
    fun endedSessionIsReportedOnceForAll() {
        sites.freesoundIn = false
        store.add(listOf(fs("11"), fs("12"), fs("13"), bsb("0042")))
        val result = run()
        assertEquals(3, result.failed)
        assertTrue("the other site goes on", item("BIGSOUNDBANK:42").waitsForPage)
        assertTrue(store.items.filter { it.site == Site.FREESOUND }.all { it.problem == Problem.LOGIN })
        assertEquals("no request after the first refusal", 0, sites.requests.count { "/sounds/12/" in it })
        sites.freesoundIn = true
        assertEquals("the next start repeats the failed ones", 3, run().done)
    }

    @Test
    fun brokenDownloadIsResumed() {
        sites.dropAfter = 70_000
        store.add(listOf(fs("11")))
        assertEquals(1, run().done)
        assertArrayEquals(sites.audio("11"), file("My list/Bells/11__user11__sound.wav").readBytes())
        assertEquals(1, sites.rangeRequests.size)
    }

    @Test
    fun waitsWhenTheSiteAsksForIt() {
        sites.busyOnce = true
        store.add(listOf(fs("11")))
        assertEquals(1, run().done)
    }

    @Test
    fun onlySelectedSoundsAreLoaded() {
        store.add(listOf(fs("11"), fs("12").copy(selected = false)))
        assertEquals(1, run().total)
        assertEquals(Status.WAITING, item("FREESOUND:12").status)
    }

    @Test
    fun zipOfEverythingAndImportOfABankZip() {
        store.add(listOf(fs("11"), bsb("0042")))
        sites.bankIn = false
        assertEquals(1, run().done)
        assertEquals(Problem.LOGIN, item("BIGSOUNDBANK:42").problem)
        val zip = folder.newFile("favorites.zip").apply { writeBytes(sites.zip("42")) }
        runBlocking { engine.startImport(scope, Uri.parse(zip.path)).join() }
        assertEquals(Status.DONE, item("BIGSOUNDBANK:42").status)
        runBlocking { engine.startZip(scope).join() }
        val made = engine.flow.value.zipUri!!
        ZipFile(made).use { z ->
            assertEquals(setOf("Bells/11__user11__sound.wav", "Wood/42-sound.wav", "Credits.txt"), z.entries().asSequence().map { it.name }.toSet())
        }
    }

    @Test
    fun stopKeepsWhatIsDone() = runBlocking {
        store.add((20..60).map { fs(it.toString()) })
        val job = engine.start(scope)
        while (engine.flow.value.done < 2) kotlinx.coroutines.delay(5)
        engine.stop()
        withTimeout(10_000) { job.join() }
        assertEquals(Outcome.STOPPED, engine.flow.value.outcome)
        assertTrue(store.items.none { it.status == Status.RUNNING })
        assertTrue(store.items.any { it.status == Status.DONE } && store.items.any { it.status == Status.WAITING })
        assertTrue(file("My list/Credits.txt").isFile)
    }

    @Test
    fun nextJobRightAfterTheEndIsNotLost() {
        repeat(30) {
            store.clear()
            store.add(listOf(fs("11")))
            engine.start(scope)
            while (engine.flow.value.running) Thread.onSpinWait()
            runBlocking { engine.startZip(scope).join() }
            assertTrue(engine.flow.value.zipUri != null)
        }
    }

    @Test
    fun accountsAreRecognised() = runBlocking {
        assertEquals(Account.SignedIn("tester"), freesound.account())
        assertTrue(bank.account() is Account.SignedIn)
        sites.freesoundIn = false
        sites.bankIn = false
        assertEquals(Account.SignedOut, freesound.account())
        assertEquals(Account.SignedOut, bank.account())
    }

    @Test
    fun logHasReasonsButNoSecrets() {
        store.add(listOf(fs("404"), bsb("0042")))
        run()
        val text = log.files().first().readText()
        assertTrue(text, "[GONE]" in text)
        assertFalse("token-1" in text)
    }

    @Test
    fun listSurvivesARestart() {
        store.add(listOf(fs("11"), bsb("0042")))
        run()
        store.flush()
        assertEquals(store.items, ListStore(context).items)
    }
}
