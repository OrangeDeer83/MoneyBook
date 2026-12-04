package tw.moneybook.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 上網抓價與匯率的同意說明（合規檢查第 12 項）：四個同意視窗共用一段，
 * 會自動連網的每個時機都要寫出來，不能只寫「按了才連」。
 */
class NetConsentTest {
    private val t = NET_CONSENT_TEXT

    @Test
    fun saysWhoGetsWhat() {
        assertTrue(t.contains("Yahoo Finance"))
        assertTrue(t.contains("股票代號或幣別代碼"))
        assertTrue(t.contains("不會傳送任何記帳資料"))
        assertTrue("要說 Yahoo 看得到 IP", t.contains("IP"))
    }

    @Test
    fun listsEveryAutomaticFetch() {
        // 打開 App 每天一次（MoneyViewModel.autoFetchOnOpen）
        assertTrue(t.contains("每天第一次打開 App"))
        // 打開投資帳戶、價格放太久（ui/Invest.kt 用同一個 PRICE_STALE_DAYS）
        assertTrue(t.contains("打開投資帳戶"))
        assertTrue(t.contains("$PRICE_STALE_DAYS 天以上沒更新"))
        // 快速加入持股之後（MoneyViewModel.addQuickHoldings）
        assertTrue(t.contains("快速加入持股後"))
        // 記外幣消費、沒有匯率時（ui/FxSpend.kt）
        assertTrue(t.contains("記外幣消費"))
    }

    @Test
    fun doesNotClaimOnlyOnTap() {
        assertFalse(t.contains("完全不連網"))
        assertFalse(t.contains("只有按"))
        assertTrue("要說在哪裡關", t.contains("持股頁下方") && t.contains("設定匯率"))
    }
}
