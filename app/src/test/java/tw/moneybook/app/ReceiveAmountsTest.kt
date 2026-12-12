package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 收款頁的金額：上面「這次收到多少」和下面每一筆要永遠一樣（使用者 12/12：兩邊都能改會讓人混亂；
 * 草圖 ci-out/receive_amounts.png，使用者選：合併——填上面照舊到新分、改下面上面變加起來、下面改亂了改上面重來）
 */
class ReceiveAmountsTest {
    private fun txn(id: Long) = Txn(id, 1L, TxType.EXPENSE, 1_000, null, 10L, null, 100, "", emptyList())
    // 蛋糕（舊）還剩 500、午餐 300
    private val claims = listOf(ClaimInput("cake", txn(1), 500), ClaimInput("lunch", txn(2), 300))
    private fun credits(top: Long, overrides: Map<String, Long> = emptyMap()) =
        allocateReceipt(claims, listOf(ReceiptLine(10L, "", top)), { "" }, overrides).associate { it.key to it.credit }

    @Test
    fun editingOneBillMakesTheTopTheSum() {
        // 一開始上面 800，自動分成 500、300；把蛋糕改成 200 → 上面變 500，記下去的也剛好是 200＋300
        assertEquals(mapOf("cake" to 500L, "lunch" to 300L), credits(800))
        val (m, total) = editOneClaim(mapOf("cake" to 500L, "lunch" to 300L), "cake", 200)
        assertEquals(500L, total)
        assertEquals(mapOf("cake" to 200L, "lunch" to 300L), credits(total, m))
        // 再把午餐改成 0：上面變 200
        val (m2, total2) = editOneClaim(m, "lunch", 0)
        assertEquals(200L, total2)
        assertEquals(mapOf("cake" to 200L, "lunch" to 0L), credits(total2, m2))
    }

    @Test
    fun changingTheTopStartsOverOldestFirst() {
        // 下面改亂了：改上面就不管下面改過的，照舊到新重新分
        assertEquals(mapOf("cake" to 200L, "lunch" to 0L), credits(200))
        assertEquals(mapOf("cake" to 500L, "lunch" to 100L), credits(600))
        assertEquals(mapOf("cake" to 0L, "lunch" to 0L), credits(0))
    }
}
