package com.rustyfiles.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import uniffi.rf_android.formatSize

/**
 * "A newer version is out" → Download → (one tap in the system's own installer). Shown once per
 * version the person has not dismissed; "Skip this version" silences it for good.
 */
@Composable
fun UpdateDialog(vm: BrowserViewModel) {
    val c = Rf.colors
    val rel = vm.updateAvailable ?: return
    val ready = vm.updateReady

    LaunchedEffect(ready) { if (ready != null) vm.installDownloadedUpdate() }

    AlertDialog(
        onDismissRequest = { if (!vm.updateDownloading) vm.dismissUpdate() },
        containerColor = c.card,
        title = { Text("rustyfiles ${rel.version} is out") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!UpdateChecker.checkedBuildHasStableSigning) {
                    Text(
                        "This copy was not built with a release signing key, so Android will refuse to install " +
                            "an update over it. Uninstall first, then install the new version instead.",
                        color = c.danger, style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (rel.notes.isNotBlank()) {
                    Text(
                        rel.notes.trim(), color = c.text2, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
                    )
                }
                when {
                    vm.updateDownloading -> {
                        LinearProgressIndicator(
                            progress = { vm.updateProgress }, modifier = Modifier.fillMaxWidth(),
                            color = c.accent, trackColor = c.tile,
                        )
                        Text("Downloading… ${(vm.updateProgress * 100).toInt()}%", color = c.text2, style = MaterialTheme.typography.labelMedium)
                    }
                    ready != null -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.height(16.dp), color = c.accent, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Opening the installer…", color = c.text2, style = MaterialTheme.typography.labelMedium)
                    }
                    vm.updateError != null -> Text(vm.updateError.orEmpty(), color = c.danger, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (!vm.updateDownloading) {
                Button(
                    onClick = { if (ready != null) vm.installDownloadedUpdate() else vm.downloadUpdate() },
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentText),
                ) { Text(if (ready != null) "Install" else "Download", fontWeight = FontWeight.SemiBold) }
            }
        },
        dismissButton = {
            if (!vm.updateDownloading) Row {
                TextButton(onClick = { vm.skipThisUpdate() }) { Text("Skip this version", color = c.text3) }
                TextButton(onClick = { vm.dismissUpdate() }) { Text("Later", color = c.text2) }
            }
        },
    )
}
