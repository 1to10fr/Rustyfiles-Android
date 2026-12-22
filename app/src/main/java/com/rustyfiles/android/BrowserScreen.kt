package com.rustyfiles.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SwitchDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import uniffi.rf_android.ArchiveFormat
import uniffi.rf_android.FileItem
import uniffi.rf_android.JobState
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
    val c = Rf.colors
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }

    val tab = vm.tab
    val pane = tab.active
    var dialog by remember { mutableStateOf<Dlg?>(null) }
    var filtering by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var diskUsageOf by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    BackHandler(enabled = pane.wantsBack) { pane.handleBack() }
    BackHandler(enabled = filtering) { filtering = false; pane.updateFilter("") }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    LaunchedEffect(Nearby.screen) { if (Nearby.screen != null) drawer.snapTo(DrawerValue.Closed) }

    vm.viewer?.let { v ->
        ViewerScreen(v, vm) { vm.closeViewer() }
        return
    }

    diskUsageOf?.let { root ->
        DiskUsageScreen(root) { diskUsageOf = null }
        return
    }

    Nearby.screen?.let { paths ->
        NearbyScreen(paths) { Nearby.close() }
        return
    }

    if (showSettings) {
        SettingsScreen(vm) { showSettings = false }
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
                onSettings = { showSettings = true; scope.launch { drawer.close() } },
            )
        },
    ) {
        Scaffold(
            containerColor = c.content,
            contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
            snackbarHost = {
                SnackbarHost(snack, Modifier.navigationBarsPadding()) { data ->
                    // light on dark and the other way round, rounded, with the ember for an action
                    Snackbar(
                        data, shape = RoundedCornerShape(16.dp), containerColor = c.text, contentColor = c.content,
                        actionColor = if (c.dark) Color(0xFFC24A00) else Color(0xFFFF8A4A),
                    )
                }
            },
            topBar = {
                Column(Modifier.background(c.window).statusBarsPadding()) {
                    val mode = when {
                        selection.isNotEmpty() -> 0
                        filtering -> 1
                        else -> 2
                    }
                    Crossfade(mode, animationSpec = tween(if (Prefs.light) 0 else 140), label = "topbar") { m ->
                        when (m) {
                            0 -> SelectionBar(vm, pane, onInfo = { path, item -> dialog = Dlg.Info(path, item) })
                            1 -> FilterBar(pane) { filtering = false; pane.updateFilter("") }
                            else -> PathBar(
                                vm, pane,
                                onMenu = { scope.launch { drawer.open() } },
                                onFilter = { filtering = true },
                                onOptions = { options = true },
                                onNewFolder = { dialog = Dlg.NewFolder },
                                onNewFile = { dialog = Dlg.NewFile },
                                onDisk = { diskUsageOf = if (pane.loc.isHome) Storage.internalRoot() else pane.loc.dir },
                            )
                        }
                    }
                    TabStrip(vm)
                }
            },
            bottomBar = {
                Column(Modifier.background(c.window)) {
                    for (t in vm.transfers) {
                        // a card slides up when a transfer starts
                        val shown = remember(t) { MutableTransitionState(false).apply { targetState = true } }
                        AnimatedVisibility(shown, enter = slideInVertically { it / 2 } + fadeIn(tween(160))) { TransferCard(t, vm) }
                    }
                    val clip = vm.clip
                    AnimatedVisibility(
                        clip != null && selection.isEmpty() && !inArchive && !pane.loc.isHome,
                        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
                    ) { ClipBar(vm, clip?.paths?.size ?: 0, clip?.move == true) { vm.paste(pane) } }
                    AnimatedVisibility(
                        selection.isNotEmpty(),
                        enter = slideInVertically { it } + fadeIn(tween(140)), exit = slideOutVertically { it } + fadeOut(tween(100)),
                    ) {
                        DockBar(
                            vm, pane,
                            onDelete = { if (Look.confirmDelete) dialog = Dlg.Delete(selection.toList()) else { vm.delete(selection.toList()); pane.clearSelection() } },
                            onRename = { dialog = Dlg.Rename(selection.first(), File(selection.first()).name) },
                            onCompress = { dialog = Dlg.Compress(selection.toList()) },
                        )
                    }
                    if (selection.isEmpty() && !pane.loc.isHome) StatusBar(pane)
                    Spacer(Modifier.navigationBarsPadding())
                }
            },
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                if (vm.busy != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent, trackColor = Color.Transparent)
                    Text(vm.busy.orEmpty(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = c.text2, style = MaterialTheme.typography.labelMedium)
                }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val wide = maxWidth >= 720.dp
                    val right = tab.right
                    if (right != null && wide) {
                        Row(Modifier.fillMaxSize()) {
                            PaneColumn(tab.left, vm, !tab.activeRight, Modifier.weight(1f), { filtering = true }) { tab.activeRight = false }
                            PaneColumn(right, vm, tab.activeRight, Modifier.weight(1f), { filtering = true }) { tab.activeRight = true }
                        }
                    } else {
                        PaneContent(pane, vm, Modifier.fillMaxSize(), onSearch = { filtering = true })
                    }
                }
            }
        }
    }

    // a name clash in a running copy or move: one question for all of them
    vm.transfers.firstOrNull { it.status.state == JobState.ASK_CONFLICTS && !it.answered && it.conflicts.isNotEmpty() }?.let { u ->
        ConflictDialog(
            u.conflicts,
            onChoose = { policy -> u.answered = true; u.job.resolve(policy) },
            onCancel = { u.answered = true; u.job.cancel() },
        )
    }

    if (options) ViewOptionsSheet(pane) { options = false }

    UpdateDialog(vm)

    // an encrypted archive being extracted
    vm.extractAsk?.let { a ->
        TextDialog(
            title = "Password", initial = "", label = "Password for ${File(a.archive).name}", confirm = "Extract",
            onDismiss = { vm.answerExtractPassword(null) }, password = true, onConfirm = { vm.answerExtractPassword(it) },
        )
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
            onConfirm = { vm.delete(d.paths); pane.clearSelection(); dialog = null },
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
private fun PaneColumn(p: Pane, vm: BrowserViewModel, active: Boolean, modifier: Modifier, onSearch: () -> Unit, onFocus: () -> Unit) {
    val c = Rf.colors
    Surface(
        modifier = modifier.fillMaxHeight().padding(horizontal = 3.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (active) 2.dp else 1.dp, if (active) c.accent else c.divider),
        color = Color.Transparent,
    ) {
        Column {
            Text(
                crumbs(p.loc).last().first,
                Modifier.fillMaxWidth().clickable { onFocus() }.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = if (active) c.text else c.text3,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            PaneContent(p, vm, Modifier.fillMaxSize(), onFocus, onSearch)
        }
    }
}

@Composable
private fun PaneContent(p: Pane, vm: BrowserViewModel, modifier: Modifier, onFocus: () -> Unit = {}, onSearch: () -> Unit) {
    if (p.loc.isHome) HomeScreen(vm, p, onSearch) else PaneView(p, vm, modifier, onFocus)
}

@Composable
private fun PathBar(
    vm: BrowserViewModel, pane: Pane,
    onMenu: () -> Unit, onFilter: () -> Unit, onOptions: () -> Unit, onNewFolder: () -> Unit, onNewFile: () -> Unit, onDisk: () -> Unit,
) {
    val c = Rf.colors
    var menu by remember { mutableStateOf(false) }
    val parts = crumbs(pane.loc)
    val scroll = rememberScrollState()
    LaunchedEffect(parts.size, pane.loc) { scroll.scrollTo(scroll.maxValue) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onMenu) { Icon(Icons.Rounded.Menu, "Places", tint = c.text) }
        Surface(
            modifier = Modifier.weight(1f).height(42.dp),
            shape = RoundedCornerShape(21.dp), color = c.card, border = BorderStroke(1.dp, c.border),
        ) {
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (pane.canUp && pane.searchQuery == null) {
                    IconButton(onClick = { pane.up() }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.ArrowUpward, "Up", Modifier.size(18.dp), tint = c.text2)
                    }
                }
                val q = pane.searchQuery
                if (q != null) {
                    Icon(Icons.Rounded.Search, null, Modifier.padding(start = 8.dp).size(18.dp), tint = c.accent)
                    Text("  ${pane.searchLabel ?: q}", Modifier.weight(1f), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { pane.closeSearch() }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Close search", Modifier.size(18.dp), tint = c.text2)
                    }
                } else {
                    Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
                        parts.forEachIndexed { i, (name, loc) ->
                            if (i > 0) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp), tint = c.text3)
                            val last = i == parts.lastIndex
                            Text(
                                name,
                                Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (loc != pane.loc) pane.go(loc) }.padding(horizontal = 6.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (last) c.text else c.text3,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        if (pane.searchQuery == null && !pane.loc.isHome) IconButton(onClick = onFilter) { Icon(Icons.Rounded.Search, "Search", tint = c.text) }
        if (!pane.loc.isHome) IconButton(onClick = onOptions) { Icon(Icons.Rounded.Tune, "View and sort", tint = c.text) }
        Column {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = c.text) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val here = pane.loc.archive == null && !pane.loc.isHome
                MenuRow("Refresh", Icons.Rounded.Refresh) { menu = false; vm.refreshAll() }
                if (here) {
                    MenuRow("New folder", Icons.Rounded.CreateNewFolder) { menu = false; onNewFolder() }
                    MenuRow("New file", Icons.Rounded.NoteAdd) { menu = false; onNewFile() }
                    MenuRow("Disk usage here", Icons.Rounded.PieChart) { menu = false; onDisk() }
                    val pinned = pane.loc.dir in Prefs.pinned
                    MenuRow(if (pinned) "Unpin this folder" else "Pin this folder", Icons.Rounded.Star) {
                        menu = false; Prefs.togglePin(pane.loc.dir)
                    }
                }
                if (pane.loc.archive != null) MenuRow("Extract all here", Icons.Rounded.Unarchive) { menu = false; vm.extractFromOpenArchive(pane, all = true) }
                MenuRow("New tab", Icons.Rounded.Add) { menu = false; vm.newTab(if (here) pane.loc.dir else HOME_DIR) }
                MenuRow(if (vm.tab.right == null) "Dual pane (wide screens)" else "Single pane", Icons.Rounded.VerticalSplit) {
                    menu = false; vm.toggleDual()
                }
            }
        }
    }
}

@Composable
private fun MenuRow(text: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, null, tint = Rf.colors.text2) }, onClick = onClick)
}

@Composable
private fun SwitchRow(text: String, on: Boolean, onToggle: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        trailingIcon = { Switch(checked = on, onCheckedChange = null) },
        onClick = onToggle,
    )
}

@Composable
private fun FilterBar(pane: Pane, onClose: () -> Unit) {
    val c = Rf.colors
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close", tint = c.text) }
        Surface(Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(23.dp), color = c.card, border = BorderStroke(1.dp, c.accent.copy(alpha = 0.6f))) {
            TextField(
                value = query,
                onValueChange = { query = it; pane.updateFilter(it) },
                singleLine = true,
                placeholder = { Text("Filter, or search subfolders ↵", color = c.text3) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { pane.updateFilter(""); pane.search(query); onClose() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = c.accent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        if (query.isNotEmpty()) IconButton(onClick = { query = ""; pane.updateFilter("") }) { Icon(Icons.Rounded.Close, "Clear", tint = c.text2) }
    }
}

@Composable
private fun SelectionBar(vm: BrowserViewModel, pane: Pane, onInfo: (String, FileItem) -> Unit) {
    val c = Rf.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp).height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { pane.clearSelection() }) { Icon(Icons.Rounded.Close, "Clear selection", tint = c.text) }
        Text("${pane.selected.size} selected", Modifier.weight(1f), color = c.accent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        IconButton(onClick = { pane.selectAll() }) { Icon(Icons.Rounded.SelectAll, "Select all", tint = c.text) }
        if (pane.selected.size == 1 && pane.loc.archive == null) {
            IconButton(onClick = { vm.previewSelected(pane) }) { Icon(Icons.Rounded.Visibility, "Preview", tint = c.text) }
        }
        if (pane.selected.size == 1) {
            IconButton(onClick = {
                val key = pane.selected.first()
                for (i in 0 until pane.count) {
                    val fi = pane.item(i) ?: continue
                    if (pane.keyOf(i, fi) == key) { onInfo(key, fi); break }
                }
            }) { Icon(Icons.Rounded.Info, "Properties and preview", tint = c.text) }
        }
    }
}

/** The floating bar with what can be done to the selection, like the desktop app's dock. */
@Composable
private fun DockBar(vm: BrowserViewModel, pane: Pane, onDelete: () -> Unit, onRename: () -> Unit, onCompress: () -> Unit) {
    val c = Rf.colors
    val ctx = LocalContext.current
    val sel = pane.selected.toList()
    val inArchive = pane.loc.archive != null
    var more by remember { mutableStateOf(false) }
    val dual = vm.tab.right != null
    Surface(
        shape = RoundedCornerShape(28.dp), color = c.card, border = BorderStroke(1.dp, c.border), shadowElevation = 8.dp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
    ) {
        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            if (inArchive) {
                DockButton(Icons.Rounded.Unarchive, "Extract here") { vm.extractFromOpenArchive(pane, all = false); pane.clearSelection() }
            } else {
                DockButton(Icons.Rounded.ContentCopy, "Copy") { vm.copy(sel); pane.clearSelection() }
                DockButton(Icons.Rounded.ContentCut, "Cut") { vm.cut(sel); pane.clearSelection() }
                DockButton(Icons.Rounded.Delete, "Delete", onDelete)
                DockButton(Icons.Rounded.Share, "Share") { Intents.share(ctx, sel)?.let { vm.say(it) } }
                DockButton(Icons.Rounded.NearMe, "Nearby") { Nearby.open(sel) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    DockButton(Icons.Rounded.MoreVert, "More") { more = true }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        if (sel.size == 1) MenuRow("Rename", Icons.Rounded.Edit) { more = false; onRename() }
                        MenuRow("Compress…", Icons.Rounded.Archive) { more = false; onCompress() }
                        val packs = sel.filter { uniffi.rf_android.isArchive(it) }
                        if (packs.isNotEmpty()) {
                            MenuRow("Extract here", Icons.Rounded.Unarchive) { more = false; vm.extractHere(packs); pane.clearSelection() }
                            MenuRow(if (packs.size == 1) "Extract to “${File(packs[0]).name.substringBefore('.')}”" else "Extract each to its own folder", Icons.Rounded.CreateNewFolder) {
                                more = false; vm.extractToNamedFolder(packs); pane.clearSelection()
                            }
                        }
                        if (dual) {
                            MenuRow("Copy to other pane", Icons.Rounded.ContentCopy) { more = false; vm.sendToOtherPane(false); pane.clearSelection() }
                            MenuRow("Move to other pane", Icons.Rounded.ContentCut) { more = false; vm.sendToOtherPane(true); pane.clearSelection() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = Rf.colors
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = c.text)
        Text(label, color = c.text2, style = MaterialTheme.typography.labelSmall)
    }
}

/** "Paste 3 items here" after a copy or cut. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClipBar(vm: BrowserViewModel, n: Int, move: Boolean, onPaste: () -> Unit) {
    val c = Rf.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            onClick = onPaste, shape = RoundedCornerShape(22.dp), color = c.accent, contentColor = c.accentText,
            modifier = Modifier.weight(1f).height(44.dp), shadowElevation = 4.dp,
        ) {
            Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(Icons.Rounded.ContentPaste, null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    (if (move) "Move" else "Paste") + (if (n == 1) " 1 item here" else " $n items here"),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        IconButton(onClick = { vm.clearClip() }) { Icon(Icons.Rounded.Close, "Forget", tint = c.text2) }
    }
}

@Composable
private fun StatusBar(pane: Pane) {
    val c = Rf.colors
    HorizontalDivider(color = c.divider)
    Row(Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        val n = pane.count
        Text(
            if (pane.searchBusy) "Searching… $n found" else if (n == 1) "1 item" else "$n items",
            Modifier.weight(1f), color = c.text3, style = MaterialTheme.typography.labelMedium,
        )
        val col = when (Prefs.column) {
            SortColumn.NAME -> "Name"
            SortColumn.MODIFIED -> "Date"
            SortColumn.SIZE -> "Size"
            else -> "Type"
        }
        Text("$col ${if (Prefs.ascending) "↑" else "↓"}", color = c.text3, style = MaterialTheme.typography.labelMedium)
    }
}

/** Open tabs, drawn as the desktop app's: the one you are on joins the content below it. */
@Composable
private fun TabStrip(vm: BrowserViewModel) {
    if (vm.tabs.size < 2) return
    val c = Rf.colors
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        vm.tabs.forEachIndexed { i, t ->
            val active = i == vm.current
            Row(
                Modifier
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .background(if (active) c.content else Color.Transparent)
                    .clickable { vm.selectTab(i) }
                    .padding(start = 14.dp, end = 6.dp)
                    .height(36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Folder, null, Modifier.size(16.dp), tint = if (active) c.accent else c.text3)
                Spacer(Modifier.width(8.dp))
                Text(
                    t.left.loc.title, color = if (active) c.text else c.text3, style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(90.dp),
                )
                IconButton(onClick = { vm.closeTab(i) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, "Close tab", Modifier.size(14.dp), tint = c.text3)
                }
            }
        }
        IconButton(onClick = { vm.newTab(vm.pane.loc.dir) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Add, "New tab", Modifier.size(18.dp), tint = c.text2)
        }
    }
}

@Composable
private fun DrawerContent(vm: BrowserViewModel, onGo: (String) -> Unit, onDisk: (String) -> Unit, onSettings: () -> Unit) {
    val c = Rf.colors
    val places = remember { Storage.places() }
    val itemColors = NavigationDrawerItemDefaults.colors(
        unselectedContainerColor = Color.Transparent, unselectedTextColor = c.text, unselectedIconColor = c.text2,
    )
    ModalDrawerSheet(drawerContainerColor = c.window, drawerContentColor = c.text) {
        Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 28.dp, vertical = 24.dp)) {
                Wordmark(size = 26)
                Text("Files, the quick way", color = c.text3, style = MaterialTheme.typography.bodySmall)
            }
            NavigationDrawerItem(
                label = { Text("Home") },
                icon = { Icon(Icons.Rounded.Home, null) },
                selected = false,
                onClick = { onGo(HOME_DIR) },
                colors = itemColors,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            for (p in places) {
                val space = remember(p.path) { if (p.kind == PlaceKind.FOLDER) null else volumeSpace(p.path) }
                NavigationDrawerItem(
                    label = {
                        Column {
                            Text(p.name)
                            if (space != null && space.size == 2 && space[1] > 0u) {
                                LinearProgressIndicator(
                                    progress = { 1f - space[0].toFloat() / space[1].toFloat() },
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp).clip(CircleShape),
                                    color = c.accent, trackColor = c.tile, gapSize = 0.dp, drawStopIndicator = {},
                                )
                                Text(
                                    "${formatSize(space[0])} free of ${formatSize(space[1])}",
                                    style = MaterialTheme.typography.labelSmall, color = c.text3, modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    },
                    icon = {
                        Icon(
                            when (p.kind) {
                                PlaceKind.INTERNAL -> Icons.Rounded.PhoneAndroid
                                PlaceKind.SD -> Icons.Rounded.SdStorage
                                PlaceKind.FOLDER -> Icons.Rounded.Folder
                            },
                            null,
                        )
                    },
                    selected = false,
                    onClick = { onGo(p.path) },
                    colors = itemColors,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
            if (Prefs.pinned.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 20.dp), color = c.divider)
                Text("Pinned", Modifier.padding(horizontal = 28.dp, vertical = 6.dp), color = c.text3, style = MaterialTheme.typography.labelLarge)
                for (path in Prefs.pinned) {
                    NavigationDrawerItem(
                        label = { Text(File(path).name.ifEmpty { path }) },
                        icon = { Icon(Icons.Rounded.Star, null, tint = c.accent) },
                        selected = false,
                        onClick = { onGo(path) },
                        colors = itemColors,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 20.dp), color = c.divider)
            NavigationDrawerItem(
                label = { Text("Nearby") },
                icon = { Icon(Icons.Rounded.NearMe, null) },
                selected = false,
                onClick = { Nearby.open(emptyList()) },
                colors = itemColors,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            NavigationDrawerItem(
                label = { Text("Disk usage") },
                icon = { Icon(Icons.Rounded.PieChart, null) },
                selected = false,
                onClick = { onDisk(Storage.internalRoot()) },
                colors = itemColors,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            NavigationDrawerItem(
                label = { Text("New tab") },
                icon = { Icon(Icons.Rounded.Add, null) },
                selected = false,
                onClick = { vm.newTab(Storage.internalRoot()); onGo(Storage.internalRoot()) },
                colors = itemColors,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            NavigationDrawerItem(
                label = { Text("Settings") },
                icon = { Icon(Icons.Rounded.Settings, null) },
                selected = false,
                onClick = onSettings,
                colors = itemColors,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}

/** View and sort, in a sheet from the bottom (the usual place for it on a phone). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewOptionsSheet(pane: Pane, onClose: () -> Unit) {
    val c = Rf.colors
    ModalBottomSheet(onDismissRequest = onClose, containerColor = c.window, contentColor = c.text) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("View", color = c.text2, style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.tile).padding(4.dp)) {
                for ((grid, label, icon) in listOf(
                    Triple(false, "List", Icons.AutoMirrored.Rounded.ViewList),
                    Triple(true, "Grid", Icons.Rounded.GridView),
                )) {
                    val on = Prefs.grid == grid
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                            .background(if (on) c.card else Color.Transparent)
                            .clickable { if (!on) Prefs.toggleGrid() }.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(icon, null, Modifier.size(20.dp), tint = if (on) c.accent else c.text3)
                        Spacer(Modifier.width(8.dp))
                        Text(label, color = if (on) c.text else c.text3, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Text("Sort by", color = c.text2, style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((col, label) in listOf(SortColumn.NAME to "Name", SortColumn.MODIFIED to "Date", SortColumn.SIZE to "Size", SortColumn.KIND to "Type")) {
                    val on = Prefs.column == col
                    FilterChip(
                        selected = on,
                        onClick = { Prefs.sortBy(col); pane.rearrange() },
                        label = { Text(label) },
                        trailingIcon = if (on) ({
                            Icon(if (Prefs.ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null, Modifier.size(16.dp))
                        }) else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = c.selection, selectedLabelColor = c.text, selectedTrailingIconColor = c.accent,
                        ),
                    )
                }
            }
            OptionSwitch("Folders first", Prefs.foldersFirst) { Prefs.toggleFoldersFirst(); pane.rearrange() }
            OptionSwitch("Show hidden files", Prefs.showHidden) { Prefs.toggleHidden(); pane.rearrange() }
            OptionSwitch("Light mode for slow phones", Prefs.light) { Prefs.toggleLight() }
        }
    }
}

@Composable
private fun OptionSwitch(text: String, on: Boolean, onToggle: () -> Unit) {
    val c = Rf.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onToggle).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), color = c.text, style = MaterialTheme.typography.bodyLarge)
        Switch(
            checked = on, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.accentText),
        )
    }
}
