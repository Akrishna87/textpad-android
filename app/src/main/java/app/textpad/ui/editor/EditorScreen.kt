package app.textpad.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.textpad.MainViewModel
import app.textpad.data.Settings
import app.textpad.data.countWords
import app.textpad.data.findAll
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    vm: MainViewModel,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onSaveAs: () -> Unit,
    onSettings: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val reading = vm.readerMode
    val text = vm.value.text

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
                title = {
                    Column {
                        Text(vm.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium)
                        Text(
                            when {
                                vm.dirty && vm.needsSaveAs -> "Not saved"
                                vm.dirty -> "Saving…"
                                else -> "Saved"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (!reading) {
                        IconButton(onClick = vm::undo, enabled = vm.canUndo) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, "Undo")
                        }
                        IconButton(onClick = vm::redo, enabled = vm.canRedo) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, "Redo")
                        }
                    }
                    IconButton(onClick = { vm.readerMode = !reading; vm.closeFind() }) {
                        Icon(
                            if (reading) Icons.Rounded.Edit else Icons.Rounded.MenuBook,
                            if (reading) "Edit" else "Reader mode",
                        )
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Save") },
                                leadingIcon = { Icon(Icons.Rounded.Save, null) },
                                onClick = { menu = false; onSave() },
                            )
                            DropdownMenuItem(text = { Text("Save as…") }, onClick = { menu = false; onSaveAs() })
                            if (!reading) {
                                DropdownMenuItem(text = { Text("Find & replace") },
                                    onClick = { menu = false; vm.openFind() })
                            }
                            DropdownMenuItem(text = { Text("Text appearance") },
                                onClick = { menu = false; onSettings() })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = { StatusBar(text, reading) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            AnimatedVisibility(vm.findOpen && !reading, enter = expandVertically(), exit = shrinkVertically()) {
                FindBar(vm)
            }
            if (reading) Reader(text, vm.settings) else Editor(vm)
        }
    }
}

// ------------------------------------------------------------------ editor

private class HighlightTransformation(
    val matches: List<Int>, val length: Int, val current: Int, val soft: Color, val strong: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (matches.isEmpty() || length == 0) return TransformedText(text, OffsetMapping.Identity)
        val b = AnnotatedString.Builder(text)
        for (m in matches) {
            if (m + length > text.length) break
            b.addStyle(SpanStyle(background = if (m == current) strong else soft), m, m + length)
        }
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }
}

@Composable
private fun Editor(vm: MainViewModel) {
    val s = vm.settings
    val scroll = rememberScrollState()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val text = vm.value.text
    val matches = remember(text, vm.findQuery, vm.matchCase, vm.findOpen) {
        if (vm.findOpen) findAll(text, vm.findQuery, vm.matchCase, 1500) else emptyList()
    }
    val soft = MaterialTheme.colorScheme.tertiaryContainer
    val strong = MaterialTheme.colorScheme.primaryContainer
    val transform = remember(matches, vm.findQuery.length, vm.currentMatch, soft, strong) {
        HighlightTransformation(matches, vm.findQuery.length, vm.currentMatch, soft, strong)
    }
    val topPx = with(LocalDensity.current) { 120.dp.toPx() }
    LaunchedEffect(vm.currentMatch) {
        val l = layout ?: return@LaunchedEffect
        val at = vm.currentMatch
        if (at in 0..l.layoutInput.text.length) {
            val top = l.getLineTop(l.getLineForOffset(at))
            scroll.animateScrollTo(max(0f, top - topPx).toInt())
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minH = maxHeight
        Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            BasicTextField(
                value = vm.value,
                onValueChange = vm::onTextChange,
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onBackground,
                    fontFamily = s.font.family,
                    fontSize = s.fontSize.sp,
                    lineHeight = (s.fontSize * s.lineSpacing).sp,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = transform,
                onTextLayout = { layout = it },
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(min = minH)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) {
                            Text(
                                "Start writing…",
                                style = TextStyle(fontFamily = s.font.family, fontSize = s.fontSize.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                        inner()
                    }
                },
            )
        }
    }
}

@Composable
private fun FindBar(vm: MainViewModel) {
    val text = vm.value.text
    val total = remember(text, vm.findQuery, vm.matchCase) { findAll(text, vm.findQuery, vm.matchCase).size }
    val index = remember(text, vm.findQuery, vm.matchCase, vm.currentMatch) {
        findAll(text, vm.findQuery, vm.matchCase).indexOf(vm.currentMatch) + 1
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(20.dp),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FindField(vm.findQuery, vm::onFindQueryChange, "Find", Modifier.weight(1f))
                Text(
                    if (vm.findQuery.isEmpty()) "" else "$index/$total",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                IconButton(onClick = { vm.findNext(false) }) { Icon(Icons.Rounded.KeyboardArrowUp, "Previous") }
                IconButton(onClick = { vm.findNext(true) }) { Icon(Icons.Rounded.KeyboardArrowDown, "Next") }
                IconButton(onClick = vm::closeFind) { Icon(Icons.Rounded.Close, "Close find") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FindField(vm.replaceText, { vm.replaceText = it }, "Replace with", Modifier.weight(1f))
                FilterChip(vm.matchCase, vm::toggleMatchCase, { Text("Aa") })
                FilledTonalButton(onClick = vm::replaceCurrent, enabled = vm.findQuery.isNotEmpty()) { Text("Replace") }
                OutlinedButton(onClick = vm::replaceAll, enabled = vm.findQuery.isNotEmpty()) { Text("All") }
            }
        }
    }
}

@Composable
private fun FindField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier) {
    TextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text(hint) }, modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        ),
    )
}

// ------------------------------------------------------------------ reader

@Composable
private fun Reader(text: String, s: Settings) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
        LinearProgressIndicator(
            progress = { if (scroll.maxValue > 0) scroll.value / scroll.maxValue.toFloat() else 0f },
            modifier = Modifier.fillMaxWidth(),
            trackColor = Color.Transparent,
            drawStopIndicator = {},
        )
        Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            SelectionContainer {
                Text(
                    text = text.ifEmpty { "Nothing to read yet." },
                    style = TextStyle(
                        color = MaterialTheme.colorScheme.onBackground,
                        fontFamily = s.font.family,
                        fontSize = s.fontSize.sp,
                        lineHeight = (s.fontSize * s.lineSpacing).sp,
                    ),
                    modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 48.dp),
                )
            }
        }
    }
}

// ------------------------------------------------------------------ status

@Composable
private fun StatusBar(text: String, reading: Boolean) {
    val words = remember(text) { countWords(text) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val style = MaterialTheme.typography.labelMedium
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            Text("$words words · ${text.length} characters", style = style, color = color)
            if (reading) {
                Text("~${max(1, words / 230)} min read", style = style, color = color)
            }
        }
    }
}
