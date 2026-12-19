package com.rustyfiles.android

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.rf_android.Archive
import uniffi.rf_android.ArchiveFormat
import uniffi.rf_android.FileItem
import uniffi.rf_android.archiveExtension
import uniffi.rf_android.compressArchive
import uniffi.rf_android.copyItems
import uniffi.rf_android.deleteItems
import uniffi.rf_android.isArchive
import uniffi.rf_android.makeFile
import uniffi.rf_android.makeFolder
import uniffi.rf_android.moveItems
import uniffi.rf_android.renameItem
import uniffi.rf_android.smartExtractTarget
import java.io.File

/** A tab: one pane, or two side by side. */
class Tab(val left: Pane, right: Pane? = null) {
    var right by mutableStateOf(right)
    var activeRight by mutableStateOf(false)
    val active: Pane get() = right.takeIf { activeRight } ?: left
}

class Clip(val paths: List<String>, val move: Boolean)

class BrowserViewModel(app: Application) : AndroidViewModel(app) {
    val tabs = mutableStateListOf<Tab>()
    var current by mutableIntStateOf(0)
    var clip by mutableStateOf<Clip?>(null); private set
    var busy by mutableStateOf<String?>(null); private set

    /** Short messages for the snackbar. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 16)

    init {
        newTab(Storage.internalRoot())
    }

    val tab: Tab get() = tabs[current.coerceIn(0, tabs.lastIndex)]
    val pane: Pane get() = tab.active

    // ---- tabs and dual pane

    fun newTab(path: String) {
        tabs.add(Tab(Pane(viewModelScope, Loc(path))))
        current = tabs.lastIndex
    }

    fun closeTab(i: Int) {
        if (tabs.size <= 1) return
        tabs.removeAt(i)
        current = current.coerceIn(0, tabs.lastIndex)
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

    fun refreshAll() {
        for (t in tabs) {
            t.left.refresh()
            t.right?.refresh()
        }
    }

    fun say(text: String) { messages.tryEmit(text) }

    // ---- opening

    fun open(p: Pane, row: Int, item: FileItem) {
        val key = p.keyOf(row, item)
        val l = p.loc
        when {
            item.isDir -> if (l.archive != null) p.go(l.copy(inner = key)) else p.go(Loc(key))
            l.archive != null -> openFromArchive(p, key)
            isArchive(key) -> p.go(Loc(dir = l.dir, archive = key))
            else -> Intents.view(getApplication<Application>(), key)?.let { say(it) }
        }
    }

    private fun openFromArchive(p: Pane, inner: String) {
        val a = p.currentArchive ?: return
        viewModelScope.launch {
            busy = "Opening…"
            val dest = File(getApplication<Application>().cacheDir, "preview").apply { deleteRecursively(); mkdirs() }
            val r = withContext(Dispatchers.IO) { runCatching { a.extractForPreview(listOf(inner), dest.path) } }
            busy = null
            r.onSuccess { Intents.view(getApplication<Application>(), File(dest, inner).path)?.let { say(it) } }
                .onFailure { say(Errors.describe(it)) }
        }
    }

    // ---- file operations (run off the main thread, then everything is listed again)

    private fun work(label: String, block: () -> String?) {
        viewModelScope.launch {
            busy = label
            val r = withContext(Dispatchers.IO) { runCatching(block) }
            busy = null
            r.onSuccess { msg -> if (msg != null) say(msg) }.onFailure { say(Errors.describe(it)) }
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

    fun paste(into: Pane) {
        val c = clip ?: return
        if (into.loc.archive != null) {
            say("Open a normal folder to paste into")
            return
        }
        val dir = into.loc.dir
        work(if (c.move) "Moving…" else "Copying…") {
            if (c.move) {
                val n = moveItems(c.paths, dir)
                clip = null
                "$n moved"
            } else {
                copyItems(c.paths, dir)
                "Pasted"
            }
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
        work(if (move) "Moving…" else "Copying…") {
            if (move) moveItems(paths, dir) else copyItems(paths, dir)
            null
        }
    }

    fun delete(paths: List<String>) = work("Deleting…") { "${deleteItems(paths)} deleted" }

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

    /** "Extract here": into the archive's folder (a new folder when it has several top-level items). */
    fun extractHere(archivePath: String, password: String?) {
        val parent = File(archivePath).parent ?: return
        work("Extracting…") {
            val target = smartExtractTarget(archivePath, parent)
            val n = Archive.open(archivePath, password).extractAll(target[0])
            "$n files extracted"
        }
    }

    /** Extracts what is selected inside the open archive into `dest`. */
    fun extractSelected(p: Pane, dest: String) {
        val a = p.currentArchive ?: return
        val inner = p.selected.toList()
        work("Extracting…") {
            val n = a.extract(inner, dest)
            "$n files extracted"
        }
    }
}
