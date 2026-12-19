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
| Copy, cut, paste, delete, rename, new folder, new file (keep both on name clash) | done |
| Archives as folders: ZIP, 7z, RAR, tar, ISO and more; password prompt; extract | done |
| Compress to ZIP, 7z, tar.zst, tar.gz (with a password for ZIP and 7z) | done |
| Search in a folder and everything below it (the original's name query syntax) | done |
| Preview and properties (pictures, the start of text files, folder size) | done |
| Disk usage with a treemap | done |
| Pinned folders, storage and SD card list with free space | done |
| Open with / Share through other apps | done |
| Ferry (send to other devices over QUIC) | in the Rust bridge, **no UI yet** |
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

## Known limits

- No Recycle Bin: Android has none, deleting is permanent (the app asks first).
- Folders and files on the SD card follow what Android lets the app see under "All files access".
  `Android/data` and `Android/obb` are blocked by Android itself on 11+.
- The release APK is signed with the debug key so it installs. Use your own keystore to publish.
- This project was written without being able to run the Android build in the authoring environment. The
  Rust bridge compiles and its tests pass on Linux, but the Kotlin app has not been compiled
  yet. The first CI run may need small fixes (see the log).

## License

MIT, see `LICENSE`. The Rust core and the bridge come from rustyfiles by Özer Güzel (MIT).
