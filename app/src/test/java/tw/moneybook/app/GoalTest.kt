package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 存錢目標（使用者 12/12，草圖 ci-out/goal_plan.png、ci-out/goal_account.png）：
 * 存進去的錢留在帳戶裡、只是標記（使用者選甲），帳戶餘額不變，帳戶頁寫「其中存錢目標・可以自由用」。
 */
class GoalTest {
    private val base0 = Defaults.create()
    private val bankId = base0.nextId
    private val cashId = base0.accounts.first().id
    // 玉山銀行初始 $100,000
    private val base = base0.copy(
        accounts = base0.accounts + Account(bankId, "玉山銀行", "img:acc_bank", AccountType.BANK, 100_000L, 1),
        nextId = bankId + 1,
    )
    private val today = LocalDate.of(2026, 12, 12).toEpochDay()
    private val trip = Goal(base.nextId, "日本旅遊", target = 60_000, deadline = LocalDate.of(2027, 4, 1).toEpochDay())
    private val withTrip = base.copy(goals = listOf(trip), nextId = base.nextId + 1)

    @Test
    fun savingKeepsMoneyInTheAccount() {
        val d = withTrip.withGoalSaved(trip.id, bankId, 38_000, today)!!
        // 帳戶餘額、總資產不變；帳戶寫其中存錢目標 $38,000、可以自由用 $62,000
        assertEquals(100_000L, d.balances()[bankId])
        assertEquals(38_000L, d.goals.first().saved)
        val line = d.goalHeldLine(bankId, 100_000)!!
        assertEquals(38_000L, line.held)
        assertEquals(62_000L, line.free)
        assertFalse(line.over)
        assertEquals("其中存錢目標 $38,000・可以自由用 $62,000", line.text)
        assertNull("沒存的帳戶不寫", d.goalHeldLine(cashId, 3_000))
        assertEquals(62_000L, d.goalFree(bankId))
        // 拿出來：只取消標記，最多拿這個帳戶存的
        assertNull(d.withGoalTaken(trip.id, bankId, 40_000, today))
        assertNull(d.withGoalTaken(trip.id, cashId, 1, today))
        val t = d.withGoalTaken(trip.id, bankId, 8_000, today)!!
        assertEquals(30_000L, t.goals.first().saved)
        assertEquals(100_000L, t.balances()[bankId])
        assertEquals(30_000L, t.goalHeld(bankId))
    }

    @Test
    fun accountSpentBelowTheMarkIsRed() {
        val d = withTrip.withGoalSaved(trip.id, bankId, 38_000, today)!!
        // 帳戶只剩 $20,000：寫紅字
        val line = d.goalHeldLine(bankId, 20_000)!!
        assertTrue(line.over)
        assertEquals("存錢目標標了 $38,000，帳戶只剩 $20,000", line.text)
        assertEquals(0L, d.goalFree(bankId, 20_000))
    }

    @Test
    fun archivedGoalsDoNotHoldMoneyAndOneGoalManyAccounts() {
        val d = withTrip.withGoalSaved(trip.id, bankId, 30_000, today)!!.withGoalSaved(trip.id, cashId, 8_000, today)!!
        assertEquals(38_000L, d.goals.first().saved)
        assertEquals(mapOf(bankId to 30_000L, cashId to 8_000L), d.goals.first().byAccount())
        assertEquals(mapOf(bankId to 30_000L, cashId to 8_000L), d.goalHeldAll())
        val arch = d.copy(goals = d.goals.map { it.copy(archived = true) })
        assertEquals(0L, arch.goalHeld(bankId))
        assertNull(arch.goalHeldLine(bankId, 100_000))
        // 帳戶刪掉：那個帳戶的紀錄拿掉
        val gone = d.withGoalAccountGone(cashId)
        assertEquals(30_000L, gone.goals.first().saved)
    }

    @Test
    fun perMonthAndStatus() {
        // 12/12 → 2027/4/1：3 個月又 20 天算 4 個月；還差 $22,000 → 每月 $5,500
        val g = trip.copy(moves = listOf(GoalMove(1, today, bankId, 38_000)))
        assertEquals(4, goalMonthsLeft(today, trip.deadline!!))
        assertEquals(5_500L, g.perMonth(today))
        assertEquals("還有 4 個月，每月要存 $5,500", g.statusText(today))
        // 剛好整數個月：12/12 → 2027/3/12 是 3 個月
        assertEquals(3, goalMonthsLeft(today, LocalDate.of(2027, 3, 12).toEpochDay()))
        // 除不盡無條件進位：還差 $10,000、3 個月 → $3,334
        assertEquals(3_334L, Goal(1, "x", target = 10_000, deadline = LocalDate.of(2027, 3, 12).toEpochDay()).perMonth(today))
        // 過了期限：剩下的全部
        assertEquals(22_000L, g.copy(deadline = today - 1).perMonth(today))
        assertEquals("還差 $22,000・已經過了期限", g.copy(deadline = today - 1).statusText(today))
        // 沒有期限、達成了
        assertNull(g.copy(deadline = null).perMonth(today))
        assertEquals("還差 $22,000・沒有期限，慢慢來", g.copy(deadline = null).statusText(today))
        val done = g.copy(moves = g.moves + GoalMove(2, today, bankId, 22_000))
        assertTrue(done.reached)
        assertNull(done.perMonth(today))
        assertEquals("達成了！", done.statusText(today))
        assertEquals(1f, done.frac)
    }

    @Test
    fun listOrderAndAccountsAllowed() {
        val a = Goal(1, "a", target = 100, moves = listOf(GoalMove(9, 0, 1, 100)))
        val b = Goal(2, "b", target = 100)
        val c = Goal(3, "c", target = 100, archived = true)
        assertEquals(listOf(2L, 1L, 3L), listOf(c, a, b).sortedForList().map { it.id })
        assertTrue(goalAccountOk(base.accMap[bankId]!!))
        assertFalse(goalAccountOk(Account(1, "卡", "", AccountType.CARD, 0, 0)))
        assertFalse(goalAccountOk(Account(1, "日幣", "", AccountType.FOREIGN, 0, 0, currency = "JPY")))
    }

    @Test
    fun savedInBackupAndOldDataHasNone() {
        val d = withTrip.withGoalSaved(trip.id, bankId, 38_000, today)!!
        val back = Codec.decode(Codec.encode(d))
        assertEquals(d.goals, back.goals)
        // 新的 id 不會跟目標、紀錄的 id 撞
        assertTrue(back.nextId > d.goals.first().moves.first().id)
        assertTrue(Codec.decode(Codec.encode(base)).goals.isEmpty())
        assertNotNull(back.goalHeldLine(bankId, 100_000))
    }
}
