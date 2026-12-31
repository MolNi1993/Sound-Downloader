package app.sounddownloader

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okio.Buffer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Copies of both sites, reduced to the parts the app relies on. All names are invented. */
class FakeSites : Dispatcher() {
    val requests = CopyOnWriteArrayList<String>()
    val hearts = linkedSetOf("7") // a favorite the user already had
    @Volatile var freesoundIn = true
    /** With this on, signing in works through the forms and cookies of the pages, as on the real sites. */
    @Volatile var realSignIn = false
    @Volatile var bankIn = true
    @Volatile var interstitial = false
    @Volatile var dropAfter: Int? = null
    @Volatile var busyOnce = false
    @Volatile var zipNames: (String) -> String = { "$it-sound.wav" }
    val rangeRequests = CopyOnWriteArrayList<String>()

    fun audio(id: String) = ByteArray(200_000) { (it * 31 + id.hashCode()).toByte() }

    private fun html(body: String) = MockResponse.Builder().setHeader("Content-Type", "text/html; charset=utf-8").body(body).build()
    private fun redirect(to: String) = MockResponse.Builder().code(302).setHeader("Location", to).build()

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        requests += "${request.method} $path"
        if (realSignIn) {
            val cookies = request.headers["Cookie"].orEmpty()
            freesoundIn = "sessionid=abc" in cookies
            bankIn = "bank=xyz" in cookies
            if (request.method == "POST" && path == "/home/login/") {
                return MockResponse.Builder().code(302).setHeader("Location", "/people/tester/").setHeader("Set-Cookie", "sessionid=abc; Path=/; HttpOnly").build()
            }
            if (path == "/home/login/") {
                return html("""<form id="loginForm" method="post" action="/home/login/"><input name="username"><input type="submit" id="go"></form>
                    <script>document.getElementById("go").click()</script>""")
            }
            if (path == "/people/tester/") return html("<h1>tester</h1>")
        }
        val sound = Regex("""^/people/([^/]+)/sounds/(\d+)/(download/.*)?$""").find(path)
        return when {
            path == "/home/" -> redirect(if (freesoundIn) "/people/tester/" else "/home/login/?next=/home/")
            path == "/home/login/" -> html("<form id=\"loginForm\"></form>")
            sound != null && sound.groupValues[2] == "404" -> MockResponse.Builder().code(404).build()
            sound != null && sound.groupValues[3].isEmpty() -> html(
                """<p>12.5 KB</p><a title="license" href="http://creativecommons.org/licenses/by/4.0/">Attribution 4.0</a>
                   <a class="btn" href="$path""" + "download/${sound.groupValues[2]}__${sound.groupValues[1]}__sound.wav\">Download</a>",
            )
            sound != null -> audioAnswer(sound.groupValues[2], request)
            path == "/account/" -> html(if (bankIn) accountPage() else """<form id="form-connexion"><input type="password" autocomplete="current-password"></form>""")
            path == "/modules/favoris_api.php" -> toggle(request)
            path == "/download.php" -> bankDownload(request)
            path == "/temp/favorites.zip" -> zipAnswer(lastFiles)
            path.startsWith("/s") && path.endsWith(".html") -> html(heartPage(path.removePrefix("/s").removeSuffix(".html")))
            else -> MockResponse.Builder().code(500).build()
        }
    }

    private fun audioAnswer(id: String, request: RecordedRequest): MockResponse {
        if (!freesoundIn) return redirect("/home/login/?next=/")
        if (busyOnce) {
            busyOnce = false
            return MockResponse.Builder().code(429).setHeader("Retry-After", "2").build()
        }
        val data = audio(id)
        val range = request.headers["Range"]
        val builder = MockResponse.Builder().setHeader("Content-Type", "audio/x-wav").setHeader("ETag", "\"tag$id\"")
        if (range != null) {
            rangeRequests += range
            val from = range.removePrefix("bytes=").removeSuffix("-").toInt()
            return builder.code(206).body(Buffer().write(data, from, data.size - from)).build()
        }
        dropAfter?.let { limit ->
            dropAfter = null
            // Announces everything but delivers only a part, like a broken connection.
            return builder.body(Buffer().write(data, 0, limit)).setHeader("Content-Length", data.size.toString())
                .onResponseEnd(mockwebserver3.SocketEffect.CloseSocket()).build()
        }
        return builder.body(Buffer().write(data)).build()
    }

    private fun heartPage(number: String): String {
        val id = number.trimStart('0')
        if (!bankIn) return """<h1>Sound <a class="favori-btn favori-btn-login" href="/account/"></a></h1>"""
        val on = id in hearts
        return """<meta name="csrf-token" content="token-1"><h1>Sound $id<button class="favori-btn${if (on) " active" else ""}"
            data-type="son" data-id="$id" data-fav="${if (on) 1 else 0}"></button></h1>
            <a class="favori-btn" data-type="son" data-id="999" data-fav="0"></a>
            <form action="/download.php" method="post"><input name="id" type="hidden" value="$number"></form>"""
    }

    private fun fields(request: RecordedRequest): Map<String, String> =
        request.body!!.utf8().split('&').associate { java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    private fun toggle(request: RecordedRequest): MockResponse {
        val f = fields(request)
        check(f["csrf_token"] == "token-1" && f["content_type"] == "son" && f["action"] == "toggle")
        val id = f.getValue("content_id")
        val on = hearts.add(id) || !hearts.remove(id)
        return MockResponse.Builder().setHeader("Content-Type", "application/json").body("""{"ok":true,"favorited":$on}""").build()
    }

    private fun accountPage() = """<a href="?mode=deconnexion">Log out</a><form action="?mode=password"><input type="password" autocomplete="current-password"></form><div class="favoris-section">${hearts.joinToString("") { """<div class="favori-item" data-type="son" data-id="$it"><button class="favori-btn active"></button></div>""" }}
        <div id="favoris-download-wrapper"><form id="favoris-download-form" action="/download.php" method="post"><select name="format"><option value="wav" selected>WAV</option>
        <option value="mp3">MP3</option></select><input name="files" type="hidden" value="${hearts.joinToString(",")}"><button name="button" value="Download">Download</button></form></div></div>"""

    @Volatile var lastFiles = ""
    @Volatile var lastFormat = ""

    private fun bankDownload(request: RecordedRequest): MockResponse {
        val f = fields(request)
        lastFiles = f.getValue("files")
        lastFormat = f.getValue("format")
        return if (interstitial) html("""<p>Your download starts shortly.</p><a href="/temp/favorites.zip">Download didn't start? Click here</a>""") else zipAnswer(lastFiles)
    }

    fun zip(files: String): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            files.split(',').filter { it.isNotEmpty() }.forEach {
                zip.putNextEntry(ZipEntry(zipNames(it)))
                zip.write(audio(it))
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("license.txt"))
            zip.write("CC0".toByteArray())
            zip.closeEntry()
        }
    }.toByteArray()

    private fun zipAnswer(files: String) = MockResponse.Builder().setHeader("Content-Type", "application/zip")
        .setHeader("Content-Disposition", "attachment; filename=\"favorites.zip\"").body(Buffer().write(zip(files))).build()
}

class MemoryCookies : CookieJar {
    override fun loadForRequest(url: HttpUrl): List<Cookie> = emptyList()
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
}

/** Keeps files in a folder on disk, addressed by their path. */
class FolderStorage(private val root: File) : Storage {
    override fun write(folders: List<String>, name: String, keep: Set<String>, fill: (OutputStream) -> Unit): Saved {
        val file = File(root, (folders + name).joinToString("/")).apply { parentFile!!.mkdirs() }
        file.outputStream().use(fill)
        return Saved(file.path, file.name, file.length())
    }

    override fun open(uri: String): InputStream = File(uri).takeIf { it.isFile }?.let { ByteArrayInputStream(it.readBytes()) } ?: throw FileNotFoundException(uri)
    override fun exists(uri: String) = File(uri).isFile
    override fun describe() = "Test"
}
