package com.rustyfiles.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import uniffi.rf_android.DiskItem
import uniffi.rf_android.DiskScan
import uniffi.rf_android.formatSize
import uniffi.rf_android.treemapLayout

private val palette = listOf(
    Color(0xFFE8590C), Color(0xFFF08C00), Color(0xFF2F9E44), Color(0xFF1C7ED6),
    Color(0xFF7048E8), Color(0xFFC2255C), Color(0xFF0C8599), Color(0xFF5C940D),
)

/** Where the space under a folder goes: a treemap and the biggest items first (the app's "Show disk usage"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiskUsageScreen(root: String, onClose: () -> Unit) {
    val scan = remember(root) { DiskScan.start(root) }
    DisposableEffect(scan) { onDispose { scan.cancel() } }
    var done by remember { mutableStateOf(false) }
    var seen by remember { mutableLongStateOf(0L) }
    LaunchedEffect(scan) {
        while (!scan.isDone()) {
            seen = scan.entries().toLong()
            delay(200)
        }
        done = true
    }
    var id by remember { mutableStateOf(listOf<UInt>()) }
    val here: DiskItem? = remember(done, id) { if (done) scan.item(id) else null }
    val children = remember(done, id) { if (done) scan.children(id) else emptyList() }

    BackHandler {
        if (id.isEmpty()) onClose() else id = id.dropLast(1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(here?.path ?: root, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { if (id.isEmpty()) onClose() else id = id.dropLast(1) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (!done) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Reading… $seen items", Modifier.padding(16.dp))
            } else if (here != null) {
                Text("${formatSize(here.size)} in ${here.files} files", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                val shown = children.filter { it.size > 0u }
                if (shown.isNotEmpty()) Treemap(shown) { c -> if (c.has_children_dir()) id = c.id }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(children) { c ->
                        val share = if (here.size > 0u) c.size.toFloat() / here.size.toFloat() else 0f
                        Column(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = c.has_children_dir()) { id = c.id }
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Row {
                                Text(c.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatSize(c.size), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            LinearProgressIndicator(progress = { share }, Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun DiskItem.has_children_dir(): Boolean = isDir && hasChildren

@Composable
private fun Treemap(items: List<DiskItem>, onTap: (DiskItem) -> Unit) {
    val density = LocalDensity.current
    val h = 200.dp
    Canvas(
        Modifier.fillMaxWidth().height(h).padding(horizontal = 16.dp)
            .pointerInput(items) {
                detectTapGestures { pos: Offset ->
                    val rects = treemapLayout(items.map { it.size }, size.width.toDouble(), size.height.toDouble())
                    val hit = rects.indexOfFirst { r -> pos.x >= r.x && pos.x <= r.x + r.w && pos.y >= r.y && pos.y <= r.y + r.h }
                    if (hit >= 0) onTap(items[hit])
                }
            }
    ) {
        val rects = treemapLayout(items.map { it.size }, size.width.toDouble(), size.height.toDouble())
        val gap = with(density) { 1.5.dp.toPx() }
        rects.forEachIndexed { i, r ->
            drawRect(
                color = palette[i % palette.size],
                topLeft = Offset(r.x.toFloat() + gap, r.y.toFloat() + gap),
                size = Size(maxOf(0f, r.w.toFloat() - 2 * gap), maxOf(0f, r.h.toFloat() - 2 * gap)),
            )
        }
    }
}
