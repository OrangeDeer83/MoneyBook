package tw.moneybook.app

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** 整組重新編輯按儲存前的提醒（使用者 12/12，草圖 ci-out/inst_regroup_warn.png）：逐期列出另外改過的、紅字的排後面 */
class InstWarnTest {
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()
    private val d0 = Defaults.create()
    private val acc = d0.accounts.first().id
    // 預設資料只有一個帳戶：多加一張卡當「另外改過的帳戶」
    private val other = d0.accounts.first().copy(id = 9_999L, name = "玉山卡")
    private val d = d0.copy(accounts = d0.accounts + other)
    private val cat = d.categories.first().id

    private fun group(total: Long, n: Int, paid: Int, start: Long): List<Txn> {
        val amounts = instAmounts(total, n, paid)
        return (paid until n).map { i ->
            Txn(
                id = 100L + i, bookId = 1L, type = TxType.EXPENSE, amount = amounts[i - paid], categoryId = cat, accountId = acc,
                toAccountId = null, day = LocalDate.ofEpochDay(start).plusMonths((i - paid).toLong()).toEpochDay(), note = "冰箱", tags = emptyList(),
                instGroup = 100L, instIndex = i + 1, instTotal = n, shop = "家電行",
            )
        }
    }

    /** 整組重新編輯畫面帶入的內容（跟 EditScreen 一樣：總額、第一筆的日期、按進來那期的文字欄位） */
    private fun draft(list: List<Txn>, from: Txn = list.first()) = TxnDraft(
        type = TxType.EXPENSE, amount = instTotalAmount(list), categoryId = from.categoryId, accountId = from.accountId, toAccountId = null,
        day = list.first().day, note = from.note, tags = from.tags, installments = list.first().instTotal,
        instPaid = list.first().instIndex - 1, shop = from.shop, budgetOut = from.budgetOut,
    )

    private fun warns(list: List<Txn>, from: Txn = list.first()) = d.instRegroupWarns(list, draft(list, from))

    private fun set(list: List<Txn>, index: Int, f: (Txn) -> Txn) = list.map { if (it.instIndex == index) f(it) else it }

    @Test
    fun untouchedGroupHasNoWarning() {
        assertEquals(emptyList<InstWarn>(), warns(group(14_808L, 12, 5, day(2026, 12, 11))))
        // 第 1 期的零頭不算不一樣
        assertEquals(emptyList<InstWarn>(), warns(group(10_000L, 12, 0, day(2026, 12, 11))))
        // 月底：1/31、2/28、3/31… 是每月同一天
        assertEquals(emptyList<InstWarn>(), warns(group(12_000L, 6, 0, day(2027, 1, 31))))
    }

    @Test
    fun listsEditedPeriods() {
        var g = group(14_808L, 12, 5, day(2026, 12, 11))
        g = set(g, 6) { it.copy(amount = 900L) }
        g = set(g, 7) { it.copy(day = day(2027, 1, 14)) }
        g = set(g, 9) { it.copy(accountId = other.id, note = "冰箱 換卡") }
        assertEquals(
            listOf(
                InstWarn("第 6 期", "金額 ${formatMoney(900L)}（其他期 ${formatMoney(1234L)}）", false),
                InstWarn("第 7 期", "日期 1/14（其他期每月 11 號）", false),
                InstWarn("第 9 期", "帳戶「${other.name}」、備註「冰箱 換卡」", false),
            ),
            warns(g),
        )
        // 從第 9 期按進來：第 9 期的帳戶、備註帶進畫面，存了整組都這樣，不列第 9 期
        assertEquals(listOf("第 6 期", "第 7 期"), warns(g, g.first { it.instIndex == 9 }).map { it.head })
        // 第 1 期改過金額（不只是零頭）要列
        val all = set(group(10_000L, 12, 0, day(2026, 12, 11)), 1) { it.copy(amount = 900L) }
        assertEquals(listOf("第 1 期"), warns(all).map { it.head })
    }

    @Test
    fun redItemsComeLast() {
        var g = group(14_808L, 12, 5, day(2026, 12, 11))
        g = set(g, 6) { it.copy(amount = 900L) }
        g = set(g, 8) { it.copy(reimbItems = listOf(ReimbItem("小明", 500L))) }
        g = g.filter { it.instIndex != 10 && it.instIndex < 11 } + instSettleTxn(g.first { it.instIndex == 11 }, 999L, 11, 2_400L, day(2027, 3, 20))
        assertEquals(
            listOf(
                InstWarn("第 6 期", "金額 ${formatMoney(900L)}（其他期 ${formatMoney(1234L)}）", false),
                InstWarn("第 8 期", "有報銷（小明 ${formatMoney(500L)}），重新拆會不見", true),
                InstWarn("第 10 期", "刪掉了，重新拆會補回來（總額沒有算到這期）", true),
                InstWarn("第 11～12 期", "已經提前結清 ${formatMoney(2_400L)}，重新拆會變回一般的每一期", true),
            ),
            warns(g),
        )
        // 退貨把後面幾期刪掉：連續的期數寫在一起
        val cut = group(14_808L, 12, 5, day(2026, 12, 11)).filter { it.instIndex < 9 }
        assertEquals(listOf(InstWarn("第 9～12 期", "刪掉了，重新拆會補回來（總額沒有算到這幾期）", true)), warns(cut))
    }
}
