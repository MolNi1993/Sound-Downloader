package app.sounddownloader

import android.app.NotificationManager
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The whole way on a real Android: sign-in in the browser view, service, notification, saved files, ZIP. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SoundApp
    private val sites = FakeSites()
    private val server = MockWebServer()
    private var browserWorks = false

    @Before
    fun setUp() {
        server.dispatcher = sites
        server.start()
        val base = "http://localhost:${server.port}"
        val homes = Site.entries.associateWith { base }
        app.graph = Graph(app, homes)
        // Needs a working Android System WebView: run with "-e browser true". Otherwise a plain connection
        // stands in for the browser, and everything around it is still tested.
        browserWorks = InstrumentationRegistry.getArguments().getString("browser") == "true"
        android.util.Log.i("DeviceTest", "browser works: $browserWorks")
        if (!browserWorks) {
            val plain = PlainWeb()
            app.graph = Graph(app, homes) { plain }
        }
        app.graph.settings.update { it.copy(languageChosen = true, pauseSeconds = 2) }
        app.graph.store.clear()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun text(id: Int, vararg args: Any) = Languages.wrap(app, app.graph.settings.value.language).getString(id, *args)

    private fun count(pattern: String) = app.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf(pattern), null,
    )!!.use { it.count }

    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun signedIn() = app.graph.accounts.flow.value[Site.FREESOUND] == Account.SignedIn("tester")

    private fun download(name: String, folder: String): Pair<String, ByteArray>? {
        val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH)
        return app.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI, columns, "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf(name.replace(".", "%."), "Download/Sound Downloader/$folder/%"), null,
        )!!.use { c ->
            if (!c.moveToFirst()) return null
            val uri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0).toString())
            c.getString(1) to app.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        }
    }

    @Test
    fun signInDownloadAndZip() {
        org.junit.Assume.assumeTrue(browserWorks)
        sites.realSignIn = true
        android.webkit.CookieManager.getInstance().removeAllCookies(null)
        app.graph.store.add(
            listOf(
                SoundItem(Site.FREESOUND, "11", "https://freesound.org/people/user11/sounds/11/", "Bell", "Device test", "Bells", sizeBytes = 200_000),
                SoundItem(Site.FREESOUND, "12", "https://freesound.org/people/user12/sounds/12/", "Rain", "Device test", "Rain", sizeBytes = 200_000),
            ),
        )
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(60_000) { app.graph.accounts.flow.value[Site.FREESOUND] == Account.SignedOut }
            compose.onNodeWithText(text(R.string.start_download, 2)).performClick()
            compose.waitUntil(60_000) { shown(text(R.string.sign_in_needed, "Freesound")) }
            val buttons = compose.onAllNodesWithText(text(R.string.sign_in))
            buttons[buttons.fetchSemanticsNodes().size - 1].performClick()
            // The test page signs in by itself, and the app then closes it.
            compose.waitUntil(120_000) { signedIn() }
            compose.waitUntil(60_000) { signedIn() && shown(text(R.string.start_download, 2)) }

            compose.onNodeWithText(text(R.string.start_download, 2)).performClick()
            compose.waitUntil(60_000) { app.graph.engine.flow.value.running }
            val manager = app.getSystemService(NotificationManager::class.java)
            compose.waitUntil(30_000) { manager.activeNotifications.any { it.isOngoing } }
            compose.waitUntil(120_000) { !app.graph.engine.flow.value.running }
            assertEquals(Outcome.FINISHED, app.graph.engine.flow.value.outcome)
            assertEquals(2, app.graph.engine.flow.value.done)

            val bell = download("11__user11__sound.wav", "Device test")
            assertNotNull(bell)
            assertEquals("Download/Sound Downloader/Device test/Bells/", bell!!.first)
            assertArrayEquals(sites.audio("11"), bell.second)
            assertTrue("user12" in String(download("Credits.txt", "Device test")!!.second))

            // A second download replaces the file instead of adding a copy.
            app.graph.store.updateAll { it.copy(status = Status.WAITING) }
            it.onActivity { activity -> DownloadService.start(activity) }
            compose.waitUntil(120_000) { app.graph.engine.flow.value.let { s -> !s.running && s.done == 2 && s.outcome == Outcome.FINISHED } && app.graph.store.items.all { i -> i.status == Status.DONE } }
            assertEquals(1, count("11__user11__sound%.wav"))

            it.onActivity { app.graph.accounts.signOut(Site.FREESOUND) }
            compose.waitUntil(60_000) { app.graph.accounts.flow.value[Site.FREESOUND] == Account.SignedOut }
        }
    }

    /** Two files of the same name on one page of OpenGameArt: both are kept, and a second run replaces them. */
    @Test
    fun severalFilesOfOneArtPage() {
        sites.artFiles = listOf("owl.wav" to "owl.wav", "owl_0.wav" to "owl.wav")
        app.graph.store.add(listOf(SoundItem(Site.OPENGAMEART, "owl-calls", "https://opengameart.org/content/owl-calls", "Owl calls", "Device art", "Owls")))
        ActivityScenario.launch(MainActivity::class.java).use {
            repeat(2) { round ->
                app.graph.store.updateAll { it.copy(status = Status.WAITING) }
                it.onActivity { activity -> DownloadService.start(activity) }
                compose.waitUntil(180_000) { app.graph.store.items.all { i -> i.status == Status.DONE } && !app.graph.engine.flow.value.running }
                assertEquals("round $round", 2, app.graph.store.items.single().saved.map { f -> f.uri }.distinct().size)
                assertArrayEquals(sites.audio("owl.wav"), download("owl.wav", "Device art")!!.second)
                assertArrayEquals(sites.audio("owl_0.wav"), download("2_owl.wav", "Device art")!!.second)
                assertEquals("round $round", 2, count("%owl%.wav"))
            }
        }
        assertEquals("the app keeps to the rest the site asks for", true, sites.artTimes.zipWithNext { a, b -> b - a }.all { it > 9_000 })
    }

    @Test
    fun zipIsSavedAndCanBeRead() {
        app.graph.store.add(
            listOf(
                SoundItem(Site.FREESOUND, "11", "https://freesound.org/people/user11/sounds/11/", "Bell", "Device ZIP", "Bells", sizeBytes = 200_000),
                SoundItem(Site.BIGSOUNDBANK, "42", "https://bigsoundbank.com/s0042.html", "Wood", "Device ZIP", "Wood", sizeBytes = 200_000),
            ),
        )
        ActivityScenario.launch(MainActivity::class.java).use {
            it.onActivity { activity -> DownloadService.start(activity) }
            val manager = app.getSystemService(NotificationManager::class.java)
            compose.waitUntil(60_000) { manager.activeNotifications.any { n -> n.isOngoing } }
            compose.waitUntil(120_000) { app.graph.store.items.any { i -> i.waitsForPage } && !app.graph.engine.flow.value.running }
            compose.waitUntil(30_000) { shown(text(R.string.bank_step_title)) }
            app.graph.engine.startBankFile(
                app.graph.scope,
                object : BankFile {
                    override suspend fun receive(target: java.io.File, onProgress: (Long, Long?) -> Unit): Downloaded {
                        target.writeBytes(sites.zip("42,7"))
                        return Downloaded("favorites.zip", target.length())
                    }

                    override fun stop() = Unit
                    override fun close() = Unit
                },
            )
            compose.waitUntil(120_000) { app.graph.store.items.all { i -> i.status == Status.DONE } && !app.graph.engine.flow.value.running }
            assertEquals(setOf("7"), sites.hearts.toSet())
        }
        val job = app.graph.engine.startZip(app.graph.scope)
        kotlinx.coroutines.runBlocking { job.join() }
        kotlinx.coroutines.runBlocking { app.graph.engine.startZip(app.graph.scope).join() }
        assertEquals(1, count("Device ZIP%.zip"))
        val zip = download("Device ZIP.zip", "Device ZIP")
        assertNotNull(zip)
        val names = java.util.zip.ZipInputStream(zip!!.second.inputStream()).use { z -> generateSequence { z.nextEntry?.name }.toSet() }
        // Android adds a number if files from an earlier installation are still there.
        assertEquals(setOf("Bells/11__user11__sound.wav", "Wood/42-sound.wav", "Credits.txt"), names.map { it.replace(Regex(""" \(\d+\)"""), "") }.toSet())
        assertEquals(1, count("42-sound%.wav"))
    }
}
