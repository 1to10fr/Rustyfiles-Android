# Changelog

## 1.2.0 — self-update and a stable release key

### Added

- **The app can update itself.** It checks this repo's releases once a day, and from Settings → Updates
  you can check right away. When a newer version is out, it downloads the right APK for the phone and
  hands it to Android's own installer — one tap to finish, since no sideloaded app can install an update
  with zero taps unless it is the phone's own app store. "Skip this version" silences that one release.
- A **release signing key**: `scripts/make-release-key.sh` creates it once; GitHub Actions secrets
  (`RELEASE_KEYSTORE_B64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`) sign
  every release build with it from then on. **This matters beyond self-update:** every build before this
  change was signed with a new throwaway key each time, so installing any update over an older install —
  by hand or through this feature — would have been refused by Android ("App not installed") and needed
  an uninstall first. Without these secrets set, the project still builds (falls back to the debug key),
  but such a build can only ever detect an update, never install one over itself; Settings says so.

## 1.1.0 — file picker, settings, better documents

### Added

- **File picker for other apps.** When an app asks for a file (upload, attach, import) "rustyfiles" now appears in the list. It opens a small screen of its own (plain Android views, its own process, no player and no Rust library to load), so it opens fast and uses little memory on phones that run low. It starts on what was asked for (Images for a photo, Videos for a video), shows the newest files first straight from the phone's media index, and has Recent, Images, Videos, Audio, Documents, Downloads and Folders, search by name, a fast-scroll handle, and picks several files when the app allows it. The asking app gets read permission for exactly the files chosen.
- **Settings**, like the desktop app's: its 15 themes plus Ember, phone/dark/light mode, pure black for OLED, an accent colour, five list and grid sizes, where the app starts, whether media opens in the built-in viewer, asking before deleting, and a button to try the picker.
- The app **remembers its tabs** and comes back to them when a phone short of memory closed it in the background (Settings, "Where I left off", on by default).
- **Word 97–2003 (`.doc`/`.dot`) files** open in the viewer: text, paragraphs and tables.

### Changed

- **Documents look like documents.** Word, Excel, PowerPoint, OpenDocument and RTF files keep their bold, italics, strike-through, headings, lists and tables (tables scroll sideways with their rows together); pinch to change the text size. Before, the text was shown as plain lines.
- Old `.xls`, `.ppt` and `.epub` files open straight in another app instead of showing an error.
- The app frees its picture cache when Android asks for memory.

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
