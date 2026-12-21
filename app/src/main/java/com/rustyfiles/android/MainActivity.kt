package com.rustyfiles.android

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.Coil
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.decode.SvgDecoder
import coil.memory.MemoryCache
import uniffi.rf_android.initRuntime
import uniffi.rf_android.setEnglish

class MainActivity : ComponentActivity() {
    private val vm: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Nearby.init(this)
        enableEdgeToEdge()
        Prefs.init(applicationContext)
        Look.init(applicationContext)
        // the shared Rust crates have Turkish source texts: ask for the English words
        setEnglish(true)
        // fewer worker threads and a smaller copy buffer on a phone that says it is low on memory
        initRuntime(Prefs.detectedLow)
        val low = Prefs.detectedLow
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .components {
                    add(VideoFrameDecoder.Factory())
                    add(SvgDecoder.Factory())
                    // animated GIF and WebP in the viewer
                    if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
                }
                .memoryCache { MemoryCache.Builder(this).maxSizePercent(if (low) 0.08 else 0.2).build() }
                .allowRgb565(low)
                .bitmapConfig(if (low) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
                .crossfade(false)
                .build()
        )
        setContent { RustyTheme { Root() } }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) Coil.imageLoader(this).memoryCache?.clear()
    }

    override fun onStart() {
        super.onStart()
        Nearby.setForeground(true)
    }

    override fun onStop() {
        // a phone short of memory may close the app in the background: remember where the tabs were
        vm.saveState()
        Nearby.setForeground(false)
        super.onStop()
    }
}

@Composable
private fun Root() {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(Storage.hasAccess(ctx)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = Storage.hasAccess(ctx)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (granted) BrowserScreen() else AccessScreen { granted = Storage.hasAccess(ctx) }
        NearbyHost()
    }
}

@Composable
private fun AccessScreen(onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val c = Rf.colors
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(88.dp).clip(RoundedCornerShape(26.dp)).background(c.card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Folder, null, Modifier.size(48.dp), tint = c.accent)
        }
        Spacer(Modifier.height(24.dp))
        Wordmark(size = 30)
        Spacer(Modifier.height(12.dp))
        Text(
            "To show your files, rustyfiles needs access to the phone's storage.",
            textAlign = TextAlign.Center, color = c.text2, style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Nothing leaves the device: no account, no ads, no tracking.",
            textAlign = TextAlign.Center, color = c.text3, style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentText),
            shape = RoundedCornerShape(16.dp),
            onClick = {
                if (Build.VERSION.SDK_INT >= 30) {
                    try {
                        ctx.startActivity(Storage.settingsIntent(ctx))
                    } catch (e: ActivityNotFoundException) {
                        ctx.startActivity(Storage.settingsFallbackIntent())
                    }
                } else {
                    legacy.launch(
                        arrayOf(
                            android.Manifest.permission.READ_EXTERNAL_STORAGE,
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        )
                    )
                }
            },
        ) { Text("Allow access", modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) }
    }
}

/** "rusty" in the text colour, "files" in the ember of the logo, as the desktop app writes its name. */
@Composable
fun Wordmark(size: Int = 22) {
    val c = Rf.colors
    Row {
        Text("rusty", color = c.text, fontSize = size.sp, fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
        Text("files", color = c.accent, fontSize = size.sp, fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
    }
}
