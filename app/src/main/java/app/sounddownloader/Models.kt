package app.sounddownloader

import org.json.JSONArray
import org.json.JSONObject

enum class Site(
    val label: String,
    val home: String,
    /** The sign-in page, or null if downloads need no account. */
    val loginPath: String?,
    /** Shortest time between two requests, where the site asks for one ("Crawl-delay" in robots.txt). */
    val restSeconds: Int = 0,
) {
    FREESOUND("Freesound", "https://freesound.org", "/home/login/"),
    BIGSOUNDBANK("BigSoundBank", "https://bigsoundbank.com", "/account/"),
    OPENGAMEART("OpenGameArt", "https://opengameart.org", null, restSeconds = 10),
}

enum class Status { WAITING, RUNNING, DONE, FAILED }

/** Why something did not work. Every value has its own text for the user. */
enum class Problem {
    NONE,
    /** Not signed in, or the session has ended. */
    LOGIN,
    /** The sound no longer exists. */
    GONE,
    /** The site refuses access. */
    REFUSED,
    /** The site wants a person to confirm something in the browser. */
    CHECK,
    /** Too many requests. */
    BUSY,
    /** The site allows no more downloads today. Nothing is wrong with the sound; it can follow later. */
    LIMIT,
    NETWORK,
    SERVER,
    /** The built-in browser (Android System WebView) does not work. */
    BROWSER,
    /** The page does not look as expected. */
    LAYOUT,
    /** The ZIP file does not contain the sound. */
    NOT_IN_ZIP,
    STORAGE,
}

data class SoundItem(
    val site: Site,
    /** Number of the sound without leading zeros; OpenGameArt: the last part of the address. */
    val id: String,
    val url: String,
    val title: String,
    val list: String = "",
    val category: String = "",
    val note: String = "",
    val author: String = "",
    val license: String = "",
    val licenseUrl: String = "",
    val sizeBytes: Long = 0,
    val selected: Boolean = true,
    val status: Status = Status.WAITING,
    val problem: Problem = Problem.NONE,
    /** The saved files; a page of OpenGameArt can have several. */
    val saved: List<Saved> = emptyList(),
    /** How the author wants to be named, in the author's own words. */
    val notice: String = "",
    /** BigSoundBank only: number of the sound if it is a favorite now, as the site writes it. */
    val heart: String = "",
    /** Whether the app has set that heart and may remove it again. */
    val heartByApp: Boolean = false,
) {
    /** Marked and waiting for the user to start the download on the site. */
    val waitsForPage: Boolean get() = site == Site.BIGSOUNDBANK && heart.isNotEmpty() && selected && status != Status.DONE

    val key: String get() = "${site.name}:$id"
    val savedBytes: Long get() = saved.sumOf { it.bytes }

    fun toJson(): JSONObject = JSONObject()
        .put("site", site.name).put("id", id).put("url", url).put("title", title).put("list", list)
        .put("category", category).put("note", note).put("author", author).put("license", license)
        .put("licenseUrl", licenseUrl)
        .put("size", sizeBytes).put("selected", selected).put("status", status.name).put("problem", problem.name)
        .put("saved", JSONArray().also { a -> saved.forEach { a.put(JSONObject().put("uri", it.uri).put("name", it.name).put("bytes", it.bytes)) } })
        .put("notice", notice)
        .put("heart", heart).put("heartByApp", heartByApp)

    companion object {
        fun fromJson(o: JSONObject) = SoundItem(
            site = Site.valueOf(o.getString("site")),
            id = o.getString("id"),
            url = o.getString("url"),
            title = o.optString("title"),
            list = o.optString("list"),
            category = o.optString("category"),
            note = o.optString("note"),
            author = o.optString("author"),
            license = o.optString("license"),
            licenseUrl = o.optString("licenseUrl"),
            sizeBytes = o.optLong("size"),
            selected = o.optBoolean("selected", true),
            // A run that was cut off leaves "running" behind; those sounds are simply still to do.
            status = Status.valueOf(o.optString("status", "WAITING")).let { if (it == Status.RUNNING) Status.WAITING else it },
            problem = runCatching { Problem.valueOf(o.optString("problem", "NONE")) }.getOrDefault(Problem.NONE),
            saved = savedFrom(o),
            notice = o.optString("notice"),
            heart = o.optString("heart"),
            heartByApp = o.optBoolean("heartByApp"),
        )

        private fun savedFrom(o: JSONObject): List<Saved> {
            val files = o.optJSONArray("saved")
            if (files != null) return (0 until files.length()).map { i -> files.getJSONObject(i).let { Saved(it.getString("uri"), it.getString("name"), it.getLong("bytes")) } }
            // Lists from version 2 and earlier know one file per sound.
            val uri = o.optString("savedUri").ifEmpty { return emptyList() }
            return listOf(Saved(uri, o.optString("savedName"), o.optLong("savedBytes")))
        }
    }
}

fun List<SoundItem>.toJson(): String = JSONArray().also { a -> forEach { a.put(it.toJson()) } }.toString()

fun soundItemsFromJson(text: String): List<SoundItem> {
    val array = JSONArray(text)
    return (0 until array.length()).mapNotNull { i -> runCatching { SoundItem.fromJson(array.getJSONObject(i)) }.getOrNull() }
}
