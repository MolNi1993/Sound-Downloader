package app.sounddownloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListParserTest {
    private val html = """
        <!DOCTYPE html><html lang="de"><meta charset="utf-8"><title>Seitentitel</title><h1>Klänge für den Test</h1>
        <h2>1. Freesound</h2><h3>Glocke</h3><ul>
        <li><label><input type="checkbox"><span><a href="https://freesound.org/people/tester_a/sounds/1001/">Bell.wav</a><small>große Glocke, zwei Schläge · tester_a · 8,6 MB · CC0</small></span></label></li>
        <li><label><input type="checkbox"><span><a href="https://freesound.org/people/tester_b/sounds/1002/">Small bell</a><small>kleine Glocke · tester_b · 82,3 KB · CC BY 4.0</small></span></label></li></ul>
        <h3>Regen</h3><p><a href="https://freesound.org/s/1003/">Rain</a></p>
        <h2>2. BigSoundBank</h2><h3>Glocke</h3><ul>
        <li><a href="https://bigsoundbank.com/s0042.html">Church</a> <small>Kirche · Tester C · 609 KB · CC0</small></li>
        <li><a href="https://bigsoundbank.com/church-bell-2-s0043.html">Church 2</a></li>
        <li><a href="https://freesound.org/people/tester_a/sounds/1001/">Bell.wav again</a></li>
        <li><a href="https://example.org/other">Other</a></li></ul></html>
    """.trimIndent()

    @Test
    fun readsHtmlList() {
        val list = ListParser.parse(html.toByteArray(), "liste.html")
        assertEquals("Klänge für den Test", list.title)
        assertEquals(listOf("1001", "1002", "1003", "42", "43"), list.items.map { it.id })
        assertEquals(1, list.ignored)
        val bell = list.items.first()
        assertEquals("Bell.wav", bell.title)
        assertEquals("Glocke", bell.category)
        assertEquals("große Glocke, zwei Schläge", bell.note)
        assertEquals("tester_a", bell.author)
        assertEquals("CC0", bell.license)
        assertEquals(8_600_000L, bell.sizeBytes)
        assertEquals("CC BY 4.0", list.items[1].license)
        assertEquals("Regen", list.items[2].category)
        val church = list.items[3]
        assertEquals(Site.BIGSOUNDBANK, church.site)
        assertEquals("https://bigsoundbank.com/s0042.html", church.url)
        assertEquals(609_000L, church.sizeBytes)
        assertEquals("Glocke", church.category)
    }

    @Test
    fun readsLinksToOpenGameArt() {
        val page = """<h1>Sounds</h1><h2>3. OpenGameArt</h2><p>No account.</p><h3>Owls</h3><ul>
            <li><label><input type="checkbox"><span><a href="https://opengameart.org/content/Owl-calls">Owl calls (owl.zip)</a><small>calls at night, a tiny ZIP · Museum &amp; Park, uploaded by tester_d · 115 KB · CC0</small></span></label></li>
            <li><a href="http://www.opengameart.org/node/4711?page=1#comments">Older page</a></li><li><a href="https://lpc.opengameart.org/content/steps-2">Steps</a></li>
            <li><a href="https://opengameart.org/content/owl-calls">again</a></li><li><a href="https://opengameart.org/users/tester-d">a person</a></li></ul>"""
        val list = ListParser.parse(page.toByteArray(), "list.html")
        assertEquals(listOf("owl-calls", "4711", "steps-2"), list.items.map { it.id })
        assertEquals(1, list.ignored)
        val owl = list.items.first()
        assertEquals(SoundItem(Site.OPENGAMEART, "owl-calls", "https://opengameart.org/content/Owl-calls", "Owl calls (owl.zip)", "Sounds", "Owls", "calls at night, a tiny ZIP", "Museum & Park, uploaded by tester_d", "CC0", sizeBytes = 115_000), owl)
        assertEquals("https://opengameart.org/node/4711", list.items[1].url)
        val text = ListParser.parse("See https://opengameart.org/content/owl-calls.".toByteArray(), "list.txt")
        assertEquals(listOf("owl-calls"), text.items.map { it.id })
    }

    @Test
    fun readsPlainText() {
        val text = "# My sounds\n## Water\nhttps://freesound.org/people/tester_a/sounds/77/\n" +
            "- [Lake](https://bigsoundbank.com/lake-s0500.html)\nhttps://example.org/x"
        val list = ListParser.parse(text.toByteArray(), "list.txt")
        assertEquals("My sounds", list.title)
        assertEquals(listOf("77", "500"), list.items.map { it.id })
        assertTrue(list.items.all { it.category == "Water" })
        assertEquals(1, list.ignored)
    }

    @Test
    fun readsSizes() {
        assertEquals(1_800_000L, ListParser.parseSize("1,8 MB"))
        assertEquals(1_800_000L, ListParser.parseSize("1.8 MB"))
        assertEquals(1_234_500L, ListParser.parseSize("1.234,5 KB"))
        assertEquals(867_000L, ListParser.parseSize("867 KB"))
        assertEquals(0L, ListParser.parseSize("CC0"))
    }

    @Test
    fun emptyFileGivesEmptyList() {
        assertEquals(0, ListParser.parse(ByteArray(0), "x.html").items.size)
    }
}
