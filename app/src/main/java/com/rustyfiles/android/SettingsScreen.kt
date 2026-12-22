package com.rustyfiles.android

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.Coil
import uniffi.rf_android.SortColumn

/** The same choices as the desktop app's Settings: a theme, an accent, sizes, where to start, what to ask. */
@Composable
fun SettingsScreen(vm: BrowserViewModel, onClose: () -> Unit) {
    val c = Rf.colors
    val ctx = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark = when (Look.mode) { 1 -> true; 2 -> false; else -> systemDark }
    BackHandler { onClose() }

    // "Try the file picker": the same screen other apps get when they ask for a file
    var tried by remember { mutableStateOf<String?>(null) }
    val tryPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val n = r.data?.clipData?.itemCount ?: if (r.data?.data != null) 1 else 0
            tried = if (n == 1) "The picker returned 1 file" else "The picker returned $n files"
        } else tried = "Nothing was picked"
    }

    Column(Modifier.fillMaxSize().background(c.content)) {
        Row(
            Modifier.fillMaxWidth().background(c.window).statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = c.text) }
            Text("Settings", color = c.text, style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(
            Modifier.weight(1f).navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item {
                Group("Appearance") {
                    Label("Theme")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (t in Themes.all) ThemeCard(t, t.id == Look.themeId, dark) { Look.setTheme(t.id) }
                    }
                    Label("Mode")
                    Segmented(listOf("Phone's", "Dark", "Light"), Look.mode) { Look.setMode(it) }
                    Toggle("Pure black in dark mode", "For OLED screens", Look.black) { Look.setBlack(it) }
                    Label("Accent colour")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val own = Themes.resolve(Look.themeId, dark, null, false).accent
                        Swatch(Color(own), Look.accent == null, "Theme") { Look.setAccent(null) }
                        for ((name, col) in Themes.accents) Swatch(Color(col), Look.accent == col, name) { Look.setAccent(col) }
                    }
                }
            }
            item {
                Group("Layout") {
                    StepSlider("List row size", Look.rowSize) { Look.setRowSize(it) }
                    StepSlider("Grid tile size", Look.gridSize) { Look.setGridSize(it) }
                    Toggle("Grid view", "Folders open as tiles", Prefs.grid) { if (it != Prefs.grid) Prefs.toggleGrid() }
                    Toggle("Folders first", null, Prefs.foldersFirst) { if (it != Prefs.foldersFirst) { Prefs.toggleFoldersFirst(); vm.pane.rearrange() } }
                    Toggle("Show hidden files", null, Prefs.showHidden) { if (it != Prefs.showHidden) { Prefs.toggleHidden(); vm.pane.rearrange() } }
                    Label("Sort new folders by")
                    Segmented(listOf("Name", "Date", "Size", "Type"), when (Prefs.column) { SortColumn.NAME -> 0; SortColumn.MODIFIED -> 1; SortColumn.SIZE -> 2; else -> 3 }) {
                        Prefs.sortBy(when (it) { 0 -> SortColumn.NAME; 1 -> SortColumn.MODIFIED; 2 -> SortColumn.SIZE; else -> SortColumn.KIND })
                        vm.pane.rearrange()
                    }
                }
            }
            item {
                Group("Behaviour") {
                    Label("When the app opens")
                    Segmented(listOf("Home", "Internal storage", "Where I left off"), Look.startIn) { Look.setStartIn(it) }
                    Toggle("Open pictures, videos and music here", "Off: they open in another app", Look.viewerForMedia) { Look.setViewerForMedia(it) }
                    Toggle("Ask before deleting", "Android has no Recycle Bin", Look.confirmDelete) { Look.setConfirmDelete(it) }
                    Toggle("Light mode", "For slow phones: smaller pictures, fewer animations", Prefs.light) { if (it != Prefs.light) Prefs.toggleLight() }
                }
            }
            item {
                Group("File picker") {
                    Text(
                        "When another app asks for a file (to upload or attach), pick “rustyfiles” in the list that appears. " +
                            "It opens a small, quick screen of its own, made for phones with little memory.",
                        color = c.text2, style = MaterialTheme.typography.bodyMedium,
                    )
                    Label("Starts with")
                    Segmented(listOf("What was asked", "Recent", "Folders"), Look.pickerStart) { Look.setPickerStart(it) }
                    Button(
                        onClick = {
                            tryPicker.launch(
                                Intent(ctx, com.rustyfiles.android.picker.PickerActivity::class.java)
                                    .setAction(Intent.ACTION_GET_CONTENT).setType("*/*")
                                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = c.card, contentColor = c.text),
                        border = BorderStroke(1.dp, c.border),
                    ) { Text("Try the file picker") }
                    tried?.let { Text(it, color = c.accent, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            item {
                Group("Storage") {
                    Button(
                        onClick = { Coil.imageLoader(ctx).memoryCache?.clear(); vm.say("Picture cache cleared") },
                        colors = ButtonDefaults.buttonColors(containerColor = c.card, contentColor = c.text),
                        border = BorderStroke(1.dp, c.border),
                    ) { Text("Clear the picture cache") }
                }
            }
            item {
                Group("Updates") {
                    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
                    Toggle("Check for updates automatically", "Once a day at most, when the app opens", Look.autoUpdateCheck) { Look.setAutoUpdateCheck(it) }
                    Button(
                        onClick = { vm.checkForUpdates(manual = true) },
                        colors = ButtonDefaults.buttonColors(containerColor = c.card, contentColor = c.text),
                        border = BorderStroke(1.dp, c.border),
                    ) { Text("Check now (installed: $version)") }
                    if (!UpdateChecker.checkedBuildHasStableSigning) {
                        Text(
                            "This build has no release signing key, so it cannot install an update over itself " +
                                "(see keystore.properties / scripts/make-release-key.sh). It can still tell you " +
                                "one is out.",
                            color = c.danger, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            item {
                Group("About") {
                    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
                    Text("rustyfiles for Android $version", color = c.text, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "An unofficial port of rustyfiles by Özer Güzel (MIT). The file engine is the desktop app's own.",
                        color = c.text2, style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/gelenmedya/rustyfiles")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text("The original project", color = c.accent) }
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    val c = Rf.colors
    Column {
        Text(title, Modifier.padding(start = 4.dp, bottom = 10.dp), color = c.text2, fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Surface(shape = RoundedCornerShape(22.dp), color = c.card, border = BorderStroke(1.dp, c.border), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = Rf.colors.text3, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun Toggle(title: String, hint: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    val c = Rf.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChange(!on) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.text, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(hint, color = c.text3, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = on, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.accentText))
    }
}

@Composable
private fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = Rf.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.tile).padding(4.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) c.window else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 10.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) c.text else c.text3, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StepSlider(title: String, value: Int, onChange: (Int) -> Unit) {
    val c = Rf.colors
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(title, Modifier.weight(1f), color = c.text, style = MaterialTheme.typography.bodyLarge)
            Text(Look.rowSizeNames[value], color = c.text3, style = MaterialTheme.typography.bodyMedium)
        }
        Slider(
            value = value.toFloat(), onValueChange = { onChange(it.toInt().coerceIn(0, 4)) },
            valueRange = 0f..4f, steps = 3,
            colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.tile, activeTickColor = c.accentText, inactiveTickColor = c.text3),
        )
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, name: String, onClick: () -> Unit) {
    val c = Rf.colors
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(color)
            .border(if (selected) 3.dp else 1.dp, if (selected) c.text else c.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Rounded.Check, name, Modifier.size(20.dp), tint = if (color.luminanceIsHigh()) Color(0xFF1A1208) else Color.White)
    }
}

private fun Color.luminanceIsHigh(): Boolean = (0.299f * red + 0.587f * green + 0.114f * blue) > 0.6f

/** A small picture of a theme: its window, its content area, an accent bar and lines of text. */
@Composable
private fun ThemeCard(t: ThemeDef, selected: Boolean, dark: Boolean, onClick: () -> Unit) {
    val c = Rf.colors
    val p = if (dark) t.dark else t.light
    Column(
        Modifier.width(96.dp).clip(RoundedCornerShape(16.dp)).background(Color(p.window))
            .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(10.dp)).background(Color(p.content)).padding(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.width(34.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(p.accent)))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(p.card)))
                Box(Modifier.fillMaxWidth(0.7f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(p.card)))
            }
        }
        Text(t.name, Modifier.padding(top = 6.dp), color = Color(p.text), fontSize = 12.sp, maxLines = 1, fontWeight = FontWeight.Medium)
    }
}
