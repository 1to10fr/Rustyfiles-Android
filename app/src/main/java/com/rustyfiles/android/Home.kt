@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.rustyfiles.android

import android.os.Environment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.rf_android.formatSize
import uniffi.rf_android.volumeSpace
import java.io.File

private class Category(val label: String, val query: String, val icon: ImageVector, val kind: Kind)

private val categories = listOf(
    Category("Images", "kind:images", Icons.Rounded.Image, Kind.IMAGE),
    Category("Videos", "kind:video", Icons.Rounded.Movie, Kind.VIDEO),
    Category("Audio", "kind:audio", Icons.Rounded.MusicNote, Kind.AUDIO),
    Category("Documents", "kind:documents", Icons.Rounded.Description, Kind.DOCUMENT),
    Category("Archives", "kind:archives", Icons.Rounded.Archive, Kind.ARCHIVE),
    Category("Apps", "ext:apk", Icons.Rounded.Android, Kind.SHEET),
)

/** The newest files of the places new files land in: downloads, camera and screenshots. */
@Suppress("DEPRECATION")
private fun recentFiles(): List<File> {
    val dirs = listOf(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera"),
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Screenshots"),
    )
    return dirs.flatMap { d -> d.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }.orEmpty() }
        .sortedByDescending { it.lastModified() }
        .take(if (Prefs.light) 8 else 12)
}

@Composable
private fun Section(title: String) {
    Text(
        title, Modifier.padding(start = 4.dp, bottom = 10.dp),
        color = Rf.colors.text2, fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
    )
}


/** What you see first: the storage, the categories, the places you use, and the files that came lately. */
@Composable
fun HomeScreen(vm: BrowserViewModel, pane: Pane, onSearch: () -> Unit) {
    val c = Rf.colors
    val places = remember { Storage.places() }
    val volumes = places.filter { it.kind != PlaceKind.FOLDER }
    val folders = places.filter { it.kind == PlaceKind.FOLDER }.map { it.name to it.path } +
        Prefs.pinned.map { (File(it).name.ifEmpty { it }) to it }
    val recent by produceState(emptyList<File>()) { value = withContext(Dispatchers.IO) { recentFiles() } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item {
            Surface(
                onClick = onSearch, shape = RoundedCornerShape(24.dp), color = c.card, border = BorderStroke(1.dp, c.border),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = c.text3)
                    Spacer(Modifier.width(12.dp))
                    Text("Search your files", color = c.text3, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item {
            Column {
                Section("Storage")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (v in volumes) VolumeCard(v) { vm.goTo(v.path) }
                }
            }
        }
        item {
            Column {
                Section("Categories")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (row in categories.chunked(3)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (cat in row) {
                                CategoryTile(cat, Modifier.weight(1f)) {
                                    pane.search(cat.query, root = Storage.internalRoot(), label = cat.label)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (folders.isNotEmpty()) item {
            Column {
                Section("Quick access")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (row in folders.chunked(2)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for ((name, path) in row) FolderTile(name, path in Prefs.pinned, Modifier.weight(1f)) { vm.goTo(path) }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (recent.isNotEmpty()) item {
            Column {
                Section("Recent")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (f in recent) RecentCard(f) { vm.openPath(f.path) }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun VolumeCard(v: Place, onClick: () -> Unit) {
    val c = Rf.colors
    val space = remember(v.path) { volumeSpace(v.path) }
    val free = space.getOrElse(0) { 0u }
    val total = space.getOrElse(1) { 0u }
    val used = if (total > 0u) 1f - free.toFloat() / total.toFloat() else 0f
    Surface(onClick = onClick, shape = RoundedCornerShape(22.dp), color = c.card, border = BorderStroke(1.dp, c.border), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(64.dp)) {
                    val w = 7.dp.toPx()
                    val inset = w / 2
                    val arc = Size(size.width - w, size.height - w)
                    drawArc(c.tile, 0f, 360f, false, topLeft = androidx.compose.ui.geometry.Offset(inset, inset), size = arc, style = Stroke(w))
                    drawArc(c.accent, -90f, 360f * used.coerceIn(0f, 1f), false, topLeft = androidx.compose.ui.geometry.Offset(inset, inset), size = arc, style = Stroke(w, cap = StrokeCap.Round))
                }
                Icon(if (v.kind == PlaceKind.SD) Icons.Rounded.SdStorage else Icons.Rounded.PhoneAndroid, null, Modifier.size(24.dp), tint = c.text2)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(v.name, color = c.text, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (total > 0u) "${formatSize(free)} free of ${formatSize(total)}" else "Storage",
                    color = c.text3, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun CategoryTile(cat: Category, modifier: Modifier, onClick: () -> Unit) {
    val c = Rf.colors
    val tint = kindColor(cat.kind, c).let { if (cat.label == "Apps") (if (c.dark) Color(0xFF4ADE80) else Color(0xFF1B8A45)) else it }
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = c.card, border = BorderStroke(1.dp, c.border), modifier = modifier) {
        Column(Modifier.padding(vertical = 16.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(cat.icon, null, Modifier.size(26.dp), tint = tint)
            }
            Text(cat.label, Modifier.padding(top = 10.dp), color = c.text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun FolderTile(name: String, pinned: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Rf.colors
    Surface(onClick = onClick, shape = RoundedCornerShape(18.dp), color = c.card, border = BorderStroke(1.dp, c.border), modifier = modifier) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(c.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(if (pinned) Icons.Rounded.Star else Icons.Rounded.Folder, null, Modifier.size(22.dp), tint = c.accent)
            }
            Spacer(Modifier.width(12.dp))
            Text(name, color = c.text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RecentCard(f: File, onClick: () -> Unit) {
    val c = Rf.colors
    val kind = remember(f.path) { kindOfName(f.name) }
    Column(Modifier.width(96.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
        ThumbBox(kind, f.extension, f.path, false, 96.dp)
        Text(f.name, Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), color = c.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
