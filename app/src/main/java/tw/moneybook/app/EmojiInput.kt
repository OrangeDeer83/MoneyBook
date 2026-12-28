package tw.moneybook.app

/**
 * 自己輸入表情符號當圖示（使用者 12/28，草圖 ci-out/acc_edit4.png）：只收一個表情符號，
 * 打第二個就換成新的那個；打文字、數字不套用，亮紅框提醒。
 */
sealed class EmojiInput {
    /** 清空了 */
    object Empty : EmojiInput()
    /** 剛好一個表情符號 */
    data class One(val emoji: String) : EmojiInput()
    /** 有不是表情符號的字：留著給使用者看，不套用 */
    data class Bad(val text: String) : EmojiInput()
}

/** prev 是輸入前的內容，用來分辨兩個裡面哪一個是新打的 */
fun readEmojiInput(raw: String, prev: String = ""): EmojiInput {
    val s = raw.trim()
    if (s.isEmpty()) return EmojiInput.Empty
    val list = splitEmoji(s) ?: return EmojiInput.Bad(raw.take(12))
    // 游標在最前面時，新打的會排在舊的前面
    return EmojiInput.One(if (list.size > 1 && list.last() == prev.trim()) list.first() else list.last())
}

/** 圖示是不是使用者打的（或以前選的）表情符號：不是內建圖片、也不是自己的圖片 */
fun isEmojiIcon(icon: String): Boolean = splitEmoji(icon)?.size == 1

/** 把一串字切成一個一個表情符號；裡面有任何不是表情符號的字就回傳 null（空白略過） */
fun splitEmoji(s: String): List<String>? {
    val cps = s.codePoints().toArray()
    val out = ArrayList<String>()
    var i = 0
    while (i < cps.size) {
        val c = cps[i]
        if (Character.isWhitespace(c)) { i++; continue }
        val start = i
        when {
            // 國旗：兩個區域字母一組
            isRegional(c) -> {
                if (i + 1 >= cps.size || !isRegional(cps[i + 1])) return null
                i += 2
            }
            // 鍵帽：1️⃣、#️⃣
            c < 0x80 -> {
                if (c !in '0'.code..'9'.code && c != '#'.code && c != '*'.code) return null
                i++
                if (i < cps.size && cps[i] == VS16) i++
                if (i >= cps.size || cps[i] != 0x20E3) return null
                i++
            }
            isEmojiBase(c) -> {
                i = skipModifiers(cps, i + 1)
                // 用零寬連字接起來的（家庭、職業…）算同一個
                while (i + 1 < cps.size && cps[i] == ZWJ && isEmojiBase(cps[i + 1])) i = skipModifiers(cps, i + 2)
            }
            else -> return null
        }
        out.add(String(cps, start, i - start))
    }
    return out.takeIf { it.isNotEmpty() }
}

private const val VS16 = 0xFE0F
private const val ZWJ = 0x200D

private fun isRegional(c: Int) = c in 0x1F1E6..0x1F1FF

/** 膚色、彩色樣式、旗子的標籤字元 */
private fun skipModifiers(cps: IntArray, from: Int): Int {
    var i = from
    while (i < cps.size && (cps[i] == VS16 || cps[i] in 0x1F3FB..0x1F3FF || cps[i] in 0xE0020..0xE007F)) i++
    return i
}

private val singles = setOf(
    0xA9, 0xAE, 0x203C, 0x2049, 0x2122, 0x2139, 0x21A9, 0x21AA, 0x231A, 0x231B, 0x2328, 0x23CF, 0x24C2,
    0x25AA, 0x25AB, 0x25B6, 0x25C0, 0x2934, 0x2935, 0x2B1B, 0x2B1C, 0x2B50, 0x2B55, 0x3030, 0x303D, 0x3297, 0x3299,
)

private fun isEmojiBase(c: Int): Boolean =
    (c in 0x1F000..0x1FAFF && !isRegional(c) && c !in 0x1F100..0x1F16F && c !in 0x1F172..0x1F17D) ||
        c in 0x2600..0x27BF || c in 0x2194..0x2199 || c in 0x23E9..0x23FA || c in 0x25FB..0x25FE || c in 0x2B05..0x2B07 || c in singles
