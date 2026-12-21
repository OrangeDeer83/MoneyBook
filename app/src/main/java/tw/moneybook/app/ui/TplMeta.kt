package tw.moneybook.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.TPL_NAME_MAX

/**
 * 常用記帳的名稱和圖示（使用者 12/21：名稱和圖示只在這個彈出視窗改，點卡片進去只改實際內容）。
 * 用在：新增常用記帳按完成、記一筆「存為常用」、常用記帳清單的「改名稱和圖示」和點圖示。
 * 按取消什麼都不改；按儲存才呼叫 [onSave]（名稱已經去掉前後空白）。
 */
@Composable
fun TplMetaDialog(
    vm: MoneyViewModel,
    title: String,
    hint: String?,
    initName: String,
    initIcon: String,
    catEmoji: String?,
    catColor: Int,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String) -> Unit,
) {
    val cute = LocalCute.current
    var name by rememberSaveable { mutableStateOf(initName.take(TPL_NAME_MAX)) }
    var icon by rememberSaveable { mutableStateOf(initIcon) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val tries = rememberNeedTries()
    val need = firstNeed(if (name.isBlank()) Need("name", "請輸入常用記帳的名稱") else null)
    val nv = NeedView(need, tries.count)
    val fallback = catEmoji ?: "img:ui_favorite"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = cute.sub)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 圖示：點一下換；沒換就用分類的圖示（跟訂閱的名稱左邊一樣）
                    Box(
                        Modifier.clip(RoundedCornerShape(18.dp)).clickable { picking = true }
                            .semantics { contentDescription = "換圖示" },
                    ) { CatBubble(icon.ifEmpty { fallback }, catColor, 52.dp) }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (icon.isEmpty()) "點圖示可以換；沒換就用分類的圖示" else "點圖示可以再換或改回分類的圖示",
                        style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    name, { name = it.take(TPL_NAME_MAX) }, label = { Text("名稱") }, singleLine = true,
                    isError = nv.on("name"),
                    supportingText = nv.supporting("name") ?: { Text("${name.length}/$TPL_NAME_MAX", modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (need != null) tries.count++ else onSave(name.trim(), icon) }) { Text("儲存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
    ItemIconPicker(vm, icon, fallback, picking, { picking = false }) { icon = it }
}
