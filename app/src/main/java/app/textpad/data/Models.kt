package app.textpad.data

import androidx.compose.ui.text.font.FontFamily

enum class FontChoice(val label: String, val family: FontFamily) {
    Sans("Sans", FontFamily.SansSerif),
    Serif("Serif", FontFamily.Serif),
    Mono("Mono", FontFamily.Monospace),
}

enum class ThemeChoice(val label: String) { System("System"), Light("Light"), Dark("Dark") }

data class Settings(
    val fontSize: Float = 17f,
    val font: FontChoice = FontChoice.Sans,
    val lineSpacing: Float = 1.5f,
    val theme: ThemeChoice = ThemeChoice.System,
)

data class RecentFile(val uri: String, val name: String, val openedAt: Long)
