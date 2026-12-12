package tw.moneybook.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tw.moneybook.app.InstLog
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.instLogDay
import tw.moneybook.app.instLogGroups
import tw.moneybook.app.instLogMd
import tw.moneybook.app.instLogStates
import tw.moneybook.app.instLogsOf
import tw.moneybook.app.instRestoreLine
import tw.moneybook.app.instRestoreTitle
import tw.moneybook.app.instScope
import tw.moneybook.app.isLastRestore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * 最近分期紀錄（使用者 12/12，草圖 ci-out/inst_history.png、ci-out/inst_history2.png）：
 * group == null：全部（我的 → 最近分期紀錄），一組一列、照最近一次排；點進去是那組的紀錄（新的在上面）
 */

/** 「今天 14:30」「昨天 09:10」「12/12 20:05」 */
private fun whenText(ms: Long): String {
    val day = instLogDay(ms)
    val today = LocalDate.now().toEpochDay()
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime()
    val hm = "%02d:%02d".format(t.hour, t.minute)
    return when (day) {
        today -> "今天 $hm"
        today - 1 -> "昨天 $hm"
        else -> "${instLogMd(ms)} $hm"
    }
}

@Composable
fun InstLogScreen(vm: MoneyViewModel, group: Long?, onOpen: (Long) -> Unit, onBack: () -> Unit) {
    if (group == null) InstLogGroups(vm, onOpen, onBack) else InstLogGroup(vm, group, onBack)
}

@Composable
private fun InstLogGroups(vm: MoneyViewModel, onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val cute = LocalCute.current
    val groups = vm.data.instLogGroups(System.currentTimeMillis())
    SubPage("最近分期紀錄", onBack) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    "最近 30 天改過的分期，一組一列，點開看那組改過什麼、可以改回去。整組刪除的也在這裡。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
            }
            if (groups.isEmpty()) item {
                CuteCard(Modifier.fillMaxWidth()) {
                    Text("最近 30 天還沒有改過分期", style = MaterialTheme.typography.bodyMedium)
                    Text("在分期的修改頁點「分期 x/y ›」整組重新編輯、結清、刪掉，或改了某一期，都會記在這裡", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                }
            }
            items(groups, key = { it.first().group }) { logs ->
                val last = logs.maxBy { it.at }
                CuteCard(
                    Modifier.fillMaxWidth().semantics { contentDescription = "分期紀錄：${last.name}" },
                    onClick = { onOpen(last.group) },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(last.name, style = MaterialTheme.typography.titleSmall)
                        Text("  ${logs.size} 筆紀錄", style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.weight(1f))
                        Text(whenText(last.at), style = MaterialTheme.typography.bodySmall, color = cute.sub)
                        Text("  ›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Text("最近：${last.title}", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                }
            }
        }
    }
}

@Composable
private fun InstLogGroup(vm: MoneyViewModel, group: Long, onBack: () -> Unit) {
    val cute = LocalCute.current
    val d = vm.data
    val logs = d.instLogsOf(group)
    val states = instLogStates(logs)
    var ask by remember { mutableStateOf<InstLog?>(null) }
    val name = logs.lastOrNull()?.name ?: "分期"
    SubPage("最近分期紀錄・$name", onBack) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    "新的在上面，留 30 天。灰的是被後來的「改回」蓋掉了，不能單獨按；蓋掉它的那筆取消了就會恢復。改回去也會記一筆，可以再改回來。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
            }
            if (logs.isEmpty()) item {
                CuteCard(Modifier.fillMaxWidth()) { Text("最近 30 天這組還沒改過", style = MaterialTheme.typography.bodyMedium) }
            }
            items(logs.reversed(), key = { it.id }) { e ->
                val st = states[e.id]
                val ok = st?.canRestore == true
                CuteCard(Modifier.fillMaxWidth(), color = if (ok) cute.card else cute.soft, padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                            color = if (ok) MaterialTheme.colorScheme.onSurface else cute.sub, modifier = Modifier.weight(1f),
                        )
                        Text(whenText(e.at), style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    }
                    for (l in e.lines) Text(l, style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(st?.grey ?: "", style = MaterialTheme.typography.labelSmall, color = cute.sub, modifier = Modifier.weight(1f))
                        if (ok) TextButton(
                            onClick = { if (vm.data.isLastRestore(e)) vm.restoreInstLog(e.id) else ask = e },
                            modifier = Modifier.semantics { contentDescription = "改回去：${e.title}" },
                        ) { Text("改回去") }
                    }
                }
            }
        }
    }
    ask?.let { e -> InstRestoreDialog(vm, e, states[e.id]?.later ?: emptyList(), onDismiss = { ask = null }) { ask = null; vm.restoreInstLog(e.id) } }
}

/** 改回去之前先確認：會變成怎樣，之後的紀錄也會一起回去的用紅字（草圖 ci-out/inst_history.png ③、inst_history2.png ③） */
@Composable
private fun InstRestoreDialog(vm: MoneyViewModel, e: InstLog, later: List<InstLog>, onDismiss: () -> Unit, onOk: () -> Unit) {
    val cute = LocalCute.current
    val cur = vm.data.instScope(e)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${instRestoreTitle(e)}？") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${e.name}：${instRestoreLine(cur, e.before, e.whole)}", style = MaterialTheme.typography.bodyMedium)
                if (later.isNotEmpty()) Text(
                    "那次之後的 ${later.size} 筆紀錄（${later.joinToString("、") { "${instLogMd(it.at)} ${it.title}" }}）也會一起回去。",
                    style = MaterialTheme.typography.bodyMedium, color = cute.expense,
                )
                Text("改回去也會記一筆，之後可以再按回來。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
            }
        },
        confirmButton = { TextButton(onClick = onOk) { Text("改回去") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
