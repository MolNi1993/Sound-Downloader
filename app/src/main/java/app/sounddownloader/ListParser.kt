package app.sounddownloader

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.ByteArrayInputStream
import java.util.Locale

data class ParsedList(val title: String, val items: List<SoundItem>, /** Links to other sites. */ val ignored: Int)

/**
 * Reads a download list: an HTML page with links to sound pages. Headings become categories, and the
 * small print next to a link ("note · author · size · license") becomes the details of the sound.
 * Text and Markdown files with addresses in them work as well.
 */
object ListParser {
    private val freesound = Regex(
        """https?://(?:www\.)?freesound\.org/(?:people/([^/\s"'<>]+)/sounds|s)/(\d+)""", RegexOption.IGNORE_CASE,
    )
    private val bank = Regex(
        """https?://(?:www\.)?bigsoundbank\.com/(?:[^/\s"'<>]*-)?s(\d+)\.html""", RegexOption.IGNORE_CASE,
    )
    private val gameArt = Regex(
        """https?://(?:www\.|lpc\.)?opengameart\.org/(content/[\p{L}\p{N}_%-]+|node/\d+)""", RegexOption.IGNORE_CASE,
    )
    private val size = Regex("""^([\d.,]+)\s*([KMG]?)B$""", RegexOption.IGNORE_CASE)
    private val anyUrl = Regex("""https?://[^\s"'<>)\]]+""")

    fun parse(bytes: ByteArray, fileName: String): ParsedList {
        val fallbackTitle = fileName.substringBeforeLast('.').ifBlank { "Sounds" }
        val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8).lowercase(Locale.ROOT)
        val looksLikeHtml = fileName.substringAfterLast('.').lowercase(Locale.ROOT).startsWith("htm") ||
            "<html" in head || "<!doctype html" in head || "<a " in head
        return if (looksLikeHtml) {
            fromHtml(Jsoup.parse(ByteArrayInputStream(bytes), null, ""), fallbackTitle)
        } else {
            fromText(String(bytes, Charsets.UTF_8), fallbackTitle)
        }
    }

    private fun fromHtml(doc: Document, fallbackTitle: String): ParsedList {
        val title = doc.selectFirst("h1")?.text().orEmpty().ifBlank { doc.title() }.ifBlank { fallbackTitle }
        val items = LinkedHashMap<String, SoundItem>()
        val headings = arrayOfNulls<String>(7)
        var ignored = 0
        for (element in doc.body().allElements) {
            val level = element.tagName().takeIf { it.length == 2 && it[0] == 'h' }?.get(1)?.digitToIntOrNull()
            if (level != null && level in 1..6) {
                headings[level] = element.text()
                for (deeper in level + 1..6) headings[deeper] = null
                continue
            }
            if (element.tagName() != "a") continue
            val href = element.attr("href")
            val category = (6 downTo 2).firstNotNullOfOrNull { headings[it] }.orEmpty()
            val item = itemFor(href, element.text(), title, category)
            if (item == null) {
                if (href.startsWith("http", ignoreCase = true)) ignored++
                continue
            }
            items.putIfAbsent(item.key, withDetails(item, details(element)))
        }
        return ParsedList(title, items.values.toList(), ignored)
    }

    /** The small print of a link: a <small> next to it, or else the rest of its list entry. */
    private fun details(link: Element): String {
        link.parent()?.selectFirst("small")?.let { return it.text() }
        val entry = link.parents().firstOrNull { it.tagName() in setOf("li", "tr", "p") } ?: return ""
        if (entry.select("a").size > 1) return ""
        return entry.text().replaceFirst(link.text(), "").trim(' ', '·', '-', '–', ':', '|')
    }

    private fun withDetails(item: SoundItem, details: String): SoundItem {
        if (details.isBlank()) return item
        val parts = details.split(" · ", " | ").map { it.trim() }.filter { it.isNotEmpty() }
        val sizeAt = parts.indexOfFirst { size.matches(it) }
        if (sizeAt < 0) return item.copy(note = details)
        return item.copy(
            note = parts.take(maxOf(0, sizeAt - 1)).joinToString(" · "),
            author = parts.getOrNull(sizeAt - 1) ?: item.author,
            sizeBytes = parseSize(parts[sizeAt]),
            license = parts.getOrNull(sizeAt + 1).orEmpty(),
        )
    }

    private fun fromText(text: String, fallbackTitle: String): ParsedList {
        var title = fallbackTitle
        var category = ""
        var ignored = 0
        val items = LinkedHashMap<String, SoundItem>()
        for (line in text.lineSequence().map { it.trim() }) {
            if (line.startsWith("# ")) title = line.drop(2).trim()
            if (line.startsWith("##")) category = line.trimStart('#').trim()
            for (match in anyUrl.findAll(line)) {
                val item = itemFor(match.value, "", title, category)
                if (item == null) ignored++ else items.putIfAbsent(item.key, item)
            }
        }
        return ParsedList(title, items.values.toList(), ignored)
    }

    private fun itemFor(address: String, text: String, list: String, category: String): SoundItem? {
        freesound.find(address)?.let { m ->
            val user = m.groupValues[1]
            val id = m.groupValues[2].trimStart('0').ifEmpty { return null }
            val url = if (user.isEmpty()) "https://freesound.org/s/$id/" else "https://freesound.org/people/$user/sounds/$id/"
            return SoundItem(Site.FREESOUND, id, url, text.ifBlank { "Freesound $id" }, list, category, author = user)
        }
        bank.find(address)?.let { m ->
            val raw = m.groupValues[1]
            val id = raw.trimStart('0').ifEmpty { return null }
            return SoundItem(
                Site.BIGSOUNDBANK, id, "https://bigsoundbank.com/s$raw.html", text.ifBlank { "BigSoundBank $raw" }, list, category,
            )
        }
        gameArt.find(address)?.let { m ->
            val path = m.groupValues[1]
            val id = path.substringAfter('/').lowercase(Locale.ROOT)
            return SoundItem(Site.OPENGAMEART, id, "${Site.OPENGAMEART.home}/$path", text.ifBlank { "OpenGameArt $id" }, list, category)
        }
        return null
    }

    fun parseSize(text: String): Long {
        val match = size.find(text.trim()) ?: return 0
        var number = match.groupValues[1]
        // "1.234,5" and "1,234.5": the last separator is the decimal one, the other groups thousands.
        val decimal = maxOf(number.lastIndexOf(','), number.lastIndexOf('.'))
        if (decimal >= 0) {
            number = number.substring(0, decimal).filter { it.isDigit() } + "." + number.substring(decimal + 1)
        }
        val factor = when (match.groupValues[2].uppercase(Locale.ROOT)) {
            "K" -> 1e3
            "M" -> 1e6
            "G" -> 1e9
            else -> 1.0
        }
        return Math.round((number.toDoubleOrNull() ?: 0.0) * factor)
    }
}
