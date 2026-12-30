package app.textpad.data

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

private const val MAX_FILE_BYTES = 10 * 1024 * 1024

class FileTooLargeException : IOException()

/** Thin helpers over the Storage Access Framework. */
object Files {
    fun read(cr: ContentResolver, uri: Uri): Pair<String, Charset> {
        val bytes = cr.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_FILE_BYTES) throw FileTooLargeException()
            }
            out.toByteArray()
        } ?: error("Cannot open file")
        return decode(bytes)
    }

    /** Writes [text] and returns the charset used: UTF-8 if [charset] can't represent the text. */
    fun write(cr: ContentResolver, uri: Uri, text: String, charset: Charset): Charset {
        // Encode before opening: "wt" truncates the file, so nothing may fail in between.
        val used = if (charset.newEncoder().canEncode(text)) charset else Charsets.UTF_8
        val bytes = text.toByteArray(used)
        val out = cr.openOutputStream(uri, "wt") ?: error("Cannot write file")
        out.use { it.write(bytes) }
        return used
    }

    fun displayName(cr: ContentResolver, uri: Uri): String {
        try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { return it }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Untitled.txt"
    }

    /** Best effort: keep access to [uri] across restarts so recents keep working. */
    fun persist(cr: ContentResolver, uri: Uri) {
        try {
            cr.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (_: Exception) {
            try {
                cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
        }
    }
}

/**
 * Decodes without losing bytes, so saving in the returned charset reproduces the file exactly.
 * A byte-order mark is left in the text as U+FEFF for the same reason.
 */
fun decode(bytes: ByteArray): Pair<String, Charset> {
    val candidates = when {
        bytes.startsWith(0xFF, 0xFE) -> listOf(Charsets.UTF_16LE)
        bytes.startsWith(0xFE, 0xFF) -> listOf(Charsets.UTF_16BE)
        else -> listOf(Charsets.UTF_8, Charset.forName("windows-1252"))
    }
    for (cs in candidates) {
        try {
            // A new decoder reports malformed input instead of silently replacing it.
            val text = cs.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            if (text.toByteArray(cs).contentEquals(bytes)) return text to cs
        } catch (_: CharacterCodingException) {
        }
    }
    return String(bytes, Charsets.ISO_8859_1) to Charsets.ISO_8859_1
}

private fun ByteArray.startsWith(a: Int, b: Int) =
    size >= 2 && this[0] == a.toByte() && this[1] == b.toByte()

fun findAll(text: String, query: String, matchCase: Boolean, limit: Int = 5000): List<Int> {
    if (query.isEmpty()) return emptyList()
    val out = ArrayList<Int>()
    var i = text.indexOf(query, 0, ignoreCase = !matchCase)
    while (i >= 0 && out.size < limit) {
        out.add(i)
        i = text.indexOf(query, i + query.length, ignoreCase = !matchCase)
    }
    return out
}

fun countWords(t: String): Int {
    var n = 0
    var inWord = false
    for (c in t) {
        if (c.isWhitespace()) inWord = false else if (!inWord) { inWord = true; n++ }
    }
    return n
}
