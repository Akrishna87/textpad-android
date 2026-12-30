package app.textpad

import android.content.ContentResolver
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.textpad.ui.TextPadApp
import app.textpad.ui.theme.TextPadTheme
import app.textpad.ui.theme.isDark

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // An "Open with" window shows its file; every other start picks up an unsaved note, if any.
        if (savedInstanceState != null || !handleIntent(intent)) vm.restoreDraft()
        setContent {
            val dark = isDark(vm.settings.theme)
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            TextPadTheme(vm.settings.theme) { TextPadApp(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?): Boolean {
        if (i?.action != Intent.ACTION_VIEW && i?.action != Intent.ACTION_EDIT) return false
        // Any app can send this intent: a file:// link could point at TextPad's own private files.
        val uri = i.data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT } ?: return false
        vm.open(uri, asReader = i.action == Intent.ACTION_VIEW)
        return true
    }

    override fun onStop() {
        super.onStop()
        vm.flushSave()
    }
}
