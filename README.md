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

## Signing
Android installs an update only if it is signed with the same key as the installed app. One-time setup:
1. Add a repository secret named `RELEASE_KEY_PASSWORD` with a long random password (20+ characters), and keep a copy somewhere safe.
2. Run the **Signing key (one-time setup)** workflow. It commits `signing/release.p12`, locked with that password, and starts a signed build.

Never make a second key, and never lose the password: installed apps could no longer be updated.
