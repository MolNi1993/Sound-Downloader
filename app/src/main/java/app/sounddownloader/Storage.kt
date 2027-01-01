package app.sounddownloader

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

data class Saved(val uri: String, val name: String, val bytes: Long)

interface Storage {
    /**
     * Writes a file and replaces an older one of the same name from this app, also "name (1)" and so
     * on: Android numbers a file if one from before a reinstallation is in the way. Files in [keep]
     * belong to other sounds and stay.
     */
    fun write(folders: List<String>, name: String, keep: Set<String> = emptySet(), fill: (OutputStream) -> Unit): Saved
    fun open(uri: String): InputStream
    fun exists(uri: String): Boolean
    /** Where files go, in words for the user. */
    fun describe(): String

    fun save(folders: List<String>, name: String, file: File, keep: Set<String> = emptySet()): Saved =
        write(folders, name, keep) { out -> file.inputStream().use { it.copyTo(out, 256 * 1024) } }
}

fun cleanName(text: String, fallback: String = "Sounds"): String {
    val clean = text.map { if (it in "\\/:*?\"<>|" || it.isISOControl()) ' ' else it }.joinToString("")
        .replace(Regex("""\s+"""), " ").trim(' ', '.')
    if (clean.length <= 100) return clean.ifEmpty { fallback }
    val extension = clean.substringAfterLast('.', "").takeIf { it.length in 1..5 }?.let { ".$it" }.orEmpty()
    return clean.take(100 - extension.length).trim(' ', '.') + extension
}

fun mimeOf(name: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

/** Saves to Downloads/Sound Downloader or to the folder the user picked. */
class DeviceStorage(private val context: Context, private val settings: Settings) : Storage {
    private val resolver get() = context.contentResolver

    override fun describe(): String {
        val tree = settings.value.folderUri ?: return "${Environment.DIRECTORY_DOWNLOADS}/$ROOT"
        return runCatching { Uri.parse(tree).lastPathSegment?.substringAfter(':') }.getOrNull()?.ifBlank { null }
            ?: runCatching { DocumentFile.fromTreeUri(context, Uri.parse(tree))?.name }.getOrNull() ?: tree
    }

    override fun write(folders: List<String>, name: String, keep: Set<String>, fill: (OutputStream) -> Unit): Saved = try {
        val dirs = folders.filter { it.isNotBlank() }.map { cleanName(it) }
        val tree = settings.value.folderUri
        if (tree == null) toDownloads(dirs, cleanName(name), keep, fill) else toTree(Uri.parse(tree), dirs, cleanName(name), fill)
    } catch (e: SiteException) {
        throw e
    } catch (e: Exception) {
        throw SiteException(Problem.STORAGE, e.toString())
    }

    private fun toDownloads(dirs: List<String>, name: String, keep: Set<String>, fill: (OutputStream) -> Unit): Saved {
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val path = (listOf(Environment.DIRECTORY_DOWNLOADS, ROOT) + dirs).joinToString("/") + "/"
        val numbered = Regex(Regex.escape(name.substringBeforeLast('.')) + """ \(\d+\)""" + Regex.escape(name.removePrefix(name.substringBeforeLast('.'))))
        resolver.query(
            collection, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf(path), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val old = c.getString(1).orEmpty()
                if (old != name && !numbered.matches(old)) continue
                if (keep.any { it.endsWith("/${c.getLong(0)}") }) continue
                // Fails for files of other apps, which then simply stay.
                runCatching { resolver.delete(ContentUris.withAppendedId(collection, c.getLong(0)), null, null) }
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(name))
            put(MediaStore.MediaColumns.RELATIVE_PATH, path)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("no entry in Downloads")
        try {
            val counting = CountingStream(resolver.openOutputStream(uri, "w") ?: throw IOException("cannot write"))
            counting.use(fill)
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val finalName = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: name
            return Saved(uri.toString(), finalName, counting.count)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun toTree(tree: Uri, dirs: List<String>, name: String, fill: (OutputStream) -> Unit): Saved {
        var folder = DocumentFile.fromTreeUri(context, tree)?.takeIf { it.canWrite() } ?: throw IOException("folder not writable")
        for (dir in dirs) {
            folder = folder.findFile(dir)?.takeIf { it.isDirectory } ?: folder.createDirectory(dir)
                ?: throw IOException("cannot create folder")
        }
        folder.findFile(name)?.takeIf { it.isFile }?.delete()
        val file = folder.createFile(mimeOf(name), name) ?: throw IOException("cannot create file")
        try {
            val counting = CountingStream(resolver.openOutputStream(file.uri, "w") ?: throw IOException("cannot write"))
            counting.use(fill)
            return Saved(file.uri.toString(), file.name ?: name, counting.count)
        } catch (e: Throwable) {
            runCatching { file.delete() }
            throw e
        }
    }

    override fun open(uri: String): InputStream =
        resolver.openInputStream(Uri.parse(uri)) ?: throw IOException("cannot read $uri")

    override fun exists(uri: String): Boolean =
        runCatching { resolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false }.getOrDefault(false)

    companion object {
        const val ROOT = "Sound Downloader"
    }
}

private class CountingStream(private val out: OutputStream) : OutputStream() {
    var count = 0L
        private set

    override fun write(b: Int) {
        out.write(b)
        count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len)
        count += len
    }

    override fun flush() = out.flush()
    override fun close() = out.close()
}
