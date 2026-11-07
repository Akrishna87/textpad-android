package app.textpad.data

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns

/** Thin helpers over the Storage Access Framework. */
object Files {
    fun read(cr: ContentResolver, uri: Uri): String =
        cr.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("Cannot open file")

    fun write(cr: ContentResolver, uri: Uri, text: String) {
        val out = cr.openOutputStream(uri, "wt") ?: error("Cannot write file")
        out.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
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
