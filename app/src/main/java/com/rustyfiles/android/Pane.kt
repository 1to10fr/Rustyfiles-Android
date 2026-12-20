package com.rustyfiles.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.rf_android.Archive
import uniffi.rf_android.ArchiveException
import uniffi.rf_android.FileItem
import uniffi.rf_android.Folder
import uniffi.rf_android.SearchJob
import uniffi.rf_android.parentOf
import java.io.File

/**
 * Where a pane is: a folder on the disk, or a folder inside an archive.
 * For an archive `dir` is the folder that holds it, `archive` its path, `inner` the folder inside.
 */
const val HOME_DIR = "home://"

data class Loc(val dir: String, val archive: String? = null, val inner: String = "") {
    val isHome: Boolean get() = archive == null && dir == HOME_DIR

    val title: String
        get() = when {
            isHome -> "Home"
            archive != null -> inner.substringAfterLast('/').ifEmpty { File(archive).name }
            else -> File(dir).name.ifEmpty { "/" }
        }
}

private const val MAX_HITS = 5000

/** One listing (a tab has one pane, or two in dual-pane mode). Everything slow runs off the main thread. */
class Pane(private val scope: CoroutineScope, start: Loc) {
    var loc by mutableStateOf(start); private set
    var folder by mutableStateOf<Folder?>(null); private set

    /** Bumped whenever the rows change, so lists redraw. */
    var version by mutableIntStateOf(0); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var passwordFor by mutableStateOf<Loc?>(null); private set
    var selected by mutableStateOf<Set<String>>(emptySet()); private set
    var filter by mutableStateOf(""); private set
    var searchQuery by mutableStateOf<String?>(null); private set
    /** What the title bar says while searching ("Images" for a category, else the text typed). */
    var searchLabel by mutableStateOf<String?>(null); private set
    var searchBusy by mutableStateOf(false); private set
    var hasHistory by mutableStateOf(false); private set

    /** Something changed while this pane was in a tab nobody looks at: list it again when it is shown. */
    var stale = false

    private val back = ArrayDeque<Loc>()
    private val forward = ArrayDeque<Loc>()
    private var archive: Archive? = null
    private var archivePass: String? = null
    private var gen = 0
    private var searchJob: SearchJob? = null
    private var searchTask: Job? = null
    private var searchOrigin: Loc? = null

    private class Opened(val folder: Folder, val archive: Archive?, val password: String?)

    init {
        go(start, record = false)
    }

    val currentArchive: Archive? get() = archive
    val archivePassword: String? get() = archivePass

    private fun open(target: Loc, password: String?): Opened {
        val path = target.archive
        if (target.isHome) {
            // the Home screen lists nothing: it is drawn from the storage and the categories
            return Opened(Folder.gathered("Home", emptyList(), Prefs.column, Prefs.ascending, Prefs.foldersFirst, Prefs.showHidden), null, null)
        }
        if (path == null) {
            return Opened(Folder.open(target.dir, Prefs.column, Prefs.ascending, Prefs.foldersFirst, Prefs.showHidden), null, null)
        }
        var a = archive
        val same = a != null && loc.archive == path
        val pw = if (same) (password ?: archivePass) else password
        if (!same) a = Archive.open(path, pw)
        val f = a!!.folder(target.inner, Prefs.column, Prefs.ascending, Prefs.foldersFirst, Prefs.showHidden)
            ?: throw IllegalStateException("That folder is not in the archive")
        return Opened(f, a, pw)
    }

    fun go(target: Loc, password: String? = null, record: Boolean = true) {
        val mine = ++gen
        stopSearch()
        loading = true
        error = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { open(target, password) } }
            if (mine != gen) return@launch
            loading = false
            r.onSuccess { o ->
                if (record && target != loc) {
                    back.addLast(loc)
                    forward.clear()
                }
                loc = target
                archive = o.archive
                archivePass = o.password
                swap(o.folder)
                selected = emptySet()
                filter = ""
                searchQuery = null
                searchLabel = null
                searchOrigin = null
                hasHistory = back.isNotEmpty()
            }.onFailure { e ->
                if (e is ArchiveException.PasswordNeeded) passwordFor = target else error = Errors.describe(e)
            }
        }
    }

    fun submitPassword(password: String) {
        val t = passwordFor ?: return
        passwordFor = null
        go(t, password)
    }

    fun cancelPassword() { passwordFor = null }

    private fun swap(f: Folder) {
        folder = f
        version++
    }

    fun refresh() {
        stale = false
        go(loc, archivePass, record = false)
    }

    fun refreshIfStale() {
        if (stale) refresh()
    }

    fun rearrange() {
        val f = folder ?: return
        scope.launch {
            withContext(Dispatchers.IO) { f.arrange(Prefs.column, Prefs.ascending, Prefs.foldersFirst, Prefs.showHidden, filter, null, true) }
            version++
        }
    }

    fun updateFilter(text: String) {
        filter = text
        rearrange()
    }

    // ---- navigation

    val canUp: Boolean get() = !loc.isHome

    fun up() {
        val l = loc
        when {
            // the top of a storage goes up to Home
            l.archive == null && Storage.isTop(l.dir) -> go(Loc(HOME_DIR))
            l.archive != null && l.inner.isEmpty() -> go(Loc(l.dir))
            l.archive != null -> go(l.copy(inner = l.inner.substringBeforeLast('/', "")))
            else -> parentOf(l.dir)?.let { go(Loc(it)) }
        }
    }

    fun goBack(): Boolean {
        val p = back.removeLastOrNull() ?: return false
        forward.addLast(loc)
        hasHistory = back.isNotEmpty()
        go(p, archivePass, record = false)
        return true
    }

    fun goForward() {
        val n = forward.removeLastOrNull() ?: return
        back.addLast(loc)
        hasHistory = true
        go(n, archivePass, record = false)
    }

    /** True while Back still has something to do in this pane. */
    val wantsBack: Boolean
        get() = selected.isNotEmpty() || searchQuery != null || hasHistory || canUp

    fun handleBack() {
        when {
            selected.isNotEmpty() -> selected = emptySet()
            searchQuery != null -> closeSearch()
            !goBack() -> if (canUp) up()
        }
    }

    // ---- rows and selection

    val count: Int get() = (folder?.count() ?: 0u).toInt()

    fun item(row: Int): FileItem? = folder?.item(row.toUInt())

    /** The key a row is selected by: its full path (inside an archive: its path in the archive). */
    fun keyOf(row: Int, item: FileItem): String {
        val l = loc
        return when {
            l.archive != null -> if (l.inner.isEmpty()) item.name else "${l.inner}/${item.name}"
            // a plain folder: no call into Rust per row, only a string
            searchQuery == null -> if (l.dir == "/") "/${item.name}" else "${l.dir}/${item.name}"
            else -> folder?.childPath(row.toUInt()) ?: File(l.dir, item.name).path
        }
    }

    fun toggle(key: String) { selected = if (key in selected) selected - key else selected + key }
    fun clearSelection() { selected = emptySet() }

    fun selectAll() {
        val keys = HashSet<String>()
        for (i in 0 until count) item(i)?.let { keys += keyOf(i, it) }
        selected = keys
    }

    // ---- search in the folder and everything below it

    /** `root`: where to look (Home and the categories look in the whole storage); `label`: what the bar says. */
    fun search(query: String, root: String? = null, label: String? = null) {
        if (loc.archive != null || query.isBlank()) return
        stopSearch()
        gen++
        if (searchOrigin == null) searchOrigin = loc
        val where = root ?: if (loc.isHome) Storage.internalRoot() else loc.dir
        if (loc.dir != where) loc = Loc(where)
        searchQuery = query
        searchLabel = label
        searchBusy = true
        selected = emptySet()
        val searchRoot = where
        searchTask = scope.launch {
            val empty = withContext(Dispatchers.IO) {
                Folder.gathered("Search", emptyList(), Prefs.column, Prefs.ascending, Prefs.foldersFirst, Prefs.showHidden)
            }
            swap(empty)
            val job = withContext(Dispatchers.IO) { SearchJob.start(searchRoot, query, Prefs.showHidden) }
            searchJob = job
            val found = ArrayList<String>()
            while (true) {
                delay(if (Prefs.light) 600 else 250)
                val done = job.isDone()
                val got = withContext(Dispatchers.IO) { job.take() }
                if (got.isNotEmpty()) {
                    found += got
                    val snapshot = found.toList()
                    val f = withContext(Dispatchers.IO) {
                        Folder.gathered("Search: $query", snapshot, Prefs.column, Prefs.ascending, Prefs.foldersFirst, Prefs.showHidden)
                    }
                    swap(f)
                }
                // a phone cannot show (or hold) more than this usefully: stop the walk
                if (found.size >= MAX_HITS) job.cancel()
                if (done || found.size >= MAX_HITS) break
            }
            searchBusy = false
        }
    }

    private fun stopSearch() {
        searchTask?.cancel()
        searchJob?.cancel()
        searchTask = null
        searchJob = null
        searchBusy = false
    }

    fun closeSearch() {
        stopSearch()
        val origin = searchOrigin ?: loc
        searchOrigin = null
        searchQuery = null
        searchLabel = null
        go(origin, record = false)
    }
}
