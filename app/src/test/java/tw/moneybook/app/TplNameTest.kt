package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** 新增常用記帳時先取好的名稱：店家＋備註（使用者 12/21） */
class TplNameTest {
    @Test fun shopAndNote() {
        assertEquals("全家 雙蔬鮪魚飯糰", tplDefaultName("全家", "雙蔬鮪魚飯糰", "早餐"))
        assertEquals("全家 雙蔬鮪魚飯糰", tplDefaultName("  全家 ", " 雙蔬鮪魚飯糰\n第二行不要", "早餐"))
    }

    @Test fun onlyOne() {
        assertEquals("全家", tplDefaultName("全家", "", "早餐"))
        assertEquals("岡山->新市", tplDefaultName("", "岡山->新市", "火車"))
        // 備註第一行空白：用第一個有字的那一行
        assertEquals("岡山->新市", tplDefaultName("   ", "\n岡山->新市", "火車"))
    }

    @Test fun sameShopAndNoteOnce() {
        assertEquals("復健", tplDefaultName("復健", "復健", "醫療"))
    }

    @Test fun fallbackToCategory() {
        assertEquals("加油", tplDefaultName("", "", "加油"))
        assertEquals("", tplDefaultName("", "  ", null))
    }

    @Test fun cutTo20() {
        val n = tplDefaultName("FamilyMart", "tuna rice and green tea", null)
        assertEquals(TPL_NAME_MAX, 20)
        assertEquals("FamilyMart tuna rice", n)
        // 截在空白上不會留尾巴的空白
        assertEquals("FamilyMart tuna", tplDefaultName("FamilyMart", "tuna     rice", null))
    }
}
