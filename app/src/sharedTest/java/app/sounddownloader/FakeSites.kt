package app.sounddownloader

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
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

/** Copies of the sites, reduced to the parts the app relies on. All names are invented. */
class FakeSites : Dispatcher() {
    val requests = CopyOnWriteArrayList<String>()
    val hearts = linkedSetOf("7") // a favorite the user already had
    @Volatile var freesoundIn = true
    /** With this on, signing in works through the forms and cookies of the pages, as on the real sites. */
    @Volatile var realSignIn = false
    @Volatile var bankIn = true
    /** Seconds until the download page sends its form by itself; null: only by a tap, as in apps. */
    @Volatile var startsAfter: Int? = null
    @Volatile var dropAfter: Int? = null
    @Volatile var audioSize = 200_000
    @Volatile var slow = false
    /** Address of a separate file server, and whether downloads lead there. */
    @Volatile var fileServer = ""
    @Volatile var redirectToFileServer = false
    @Volatile var fileServerAllowsReading = true
    @Volatile var busyOnce = false
    /** Downloads that Freesound still allows today. */
    @Volatile var freesoundLeft = Int.MAX_VALUE
    /** With this off, the page still offers the download although the limit has been reached meanwhile. */
    @Volatile var limitOnPage = true
    @Volatile var zipNames: (String) -> String = { "$it-sound.wav" }
    val rangeRequests = CopyOnWriteArrayList<String>()

    /** Files of every OpenGameArt page: name on the server and name that the site shows. */
    @Volatile var artFiles = listOf("owl_0.zip" to "owl.zip")
    /** Start of the addresses of those files. */
    @Volatile var artServer = "https://opengameart.org"
    @Volatile var artBroken = ""
    /** With this on, OpenGameArt first wants to see a person. */
    @Volatile var artCheck = false
    val artTimes = CopyOnWriteArrayList<Long>()

    fun audio(id: String) = ByteArray(audioSize) { (it * 31 + it / 251 + id.hashCode()).toByte() }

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
            if (request.method == "POST" && path == "/account/") {
                return MockResponse.Builder().code(302).setHeader("Location", "/account/").setHeader("Set-Cookie", "bank=xyz; Path=/; HttpOnly").build()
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
            path.startsWith("/files/") -> audioAnswer(path.substringAfterLast('/'), request).let { answer ->
                check("Cookie" !in request.headers.names()) { "the session must not leave the site" }
                if (fileServerAllowsReading) answer.newBuilder().setHeader("Access-Control-Allow-Origin", "*").build() else answer
            }
            path == "/robots.txt" -> MockResponse.Builder().setHeader("Content-Type", "text/plain; charset=utf-8").body("User-agent: *\n").build()
            path == "/people/tester/" -> html("<h1>tester</h1>")
            path == "/home/login/" -> html("<form id=\"loginForm\"></form>")
            sound != null && sound.groupValues[2] == "404" -> MockResponse.Builder().code(404).build()
            // The button as in templates/sounds/sound.html of github.com/MTG/freesound
            sound != null && sound.groupValues[3].isEmpty() && freesoundLeft <= 0 && limitOnPage -> html(
                """<title>Freesound - Sound</title><p>12.5 KB</p><a class="no-hover btn-primary opacity-050" href="javascript:void(0);" data-toggle="modal-default"
                   data-modal-content-url="/download-limit-modal/?ajax=1">Download sound</a>""",
            )
            sound != null && sound.groupValues[3].isEmpty() -> html(
                """<p>12.5 KB</p><a title="license" href="http://creativecommons.org/licenses/by/4.0/">Attribution 4.0</a>
                   <a class="btn" href="$path""" + "download/${sound.groupValues[2]}__${sound.groupValues[1]}__sound.wav\">Download</a>",
            )
            sound != null && freesoundLeft <= 0 -> {
                limitOnPage = true
                html("<title>Download limit reached</title><p>You have reached the download limit.</p>").newBuilder().code(429).build()
            }
            sound != null -> audioAnswer(sound.groupValues[2], request).also { freesoundLeft-- }
            path.startsWith("/content/") || path.startsWith("/node/") || path.startsWith("/sites/default/files/") -> gameArt(path, request)
            path == "/account/" -> html(if (bankIn) accountPage() else """<form id="form-connexion"><input type="password" autocomplete="current-password"></form>""")
            path == "/modules/favoris_api.php" -> toggle(request)
            path == "/download.php" -> bankDownload(request)
            path == "/modules/telecharger_multiple.php" -> zipDownload(request)
            path.startsWith("/s") && path.endsWith(".html") -> html(heartPage(path.removePrefix("/s").removeSuffix(".html")))
            else -> MockResponse.Builder().code(500).build()
        }
    }

    private fun audioAnswer(id: String, request: RecordedRequest): MockResponse {
        if (!freesoundIn) return redirect("/home/login/?next=/")
        if (redirectToFileServer && !request.url.encodedPath.startsWith("/files/")) return redirect("$fileServer/files/$id")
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
        if (slow) builder.throttleBody(100_000, 200, java.util.concurrent.TimeUnit.MILLISECONDS)
        return builder.setHeader("Content-Disposition", "attachment").body(Buffer().write(data)).build()
    }

    private fun gameArt(path: String, request: RecordedRequest): MockResponse {
        artTimes += System.currentTimeMillis()
        if (artCheck) return html("""<title>Making sure you're not a bot!</title><script id="anubis_challenge" type="application/json">{}</script>""")
        val name = path.substringAfterLast('/')
        return when {
            name == "gone" -> MockResponse.Builder().code(404).build()
            !path.startsWith("/sites/") -> html(artPage(name))
            name == artBroken -> MockResponse.Builder().code(500).build()
            else -> {
                check(request.headers["Referer"].let { it == null || "/content/" in it || "/node/" in it }) { "unexpected referer" }
                // A plain file server: no Content-Disposition, only the type.
                MockResponse.Builder().setHeader("Content-Type", "application/octet-stream").body(Buffer().write(audio(name))).build()
            }
        }
    }

    /** Built like the output of the site's own modules, see github.com/OpenGameArt/OGA2-Modules. */
    private fun artPage(name: String): String {
        fun field(css: String, label: String, content: String) = """<div class="field field-name-$css field-label-above"><div class="field-label">$label:&nbsp;</div><div class="field-items"><div class="field-item even">$content</div></div></div>"""
        fun link(number: Int, server: String, shown: String) = """<span class="file"><img class="file-icon" alt="" title="application/zip" src="/modules/file/icons/package-x-generic.png" />
            <a href="$artServer/sites/default/files/$server" type="application/zip; length=$audioSize" data-fid="$number" target="_blank" download="$shown">$shown</a> 200 Kb <span class="dlcount">[<span class="dlcount-number" id="dlcount-$number">9</span> download(s)]</span></span>"""
        return """<html><head><title>$name | OpenGameArt.org</title></head><body><form id="user-login-form" action="/content/$name"><input type="password" name="pass"></form>
            <div class="field field-name-title"><div class="field-items"><div class="field-item even" property="dc:title"><h2>$name</h2></div></div></div>
            ${field("author-submitter", "Author", """<span class='username'><a href="/users/tester-d">tester_d</a></span>""")}
            ${field("field-art-licenses", "License(s)", """<div class='license-icon'><a href='http://creativecommons.org/licenses/by/3.0/' target='_blank'><img src='/by.png' alt='' title=''><div class='license-name'>CC-BY 3.0</div></a></div>""")}
            ${field("field-art-preview", "Preview", """<a href="$artServer/sites/default/files/audio_preview/$name.ogg">play</a>""")}
            ${field("field-art-attribution", "Copyright/Attribution Notice", "Please name the test forest.")}
            ${field("field-art-files", "File(s)", artFiles.mapIndexed { i, (server, shown) -> link(i + 1, server, shown) }.joinToString("</div><div class=\"field-item odd\">"))}
            <div id="comments"><div class="comment">${link(99, "remix.zip", "remix.zip")}</div></div></body></html>"""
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

    /** The page between the account and the ZIP file. */
    private fun bankDownload(request: RecordedRequest): MockResponse {
        val f = fields(request)
        lastFiles = f.getValue("files")
        lastFormat = f.getValue("format")
        val start = startsAfter?.let { "const send = () => document.getElementById('dl-form-multi').submit(); ${if (it == 0) "send()" else "setTimeout(send, ${it * 1000})"};" }.orEmpty()
        return html(
            """<h1>This site runs on donations</h1><iframe name="dl-iframe-multi"></iframe>
            <form id="dl-form-multi" action="/modules/telecharger_multiple.php" method="POST" target="dl-iframe-multi">
            <input type="hidden" name="files" value="$lastFiles"><input type="hidden" name="format" value="$lastFormat">
            <input type="text" name="antibot_hp" value=""><input type="hidden" name="antibot_n" value="n-1">
            <button type="submit" id="lien-manuel">Download</button></form><script>$start</script>""",
        )
    }

    private fun zipDownload(request: RecordedRequest): MockResponse {
        val f = fields(request)
        check(f["antibot_hp"] == "" && f["antibot_n"] == "n-1" && f["files"] == lastFiles) { "form changed: $f" }
        zipRequests++
        return if (bankIn) zipAnswer(lastFiles) else html("<h1>Login</h1>")
    }

    @Volatile var zipRequests = 0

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
