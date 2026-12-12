package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 每天提醒記帳（使用者 12/12，草圖 ci-out/remind_plan.png） */
class RemindTest {
    private val base = Defaults.create()
    // 2026/12/14 是週一
    private val mon = LocalDate.of(2026, 12, 14).toEpochDay()
    private val sun = LocalDate.of(2026, 12, 20).toEpochDay()
    private fun on(p: Prefs.() -> Prefs = { this }) = base.copy(prefs = base.prefs.copy(remind = true).p())
    private fun txn(day: Long, adjust: Boolean = false) =
        Txn(base.nextId, base.currentBook.id, TxType.EXPENSE, 100, null, base.accounts.first().id, null, day, "", emptyList(), adjust = adjust)

    @Test
    fun remindsOnlyWhenOnAndNothingRecordedToday() {
        assertNull("沒打開不提醒", base.remindNotice(mon, "小鹿"))
        val n = on().remindNotice(mon, "小鹿")
        assertNotNull(n)
        assertEquals("小鹿：今天還沒記帳喔", n!!.title)
        // 今天記了一筆就不提醒；記的是昨天的不算
        val d = on()
        assertNull(d.copy(txns = listOf(txn(mon))).remindNotice(mon, "小鹿"))
        assertNotNull(d.copy(txns = listOf(txn(mon - 1))).remindNotice(mon, "小鹿"))
        // 餘額調整不算記帳
        assertNotNull(d.copy(txns = listOf(txn(mon, adjust = true))).remindNotice(mon, "小鹿"))
        // 關掉「今天記過就不提醒」：記了也提醒
        assertNotNull(on { copy(remindSkipDone = false) }.copy(txns = listOf(txn(mon))).remindNotice(mon, "小鹿"))
    }

    @Test
    fun quietTodayAndDaysOfWeek() {
        // 按了「今天沒花錢」：今天不提醒，明天照常
        val q = on { copy(remindQuietDay = mon) }
        assertNull(q.remindNotice(mon, "小鹿"))
        assertNotNull(q.remindNotice(mon + 1, "小鹿"))
        // 只勾平日：週一提醒、週日不提醒
        val weekdays = on { copy(remindDays = 0x1F) }
        assertNotNull(weekdays.remindNotice(mon, "小鹿"))
        assertNull(weekdays.remindNotice(sun, "小鹿"))
        assertTrue(remindDayOn(remindBit(7), sun))
        assertFalse(remindDayOn(remindBit(1), sun))
        // 試試看：什麼都不管
        assertNotNull(base.remindNotice(sun, "小鹿", force = true))
    }

    @Test
    fun daysText() {
        assertEquals("每天", remindDaysText(REMIND_ALL_DAYS))
        assertEquals("平日（週一到週五）", remindDaysText(0x1F))
        assertEquals("週末", remindDaysText(0x60))
        assertEquals("週一、三、五", remindDaysText(remindBit(1) or remindBit(3) or remindBit(5)))
        assertEquals("沒有勾任何一天", remindDaysText(0))
    }

    @Test
    fun savedAndOldDataDefaults() {
        val d = on { copy(remindTime = 21 * 60 + 30, remindDays = 0x1F, remindSkipDone = false, remindQuietDay = mon) }
        val back = Codec.decode(Codec.encode(d)).prefs
        assertTrue(back.remind)
        assertEquals(21 * 60 + 30, back.remindTime)
        assertEquals(0x1F, back.remindDays)
        assertFalse(back.remindSkipDone)
        assertEquals(mon, back.remindQuietDay)
        // 舊資料沒有這些欄位：關著、晚上 10 點、每天、記過就不提醒
        val old = org.json.JSONObject(Codec.encode(base)).also { o ->
            val p = o.getJSONObject("prefs")
            listOf("remind", "remindTime", "remindDays", "remindSkipDone", "remindQuietDay").forEach { p.remove(it) }
        }
        val op = Codec.decode(old.toString()).prefs
        assertFalse(op.remind)
        assertEquals(22 * 60, op.remindTime)
        assertEquals(REMIND_ALL_DAYS, op.remindDays)
        assertTrue(op.remindSkipDone)
        assertEquals(-1L, op.remindQuietDay)
    }
}
