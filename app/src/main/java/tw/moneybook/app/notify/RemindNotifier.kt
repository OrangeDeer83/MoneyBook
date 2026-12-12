package tw.moneybook.app.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import tw.moneybook.app.AppData
import tw.moneybook.app.MainActivity
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.Prefs
import tw.moneybook.app.R
import tw.moneybook.app.Store
import tw.moneybook.app.mascotTitle
import tw.moneybook.app.nextNotifyAt
import tw.moneybook.app.remindNotice
import tw.moneybook.app.todayEpoch
import tw.moneybook.app.ui.mascotDefaultName

/**
 * 每天提醒記帳的手機通知（見 Remind.kt）：每天在設定的時間（AlarmManager，跟訂閱的檢查分開）檢查一次。
 * 點通知打開「記一筆」；「今天沒花錢」今天就不再提醒。在 App 裡記了一筆，掛著的通知跟著收掉。
 */
object RemindNotifier {
    const val CHANNEL = "remind"
    const val NOTI_ID = 4401
    const val ACTION_CHECK = "tw.moneybook.app.REMIND_CHECK"
    const val ACTION_QUIET = "tw.moneybook.app.REMIND_QUIET"

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "提醒記帳", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "每天設定的時間，今天還沒記帳時由吉祥物提醒"
            }
        )
    }

    private fun checkIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 40, Intent(ctx, RemindReceiver::class.java).setAction(ACTION_CHECK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** 排下一次檢查（關掉就取消）；App 打開、改設定、開機後都會重排（SubNotifier.schedule 會叫它） */
    fun schedule(ctx: Context, p: Prefs) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = checkIntent(ctx)
        if (!p.remind) {
            am.cancel(pi)
            return
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextNotifyAt(System.currentTimeMillis(), p.remindTime), pi)
    }

    fun cancel(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(NOTI_ID)

    private fun isShown(ctx: Context): Boolean = try {
        ctx.getSystemService(NotificationManager::class.java)?.activeNotifications?.any { it.id == NOTI_ID } == true
    } catch (_: Exception) {
        false
    }

    /** 通知還掛著時，今天記了一筆（或按了今天沒花錢、關掉提醒）就收掉 */
    fun refreshShown(ctx: Context, d: AppData) {
        if (isShown(ctx) && d.remindNotice(todayEpoch(), "") == null) cancel(ctx)
    }

    /** 照今天的情況發通知（不用提醒就不發）；force＝「先送一則試試看」 */
    fun post(ctx: Context, d: AppData, force: Boolean = false) {
        val p = d.prefs
        val n = d.remindNotice(todayEpoch(), p.mascotTitle(::mascotDefaultName), force)
        if (n == null || !SubNotifier.allowed(ctx)) return
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 41,
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open", "add")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val quiet = PendingIntent.getBroadcast(
            ctx, 42, Intent(ctx, RemindReceiver::class.java).setAction(ACTION_QUIET),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_sub)
            .setContentTitle(n.title)
            .setContentText(n.body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, "記一筆", open)
            .addAction(0, "今天沒花錢", quiet)
        SubNotifier.mascotIcon(ctx, p, false)?.let { b.setLargeIcon(it) }
        try {
            NotificationManagerCompat.from(ctx).notify(NOTI_ID, b.build())
        } catch (_: SecurityException) {
            // 沒有通知權限（Android 13 以上被拒絕）：不發
        }
    }
}

/** 定時檢查與通知上的「今天沒花錢」（只收自己 App 發的，不對外開放） */
class RemindReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            RemindNotifier.ACTION_CHECK -> {
                val d = SubNotifier.current(ctx)
                RemindNotifier.post(ctx, d)
                RemindNotifier.schedule(ctx, d.prefs)
            }
            RemindNotifier.ACTION_QUIET -> {
                RemindNotifier.cancel(ctx)
                val vm = MoneyViewModel.live?.get()
                if (vm != null) {
                    vm.remindQuietToday()
                    return
                }
                val store = Store(ctx.filesDir)
                val d = store.load()
                store.save(d.copy(prefs = d.prefs.copy(remindQuietDay = todayEpoch())))
            }
        }
    }
}
