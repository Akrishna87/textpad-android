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
import app.textpad.data.Files
import app.textpad.data.RecentFile
import app.textpad.data.Settings
import app.textpad.data.Store
import app.textpad.data.findAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    // ---------------------------------------------------------------- settings / recents

    fun updateSettings(s: Settings) {
        settings = s
        store.saveSettings(s)
    }

    fun removeRecent(r: RecentFile) {
        recents = recents.filterNot { it.uri == r.uri }
        store.saveRecents(recents)
    }

    private fun touchRecent(uri: Uri, name: String) {
        recents = (listOf(RecentFile(uri.toString(), name, System.currentTimeMillis())) +
            recents.filterNot { it.uri == uri.toString() }).take(30)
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
            if (inEditor && this@MainViewModel.uri != null && dirty && !saveFailed) save()
            try {
                val text = withContext(Dispatchers.IO) { Files.read(cr, uri) }
                val n = withContext(Dispatchers.IO) { Files.displayName(cr, uri) }
                Files.persist(cr, uri)
                reset(uri, n, text)
                readerMode = asReader
                touchRecent(uri, n)
            } catch (e: Exception) {
                recents = recents.filterNot { it.uri == uri.toString() }
                store.saveRecents(recents)
                _messages.tryEmit("Couldn't open that file")
            }
        }
    }

    private fun reset(uri: Uri?, name: String, text: String) {
        saveJob?.cancel()
        this.uri = uri
        this.name = name
        value = TextFieldValue(text)
        savedText = text
        saveFailed = false
        undoStack.clear(); redoStack.clear(); historyVersion++
        findOpen = false; currentMatch = -1
        inEditor = true
    }

    fun close() {
        viewModelScope.launch {
            if (uri != null && dirty && !saveFailed) save()
            inEditor = false
            findOpen = false
        }
    }

    fun discardAndClose() {
        saveJob?.cancel()
        inEditor = false
        findOpen = false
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
        if (undoStack.size > 200) undoStack.removeFirst()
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
        if (inEditor && uri != null && dirty && !saveFailed) viewModelScope.launch { save() }
    }

    private suspend fun save(): Boolean {
        val u = uri ?: return false
        val text = value.text
        return try {
            withContext(Dispatchers.IO) { Files.write(cr, u, text) }
            savedText = text
            true
        } catch (e: Exception) {
            saveFailed = true
            _messages.tryEmit("Can't write to this file — use Save as")
            false
        }
    }

    fun saveAs(target: Uri, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val text = value.text
            try {
                withContext(Dispatchers.IO) { Files.write(cr, target, text) }
                Files.persist(cr, target)
                val n = withContext(Dispatchers.IO) { Files.displayName(cr, target) }
                uri = target; name = n; savedText = text; saveFailed = false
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
        val count = findAll(value.text, q, matchCase).size
        if (count == 0) return
        commit(value.text.replace(q, replaceText, ignoreCase = !matchCase), TextRange(0))
        currentMatch = -1
        _messages.tryEmit("Replaced $count occurrence${if (count == 1) "" else "s"}")
    }
}
