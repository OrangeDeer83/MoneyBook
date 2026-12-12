package tw.moneybook.app

/*
 * 隱私與安全（使用者 12/12，草圖 ci-out/lock_plan.png）：
 * 開 App 要解鎖——用手機本身的指紋、臉或螢幕鎖（不另外設 App 密碼，不會被鎖在外面）；離開超過設定的時間回來要重新解鎖。
 * 從桌面小工具或通知「記一筆」不用解鎖（只開記一筆，記完回到鎖住的畫面；使用者選的）。
 * 把金額蓋起來（首頁的眼睛）跟解鎖分開，兩個可以一起用。畫面見 ui/Lock.kt，解鎖視窗見 MainActivity.authenticate。
 */

/** 離開多久後要重新解鎖（秒）：馬上、1 分鐘、5 分鐘 */
val LOCK_AFTER_CHOICES: List<Pair<Int, String>> = listOf(0 to "馬上", 60 to "1 分鐘", 300 to "5 分鐘")

/** 離開（leftAt，毫秒；0＝沒有離開過）之後回來（now），要不要重新鎖起來 */
fun shouldRelock(lockOn: Boolean, lockAfterSec: Int, leftAt: Long, now: Long): Boolean =
    lockOn && leftAt > 0L && now - leftAt >= lockAfterSec * 1000L

/** 桌面小工具、通知要開的頁面是不是「記一筆」（鎖著也可以直接記，不用解鎖） */
fun isQuickAdd(open: String?): Boolean =
    open != null && (open == "add" || open.startsWith("add:") || open.startsWith("tpl:"))
