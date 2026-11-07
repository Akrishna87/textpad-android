package app.textpad.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.textpad.data.FontChoice
import app.textpad.data.Settings
import app.textpad.data.ThemeChoice
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(settings: Settings, onChange: (Settings) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Appearance", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) {
                Text(
                    "The quick brown fox jumps over the lazy dog. Reading should feel effortless.",
                    style = TextStyle(
                        fontFamily = settings.font.family,
                        fontSize = settings.fontSize.sp,
                        lineHeight = (settings.fontSize * settings.lineSpacing).sp,
                    ),
                    modifier = Modifier.padding(16.dp),
                )
            }

            Label("Theme")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChoice.entries.forEach {
                    FilterChip(settings.theme == it, { onChange(settings.copy(theme = it)) }, { Text(it.label) })
                }
            }

            Label("Font")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FontChoice.entries.forEach {
                    FilterChip(settings.font == it, { onChange(settings.copy(font = it)) }, { Text(it.label) })
                }
            }

            Label("Text size · ${settings.fontSize.roundToInt()} sp")
            Slider(
                value = settings.fontSize,
                onValueChange = { onChange(settings.copy(fontSize = it.roundToInt().toFloat())) },
                valueRange = 12f..32f,
            )

            Label("Line spacing · ${"%.1f".format(settings.lineSpacing)}×")
            Slider(
                value = settings.lineSpacing,
                onValueChange = { onChange(settings.copy(lineSpacing = (it * 10).roundToInt() / 10f)) },
                valueRange = 1.0f..2.2f,
            )
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}
