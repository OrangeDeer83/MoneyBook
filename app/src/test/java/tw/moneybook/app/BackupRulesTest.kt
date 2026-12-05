package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.moneybook.app.notify.CardNotiLog
import java.io.File

/**
 * 系統備份（合規檢查第 12、20 項，使用者 12/5 選「保留，但不備份刷卡通知原文」）：
 * Google 備份、換手機搬資料照常帶記帳資料，刷卡通知原文的檔案要排除；
 * 改了原文的檔名，規則檔也要一起改。
 */
class BackupRulesTest {
    // 單元測試的工作資料夾是 app/
    private fun res(path: String) = File("src/main/$path").readText()

    private fun excludes(xml: String): List<String> =
        Regex("""<exclude\s+domain="file"\s+path="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toList()

    @Test
    fun manifestUsesBothRuleFiles() {
        val m = res("AndroidManifest.xml")
        assertTrue(m.contains("android:allowBackup=\"true\""))
        assertTrue(m.contains("android:fullBackupContent=\"@xml/backup_rules\""))
        assertTrue(m.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
    }

    @Test
    fun oldAndroidSkipsOnlyTheRawNotifications() {
        assertEquals(listOf(CardNotiLog.FILE), excludes(res("res/xml/backup_rules.xml")))
    }

    @Test
    fun newAndroidSkipsRawNotificationsInCloudAndDeviceTransfer() {
        val xml = res("res/xml/data_extraction_rules.xml")
        val cloud = xml.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        val transfer = xml.substringAfter("<device-transfer>").substringBefore("</device-transfer>")
        assertEquals(listOf(CardNotiLog.FILE), excludes(cloud))
        assertEquals(listOf(CardNotiLog.FILE), excludes(transfer))
        // 只排除、不用 include：沒列到的（記帳資料）照常備份
        assertTrue(!xml.contains("<include"))
    }
}
