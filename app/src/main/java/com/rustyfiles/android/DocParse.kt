package com.rustyfiles.android

/** A stretch of a line with its own marks. */
class Run(val text: String, val bold: Boolean, val italic: Boolean, val strike: Boolean)

/** A block of a document, as the viewer draws it. */
sealed interface DBlock {
    class Heading(val level: Int, val runs: List<Run>) : DBlock
    class Para(val runs: List<Run>) : DBlock
    /** `number` null for a bullet; `depth` 0 for the first level */
    class Item(val number: String?, val depth: Int, val runs: List<Run>) : DBlock
    class Row(val table: Int, val cells: List<List<Run>>, val header: Boolean, val widths: List<Int>, val odd: Boolean) : DBlock
    data object Rule : DBlock
    class Note(val text: String) : DBlock
}

/**
 * Reads the Markdown that the document code of the Rust side writes: `#` headings, `- ` and `1. ` items, pipe
 * tables, `---`, paragraphs with `**bold**`, `*italic*`, `***both***`, `~~struck~~`, a backslash before what
 * would be markup, and two spaces before a line break.
 */
object DocParse {
    fun escape(plain: String): String {
        val sb = StringBuilder(plain.length + 8)
        for (c in plain) {
            if (c in "\\`*_[]<|#~") sb.append('\\')
            sb.append(c)
        }
        return sb.toString()
    }

    fun inline(src: String): List<Run> {
        val out = ArrayList<Run>()
        val cur = StringBuilder()
        var bold = false
        var italic = false
        var strike = false
        fun flush() {
            if (cur.isNotEmpty()) { out += Run(cur.toString(), bold, italic, strike); cur.setLength(0) }
        }
        var i = 0
        while (i < src.length) {
            val c = src[i]
            when {
                c == '\\' && i + 1 < src.length -> { cur.append(src[i + 1]); i += 2 }
                c == '*' && src.startsWith("***", i) -> { flush(); bold = !bold; italic = !italic; i += 3 }
                c == '*' && src.startsWith("**", i) -> { flush(); bold = !bold; i += 2 }
                c == '*' -> { flush(); italic = !italic; i += 1 }
                c == '~' && src.startsWith("~~", i) -> { flush(); strike = !strike; i += 2 }
                c == ' ' && src.startsWith("  \n", i) -> { cur.append('\n'); i += 3 }
                c == '\n' -> { cur.append(' '); i += 1 }
                c == '\t' -> { cur.append("    "); i += 1 }
                else -> { cur.append(c); i += 1 }
            }
        }
        flush()
        return out
    }

    fun plain(runs: List<Run>): String = runs.joinToString("") { it.text }

    /** The cells of a pipe-table line (a `\|` is a bar in the text, not a separator). */
    private fun cells(line: String): List<String> {
        val t = line.trim().removePrefix("|").let { if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it }
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < t.length) {
            if (t[i] == '\\' && i + 1 < t.length) { cur.append(t[i]).append(t[i + 1]); i += 2; continue }
            if (t[i] == '|') { out += cur.toString().trim(); cur.setLength(0) } else cur.append(t[i])
            i++
        }
        out += cur.toString().trim()
        return out
    }

    private val bullet = Regex("^( *)[-*] (.*)$", RegexOption.DOT_MATCHES_ALL)
    private val numbered = Regex("^( *)(\\d+)\\. (.*)$", RegexOption.DOT_MATCHES_ALL)

    fun parse(md: String, maxBlocks: Int = 20000): List<DBlock> {
        val out = ArrayList<DBlock>()
        var tableId = 0
        for (raw in md.split("\n\n")) {
            if (out.size >= maxBlocks) break
            val block = raw.trim('\n')
            if (block.isBlank()) continue
            val t = block.trimStart()
            when {
                t.startsWith("#") -> {
                    val level = t.takeWhile { it == '#' }.length.coerceIn(1, 6)
                    out += DBlock.Heading(level, inline(t.dropWhile { it == '#' }.trim()))
                }
                t.startsWith("|") -> {
                    val lines = block.lines().filter { it.isNotBlank() }
                    val rows = lines.map { cells(it) }
                        .filterNot { r -> r.all { c -> c.isNotEmpty() && c.all { it == '-' || it == ':' } } }
                    if (rows.isNotEmpty()) {
                        val cols = rows.maxOf { it.size }
                        val parsed = rows.map { r -> List(cols) { i -> inline(r.getOrElse(i) { "" }) } }
                        // a column is as wide as its longest cell, within reason
                        val widths = List(cols) { c ->
                            val longest = parsed.maxOf { plain(it[c]).length }.coerceAtMost(40)
                            (longest * 8 + 28).coerceIn(64, 280)
                        }
                        parsed.forEachIndexed { i, cellsOf -> out += DBlock.Row(tableId, cellsOf, i == 0, widths, i % 2 == 1) }
                        tableId++
                    }
                }
                t.trim() == "---" -> out += DBlock.Rule
                t.startsWith("*…*") && t.length < 8 -> out += DBlock.Note("The preview stops here: the file is longer.")
                else -> {
                    val b = bullet.matchEntire(block)
                    val n = numbered.matchEntire(block)
                    when {
                        b != null -> out += DBlock.Item(null, b.groupValues[1].length / 3, inline(b.groupValues[2]))
                        n != null -> out += DBlock.Item(n.groupValues[2] + ".", n.groupValues[1].length / 3, inline(n.groupValues[3]))
                        else -> out += DBlock.Para(inline(block))
                    }
                }
            }
        }
        return out
    }
}
