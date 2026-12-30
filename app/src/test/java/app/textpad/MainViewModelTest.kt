package app.textpad

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import app.textpad.data.decode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainViewModelTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val file = File(app.cacheDir, "note.txt")
    private lateinit var vm: MainViewModel

    @Before
    fun setUp() {
        vm = MainViewModel(app)
    }

    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            assertTrue("timed out", System.nanoTime() < end)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun openFile(bytes: ByteArray) {
        file.writeBytes(bytes)
        vm.open(Uri.fromFile(file))
        waitUntil { vm.inEditor }
    }

    private fun type(text: String) = vm.onTextChange(TextFieldValue(text))

    @Test
    fun everyEncodingRoundTrips() {
        val samples = listOf(
            "வணக்கம் 😀".toByteArray(),
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 'a'.code.toByte()),
            "caf\u00e9 \u201cx\u201d".toByteArray(charset("windows-1252")),
            byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "hello".toByteArray(Charsets.UTF_16LE),
            byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "hello".toByteArray(Charsets.UTF_16BE),
            byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 'a'.code.toByte()),
            ByteArray(256) { it.toByte() },
        )
        for (bytes in samples) {
            val (text, charset) = decode(bytes)
            assertArrayEquals(bytes, text.toByteArray(charset))
        }
    }

    @Test
    fun editingLegacyFileKeepsItsEncoding() {
        openFile("caf\u00e9".toByteArray(Charsets.ISO_8859_1))
        assertEquals("caf\u00e9", vm.value.text)
        type("caf\u00e9!")
        vm.close()
        waitUntil { !vm.inEditor }
        assertArrayEquals("caf\u00e9!".toByteArray(Charsets.ISO_8859_1), file.readBytes())
    }

    @Test
    fun typingDuringAutosaveDoesNotFailTheSave() {
        openFile("a".toByteArray())
        type("ab")
        // Starts the autosave, whose write is still running when the next edit cancels it.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500))
        type("abc")
        vm.close()
        waitUntil { !vm.inEditor }
        assertFalse(vm.saveFailed)
        assertEquals("abc", file.readText())
    }

    @Test
    fun failedSaveKeepsTheEditorOpen() {
        openFile("a".toByteArray())
        type("ab")
        file.delete()
        file.mkdir() // can't be written to
        vm.close()
        waitUntil { vm.saveFailed }
        assertTrue(vm.inEditor)
        assertEquals("ab", vm.value.text)
    }

    @Test
    fun openingAFileKeepsAnUnsavedNote() {
        file.writeText("other")
        vm.newDocument()
        type("my note")
        vm.open(Uri.fromFile(file))
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(200)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("my note", vm.value.text)
    }

    @Test
    fun unsavedNoteSurvivesProcessDeathUntilDiscarded() {
        vm.newDocument()
        type("my note")
        vm.flushSave()

        val restarted = MainViewModel(app)
        restarted.restoreDraft()
        assertEquals("my note", restarted.value.text)
        assertTrue(restarted.dirty)
        restarted.discardAndClose()

        val again = MainViewModel(app)
        again.restoreDraft()
        assertFalse(again.inEditor)
    }
}
