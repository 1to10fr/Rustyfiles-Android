package com.rustyfiles.android

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun annotated(runs: List<Run>, allBold: Boolean = false): AnnotatedString = buildAnnotatedString {
    for (r in runs) {
        val from = length
        append(r.text)
        addStyle(
            SpanStyle(
                fontWeight = if (r.bold || allBold) FontWeight.SemiBold else null,
                fontStyle = if (r.italic) FontStyle.Italic else null,
                textDecoration = if (r.strike) TextDecoration.LineThrough else null,
            ),
            from, length,
        )
    }
}

/**
 * A document as something to read, not as text in a box: headings in the app's display font, paragraphs with
 * room between them and the bold and italic of the original, lists with hanging indents, tables as grids whose
 * rows scroll together, a rule where the page broke. Pinch to make the text larger or smaller.
 */
@Composable
fun DocumentView(markdown: String, label: String?, onTap: () -> Unit) {
    val c = Rf.colors
    val blocks = remember(markdown) { DocParse.parse(markdown) }
    var zoom by remember { mutableFloatStateOf(1f) }
    val scrolls = remember(markdown) { HashMap<Int, ScrollState>() }
    val body = 16f * zoom

    Box(
        Modifier.fillMaxSize().background(c.content)
            .pointerInput(Unit) { detectTapGestures { onTap() } }
            .pointerInput(Unit) {
                // two fingers change the text size; one finger is left for scrolling
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        if (e.changes.size >= 2) {
                            zoom = (zoom * e.calculateZoom()).coerceIn(0.7f, 2.4f)
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            },
    ) {
        LazyColumn(
            Modifier.align(Alignment.TopCenter).widthIn(max = 780.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 76.dp, bottom = 56.dp),
        ) {
            if (label != null) {
                item {
                    Text(label, color = c.accent, style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
                    Text(
                        "Text and tables are shown; pictures, fonts and page layout are not.",
                        color = c.text3, style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 2.dp, bottom = 14.dp),
                    )
                }
            }
            itemsIndexed(blocks) { i, b ->
                when (b) {
                    is DBlock.Heading -> Text(
                        annotated(b.runs, allBold = true), color = c.text, fontFamily = Bricolage, fontWeight = FontWeight.SemiBold,
                        fontSize = (when (b.level) { 1 -> 27f; 2 -> 22f; 3 -> 19.5f; else -> 17.5f } * zoom).sp,
                        lineHeight = (when (b.level) { 1 -> 34f; 2 -> 29f; 3 -> 26f; else -> 24f } * zoom).sp,
                        modifier = Modifier.padding(top = if (i == 0) 0.dp else 20.dp, bottom = 8.dp),
                    )
                    is DBlock.Para -> Text(
                        annotated(b.runs), color = c.text, fontSize = body.sp, lineHeight = (body * 1.55f).sp,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    is DBlock.Item -> Row(Modifier.padding(start = (b.depth * 20).dp, bottom = 5.dp)) {
                        Text(
                            b.number ?: if (b.depth == 0) "•" else "–", color = if (b.number == null) c.accent else c.text2,
                            fontSize = body.sp, lineHeight = (body * 1.55f).sp,
                            modifier = Modifier.width((if (b.number == null) 22 else 30).dp * zoom),
                        )
                        Text(annotated(b.runs), color = c.text, fontSize = body.sp, lineHeight = (body * 1.55f).sp, modifier = Modifier.weight(1f))
                    }
                    is DBlock.Row -> {
                        val state = scrolls.getOrPut(b.table) { ScrollState(0) }
                        if (i == 0 || (blocks[i - 1] as? DBlock.Row)?.table != b.table) Spacer(Modifier.height(6.dp))
                        Row(Modifier.horizontalScroll(state)) {
                            b.cells.forEachIndexed { ci, cell ->
                                Box(
                                    Modifier.width((b.widths[ci] * zoom).dp)
                                        .background(if (b.header) c.tile else if (b.odd) c.card.copy(alpha = 0.6f) else androidx.compose.ui.graphics.Color.Transparent)
                                        .border(0.5.dp, c.divider)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        annotated(cell, allBold = b.header), color = c.text,
                                        fontSize = (14f * zoom).sp, lineHeight = (14f * zoom * 1.4f).sp,
                                    )
                                }
                            }
                        }
                        if (i == blocks.lastIndex || (blocks[i + 1] as? DBlock.Row)?.table != b.table) Spacer(Modifier.height(16.dp))
                    }
                    DBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 14.dp), color = c.divider)
                    is DBlock.Note -> Text(b.text, color = c.text3, fontStyle = FontStyle.Italic, fontSize = (13f * zoom).sp, modifier = Modifier.padding(vertical = 10.dp))
                }
            }
        }
    }
}
