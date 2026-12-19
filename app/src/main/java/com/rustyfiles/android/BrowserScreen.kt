package com.rustyfiles.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import uniffi.rf_android.ArchiveFormat
import uniffi.rf_android.FileItem
import uniffi.rf_android.SortColumn
import uniffi.rf_android.formatSize
import uniffi.rf_android.volumeSpace
import java.io.File

/** What dialog is open. */
private sealed interface Dlg {
    data object NewFolder : Dlg
    data object NewFile : Dlg
    data class Rename(val path: String, val name: String) : Dlg
    data class Delete(val paths: List<String>) : Dlg
    data class Info(val path: String, val item: FileItem) : Dlg
    data class Compress(val paths: List<String>) : Dlg
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(vm: BrowserViewModel = viewModel()) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }

    val tab = vm.tab
    val pane = tab.active
    var dialog by remember { mutableStateOf<Dlg?>(null) }
    var filtering by remember { mutableStateOf(false) }
    var diskUsageOf by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = pane.wantsBack) { pane.handleBack() }
    BackHandler(enabled = filtering) { filtering = false; pane.updateFilter("") }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    diskUsageOf?.let { root ->
        DiskUsageScreen(root) { diskUsageOf = null }
        return
    }

    val selection = pane.selected
    val inArchive = pane.loc.archive != null

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen || selection.isEmpty(),
        drawerContent = {
            DrawerContent(
                vm,
                onGo = { vm.goTo(it); scope.launch { drawer.close() } },
                onDisk = { diskUsageOf = it; scope.launch { drawer.close() } },
            )
        },
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snack) },
            topBar = {
                Column {
                    when {
                        selection.isNotEmpty() -> SelectionBar(vm, pane, onInfo = { path, item -> dialog = Dlg.Info(path, item) })
                        filtering -> FilterBar(pane) { filtering = false; pane.updateFilter("") }
                        else -> PathBar(
                            vm, pane,
                            onMenu = { scope.launch { drawer.open() } },
                            onFilter = { filtering = true },
                            onNewFolder = { dialog = Dlg.NewFolder },
                            onNewFile = { dialog = Dlg.NewFile },
                            onDisk = { diskUsageOf = pane.loc.dir },
                        )
                    }
                    TabStrip(vm)
                }
            },
            bottomBar = {
                if (selection.isNotEmpty()) {
                    ActionBar(
                        vm, pane,
                        onDelete = { dialog = Dlg.Delete(selection.toList()) },
                        onRename = { dialog = Dlg.Rename(selection.first(), File(selection.first()).name) },
                        onCompress = { dialog = Dlg.Compress(selection.toList()) },
                    )
                }
            },
            floatingActionButton = {
                val c = vm.clip
                if (c != null && selection.isEmpty() && !inArchive) {
                    ExtendedFloatingActionButton(
                        onClick = { vm.paste(pane) },
                        icon = { Icon(Icons.Filled.ContentPaste, null) },
                        text = { Text(if (c.move) "Move here (${c.paths.size})" else "Paste (${c.paths.size})") },
                    )
                }
            },
        ) { pad ->
            if (vm.busy != null) {
                Column(Modifier.padding(pad)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(vm.busy.orEmpty(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
            BoxWithConstraints(Modifier.padding(pad).fillMaxSize()) {
                val wide = maxWidth >= 720.dp
                val right = tab.right
                if (right != null && wide) {
                    Row(Modifier.fillMaxSize()) {
                        PaneColumn(tab.left, vm, !tab.activeRight, Modifier.weight(1f)) { tab.activeRight = false }
                        PaneColumn(right, vm, tab.activeRight, Modifier.weight(1f)) { tab.activeRight = true }
                    }
                } else {
                    PaneView(pane, vm, Modifier.fillMaxSize())
                }
            }
        }
    }

    // password for an encrypted archive
    pane.passwordFor?.let { target ->
        TextDialog(
            title = "Password", initial = "", label = "Password for ${File(target.archive.orEmpty()).name}", confirm = "Open",
            onDismiss = { pane.cancelPassword() }, password = true, onConfirm = { pane.submitPassword(it) },
        )
    }

    when (val d = dialog) {
        null -> {}
        Dlg.NewFolder -> TextDialog("New folder", "New folder", "Name", "Create", { dialog = null }) {
            vm.newFolder(pane.loc.dir, it); dialog = null
        }
        Dlg.NewFile -> TextDialog("New file", "New file.txt", "Name", "Create", { dialog = null }) {
            vm.newFile(pane.loc.dir, it); dialog = null
        }
        is Dlg.Rename -> TextDialog("Rename", d.name, "Name", "Rename", { dialog = null }) {
            vm.rename(d.path, it); dialog = null
        }
        is Dlg.Delete -> ConfirmDialog(
            title = "Delete ${if (d.paths.size == 1) File(d.paths[0]).name else "${d.paths.size} items"}?",
            body = "This cannot be undone: Android has no Recycle Bin.",
            confirm = "Delete",
            onDismiss = { dialog = null },
            onConfirm = { vm.delete(d.paths); dialog = null },
        )
        is Dlg.Info -> InfoDialog(
            d.path, d.item, inArchive, { dialog = null },
            onOpen = if (inArchive || d.item.isDir) null else ({ Intents.view(ctx, d.path)?.let { vm.say(it) }; dialog = null }),
        )
        is Dlg.Compress -> CompressDialog({ dialog = null }) { format: ArchiveFormat, password: String? ->
            vm.compress(d.paths, pane.loc.dir, format, password); dialog = null
        }
    }
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun PaneColumn(p: Pane, vm: BrowserViewModel, active: Boolean, modifier: Modifier, onFocus: () -> Unit) {
    Surface(
        modifier = modifier.fillMaxHeight(),
        border = BorderStroke(if (active) 2.dp else 0.dp, if (active) MaterialTheme.colorScheme.primary else Color.Transparent),
        color = Color.Transparent,
    ) {
        Column {
            Text(
                crumbs(p.loc).last().first, Modifier.fillMaxWidth().clickable { onFocus() }.padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            PaneView(p, vm, Modifier.fillMaxSize(), onFocus)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PathBar(
    vm: BrowserViewModel, pane: Pane,
    onMenu: () -> Unit, onFilter: () -> Unit, onNewFolder: () -> Unit, onNewFile: () -> Unit, onDisk: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val parts = crumbs(pane.loc)
    val scroll = rememberScrollState()
    LaunchedEffect(parts.size, pane.loc) { scroll.animateScrollTo(scroll.maxValue) }
    TopAppBar(
        navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, "Places") } },
        title = {
            val q = pane.searchQuery
            if (q != null) {
                Text("Search: $q", maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Row(Modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
                    parts.forEachIndexed { i, (name, loc) ->
                        if (i > 0) Icon(Icons.Filled.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            name,
                            Modifier.clickable { if (loc != pane.loc) pane.go(loc) }.padding(horizontal = 4.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (i == parts.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        actions = {
            if (pane.searchQuery != null) {
                IconButton(onClick = { pane.closeSearch() }) { Icon(Icons.Filled.Close, "Close search") }
            } else {
                if (pane.canUp) IconButton(onClick = { pane.up() }) { Icon(Icons.Filled.ArrowUpward, "Up") }
                IconButton(onClick = onFilter) { Icon(Icons.Filled.Search, "Search") }
            }
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val here = pane.loc.archive == null
                MenuRow("Refresh", Icons.Filled.Refresh) { menu = false; vm.refreshAll() }
                MenuRow(if (Prefs.grid) "List view" else "Grid view", if (Prefs.grid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView) {
                    menu = false; Prefs.toggleGrid()
                }
                if (here) {
                    MenuRow("New folder", Icons.Filled.CreateNewFolder) { menu = false; onNewFolder() }
                    MenuRow("New file", Icons.Filled.NoteAdd) { menu = false; onNewFile() }
                    MenuRow("Disk usage here", Icons.Filled.PieChart) { menu = false; onDisk() }
                    val pinned = pane.loc.dir in Prefs.pinned
                    MenuRow(if (pinned) "Unpin this folder" else "Pin this folder", Icons.Filled.Star) {
                        menu = false; Prefs.togglePin(pane.loc.dir)
                    }
                }
                MenuRow("New tab", Icons.Filled.Add) { menu = false; vm.newTab(if (here) pane.loc.dir else Storage.internalRoot()) }
                MenuRow(if (vm.tab.right == null) "Dual pane (wide screens)" else "Single pane", Icons.Filled.VerticalSplit) {
                    menu = false; vm.toggleDual()
                }
                HorizontalDivider()
                for ((col, label) in listOf(
                    SortColumn.NAME to "Name", SortColumn.MODIFIED to "Date modified", SortColumn.SIZE to "Size", SortColumn.KIND to "Type",
                )) {
                    DropdownMenuItem(
                        text = { Text("Sort by $label") },
                        trailingIcon = {
                            if (Prefs.column == col) {
                                Icon(if (Prefs.ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, null, Modifier.size(18.dp))
                            }
                        },
                        onClick = { Prefs.sortBy(col); pane.rearrange() },
                    )
                }
                SwitchRow("Folders first", Prefs.foldersFirst) { Prefs.toggleFoldersFirst(); pane.rearrange() }
                SwitchRow("Show hidden files", Prefs.showHidden) { Prefs.toggleHidden(); pane.rearrange() }
            }
        },
    )
}

@Composable
private fun MenuRow(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, null) }, onClick = onClick)
}

@Composable
private fun SwitchRow(text: String, on: Boolean, onToggle: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        trailingIcon = { Switch(checked = on, onCheckedChange = null) },
        onClick = onToggle,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterBar(pane: Pane, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TopAppBar(
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close") } },
        title = {
            TextField(
                value = query,
                onValueChange = { query = it; pane.updateFilter(it) },
                singleLine = true,
                placeholder = { Text("Filter, or search subfolders ↵") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { pane.updateFilter(""); pane.search(query); onClose() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        actions = {
            if (query.isNotEmpty()) IconButton(onClick = { query = ""; pane.updateFilter("") }) { Icon(Icons.Filled.Close, "Clear") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(vm: BrowserViewModel, pane: Pane, onInfo: (String, FileItem) -> Unit) {
    TopAppBar(
        navigationIcon = { IconButton(onClick = { pane.clearSelection() }) { Icon(Icons.Filled.Close, "Clear selection") } },
        title = { Text("${pane.selected.size} selected") },
        actions = {
            IconButton(onClick = { pane.selectAll() }) { Icon(Icons.Filled.SelectAll, "Select all") }
            if (pane.selected.size == 1) {
                IconButton(onClick = {
                    val key = pane.selected.first()
                    // the row of that key: look it up in the listing
                    for (i in 0 until pane.count) {
                        val fi = pane.item(i) ?: continue
                        if (pane.keyOf(i, fi) == key) { onInfo(key, fi); break }
                    }
                }) { Icon(Icons.Filled.Info, "Properties and preview") }
            }
        },
    )
}

@Composable
private fun ActionBar(vm: BrowserViewModel, pane: Pane, onDelete: () -> Unit, onRename: () -> Unit, onCompress: () -> Unit) {
    val ctx = LocalContext.current
    val sel = pane.selected.toList()
    val inArchive = pane.loc.archive != null
    var more by remember { mutableStateOf(false) }
    val t = vm.tab
    val dual = t.right != null
    Surface(tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (inArchive) {
                LabeledAction(Icons.Filled.Unarchive, "Extract here") { vm.extractSelected(pane, pane.loc.dir); pane.clearSelection() }
            } else {
                LabeledAction(Icons.Filled.ContentCopy, "Copy") { vm.copy(sel); pane.clearSelection() }
                LabeledAction(Icons.Filled.ContentCut, "Cut") { vm.cut(sel); pane.clearSelection() }
                LabeledAction(Icons.Filled.Delete, "Delete", onDelete)
                LabeledAction(Icons.Filled.Share, "Share") { Intents.share(ctx, sel)?.let { vm.say(it) } }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LabeledAction(Icons.Filled.MoreVert, "More") { more = true }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        if (sel.size == 1) MenuRow("Rename", Icons.Filled.Edit) { more = false; onRename() }
                        MenuRow("Compress…", Icons.Filled.Archive) { more = false; onCompress() }
                        if (sel.size == 1 && uniffi.rf_android.isArchive(sel[0])) {
                            MenuRow("Extract here", Icons.Filled.Unarchive) { more = false; vm.extractHere(sel[0], null); pane.clearSelection() }
                        }
                        if (dual) {
                            MenuRow("Copy to other pane", Icons.Filled.ContentCopy) { more = false; vm.sendToOtherPane(false); pane.clearSelection() }
                            MenuRow("Move to other pane", Icons.Filled.ContentCut) { more = false; vm.sendToOtherPane(true); pane.clearSelection() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabStrip(vm: BrowserViewModel) {
    if (vm.tabs.size < 2) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        vm.tabs.forEachIndexed { i, t ->
            FilterChip(
                selected = i == vm.current,
                onClick = { vm.current = i },
                label = { Text(t.left.loc.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 4.dp)) },
                trailingIcon = {
                    Icon(Icons.Filled.Close, "Close tab", Modifier.size(16.dp).clickable { vm.closeTab(i) })
                },
                shape = RoundedCornerShape(16.dp),
            )
        }
        IconButton(onClick = { vm.newTab(vm.pane.loc.dir) }) { Icon(Icons.Filled.Add, "New tab") }
    }
}

@Composable
private fun DrawerContent(vm: BrowserViewModel, onGo: (String) -> Unit, onDisk: (String) -> Unit) {
    val places = remember { Storage.places() }
    ModalDrawerSheet {
        Column(Modifier.fillMaxHeight()) {
            Text("rustyfiles", Modifier.padding(horizontal = 28.dp, vertical = 20.dp), style = MaterialTheme.typography.titleLarge)
            for (p in places) {
                val space = remember(p.path) { if (p.kind == PlaceKind.FOLDER) null else volumeSpace(p.path) }
                NavigationDrawerItem(
                    label = {
                        Column {
                            Text(p.name)
                            if (space != null && space.size == 2 && space[1] > 0u) {
                                LinearProgressIndicator(
                                    progress = { 1f - space[0].toFloat() / space[1].toFloat() },
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                )
                                Text(
                                    "${formatSize(space[0])} free of ${formatSize(space[1])}",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    icon = {
                        Icon(
                            when (p.kind) {
                                PlaceKind.INTERNAL -> Icons.Filled.PhoneAndroid
                                PlaceKind.SD -> Icons.Filled.SdStorage
                                PlaceKind.FOLDER -> Icons.Filled.Folder
                            },
                            null,
                        )
                    },
                    selected = false,
                    onClick = { onGo(p.path) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
            if (Prefs.pinned.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("Pinned", Modifier.padding(horizontal = 28.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                for (path in Prefs.pinned) {
                    NavigationDrawerItem(
                        label = { Text(File(path).name.ifEmpty { path }) },
                        icon = { Icon(Icons.Filled.Star, null) },
                        selected = false,
                        onClick = { onGo(path) },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            NavigationDrawerItem(
                label = { Text("Disk usage (internal storage)") },
                icon = { Icon(Icons.Filled.PieChart, null) },
                selected = false,
                onClick = { onDisk(Storage.internalRoot()) },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            NavigationDrawerItem(
                label = { Text("New tab") },
                icon = { Icon(Icons.Filled.Add, null) },
                selected = false,
                onClick = { vm.newTab(Storage.internalRoot()); onGo(Storage.internalRoot()) },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}
