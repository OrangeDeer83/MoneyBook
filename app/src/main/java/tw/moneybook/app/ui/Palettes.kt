package tw.moneybook.app.ui

import tw.moneybook.app.Contrast

// 配色只用 Long（0xAARRGGBB），不碰 Compose，單元測試才能直接檢查對比度（ContrastTest）

/** 一組配色：淺色與深色各一套 */
class Pal(
    val key: String,
    val name: String,
    val primary: Long,
    val accent2: Long,
    val bg: Long,
    val card: Long,
    val soft: Long,
    val ink: Long,
    val sub: Long,
    val dPrimary: Long,
    val dBg: Long,
    val dCard: Long,
    val dSoft: Long,
    val dInk: Long,
    val dSub: Long,
    /** 收入、支出的顏色（每套配色可以不同，避免冷暖色衝突） */
    val inc: Long = 0xFF4FA774,
    val exp: Long = 0xFFE0675B,
    val dInc: Long = 0xFF86CFA0,
    val dExp: Long = 0xFFF28B80,
    /** 預算外支出的顏色：大多是紫色；本身就是藍紫色系的（藍莓草莓、薰衣草紫）用琥珀色才分得出來 */
    val out: Long = 0xFF9C8FD0,
    val dOut: Long = 0xFFB9AEF0,
)

val Palettes: List<Pal> = listOf(
    Pal("milktea", "奶茶可可", 0xFFB07F57, 0xFFE7B77B, 0xFFF7EFE6, 0xFFFFFCF8, 0xFFEFDDCB, 0xFF4D3B31, 0xFF9A8272,
        0xFFE0B58E, 0xFF231B16, 0xFF30261F, 0xFF453629, 0xFFF3E5D8, 0xFFBFA590),
    Pal("peach", "蜜桃橘", 0xFFF58A5C, 0xFFFFC857, 0xFFFFF4EA, 0xFFFFFFFF, 0xFFFFE1CF, 0xFF5A3E30, 0xFFA08272,
        0xFFFFA27D, 0xFF241A16, 0xFF32251F, 0xFF4A3024, 0xFFF7E6DA, 0xFFC8A896),
    Pal("mint", "薄荷奶綠", 0xFF4FB38F, 0xFFFFB29E, 0xFFEFF8F2, 0xFFFFFFFF, 0xFFD3EFE2, 0xFF2F4A40, 0xFF7C958A,
        0xFF7DD3B2, 0xFF17211D, 0xFF213029, 0xFF2C4539, 0xFFE2F2EA, 0xFF9DB8AC),
    Pal("strawberry", "草莓牛奶", 0xFFE8738A, 0xFFFFC7A8, 0xFFFFF3F4, 0xFFFFFFFF, 0xFFFFDDE3, 0xFF5B3940, 0xFFA77E86,
        0xFFF59AAC, 0xFF241719, 0xFF33232A, 0xFF4A2C33, 0xFFF8E4E8, 0xFFC9A2AA),
    Pal("blueberry", "藍莓草莓", 0xFF7A8CE0, 0xFFF4A6C0, 0xFFF3F4FC, 0xFFFFFFFF, 0xFFDFE3FA, 0xFF363C5E, 0xFF858AA8,
        0xFFA3B0F2, 0xFF181A26, 0xFF232638, 0xFF30355A, 0xFFE6E8F7, 0xFFA7ABC9,
        inc = 0xFF4FB3A6, exp = 0xFFE57A9A, dInc = 0xFF7FD3C8, dExp = 0xFFF29BB6, out = 0xFFD9A441, dOut = 0xFFF0C46A),
    Pal("lavender", "薰衣草紫", 0xFF8C7BE0, 0xFFC7A8F0, 0xFFF5F3FC, 0xFFFFFFFF, 0xFFE6E0FA, 0xFF3A355E, 0xFF8A84A8,
        0xFFB3A6F2, 0xFF1A1826, 0xFF262338, 0xFF35305A, 0xFFE9E6F7, 0xFFABA7C9,
        inc = 0xFF5AAFC9, exp = 0xFFE0789A, dInc = 0xFF8ACDE0, dExp = 0xFFF09AB5, out = 0xFFD9A441, dOut = 0xFFF0C46A),
    Pal("ocean", "海洋藍綠", 0xFF4A90D9, 0xFF6FCFD6, 0xFFF0F7FA, 0xFFFFFFFF, 0xFFD6EBF3, 0xFF2F4A5A, 0xFF7D98A6,
        0xFF7FB4EC, 0xFF151D22, 0xFF1E2A31, 0xFF294049, 0xFFE2EFF4, 0xFF9DB6C2,
        inc = 0xFF3FB58A, exp = 0xFFEF8A7C, dInc = 0xFF72D2AC, dExp = 0xFFF5A69B),
)

fun palOf(key: String): Pal = Palettes.firstOrNull { it.key == key } ?: Palettes[0]

/** 自訂配色的 key（Prefs.palette 是這個時用 Prefs.customPal） */
const val CUSTOM_PAL = "custom"

/** 目前用的配色：選了自訂配色就照 autoPal 算，其他照 key 找（舊版 App 不認得 custom，會用奶茶可可） */
fun palOf(p: tw.moneybook.app.Prefs): Pal =
    if (p.palette == CUSTOM_PAL) p.customPal?.let { autoPal(it) } ?: Palettes[0] else palOf(p.palette)

/** 兩個色相（0～1）差幾度 */
private fun hueDist(a: Double, deg: Double): Double {
    val d = Math.abs(a * 360 - deg) % 360
    return minOf(d, 360 - d)
}

private fun hsl(h: Double, l: Double, s: Double): Long = Contrast.fromHsl(((h % 1) + 1) % 1, l.coerceIn(0.0, 1.0), s.coerceIn(0.0, 1.0))

/** 背景只能是淺色（亮度至少 0.85）：深的請用深色模式，字才放得上去 */
fun customBg(c: Long): Long {
    val (h, l, s) = Contrast.toHsl(c)
    return if (l >= 0.85) c else hsl(h, 0.85, s)
}

/** 點綴色自動算：和諧＝色相轉 30 度的鄰近色，活潑＝轉 150 度的對比色，都是粉彩一點 */
fun autoAccent(primary: Long, mode: Int): Long {
    val (h, _, s) = Contrast.toHsl(primary)
    return hsl(h + (if (mode == 1) 150.0 else 30.0) / 360, 0.74, minOf(1.0, s * 0.9 + 0.25))
}

/**
 * 收入、支出自動的顏色：綠、紅；主色本身是綠的收入換藍綠，主色真的是紅色的支出換橘色，才分得出來。
 * 棕、橘的主色支出照樣用紅色，跟手調的奶茶可可、蜜桃橘一樣（使用者 12/24，草圖 ci-out/expense_pink.png ③）
 */
fun autoInc(primary: Long): Long = if (hueDist(Contrast.toHsl(primary).first, 145.0) < 35) 0xFF3FA0C0 else 0xFF4FA774
fun autoExp(primary: Long): Long {
    val (h, _, s) = Contrast.toHsl(primary)
    return if (hueDist(h, 0.0) <= 12 && s >= 0.35) 0xFFE08A4B else 0xFFE0675B
}

/** 自動算的背景：主色的色相，很淡 */
fun autoBg(primary: Long): Long {
    val (h, _, s) = Contrast.toHsl(primary)
    return hsl(h, 0.955, minOf(s, 0.55))
}

/**
 * 自訂配色 → 一整套配色（使用者 12/17，規則見草圖 ci-out/auto_pal.png）：
 * 背景、卡片、淡色底＝同色相很淡；字＝同色相很深很灰；點綴＝鄰近色或對比色；深色模式＝同色相很暗。
 * 進階裡自己挑的（點綴、背景、收入、支出）照用；淺色模式的字之後還會由 lightText 調深，深色模式在這裡調亮到 4.5
 */
fun autoPal(c: tw.moneybook.app.CustomPal): Pal {
    val (h, l, s) = Contrast.toHsl(c.primary)
    val bg = if (c.bg != 0L) customBg(c.bg) else autoBg(c.primary)
    val (bh, bl, bs) = Contrast.toHsl(bg)
    // 卡片、淡色底、字跟著背景的色相（背景是灰的就跟著主色）
    val nh = if (c.bg != 0L && bs > 0.05) bh else h
    val ns = if (c.bg != 0L) bs else s
    val card = hsl(nh, maxOf(bl, 0.99), minOf(ns, 0.8))
    val soft = hsl(nh, minOf(bl, 0.955) - 0.08, minOf(ns, 0.6))
    val ink = Contrast.darkenTo(hsl(nh, 0.25, minOf(ns, 0.25)), listOf(bg, card, soft))
    val sub = hsl(nh, 0.52, minOf(ns, 0.15))
    val inc = if (c.inc != 0L) c.inc else autoInc(c.primary)
    val exp = if (c.exp != 0L) c.exp else autoExp(c.primary)
    val out = if (hueDist(h, 245.0) < 40) 0xFFD9A441 else 0xFF9C8FD0
    // 深色模式
    val dBg = hsl(nh, 0.11, minOf(ns, 0.25))
    val dCard = hsl(nh, 0.155, minOf(ns, 0.25))
    val dSoft = hsl(nh, 0.22, minOf(ns, 0.3))
    val darks = listOf(dBg, dCard)
    fun light(c0: Long, add: Double, min: Double): Long {
        val (ch, cl, cs) = Contrast.toHsl(c0)
        return Contrast.lightenTo(hsl(ch, maxOf(cl + add, min), cs), darks)
    }
    return Pal(
        CUSTOM_PAL, c.name.ifBlank { "我的配色" },
        primary = c.primary,
        accent2 = if (c.accent != 0L) c.accent else autoAccent(c.primary, c.accentMode),
        bg = bg, card = card, soft = soft, ink = ink, sub = sub,
        dPrimary = Contrast.lightenTo(hsl(h, minOf(0.78, l + 0.13), s), darks),
        dBg = dBg, dCard = dCard, dSoft = dSoft,
        dInk = Contrast.lightenTo(hsl(nh, 0.92, minOf(ns, 0.45)), darks),
        dSub = Contrast.lightenTo(hsl(nh, 0.66, minOf(ns, 0.2)), darks),
        inc = inc, exp = exp,
        dInc = light(inc, 0.12, 0.62), dExp = light(exp, 0.1, 0.65),
        out = out, dOut = light(out, 0.1, 0.75),
    )
}

/**
 * 淺色模式「當文字用」的顏色（合規檢查第 14 項，使用者 12/5 選乙：只調字；按鈕上的字後來改選 B：白字、底色到 3）：
 * 同一個顏色只降亮度，降到在背景、卡片、淡色底上都有 4.5。
 * 按鈕、進度條、圖表這些填滿的地方照舊用原本的顏色（Pal.primary、inc、exp）。
 */
class LightText(
    /** 次要文字（日期、說明、標籤） */
    val sub: Long,
    /** 主色當文字用（連結、文字按鈕、選到的字）；也要能放白字，漏改的填滿處才不會看不清楚 */
    val pri: Long,
    /** 收入、支出金額 */
    val inc: Long,
    val exp: Long,
    /** 按鈕、FAB、選到的標籤的底色：白字到 3（原本就夠的不變），上面放白字 */
    val btn: Long,
    /** 預算外標籤上的字：深色字 */
    val onOut: Long,
)

/** 按鈕上白字的對比（使用者 12/5 選 B：比一般文字的 4.5 低，換來按鈕顏色接近原本） */
const val BTN_TEXT = 3.0

fun Pal.lightText(): LightText {
    val bgs = listOf(bg, card, soft)
    return LightText(
        sub = Contrast.darkenTo(sub, bgs),
        pri = Contrast.darkenTo(primary, bgs + 0xFFFFFFFF),
        inc = Contrast.darkenTo(inc, bgs),
        exp = Contrast.darkenTo(exp, bgs),
        btn = Contrast.darkenTo(primary, listOf(0xFFFFFFFF), BTN_TEXT),
        onOut = Contrast.darkenTo(ink, listOf(out)),
    )
}
