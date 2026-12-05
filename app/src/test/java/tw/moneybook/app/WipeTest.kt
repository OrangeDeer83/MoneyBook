package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 清除所有資料（合規檢查第 20 項）：存檔換成剛安裝時的預設，
 * 舊版的資料、壞掉的副本也要刪掉，不然重新讀檔時會被搬回來。
 */
class WipeTest {
    private fun dir(): File = Files.createTempDirectory("wipe").toFile()

    @Test
    fun wipeLeavesFreshInstallData() {
        val dir = dir()
        val store = Store(dir)
        val d0 = Defaults.create()
        val cash = d0.accounts.first()
        val t = Txn(id = 999, bookId = d0.books.first().id, type = TxType.EXPENSE, amount = 120, categoryId = d0.categories.first().id, accountId = cash.id, toAccountId = null, day = 20000L, note = "", tags = emptyList())
        store.save(d0.copy(txns = listOf(t)))
        File(dir, "moneybook.json").writeText("""{"txns":[]}""")
        File(dir, "moneybook_v2.broken.json").writeText("x")
        File(dir, "moneybook_v2.json.tmp").writeText("x")

        val wiped = store.wipe()
        assertTrue(wiped.txns.isEmpty())
        assertFalse(File(dir, "moneybook.json").exists())
        assertFalse(File(dir, "moneybook_v2.broken.json").exists())
        assertFalse(File(dir, "moneybook_v2.json.tmp").exists())

        // 重新打開 App 讀到的是預設資料（不是舊的）
        val again = Store(dir).load()
        assertTrue(again.txns.isEmpty())
        assertEquals(Codec.encode(Defaults.create()), Codec.encode(again))
        dir.deleteRecursively()
    }

    @Test
    fun wipeKeepsOtherFilesAlone() {
        // 刷卡通知的檔案由 ViewModel 另外清（CardNotiLog.clear）；Store.wipe 只動記帳資料的檔案
        val dir = dir()
        File(dir, "card_notis.json").writeText("[]")
        Store(dir).wipe()
        assertTrue(File(dir, "card_notis.json").exists())
        assertTrue(File(dir, "moneybook_v2.json").exists())
        dir.deleteRecursively()
    }
}
