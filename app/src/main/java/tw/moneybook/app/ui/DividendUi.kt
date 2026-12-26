package tw.moneybook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tw.moneybook.app.Account
import tw.moneybook.app.Currencies
import tw.moneybook.app.DIVIDEND_CAT
import tw.moneybook.app.Dividend
import tw.moneybook.app.DivReturn
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.Trade
import tw.moneybook.app.defaultDividendAccount
import tw.moneybook.app.dividendAccounts
import tw.moneybook.app.dividendGross
import tw.moneybook.app.formatFx
import tw.moneybook.app.formatMoney
import tw.moneybook.app.fxPlain
import tw.moneybook.app.isForeign
import tw.moneybook.app.netMinor
import tw.moneybook.app.netTwd
import tw.moneybook.app.portfolio
import tw.moneybook.app.qtyText
import tw.moneybook.app.rateOf
import tw.moneybook.app.rateText
import tw.moneybook.app.sharesAt
import tw.moneybook.app.withDividendRemoved
import tw.moneybook.app.withDividendSaved
import java.time.LocalDate

/** 金額（最小單位）→ 文字：台幣或外幣 */
private fun minorText(v: Long, currency: String) = if (currency.isEmpty()) formatMoney(v) else formatFx(v, currency)

/** 數字 → 輸入框的文字（沒有千分位、去掉多餘的 0）；0 是空白 */
private fun plain(v: Double): String = if (v <= 0.0) "" else java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()

/** 投資帳戶、持股頁記錄清單的一項：買賣或股利，照日期由新到舊 */
internal class HoldingRow(val trade: Trade?, val div: Dividend?) {
    val day: Long get() = trade?.day ?: div!!.day
    val id: Long get() = trade?.id ?: div!!.id
}

internal fun holdingRows(trades: List<Trade>, divs: List<Dividend>): List<HoldingRow> =
    (trades.map { HoldingRow(it, null) } + divs.map { HoldingRow(null, it) })
        .sortedWith(compareByDescending<HoldingRow> { it.day }.thenByDescending { it.id })

/** 一筆股利記錄：往左滑刪除，點了修改（草圖 ci-out/dividend.png ③） */
@Composable
internal fun DividendRow(vm: MoneyViewModel, v: Dividend, onClick: () -> Unit) {
    val cute = LocalCute.current
    val c = if (v.stock) MaterialTheme.colorScheme.primary else cute.income
    SwipeRow(onDelete = { vm.deleteDividend(v.id) }) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cute.card)
                .clickable { onClick() }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (v.stock) "配" else "息", style = MaterialTheme.typography.labelMedium, color = c,
                modifier = Modifier.clip(CircleShape).background(c.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (v.name.isNotBlank()) "${v.name} ${v.symbol}" else v.symbol, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                val sym = if (v.currency.isEmpty()) "" else Currencies.of(v.currency).symbol
                Text(
                    if (v.stock) "股票股利"
                    else (if (v.perShare > 0.0 && v.qty > 0.0) "每股 $sym${rateText(v.perShare)} × ${qtyText(v.qty)} 股" else "現金股利") +
                        if (v.fee > 0.0) "・扣 $sym${plain(v.fee)}" else "",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, maxLines = 1,
                )
                Text(
                    dayLabel(v.day) + if (!v.stock && v.currency.isNotEmpty()) "・匯率 ${rateText(v.rate)}" else "",
                    style = MaterialTheme.typography.labelSmall, color = cute.sub, maxLines = 1,
                )
            }
            Text(if (v.stock) "+${qtyText(v.qty)} 股" else "+${formatMoney(v.netTwd)}", fontWeight = FontWeight.SemiBold, color = c)
        }
    }
}

/** 投資成效卡片最下面：不含股利、股利、含股利分開寫，看得出是漲的還是領的（草圖 ④ 下半） */
@Composable
internal fun DivReturnBox(r: DivReturn) {
    val cute = LocalCute.current
    @Composable
    fun line(label: String, v: Long, pct: Double?, bold: Boolean = false) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label, style = MaterialTheme.typography.bodyMedium, color = if (bold) cute.ink else cute.sub,
                fontWeight = if (bold) FontWeight.SemiBold else null, modifier = Modifier.weight(1f),
            )
            Text(
                gainText(v, pct), style = MaterialTheme.typography.bodyMedium, color = if (v >= 0L) cute.income else cute.expense,
                fontWeight = if (bold) FontWeight.SemiBold else null,
            )
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cute.soft).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        line("不含股利", r.gain, r.pct)
        // 賣掉過一部分：賣掉的那幾股領的不能拿來跟剩下的成本比
        line(if (r.div == r.allDiv) "股利" else "股利（還持有的股份）", r.div, null)
        Box(Modifier.fillMaxWidth().height(1.dp).background(cute.sub.copy(alpha = 0.25f)))
        line("含股利", r.total, r.totalPct, bold = true)
    }
}

/** 記股利（edit 有給就是修改）：現金股利、股票股利（草圖 ci-out/dividend.png ①②） */
@Composable
internal fun DividendDialog(vm: MoneyViewModel, a: Account, initialSymbol: String, edit: Dividend? = null, onDismiss: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    // 可以選的：持有的（市值大的在前面），再來是賣光的（賣掉以後才入帳的股利）
    val names = remember(d, a.id) {
        val held = d.portfolio(a.id).positions.map { it.symbol to it.name }
        val sold = d.trades.filter { it.accountId == a.id }.sortedByDescending { it.day }.map { it.symbol to it.name }
        (held + sold).distinctBy { it.first }
    }
    var stock by remember { mutableStateOf(edit?.stock ?: false) }
    var symbol by remember { mutableStateOf(edit?.symbol ?: initialSymbol.ifEmpty { names.firstOrNull()?.first ?: "" }) }
    var day by remember { mutableStateOf(edit?.day ?: LocalDate.now().toEpochDay()) }
    var datePick by remember { mutableStateOf(false) }
    var pickCash by remember { mutableStateOf(false) }
    // 幣別跟著這一檔的買賣（美股是美金）
    val cur = edit?.currency ?: d.trades.filter { it.accountId == a.id && it.symbol == symbol }.maxWithOrNull(compareBy({ it.day }, { it.id }))?.currency ?: ""
    val dec = if (cur.isEmpty()) 0 else Currencies.of(cur).decimals
    var per by remember { mutableStateOf(plain(edit?.perShare ?: 0.0)) }
    var qty by remember { mutableStateOf(if (edit != null && !edit.stock) plain(edit.qty) else "") }
    // 自己改過股數，換日期、換一檔就不再自動帶
    var qtyTouched by remember { mutableStateOf(edit != null) }
    var gross by remember { mutableStateOf(if (edit != null && !edit.stock) plain(edit.gross) else "") }
    var fee by remember { mutableStateOf(plain(edit?.fee ?: 0.0)) }
    var got by remember { mutableStateOf(if (edit?.stock == true) plain(edit.qty) else "") }
    val oldCash = edit?.txnId?.let { d.txnMap[it]?.accountId }
    var cash by remember { mutableStateOf(if (edit != null && !edit.stock) oldCash else d.defaultDividendAccount(a, cur)) }
    var cashTouched by remember { mutableStateOf(edit != null) }
    var rateInput by remember { mutableStateOf(if (edit != null && edit.rate > 0.0) rateText(edit.rate) else "") }
    var rateTouched by remember { mutableStateOf(edit != null && edit.rate > 0.0) }

    fun calcGross() {
        val p = per.toDoubleOrNull() ?: 0.0
        val q = qty.toDoubleOrNull() ?: 0.0
        if (p > 0.0 && q > 0.0) gross = java.math.BigDecimal(fxPlain(dividendGross(p, q, cur), dec)).stripTrailingZeros().toPlainString()
    }
    LaunchedEffect(symbol, day) {
        if (!qtyTouched) {
            qty = plain(d.sharesAt(a.id, symbol, day))
            calcGross()
        }
    }
    LaunchedEffect(symbol, cur) {
        if (!cashTouched) cash = d.defaultDividendAccount(a, cur)
        if (!rateTouched) rateInput = if (cur.isEmpty()) "" else d.rateOf(cur)?.let { rateText(it) } ?: ""
    }

    val p = per.toDoubleOrNull() ?: 0.0
    val q = qty.toDoubleOrNull() ?: 0.0
    val g = gross.toDoubleOrNull() ?: 0.0
    val f = fee.toDoubleOrNull() ?: 0.0
    val gotQ = got.toDoubleOrNull() ?: 0.0
    val rt = if (cur.isEmpty()) 0.0 else rateInput.toDoubleOrNull() ?: 0.0
    // 配息金額自己打的、跟每股 × 股數差很多，就不留每股（免得記錄上兩個對不起來）
    val perOk = p > 0.0 && q > 0.0 && kotlin.math.abs(p * q - g) <= maxOf(1.0, g * 0.01)
    val made = Dividend(
        id = edit?.id ?: 0L, accountId = a.id, symbol = symbol, name = edit?.name ?: names.firstOrNull { it.first == symbol }?.second ?: "",
        day = day, stock = stock, qty = if (stock) gotQ else if (perOk) q else 0.0, perShare = if (perOk) p else 0.0,
        gross = g, fee = f, currency = cur, rate = rt,
    )
    val net = if (stock || g <= 0.0) 0L else made.netMinor
    val tries = rememberNeedTries()
    val need = if (stock) firstNeed(
        if (symbol.isEmpty()) Need("symbol", "請選擇是哪一檔") else null,
        if (gotQ <= 0.0) Need("got", "請輸入拿到幾股") else null,
    ) else firstNeed(
        if (symbol.isEmpty()) Need("symbol", "請選擇是哪一檔") else null,
        if (g <= 0.0) Need("gross", "請輸入每股配多少，或直接打配息金額") else null,
        if (net <= 0L) Need("fee", "扣掉的錢要比配息金額少") else null,
        if (cur.isNotEmpty() && rt <= 0.0) Need("rate", "請輸入匯率（1 $cur = 幾元台幣）") else null,
    )
    val nv = NeedView(need, tries.count)
    val cashAcc = cash?.let { d.accMap[it] }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (edit != null) "修改股利" else "記股利") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipRow {
                    // 修改時種類、哪一檔鎖住
                    if (edit == null || !stock) CuteChip("現金股利", !stock, { if (edit == null) stock = false })
                    if (edit == null || stock) CuteChip("股票股利", stock, { if (edit == null) stock = true })
                    CuteChip(dayLabel(day), false, { datePick = true }, icon = "vec:calendar")
                }
                Text("哪一檔", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                ChipRow {
                    names.filter { edit == null || it.first == symbol }.ifEmpty { listOf(symbol to (edit?.name ?: "")) }.forEach { (s, n) ->
                        CuteChip(if (n.isNotBlank()) "$n $s" else s, s == symbol, { if (edit == null) symbol = s })
                    }
                }
                if (edit != null) Text("現金或股票、哪一檔不能改，記錯了請刪除重記。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                if (stock) {
                    OutlinedTextField(
                        got, { got = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                        label = { Text("拿到幾股") }, singleLine = true,
                        isError = nv.on("got"), supportingText = nv.supporting("got"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), visualTransformation = ThousandsVisual,
                        modifier = Modifier.fillMaxWidth().needInView(nv, "got"),
                    )
                    StockDivPreview(vm, made)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            per, { per = it.filter { c -> c.isDigit() || c == '.' }.take(12); calcGross() },
                            label = { Text(if (cur.isEmpty()) "每股配多少" else "每股配多少（$cur）") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), visualTransformation = ThousandsVisual,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            qty, { qty = it.filter { c -> c.isDigit() || c == '.' }.take(12); qtyTouched = true; calcGross() },
                            label = { Text("股數") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), visualTransformation = ThousandsVisual,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (!qtyTouched) Text("股數是那一天手上有的，可以改", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    val prefix = if (cur.isEmpty()) tw.moneybook.app.Money.twd else Currencies.of(cur).symbol
                    Column(Modifier.needInView(nv, "gross"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("配息金額（也可以直接打總額）", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                        AmountField(gross, { gross = it }, "0", "配息金額", Modifier.fillMaxWidth(), prefix = prefix, dec = dec, error = nv.on("gross"))
                        if (nv.on("gross")) Text("請輸入每股配多少，或直接打配息金額", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Column(Modifier.needInView(nv, "fee"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("被扣掉的錢（選填）", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                        AmountField(fee, { fee = it }, "0", "被扣掉的錢", Modifier.fillMaxWidth(), prefix = prefix, dec = dec, error = nv.on("fee"))
                        if (nv.on("fee")) Text("扣掉的錢要比配息金額少", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        Text(if (cur == "USD") "例如美國預扣的稅" else "例如匯費、健保補充保費", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    }
                    if (cur.isNotEmpty()) {
                        OutlinedTextField(
                            rateInput, { rateInput = it.filter { c -> c.isDigit() || c == '.' }.take(10); rateTouched = true },
                            label = { Text("匯率（1 $cur = 幾元台幣）") }, singleLine = true,
                            isError = nv.on("rate"), supportingText = nv.supporting("rate"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth().needInView(nv, "rate"),
                        )
                    }
                    Text("存入哪個帳戶", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                    PickerButton(
                        cashAcc?.let { if (it.id == a.id) "${it.name} 的現金" else it.name + if (it.isForeign) "（${it.currency}）" else "" } ?: "不存進帳戶（只算在報酬裡）",
                        { pickCash = true },
                    )
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cute.soft).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            "實際收到 ${minorText(net.coerceAtLeast(0L), cur)}" + if (cur.isNotEmpty() && net > 0L && rt > 0.0) "（約 ${formatMoney(made.netTwd)}）" else "",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            if (cashAcc != null) "記成收入「$DIVIDEND_CAT」，算在 $symbol 的報酬裡" else "不動帳戶、不記成收入，只算在 $symbol 的報酬裡",
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (need != null) tries.count++
                else if (vm.saveDividend(made, if (stock) null else cash)) onDismiss()
            }) { Text(if (edit != null) "儲存" else "記錄") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
    if (pickCash) {
        AccountPickDialog(
            vm = vm, accounts = d.dividendAccounts(a, cur), selectedId = cash,
            onPick = { c -> cash = c.id; cashTouched = true; pickCash = false },
            onDismiss = { pickCash = false },
            title = "存入哪個帳戶",
            noneLabel = "不存進帳戶（只算在報酬裡）", noneSelected = cash == null,
            onNone = { cash = null; cashTouched = true; pickCash = false },
        )
    }
    if (datePick) CuteDatePickerDialog(initial = day, onPick = { day = it; datePick = false }, onDismiss = { datePick = false })
}

/** 股票股利的預覽：幾股變幾股、均價變多少 */
@Composable
private fun StockDivPreview(vm: MoneyViewModel, v: Dividend) {
    val d = vm.data
    val cute = LocalCute.current
    val (old, new) = remember(d, v) {
        fun of(x: tw.moneybook.app.AppData?) = x?.portfolio(v.accountId)?.positions?.firstOrNull { it.symbol == v.symbol }
        of(if (v.id != 0L) d.withDividendRemoved(v.id) else d) to (if (v.qty > 0.0) of(d.withDividendSaved(v, null)) else null)
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cute.soft).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val from = old?.qty ?: 0.0
        Text(if (new == null) "現在有 ${qtyText(from)} 股" else "${qtyText(from)} 股 → ${qtyText(new.qty)} 股", style = MaterialTheme.typography.titleSmall)
        if (old != null && new != null) {
            Text("成本不變，均價 ${unitPrice(old.avgPrice, old.currency)} → ${unitPrice(new.avgPrice, new.currency)}", style = MaterialTheme.typography.bodySmall, color = cute.sub)
        }
        Text("不動任何帳戶、不算收入；配股的價值會自己反映在市值裡", style = MaterialTheme.typography.bodySmall, color = cute.sub)
    }
}
