# rustyfiles for Android

An Android port of [rustyfiles](https://github.com/gelenmedya/rustyfiles) (MIT), the fast file
manager for Windows and macOS. This is an unofficial port and is not affiliated with the original author.

The Rust core (`rf-core`, `rf-archive`, `rf-nearby`) is reused as is. The UI is new: Kotlin and
Jetpack Compose, joined to the core through UniFFI, the same way the macOS app (`crates/rf-mac`) does it.

```
app/                 Kotlin + Jetpack Compose app
rust/rf-android/     the bridge crate (adapted from crates/rf-mac) + new file operations (ops.rs)
scripts/build-rust.sh  builds the .so for 3 ABIs and generates the Kotlin bindings
.github/workflows/android.yml  CI: builds the APKs on every push
upstream/            (not in git) a checkout of gelenmedya/rustyfiles, made by CI or by you
```

## What is in it

| Feature | Status |
|---|---|
| Browse, sort (name, date, size, type), folders first, hidden files, list and grid | done |
| Thumbnails for pictures and videos | done |
| Tabs | done |
| Dual pane (screens at least 720 dp wide), copy or move to the other pane | done |
| Copy, move and delete with the desktop engine: progress card with speed, time left and a speed graph, pause, cancel, one question for name clashes (keep both, replace, skip), Undo | done |
| Rename, new folder, new file | done |
| Archives as folders: ZIP, 7z, RAR, ISO, tar (gz, zst, xz, bz2), single gz/xz/zst/bz2, split `.001`, JAR, APK, CBZ/CBR/CB7/CBT, VSIX, NuGet | done |
| Extract with progress, pause and cancel; password asked when needed; "Extract here" (several archives at once), to a folder named after the archive, one file or all of an open archive | done |
| Compress to ZIP, 7z, tar.zst, tar.gz (with a password for ZIP and 7z) | done |
| Search in a folder and everything below it (the original's name query syntax) | done |
| Full-screen viewer: swipe through the pictures and videos of a folder, pinch and double-tap to zoom, the next pictures are decoded ahead, animated GIF/WebP, SVG | done |
| Video and music player (ExoPlayer: MP4, MKV, WebM, MOV, AVI, 3GP, MP3, FLAC, OGG, Opus, M4A, WAV…) | done |
| PDF, text and code (encoding detected: UTF-8, UTF-16, legacy code pages) | done |
| Documents shown as documents (bold, italics, headings, lists, tables): Word (`.docx`, and `.doc` as text and tables), Excel (`.xlsx`), PowerPoint (`.pptx`), OpenDocument, RTF, HTML, SQLite | done |
| Properties and folder size | done |
| Disk usage with a treemap | done |
| Pinned folders, storage and SD card list with free space | done |
| Open with / Share through other apps | done |
| Ferry (send to other devices over QUIC) | in the Rust bridge, **no UI yet** |
| RAW photos, TIFF, `.xls`, `.ppt`, e-books | open in another app ("Open with…") |
| Tags, bulk rename UI, organize, undo | in the Rust bridge, **no UI yet** |
| Windows-only extras (Dock, HyperGlass, shell replacement, DirectLook) | not ported |

## Build

### On GitHub

Push this repository. `.github/workflows/android.yml` checks out the upstream crates, builds the
Rust core for arm64-v8a, armeabi-v7a and x86_64, generates the bindings, and runs Gradle. The APKs
are in the run's artifacts (`rustyfiles-android`). Tag `v1.2.3` to attach the APK to a release.
The workflow's manual run lets you pick another upstream branch, tag or commit.

### Locally

```bash
git clone https://github.com/gelenmedya/rustyfiles upstream
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.2.12479018
./scripts/build-rust.sh
gradle assembleDebug          # or open the folder in Android Studio
```

## Permissions

A file manager needs the whole storage. On Android 11 and newer the app sends you to
Settings, "All files access". This is why it is a sideloaded APK and not a Play Store app
(Google restricts that permission). Nothing leaves the device.

## File picker for other apps

When another app asks for a file (to upload or attach), choose **rustyfiles** in the list Android shows.
It opens a small, quick screen of its own: plain Android views in a separate process, with no player and no
Rust library to load, so it starts fast and a phone short of memory has no need to close the app that asked.
It opens on what was asked for, shows the newest files first, and lets you pick several when the app allows.
Settings has a button to try it.

## Self-update

The app can check its own GitHub releases once a day (or on demand, in Settings) and offer to download and install a newer one. Android still requires one tap in its own installer — no sideloaded app can update with zero taps — and, the first time ever, a one-time "allow installing apps" permission. **Before this works at all, run `scripts/make-release-key.sh` once** and add the four secrets it prints to the repo's GitHub Actions settings; otherwise every build is signed with a throwaway key and Android refuses to install any update over an existing one.

## Settings

Themes (the desktop app's 15 and the Ember default), phone/dark/light mode, pure black, accent colour,
five list and grid sizes, where the app opens (Home, internal storage or where you left off), whether
pictures, videos and music open in the built-in viewer, asking before deleting, and the picker's first page.

## Look and feel

Same fonts as the desktop app (Inal Sans for the interface, Bricolage Grotesque for the name; both under
the SIL Open Font License), its charcoal and ember colours in dark and light, rounded icons, and:

- a **Home** screen: storage with a usage ring, categories (Images, Videos, Audio, Documents, Archives, Apps)
  that search the whole storage, quick access to Downloads, Camera and your pinned folders, and your latest files;
- tabs that join the content below them, a path pill you can tap segment by segment, a floating action
  dock for the selection, progress cards that slide up, a bottom sheet for view and sort;
- a fast scroller on the right edge for folders of thousands of files, pull to refresh, light haptics on
  select, and small animations that turn themselves off in Light mode.

## The viewer

Tap a picture, video, song, PDF, text or document and it opens in the viewer (tap "Open with…" in
its top bar for another app). In a folder of pictures and videos you swipe to the next one; the
list's small thumbnail shows at once while the big one decodes, and the pictures next to the one you
are on are decoded ahead. Only the page you are on holds a video player; its neighbours show the
first frame, so swiping stays smooth. A long-press selects an item; with one item selected the eye
icon previews it, like Space on the desktop. On slow phones (Light mode) pictures are decoded at most
1400 px on their long side, one is prepared ahead, and video buffers are small.

## For slow phones

- A phone that reports itself as low-RAM starts in **Light mode** (switch it in the menu): no video
  thumbnails, smaller pictures kept in memory, no speed graph, slower polling.
- Worker threads of search, folder sizes and disk usage are capped (2 on low-RAM phones, 4 otherwise);
  copies run at a lower priority so the list keeps scrolling; the copy buffer is 256 KB there.
- No `fsync` after every file: on flash storage that makes a folder of small files crawl. A file is
  written under a temporary name and renamed when complete, so a half-copied file never shows.
- Lists are read one row at a time from Rust; other tabs are listed again only when you open them.
- Release builds are shrunk (R8) and come as one APK per processor: take `arm64-v8a` for any phone
  from the last years, `armeabi-v7a` for old 32-bit ones; `universal` works everywhere but is bigger.

## Known limits

- No Recycle Bin: Android has none, deleting is permanent (the app asks first).
- Folders and files on the SD card follow what Android lets the app see under "All files access".
  `Android/data` and `Android/obb` are blocked by Android itself on 11+.
- The release APK is signed with the debug key so it installs. Use your own keystore to publish.
- If a release build misbehaves, the debug APK in the same run is not shrunk: try it, and tell us.

## License

MIT, see `LICENSE`. The Rust core and the bridge come from rustyfiles by Özer Güzel (MIT).
