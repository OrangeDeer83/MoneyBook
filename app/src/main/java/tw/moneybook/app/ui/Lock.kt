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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import tw.moneybook.app.LOCK_AFTER_CHOICES
import tw.moneybook.app.MoneyViewModel

/**
 * 叫出手機的解鎖視窗（指紋、臉或螢幕鎖），結果 true＝通過。由 MainActivity 提供（見 MainActivity.authenticate）；
 * 參數：標題、結果
 */
val LocalAuth = staticCompositionLocalOf<(String, (Boolean) -> Unit) -> Unit> { { _, cb -> cb(false) } }

/** 手機有沒有設螢幕鎖（沒有的話不能開「開記帳本要解鎖」） */
fun deviceSecure(ctx: android.content.Context): Boolean =
    ctx.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true

/**
 * 鎖住的畫面：蓋在最上面（用全螢幕的對話框，連之前開著的對話框也蓋住），一出現就自動叫出解鎖視窗；
 * 取消了就停在這頁，按「解鎖」再試；按返回回到桌面
 */
@Composable
fun LockScreen(vm: MoneyViewModel, auto: Boolean) {
    val auth = LocalAuth.current
    val ctx = LocalContext.current
    val cute = LocalCute.current
    val p = vm.data.prefs
    fun unlock() = auth("解鎖記帳本") { ok -> if (ok) vm.unlocked() }
    LaunchedEffect(Unit) { if (auto) unlock() }
    Dialog(
        onDismissRequest = { (ctx as? android.app.Activity)?.moveTaskToBack(true) },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                if (p.mascot != "none") Mascot(p.mascot, Mood.SLEEPY, Modifier.size(140.dp))
                else IconGlyph("vec:lock", androidx.compose.ui.unit.TextUnit(48f, androidx.compose.ui.unit.TextUnitType.Sp))
                Spacer(Modifier.height(20.dp))
                Text("記帳本已上鎖", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text("用手機的指紋、臉或螢幕鎖解鎖", style = MaterialTheme.typography.bodyMedium, color = cute.sub, textAlign = TextAlign.Center)
                Spacer(Modifier.height(28.dp))
                Button(colors = fillButtonColors(), onClick = { unlock() }, modifier = Modifier.width(200.dp).height(48.dp)) { Text("解鎖") }
            }
        }
    }
}

/**
 * 我的 → 隱私與安全（草圖 ci-out/lock_plan.png 甲）：開記帳本要解鎖（開、關都要先解鎖一次）、離開多久後要重新解鎖、
 * 切換 App 時把畫面蓋住、桌面小工具也隱藏金額；另外一區是「把金額蓋起來」（跟首頁的眼睛一樣）
 */
@Composable
fun PrivacyScreen(vm: MoneyViewModel, onBack: () -> Unit) {
    val p = vm.data.prefs
    val cute = LocalCute.current
    val ctx = LocalContext.current
    val auth = LocalAuth.current
    var noLock by remember { mutableStateOf(false) }
    SubPage("隱私與安全", onBack) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                CuteCard(Modifier.fillMaxWidth()) {
                    SwitchLine(
                        "開記帳本要解鎖", "用手機的指紋、臉或螢幕鎖密碼；不另外設密碼，不會被鎖在外面", p.lockOn,
                    ) { on ->
                        when {
                            on && !deviceSecure(ctx) -> noLock = true
                            // 開、關都要先解鎖一次（確定是手機的主人）
                            else -> auth(if (on) "確認是你，再打開解鎖" else "確認是你，再關掉解鎖") { ok -> if (ok) vm.setLock(on = on) }
                        }
                    }
                }
            }
            if (p.lockOn) {
                item {
                    CuteCard(Modifier.fillMaxWidth()) {
                        Text("離開多久後要重新解鎖", style = MaterialTheme.typography.labelLarge, color = cute.sub)
                        Spacer(Modifier.height(6.dp))
                        ChipRow {
                            LOCK_AFTER_CHOICES.forEach { (v, l) -> CuteChip(l, p.lockAfter == v, { vm.setLock(after = v) }) }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (p.lockAfter == 0) "一離開記帳本（回到桌面、切到別的 App）就鎖起來"
                            else "離開記帳本超過 ${LOCK_AFTER_CHOICES.firstOrNull { it.first == p.lockAfter }?.second ?: "${p.lockAfter} 秒"} 再回來要解鎖",
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                    }
                }
                item {
                    CuteCard(Modifier.fillMaxWidth()) {
                        SwitchLine("切換 App 時把畫面蓋住", "最近使用的 App 清單看不到帳（也不能截圖）", p.lockSecure) { vm.setLock(secure = it) }
                    }
                }
                item {
                    CuteCard(Modifier.fillMaxWidth()) {
                        SwitchLine("桌面小工具也隱藏金額", "打開後小工具上的金額顯示成 \$***", p.lockWidgets) { vm.setLock(widgets = it) }
                    }
                }
                item {
                    Text(
                        "從桌面小工具或通知按「記一筆」不用解鎖，只開記一筆的畫面，記完回到鎖住的畫面。刷卡通知、訂閱到期通知照常收。",
                        style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            item {
                CuteCard(Modifier.fillMaxWidth()) {
                    SwitchLine(
                        "把金額蓋起來", "金額都顯示成 \$***，適合在公共場合打開；首頁「本月支出」右邊的眼睛也可以切換。記一筆時照常顯示",
                        p.hideAmounts,
                    ) { vm.setHideAmounts(it) }
                }
            }
        }
    }
    if (noLock) {
        AlertDialog(
            onDismissRequest = { noLock = false },
            title = { Text("手機還沒設定螢幕鎖") },
            text = { Text("記帳本用手機本身的指紋、臉或螢幕鎖解鎖。請先到手機設定加一個螢幕鎖（圖形、PIN 碼或密碼），再回來打開。") },
            confirmButton = {
                TextButton(onClick = {
                    noLock = false
                    try {
                        ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {
                    }
                }) { Text("去設定") }
            },
            dismissButton = { TextButton(onClick = { noLock = false }) { Text("先不要") } },
        )
    }
}

@Composable
private fun SwitchLine(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = LocalCute.current.sub)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = title })
    }
}

/** 首頁「本月支出」右邊的眼睛：把金額蓋起來／顯示 */
@Composable
fun HideEye(vm: MoneyViewModel, modifier: Modifier = Modifier) {
    val hidden = vm.data.prefs.hideAmounts
    Box(
        modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).clickable { vm.setHideAmounts(!hidden) }
            .semantics { contentDescription = if (hidden) "顯示金額" else "把金額蓋起來" },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides LocalCute.current.sub) {
            IconGlyph(if (hidden) "vec:eye_off" else "vec:eye", androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp))
        }
    }
}
