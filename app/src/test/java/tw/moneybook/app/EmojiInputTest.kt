package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiInputTest {
    private fun one(raw: String, prev: String = "") = (readEmojiInput(raw, prev) as? EmojiInput.One)?.emoji

    @Test fun 一個表情符號() {
        for (e in listOf("🍜", "☕", "❤️", "⭐", "✈️", "🅿️", "1️⃣", "#️⃣", "🇹🇼", "👍🏽", "👨‍👩‍👧‍👦", "👩🏻‍💻", "🏴󠁧󠁢󠁥󠁮󠁧󠁿", "🏳️‍🌈"))
            assertEquals(e, one(e))
        assertEquals("🍜", one(" 🍜 "))
    }

    @Test fun 內建清單的表情符號都認得() {
        for (e in Defaults.emojis) assertTrue(e, isEmojiIcon(e))
    }

    @Test fun 打第二個換成新的() {
        assertEquals("🍺", one("🍜🍺", "🍜"))
        // 游標在前面：新的排在舊的前面
        assertEquals("🍺", one("🍺🍜", "🍜"))
        // 一次貼上好幾個：留最後一個
        assertEquals("🍺", one("🍜🍱🍺"))
        assertEquals("🍜", one("🍜🍜", "🍜"))
        assertEquals("🇯🇵", one("🇹🇼🇯🇵", "🇹🇼"))
    }

    @Test fun 不是表情符號() {
        for (t in listOf("午餐", "ㄨ", "a", "12", "#", "🍜午", "午🍜", "→", "€", ":)", "img:cat_food", "pic:p1"))
            assertTrue(t, readEmojiInput(t, "🍜") is EmojiInput.Bad)
        assertNull(splitEmoji("🇹"))
    }

    @Test fun 清空() {
        assertEquals(EmojiInput.Empty, readEmojiInput(""))
        assertEquals(EmojiInput.Empty, readEmojiInput("  ", "🍜"))
        assertFalse(isEmojiIcon(""))
        assertFalse(isEmojiIcon("img:cat_food"))
    }
}
