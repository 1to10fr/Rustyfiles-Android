package com.rustyfiles.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.rf_android.ArchiveFormat
import uniffi.rf_android.FileItem
import uniffi.rf_android.archiveEncrypts
import uniffi.rf_android.folderSize
import uniffi.rf_android.formatDate
import uniffi.rf_android.formatSize
import java.io.File

@Composable
fun TextDialog(
    title: String, initial: String, label: String, confirm: String,
    onDismiss: () -> Unit,
    password: Boolean = false,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true, label = { Text(label) },
                visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onConfirm(text.trim()) }),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun CompressDialog(onDismiss: () -> Unit, onConfirm: (ArchiveFormat, String?) -> Unit) {
    val formats = listOf(
        ArchiveFormat.ZIP to "ZIP",
        ArchiveFormat.SEVEN_Z to "7z",
        ArchiveFormat.TAR_ZST to "tar.zst",
        ArchiveFormat.TAR_GZ to "tar.gz",
    )
    var format by remember { mutableStateOf(ArchiveFormat.ZIP) }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Compress") },
        text = {
            Column {
                for ((f, name) in formats) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = format == f, onClick = { format = f })
                        Text(name)
                    }
                }
                if (archiveEncrypts(format)) {
                    OutlinedTextField(
                        value = password, onValueChange = { password = it }, singleLine = true,
                        label = { Text("Password (optional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(format, if (archiveEncrypts(format)) password.ifEmpty { null } else null) }) { Text("Compress") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val previewable = setOf("txt", "md", "log", "csv", "tsv", "ini", "cfg", "conf", "json", "xml", "html", "css", "js", "ts",
    "kt", "java", "py", "rs", "c", "h", "cpp", "go", "toml", "yaml", "yml", "sh", "gradle", "sql")

/** Space-bar style preview (a picture, or the start of a text file) with the item's properties. */
@Composable
fun InfoDialog(path: String, item: FileItem, inArchive: Boolean, onDismiss: () -> Unit, onOpen: (() -> Unit)?) {
    val size by produceState<String?>(null, path) {
        value = when {
            !item.isDir -> formatSize(item.size)
            inArchive -> null
            else -> withContext(Dispatchers.IO) { formatSize(folderSize(path)) }
        }
    }
    val text by produceState<String?>(null, path) {
        value = if (!inArchive && !item.isDir && item.ext in previewable && item.size < 5_000_000u) {
            withContext(Dispatchers.IO) {
                runCatching { File(path).bufferedReader().use { r -> CharArray(4000).let { b -> String(b, 0, maxOf(0, r.read(b))) } } }.getOrNull()
            }
        } else null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name, maxLines = 2) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!inArchive && kindOf(item) == Kind.IMAGE) {
                    AsyncImage(
                        model = File(path), contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                    )
                }
                text?.let {
                    Text(it, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()))
                }
                Prop("Size", size ?: if (item.isDir) "Calculating…" else "")
                Prop("Modified", formatDate(item.modifiedMs))
                if (item.createdMs != 0L) Prop("Created", formatDate(item.createdMs))
                Prop("Where", if (inArchive) path else File(path).parent.orEmpty())
            }
        },
        confirmButton = { if (onOpen != null) TextButton(onClick = onOpen) { Text("Open with…") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun Prop(name: String, value: String) {
    Column {
        Text(name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
