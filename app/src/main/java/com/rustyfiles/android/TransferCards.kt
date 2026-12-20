package com.rustyfiles.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uniffi.rf_android.ConflictInfo
import uniffi.rf_android.ConflictPolicy
import uniffi.rf_android.JobKind
import uniffi.rf_android.JobState
import uniffi.rf_android.formatDate
import uniffi.rf_android.formatSize

private fun eta(secs: Double): String {
    val s = secs.toLong()
    return when {
        s < 60 -> "$s s"
        s < 3600 -> "${s / 60} min ${s % 60} s"
        else -> "${s / 3600} h ${(s % 3600) / 60} min"
    }
}

/** The last minute's speed as small bars (the desktop app's Status Center draws the same). */
@Composable
private fun Sparkline(bars: List<Float>, modifier: Modifier) {
    val c = Rf.colors
    Canvas(modifier) {
        if (bars.isEmpty()) return@Canvas
        val n = bars.size
        val gap = 2.dp.toPx()
        val w = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1f)
        bars.forEachIndexed { i, v ->
            val h = maxOf(2.dp.toPx(), v.coerceIn(0f, 1f) * size.height)
            val fade = 0.3f + 0.7f * (i / maxOf(1f, n - 1f))
            drawRoundRect(
                color = c.accent.copy(alpha = fade),
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
    }
}

/** The progress card of one transfer: what, how far, how fast, pause and cancel; Undo when it is over. */
@Composable
fun TransferCard(ui: TransferUi, vm: BrowserViewModel) {
    val c = Rf.colors
    val s = ui.status
    val running = !ui.finished
    val frac = when {
        s.totalBytes > 0UL -> (s.doneBytes.toFloat() / s.totalBytes.toFloat()).coerceIn(0f, 1f)
        s.totalItems > 0u -> (s.doneItems.toFloat() / s.totalItems.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val failed = s.state == JobState.FAILED
    val title = when {
        !ui.finished -> ui.title
        s.state == JobState.CANCELLED -> "Cancelled"
        failed -> "${s.errors.size} item(s) failed"
        else -> when (s.kind) {
            JobKind.COPY -> "Copied"
            JobKind.MOVE -> "Moved"
            JobKind.DELETE -> "Deleted"
            JobKind.EXTRACT -> "Extracted"
        }
    }
    val icon = when (s.kind) {
        JobKind.COPY -> Icons.Rounded.ContentCopy
        JobKind.MOVE -> Icons.Rounded.ContentCut
        JobKind.DELETE -> Icons.Rounded.Delete
        JobKind.EXTRACT -> Icons.Rounded.Unarchive
    }
    Surface(
        shape = RoundedCornerShape(20.dp), color = c.card, border = BorderStroke(1.dp, c.border),
        shadowElevation = 6.dp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(c.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(20.dp), tint = if (failed) c.danger else c.accent)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = c.text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = when {
                        failed -> s.errors.firstOrNull().orEmpty()
                        s.state == JobState.ASK_CONFLICTS -> "Waiting for your answer"
                        running && s.current.isNotEmpty() -> s.current
                        else -> ""
                    }
                    if (sub.isNotEmpty()) Text(sub, color = c.text3, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val opened = ui.extractedTo
                if (opened != null) {
                    TextButton(onClick = { vm.goTo(opened); vm.dismiss(ui) }) { Text("Open", color = c.accent) }
                }
                if (ui.canUndo) {
                    TextButton(onClick = { vm.undo(ui) }) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, null, Modifier.size(18.dp), tint = c.accent)
                        Spacer(Modifier.width(6.dp))
                        Text("Undo", color = c.accent)
                    }
                }
                if (running && s.kind != JobKind.DELETE) {
                    IconButton(onClick = { if (s.state == JobState.PAUSED) ui.job.resume() else ui.job.pause() }) {
                        Icon(if (s.state == JobState.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, "Pause", tint = c.text2)
                    }
                }
                IconButton(onClick = { vm.dismiss(ui) }) { Icon(Icons.Rounded.Close, if (running) "Cancel" else "Dismiss", tint = c.text2) }
            }
            if (running) {
                Spacer(Modifier.height(8.dp))
                if (frac == 0f && s.totalBytes == 0UL && s.totalItems == 0u && s.state != JobState.PAUSED) {
                    // an archive whose size is not known before it is read: a bar that just moves
                    LinearProgressIndicator(Modifier.padding(end = 8.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = c.accent, trackColor = c.tile)
                } else {
                    Box(Modifier.padding(end = 8.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.tile)) {
                        Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.accent))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.padding(end = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (s.totalBytes > 0UL) "${formatSize(s.doneBytes)} of ${formatSize(s.totalBytes)}" else "${s.doneItems} of ${s.totalItems} items",
                        color = c.text2, style = MaterialTheme.typography.labelMedium,
                    )
                    val rate = s.bytesPerSec
                    val left = s.etaSecs
                    val tail = buildList {
                        if (s.state == JobState.PAUSED) add("Paused")
                        else {
                            if (rate != null && s.kind != JobKind.DELETE) add("${formatSize(rate.toLong().toULong())}/s")
                            if (left != null) add(eta(left))
                        }
                    }.joinToString(" · ")
                    Text(tail, color = c.text2, style = MaterialTheme.typography.labelMedium)
                }
                if (s.history.isNotEmpty() && s.kind != JobKind.DELETE && !Prefs.light) {
                    Spacer(Modifier.height(8.dp))
                    Sparkline(s.history, Modifier.padding(end = 8.dp).fillMaxWidth().height(22.dp))
                }
            }
        }
    }
}

/** "3 items are already here": replace, keep both, skip, or cancel. */
@Composable
fun ConflictDialog(items: List<ConflictInfo>, onChoose: (ConflictPolicy) -> Unit, onCancel: () -> Unit) {
    val c = Rf.colors
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = c.card,
        title = { Text(if (items.size == 1) "“${items[0].name}” is already here" else "${items.size} items are already here") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in items.take(3)) {
                    Column {
                        Text(i.name, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val there = if (i.dstIsDir) "folder" else formatSize(i.dstSize)
                        val here = if (i.srcIsDir) "folder" else formatSize(i.srcSize)
                        Text(
                            "In the folder: $there, ${formatDate(i.dstModifiedMs)}\nComing in: $here, ${formatDate(i.srcModifiedMs)}",
                            color = c.text3, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (items.size > 3) Text("and ${items.size - 3} more", color = c.text3, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = { onChoose(ConflictPolicy.KEEP_BOTH) }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentText),
                ) { Text("Keep both") }
                OutlinedButton(onClick = { onChoose(ConflictPolicy.REPLACE) }, modifier = Modifier.fillMaxWidth()) { Text("Replace", color = c.text) }
                OutlinedButton(onClick = { onChoose(ConflictPolicy.SKIP) }, modifier = Modifier.fillMaxWidth()) { Text("Skip", color = c.text) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel", color = c.text2) } },
    )
}
