package com.rustyfiles.android

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import uniffi.rf_android.FileItem
import uniffi.rf_android.formatDate
import uniffi.rf_android.formatSize
import java.io.File

/** One listing: a folder's rows as a list or a grid, with its loading, error and empty states. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PaneView(p: Pane, vm: BrowserViewModel, modifier: Modifier = Modifier, onFocus: () -> Unit = {}) {
    val version = p.version
    val folder = p.folder
    val count = remember(version, folder) { p.count }
    val inArchive = p.loc.archive != null
    val gathered = p.searchQuery != null
    val error = p.error

    Box(modifier) {
        when {
            error != null -> Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(error, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
                Button(onClick = { p.refresh() }, modifier = Modifier.padding(top = 12.dp)) { Text("Try again") }
            }
            folder == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            count == 0 -> Text(
                if (gathered) (if (p.searchBusy) "Searching…" else "Nothing found") else "This folder is empty",
                Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Prefs.grid -> LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(count) { i ->
                    val item = remember(version, i) { p.item(i) }
                    if (item != null) {
                        val key = remember(version, i) { p.keyOf(i, item) }
                        GridCell(
                            item, key, inArchive, key in p.selected,
                            onClick = { onFocus(); if (p.selected.isNotEmpty()) p.toggle(key) else vm.open(p, i, item) },
                            onLongClick = { onFocus(); p.toggle(key) },
                        )
                    }
                }
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(count) { i ->
                    val item = remember(version, i) { p.item(i) }
                    if (item != null) {
                        val key = remember(version, i) { p.keyOf(i, item) }
                        FileRow(
                            item, key, inArchive, gathered, key in p.selected,
                            onClick = { onFocus(); if (p.selected.isNotEmpty()) p.toggle(key) else vm.open(p, i, item) },
                            onLongClick = { onFocus(); p.toggle(key) },
                        )
                    }
                }
            }
        }
        if ((p.loading && folder != null) || p.searchBusy) {
            LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    item: FileItem, key: String, inArchive: Boolean, showPlace: Boolean, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val sub = remember(item) {
        if (item.isDir) formatDate(item.modifiedMs) else "${formatSize(item.size)} · ${formatDate(item.modifiedMs)}"
    }
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent
    Row(
        Modifier
            .fillMaxWidth()
            .background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .alpha(if (item.hidden) 0.6f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumb(item, key, inArchive, 44.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (showPlace) {
                Text(
                    File(key).parent.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected) Icon(Icons.Filled.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCell(
    item: FileItem, key: String, inArchive: Boolean, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent
    Column(
        Modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp)
            .alpha(if (item.hidden) 0.6f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Thumb(item, key, inArchive, 80.dp)
        Text(
            item.name, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** A picture's or video's own thumbnail, or the icon of its kind. */
@Composable
fun Thumb(item: FileItem, path: String, inArchive: Boolean, size: Dp) {
    val kind = kindOf(item)
    if (!inArchive && (kind == Kind.IMAGE || kind == Kind.VIDEO)) {
        AsyncImage(
            model = File(path),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(
                iconFor(kind), null, Modifier.size(size * 0.75f),
                tint = if (kind == Kind.FOLDER) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
