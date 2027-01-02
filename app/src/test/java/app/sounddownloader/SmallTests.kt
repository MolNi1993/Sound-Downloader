package app.sounddownloader

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SmallTests {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun logPeriods() {
        val settings = Settings(context)
        var now = settings.firstStart
        val log = DebugLog(context, settings) { now }
        val hour = 3_600_000L
        log.startSession()
        assertTrue("first 24 hours", log.isActive())
        now += 23 * hour
        assertTrue(log.isActive())
        now += 2 * hour
        assertFalse("later without a restart", log.isActive())
        log.startSession()
        assertTrue("first minute after a restart", log.isActive())
        now += 61_000
        assertFalse(log.isActive())
        assertNull(log.activeUntil())
        settings.update { it.copy(logMinutes = 10) }
        assertTrue("longer period from the settings", log.isActive())
        now += 10 * 60_000
        assertFalse(log.isActive())
        log.setManual(true)
        assertTrue("switched on by hand", log.isActive())
        log.setManual(false)
        assertFalse(log.isActive())
        settings.update { it.copy(logPermanent = true) }
        assertTrue("permanent", log.isActive())
    }

    @Test
    fun failuresAreLoggedEvenWhileTheLogIsOff() {
        val settings = Settings(context)
        var now = settings.firstStart + 48 * 3_600_000L
        val log = DebugLog(context, settings) { now }
        log.startSession()
        now += 10 * 60_000
        assertFalse(log.isActive())
        repeat(50) { log.i(R.string.log_heart_added, "mark$it.") }
        assertFalse("nothing is written as long as all is well", "mark" in log.files().first().readText())
        log.problem(R.string.log_item_failed, "Sound", Problem.LAYOUT, "details")
        log.i(R.string.log_heart_added, "later.")
        log.problem(R.string.log_item_failed, "Other", Problem.SERVER, "more")
        val lines = log.files().single().readText().lines()
        assertEquals("the last steps lead to the failure", listOf("mark20.", "mark49."), lines.filter { "mark" in it }.let { l -> listOf(l.first(), l.last()).map { it.substringAfterLast(' ') } })
        assertEquals(30, lines.count { "mark" in it })
        assertTrue(lines.indexOfFirst { "mark49" in it } < lines.indexOfFirst { "[LAYOUT] (details)" in it })
        assertEquals(1, lines.count { "later." in it })
        log.startSession()
        log.problem(R.string.log_error)
        assertFalse("a new use starts with an empty file", "later." in log.files().first { "mark" !in it.readText() }.readText())
    }

    @Test
    fun everyUseHasItsOwnLogFile() {
        val settings = Settings(context)
        var now = settings.firstStart
        val log = DebugLog(context, settings) { now }
        log.startSession()
        log.flush()
        now += 5000
        log.startSession()
        assertEquals(2, log.files().size)
    }

    @Test
    fun namesAreSafe() {
        assertEquals("a b c.wav", cleanName("a/b:c.wav"))
        assertEquals("up", cleanName("../up"))
        assertEquals("Sounds", cleanName(" .. "))
        assertEquals(100, cleanName("x".repeat(300) + ".wav").length)
        assertTrue(cleanName("x".repeat(300) + ".wav").endsWith(".wav"))
    }

    @Test
    fun fileNamesFromHeaders() {
        assertEquals("a b.zip", Answers.fileName("attachment; filename=\"a b.zip\""))
        assertEquals("plain.zip", Answers.fileName("attachment; filename=plain.zip"))
        assertEquals("fürth.wav", Answers.fileName("attachment; filename=\"x.wav\"; filename*=UTF-8''f%C3%BCrth.wav"))
        assertNull(Answers.fileName("inline"))
    }

    @Test
    fun allLanguagesAreComplete() {
        val placeholder = Regex("""%\d\$[sd]""")
        val ids = R.string::class.java.fields.filter { it.name != "app_name" && context.resources.getResourcePackageName(it.getInt(null)) == context.packageName }
        val english = Languages.wrap(context, "en")
        assertTrue(ids.size > 100)
        for (language in Languages.all.filter { it.code != "en" }) {
            val c = Languages.wrap(context, language.code)
            var same = 0
            for (id in ids.filter { f -> f.name.first().isLowerCase() }) {
                val a = english.resources.getText(id.getInt(null)).toString()
                val b = c.resources.getText(id.getInt(null)).toString()
                assertEquals("${language.code}/${id.name}", placeholder.findAll(a).map { it.value }.toList().sorted(), placeholder.findAll(b).map { it.value }.toList().sorted())
                if (a == b) same++
            }
            assertTrue("${language.code}: $same texts are still English", same < 60)
        }
    }

    @Test
    fun listsOfEarlierVersionsStayUsable() {
        val old = """[{"site":"FREESOUND","id":"11","url":"u","title":"T","status":"DONE","savedUri":"content://x/1","savedName":"a.wav","savedBytes":5},{"site":"BIGSOUNDBANK","id":"42","url":"u","title":"B","status":"RUNNING"}]"""
        val items = soundItemsFromJson(old)
        assertEquals(listOf(Saved("content://x/1", "a.wav", 5)), items[0].saved)
        assertEquals(emptyList<Saved>(), items[1].saved)
        assertEquals(Status.WAITING, items[1].status)
        val new = items.map { it.copy(notice = "n", saved = it.saved + Saved("content://x/2", "b.wav", 7)) }
        assertEquals(new, soundItemsFromJson(new.toJson()))
        assertEquals(12, new[0].savedBytes)
    }

    @Test
    fun timesAndNumbers() {
        val c = Languages.wrap(context, "de")
        assertEquals("1:05", c.durationText(65_000))
        assertEquals("1:00:05", c.durationText(3_605_000))
        assertEquals("8,6\u00A0MB", c.sizeText(8_600_000))
        assertEquals("42\u00A0%", c.percentText(42.9f))
    }
}
