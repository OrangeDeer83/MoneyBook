package tw.moneybook.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 隱私與安全（使用者 12/12，草圖 ci-out/lock_plan.png）：開 App 要解鎖、把金額蓋起來 */
class LockTest {
    @After
    fun reset() {
        Money.hidden = false
        Money.widgetHidden = false
        Money.twd = "$"
    }

    @Test
    fun relockAfterLeavingLongEnough() {
        val t = 1_000_000L
        // 1 分鐘：離開 59 秒回來不用解鎖，60 秒要
        assertFalse(shouldRelock(true, 60, t, t + 59_000))
        assertTrue(shouldRelock(true, 60, t, t + 60_000))
        // 馬上：一離開就鎖
        assertTrue(shouldRelock(true, 0, t, t + 1))
        // 沒開解鎖、沒離開過：不鎖
        assertFalse(shouldRelock(false, 0, t, t + 600_000))
        assertFalse(shouldRelock(true, 0, 0L, t))
    }

    @Test
    fun quickAddSkipsUnlock() {
        assertTrue(isQuickAdd("add"))
        assertTrue(isQuickAdd("add:INCOME"))
        assertTrue(isQuickAdd("tpl:12"))
        assertFalse(isQuickAdd("reimb"))
        assertFalse(isQuickAdd("home"))
        assertFalse(isQuickAdd(null))
    }

    @Test
    fun hiddenAmounts() {
        assertEquals("$1,250", formatMoney(1250))
        Money.hidden = true
        // 蓋起來：連正負號都不顯示；外幣、日曆的短格式也蓋
        assertEquals("$***", formatMoney(1250))
        assertEquals("$***", formatMoney(-1250))
        assertEquals("***", formatShort(12_000))
        assertEquals("US$***", formatFx(1250, "USD"))
        // 要存進資料的文字照樣寫真的金額
        assertEquals("$1,250", Money.shown { formatMoney(1250) })
        assertTrue(Money.hidden)
        // 小工具只看自己的開關
        assertEquals("$1,250", widgetMoney(1250))
        Money.widgetHidden = true
        assertEquals("$***", widgetMoney(1250))
    }

    @Test
    fun widgetHiddenOnlyWithLock() {
        val base = Defaults.create()
        Money.sync(base.copy(prefs = base.prefs.copy(lockWidgets = true)))
        assertFalse("沒開解鎖：小工具照常顯示", Money.widgetHidden)
        Money.sync(base.copy(prefs = base.prefs.copy(lockOn = true, lockWidgets = true)))
        assertTrue(Money.widgetHidden)
        // App 裡的眼睛不由存檔同步（由畫面決定）
        Money.sync(base.copy(prefs = base.prefs.copy(hideAmounts = true)))
        assertFalse(Money.hidden)
    }

    @Test
    fun savedAndOldDataDefaults() {
        val base = Defaults.create()
        val d = base.copy(prefs = base.prefs.copy(lockOn = true, lockAfter = 300, lockSecure = false, lockWidgets = true, hideAmounts = true))
        val p = Codec.decode(Codec.encode(d)).prefs
        assertTrue(p.lockOn)
        assertEquals(300, p.lockAfter)
        assertFalse(p.lockSecure)
        assertTrue(p.lockWidgets)
        assertTrue(p.hideAmounts)
        val old = org.json.JSONObject(Codec.encode(base)).also { o ->
            val pp = o.getJSONObject("prefs")
            listOf("lockOn", "lockAfter", "lockSecure", "lockWidgets", "hideAmounts").forEach { pp.remove(it) }
        }
        val op = Codec.decode(old.toString()).prefs
        assertFalse(op.lockOn)
        assertEquals(60, op.lockAfter)
        assertTrue(op.lockSecure)
        assertFalse(op.lockWidgets)
        assertFalse(op.hideAmounts)
    }
}
