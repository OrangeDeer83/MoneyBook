package tw.moneybook.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.moneybook.app.AboutText
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.R

/**
 * 關於記帳本（草圖 ci-out/about_wipe.png ②③，使用者 12/5 確認）：版本、你的資料、使用前請知道、開發者、開源授權。
 * 文字在 AboutText（repo 的 PRIVACY.md 放同一份）；授權條文放在 res/raw，點一列看英文原文，不用連網。
 */
@Composable
fun AboutScreen(vm: MoneyViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cute = LocalCute.current
    var lic by remember { mutableStateOf<AboutText.License?>(null) }
    fun open(url: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            vm.toast("手機上沒有可以開網頁的 App")
        }
    }
    SubPage("關於記帳本", onBack) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                CuteCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconGlyph("img:ui_ledger", 44.sp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("記帳本", style = MaterialTheme.typography.titleLarge)
                            Text("版本 ${tw.moneybook.app.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                        }
                    }
                }
            }
            item { BulletCard("你的資料", AboutText.DATA) }
            item { BulletCard("使用前請知道", AboutText.NOTICE) }
            item {
                CuteCard(Modifier.fillMaxWidth(), padding = PaddingValues(8.dp)) {
                    Text("開發者", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp, top = 8.dp))
                    Text(AboutText.DEVELOPER, style = MaterialTheme.typography.bodyMedium, color = cute.sub, modifier = Modifier.padding(start = 8.dp, bottom = 2.dp))
                    MenuRow("vec:book", "GitHub", AboutText.REPO.removePrefix("https://")) { open(AboutText.REPO) }
                    MenuRow("vec:pencil", "回報問題、許願", "在 GitHub 開 Issue") { open(AboutText.ISSUES) }
                }
            }
            item {
                CuteCard(Modifier.fillMaxWidth(), padding = PaddingValues(8.dp)) {
                    Text("開源授權", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp, top = 8.dp))
                    AboutText.LICENSES.forEach { l -> MenuRow("vec:tag", l.name, l.license) { lic = l } }
                    Text(
                        "點一列看完整的授權條文（英文原文）", style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
                    )
                }
            }
        }
    }
    lic?.let { l -> LicenseDialog(l) { lic = null } }
}

@Composable
private fun BulletCard(title: String, lines: List<String>) {
    val cute = LocalCute.current
    CuteCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        lines.forEach { s ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text("・", style = MaterialTheme.typography.bodyMedium, color = cute.sub)
                Text(s, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** 授權條文（英文原文，放在 res/raw） */
@Composable
private fun LicenseDialog(l: AboutText.License, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val text = remember(l.raw) {
        val id = if (l.raw == "license_huninn") R.raw.license_huninn else R.raw.license_apache
        ctx.resources.openRawResource(id).bufferedReader().use { it.readText() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(l.license) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(text, style = MaterialTheme.typography.bodySmall) } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("關閉") } },
    )
}
