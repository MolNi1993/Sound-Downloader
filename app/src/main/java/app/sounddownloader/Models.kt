package app.sounddownloader

import org.json.JSONArray
import org.json.JSONObject

enum class Site(val label: String, val home: String, val loginPath: String) {
    FREESOUND("Freesound", "https://freesound.org", "/home/login/"),
    BIGSOUNDBANK("BigSoundBank", "https://bigsoundbank.com", "/account/"),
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
    /** Number of the sound without leading zeros. */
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
    val savedUri: String = "",
    val savedName: String = "",
    val savedBytes: Long = 0,
    /** BigSoundBank only: number of the sound if it is a favorite now, as the site writes it. */
    val heart: String = "",
    /** Whether the app has set that heart and may remove it again. */
    val heartByApp: Boolean = false,
) {
    /** Marked and waiting for the user to start the download on the site. */
    val waitsForPage: Boolean get() = site == Site.BIGSOUNDBANK && heart.isNotEmpty() && selected && status != Status.DONE

    val key: String get() = "${site.name}:$id"

    fun toJson(): JSONObject = JSONObject()
        .put("site", site.name).put("id", id).put("url", url).put("title", title).put("list", list)
        .put("category", category).put("note", note).put("author", author).put("license", license)
        .put("licenseUrl", licenseUrl)
        .put("size", sizeBytes).put("selected", selected).put("status", status.name).put("problem", problem.name)
        .put("savedUri", savedUri).put("savedName", savedName).put("savedBytes", savedBytes)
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
            savedUri = o.optString("savedUri"),
            savedName = o.optString("savedName"),
            savedBytes = o.optLong("savedBytes"),
            heart = o.optString("heart"),
            heartByApp = o.optBoolean("heartByApp"),
        )
    }
}

fun List<SoundItem>.toJson(): String = JSONArray().also { a -> forEach { a.put(it.toJson()) } }.toString()

fun soundItemsFromJson(text: String): List<SoundItem> {
    val array = JSONArray(text)
    return (0 until array.length()).mapNotNull { i -> runCatching { SoundItem.fromJson(array.getJSONObject(i)) }.getOrNull() }
}
