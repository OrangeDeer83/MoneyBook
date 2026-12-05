package tw.moneybook.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 關於記帳本（合規檢查第 1、2、3、17、19 項）：App 裡的文字和 repo 的 PRIVACY.md 要一致，
 * 授權條文要真的放在 App 裡（res/raw），而且是對的那一份。
 */
class AboutTextTest {
    // 單元測試的工作資料夾是 app/
    private val privacy = File("../PRIVACY.md").readText()

    @Test
    fun privacyMdHasEveryLine() {
        (AboutText.DATA + AboutText.NOTICE).forEach { s ->
            assertTrue("PRIVACY.md 少了「$s」", privacy.contains("- $s"))
        }
        AboutText.LICENSES.forEach { l ->
            assertTrue("PRIVACY.md 少了 ${l.name}", privacy.contains("- ${l.name}：${l.license}"))
        }
        assertTrue(privacy.contains(AboutText.DEVELOPER))
        assertTrue(privacy.contains(AboutText.ISSUES))
    }

    @Test
    fun dataSaysWhatLeavesThePhone() {
        val all = AboutText.DATA.joinToString("\n")
        // 跟同意視窗、備份規則一致：Google 備份、刷卡通知原文不備份、只送代號給 Yahoo、IP；Google 備份要自己到雲端硬碟刪
        listOf("Google 帳戶", "原文不會", "7 天", "Yahoo Finance", "IP 位址",  "不會送出記帳資料", "雲端硬碟").forEach {
            assertTrue("你的資料要寫「$it」", all.contains(it))
        }
    }

    @Test
    fun licenseTextsAreBundled() {
        val raws = AboutText.LICENSES.map { it.raw }.toSet()
        raws.forEach { assertTrue("res/raw 少了 $it", File("src/main/res/raw/$it.txt").exists()) }
        val ofl = File("src/main/res/raw/license_huninn.txt").readText()
        assertTrue(ofl.contains("SIL OPEN FONT LICENSE Version 1.1"))
        assertTrue(ofl.contains("jf open huninn"))
        assertTrue(ofl.contains("MOTOYA"))
        val apache = File("src/main/res/raw/license_apache.txt").readText()
        assertTrue(apache.contains("Apache License"))
        assertTrue(apache.contains("Version 2.0, January 2004"))
    }
}
