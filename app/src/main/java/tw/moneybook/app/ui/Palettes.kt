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
