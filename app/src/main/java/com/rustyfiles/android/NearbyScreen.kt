package com.rustyfiles.android

import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uniffi.rf_android.FerryPeer
import uniffi.rf_android.FerryVisibility

/** Prompts that must show wherever the user is: an offer to accept, a pairing code, a toast. */
@Composable
fun NearbyHost() {
    val ctx = LocalContext.current
    Nearby.toast?.let { msg ->
        LaunchedEffect(msg) {
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
            if (Nearby.toast == msg) Nearby.toast = null
        }
    }
    // one offer at a time, oldest first
    Nearby.offers.firstOrNull()?.let { o ->
        AlertDialog(
            onDismissRequest = { Nearby.reject(o) },
            title = { Text("${o.fromName} wants to send you") },
            text = {
                val what = if (o.names.size == 1) o.names[0] else "${o.fileCount} files"
                Text("$what · ${Formatter.formatShortFileSize(ctx, o.totalBytes.toLong())}\nIt will be saved in Downloads/rustyfiles.")
            },
            confirmButton = { TextButton({ Nearby.accept(o) }) { Text("Accept") } },
            dismissButton = { TextButton({ Nearby.reject(o) }) { Text("Decline") } },
        )
    }
    Nearby.pairing?.let { (_, code) ->
        AlertDialog(
            onDismissRequest = { Nearby.confirmPairing(false) },
            title = { Text("Pair with this device") },
            text = { Text("Check that the other device shows the same code:\n\n$code") },
            confirmButton = { TextButton({ Nearby.confirmPairing(true) }) { Text("It matches") } },
            dismissButton = { TextButton({ Nearby.confirmPairing(false) }) { Text("Cancel") } },
        )
    }
}

@Composable
fun NearbyScreen(paths: List<String>, onClose: () -> Unit) {
    val c = Rf.colors
    val ctx = LocalContext.current
    BackHandler(onBack = onClose)
    val peers = Nearby.peers
    val jobs = Nearby.jobs
    var address by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = c.content) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Text("Nearby", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = c.text)
                IconButton({ Nearby.refresh() }) { Icon(Icons.Rounded.Refresh, "Look again") }
            }
            LazyColumn(
                Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Surface(shape = RoundedCornerShape(20.dp), color = c.card, border = BorderStroke(1.dp, c.border)) {
                        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("This device", style = MaterialTheme.typography.labelMedium, color = c.text2)
                                    Text(Nearby.deviceName, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton({ renaming = true }) { Text("Rename") }
                            }
                            Text("Visible to", style = MaterialTheme.typography.labelMedium, color = c.text2)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((v, label) in listOf(FerryVisibility.OFF to "No one", FerryVisibility.TRUSTED to "Paired", FerryVisibility.EVERYONE to "Everyone")) {
                                    FilterChip(Nearby.visibility == v, { Nearby.setVisibilityTo(v) }, { Text(label) })
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Receive while the app is open", color = c.text)
                                    Text("Off: you only receive while this screen is open.", style = MaterialTheme.typography.bodySmall, color = c.text2)
                                }
                                Switch(Nearby.receive, { Nearby.enableReceive(it) })
                            }
                            Nearby.discoveryProblem?.let {
                                Text("Finding devices isn’t working on this network ($it). You can still send to an address.", style = MaterialTheme.typography.bodySmall, color = c.danger)
                            }
                        }
                    }
                }
                item {
                    Text(
                        if (paths.isEmpty()) "Devices nearby" else "Send ${if (paths.size == 1) java.io.File(paths[0]).name else "${paths.size} items"} to…",
                        Modifier.padding(top = 8.dp, start = 4.dp), style = MaterialTheme.typography.titleSmall, color = c.text2,
                    )
                }
                if (peers.isEmpty()) {
                    item {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (Nearby.running) CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp, color = c.accent)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                if (Nearby.running) "Looking for rustyfiles on this Wi‑Fi…\nThe other device must be open and visible." else "Starting…",
                                color = c.text2, style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                items(peers, key = { it.id }) { p ->
                    PeerRow(p, canSend = paths.isNotEmpty()) {
                        if (paths.isEmpty()) Toast.makeText(ctx, "Select files in the browser, then tap Nearby", Toast.LENGTH_SHORT).show()
                        else Nearby.send(p, paths)
                    }
                }
                if (paths.isNotEmpty() && Nearby.discoveryProblem != null) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(address, { address = it }, Modifier.weight(1f), singleLine = true, label = { Text("Address, e.g. 192.168.1.20:4000") })
                            TextButton({ Nearby.sendToAddress(address, paths) }, enabled = address.isNotBlank()) { Text("Send") }
                        }
                    }
                }
                if (jobs.isNotEmpty()) {
                    item {
                        Row(Modifier.padding(top = 12.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Transfers", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = c.text2)
                            if (jobs.any { it.state != 0 }) TextButton({ Nearby.clearFinished() }) { Text("Clear") }
                        }
                    }
                    items(jobs, key = { it.id }) { j -> JobRow(j) }
                }
            }
        }
    }

    if (renaming) {
        var name by remember { mutableStateOf(Nearby.deviceName) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Device name") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton({ Nearby.rename(name); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PeerRow(p: FerryPeer, canSend: Boolean, onClick: () -> Unit) {
    val c = Rf.colors
    Surface(shape = RoundedCornerShape(16.dp), color = c.card, border = BorderStroke(1.dp, c.border), modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (p.os == "android" || p.os == "ios") Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer, null, tint = c.accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, color = c.text, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (p.trusted) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Verified, "Paired", Modifier.width(16.dp).height(16.dp), tint = c.accent) }
                }
                val speed = if (p.linkMbps > 0u) " · ${p.linkMbps} Mbps" else ""
                Text("${p.os}$speed${if (canSend) " · tap to send" else ""}", style = MaterialTheme.typography.bodySmall, color = c.text2)
            }
            if (!p.trusted) TextButton({ Nearby.pair(p) }) { Text("Pair") }
            else TextButton({ Nearby.forget(p) }) { Text("Forget") }
        }
    }
}

@Composable
private fun JobRow(j: NearbyJob) {
    val c = Rf.colors
    val ctx = LocalContext.current
    Surface(shape = RoundedCornerShape(16.dp), color = c.card, border = BorderStroke(1.dp, c.border), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(j.title, Modifier.weight(1f), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (j.state == 0) IconButton({ Nearby.cancel(j) }, Modifier.width(32.dp).height(32.dp)) { Icon(Icons.Rounded.Close, "Cancel") }
            }
            when (j.state) {
                0 -> {
                    if (j.total > 0) LinearProgressIndicator(progress = { (j.done.toFloat() / j.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(), color = c.accent)
                    else LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent)
                    if (j.total > 0) Text("${Formatter.formatShortFileSize(ctx, j.done)} of ${Formatter.formatShortFileSize(ctx, j.total)}", style = MaterialTheme.typography.bodySmall, color = c.text2)
                }
                1 -> Text(if (j.incoming) "Received" else "Sent", style = MaterialTheme.typography.bodySmall, color = c.accent)
                else -> Text(j.note ?: "Failed", style = MaterialTheme.typography.bodySmall, color = c.danger)
            }
        }
    }
}
