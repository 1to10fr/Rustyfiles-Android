package com.rustyfiles.android

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.rf_android.ArchiveFormat
import uniffi.rf_android.ConflictInfo
import uniffi.rf_android.FileItem
import uniffi.rf_android.JobKind
import uniffi.rf_android.JobState
import uniffi.rf_android.JobStatus
import uniffi.rf_android.MovedPair
import uniffi.rf_android.TransferJob
import uniffi.rf_android.archiveExtension
import uniffi.rf_android.compressArchive
import uniffi.rf_android.isArchive
import uniffi.rf_android.makeFile
import uniffi.rf_android.makeFolder
import uniffi.rf_android.renameItem
import uniffi.rf_android.undoTransfer
import android.content.Intent
import java.io.File

/** A tab: one pane, or two side by side. */
class Tab(val left: Pane, right: Pane? = null) {
    var right by mutableStateOf(right)
    var activeRight by mutableStateOf(false)
    val active: Pane get() = right.takeIf { activeRight } ?: left
}

class Clip(val paths: List<String>, val move: Boolean)

/** A running (or just finished) copy, move or delete, as the card on screen shows it. */
/** What it takes to start an extraction again, with a password this time. */
class ExtractAsk(val archive: String, val dest: String, val inner: List<String>, val smart: Boolean)

class TransferUi(val job: TransferJob, val title: String, val retry: ExtractAsk? = null) {
    var status by mutableStateOf(job.status())
    var conflicts by mutableStateOf<List<ConflictInfo>>(emptyList())
    var answered by mutableStateOf(false)
    var finished by mutableStateOf(false)
    var pairs: List<MovedPair> = emptyList()
    val canUndo: Boolean get() = finished && pairs.isNotEmpty() && (status.kind == JobKind.COPY || status.kind == JobKind.MOVE)
    /** The folder an extraction made (to open it). */
    val extractedTo: String? get() = if (finished && status.kind == JobKind.EXTRACT && status.state == JobState.DONE) pairs.firstOrNull()?.to else null
}

class BrowserViewModel(app: Application) : AndroidViewModel(app) {
    val tabs = mutableStateListOf<Tab>()
    var current by mutableIntStateOf(0); private set
    var clip by mutableStateOf<Clip?>(null); private set
    var busy by mutableStateOf<String?>(null); private set
    val transfers = mutableStateListOf<TransferUi>()
    var viewer by mutableStateOf<ViewerState?>(null); private set
    var extractAsk by mutableStateOf<ExtractAsk?>(null); private set

    // ---- self-update
    var updateAvailable by mutableStateOf<UpdateChecker.Release?>(null); private set
    var updateDownloading by mutableStateOf(false); private set
    var updateProgress by mutableFloatStateOf(0f); private set
    var updateReady by mutableStateOf<File?>(null); private set
    var updateError by mutableStateOf<String?>(null); private set

    /** Short messages for the snackbar. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 16)

    init {
        when (Look.startIn) {
            0 -> newTab(HOME_DIR)
            1 -> newTab(Storage.internalRoot())
            else -> restoreTabs()
        }
        if (Look.autoUpdateCheck && Look.dueForUpdateCheck()) checkForUpdates(manual = false)
    }

    private fun installedVersionName(): String =
        runCatching { getApplication<Application>().packageManager.getPackageInfo(getApplication<Application>().packageName, 0).versionName }.getOrNull() ?: "0"

    /** `manual`: the person tapped "Check for updates" in Settings, so always say something back, even "up to date". */
    fun checkForUpdates(manual: Boolean) {
        viewModelScope.launch {
            Look.markUpdateChecked()
            val current = installedVersionName()
            val r = withContext(Dispatchers.IO) { runCatching { UpdateChecker.fetchIfNewer(current) } }
            r.onSuccess { rel ->
                when {
                    rel == null -> if (manual) say("You already have the latest version ($current)")
                    rel.version == Look.skippedVersion && !manual -> {}
                    else -> updateAvailable = rel
                }
            }.onFailure { if (manual) say("Could not check for updates: ${Errors.describe(it)}") }
        }
    }

    fun downloadUpdate() {
        val rel = updateAvailable ?: return
        updateError = null
        updateDownloading = true
        updateProgress = 0f
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { UpdateChecker.download(getApplication(), rel) { p -> updateProgress = p } } }
            updateDownloading = false
            r.onSuccess { updateReady = it }.onFailure { updateError = Errors.describe(it) }
        }
    }

    fun installDownloadedUpdate() {
        val f = updateReady ?: return
        val ctx = getApplication<Application>()
        if (!UpdateChecker.canRequestInstall(ctx)) {
            ctx.startActivity(UpdateChecker.requestInstallPermissionIntent(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            say("Allow rustyfiles to install apps, then try again")
            return
        }
        UpdateChecker.install(ctx, f)
    }

    fun dismissUpdate() { updateAvailable = null; updateReady = null; updateError = null }

    fun skipThisUpdate() {
        updateAvailable?.let { Look.setSkippedVersion(it.version) }
        dismissUpdate()
    }

    /** The tabs as they were when the app was last left (a folder that is gone becomes Home). */
    private fun restoreTabs() {
        val saved = Look.savedTabs().map { if (it == HOME_DIR || File(it).isDirectory) it else HOME_DIR }
        if (saved.isEmpty()) {
            newTab(HOME_DIR)
            return
        }
        for (d in saved) tabs.add(Tab(Pane(viewModelScope, Loc(d))))
        current = Look.savedCurrent().coerceIn(0, tabs.lastIndex)
    }

    /** Called when the app goes to the background. */
    fun saveState() = Look.saveTabs(tabs.map { it.left.loc.dir }, current)

    val tab: Tab get() = tabs[current.coerceIn(0, tabs.lastIndex)]
    val pane: Pane get() = tab.active

    // ---- tabs and dual pane

    fun newTab(path: String) {
        tabs.add(Tab(Pane(viewModelScope, Loc(path))))
        current = tabs.lastIndex
    }

    fun selectTab(i: Int) {
        current = i.coerceIn(0, tabs.lastIndex)
        tab.left.refreshIfStale()
        tab.right?.refreshIfStale()
    }

    fun closeTab(i: Int) {
        if (tabs.size <= 1) return
        tabs.removeAt(i)
        selectTab(current)
    }

    fun toggleDual() {
        val t = tab
        if (t.right == null) {
            t.right = Pane(viewModelScope, t.left.loc.copy(archive = null, inner = ""))
            t.activeRight = true
        } else {
            t.right = null
            t.activeRight = false
        }
    }

    /** Opens a folder in the active pane. */
    fun goTo(path: String) = pane.go(Loc(path))

    /** Lists the folders the user is looking at again; the other tabs do it when they are shown. */
    fun refreshAll() {
        for ((i, t) in tabs.withIndex()) {
            if (i == current) {
                t.left.refresh()
                t.right?.refresh()
            } else {
                t.left.stale = true
                t.right?.stale = true
            }
        }
    }

    fun say(text: String) { messages.tryEmit(text) }

    // ---- opening

    fun open(p: Pane, row: Int, item: FileItem) {
        val key = p.keyOf(row, item)
        val l = p.loc
        val kind = kindOf(item)
        when {
            item.isDir -> if (l.archive != null) p.go(l.copy(inner = key)) else p.go(Loc(key))
            l.archive != null -> openFromArchive(p, key)
            isArchive(key) -> p.go(Loc(dir = l.dir, archive = key))
            canView(kind, item.name) && (Look.viewerForMedia || !(kind == Kind.IMAGE || kind == Kind.VIDEO || kind == Kind.AUDIO)) -> openViewer(p, key, kind)
            else -> Intents.view(getApplication<Application>(), key)?.let { say(it) }
        }
    }

    /** Shows the selected item in the viewer (the "Space" of the desktop app). */
    fun previewSelected(p: Pane) {
        val key = p.selected.singleOrNull() ?: return
        for (i in 0 until p.count) {
            val fi = p.item(i) ?: continue
            if (p.keyOf(i, fi) == key) {
                val kind = kindOf(fi)
                if (canView(kind, fi.name) && p.loc.archive == null) openViewer(p, key, kind) else say("Nothing to preview here: use Open with")
                return
            }
        }
    }

    fun closeViewer() { viewer = null }

    /** Opens a file by its path (from Home's recent files): in the viewer, as a folder, or in another app. */
    fun openPath(path: String) {
        val f = File(path)
        val kind = kindOfName(f.name)
        when {
            isArchive(path) -> pane.go(Loc(dir = f.parent ?: "/", archive = path))
            canView(kind, f.name) -> viewer = ViewerState(listOf(ViewerItem(path, f.name, kind, f.length())), 0)
            else -> Intents.view(getApplication<Application>(), path)?.let { say(it) }
        }
    }

    /**
     * Opens the viewer on `key`. A picture or a video brings the other pictures and videos of the
     * folder along (swipe to go on); music brings the other music; the rest is shown alone.
     */
    private fun openViewer(p: Pane, key: String, kind: Kind) {
        viewModelScope.launch {
            val state = withContext(Dispatchers.Default) {
                val media = kind == Kind.IMAGE || kind == Kind.VIDEO
                val items = ArrayList<ViewerItem>()
                var start = 0
                for (i in 0 until p.count) {
                    val fi = p.item(i) ?: continue
                    if (fi.isDir) continue
                    val k = kindOf(fi)
                    val k2 = if (media) (k == Kind.IMAGE || k == Kind.VIDEO) else k == kind
                    val path = p.keyOf(i, fi)
                    if (path == key) {
                        start = items.size
                        items += ViewerItem(path, fi.name, k, fi.size.toLong())
                    } else if (k2 && (media || kind == Kind.AUDIO)) {
                        items += ViewerItem(path, fi.name, k, fi.size.toLong())
                    }
                }
                if (items.isEmpty()) null else ViewerState(items, start)
            }
            if (state != null) viewer = state
            else Intents.view(getApplication<Application>(), key)?.let { say(it) }
        }
    }

    private fun openFromArchive(p: Pane, inner: String) {
        val a = p.currentArchive ?: return
        viewModelScope.launch {
            busy = "Opening…"
            val dest = File(getApplication<Application>().cacheDir, "preview").apply { deleteRecursively(); mkdirs() }
            val r = withContext(Dispatchers.IO) { runCatching { a.extractForPreview(listOf(inner), dest.path) } }
            busy = null
            r.onSuccess {
                val file = File(dest, inner)
                val kind = kindOfName(file.name)
                if (canView(kind, file.name)) viewer = ViewerState(listOf(ViewerItem(file.path, file.name, kind, file.length())), 0)
                else Intents.view(getApplication<Application>(), file.path)?.let { say(it) }
            }.onFailure { say(Errors.describe(it)) }
        }
    }

    // ---- copy, move and delete: the transfer engine, with its card on screen

    private fun describe(paths: List<String>): String =
        if (paths.size == 1) File(paths[0]).name else "${paths.size} items"

    private fun track(job: TransferJob, title: String, retry: ExtractAsk? = null) {
        val ui = TransferUi(job, title, retry)
        transfers.add(ui)
        viewModelScope.launch {
            while (true) {
                val s = job.status()
                ui.status = s
                if (s.state == JobState.ASK_CONFLICTS && !ui.answered && ui.conflicts.isEmpty()) ui.conflicts = job.conflicts()
                if (s.state == JobState.DONE || s.state == JobState.CANCELLED || s.state == JobState.FAILED) break
                delay(if (Prefs.light) 300 else 150)
            }
            ui.pairs = job.results()
            ui.finished = true
            refreshAll()
            // an encrypted archive: ask for the password, then start again
            if (ui.status.passwordNeeded && retry != null) {
                transfers.remove(ui)
                extractAsk = retry
                return@launch
            }
            // a clean finish goes away by itself; a failure stays until it is dismissed
            if (ui.status.state != JobState.FAILED) {
                delay(if (ui.canUndo || ui.extractedTo != null) 8000 else 2500)
                transfers.remove(ui)
            }
        }
    }

    fun dismiss(ui: TransferUi) {
        if (ui.finished) transfers.remove(ui) else ui.job.cancel()
    }

    fun undo(ui: TransferUi) {
        val pairs = ui.pairs
        val wasMove = ui.status.kind == JobKind.MOVE
        transfers.remove(ui)
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { undoTransfer(pairs, wasMove) } }
            r.onSuccess { say(if (wasMove) "Moved back" else "Copy removed") }.onFailure { say(Errors.describe(it)) }
            refreshAll()
        }
    }

    fun copy(paths: List<String>) {
        clip = Clip(paths, move = false)
        say(if (paths.size == 1) "Copied" else "${paths.size} items copied")
    }

    fun cut(paths: List<String>) {
        clip = Clip(paths, move = true)
        say(if (paths.size == 1) "Ready to move" else "${paths.size} items ready to move")
    }

    fun clearClip() { clip = null }

    fun paste(into: Pane) {
        val c = clip ?: return
        if (into.loc.archive != null || into.loc.isHome) {
            say("Open a normal folder to paste into")
            return
        }
        val dir = into.loc.dir
        if (c.move) {
            track(TransferJob.relocate(c.paths, dir), "Moving ${describe(c.paths)}")
            clip = null
        } else {
            track(TransferJob.copy(c.paths, dir), "Copying ${describe(c.paths)}")
        }
    }

    /** Copy or move the selection to the other pane's folder. */
    fun sendToOtherPane(move: Boolean) {
        val t = tab
        val other = (if (t.activeRight) t.left else t.right) ?: return
        val from = t.active
        if (from.loc.archive != null || other.loc.archive != null) {
            say("Not available inside archives")
            return
        }
        val paths = from.selected.toList()
        val dir = other.loc.dir
        if (move) track(TransferJob.relocate(paths, dir), "Moving ${describe(paths)}")
        else track(TransferJob.copy(paths, dir), "Copying ${describe(paths)}")
    }

    fun delete(paths: List<String>) = track(TransferJob.remove(paths), "Deleting ${describe(paths)}")

    // ---- the small operations

    private fun work(label: String, block: () -> String?) {
        viewModelScope.launch {
            busy = label
            val r = withContext(Dispatchers.IO) { runCatching(block) }
            busy = null
            r.onSuccess { msg -> if (msg != null) say(msg) }.onFailure { say(Errors.describe(it)) }
            refreshAll()
        }
    }

    fun rename(path: String, newName: String) = work("Renaming…") { renameItem(path, newName); null }

    fun newFolder(parent: String, name: String) = work("Creating…") { makeFolder(parent, name); null }

    fun newFile(parent: String, name: String) = work("Creating…") { makeFile(parent, name); null }

    fun compress(paths: List<String>, dir: String, format: ArchiveFormat, password: String?) {
        val base = if (paths.size == 1) File(paths[0]).nameWithoutExtension else File(dir).name.ifEmpty { "Archive" }
        val dest = File(dir, "$base.${archiveExtension(format)}").path
        work("Compressing…") {
            val made = compressArchive(paths, dest, format, 5u, password?.ifEmpty { null }, null, null)
            "Made ${File(made).name}"
        }
    }

    // ---- archives: unpacking runs as a job with progress, pause and cancel

    fun extract(archive: String, dest: String, inner: List<String> = emptyList(), smart: Boolean, password: String? = null) {
        val name = File(archive).name
        val ask = ExtractAsk(archive, dest, inner, smart)
        track(TransferJob.extract(archive, dest, inner, password, smart), "Extracting $name", ask)
    }

    /** "Extract here" for every archive in `paths`: each into its own folder unless all of it is under one. */
    fun extractHere(paths: List<String>) {
        for (a in paths) extract(a, File(a).parent ?: continue, smart = true)
    }

    /** Into a folder named after the archive, always. */
    fun extractToNamedFolder(paths: List<String>) {
        for (a in paths) {
            val parent = File(a).parent ?: continue
            extract(a, File(parent, File(a).name.substringBefore('.')).path, smart = false)
        }
    }

    /** What is selected inside the open archive (or all of it), into the archive's folder. */
    fun extractFromOpenArchive(p: Pane, all: Boolean) {
        val archive = p.loc.archive ?: return
        val inner = if (all) emptyList() else p.selected.toList()
        extract(archive, p.loc.dir, inner, smart = all, password = p.archivePassword)
    }

    fun answerExtractPassword(password: String?) {
        val a = extractAsk ?: return
        extractAsk = null
        if (password != null) extract(a.archive, a.dest, a.inner, a.smart, password)
    }
}
