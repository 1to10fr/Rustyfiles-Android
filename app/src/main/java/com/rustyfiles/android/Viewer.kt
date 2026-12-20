package com.rustyfiles.android

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Html
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.text.HtmlCompat
import androidx.core.view.WindowCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.imageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.rf_android.formatDate
import uniffi.rf_android.formatSize
import uniffi.rf_android.readDocument
import uniffi.rf_android.readTextPreview
import java.io.File

/** One thing the viewer can show. */
class ViewerItem(val path: String, val name: String, val kind: Kind, val size: Long)

/** The viewer's pages (the pictures and videos of a folder, or one document) and where it opens. */
class ViewerState(val items: List<ViewerItem>, val start: Int)

private val Ink = Color(0xFF0B0B0C)

/**
 * The full-screen preview: swipe through the pictures and videos of the folder, pinch and double-tap to
 * zoom, play videos and music, read PDFs, text, code and documents. Neighbouring pictures are decoded
 * ahead so a swipe lands on a finished picture.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ViewerScreen(state: ViewerState, vm: BrowserViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val c = Rf.colors
    val pager = rememberPagerState(initialPage = state.start.coerceIn(0, state.items.lastIndex)) { state.items.size }
    var chrome by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf<ViewerItem?>(null) }
    val current = state.items[pager.currentPage.coerceIn(0, state.items.lastIndex)]
    val bound = viewerBound()

    BackHandler { onClose() }

    // light status-bar icons over the dark page, put back when the viewer closes
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val before = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) controller.isAppearanceLightStatusBars = before }
    }

    // decode the pictures next to this one ahead (one each side on a slow phone, two on others)
    val ahead = if (Prefs.light) 1 else 2
    LaunchedEffect(pager.currentPage) {
        for (d in -ahead..ahead) {
            if (d == 0) continue
            val next = state.items.getOrNull(pager.currentPage + d) ?: continue
            if (next.kind == Kind.IMAGE) ctx.imageLoader.enqueue(imageRequest(ctx, next.path, bound))
        }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = if (Prefs.light) 0 else 1,
            key = { state.items[it].path },
        ) { page ->
            val item = state.items[page]
            val active = page == pager.currentPage
            when (item.kind) {
                Kind.IMAGE -> ZoomableImage(item.path) { chrome = !chrome }
                Kind.VIDEO -> MediaPage(item, audio = false, active = active) { chrome = it }
                Kind.AUDIO -> MediaPage(item, audio = true, active = active) { chrome = true }
                Kind.PDF -> PdfPage(item.path) { chrome = !chrome }
                Kind.TEXT, Kind.CODE -> TextPage(item.path) { chrome = !chrome }
                else -> DocPage(item.path) { chrome = !chrome }
            }
        }

        if (chrome) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(current.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    val pos = if (state.items.size > 1) "${pager.currentPage + 1} / ${state.items.size}  ·  " else ""
                    Text(pos + formatSize(current.size.toULong()), color = Color(0xFFCFCDCA), style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = { Intents.share(ctx, listOf(current.path))?.let { vm.say(it) } }) {
                    Icon(Icons.Rounded.Share, "Share", tint = Color.White)
                }
                IconButton(onClick = { Intents.view(ctx, current.path)?.let { vm.say(it) } }) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open with", tint = Color.White)
                }
                IconButton(onClick = { info = current }) { Icon(Icons.Rounded.Info, "Properties", tint = Color.White) }
            }
        }
    }

    info?.let { i ->
        val f = File(i.path)
        AlertDialog(
            onDismissRequest = { info = null },
            containerColor = c.card,
            title = { Text(i.name, maxLines = 2) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Prop2("Size", formatSize(i.size.toULong()))
                    Prop2("Modified", formatDate(f.lastModified()))
                    Prop2("Where", f.parent.orEmpty())
                }
            },
            confirmButton = { TextButton(onClick = { info = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun Prop2(name: String, value: String) {
    Column {
        Text(name, style = MaterialTheme.typography.labelSmall, color = Rf.colors.text3)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Rf.colors.text)
    }
}

// ---- pictures --------------------------------------------------------------------------------

/** The longest side a picture is decoded at: enough to zoom into, not the whole camera file. */
@Composable
private fun viewerBound(): Int {
    val dm = LocalContext.current.resources.displayMetrics
    val screen = maxOf(dm.widthPixels, dm.heightPixels)
    return if (Prefs.light) minOf(screen, 1400) else minOf(screen * 2, 3000)
}

private fun imageRequest(ctx: android.content.Context, path: String, bound: Int): ImageRequest =
    ImageRequest.Builder(ctx)
        .data(File(path))
        .size(Size(bound, bound))
        .crossfade(false)
        // the list's own small thumbnail shows at once while the big one decodes
        .placeholderMemoryCacheKey("thumb:$path")
        .build()

@Composable
private fun ZoomableImage(path: String, onTap: () -> Unit) {
    val ctx = LocalContext.current
    val bound = viewerBound()
    var scale by remember(path) { mutableFloatStateOf(1f) }
    var offset by remember(path) { mutableStateOf(Offset.Zero) }
    val request = remember(path, bound) { imageRequest(ctx, path, bound) }

    fun clamp(o: Offset, s: Float, w: Float, h: Float): Offset {
        val mx = (w * (s - 1f)) / 2f
        val my = (h * (s - 1f)) / 2f
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    Box(
        Modifier.fillMaxSize()
            // a pinch, or a drag while zoomed, is ours; a drag at 1x is left for the pager
            .pointerInput(path) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size >= 2 || scale > 1.01f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val s = (scale * zoom).coerceIn(1f, 6f)
                            scale = s
                            offset = clamp(offset + pan, s, size.width.toFloat(), size.height.toFloat())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale < 1.02f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                }
            }
            .pointerInput(path) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { p ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            val s = 2.5f
                            // zoom towards the tapped point
                            val c = Offset(size.width / 2f, size.height / 2f)
                            scale = s
                            offset = clamp((c - p) * (s - 1f), s, size.width.toFloat(), size.height.toFloat())
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
        )
    }
}

// ---- video and music -------------------------------------------------------------------------

/**
 * A video or a piece of music. Only the page you are on holds a player: the pages next to it show
 * the first frame, so swiping stays smooth and a slow phone is not decoding three videos.
 */
@AndroidOptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun MediaPage(item: ViewerItem, audio: Boolean, active: Boolean, onChrome: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var firstFrame by remember(item.path) { mutableStateOf(false) }
    var failed by remember(item.path) { mutableStateOf<String?>(null) }
    // a page that is left drops its player: show the first frame again when it comes back
    LaunchedEffect(active) { if (!active) firstFrame = false }

    Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
        if (audio) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Box(
                    Modifier.size(160.dp).clip(RoundedCornerShape(40.dp)).background(Rf.colors.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.MusicNote, null, Modifier.size(84.dp), tint = Rf.colors.accent) }
                Spacer(Modifier.height(20.dp))
                Text(item.name, color = Color.White, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        } else if (!firstFrame) {
            // the first frame (the list's own thumbnail where there is one) until the player draws
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(File(item.path)).placeholderMemoryCacheKey("thumb:${item.path}").build(),
                contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
            )
        }

        if (active) {
            val player = remember(item.path) {
                val lc = if (Prefs.light) {
                    DefaultLoadControl.Builder().setBufferDurationsMs(2_000, 8_000, 500, 1_000).build()
                } else {
                    DefaultLoadControl.Builder().setBufferDurationsMs(5_000, 30_000, 800, 2_000).build()
                }
                ExoPlayer.Builder(ctx, DefaultRenderersFactory(ctx).setEnableDecoderFallback(true))
                    .setLoadControl(lc)
                    .build()
                    .apply {
                        setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(File(item.path))))
                        playWhenReady = true
                        prepare()
                    }
            }
            DisposableEffect(player) {
                val l = object : Player.Listener {
                    override fun onRenderedFirstFrame() { firstFrame = true }
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        failed = "This file cannot be played here. Try “Open with…”."
                    }
                }
                player.addListener(l)
                onDispose {
                    player.removeListener(l)
                    player.release()
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    PlayerView(context).apply {
                        this.player = player
                        useController = true
                        setShowBuffering(if (Prefs.light) PlayerView.SHOW_BUFFERING_NEVER else PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        setShutterBackgroundColor(AColor.TRANSPARENT)
                        setBackgroundColor(AColor.TRANSPARENT)
                        if (audio) {
                            controllerShowTimeoutMs = 0
                            controllerHideOnTouch = false
                        } else {
                            controllerShowTimeoutMs = 2500
                        }
                        setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> onChrome(v == View.VISIBLE) })
                    }
                },
                update = { it.player = player },
            )
        }
        failed?.let { Text(it, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp)) }
    }
}

// ---- PDF -------------------------------------------------------------------------------------

/** One open PDF. Every use of the renderer, including closing it, goes through [lock], so a page that is
 *  still being drawn natively is never pulled out from under it (that was the crash). */
private class PdfDoc(val renderer: PdfRenderer, val fd: ParcelFileDescriptor) {
    val lock = Mutex()
    @Volatile var closed = false
}

@Composable
private fun PdfPage(path: String, onTap: () -> Unit) {
    val dm = LocalContext.current.resources.displayMetrics
    val width = minOf(dm.widthPixels, if (Prefs.light) 900 else 1400)
    // a page is never taller than this many pixels, whatever its shape, so no bitmap gets out of hand
    val maxHeight = if (Prefs.light) 3000 else 4500
    val opened by produceState<Result<PdfDoc>?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val fd = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
                try { PdfDoc(PdfRenderer(fd), fd) } catch (t: Throwable) { runCatching { fd.close() }; throw t }
            }
        }
    }
    val doc = opened?.getOrNull()
    DisposableEffect(doc) {
        onDispose {
            if (doc != null) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    doc.lock.withLock {
                        doc.closed = true
                        runCatching { doc.renderer.close() }
                        runCatching { doc.fd.close() }
                    }
                }
            }
        }
    }
    if (doc == null) {
        val failed = opened?.exceptionOrNull()
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onTap() } }, contentAlignment = Alignment.Center) {
            Text(
                when {
                    opened == null -> "Opening…"
                    failed is SecurityException -> "This PDF is password protected.\nUse “Open with…” for an app that can unlock it."
                    else -> "This PDF can’t be shown here.\nUse “Open with…” for another app."
                },
                Modifier.padding(24.dp), color = Color(0xFFCFCDCA), textAlign = TextAlign.Center,
            )
        }
        return
    }
    val pages = remember(doc) { List(doc.renderer.pageCount) { it } }
    LazyColumn(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onTap() } },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Spacer(Modifier.statusBarsPadding().height(56.dp)) }
        itemsIndexed(pages, key = { _, i -> i }) { _, index ->
            val bmp by produceState<Result<Bitmap>?>(null, index) {
                value = withContext(Dispatchers.IO) {
                    doc.lock.withLock {
                        if (doc.closed) return@withLock Result.failure(IllegalStateException("closed"))
                        runCatching {
                            doc.renderer.openPage(index).use { page ->
                                val pw = page.width.coerceAtLeast(1)
                                val ph = page.height.coerceAtLeast(1)
                                var w = width
                                var h = (w.toLong() * ph / pw).toInt().coerceAtLeast(1)
                                if (h > maxHeight) { w = (w.toLong() * maxHeight / h).toInt().coerceAtLeast(1); h = maxHeight }
                                // the renderer only draws into ARGB_8888
                                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                b.eraseColor(AColor.WHITE)
                                page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                b
                            }
                        }
                    }
                }
            }
            val b = bmp?.getOrNull()
            if (b != null) {
                Image(b.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            } else {
                Box(Modifier.fillMaxWidth().height(420.dp).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                    if (bmp == null) CircularProgressIndicator(color = Rf.colors.accent)
                    else Text("Page ${index + 1} can’t be drawn", color = Color(0xFFCFCDCA))
                }
            }
        }
        item { Spacer(Modifier.navigationBarsPadding().height(24.dp)) }
    }
}

// ---- text, code and documents ----------------------------------------------------------------

@Composable
private fun TextPage(path: String, onTap: () -> Unit) {
    val limit = if (Prefs.light) 128L * 1024 else 512L * 1024
    val result by produceState<Result<uniffi.rf_android.TextPreview>?>(null, path) {
        value = withContext(Dispatchers.IO) { runCatching { readTextPreview(path, limit.toULong()) } }
    }
    val r = result
    Box(Modifier.fillMaxSize().background(Rf.colors.content).pointerInput(Unit) { detectTapGestures { onTap() } }) {
        when {
            r == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Rf.colors.accent)
            r.isFailure -> Text(Errors.describe(r.exceptionOrNull()!!), Modifier.align(Alignment.Center).padding(24.dp), color = Rf.colors.danger)
            r.getOrNull()!!.binary -> Text("This is a binary file.\nUse “Open with…” for an app that knows it.", Modifier.align(Alignment.Center).padding(24.dp), color = Rf.colors.text2, textAlign = TextAlign.Center)
            else -> {
                val p = r.getOrNull()!!
                val lines = remember(p) { p.text.lines().take(20_000) }
                LazyColumn(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp, top = 76.dp, bottom = 40.dp)) {
                    itemsIndexed(lines) { _, line ->
                        Text(line.ifEmpty { " " }, color = Rf.colors.text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, softWrap = false)
                    }
                    if (p.truncated) item { Text("— shown up to ${formatSize(limit.toULong())} of ${formatSize(p.size)} —", color = Rf.colors.text3, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp)) }
                }
            }
        }
    }
}

@Composable
private fun DocPage(path: String, onTap: () -> Unit) {
    val result by produceState<Result<String>?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val d = readDocument(path)
                if (d.isHtml) HtmlCompat.fromHtml(d.text, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim() else d.text
            }
        }
    }
    val r = result
    Box(Modifier.fillMaxSize().background(Rf.colors.content).pointerInput(Unit) { detectTapGestures { onTap() } }) {
        when {
            r == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Rf.colors.accent)
            r.isFailure -> Text(
                "The viewer cannot read this file.\nUse “Open with…” for an app that can.",
                Modifier.align(Alignment.Center).padding(24.dp), color = Rf.colors.text2, textAlign = TextAlign.Center,
            )
            else -> {
                val blocks = remember(r) { r.getOrNull()!!.split("\n\n").filter { it.isNotBlank() }.take(4000) }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 18.dp, end = 18.dp, top = 76.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(blocks) { _, b -> MarkdownBlock(b) }
                }
            }
        }
    }
}

/** A small reader for the Markdown the document code writes: headings, tables, lists, paragraphs. */
@Composable
private fun MarkdownBlock(block: String) {
    val c = Rf.colors
    val t = block.trim('\n')
    when {
        t.startsWith("#") -> {
            val level = t.takeWhile { it == '#' }.length
            Text(
                t.dropWhile { it == '#' }.trim().replace("**", ""),
                color = c.text, fontWeight = FontWeight.SemiBold,
                fontSize = when (level) { 1 -> 24.sp; 2 -> 20.sp; else -> 17.sp },
            )
        }
        t.startsWith("|") -> Text(
            t.lines().filterNot { l -> l.trim().all { it == '|' || it == '-' || it == ':' || it == ' ' } }
                .joinToString("\n") { l -> l.trim().trim('|').split('|').joinToString("   ") { it.trim() } },
            color = c.text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        )
        else -> Text(t.replace("**", "").replace("__", "").replace("\\", ""), color = c.text, style = MaterialTheme.typography.bodyLarge)
    }
}
