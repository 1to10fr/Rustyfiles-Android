package com.rustyfiles.android

/**
 * The themes of the desktop app (its `themes/` folder, MIT), as plain colours: the same table is read by the
 * Compose screens and by the file picker, which has no Compose. Each colour is 0xAARRGGBB.
 * `Ember` is the app's own default look.
 */
class Pal(
    val window: Int, val content: Int, val card: Int, val tile: Int, val tileHover: Int,
    val border: Int, val divider: Int, val text: Int, val text2: Int, val text3: Int,
    val accent: Int, val accentText: Int, val selection: Int, val danger: Int,
)

class ThemeDef(val id: String, val name: String, val dark: Pal, val light: Pal)

object Themes {
    private val ember = ThemeDef(
        "ember", "Ember",
        Pal(0xFF1B1C1F.toInt(), 0xFF161719.toInt(), 0xFF232428.toInt(), 0xFF2A2B30.toInt(), 0xFF2C2D32.toInt(), 0x26FFFFFF, 0x18FFFFFF,
            0xFFE8E6E3.toInt(), 0xFFB0ADA8.toInt(), 0xFF85827D.toInt(), 0xFFFF6A1A.toInt(), 0xFF2A1000.toInt(), 0x3DFF6A1A, 0xFFFF7B72.toInt()),
        Pal(0xFFEEECE9.toInt(), 0xFFF8F7F5.toInt(), 0xFFFFFFFF.toInt(), 0xFFF1EFEC.toInt(), 0xFFE2DED8.toInt(), 0x332B2824, 0x222B2824,
            0xFF22201D.toInt(), 0xFF55514B.toInt(), 0xFF6B665F.toInt(), 0xFFC4500A.toInt(), 0xFFFFFFFF.toInt(), 0x26C4500A, 0xFFB3261E.toInt()),
    )
    val all: List<ThemeDef> = listOf(
        ember,
        ThemeDef("carbon", "Carbon",
            Pal(0xFF1C1C1C.toInt(), 0xFF171717.toInt(), 0xFF252525.toInt(), 0xFF252525.toInt(), 0xFF303030.toInt(), 0x26FFFFFF.toInt(), 0x18FFFFFF.toInt(), 0xFFE8E8E8.toInt(), 0xFFAEAEAE.toInt(), 0xFF828282.toInt(), 0xFFA3D96B.toInt(), 0xFF152605.toInt(), 0x3DA3D96B.toInt(), 0xFFFF7B72.toInt()),
            Pal(0xFFEEEEEE.toInt(), 0xFFF8F8F8.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFDEDEDE.toInt(), 0x331F1F1F.toInt(), 0x221F1F1F.toInt(), 0xFF1F1F1F.toInt(), 0xFF4F4F4F.toInt(), 0xFF666666.toInt(), 0xFF4B7D1C.toInt(), 0xFFFFFFFF.toInt(), 0x264B7D1C.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("charcoal", "Charcoal",
            Pal(0xFF1B1C1F.toInt(), 0xFF161719.toInt(), 0xFF232428.toInt(), 0xFF232428.toInt(), 0xFF2C2D32.toInt(), 0x26FFFFFF.toInt(), 0x18FFFFFF.toInt(), 0xFFE8E6E3.toInt(), 0xFFB0ADA8.toInt(), 0xFF85827D.toInt(), 0xFFF0A64A.toInt(), 0xFF2A1A05.toInt(), 0x3DF0A64A.toInt(), 0xFFFF7B72.toInt()),
            Pal(0xFFEEECE9.toInt(), 0xFFF8F7F5.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFE2DED8.toInt(), 0x332B2824.toInt(), 0x222B2824.toInt(), 0xFF22201D.toInt(), 0xFF55514B.toInt(), 0xFF6B665F.toInt(), 0xFFA55A00.toInt(), 0xFFFFFFFF.toInt(), 0x26A55A00.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("deep-tide", "Deep Tide",
            Pal(0xFF0E1A24.toInt(), 0xFF0B141C.toInt(), 0xFF152633.toInt(), 0xFF152633.toInt(), 0xFF1D3444.toInt(), 0x337FB4CC.toInt(), 0x227FB4CC.toInt(), 0xFFE4EEF3.toInt(), 0xFFA9BFCC.toInt(), 0xFF7E96A5.toInt(), 0xFF3DD6C6.toInt(), 0xFF04201D.toInt(), 0x403DD6C6.toInt(), 0xFFFF7A7A.toInt()),
            Pal(0xFFE6F0F2.toInt(), 0xFFF4F9FA.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFD3E6EA.toInt(), 0x332A5A6A.toInt(), 0x222A5A6A.toInt(), 0xFF12303A.toInt(), 0xFF3E5F6B.toInt(), 0xFF4E6D78.toInt(), 0xFF00766C.toInt(), 0xFFFFFFFF.toInt(), 0x2600766C.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("espresso", "Espresso",
            Pal(0xFF211C19.toInt(), 0xFF1B1714.toInt(), 0xFF2B2521.toInt(), 0xFF2B2521.toInt(), 0xFF36302C.toInt(), 0x26FFFFFF.toInt(), 0x18FFFFFF.toInt(), 0xFFEFE6DE.toInt(), 0xFFBDAFA3.toInt(), 0xFF8F8277.toInt(), 0xFFE08A5A.toInt(), 0xFF2E1405.toInt(), 0x3DE08A5A.toInt(), 0xFFFF7B72.toInt()),
            Pal(0xFFF2EDE8.toInt(), 0xFFFBF8F5.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFE2DBD4.toInt(), 0x332A211B.toInt(), 0x222A211B.toInt(), 0xFF2A211B.toInt(), 0xFF5C4F45.toInt(), 0xFF73655A.toInt(), 0xFFA54D1C.toInt(), 0xFFFFFFFF.toInt(), 0x26A54D1C.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("fjord", "Fjord",
            Pal(0xFF262B35.toInt(), 0xFF222731.toInt(), 0xFF2F3541.toInt(), 0xFF2F3541.toInt(), 0xFF383F4D.toInt(), 0x26D8E3F0.toInt(), 0x18D8E3F0.toInt(), 0xFFE6ECF3.toInt(), 0xFFB2BCCB.toInt(), 0xFF8691A3.toInt(), 0xFF8CC4D8.toInt(), 0xFF0E2730.toInt(), 0x3D8CC4D8.toInt(), 0xFFE5838A.toInt()),
            Pal(0xFFE9EDF2.toInt(), 0xFFF5F7FA.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFD5DDE7.toInt(), 0x332E3848.toInt(), 0x222E3848.toInt(), 0xFF232A36.toInt(), 0xFF4A5466.toInt(), 0xFF5F6A7D.toInt(), 0xFF3D7C99.toInt(), 0xFFFFFFFF.toInt(), 0x263D7C99.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("glacier", "Glacier",
            Pal(0xFF14191F.toInt(), 0xFF0F1318.toInt(), 0xFF1B222A.toInt(), 0xFF1B222A.toInt(), 0xFF25303B.toInt(), 0x338FA8C2.toInt(), 0x228FA8C2.toInt(), 0xFFE6ECF2.toInt(), 0xFFAAB8C6.toInt(), 0xFF7F8FA0.toInt(), 0xFF7FAEF5.toInt(), 0xFF0A1A33.toInt(), 0x407FAEF5.toInt(), 0xFFFF8A80.toInt()),
            Pal(0xFFE9EEF3.toInt(), 0xFFF7F9FB.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFDCE6F0.toInt(), 0x333B5A7A.toInt(), 0x223B5A7A.toInt(), 0xFF17232F.toInt(), 0xFF455768.toInt(), 0xFF566A7C.toInt(), 0xFF1F5FBF.toInt(), 0xFFFFFFFF.toInt(), 0x261F5FBF.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("graphite", "Graphite",
            Pal(0xFF202226.toInt(), 0xFF1A1C1F.toInt(), 0xFF2A2C31.toInt(), 0xFF2A2C31.toInt(), 0xFF35373B.toInt(), 0x26FFFFFF.toInt(), 0x18FFFFFF.toInt(), 0xFFE6E8EB.toInt(), 0xFFADB2B8.toInt(), 0xFF80858C.toInt(), 0xFF7CC4B8.toInt(), 0xFF0B2621.toInt(), 0x3D7CC4B8.toInt(), 0xFFFF7B72.toInt()),
            Pal(0xFFECEEF0.toInt(), 0xFFF7F8F9.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFDCDFE2.toInt(), 0x331D2125.toInt(), 0x221D2125.toInt(), 0xFF1D2125.toInt(), 0xFF4B5259.toInt(), 0xFF61686F.toInt(), 0xFF2B7A6E.toInt(), 0xFFFFFFFF.toInt(), 0x262B7A6E.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("ink", "Ink",
            Pal(0xFF12151C.toInt(), 0xFF0E1117.toInt(), 0xFF1A1F29.toInt(), 0xFF1A1F29.toInt(), 0xFF232A37.toInt(), 0x269DB4FF.toInt(), 0x189DB4FF.toInt(), 0xFFE3E8F2.toInt(), 0xFFA6B0C3.toInt(), 0xFF7A859A.toInt(), 0xFF6E9BFF.toInt(), 0xFF06122E.toInt(), 0x3D6E9BFF.toInt(), 0xFFFF7A85.toInt()),
            Pal(0xFFECEFF5.toInt(), 0xFFF7F8FB.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFD9DFEA.toInt(), 0x331B2A4A.toInt(), 0x221B2A4A.toInt(), 0xFF141A26.toInt(), 0xFF445069.toInt(), 0xFF5A6680.toInt(), 0xFF2D5BD7.toInt(), 0xFFFFFFFF.toInt(), 0x262D5BD7.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("obsidian", "Obsidian",
            Pal(0xFF15141B.toInt(), 0xFF111016.toInt(), 0xFF1E1C26.toInt(), 0xFF1E1C26.toInt(), 0xFF292731.toInt(), 0x26FFFFFF.toInt(), 0x18FFFFFF.toInt(), 0xFFE8E6F0.toInt(), 0xFFAFABBF.toInt(), 0xFF827E93.toInt(), 0xFF9D7CFF.toInt(), 0xFF170C3A.toInt(), 0x3D9D7CFF.toInt(), 0xFFFF7B72.toInt()),
            Pal(0xFFEDECF3.toInt(), 0xFFF8F7FB.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFDDDBE6.toInt(), 0x331C1A26.toInt(), 0x221C1A26.toInt(), 0xFF1C1A26.toInt(), 0xFF4D4A5E.toInt(), 0xFF636075.toInt(), 0xFF5A3FD1.toInt(), 0xFFFFFFFF.toInt(), 0x265A3FD1.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("onyx", "Onyx",
            Pal(0xFF19181A.toInt(), 0xFF141315.toInt(), 0xFF222024.toInt(), 0xFF222024.toInt(), 0xFF2D2B2F.toInt(), 0x26FFFFFF.toInt(), 0x18FFFFFF.toInt(), 0xFFEDE8E0.toInt(), 0xFFB6AFA5.toInt(), 0xFF887F75.toInt(), 0xFFE3B964.toInt(), 0xFF2A1F05.toInt(), 0x3DE3B964.toInt(), 0xFFFF7B72.toInt()),
            Pal(0xFFF0EDE8.toInt(), 0xFFFAF8F5.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFE0DCD6.toInt(), 0x3324201B.toInt(), 0x2224201B.toInt(), 0xFF24201B.toInt(), 0xFF56504A.toInt(), 0xFF6C655D.toInt(), 0xFF94680F.toInt(), 0xFFFFFFFF.toInt(), 0x2694680F.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("paper", "Paper",
            Pal(0xFF221E19.toInt(), 0xFF1C1915.toInt(), 0xFF2C2721.toInt(), 0xFF2C2721.toInt(), 0xFF37312A.toInt(), 0x26F2E2C8.toInt(), 0x18F2E2C8.toInt(), 0xFFEDE5D8.toInt(), 0xFFBDB2A2.toInt(), 0xFF8F8576.toInt(), 0xFFE2865C.toInt(), 0xFF2B1206.toInt(), 0x3DE2865C.toInt(), 0xFFFF7B6B.toInt()),
            Pal(0xFFF3EFE7.toInt(), 0xFFFBF9F4.toInt(), 0xFFFFFEFB.toInt(), 0xFFFFFEFB.toInt(), 0xFFE7DFD1.toInt(), 0x333B2F20.toInt(), 0x223B2F20.toInt(), 0xFF2B241B.toInt(), 0xFF5C5246.toInt(), 0xFF73685A.toInt(), 0xFFB4532A.toInt(), 0xFFFFFFFF.toInt(), 0x26B4532A.toInt(), 0xFFA8231B.toInt())),
        ThemeDef("sage", "Sage",
            Pal(0xFF1A201C.toInt(), 0xFF151A17.toInt(), 0xFF232B25.toInt(), 0xFF232B25.toInt(), 0xFF2C362F.toInt(), 0x26CFE8D4.toInt(), 0x18CFE8D4.toInt(), 0xFFE4EDE6.toInt(), 0xFFABBBAE.toInt(), 0xFF7F9183.toInt(), 0xFF6FCF97.toInt(), 0xFF06241A.toInt(), 0x3D6FCF97.toInt(), 0xFFFF7A7A.toInt()),
            Pal(0xFFECF0EB.toInt(), 0xFFF7F9F6.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFD8E1D6.toInt(), 0x33223826.toInt(), 0x22223826.toInt(), 0xFF1B2A1E.toInt(), 0xFF475A4A.toInt(), 0xFF5C6F5F.toInt(), 0xFF2F7D4F.toInt(), 0xFFFFFFFF.toInt(), 0x262F7D4F.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("smoke", "Smoke",
            Pal(0xFF26262A.toInt(), 0xFF202024.toInt(), 0xFF303035.toInt(), 0xFF303035.toInt(), 0xFF3A3A3F.toInt(), 0x26FFFFFF.toInt(), 0x18FFFFFF.toInt(), 0xFFEBEAF0.toInt(), 0xFFB4B2BD.toInt(), 0xFF87858F.toInt(), 0xFFB4A2FF.toInt(), 0xFF1C1238.toInt(), 0x3DB4A2FF.toInt(), 0xFFFF7B72.toInt()),
            Pal(0xFFEEEDF2.toInt(), 0xFFF8F8FB.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFDEDDE4.toInt(), 0x33211F29.toInt(), 0x22211F29.toInt(), 0xFF211F29.toInt(), 0xFF504D5C.toInt(), 0xFF666373.toInt(), 0xFF5B45C4.toInt(), 0xFFFFFFFF.toInt(), 0x265B45C4.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("storm", "Storm",
            Pal(0xFF1E2228.toInt(), 0xFF191C21.toInt(), 0xFF272C33.toInt(), 0xFF272C33.toInt(), 0xFF32373D.toInt(), 0x26FFFFFF.toInt(), 0x18FFFFFF.toInt(), 0xFFE5E9EE.toInt(), 0xFFABB3BE.toInt(), 0xFF7F8893.toInt(), 0xFF6CB8F0.toInt(), 0xFF06223A.toInt(), 0x3D6CB8F0.toInt(), 0xFFFF7B72.toInt()),
            Pal(0xFFEBEEF2.toInt(), 0xFFF6F8FA.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFDADEE4.toInt(), 0x331B2129.toInt(), 0x221B2129.toInt(), 0xFF1B2129.toInt(), 0xFF49525E.toInt(), 0xFF5E6874.toInt(), 0xFF1F6FAE.toInt(), 0xFFFFFFFF.toInt(), 0x261F6FAE.toInt(), 0xFFB3261E.toInt())),
        ThemeDef("vampire", "Vampire",
            Pal(0xFF1E1A24.toInt(), 0xFF19151F.toInt(), 0xFF29232F.toInt(), 0xFF29232F.toInt(), 0xFF342C3C.toInt(), 0x26E6C8FF.toInt(), 0x18E6C8FF.toInt(), 0xFFF2ECF5.toInt(), 0xFFBFB2C8.toInt(), 0xFF91849C.toInt(), 0xFFFF5C8A.toInt(), 0xFF2E0614.toInt(), 0x3DFF5C8A.toInt(), 0xFFFF6B6B.toInt()),
            Pal(0xFFF5EEF2.toInt(), 0xFFFCF8FA.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFEAD9E3.toInt(), 0x334A1E36.toInt(), 0x224A1E36.toInt(), 0xFF2A1621.toInt(), 0xFF5E4352.toInt(), 0xFF765A69.toInt(), 0xFFC2185B.toInt(), 0xFFFFFFFF.toInt(), 0x26C2185B.toInt(), 0xFFA8231B.toInt())),
    )

    fun byId(id: String?): ThemeDef = all.firstOrNull { it.id == id } ?: all[0]

    /** The accent colours offered besides each theme's own. */
    val accents: List<Pair<String, Int>> = listOf(
        "Ember" to 0xFFFF6A1A.toInt(), "Amber" to 0xFFF0A64A.toInt(), "Rose" to 0xFFFF5C8A.toInt(),
        "Violet" to 0xFF9D7CFF.toInt(), "Blue" to 0xFF6E9BFF.toInt(), "Sky" to 0xFF6CB8F0.toInt(),
        "Teal" to 0xFF3DD6C6.toInt(), "Green" to 0xFF6FCF97.toInt(), "Lime" to 0xFFA3D96B.toInt(),
    )

    private fun luminance(argb: Int): Double {
        fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch((argb shr 16) and 0xFF) + 0.7152 * ch((argb shr 8) and 0xFF) + 0.0722 * ch(argb and 0xFF)
    }

    /** The colours to show: the theme's, in dark or light, with another accent if the user picked one. */
    fun resolve(id: String?, dark: Boolean, accent: Int?, black: Boolean): Pal {
        val t = byId(id)
        var p = if (dark) t.dark else t.light
        if (dark && black) p = Pal(0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF111113.toInt(), 0xFF1A1A1D.toInt(), 0xFF202024.toInt(),
            p.border, p.divider, p.text, p.text2, p.text3, p.accent, p.accentText, p.selection, p.danger)
        if (accent != null) {
            // in light mode the accent is darkened so text on it stays readable
            val a = if (dark) accent else darken(accent, 0.78f)
            val onAccent = if (luminance(a) > 0.4) 0xFF1A1208.toInt() else 0xFFFFFFFF.toInt()
            val sel = ((if (dark) 0x3D else 0x26) shl 24) or (a and 0xFFFFFF)
            p = Pal(p.window, p.content, p.card, p.tile, p.tileHover, p.border, p.divider, p.text, p.text2, p.text3, a, onAccent, sel, p.danger)
        }
        return p
    }

    private fun darken(c: Int, f: Float): Int {
        val r = (((c shr 16) and 0xFF) * f).toInt(); val g = (((c shr 8) and 0xFF) * f).toInt(); val b = ((c and 0xFF) * f).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
