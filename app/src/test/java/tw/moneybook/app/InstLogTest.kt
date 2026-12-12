package tw.moneybook.app

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 最近分期紀錄（使用者 12/12，草圖 ci-out/inst_history2.png）：
 * 例子：12/12 冰箱整組改成 24 期、12/14 第 8 期改了 3 次、12/15 只刪第 9 期、12/16 改了第 7 期，再改回 12/12 前
 */
class InstLogTest {
    private fun ms(m: Int, d: Int, h: Int = 10, min: Int = 0) =
        LocalDateTime.of(2026, m, d, h, min).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val d0 = Defaults.create()
    private val acc = d0.accounts.first().id
    private val cat = d0.categories.first().id
    private val name = d0.categories.first().name

    /** 分 n 期已繳 paid 期，id 從 firstId 開始，分組 100 */
    private fun group(total: Long, n: Int, paid: Int, firstId: Long): List<Txn> {
        val amounts = instAmounts(total, n, paid)
        val start = LocalDate.of(2026, 12, 11)
        return (paid until n).map { i ->
            Txn(
                id = firstId + i - paid, bookId = 1L, type = TxType.EXPENSE, amount = amounts[i - paid], categoryId = cat, accountId = acc,
                toAccountId = null, day = start.plusMonths((i - paid).toLong()).toEpochDay(), note = "冰箱", tags = emptyList(),
                instGroup = 100L, instIndex = i + 1, instTotal = n,
            )
        }
    }

    private val g12 = group(14_808L, 12, 5, 105L)
    private val g24 = group(14_808L, 24, 5, 500L)
    private val base = d0.copy(txns = g12, nextId = 1_000L)

    /** 整組換掉（跟 VM 的 replaceTxns 一樣）並記一筆 */
    private fun AppData.regroup(to: List<Txn>, at: Long): AppData {
        val log = InstLog(0L, 100L, 0L, INST_REGROUP, instName(to.first()), "整組重新編輯", listOf("${instSummary(instGroupTxns(100L))} → ${instSummary(to)}"), before = instGroupTxns(100L))
        return copy(txns = sortTxns(txns.filter { it.instGroup != 100L } + to)).withInstLog(log, at)
    }

    private fun AppData.edit(index: Int, at: Long, f: (Txn) -> Txn): AppData {
        val old = instGroupTxns(100L).first { it.instIndex == index }
        val new = f(old)
        return copy(txns = txns.map { if (it.id == old.id) new else it }).withInstEdit(old, new, at)
    }

    private fun AppData.delOne(index: Int, at: Long): AppData {
        val t = instGroupTxns(100L).first { it.instIndex == index }
        return copy(txns = txns.filter { it.id != t.id }).withInstLog(
            InstLog(0L, 100L, 0L, INST_DEL_ONE, instName(t), "只刪${t.instPeriod()}", listOf("刪掉的：${t.instBrief()}"), txnId = t.id, before = listOf(t)), at,
        )
    }

    private fun AppData.byTitle(title: String) = instLogs.last { it.title == title }
    private fun AppData.states() = instLogStates(instLogsOf(100L))

    /** 12/12 改成 24 期、12/14 第 8 期改了 3 次、12/15 只刪第 9 期、12/16 改了第 7 期 */
    private fun story(): AppData = base.regroup(g24, ms(12, 12))
        .edit(8, ms(12, 14, 9)) { it.copy(amount = 700L) }
        .edit(8, ms(12, 14, 12)) { it.copy(amount = 750L) }
        .edit(8, ms(12, 14, 20)) { it.copy(note = "冰箱 換貨") }
        .delOne(9, ms(12, 15))
        .edit(7, ms(12, 16)) { it.copy(amount = 650L) }

    @Test
    fun sameDaySamePeriodMerges() {
        val d = story()
        assertEquals(
            listOf("整組重新編輯", "改了第 8 期（3 次）", "只刪第 9 期", "改了第 7 期"),
            d.instLogs.map { it.title },
        )
        val e8 = d.byTitle("改了第 8 期（3 次）")
        assertEquals(3, e8.count)
        // 改回去回到那天第一次改之前
        assertEquals(617L, e8.before.single().amount)
        assertEquals(listOf("金額 ${formatMoney(617L)} → ${formatMoney(750L)}、備註"), e8.lines)
        assertEquals(listOf("12 期已繳 5，共 7 筆 → 24 期已繳 5，共 19 筆"), d.byTitle("整組重新編輯").lines)
        assertEquals(listOf("刪掉的：第 9 期 3/11 ${formatMoney(617L)}"), d.byTitle("只刪第 9 期").lines)
    }

    @Test
    fun differentDayOrGroupOpDoesNotMerge() {
        // 隔天再改：另外一筆
        val a = story().edit(8, ms(12, 17)) { it.copy(amount = 800L) }
        assertEquals("改了第 8 期", a.instLogs.last().title)
        assertEquals(750L, a.instLogs.last().before.single().amount)
        // 同一天但中間整組處理過：另外一筆
        val b = base.regroup(g24, ms(12, 12, 9))
            .edit(8, ms(12, 12, 10)) { it.copy(amount = 700L) }
        val c = b.regroup(group(14_808L, 24, 5, 600L), ms(12, 12, 11))
            .edit(8, ms(12, 12, 12)) { it.copy(amount = 710L) }
        assertEquals(listOf("整組重新編輯", "改了第 8 期", "整組重新編輯", "改了第 8 期"), c.instLogs.map { it.title })
        // 同一天改回原樣：那筆拿掉
        val z = base.edit(6, ms(12, 12, 9)) { it.copy(amount = 1L) }.edit(6, ms(12, 12, 10)) { it.copy(amount = 1234L) }
        assertEquals(emptyList<InstLog>(), z.instLogs)
    }

    @Test
    fun restoreOldGroupCoversLaterOnes() {
        val d = story()
        val st0 = d.states()
        assertTrue(d.instLogs.all { st0[it.id]!!.active })
        // 單期的：後面沒有整組處理就能單獨改回
        assertTrue(st0[d.byTitle("改了第 8 期（3 次）").id]!!.canRestore)
        assertEquals(3, st0[d.byTitle("整組重新編輯").id]!!.later.size)

        val r = d.restoreInstLog(d.byTitle("整組重新編輯"), ms(12, 16, 12))!!
        assertEquals(g12, r.instGroupTxns(100L))
        val x = r.instLogs.last()
        assertEquals("改回 12/12 整組重新編輯前", x.title)
        assertEquals(listOf("24 期已繳 5，共 18 筆 → 12 期已繳 5，共 7 筆"), x.lines)
        val st = r.states()
        for (e in r.instLogs.dropLast(1)) {
            assertFalse(e.title, st[e.id]!!.canRestore)
            assertEquals("已經改回 12/12 整組重新編輯前", st[e.id]!!.grey)
        }
        assertTrue(st[x.id]!!.canRestore)
        assertTrue(r.isLastRestore(x))

        // ② 之後沒再動：直接拿掉那筆，回到改回之前，灰的全部恢復
        val back = r.dropInstLog(x)
        assertEquals(d.instGroupTxns(100L), back.instGroupTxns(100L))
        assertEquals(d.instLogs, back.instLogs)
    }

    @Test
    fun undoRestoreAfterMoreChangesRecordsCancel() {
        val d = story()
        val r = d.restoreInstLog(d.byTitle("整組重新編輯"), ms(12, 16, 12))!!
        val x = r.instLogs.last()
        // ③ 改回之後又改了第 7 期（12 期那組的）
        val r2 = r.edit(7, ms(12, 16, 13)) { it.copy(amount = 1300L) }
        assertFalse(r2.isLastRestore(x))
        val later = r2.states()[x.id]!!.later
        assertEquals(listOf("改了第 7 期"), later.map { it.title })

        val u = r2.restoreInstLog(x, ms(12, 16, 14))!!
        val ux = u.instLogs.last()
        assertEquals("取消改回 12/12 整組重新編輯前", ux.title)
        // 回到改回之前的 24 期（含 12/14、12/15、12/16 改的）
        assertEquals(d.instGroupTxns(100L), u.instGroupTxns(100L))
        val st = u.states()
        assertTrue(st[d.byTitle("整組重新編輯").id]!!.canRestore)
        assertTrue(st[d.byTitle("改了第 8 期（3 次）").id]!!.active)
        assertEquals("已經取消改回 12/12 整組重新編輯前", st[x.id]!!.grey)
        assertEquals("已經取消改回 12/12 整組重新編輯前", st[u.instLogs.dropLast(1).last().id]!!.grey)
        // 24 期那邊的單期紀錄：回到那時候，那期也還在，可以單獨改回
        assertTrue(st[d.byTitle("改了第 8 期（3 次）").id]!!.canRestore)

        // 再按回來：回到「12 期＋改回之後改的第 7 期」
        val again = u.restoreInstLog(ux, ms(12, 16, 15))!!
        assertEquals("改回 12/12 整組重新編輯前", again.instLogs.last().title)
        assertEquals(r2.instGroupTxns(100L), again.instGroupTxns(100L))
        val st2 = again.states()
        assertTrue(st2[x.id]!!.active)
        assertFalse(st2[d.byTitle("整組重新編輯").id]!!.active)
        assertEquals("已經改回 12/12 整組重新編輯前", st2[d.byTitle("整組重新編輯").id]!!.grey)
    }

    @Test
    fun singleRestoreOnlyThatPeriod() {
        val d = story()
        val e8 = d.byTitle("改了第 8 期（3 次）")
        val r = d.restoreInstLog(e8, ms(12, 16, 12))!!
        val p8 = r.instGroupTxns(100L).first { it.instIndex == 8 }
        assertEquals(617L, p8.amount)
        assertEquals("冰箱", p8.note)
        // 別期不動
        assertEquals(650L, r.instGroupTxns(100L).first { it.instIndex == 7 }.amount)
        assertNull(r.instGroupTxns(100L).firstOrNull { it.instIndex == 9 })
        assertEquals("改回 12/14 改了第 8 期（3 次）前", r.instLogs.last().title)
        assertEquals(listOf("第 8 期 金額 ${formatMoney(750L)} → ${formatMoney(617L)}、備註"), r.instLogs.last().lines)
        // 補回刪掉的第 9 期
        val r9 = d.restoreInstLog(d.byTitle("只刪第 9 期"), ms(12, 16, 12))!!
        assertNotNull(r9.instGroupTxns(100L).firstOrNull { it.instIndex == 9 })
        assertEquals(listOf("補回第 9 期 3/11 ${formatMoney(617L)}"), r9.instLogs.last().lines)
        // 那期之後被整組換掉：不能單獨改回
        val g = d.regroup(group(14_808L, 24, 5, 700L), ms(12, 17))
        val st = g.states()[e8.id]!!
        assertTrue(st.active)
        assertFalse(st.canRestore)
        assertNull(g.restoreInstLog(e8, ms(12, 17, 12)))
    }

    @Test
    fun keepsThirtyDaysAndSurvivesSave() {
        val d = story()
        val text = Codec.encode(d)
        val back = Codec.decode(text)
        assertEquals(d.instLogs, back.instLogs)
        assertTrue(back.nextId > d.instLogs.maxOf { it.id })
        // 舊資料沒有這個欄位
        assertEquals(emptyList<InstLog>(), Codec.decode(Codec.encode(base)).instLogs)
        // 超過 30 天的在記新的一筆時丟掉
        val later = d.edit(10, ms(12, 12) + INST_LOG_KEEP_MS + 1) { it.copy(amount = 1L) }
        assertFalse(later.instLogs.any { it.title == "整組重新編輯" })
        assertEquals(name, later.instLogs.last().name)
    }
}
