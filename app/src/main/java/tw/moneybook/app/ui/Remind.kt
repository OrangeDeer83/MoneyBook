package tw.moneybook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.mascotTitle
import tw.moneybook.app.remindBit
import tw.moneybook.app.remindDaysText

/**
 * 我的 → 提醒記帳（使用者 12/12，草圖 ci-out/remind_plan.png 甲）：開關、幾點、哪幾天、今天記過就不提醒、先送一則試試看。
 * 打開開關時，Android 13 以上先要「傳送通知」的權限；手機把通知關掉了就提示去設定打開。
 */
@Composable
fun RemindScreen(vm: MoneyViewModel, onBack: () -> Unit) {
    val p = vm.data.prefs
    val cute = LocalCute.current
    val ctx = LocalContext.current
    // 從系統設定回來時重新看一次通知權限
    var tick by remember { mutableIntStateOf(0) }
    @Suppress("DEPRECATION")
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val allowed = remember(tick, p.remind) { tw.moneybook.app.notify.SubNotifier.allowed(ctx) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.setRemind(on = true) else vm.toast("沒有通知權限：到手機設定允許記帳本傳送通知，才收得到提醒")
    }
    var pickTime by remember { mutableStateOf(false) }
    val name = p.mascotTitle(::mascotDefaultName)
    fun openSettings() {
        try {
            ctx.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }
    SubPage("提醒記帳", onBack) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                CuteCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("每天提醒我記帳", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = p.remind,
                            onCheckedChange = { on ->
                                val need = android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(
                                    ctx, android.Manifest.permission.POST_NOTIFICATIONS,
                                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                when {
                                    !on -> vm.setRemind(on = false)
                                    need -> ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                    else -> vm.setRemind(on = true)
                                }
                            },
                            modifier = Modifier.semantics { contentDescription = "每天提醒我記帳" },
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (p.mascot != "none") {
                            Mascot(p.mascot, Mood.HAPPY, Modifier.size(40.dp), animate = false)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            if (p.remind) "$name 會在${remindDaysText(p.remindDays).let { if (it == "每天") "每天" else it + "的" }}${noticeTimeText(p.remindTime)} 提醒你記帳（沒開 App 也會跳通知）"
                            else "打開後，$name 會在你設定的時間用手機通知提醒你記帳",
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                    }
                    if (p.remind && !allowed) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "手機的通知被關掉了，收不到提醒。點這裡打開",
                            style = MaterialTheme.typography.bodySmall, color = cute.expense,
                            modifier = Modifier.clickable { openSettings() }.padding(vertical = 4.dp),
                        )
                    }
                }
            }
            if (p.remind) {
                item {
                    CuteCard(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { pickTime = true }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("提醒時間", style = MaterialTheme.typography.labelLarge, color = cute.sub)
                                Text(noticeTimeText(p.remindTime), style = MaterialTheme.typography.headlineSmall)
                            }
                            Text("改 ›", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                item {
                    CuteCard(Modifier.fillMaxWidth()) {
                        Text("哪幾天", style = MaterialTheme.typography.labelLarge, color = cute.sub)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            "一二三四五六日".forEachIndexed { i, ch ->
                                val bit = remindBit(i + 1)
                                val on = p.remindDays and bit != 0
                                Box(
                                    Modifier.size(38.dp).clip(CircleShape)
                                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable { vm.setRemind(days = p.remindDays xor bit) }
                                        .semantics { role = Role.Checkbox; selected = on; contentDescription = "週$ch" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        ch.toString(), style = MaterialTheme.typography.titleSmall,
                                        color = if (on) MaterialTheme.colorScheme.onPrimary else cute.sub,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            remindDaysText(p.remindDays),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (p.remindDays == 0) cute.expense else cute.sub,
                        )
                    }
                }
                item {
                    CuteCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("今天已經記過就不提醒", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "今天的明細有任何一筆（刷卡通知按記的也算）就不吵你；關掉的話每天都會提醒",
                                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = p.remindSkipDone,
                                onCheckedChange = { vm.setRemind(skipDone = it) },
                                modifier = Modifier.semantics { contentDescription = "今天已經記過就不提醒" },
                            )
                        }
                    }
                }
                item {
                    CuteCard(Modifier.fillMaxWidth()) {
                        Text(
                            "先送一則試試看",
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                                if (allowed) vm.remindTest() else openSettings()
                            }.padding(vertical = 6.dp),
                        )
                        Text(
                            "通知上可以按「記一筆」，或「今天沒花錢」（今天就不再提醒）。",
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                    }
                }
            }
        }
    }
    if (pickTime) TimePickerDialog(p.remindTime, { vm.setRemind(time = it); pickTime = false }, { pickTime = false })
}
