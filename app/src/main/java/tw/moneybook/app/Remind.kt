package tw.moneybook.app

import java.time.LocalDate

/*
 * 每天提醒記帳（使用者 12/12，草圖 ci-out/remind_plan.png）：每天設定的時間檢查一次，
 * 那天有勾、今天還沒記過（打開「今天記過就不提醒」時）、也沒按「今天沒花錢」，就由吉祥物發一則通知。
 * 通知上有「記一筆」和「今天沒花錢」（按了今天就算記過）。手機通知見 notify/RemindNotifier.kt。
 */

/** 每一天都提醒（週一到週日 7 個位元） */
const val REMIND_ALL_DAYS = 0x7F

/** 週幾（1＝週一…7＝週日）在 days 的位元 */
fun remindBit(dayOfWeek: Int): Int = 1 shl (dayOfWeek - 1)

/** 那一天（epoch day）有沒有勾 */
fun remindDayOn(days: Int, day: Long): Boolean = days and remindBit(LocalDate.ofEpochDay(day).dayOfWeek.value) != 0

/** 哪幾天的說明：每天、平日、週末，其他照順序列出（週一、三、五） */
fun remindDaysText(days: Int): String {
    val d = days and REMIND_ALL_DAYS
    val names = "一二三四五六日"
    return when (d) {
        REMIND_ALL_DAYS -> "每天"
        0x1F -> "平日（週一到週五）"
        0x60 -> "週末"
        0 -> "沒有勾任何一天"
        else -> "週" + (1..7).filter { d and remindBit(it) != 0 }.joinToString("、") { names[it - 1].toString() }
    }
}

/** 那一天（epoch day）有沒有記帳：任何帳本有日期是那天的帳就算（餘額調整不算） */
fun AppData.recordedOn(day: Long): Boolean = txns.any { it.day == day && !it.adjust }

data class RemindNotice(val title: String, val body: String)

/**
 * 今天要不要提醒、提醒什麼；不用提醒回傳 null。force＝「先送一則試試看」：開關、日子、記過了都不管
 * name：吉祥物的名字（沒有吉祥物是「記帳本」）
 */
fun AppData.remindNotice(today: Long, name: String, force: Boolean = false): RemindNotice? {
    val p = prefs
    if (!force) {
        if (!p.remind || !remindDayOn(p.remindDays, today)) return null
        if (p.remindQuietDay == today) return null
        if (p.remindSkipDone && recordedOn(today)) return null
    }
    return RemindNotice("$name：今天還沒記帳喔", "花了什麼，趁還記得記一下吧！")
}
