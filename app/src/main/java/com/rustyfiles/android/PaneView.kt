package com.rustyfiles.android

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.BitmapFactoryDecoder
import coil.request.ImageRequest
import uniffi.rf_android.FileItem
import uniffi.rf_android.formatDate
import uniffi.rf_android.formatSize
import java.io.File

/** One listing: a folder's rows as a list or a grid, with its loading, error and empty states. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaneView(p: Pane, vm: BrowserViewModel, modifier: Modifier = Modifier, onFocus: () -> Unit = {}) {
    val c = Rf.colors
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val version = p.version
    val folder = p.folder
    val count = remember(version, folder) { p.count }
    val inArchive = p.loc.archive != null
    val gathered = p.searchQuery != null
    val error = p.error
    val selected = p.selected
    // a new folder starts at its top
    val listState = remember(p.loc, gathered) { LazyListState() }
    val gridState = remember(p.loc, gathered) { LazyGridState() }
    var pulling by remember { mutableStateOf(false) }
    LaunchedEffect(p.loading) { if (!p.loading) pulling = false }

    fun click(i: Int, item: FileItem, key: String) {
        onFocus()
        if (p.selected.isNotEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            p.toggle(key)
        } else vm.open(p, i, item)
    }
    fun longClick(key: String) {
        onFocus()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        p.toggle(key)
    }

    Box(modifier) {
        when {
            error != null -> EmptyState(Icons.Rounded.ErrorOutline, error, "Try again", c.danger) { p.refresh() }
            folder == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
            count == 0 -> EmptyState(
                if (gathered) Icons.Rounded.Search else Icons.Rounded.Folder,
                if (gathered) (if (p.searchBusy) "Searching…" else "Nothing found") else "This folder is empty",
                if (gathered) null else "Files you add will show up here", c.text3, null,
            )
            else -> PullToRefreshBox(
                isRefreshing = pulling && p.loading,
                onRefresh = { pulling = true; p.refresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
                if (Prefs.grid) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(Look.gridMin),
                        contentPadding = PaddingValues(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(count) { i ->
                            val item = remember(version, i) { p.item(i) }
                            if (item != null) {
                                val key = remember(version, i) { p.keyOf(i, item) }
                                GridCell(
                                    item, key, inArchive, selected.isNotEmpty() && key in selected,
                                    onClick = { click(i, item, key) }, onLongClick = { longClick(key) },
                                )
                            }
                        }
                    }
                    FastScroller(count, { gridState.firstVisibleItemIndex }, gridState.isScrollInProgress, { i -> scope.launch { gridState.scrollToItem(i) } }, Modifier.align(Alignment.CenterEnd))
                } else {
                    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(vertical = 4.dp)) {
                        items(count) { i ->
                            val item = remember(version, i) { p.item(i) }
                            if (item != null) {
                                val key = remember(version, i) { p.keyOf(i, item) }
                                FileRow(
                                    item, key, inArchive, gathered, selected.isNotEmpty() && key in selected,
                                    onClick = { click(i, item, key) }, onLongClick = { longClick(key) },
                                )
                            }
                        }
                    }
                    FastScroller(count, { listState.firstVisibleItemIndex }, listState.isScrollInProgress, { i -> scope.launch { listState.scrollToItem(i) } }, Modifier.align(Alignment.CenterEnd))
                }
            }
        }
        if ((p.loading && folder != null && !pulling) || p.searchBusy) {
            LinearProgressIndicator(
                Modifier.fillMaxWidth().align(Alignment.TopCenter),
                color = c.accent, trackColor = Color.Transparent,
            )
        }
    }
}

/** A calm empty or error state: a large soft icon, a line, a hint and maybe a button. */
@Composable
fun BoxScope.EmptyState(icon: ImageVector, title: String, hint: String?, tint: Color, action: (() -> Unit)?) {
    val c = Rf.colors
    Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(tint.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(44.dp), tint = tint.copy(alpha = 0.85f))
        }
        Text(title, Modifier.padding(top = 16.dp), color = c.text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (hint != null && action == null) {
            Text(hint, Modifier.padding(top = 4.dp), color = c.text3, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
        if (action != null && hint != null) {
            Button(
                onClick = action,
                colors = ButtonDefaults.buttonColors(containerColor = c.card, contentColor = c.text),
                modifier = Modifier.padding(top = 16.dp),
            ) { Text(hint) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    item: FileItem, key: String, inArchive: Boolean, showPlace: Boolean, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val c = Rf.colors
    val sub = remember(item) {
        if (item.isDir) formatDate(item.modifiedMs) else "${formatSize(item.size)} · ${formatDate(item.modifiedMs)}"
    }
    val shape = RoundedCornerShape(14.dp)
    val ms = if (Prefs.light) 0 else 140
    val bg by animateColorAsState(if (selected) c.selection else Color.Transparent, tween(ms), label = "rowBg")
    val line by animateColorAsState(if (selected) c.accent.copy(alpha = 0.55f) else Color.Transparent, tween(ms), label = "rowLine")
    var row = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 1.dp)
        .clip(shape)
        .background(bg)
        .border(1.dp, line, shape)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        .padding(horizontal = 10.dp, vertical = Look.rowPadV)
    if (item.hidden) row = row.alpha(0.55f)
    Row(row, verticalAlignment = Alignment.CenterVertically) {
        Crossfade(selected, animationSpec = tween(ms), label = "lead") { sel ->
            if (sel) CheckTile(Look.rowIcon) else Thumb(item, key, inArchive, Look.rowIcon)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = c.text, style = MaterialTheme.typography.bodyLarge,
            )
            Text(sub, color = c.text3, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            if (showPlace) {
                Text(
                    File(key).parent.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall, color = c.text3,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCell(
    item: FileItem, key: String, inArchive: Boolean, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val c = Rf.colors
    val shape = RoundedCornerShape(16.dp)
    val ms = if (Prefs.light) 0 else 140
    val bg by animateColorAsState(if (selected) c.selection else Color.Transparent, tween(ms), label = "cellBg")
    val line by animateColorAsState(if (selected) c.accent.copy(alpha = 0.55f) else Color.Transparent, tween(ms), label = "cellLine")
    var cell = Modifier.padding(4.dp).clip(shape).background(bg).border(1.dp, line, shape)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(8.dp)
    if (item.hidden) cell = cell.alpha(0.55f)
    Column(cell, horizontalAlignment = Alignment.CenterHorizontally) {
        if (selected) CheckTile(Look.gridThumb) else Thumb(item, key, inArchive, Look.gridThumb)
        Text(
            item.name, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            color = c.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** What stands in place of the icon of a selected item. */
@Composable
private fun CheckTile(size: Dp) {
    val c = Rf.colors
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(c.accent), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Check, "Selected", Modifier.size(size * 0.5f), tint = c.accentText)
    }
}

/** A picture's or video's own thumbnail, or the icon of its kind on a small tinted tile. */
@Composable
fun Thumb(item: FileItem, path: String, inArchive: Boolean, size: Dp) =
    ThumbBox(kindOf(item), item.ext, path, inArchive, size)

@Composable
fun ThumbBox(kind: Kind, ext: String, path: String, inArchive: Boolean, size: Dp) {
    val c = Rf.colors
    val corner = RoundedCornerShape(size * 0.28f)
    val wantsThumb = !inArchive && (kind == Kind.IMAGE || (kind == Kind.VIDEO && !Prefs.light))
    if (wantsThumb) {
        val ctx = LocalContext.current
        val request = remember(path) {
            val b = ImageRequest.Builder(ctx).data(File(path)).crossfade(false)
                // the viewer shows this small picture at once while the big one decodes
                .memoryCacheKey("thumb:$path")
            // a list must not play animated pictures: decode their first frame only (svg needs its own decoder)
            if (kind == Kind.IMAGE && ext.lowercase() != "svg") b.decoderFactory(BitmapFactoryDecoder.Factory())
            b.build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(corner).background(c.tile),
        )
    } else {
        val tint = kindColor(kind, c)
        Box(Modifier.size(size).clip(corner).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(iconFor(kind), null, Modifier.size(size * 0.55f), tint = tint)
        }
    }
}
