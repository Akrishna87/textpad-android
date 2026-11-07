# TextPad

A fast, good-looking plain-text editor and reader for Android. Native Kotlin + Jetpack Compose (Material 3).

## Features
- **Open / create / save `.txt` files** with the system file picker — no storage permissions needed
- **Autosave** for opened files; unsaved new notes prompt before you leave
- **Editor**: undo / redo, find & replace (match case, highlight, replace all), live word & character count
- **Reader mode**: distraction-free, selectable text, reading-progress bar, estimated read time
- **Appearance**: light / dark / system (Material You dynamic colour on Android 12+), Sans / Serif / Mono, adjustable size and line spacing
- **Recent files** on the home screen
- Opens `text/plain` files from other apps ("Open with TextPad")

## Build
```
./gradlew assembleDebug   # APK in app/build/outputs/apk/debug
```
Requires JDK 17 and the Android SDK (API 35). GitHub Actions builds the APK on every push.
