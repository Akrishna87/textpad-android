package app.textpad.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import app.textpad.MainViewModel
import app.textpad.ui.editor.EditorScreen
import app.textpad.ui.editor.SettingsSheet
import app.textpad.ui.home.HomeScreen

@Composable
fun TextPadApp(vm: MainViewModel) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    var showSettings by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    var afterSave by remember { mutableStateOf<(() -> Unit)?>(null) }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.open(it) }
    }
    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val cb = afterSave
        afterSave = null
        if (uri != null) vm.saveAs(uri) { cb?.invoke() }
    }
    fun saveAs(then: (() -> Unit)? = null) {
        afterSave = then
        saveAsLauncher.launch(vm.suggestedFileName())
    }

    if (vm.inEditor) {
        BackHandler {
            when {
                vm.findOpen -> vm.closeFind()
                vm.dirty && vm.needsSaveAs -> confirmExit = true
                else -> vm.close()
            }
        }
        EditorScreen(
            vm = vm,
            snackbar = snackbar,
            onBack = { if (vm.dirty && vm.needsSaveAs) confirmExit = true else vm.close() },
            onSave = { if (vm.needsSaveAs) saveAs() else vm.saveNow() },
            onSaveAs = { saveAs() },
            onSettings = { showSettings = true },
        )
    } else {
        HomeScreen(
            recents = vm.recents,
            snackbar = snackbar,
            onNew = vm::newDocument,
            onOpen = { openLauncher.launch(arrayOf("text/*")) },
            onOpenRecent = { vm.open(it.uri.toUri()) },
            onRemoveRecent = vm::removeRecent,
            onSettings = { showSettings = true },
        )
    }

    if (showSettings) {
        SettingsSheet(vm.settings, vm::updateSettings) { showSettings = false }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Save this note?") },
            text = { Text("“${vm.name}” hasn't been saved to a file yet.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmExit = false
                    saveAs { vm.close() }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmExit = false
                    vm.discardAndClose()
                }) { Text("Discard") }
            },
        )
    }
}
