package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 多筆一起改（使用者 12/25，見 MultiEdit.kt） */
class MultiEditTest {
    private val bank = Account(10, "銀行", AccountType.BANK.emoji, AccountType.BANK, 50_000L, 1)
    private val card = Account(11, "信用卡", AccountType.CARD.emoji, AccountType.CARD, 0L, 2)
    private val usd = Account(12, "美元帳戶", AccountType.FOREIGN.emoji, AccountType.FOREIGN, 0L, 3, currency = "USD")
    private val gone = Account(14, "舊帳戶", AccountType.BANK.emoji, AccountType.BANK, 0L, 4, hidden = true)

    private fun exp(id: Long, acc: Long? = 10L, day: Long = 20, tags: List<String> = emptyList()) =
        Txn(id, 1L, TxType.EXPENSE, 100, 101, acc, null, day, "", tags)

    private val d = Defaults.create().let { b -> b.copy(accounts = listOf(bank, card, usd, gone)) }

    @Test
    fun categoryOnlyWhenAllSameKind() {
        val inc = exp(2).copy(type = TxType.INCOME)
        val tr = exp(3).copy(type = TxType.TRANSFER, toAccountId = 11L)
        assertEquals(TxType.EXPENSE, pickKind(listOf(exp(1), exp(4))))
        assertEquals(TxType.INCOME, pickKind(listOf(inc)))
        assertNull(pickKind(listOf(exp(1), inc)))             // 支出收入混在一起
        assertNull(pickKind(listOf(tr)))                        // 轉帳沒有分類
        assertNull(pickKind(listOf(exp(1), exp(5).copy(adjust = true))))
        assertNull(pickKind(emptyList()))
    }

    @Test
    fun accountOnlyForPlainExpenseIncome() {
        assertTrue(exp(1).canChangeAccount(d))
        assertFalse(exp(2).copy(type = TxType.TRANSFER, toAccountId = 11L).canChangeAccount(d))
        assertFalse(exp(3).copy(instGroup = 3L, instTotal = 3).canChangeAccount(d))      // 分期
        assertFalse(exp(4, acc = 12L).canChangeAccount(d))                                  // 外幣帳戶
        assertFalse(exp(5).copy(fxSpendAmount = 1000, fxSpendCur = "USD").canChangeAccount(d)) // 台幣卡刷外幣
        assertFalse(exp(6, acc = null).copy(debtItems = listOf(DebtItem("小明", 100))).canChangeAccount(d)) // 欠款
        assertFalse(exp(7).copy(adjust = true).canChangeAccount(d))
        // 可以換到的：台幣帳戶、沒有隱藏的
        assertEquals(listOf(10L, 11L), d.multiAccounts().map { it.id })
        // 換帳戶：入帳月份回到自動
        val t = exp(8, acc = 11L).copy(billMonth = 202612)
        assertEquals(10L, t.withAccount(10L).accountId)
        assertEquals(0, t.withAccount(10L).billMonth)
        assertSame(t, t.withAccount(11L))
    }

    @Test
    fun dayKeepsTimeAndResetsBillMonth() {
        // 只改日期，幾點幾分各自留著（使用者 12/25）
        val t = exp(1).copy(time = 510, billMonth = 202612)
        val m = t.withDay(25)
        assertEquals(25L, m.day)
        assertEquals(510, m.time)
        assertEquals(0, m.billMonth)
        assertSame(t, t.withDay(20))
    }

    @Test
    fun tagsAddAndRemove() {
        val t = exp(1, tags = listOf("旅行"))
        assertEquals(listOf("旅行", "聚餐"), t.withTagAdded("#聚餐 ").tags)
        assertSame(t, t.withTagAdded("旅行"))
        assertSame(t, t.withTagAdded(" # "))
        assertEquals(emptyList<String>(), t.withTagRemoved("旅行").tags)
        assertSame(t, t.withTagRemoved("聚餐"))
        // 拿掉時列選到的記錄用過的標籤，用過越多筆越前面
        assertEquals(listOf("聚餐", "旅行"), pickedTags(listOf(t, exp(2, tags = listOf("聚餐")), exp(3, tags = listOf("聚餐")))))
    }

    @Test
    fun shopAndNotes() {
        assertTrue(exp(1).canChangeShop())
        assertFalse(exp(2).copy(type = TxType.TRANSFER).canChangeShop())
        assertFalse(exp(3).copy(adjust = true).canChangeShop())
        assertEquals("，1 筆轉帳沒有分類，不改", skippedNote(1, "轉帳沒有分類"))
        assertEquals("", skippedNote(0, "轉帳沒有分類"))
    }
}
