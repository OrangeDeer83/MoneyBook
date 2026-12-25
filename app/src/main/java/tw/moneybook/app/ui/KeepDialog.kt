package tw.moneybook.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.window.DialogProperties

/*
 * 旋轉畫面時不要取消正在做的事（使用者 12/25）。
 *
 * 1. AndroidManifest 的 configChanges：轉方向時不重建整個畫面，記住的東西（打到一半的字、開著的視窗、勾選）都還在。
 * 2. 這裡的 AlertDialog、Dialog：跟 Compose 原本的一樣，多做一件事——視窗開著時，把開它的那一列留著。
 *    視窗寫在清單（LazyColumn）的某一列裡時，橫拿的畫面比較矮，那一列被擠到畫面外就會被拿掉，視窗也跟著不見。
 *    這個資料夾裡的畫面直接寫 AlertDialog／Dialog（不要 import）就是用這兩個。
 * 3. 直拿、橫拿排法不一樣的頁面（首頁、統計）：視窗和它的狀態放在整頁那一層，不要放在卡片裡。
 */

/** 視窗開著的時候，把清單裡的這一列留著（捲到畫面外也不拿掉） */
@Composable
private fun KeepItem() {
    val item = LocalPinnableContainer.current
    DisposableEffect(item) {
        val pin = item?.pin()
        onDispose { pin?.release() }
    }
}

@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    KeepItem()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest, confirmButton = confirmButton, modifier = modifier,
        dismissButton = dismissButton, icon = icon, title = title, text = text, properties = properties,
    )
}

@Composable
fun Dialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), content: @Composable () -> Unit) {
    KeepItem()
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismissRequest, properties = properties, content = content)
}
