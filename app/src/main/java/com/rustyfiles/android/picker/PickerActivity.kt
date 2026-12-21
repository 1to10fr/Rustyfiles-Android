package com.rustyfiles.android.picker

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import com.rustyfiles.android.LookStore
import com.rustyfiles.android.Pal
import com.rustyfiles.android.R
import com.rustyfiles.android.Storage
import java.io.File
import java.util.concurrent.Executors

/**
 * The screen other apps get when they ask for a file (GET_CONTENT, OPEN_DOCUMENT). Plain views, no Compose,
 * no Rust library, no player: it has little to load, so it opens quickly, and it keeps little in memory, so a
 * phone short of memory has no need to close the app that asked while this one is open.
 */
class PickerActivity : Activity() {
    private lateinit var pal: Pal
    private var dark = false
    private lateinit var filter: Filter
    private var multi = false
    private var src = Src.RECENT
    private var browseDir: File? = null
    private val selected = LinkedHashSet<String>()
    private var all: List<PItem> = emptyList()
    private var shown: List<PItem> = emptyList()
    private var query = ""
    private var token = 0
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var regular: Typeface
    private lateinit var medium: Typeface
    private lateinit var titleView: TextView
    private lateinit var searchBox: EditText
    private lateinit var chipRow: LinearLayout
    private lateinit var pathBar: LinearLayout
    private lateinit var pathText: TextView
    private lateinit var listView: ListView
    private lateinit var gridView: GridView
    private lateinit var emptyView: TextView
    private lateinit var actionBtn: TextView
    private val chips = HashMap<Src, TextView>()
    private lateinit var listAdapter: ItemAdapter
    private lateinit var gridAdapter: ItemAdapter
    private var needsAccess = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val (p, d) = LookStore.palette(this, night)
        pal = p
        dark = d
        window.statusBarColor = pal.window
        window.navigationBarColor = pal.window
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        window.setBackgroundDrawable(ColorDrawable(pal.content))
        regular = ResourcesCompat.getFont(this, R.font.inal_sans_regular) ?: Typeface.DEFAULT
        medium = ResourcesCompat.getFont(this, R.font.inal_sans_medium) ?: Typeface.DEFAULT_BOLD
        Thumbs.init(this)

        val types = intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList() ?: listOfNotNull(intent.type)
        filter = Filter(types)
        multi = intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        src = firstSource()
        if (b != null) {
            src = Src.values().getOrElse(b.getInt("src", src.ordinal)) { src }
            b.getString("dir")?.let { browseDir = File(it) }
            b.getStringArrayList("sel")?.let { selected.addAll(it) }
            query = b.getString("q") ?: ""
        }
        if (src == Src.BROWSE && browseDir == null) browseDir = File(Storage.internalRoot())

        setContentView(buildUi())
        updateChips()
        updateTitle()
        if (query.isNotEmpty()) { searchBox.visibility = View.VISIBLE; searchBox.setText(query) }
        if (Storage.hasAccess(this)) load() else showAccess()
    }

    /** What to open on: the kind of file asked for, else the user's choice (recent or folders). */
    private fun firstSource(): Src {
        val prefs = LookStore.prefs(this).getInt("look_picker", 0)
        if (prefs == 0) {
            when (filter.family) {
                "image" -> return Src.IMAGES
                "video" -> return Src.VIDEOS
                "audio" -> return Src.AUDIO
            }
            return Src.RECENT
        }
        return if (prefs == 2) Src.BROWSE else Src.RECENT
    }

    override fun onResume() {
        super.onResume()
        if (needsAccess && Storage.hasAccess(this)) {
            needsAccess = false
            actionBtn.visibility = View.GONE
            load()
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("src", src.ordinal)
        browseDir?.let { out.putString("dir", it.path) }
        out.putStringArrayList("sel", ArrayList(selected))
        out.putString("q", query)
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            searchBox.visibility == View.VISIBLE -> toggleSearch()
            src == Src.BROWSE && browseDir != null && !Storage.isTop(browseDir!!.path) -> browseTo(browseDir!!.parentFile)
            src == Src.BROWSE && browseDir != null -> browseTo(null)
            else -> cancel()
        }
    }

    // ---- views -----------------------------------------------------------------------------------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun withAlpha(color: Int, a: Int) = (a shl 24) or (color and 0xFFFFFF)

    private fun ripple(): Drawable? {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
        return if (tv.resourceId != 0) getDrawable(tv.resourceId) else null
    }

    private fun text(size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        typeface = if (bold) medium else regular
        includeFontPadding = false
    }

    private fun iconButton(res: Int, size: Int = 48, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(res)
        setColorFilter(pal.text)
        background = ripple()
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(pal.content) }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(pal.window)
            setPadding(dp(4), dp(4), dp(4), dp(0))
        }
        header.addView(iconButton(R.drawable.pk_close) { cancel() })
        titleView = text(19f, pal.text, bold = true).apply { setPadding(dp(4), 0, 0, 0) }
        header.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(iconButton(R.drawable.pk_search) { toggleSearch() })
        root.addView(header)

        searchBox = EditText(this).apply {
            hint = "Search by name"
            setHintTextColor(pal.text3)
            setTextColor(pal.text)
            typeface = regular
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setSingleLine()
            background = round(pal.card, 22)
            setPadding(dp(16), 0, dp(16), 0)
            visibility = View.GONE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty(); applyQuery() }
            })
        }
        root.addView(searchBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)).apply { setMargins(dp(12), dp(8), dp(12), 0) })

        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(pal.window) }
        chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(12), dp(6), dp(12), dp(10)) }
        for (s in Src.values()) {
            val chip = text(14f, pal.text2, bold = true).apply {
                this.text = s.label
                setPadding(dp(15), dp(9), dp(15), dp(9))
                setOnClickListener { selectSrc(s) }
            }
            chips[s] = chip
            chipRow.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        }
        scroll.addView(chipRow)
        root.addView(scroll)

        pathBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(12), 0); visibility = View.GONE }
        pathBar.addView(iconButton(R.drawable.pk_up, 40) { onBackPressed() })
        pathText = text(13f, pal.text2).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.START }
        pathBar.addView(pathText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(pathBar)

        val frame = FrameLayout(this)
        listAdapter = ItemAdapter(false)
        gridAdapter = ItemAdapter(true)
        listView = ListView(this).apply {
            divider = null; dividerHeight = 0; selector = ColorDrawable(Color.TRANSPARENT); cacheColorHint = Color.TRANSPARENT
            isFastScrollEnabled = true
            setPadding(0, dp(4), 0, dp(4)); clipToPadding = false
            adapter = listAdapter
            setOnItemClickListener { _, _, pos, _ -> onItem(shown[pos]) }
        }
        gridView = GridView(this).apply {
            numColumns = 3
            horizontalSpacing = dp(2); verticalSpacing = dp(2)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            selector = ColorDrawable(Color.TRANSPARENT)
            isFastScrollEnabled = true
            setPadding(dp(2), dp(2), dp(2), dp(2)); clipToPadding = false
            adapter = gridAdapter
            visibility = View.GONE
            setOnItemClickListener { _, _, pos, _ -> onItem(shown[pos]) }
        }
        emptyView = text(16f, pal.text3).apply { gravity = Gravity.CENTER; setPadding(dp(32), 0, dp(32), 0) }
        frame.addView(listView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(gridView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(emptyView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        actionBtn = text(16f, pal.accentText, bold = true).apply {
            gravity = Gravity.CENTER
            background = round(pal.accent, 26)
            visibility = View.GONE
        }
        root.addView(actionBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { setMargins(dp(16), dp(8), dp(16), dp(12)) })
        return root
    }

    private fun updateChips() {
        for ((s, chip) in chips) {
            val on = s == src
            chip.background = round(if (on) withAlpha(pal.accent, 0x33) else pal.tile, 18)
            chip.setTextColor(if (on) pal.text else pal.text2)
        }
    }

    private fun updateTitle() {
        titleView.text = when {
            selected.isNotEmpty() -> "${selected.size} selected"
            multi -> "Select files"
            else -> "Select a file"
        }
        if (multi && selected.isNotEmpty() && !needsAccess) {
            actionBtn.text = if (selected.size == 1) "Select 1 file" else "Select ${selected.size} files"
            actionBtn.setOnClickListener { finishWith(selected.toList()) }
            actionBtn.visibility = View.VISIBLE
        } else if (!needsAccess) {
            actionBtn.visibility = View.GONE
        }
    }

    private fun toggleSearch() {
        val show = searchBox.visibility != View.VISIBLE
        searchBox.visibility = if (show) View.VISIBLE else View.GONE
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (show) {
            searchBox.requestFocus()
            imm.showSoftInput(searchBox, 0)
        } else {
            imm.hideSoftInputFromWindow(searchBox.windowToken, 0)
            searchBox.setText("")
        }
    }

    // ---- data ------------------------------------------------------------------------------------------

    private fun selectSrc(s: Src) {
        src = s
        if (s == Src.BROWSE && browseDir == null) browseDir = File(Storage.internalRoot())
        updateChips()
        load()
    }

    private fun browseTo(dir: File?) {
        browseDir = dir
        searchBox.setText("")
        load()
    }

    private fun load() {
        val my = ++token
        pathBar.visibility = if (src == Src.BROWSE) View.VISIBLE else View.GONE
        pathText.text = browseDir?.path?.removePrefix(Storage.internalRoot())?.let { if (it.isEmpty()) "Internal storage" else "Internal storage$it" } ?: "Storage"
        if (shown.isEmpty()) { emptyView.text = "Loading…"; emptyView.visibility = View.VISIBLE }
        val showHidden = LookStore.prefs(this).getBoolean("showHidden", false)
        val s = src
        val dir = browseDir
        io.execute {
            val items = try {
                if (s == Src.BROWSE) PickerData.browse(dir, filter, showHidden) else PickerData.media(this, s, filter)
            } catch (e: Exception) {
                emptyList()
            }
            ui.post { if (my == token && !isDestroyed) { all = items; applyQuery() } }
        }
    }

    private fun applyQuery() {
        shown = if (query.isBlank()) all else all.filter { it.name.contains(query, ignoreCase = true) }
        val grid = src == Src.IMAGES || src == Src.VIDEOS
        gridView.visibility = if (grid) View.VISIBLE else View.GONE
        listView.visibility = if (grid) View.GONE else View.VISIBLE
        listAdapter.notifyDataSetChanged()
        gridAdapter.notifyDataSetChanged()
        (if (grid) gridView else listView).setSelection(0)
        emptyView.text = if (query.isNotBlank()) "Nothing named “$query”" else "Nothing here"
        emptyView.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showAccess() {
        needsAccess = true
        shown = emptyList()
        emptyView.text = "rustyfiles needs access to your files to show them here."
        emptyView.visibility = View.VISIBLE
        actionBtn.text = "Allow access"
        actionBtn.visibility = View.VISIBLE
        actionBtn.setOnClickListener {
            if (Build.VERSION.SDK_INT >= 30) {
                runCatching { startActivity(Storage.settingsIntent(this)) }.onFailure { startActivity(Storage.settingsFallbackIntent()) }
            } else {
                requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        onResume()
    }

    // ---- choosing --------------------------------------------------------------------------------------

    private fun onItem(it: PItem) {
        when {
            it.isDir -> browseTo(File(it.path))
            !it.enabled -> Toast.makeText(this, "The app that asked cannot use this kind of file", Toast.LENGTH_SHORT).show()
            multi -> {
                if (!selected.remove(it.path)) selected.add(it.path)
                listAdapter.notifyDataSetChanged()
                gridAdapter.notifyDataSetChanged()
                updateTitle()
            }
            else -> finishWith(listOf(it.path))
        }
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        finish()
    }

    /** Hands the files back as content links the asking app may read (it gets the permission with the answer). */
    private fun finishWith(paths: List<String>) {
        val uris = paths.mapNotNull { runCatching { FileProvider.getUriForFile(this, "$packageName.files", File(it)) }.getOrNull() }
        if (uris.isEmpty()) { cancel(); return }
        val out = Intent().setData(uris[0]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (uris.size > 1 || multi) {
            val clip = ClipData.newUri(contentResolver, "files", uris[0])
            for (i in 1 until uris.size) clip.addItem(ClipData.Item(uris[i]))
            out.clipData = clip
        }
        setResult(RESULT_OK, out)
        finish()
    }

    // ---- rows and cells --------------------------------------------------------------------------------

    private fun tint(kind: Int): Int = when (kind) {
        K_FOLDER -> pal.accent
        K_IMAGE -> if (dark) 0xFF3DD6C6.toInt() else 0xFF0B8F83.toInt()
        K_VIDEO -> if (dark) 0xFFA78BFA.toInt() else 0xFF6D4AE0.toInt()
        K_AUDIO -> if (dark) 0xFFF472B6.toInt() else 0xFFC2257D.toInt()
        K_DOC -> if (dark) 0xFF60A5FA.toInt() else 0xFF1D5FBF.toInt()
        else -> pal.text2
    }

    private fun iconFor(it: PItem): Int = when (it.kind) {
        K_FOLDER -> when {
            it.label == null -> R.drawable.pk_folder
            it.label.startsWith("SD") -> R.drawable.pk_sd
            else -> R.drawable.pk_phone
        }
        K_IMAGE -> R.drawable.pk_image
        K_VIDEO -> R.drawable.pk_video
        K_AUDIO -> R.drawable.pk_audio
        K_DOC -> R.drawable.pk_doc
        else -> R.drawable.pk_file
    }

    /** A picture or an icon in `iv`: pictures and videos get their own small picture once it has been made. */
    private fun showIcon(iv: ImageView, it: PItem, px: Int) {
        val thumb = (it.kind == K_IMAGE || it.kind == K_VIDEO) && it.enabled
        val tile = withAlpha(tint(it.kind), 0x24)
        iv.tag = null
        if (thumb) {
            iv.background = round(tile, 10)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.clearColorFilter()
            iv.setPadding(0, 0, 0, 0)
            iv.clipToOutline = true
            // when the picture arrives it fills the tile (the placeholder icon was padded and tinted)
            Thumbs.bind(iv, it.path, it.kind == K_VIDEO) {
                iv.clearColorFilter(); iv.setPadding(0, 0, 0, 0); iv.scaleType = ImageView.ScaleType.CENTER_CROP
            }
            if (iv.drawable == null) {
                // until the picture is ready: the icon of its kind, quietly
                iv.setImageResource(iconFor(it)); iv.setColorFilter(tint(it.kind)); iv.setPadding(px / 4, px / 4, px / 4, px / 4)
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
            } else {
                iv.clearColorFilter(); iv.setPadding(0, 0, 0, 0); iv.scaleType = ImageView.ScaleType.CENTER_CROP
            }
        } else {
            iv.background = round(tile, 10)
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            iv.setImageResource(iconFor(it))
            iv.setColorFilter(tint(it.kind))
            iv.setPadding(px / 4, px / 4, px / 4, px / 4)
        }
    }

    private inner class ListRow(ctx: Context) : LinearLayout(ctx) {
        val icon = ImageView(ctx)
        val name = text(16f, pal.text)
        val meta = text(12.5f, pal.text3)
        val check = ImageView(ctx)

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(7), dp(14), dp(7))
            addView(icon, LayoutParams(dp(44), dp(44)))
            val col = LinearLayout(ctx).apply { orientation = VERTICAL }
            name.maxLines = 1; name.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            meta.maxLines = 1
            col.addView(name); col.addView(meta, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
            addView(col, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(14); rightMargin = dp(8) })
            check.setImageResource(R.drawable.pk_check)
            check.setColorFilter(pal.accent)
            addView(check, LayoutParams(dp(24), dp(24)))
        }

        fun bind(it: PItem, sel: Boolean) {
            name.text = it.name
            meta.text = when {
                it.isDir && it.modifiedSec == 0L -> "Storage"
                it.isDir -> DateUtils.formatDateTime(context, it.modifiedSec * 1000, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_YEAR)
                else -> Formatter.formatShortFileSize(context, it.size) + " · " +
                    DateUtils.formatDateTime(context, it.modifiedSec * 1000, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_YEAR)
            }
            showIcon(icon, it, dp(44))
            check.visibility = if (sel) View.VISIBLE else View.INVISIBLE
            background = if (sel) round(pal.selection, 14) else null
            alpha = if (it.enabled) 1f else 0.4f
        }
    }

    private inner class GridCell(ctx: Context) : FrameLayout(ctx) {
        val image = ImageView(ctx)
        val scrim = View(ctx)
        val badge = ImageView(ctx)

        init {
            addView(image, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            scrim.setBackgroundColor(withAlpha(pal.accent, 0x55))
            addView(scrim, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            badge.setImageResource(R.drawable.pk_check)
            badge.setColorFilter(pal.accentText)
            badge.background = round(pal.accent, 12)
            badge.setPadding(dp(3), dp(3), dp(3), dp(3))
            addView(badge, LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6), dp(6), 0) })
        }

        override fun onMeasure(w: Int, h: Int) {
            super.onMeasure(w, w)   // square
        }

        fun bind(it: PItem, sel: Boolean) {
            showIcon(image, it, dp(110))
            image.background = round(pal.tile, 0)
            scrim.visibility = if (sel) View.VISIBLE else View.GONE
            badge.visibility = if (sel) View.VISIBLE else View.GONE
            alpha = if (it.enabled) 1f else 0.4f
        }
    }

    private inner class ItemAdapter(private val grid: Boolean) : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, convert: View?, parent: ViewGroup): View {
            val it = shown[i]
            val sel = it.path in selected
            return if (grid) {
                val v = (convert as? GridCell) ?: GridCell(this@PickerActivity)
                v.bind(it, sel)
                v
            } else {
                val v = (convert as? ListRow) ?: ListRow(this@PickerActivity)
                v.bind(it, sel)
                v
            }
        }
    }
}
