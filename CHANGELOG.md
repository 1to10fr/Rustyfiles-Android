# Changelog

## v0.1.0 — first release

An unofficial Android port of [rustyfiles](https://github.com/gelenmedya/rustyfiles). Rust file engine, Kotlin and Jetpack Compose interface.

### Features
- Browse storage with tabs, dual panes, grid or list view, sorting and filtering
- Copy, move, rename and delete, with conflict prompts and undo for moves
- Open, browse and extract archives; compress files
- Disk usage view
- Built-in viewer for images, video, audio, PDF, text, code and documents
- **Nearby sharing:** send files to other rustyfiles devices on the same Wi-Fi, with pairing, accept/decline prompts and progress. Received files go to `Downloads/rustyfiles`
- Search with filters such as `ext:pdf` and `kind:video`

### Fixes
- PDF viewer no longer crashes when a document is closed or swiped away while a page is still drawing; very large pages and password-protected PDFs are handled
- Build fixes: Android SDK setup, `cargo-ndk` flags, Kotlin signature clash, Coil SVG import

### Build
- Upstream `rustyfiles` core is pinned to commit `2916fe1`, so builds are reproducible
- Gradle wrapper included; automatic backup is turned off

### Which APK?
| File | For |
|---|---|
| `rustyfiles-android-universal-release.apk` | Any device (largest) |
| `rustyfiles-android-arm64-v8a-release.apk` | Most phones from 2017 onward |
| `rustyfiles-android-armeabi-v7a-release.apk` | Older 32-bit phones |
| `rustyfiles-android-x86_64-release.apk` | Emulators and some Chromebooks |
| `rustyfiles-android-debug.apk` | Debug build, for bug reports |

Release APKs are signed with the debug key so they install when sideloaded. They are not signed for any store.
