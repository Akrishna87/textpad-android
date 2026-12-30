package app.textpad

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.textpad.data.FileTooLargeException
import app.textpad.data.Files
import app.textpad.data.RecentFile
import app.textpad.data.Settings
import app.textpad.data.Store
import app.textpad.data.findAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.charset.Charset

private const val MAX_UNDO_CHARS = 10_000_000

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val cr get() = getApplication<Application>().contentResolver

    var settings by mutableStateOf(store.loadSettings()); private set
    var recents by mutableStateOf(store.loadRecents()); private set

    // --- current document ---
    var inEditor by mutableStateOf(false); private set
    var uri by mutableStateOf<Uri?>(null); private set
    var name by mutableStateOf("Untitled"); private set
    var value by mutableStateOf(TextFieldValue("")); private set
    var savedText by mutableStateOf(""); private set
    var readerMode by mutableStateOf(false)
    /** True when writing to [uri] failed (e.g. read-only), so the user must pick a new location. */
    var saveFailed by mutableStateOf(false); private set

    val dirty: Boolean get() = value.text != savedText
    /** Needs a "Save as" dialog before it can be saved. */
    val needsSaveAs: Boolean get() = uri == null || saveFailed

    // --- find & replace ---
    var findOpen by mutableStateOf(false); private set
    var findQuery by mutableStateOf("")
    var replaceText by mutableStateOf("")
    var matchCase by mutableStateOf(false)
    var currentMatch by mutableIntStateOf(-1); private set

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    // --- undo / redo ---
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var historyVersion by mutableIntStateOf(0)
    private var lastEditAt = 0L
    val canUndo: Boolean get() = historyVersion >= 0 && undoStack.isNotEmpty()
    val canRedo: Boolean get() = historyVersion >= 0 && redoStack.isNotEmpty()

    private var saveJob: Job? = null
    private var charset: Charset = Charsets.UTF_8
    /** One write at a time, so an older save can never land on top of a newer one. */
    private val writeLock = Mutex()
    /** True when this window owns the draft on disk. */
    private var hasDraft = false

    // ---------------------------------------------------------------- settings / recents

    fun updateSettings(s: Settings) {
        settings = s
        store.saveSettings(s)
    }

    fun removeRecent(r: RecentFile) {
        recents = store.loadRecents().filterNot { it.uri == r.uri }
        store.saveRecents(recents)
    }

    private fun touchRecent(uri: Uri, name: String) {
        recents = (listOf(RecentFile(uri.toString(), name, System.currentTimeMillis())) +
            store.loadRecents().filterNot { it.uri == uri.toString() }).take(30)
        store.saveRecents(recents)
    }

    // ---------------------------------------------------------------- document lifecycle

    fun newDocument() {
        reset(null, "Untitled", "")
        readerMode = false
    }

    fun open(uri: Uri, asReader: Boolean = false) {
        viewModelScope.launch {
            // Don't lose edits to the document we're leaving.
            if (!saveBeforeLeaving()) {
                _messages.tryEmit("Save or discard this note first")
                return@launch
            }
            try {
                val (text, cs) = withContext(Dispatchers.IO) { Files.read(cr, uri) }
                val n = withContext(Dispatchers.IO) { Files.displayName(cr, uri) }
                Files.persist(cr, uri)
                reset(uri, n, text)
                charset = cs
                readerMode = asReader
                touchRecent(uri, n)
            } catch (e: FileTooLargeException) {
                _messages.tryEmit("That file is too large to open (limit 10 MB)")
            } catch (e: Exception) {
                recents = store.loadRecents().filterNot { it.uri == uri.toString() }
                store.saveRecents(recents)
                _messages.tryEmit("Couldn't open that file")
            }
        }
    }

    private fun reset(uri: Uri?, name: String, text: String) {
        saveJob?.cancel()
        this.uri = uri
        this.name = name
        charset = Charsets.UTF_8
        value = TextFieldValue(text)
        savedText = text
        saveFailed = false
        undoStack.clear(); redoStack.clear(); historyVersion++
        findOpen = false; currentMatch = -1
        inEditor = true
    }

    fun close() {
        viewModelScope.launch {
            // If the save failed, stay in the editor so the text isn't lost.
            if (!saveBeforeLeaving()) return@launch
            inEditor = false
            findOpen = false
            dropDraft()
        }
    }

    /** Returns false if the current document still has edits that couldn't be saved. */
    private suspend fun saveBeforeLeaving(): Boolean {
        while (inEditor && dirty) {
            if (needsSaveAs || !save()) return false
        }
        return true
    }

    fun discardAndClose() {
        saveJob?.cancel()
        inEditor = false
        findOpen = false
        dropDraft()
    }

    /** Brings back a note that was never saved to a file before Android stopped the app. */
    fun restoreDraft() {
        if (inEditor) return
        val text = store.loadDraft() ?: return
        newDocument()
        value = TextFieldValue(text)
        hasDraft = true
    }

    private fun dropDraft() {
        if (hasDraft) store.deleteDraft()
        hasDraft = false
    }

    // ---------------------------------------------------------------- editing

    fun onTextChange(new: TextFieldValue) {
        if (new.text != value.text) {
            val now = SystemClock.uptimeMillis()
            // Coalesce rapid typing into a single undo step.
            if (undoStack.isEmpty() || now - lastEditAt > 1000) pushUndo(value.text)
            lastEditAt = now
            redoStack.clear()
            historyVersion++
            value = new
            scheduleAutosave()
        } else {
            value = new
        }
    }

    private fun pushUndo(text: String) {
        undoStack.addLast(text)
        // Each step is a full copy of the text, so large files get fewer steps.
        while (undoStack.size > 1 && (undoStack.size > 200 || undoStack.sumOf { it.length } > MAX_UNDO_CHARS)) {
            undoStack.removeFirst()
        }
    }

    /** Programmatic edit (replace) that always becomes its own undo step. */
    private fun commit(text: String, selection: TextRange) {
        pushUndo(value.text)
        redoStack.clear()
        lastEditAt = 0
        historyVersion++
        value = TextFieldValue(text, selection)
        scheduleAutosave()
    }

    fun undo() {
        val t = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(value.text)
        applyHistory(t)
    }

    fun redo() {
        val t = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(value.text)
        applyHistory(t)
    }

    private fun applyHistory(t: String) {
        val cursor = value.selection.start.coerceIn(0, t.length)
        value = TextFieldValue(t, TextRange(cursor))
        lastEditAt = 0
        historyVersion++
        scheduleAutosave()
    }

    // ---------------------------------------------------------------- saving

    private fun scheduleAutosave() {
        if (uri == null || saveFailed) return
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(1500)
            save()
        }
    }

    fun saveNow() {
        viewModelScope.launch {
            if (save()) _messages.tryEmit("Saved")
        }
    }

    /** Called when the app goes to the background. */
    fun flushSave() {
        if (!inEditor) return
        if (!dirty) return dropDraft()
        if (!needsSaveAs) {
            viewModelScope.launch { save() }
        } else {
            try {
                store.saveDraft(value.text)
                hasDraft = true
            } catch (e: IOException) {
                // Storage full: the note is still in memory.
            }
        }
    }

    // NonCancellable: more typing or closing the window must not abandon a half-finished write.
    private suspend fun save(): Boolean = withContext(NonCancellable) {
        writeLock.withLock {
            val u = uri ?: return@withLock false
            val text = value.text
            val cs = charset
            try {
                val used = withContext(Dispatchers.IO) { Files.write(cr, u, text, cs) }
                if (uri == u) { savedText = text; charset = used }
                true
            } catch (e: Exception) {
                if (uri == u) saveFailed = true
                _messages.tryEmit("Can't write to this file — use Save as")
                false
            }
        }
    }

    fun saveAs(target: Uri, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val text = value.text
            try {
                writeLock.withLock {
                    withContext(Dispatchers.IO) { Files.write(cr, target, text, Charsets.UTF_8) }
                }
                Files.persist(cr, target)
                val n = withContext(Dispatchers.IO) { Files.displayName(cr, target) }
                uri = target; name = n; savedText = text; saveFailed = false
                charset = Charsets.UTF_8
                dropDraft()
                touchRecent(target, n)
                _messages.tryEmit("Saved as $n")
                onDone()
            } catch (e: Exception) {
                _messages.tryEmit("Couldn't save the file")
            }
        }
    }

    fun suggestedFileName(): String {
        val first = value.text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val clean = first.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(32)
        return (clean.ifEmpty { "Untitled" }) + ".txt"
    }

    // ---------------------------------------------------------------- find & replace

    fun openFind() { findOpen = true }
    fun closeFind() { findOpen = false; currentMatch = -1 }

    fun onFindQueryChange(q: String) {
        findQuery = q
        currentMatch = findAll(value.text, q, matchCase).let { m ->
            m.firstOrNull { it >= value.selection.min } ?: m.firstOrNull() ?: -1
        }
    }

    fun toggleMatchCase() {
        matchCase = !matchCase
        onFindQueryChange(findQuery)
    }

    fun findNext(forward: Boolean) {
        val m = findAll(value.text, findQuery, matchCase)
        if (m.isEmpty()) { currentMatch = -1; return }
        currentMatch = if (forward) {
            m.firstOrNull { it > currentMatch } ?: m.first()
        } else {
            m.lastOrNull { it < currentMatch } ?: m.last()
        }
    }

    fun replaceCurrent() {
        val q = findQuery
        val at = currentMatch
        val t = value.text
        if (q.isEmpty() || at < 0 || !t.regionMatches(at, q, 0, q.length, ignoreCase = !matchCase)) {
            findNext(true); return
        }
        val end = at + replaceText.length
        commit(t.replaceRange(at, at + q.length, replaceText), TextRange(end))
        val m = findAll(value.text, q, matchCase)
        currentMatch = m.firstOrNull { it >= end } ?: m.firstOrNull() ?: -1
    }

    fun replaceAll() {
        val q = findQuery
        if (q.isEmpty()) return
        val count = findAll(value.text, q, matchCase, Int.MAX_VALUE).size
        if (count == 0) return
        commit(value.text.replace(q, replaceText, ignoreCase = !matchCase), TextRange(0))
        currentMatch = -1
        _messages.tryEmit("Replaced $count occurrence${if (count == 1) "" else "s"}")
    }
}
