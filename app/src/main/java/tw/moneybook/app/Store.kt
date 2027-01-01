package tw.moneybook.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/** AppData <-> JSON。使用 Android 內建的 org.json，不需要額外套件。 */
object Codec {

    private fun JSONObject.optLongOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)

    private fun strings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) out.add(arr.getString(i))
        return out
    }

    private fun <T> objects(arr: JSONArray?, f: (JSONObject) -> T): List<T> {
        if (arr == null) return emptyList()
        val out = ArrayList<T>()
        for (i in 0 until arr.length()) out.add(f(arr.getJSONObject(i)))
        return out
    }

    private fun nullable(v: Long?): Any = v ?: JSONObject.NULL

    /** 一筆記錄 → JSON（存檔、分期紀錄的快照共用） */
    fun txnToJson(t: Txn): JSONObject = JSONObject().put("id", t.id).put("bookId", t.bookId).put("type", t.type.name)
            .put("amount", t.amount).put("categoryId", nullable(t.categoryId))
            .put("accountId", nullable(t.accountId)).put("toAccountId", nullable(t.toAccountId))
            .put("day", t.day).put("note", t.note).put("tags", JSONArray(t.tags))
            .put("instGroup", nullable(t.instGroup)).put("instIndex", t.instIndex)
            .put("instTotal", t.instTotal)
            .apply { if (t.instTo > 0) put("instTo", t.instTo) }
            .put("fee", t.fee).put("discount", t.discount).put("reimb", t.reimb)
            .put("reimbAccountId", nullable(t.reimbAccountId)).put("reimbDay", nullable(t.reimbDay))
            .put("reimbAmount", t.reimbAmount)
            .put("reimbItems", ReimbCodec.toJson(t.reimbItems))
            .put("adjust", t.adjust).put("time", t.time).put("fxAmount", t.fxAmount).put("billMonth", t.billMonth)
            .put("fxSpendAmount", t.fxSpendAmount).put("fxSpendCur", t.fxSpendCur).put("fxPending", t.fxPending)
            .put("debtItems", DebtCodec.itemsToJson(t.debtItems)).put("debtSelf", t.debtSelf).put("budgetOut", t.budgetOut)
            .apply { t.noti?.let { put("noti", NotiSrcCodec.toJson(it)) } }
            .apply { if (t.noIncome) put("noIncome", true); if (t.refundOf != 0L) put("refundOf", t.refundOf); if (t.est) put("est", true) }
            .apply { if (t.shop.isNotEmpty()) put("shop", t.shop); if (t.bankShop.isNotEmpty()) put("bankShop", t.bankShop) }
            .apply { if (t.shareKey.isNotEmpty()) put("shareKey", t.shareKey) }

    fun encode(d: AppData): String {
        val root = JSONObject()
        root.put("version", 2)
        // 有店家欄位的版本：讀舊資料時才把刷卡通知記的備註搬到店家（見 migrateCardShops）
        root.put("shopV", 1)
        root.put("nextId", d.nextId)

        root.put("books", JSONArray().apply {
            d.books.forEach { b ->
                val mb = JSONObject()
                b.monthBudgets.forEach { (k, v) -> mb.put(k, v) }
                put(JSONObject().put("id", b.id).put("name", b.name).put("emoji", b.emoji).put("budget", b.budget).put("monthBudgets", mb)
                    .put("rollover", b.rollover).put("rolloverNeg", b.rolloverNeg).put("rolloverFrom", b.rolloverFrom))
            }
        })
        root.put("accounts", JSONArray().apply {
            d.accounts.forEach { a ->
                put(
                    JSONObject().put("id", a.id).put("name", a.name).put("emoji", a.emoji)
                        .put("type", a.type.name).put("initial", a.initial).put("order", a.order)
                        .put("hidden", a.hidden)
                        .put("badge", a.badge).put("badgeColor", a.badgeColor)
                        .put("badgeFrom", a.badgeFrom).put("badgeTo", a.badgeTo)
                        .put("creditLimit", a.creditLimit).put("statementDay", a.statementDay).put("dueDay", a.dueDay)
                        .put("sharedLimitOf", a.sharedLimitOf).put("payAccountId", a.payAccountId)
                        .put("favorite", a.favorite).put("currency", a.currency)
                        .apply { if (a.holdCash) put("holdCash", true).put("cashFrom", a.cashFrom) }
                        .apply { if (a.cardNos.isNotEmpty()) put("cardNos", CardNoCodec.toJson(a.cardNos)) }
                )
            }
        })
        root.put("categories", JSONArray().apply {
            d.categories.forEach { c ->
                put(
                    JSONObject().put("id", c.id).put("name", c.name).put("emoji", c.emoji)
                        .put("color", c.color).put("kind", c.kind.name)
                        .put("parentId", nullable(c.parentId)).put("order", c.order).put("budgetMode", c.budgetMode)
                        .apply { if (c.noIncome) put("noIncome", true) }
                )
            }
        })
        root.put("txns", JSONArray().apply { d.txns.forEach { t -> put(txnToJson(t)) } })
        root.put("templates", JSONArray().apply {
            d.templates.forEach { t ->
                put(
                    JSONObject().put("id", t.id).put("name", t.name).put("type", t.type.name)
                        .put("amount", t.amount).put("categoryId", nullable(t.categoryId))
                        .put("accountId", nullable(t.accountId)).put("note", t.note)
                        .put("tags", JSONArray(t.tags))
                        .apply { if (t.icon.isNotEmpty()) put("icon", t.icon); if (t.shop.isNotEmpty()) put("shop", t.shop) }
                )
            }
        })
        root.put("subs", SubCodec.toJson(d.subs))
        root.put("notiApps", NotiAppCodec.toJson(d.notiApps))
        if (d.notiTpls.isNotEmpty()) root.put("notiTpls", NotiTplCodec.toJson(d.notiTpls))
        if (d.instLogs.isNotEmpty()) root.put("instLogs", InstLogCodec.toJson(d.instLogs))
        root.put("pics", JSONObject().apply {
            d.pics.forEach { (id, p) ->
                val o = JSONObject().put("png", p.png).put("src", p.src)
                if (p.layers.isNotEmpty()) o.put("base", p.base).put("layers", PicLayerCodec.toJson(p.layers))
                put(id, o)
            }
        })
        root.put("trades", JSONArray().apply {
            d.trades.forEach { t ->
                put(
                    JSONObject().put("id", t.id).put("accountId", t.accountId).put("symbol", t.symbol)
                        .put("name", t.name).put("day", t.day).put("buy", t.buy).put("qty", t.qty)
                        .put("price", t.price).put("fee", t.fee).put("txnId", nullable(t.txnId)).put("market", t.market)
                        .put("currency", t.currency).put("rate", t.rate)
                )
            }
        })
        if (d.dividends.isNotEmpty()) root.put("dividends", JSONArray().apply {
            d.dividends.forEach { v ->
                put(
                    JSONObject().put("id", v.id).put("accountId", v.accountId).put("symbol", v.symbol).put("name", v.name)
                        .put("day", v.day).put("stock", v.stock).put("qty", v.qty).put("perShare", v.perShare)
                        .put("gross", v.gross).put("fee", v.fee).put("currency", v.currency).put("rate", v.rate).put("txnId", nullable(v.txnId))
                )
            }
        })
        root.put("prices", JSONArray().apply {
            d.prices.forEach { p ->
                // 收盤價很多筆：close 只有 true 才寫，檔案小一點
                put(JSONObject().put("symbol", p.symbol).put("day", p.day).put("price", p.price).put("currency", p.currency).apply { if (p.close) put("close", true) })
            }
        })
        root.put("settles", JSONArray().apply {
            d.settles.forEach { st ->
                put(
                    JSONObject().put("id", st.id).put("bookId", st.bookId).put("day", st.day).put("time", st.time)
                        .put("moves", JSONArray().apply {
                            st.moves.forEach { mv -> put(JSONObject().put("receive", mv.receive).put("who", mv.who).put("amount", mv.amount).put("accountId", mv.accountId ?: JSONObject.NULL)) }
                        })
                        .put("closed", JSONArray(st.closed))
                        .put("kept", JSONObject().apply { st.kept.forEach { (k, v) -> put(k, v) } })
                )
            }
        })
        if (d.waives.isNotEmpty()) root.put("waives", JSONArray().apply {
            d.waives.forEach { w ->
                put(
                    JSONObject().put("id", w.id).put("bookId", w.bookId).put("day", w.day).put("time", w.time).put("who", w.who)
                        .put("owedToMe", w.owedToMe).put("note", w.note)
                        .put("items", JSONObject().apply { w.items.forEach { (k, v) -> put(k, v) } })
                )
            }
        })
        if (d.preorders.isNotEmpty()) root.put("preorders", PreorderCodec.toJson(d.preorders))
        if (d.widgetLayouts.isNotEmpty()) root.put("widgetLayouts", WLayoutCodec.toJson(d.widgetLayouts))
        if (d.goals.isNotEmpty()) root.put("goals", GoalCodec.toJson(d.goals))
        root.put("rates", JSONArray().apply {
            d.rates.forEach { r -> put(JSONObject().put("code", r.code).put("rate", r.rate).put("day", r.day)) }
        })
        root.put("rateHist", JSONArray().apply {
            d.rateHist.forEach { r -> put(JSONObject().put("code", r.code).put("rate", r.rate).put("day", r.day)) }
        })
        val p = d.prefs
        root.put(
            "prefs",
            JSONObject().put("bookId", p.bookId).put("palette", p.palette).put("mascot", p.mascot)
                .put("mascotName", p.mascotName).put("mascotLast", p.mascotLast).put("dark", p.dark).put("celebrate", p.celebrate)
                .put("priceFetch", p.priceFetch).put("priceFetchDay", p.priceFetchDay)
                .put("collapsedAccTypes", JSONArray(p.collapsedAccTypes))
                .put("cardLayouts", JSONObject().apply { p.cardLayouts.forEach { (k, v) -> put(k, JSONArray(v)) } })
                .put("trendCats", JSONArray(p.trendCats))
                .put("subNotify", p.subNotify).put("subNotifyTime", p.subNotifyTime)
                .put("subNotifyRepeat", p.subNotifyRepeat).put("subNotifyAhead", p.subNotifyAhead).put("preorderNotify", p.preorderNotify)
                .put("cardNotify", p.cardNotify).put("shopOpen", p.shopOpen).put("railRight", p.railRight)
                .put("remind", p.remind).put("remindTime", p.remindTime).put("remindDays", p.remindDays)
                .put("remindSkipDone", p.remindSkipDone).put("remindQuietDay", p.remindQuietDay)
                .put("lockOn", p.lockOn).put("lockAfter", p.lockAfter).put("lockSecure", p.lockSecure)
                .put("lockWidgets", p.lockWidgets).put("hideAmounts", p.hideAmounts)
                .put("reviewSeen", p.reviewSeen)
                .apply { if (p.myName.isNotEmpty()) put("myName", p.myName); if (p.shareId.isNotEmpty()) put("shareId", p.shareId) }
                .apply { if (p.shareAlias.isNotEmpty()) put("shareAlias", JSONObject().apply { p.shareAlias.forEach { (k, v) -> put(k, v) } }) }
                .apply { if (p.shareCode.isNotEmpty()) put("shareCode", JSONArray(p.shareCode.toList())) }
                .apply {
                    p.customPal?.let { c ->
                        put("customPal", JSONObject().put("name", c.name).put("primary", c.primary).put("accentMode", c.accentMode)
                            .put("accent", c.accent).put("bg", c.bg).put("inc", c.inc).put("exp", c.exp))
                    }
                }
        )
        return root.toString()
    }

    /** JSON → 一筆記錄（舊資料沒有的欄位用預設值） */
    fun txnFromJson(o: JSONObject): Txn {
        val t = Txn(
            id = o.getLong("id"),
            bookId = o.getLong("bookId"),
            type = runCatching { TxType.valueOf(o.getString("type")) }.getOrDefault(TxType.EXPENSE),
            amount = o.getLong("amount"),
            categoryId = o.optLongOrNull("categoryId"),
            accountId = o.optLongOrNull("accountId"),
            toAccountId = o.optLongOrNull("toAccountId"),
            day = o.getLong("day"),
            note = o.optString("note", ""),
            tags = strings(o.optJSONArray("tags")),
            instGroup = o.optLongOrNull("instGroup"),
            instIndex = o.optInt("instIndex", 0),
            instTotal = o.optInt("instTotal", 0),
            instTo = o.optInt("instTo", 0),
            fee = o.optLong("fee", 0L),
            discount = o.optLong("discount", 0L),
            reimb = o.optInt("reimb", 0),
            reimbAccountId = o.optLongOrNull("reimbAccountId"),
            reimbDay = o.optLongOrNull("reimbDay"),
            reimbAmount = o.optLong("reimbAmount", -1L),
            reimbItems = ReimbCodec.fromJson(o.optJSONArray("reimbItems")),
            adjust = o.optBoolean("adjust", false),
            time = o.optInt("time", -1),
            fxAmount = o.optLong("fxAmount", 0L),
            billMonth = o.optInt("billMonth", 0),
            fxSpendAmount = o.optLong("fxSpendAmount", 0L),
            fxSpendCur = o.optString("fxSpendCur", ""),
            fxPending = o.optBoolean("fxPending", false),
            debtItems = DebtCodec.itemsFromJson(o.optJSONArray("debtItems")),
            debtSelf = o.optLong("debtSelf", 0L),
            budgetOut = o.optInt("budgetOut", 0),
            noti = NotiSrcCodec.fromJson(o.optJSONObject("noti")),
            noIncome = o.optBoolean("noIncome", false),
            refundOf = o.optLong("refundOf", 0L),
            est = o.optBoolean("est", false),
            shop = o.optString("shop", ""),
            bankShop = o.optString("bankShop", ""),
            shareKey = o.optString("shareKey", ""),
        ).let { t0 -> DebtCodec.migrateV1(t0, o) }
        // 舊資料沒有報銷金額時視為全額
        return if (t.reimbAmount < 0) t.copy(reimbAmount = if (t.reimb != 0) t.paid else 0L) else t
    }

    fun decode(text: String): AppData {
        val root = JSONObject(text)
        val books = objects(root.optJSONArray("books")) { o ->
            val mbo = o.optJSONObject("monthBudgets")
            val mb = HashMap<String, Long>()
            if (mbo != null) {
                val it = mbo.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    mb[k] = mbo.optLong(k, 0L)
                }
            }
            Book(
                o.getLong("id"), o.getString("name"), o.optString("emoji", "img:ui_ledger"), o.optLong("budget", 0L), mb,
                rollover = o.optBoolean("rollover", false), rolloverNeg = o.optBoolean("rolloverNeg", false), rolloverFrom = o.optString("rolloverFrom", ""),
            )
        }
        val accounts = objects(root.optJSONArray("accounts")) { o ->
            Account(
                id = o.getLong("id"),
                name = o.getString("name"),
                emoji = o.optString("emoji", "img:acc_purse"),
                type = runCatching { AccountType.valueOf(o.getString("type")) }.getOrDefault(AccountType.OTHER),
                initial = o.optLong("initial", 0L),
                order = o.optInt("order", 0),
                hidden = o.optBoolean("hidden", false),
                favorite = o.optBoolean("favorite", false),
                currency = o.optString("currency", ""),
                holdCash = o.optBoolean("holdCash", false),
                cashFrom = o.optLong("cashFrom", 0L),
                badge = o.optString("badge", ""),
                badgeColor = o.optInt("badgeColor", 0),
                badgeFrom = o.optLong("badgeFrom", 0L),
                badgeTo = o.optLong("badgeTo", 0L),
                creditLimit = o.optLong("creditLimit", 0L),
                statementDay = o.optInt("statementDay", 0),
                dueDay = o.optInt("dueDay", 0),
                sharedLimitOf = o.optLong("sharedLimitOf", 0L),
                payAccountId = o.optLong("payAccountId", 0L),
                cardNos = CardNoCodec.fromJson(o.optJSONArray("cardNos")),
            )
        }
        val categories = alignSubColors(objects(root.optJSONArray("categories")) { o ->
            Category(
                id = o.getLong("id"),
                name = o.getString("name"),
                emoji = o.optString("emoji", "img:cat_box"),
                color = o.optInt("color", 0),
                kind = runCatching { TxType.valueOf(o.getString("kind")) }.getOrDefault(TxType.EXPENSE),
                parentId = o.optLongOrNull("parentId"),
                order = o.optInt("order", 0),
                budgetMode = o.optInt("budgetMode", 0),
                noIncome = o.optBoolean("noIncome", false),
            )
        })
        val txns = objects(root.optJSONArray("txns")) { o -> txnFromJson(o) }
        val templates = objects(root.optJSONArray("templates")) { o ->
            Template(
                id = o.getLong("id"),
                name = o.getString("name"),
                type = runCatching { TxType.valueOf(o.getString("type")) }.getOrDefault(TxType.EXPENSE),
                amount = o.optLong("amount", 0L),
                categoryId = o.optLongOrNull("categoryId"),
                accountId = o.optLongOrNull("accountId"),
                note = o.optString("note", ""),
                tags = strings(o.optJSONArray("tags")),
                icon = o.optString("icon", ""),
                shop = o.optString("shop", ""),
            )
        }
        val trades = objects(root.optJSONArray("trades")) { o ->
            Trade(
                id = o.getLong("id"),
                accountId = o.getLong("accountId"),
                symbol = o.getString("symbol"),
                name = o.optString("name", ""),
                day = o.getLong("day"),
                buy = o.optBoolean("buy", true),
                qty = o.optDouble("qty", 0.0),
                price = o.optDouble("price", 0.0),
                fee = o.optLong("fee", 0L),
                txnId = o.optLongOrNull("txnId"),
                market = o.optString("market", ""),
                currency = o.optString("currency", ""),
                rate = o.optDouble("rate", 0.0),
            )
        }
        val dividends = objects(root.optJSONArray("dividends")) { o ->
            Dividend(
                id = o.getLong("id"),
                accountId = o.getLong("accountId"),
                symbol = o.getString("symbol"),
                name = o.optString("name", ""),
                day = o.getLong("day"),
                stock = o.optBoolean("stock", false),
                qty = o.optDouble("qty", 0.0),
                perShare = o.optDouble("perShare", 0.0),
                gross = o.optDouble("gross", 0.0),
                fee = o.optDouble("fee", 0.0),
                currency = o.optString("currency", ""),
                rate = o.optDouble("rate", 0.0),
                txnId = o.optLongOrNull("txnId"),
            )
        }
        val prices = objects(root.optJSONArray("prices")) { o ->
            PriceSnap(o.getString("symbol"), o.getLong("day"), o.optDouble("price", 0.0), o.optString("currency", ""), o.optBoolean("close", false))
        }
        val rates = objects(root.optJSONArray("rates")) { o ->
            FxRate(o.getString("code"), o.optDouble("rate", 0.0), o.optLong("day", 0L))
        }.filter { it.rate > 0.0 }
        val rateHist = objects(root.optJSONArray("rateHist")) { o ->
            FxRate(o.getString("code"), o.optDouble("rate", 0.0), o.optLong("day", 0L))
        }.filter { it.rate > 0.0 }
        require(books.isNotEmpty()) { "沒有帳本資料" }
        val po = root.optJSONObject("prefs") ?: JSONObject()
        val prefs = Prefs(
            bookId = po.optLong("bookId", books.first().id),
            palette = po.optString("palette", "milktea"),
            mascot = po.optString("mascot", "deer"),
            mascotName = po.optString("mascotName", ""),
            mascotLast = po.optString("mascotLast", "deer"),
            dark = po.optInt("dark", 0),
            celebrate = po.optBoolean("celebrate", true),
            priceFetch = po.optBoolean("priceFetch", false),
            priceFetchDay = po.optLong("priceFetchDay", 0L),
            collapsedAccTypes = strings(po.optJSONArray("collapsedAccTypes")),
            cardLayouts = po.optJSONObject("cardLayouts")?.let { o -> o.keys().asSequence().associateWith { k -> strings(o.optJSONArray(k)) } } ?: emptyMap(),
            trendCats = po.optJSONArray("trendCats")?.let { a -> (0 until a.length()).mapNotNull { i -> a.optLong(i, 0L).takeIf { it > 0L } } } ?: emptyList(),
            subNotify = po.optBoolean("subNotify", false),
            subNotifyTime = po.optInt("subNotifyTime", 9 * 60).coerceIn(0, 24 * 60 - 1),
            subNotifyRepeat = po.optInt("subNotifyRepeat", 2),
            subNotifyAhead = po.optInt("subNotifyAhead", 0),
            preorderNotify = po.optBoolean("preorderNotify", true),
            cardNotify = po.optBoolean("cardNotify", true),
            shopOpen = po.optBoolean("shopOpen", true),
            railRight = po.optBoolean("railRight", false),
            remind = po.optBoolean("remind", false),
            remindTime = po.optInt("remindTime", 22 * 60).coerceIn(0, 24 * 60 - 1),
            remindDays = po.optInt("remindDays", REMIND_ALL_DAYS) and REMIND_ALL_DAYS,
            remindSkipDone = po.optBoolean("remindSkipDone", true),
            remindQuietDay = po.optLong("remindQuietDay", -1L),
            lockOn = po.optBoolean("lockOn", false),
            lockAfter = po.optInt("lockAfter", 60).coerceAtLeast(0),
            lockSecure = po.optBoolean("lockSecure", true),
            lockWidgets = po.optBoolean("lockWidgets", false),
            hideAmounts = po.optBoolean("hideAmounts", false),
            reviewSeen = po.optInt("reviewSeen", 0),
            myName = po.optString("myName", ""),
            shareId = po.optString("shareId", ""),
            shareAlias = po.optJSONObject("shareAlias")?.let { ao -> ao.keys().asSequence().associateWith { ao.optString(it, "") }.filterValues { it.isNotBlank() } } ?: emptyMap(),
            shareCode = strings(po.optJSONArray("shareCode")).toSet(),
            customPal = po.optJSONObject("customPal")?.let { o ->
                CustomPal(
                    name = o.optString("name", "我的配色"),
                    primary = o.optLong("primary", 0xFF468CC8),
                    accentMode = o.optInt("accentMode", 0),
                    accent = o.optLong("accent", 0L),
                    bg = o.optLong("bg", 0L),
                    inc = o.optLong("inc", 0L),
                    exp = o.optLong("exp", 0L),
                )
            },
        )
        val settles = objects(root.optJSONArray("settles")) { o ->
            Settle(
                id = o.getLong("id"),
                bookId = o.optLong("bookId", books.first().id),
                day = o.optLong("day", 0L),
                time = o.optInt("time", -1),
                moves = objects(o.optJSONArray("moves")) { m ->
                    SettleMove(m.optBoolean("receive", true), m.optString("who", ""), m.optLong("amount", 0L), if (m.isNull("accountId")) null else m.optLong("accountId"))
                },
                closed = strings(o.optJSONArray("closed")),
                kept = o.optJSONObject("kept")?.let { k -> k.keys().asSequence().associateWith { key -> k.optLong(key, 0L) }.filterValues { it > 0L } } ?: emptyMap(),
            )
        }
        val waives = objects(root.optJSONArray("waives")) { o ->
            Waive(
                id = o.getLong("id"),
                bookId = o.optLong("bookId", books.first().id),
                day = o.optLong("day", 0L),
                time = o.optInt("time", -1),
                who = o.optString("who", ""),
                owedToMe = o.optBoolean("owedToMe", true),
                items = o.optJSONObject("items")?.let { k -> k.keys().asSequence().associateWith { key -> k.optLong(key, 0L) } } ?: emptyMap(),
                note = o.optString("note", ""),
            )
        }
        val subs = SubCodec.fromJson(root.optJSONArray("subs"), books.first().id)
        val preorders = PreorderCodec.fromJson(root.optJSONArray("preorders"), books.first().id)
        val widgetLayouts = WLayoutCodec.fromJson(root.optJSONArray("widgetLayouts"))
        val instLogs = InstLogCodec.fromJson(root.optJSONArray("instLogs"))
        val goals = GoalCodec.fromJson(root.optJSONArray("goals"))
        val maxId = (listOf(GoalCodec.maxId(goals)) + books.map { it.id } + accounts.map { it.id } + categories.map { it.id } +
            txns.map { it.id } + templates.map { it.id } + trades.map { it.id } + dividends.map { it.id } + settles.map { it.id } + waives.map { it.id } + subs.map { it.id } + preorders.map { it.id } + widgetLayouts.map { it.id } + instLogs.map { it.id }).maxOrNull() ?: 0L
        return AppData(
            books = books,
            accounts = accounts,
            categories = categories,
            // 沒有店家欄位的舊資料：刷卡通知記的那些，備註就是商店，搬到店家
            txns = sortTxns(if (root.has("shopV")) txns else migrateCardShops(txns)),
            templates = templates,
            prefs = prefs,
            nextId = maxOf(root.optLong("nextId", 1L), maxId + 1),
            trades = trades,
            dividends = dividends,
            prices = prices,
            rates = rates,
            rateHist = rateHist,
            notiApps = NotiAppCodec.fromJson(root.optJSONArray("notiApps")),
            notiTpls = NotiTplCodec.fromJson(root.optJSONArray("notiTpls")),
            pics = root.optJSONObject("pics")?.let { o ->
                o.keys().asSequence().mapNotNull { k ->
                    o.optJSONObject(k)?.let { p ->
                        p.optString("png", "").takeIf { it.isNotEmpty() }?.let {
                            val base = p.optString("base", "")
                            k to UserPic(it, p.optString("src", ""), base, if (base.isEmpty()) emptyList() else PicLayerCodec.fromJson(p.optJSONArray("layers")))
                        }
                    }
                }.toMap()
            } ?: emptyMap(),
            settles = settles,
            waives = waives,
            subs = subs,
            preorders = preorders,
            widgetLayouts = widgetLayouts,
            instLogs = instLogs,
            goals = goals,
        )
    }

    /** 第一版（v1）的資料格式轉換成新格式 */
    fun migrateV1(text: String, base: AppData): AppData {
        val root = JSONObject(text)
        val arr = root.optJSONArray("txns") ?: JSONArray()
        val cashId = base.accounts.first().id
        val bookId = base.books.first().id
        fun catFor(name: String, expense: Boolean): Long? {
            val kind = if (expense) TxType.EXPENSE else TxType.INCOME
            val tops = base.topCategories(kind)
            return (tops.firstOrNull { it.name == name } ?: tops.lastOrNull())?.id
        }
        val list = ArrayList<Txn>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val expense = o.optBoolean("isExpense", true)
            list.add(
                Txn(
                    id = o.getLong("id"),
                    bookId = bookId,
                    type = if (expense) TxType.EXPENSE else TxType.INCOME,
                    amount = o.getLong("amount"),
                    categoryId = catFor(o.optString("category", ""), expense),
                    accountId = cashId,
                    toAccountId = null,
                    day = LocalDate.parse(o.getString("date")).toEpochDay(),
                    note = o.optString("note", ""),
                    tags = emptyList(),
                )
            )
        }
        val budget = root.optLong("budget", 0L)
        return base.copy(
            books = base.books.map { if (it.id == bookId) it.copy(budget = budget) else it },
            txns = sortTxns(list),
        )
    }
}

/** 資料檔放在 App 私有目錄，不需要任何權限 */
class Store(private val dir: File) {
    private val file = File(dir, "moneybook_v2.json")
    private val legacy = File(dir, "moneybook.json")

    fun load(): AppData {
        if (file.exists()) {
            try {
                return Codec.decode(file.readText())
            } catch (e: Exception) {
                // 檔案壞掉時先留一份副本，避免資料被覆蓋後找不回來
                try {
                    file.copyTo(File(dir, "moneybook_v2.broken.json"), overwrite = true)
                } catch (_: Exception) {
                }
            }
        }
        val base = Defaults.create()
        if (legacy.exists()) {
            try {
                return Codec.migrateV1(legacy.readText(), base)
            } catch (_: Exception) {
            }
        }
        return base
    }

    /**
     * 清除所有資料：記帳資料換成剛安裝時的預設。舊版的資料、壞掉的副本也刪掉，
     * 不然重新讀檔時 load() 會把舊版資料搬回來。回傳預設的資料
     */
    fun wipe(): AppData {
        listOf(legacy, File(dir, "moneybook_v2.broken.json"), File(dir, file.name + ".tmp")).forEach { it.delete() }
        val d = Defaults.create()
        save(d)
        return d
    }

    fun save(d: AppData) {
        val text = Codec.encode(d)
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }
}

/**
 * 計算機鍵盤：加減乘除，先乘除後加減。算式裡乘是 *、除是 /，顯示時換成 × ÷。
 * 每個數字都可以打小數點（小數位數最多是幣別的位數，至少 2 位，例如台幣 × 1.1），
 * 結果四捨五入到幣別的最小單位（台幣到元）。
 */
object Calc {
    private const val MAX = 9_999_999_999L
    private const val MAX_FX = 99_999_999_999L
    private const val OPS = "+-*/"

    /**
     * 算式的值，用分數表示（分子, 分母），最後才除一次，避免除不盡的誤差影響四捨五入；有除以 0 回傳 null。
     * 結尾多按的運算符號不算；開頭的負號是負數（更新餘額用）。
     */
    private fun exact(expr: String): Pair<BigDecimal, BigDecimal>? {
        val e = expr.trimEnd { it in OPS }
        var tn = BigDecimal.ZERO        // 加總（分子／分母）
        var td = BigDecimal.ONE
        var num = BigDecimal.ONE        // 目前這一項（乘除算完才加進加總）
        var den = BigDecimal.ONE
        var sign = 1
        var mul = '*'
        fun addTerm() {
            tn = tn.multiply(den).add((if (sign < 0) num.negate() else num).multiply(td))
            td = td.multiply(den)
        }
        var i = 0
        if (e.startsWith("-")) { sign = -1; i = 1 }
        while (true) {
            var j = i
            while (j < e.length && (e[j].isDigit() || e[j] == '.')) j++
            val s = e.substring(i, j)
            val n = if (s.isEmpty() || s == ".") BigDecimal.ZERO else BigDecimal(s)
            if (mul == '*') num = num.multiply(n)
            else {
                if (n.signum() == 0) return null
                den = den.multiply(n)
            }
            val c = e.getOrNull(j) ?: break
            if (c == '+' || c == '-') {
                addTerm()
                num = BigDecimal.ONE
                den = BigDecimal.ONE
                mul = '*'
                sign = if (c == '+') 1 else -1
            } else {
                mul = c
            }
            i = j + 1
        }
        addTerm()
        return tn to td
    }

    /** 結果換成最小單位（dec 位小數）並限制範圍；有除以 0 回傳 null */
    private fun units(expr: String, dec: Int, lo: Long, hi: Long): Long? =
        exact(expr)?.let { (n, d) -> n.movePointRight(dec).divide(d, 0, RoundingMode.HALF_UP) }
            ?.max(BigDecimal.valueOf(lo))?.min(BigDecimal.valueOf(hi))?.toLong()

    /** 台幣的結果（整數元，不會是負的）；除以 0 是 0 */
    fun eval(expr: String): Long = units(expr, 0, 0L, MAX) ?: 0L

    /**
     * 結果四捨五入到 dec 位小數後，整數部分超過 digits 位（用還沒限制範圍的值判斷，外幣算太大也抓得到）。
     * 負的結果會變成 0，不算太大
     */
    fun tooBig(expr: String, digits: Int, dec: Int = 0): Boolean =
        exact(expr)?.let { (n, d) ->
            val v = n.divide(d, dec, RoundingMode.HALF_UP)
            v.signum() > 0 && v.setScale(0, RoundingMode.DOWN).toPlainString().length > digits
        } ?: false

    /** 算式裡有沒有除以 0（畫面顯示「不能除以 0」，不能存） */
    fun divZero(expr: String): Boolean = expr.any { it.isDigit() } && exact(expr) == null

    fun hasOp(expr: String): Boolean = expr.drop(1).any { it in OPS }

    /** 要先按「=」算出結果：有運算符號，或小數位數比幣別多（台幣打 1200.5 會存成 1,201，要先讓使用者看到） */
    fun pending(expr: String, dec: Int = 0): Boolean =
        hasOp(expr) || expr.split('+', '-', '*', '/').any { n -> '.' in n && n.length - n.indexOf('.') - 1 > dec }

    /** 按鍵：dec 是幣別的小數位數（台幣 0） */
    fun press(expr: String, key: String, dec: Int = 0): String {
        val last = expr.takeLastWhile { it.isDigit() || it == '.' }
        return when {
            key == "⌫" -> expr.dropLast(1)
            key == "C" -> ""
            key.length == 1 && key[0] in OPS -> when {
                expr.isEmpty() || expr == "-" -> expr
                expr.last() in OPS -> expr.dropLast(1) + key
                else -> expr + key
            }
            expr.length >= 40 -> expr
            key == "." -> when {
                '.' in last -> expr
                last.isEmpty() -> expr + "0."
                else -> expr + "."
            }
            '.' in last -> {
                // 小數位數不超過幣別的位數（至少 2 位，乘除用）
                val room = maxOf(dec, 2) - (last.length - last.indexOf('.') - 1)
                if (room <= 0) expr else expr + key.take(room)
            }
            last.length >= 10 -> expr
            last == "0" -> expr.dropLast(1) + key.trimStart('0').ifEmpty { "0" }
            last.isEmpty() && key == "00" -> expr + "0"
            else -> expr + key
        }
    }

    /**
     * 從剪貼簿的文字找出要貼的數字：第一段數字（可以有千分位、小數點），小數位超過幣別的四捨五入；
     * 例如「NT$1,500」「1500 元」都是 1500。沒有數字、是 0、或整數超過 10 位回傳 null
     */
    fun clipNumber(text: String, dec: Int = 0): String? {
        val m = Regex("""\d[\d,]*(\.\d+)?""").find(text) ?: return null
        val n = BigDecimal(m.value.replace(",", "")).setScale(dec, RoundingMode.HALF_UP).stripTrailingZeros()
        val plain = (if (n.scale() < 0) n.setScale(0) else n).toPlainString()
        return if (plain.substringBefore('.').length > 10 || n.signum() == 0) null else plain
    }

    /** 貼上：算式空的或最後是運算符號就接在後面，最後是數字就換掉那個數字 */
    fun paste(expr: String, num: String): String {
        val base = expr.dropLastWhile { it.isDigit() || it == '.' }
        return if ((base + num).length > 40) expr else base + num
    }

    /** 顯示用：數字加千分位，運算符號前後留空格（1200*3+50 → 1,200 × 3 + 50） */
    fun pretty(expr: String): String = groupDigits(expr).first
        .replace("-", " − ").replace("+", " + ").replace("*", " × ").replace("/", " ÷ ")

    /**
     * 可以是負數的按鍵（更新餘額用）：一開始按 − 就是負數，之後和一般計算機一樣。
     * 只有一個負號時再按 + 就清掉。
     */
    fun pressSigned(expr: String, key: String, dec: Int = 0): String = when {
        expr.isEmpty() && key == "-" -> "-"
        expr == "-" && (key == "+" || key == "-") -> if (key == "-") "-" else ""
        else -> press(expr, key, dec)
    }

    /** 可以是負數的算式結果（最小單位，台幣 dec＝0）；還沒輸入數字（空的或只有負號）或除以 0 回傳 null */
    fun evalSigned(expr: String, dec: Int = 0): Long? =
        if (expr.none { it.isDigit() }) null else units(expr, dec, -MAX_FX, MAX_FX)

    /** 外幣模式：結果是最小單位（美元的分），不會是負的；除以 0 是 0 */
    fun evalMinor(expr: String, dec: Int): Long = units(expr, dec, 0L, MAX_FX) ?: 0L
}

/** CSV 匯出與匯入 */
object CsvIO {
    private val header = listOf("日期", "類型", "金額", "手續費", "優惠", "實際金額", "分類", "子分類", "帳戶", "轉入帳戶", "帳本", "報銷", "報銷金額", "店家", "備註", "標籤", "時間", "外幣金額", "外幣幣別", "入帳月份", "刷外幣金額", "刷外幣幣別", "待請款", "欠款對象", "欠款狀態")

    private fun esc(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /**
     * 文字欄位：開頭是 = + - @ 的內容，Excel 會當成公式執行（CSV 公式注入）。
     * 前面加一個 ' 讓它只被當成文字。
     */
    private fun txt(s: String): String =
        if (s.isNotEmpty() && s[0] in "=+-@\t\r") "'$s" else s

    /** 匯入時把我們加的 ' 拿掉 */
    private fun untxt(s: String): String =
        if (s.length >= 2 && s[0] == '\'' && s[1] in "=+-@\t\r") s.substring(1) else s

    private fun typeLabel(t: Txn) = when {
        t.adjust -> if (t.type == TxType.EXPENSE) "餘額調整（減少）" else "餘額調整（增加）"
        t.type == TxType.EXPENSE -> "支出"
        t.type == TxType.INCOME -> "收入"
        else -> "轉帳"
    }

    private fun fxCells(d: AppData, t: Txn): Array<String> {
        if (t.fxAmount <= 0L) return arrayOf("", "")
        val fa = listOfNotNull(t.accountId, t.toAccountId).mapNotNull { d.accMap[it] }.firstOrNull { it.isForeign } ?: return arrayOf("", "")
        return arrayOf(fxPlain(t.fxAmount, fa.cur.decimals), fa.currency)
    }

    fun export(d: AppData): ByteArray {
        val sb = StringBuilder()
        sb.append('﻿')
        sb.append(header.joinToString(",")).append('\n')
        val bookName = d.books.associate { it.id to it.name }
        for (t in d.txns.sortedBy { it.day }) {
            val c = t.categoryId?.let { d.catMap[it] }
            val top = c?.let { d.topOf(it) }
            val sub = if (c != null && c.parentId != null) c.name else ""
            val row = listOf(
                t.date.toString(),
                typeLabel(t),
                t.amount.toString(),
                t.fee.toString(),
                t.discount.toString(),
                t.paid.toString(),
                txt(top?.name ?: ""),
                txt(sub),
                txt(t.accountId?.let { d.accMap[it]?.name } ?: ""),
                txt(t.toAccountId?.let { d.accMap[it]?.name } ?: ""),
                txt(bookName[t.bookId] ?: ""),
                when (t.reimb) { 1 -> "待報銷"; 2 -> "已報銷"; else -> "" },
                if (t.reimb != 0) t.reimbAmount.toString() else "",
                txt(t.shop),
                txt(t.note),
                txt(t.tags.joinToString(" ")),
                formatTime(t.time),
                // 動到外幣帳戶的記錄：外幣金額（純數字、小數位照幣別）和幣別；金額欄位仍是約當台幣
                *fxCells(d, t),
                // 信用卡的入帳月份（手動指定的才有），例如 2026-11
                billMonthFromCode(t.billMonth)?.toString() ?: "",
                // 台幣帳戶刷外幣：外幣金額、幣別、是否還沒請款（金額欄位是預估或實際請款的台幣）
                if (t.isFxSpend) fxPlain(t.fxSpendAmount, Currencies.of(t.fxSpendCur).decimals) else "",
                if (t.isFxSpend) t.fxSpendCur else "",
                if (t.isFxSpend && t.fxPending) "是" else "",
                // 欠款：欠誰、還欠著或已還清（還款記錄不匯出；匯入後欠款的金額是記的金額）
                txt(t.debtItems.joinToString(";") { "${it.who}=${it.amount}" }),
                if (!t.isDebt) "" else if (t.debtItems.all { it.done }) "已還清" else "還欠著",
            )
            sb.append(row.joinToString(",") { esc(it) }).append('\n')
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun parse(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuote = false
        var i = 0
        val s = text.removePrefix("﻿")
        while (i < s.length) {
            val ch = s[i]
            if (inQuote) {
                if (ch == '"') {
                    if (i + 1 < s.length && s[i + 1] == '"') { cell.append('"'); i++ } else inQuote = false
                } else cell.append(ch)
            } else {
                when (ch) {
                    '"' -> inQuote = true
                    ',' -> { row.add(cell.toString()); cell.setLength(0) }
                    '\r' -> {}
                    '\n' -> {
                        row.add(cell.toString()); cell.setLength(0)
                        if (row.any { it.isNotBlank() }) rows.add(row)
                        row = ArrayList()
                    }
                    else -> cell.append(ch)
                }
            }
            i++
        }
        row.add(cell.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    /** 欠款欄位：「Amy=500;Ken=300」；只有名字（沒有 =）的是整筆都欠這個人 */
    private fun parseDebtCell(s: String, total: Long): List<DebtItem> {
        val parts = s.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        return parts.mapNotNull { p ->
            val at = p.lastIndexOf('=')
            if (at < 0) DebtItem(p, if (parts.size == 1) total else 0L)
            else p.substring(at + 1).trim().replace(",", "").toLongOrNull()?.let { DebtItem(p.substring(0, at).trim(), it) }
        }.filter { it.who.isNotEmpty() && it.amount > 0L }
    }

    /** 匯入 CSV（附加到目前帳本）。回傳新資料與匯入筆數。 */
    fun import(d0: AppData, text: String): Pair<AppData, Int> {
        val rows = parse(text)
        if (rows.size < 2) return Pair(d0, 0)
        val h = rows[0].map { it.trim() }
        fun col(vararg names: String): Int = names.map { h.indexOf(it) }.firstOrNull { it >= 0 } ?: -1
        val cDate = col("日期", "Date", "date")
        val cType = col("類型", "收支", "Type")
        val cAmt = col("金額", "Amount", "amount")
        val cCat = col("分類", "類別", "Category")
        val cSub = col("子分類", "子類別")
        val cAcc = col("帳戶", "Account")
        val cTo = col("轉入帳戶")
        val cNote = col("備註", "Note", "note", "描述")
        val cShop = col("店家", "商店", "Shop", "Merchant")
        val cTags = col("標籤", "Tags")
        val cTime = col("時間", "Time")
        val cFee = col("手續費")
        val cDisc = col("優惠", "折扣")
        val cReimb = col("報銷")
        val cReimbAmt = col("報銷金額")
        val cFx = col("外幣金額")
        val cFxCur = col("外幣幣別")
        val cBill = col("入帳月份")
        val cFxs = col("刷外幣金額")
        val cFxsCur = col("刷外幣幣別")
        val cFxsPend = col("待請款")
        val cDebt = col("欠款對象")
        val cDebtState = col("欠款狀態")
        if (cDate < 0 || cAmt < 0) return Pair(d0, 0)

        var d = d0
        var nextId = d.nextId
        val cats = d.categories.toMutableList()
        val accs = d.accounts.toMutableList()
        val bookId = d.currentBook.id
        val defaultAcc = d.visibleAccounts.firstOrNull()?.id ?: accs.firstOrNull()?.id

        fun findAcc(name: String, currency: String = ""): Long? {
            if (name.isBlank()) return defaultAcc
            accs.firstOrNull { it.name == name }?.let { return it.id }
            val a = if (currency.isEmpty()) Account(nextId++, name, "img:acc_purse", AccountType.OTHER, 0L, accs.size)
            else Account(nextId++, name, AccountType.FOREIGN.emoji, AccountType.FOREIGN, 0L, accs.size, currency = currency)
            accs.add(a)
            return a.id
        }

        fun findCat(kind: TxType, top: String, sub: String): Long? {
            val topName = top.ifBlank { "其他" }
            var p = cats.firstOrNull { it.kind == kind && it.parentId == null && it.name == topName }
            if (p == null) {
                p = Category(nextId++, topName, "img:cat_box", 8, kind, null, cats.count { it.kind == kind && it.parentId == null })
                cats.add(p)
            }
            if (sub.isBlank()) return p.id
            val pid = p.id
            val s = cats.firstOrNull { it.parentId == pid && it.name == sub }
                ?: Category(nextId++, sub, p.emoji, p.color, kind, pid, cats.count { it.parentId == pid }).also { cats.add(it) }
            return s.id
        }

        val added = ArrayList<Txn>()
        for (r in rows.drop(1)) {
            fun get(c: Int): String = if (c >= 0 && c < r.size) untxt(r[c].trim()) else ""
            val date = try {
                LocalDate.parse(get(cDate).replace('/', '-').let { s ->
                    val parts = s.split('-')
                    if (parts.size == 3) "%04d-%02d-%02d".format(parts[0].toInt(), parts[1].toInt(), parts[2].toInt()) else s
                })
            } catch (_: Exception) {
                continue
            }
            val raw = get(cAmt).replace(",", "").replace("$", "").trim()
            val amtD = raw.toDoubleOrNull() ?: continue
            val typeText = get(cType)
            // 匯出的「餘額調整（增加／減少）」要還原成不算收支的調整
            val isAdjust = typeText.contains("餘額調整")
            val type = when {
                isAdjust -> if (typeText.contains("減")) TxType.EXPENSE else TxType.INCOME
                typeText.contains("轉") -> TxType.TRANSFER
                typeText.contains("收") || typeText.equals("income", true) -> TxType.INCOME
                typeText.isEmpty() && amtD > 0 && cType < 0 -> TxType.EXPENSE
                else -> TxType.EXPENSE
            }
            val amount = kotlin.math.abs(Math.round(amtD))
            val fxCur = get(cFxCur).trim().uppercase().takeIf { Currencies.validCode(it) } ?: ""
            val fxRaw = if (fxCur.isNotEmpty()) parseFx(get(cFx), Currencies.of(fxCur).decimals) ?: 0L else 0L
            if (amount == 0L && fxRaw <= 0L) continue
            // 外幣在哪一邊：消費／收入是這個帳戶；轉帳看轉出帳戶本來就是外幣帳戶，不是的話就是轉入那邊
            val fromName = get(cAcc)
            val fxOnFrom = fxRaw > 0L && (type != TxType.TRANSFER || accs.firstOrNull { it.name == fromName }?.isForeign == true)
            // 欠款：「Amy=500;Ken=300」（只有名字的舊寫法＝整筆都欠這個人）。全部都欠別人時帳戶是空的，不能補成預設帳戶
            val debtList = if (type == TxType.EXPENSE && !isAdjust) parseDebtCell(get(cDebt), amount) else emptyList()
            val debtDoneAll = get(cDebtState) == "已還清"
            val debtSelfCsv = if (debtList.isEmpty()) 0L else (amount - debtList.sumOf { it.amount }).coerceAtLeast(0L)
            val accId = if (debtList.isNotEmpty() && debtSelfCsv == 0L) null else findAcc(fromName, if (fxOnFrom) fxCur else "")
            val toId = if (type == TxType.TRANSFER) findAcc(get(cTo), if (fxRaw > 0L && !fxOnFrom) fxCur else "") else null
            val fxAcc = accs.firstOrNull { it.id == (if (fxOnFrom) accId else toId) }
            val fxVal = if (fxRaw > 0L && fxAcc != null && fxAcc.isForeign && fxAcc.currency == fxCur) fxRaw else 0L
            val catId = if (type == TxType.TRANSFER || isAdjust) null else findCat(type, get(cCat), get(cSub))
            added.add(
                Txn(
                    id = nextId++,
                    bookId = bookId,
                    type = type,
                    amount = amount,
                    categoryId = catId,
                    accountId = accId,
                    toAccountId = toId,
                    day = date.toEpochDay(),
                    note = get(cNote),
                    shop = if (type == TxType.TRANSFER || isAdjust) "" else get(cShop).trim(),
                    tags = parseTags(get(cTags)),
                    time = parseTime(get(cTime)),
                    fee = get(cFee).replace(",", "").toDoubleOrNull()?.let { kotlin.math.abs(Math.round(it)) } ?: 0L,
                    discount = if (type == TxType.EXPENSE) get(cDisc).replace(",", "").toDoubleOrNull()?.let { kotlin.math.abs(Math.round(it)) } ?: 0L else 0L,
                    reimb = if (type == TxType.EXPENSE && !isAdjust) when (get(cReimb)) { "待報銷" -> 1; "已報銷" -> 2; else -> 0 } else 0,
                    adjust = isAdjust,
                    fxAmount = fxVal,
                    billMonth = if (!isAdjust) runCatching { billCode(YearMonth.parse(get(cBill).trim())) }.getOrDefault(0) else 0,
                    debtItems = debtList.map { it.copy(done = debtDoneAll) },
                    debtSelf = debtSelfCsv,
                ).let { t0 ->
                    // 台幣帳戶刷外幣：外幣金額、幣別、待請款
                    val sCur = get(cFxsCur).trim().uppercase().takeIf { Currencies.validCode(it) } ?: ""
                    val sAmt = if (sCur.isNotEmpty() && type == TxType.EXPENSE && !isAdjust) parseFx(get(cFxs), Currencies.of(sCur).decimals) ?: 0L else 0L
                    if (sAmt > 0L && accs.firstOrNull { it.id == accId }?.isForeign != true) t0.copy(fxSpendAmount = sAmt, fxSpendCur = sCur, fxPending = get(cFxsPend).trim() == "是") else t0
                }.let { t ->
                    // 外幣欠款：依金額比例把外幣分給每個人
                    if (t.isDebt && t.isFxSpend) t.copy(debtItems = splitDebtUnits(t.debtItems, t.recorded, t.fxSpendAmount)) else t
                }.let { t ->
                    if (t.reimb == 0) t
                    else t.copy(reimbAmount = get(cReimbAmt).replace(",", "").toDoubleOrNull()?.let { Math.round(it) }?.coerceIn(0L, t.paid) ?: t.paid)
                }
            )
        }
        d = d.copy(
            categories = cats,
            accounts = accs,
            txns = sortTxns(d.txns + added),
            nextId = nextId,
        )
        return Pair(d, added.size)
    }
}

/** 欠款還款記錄的 JSON 轉換 */
object DebtCodec {
    fun toJson(list: List<DebtPay>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(JSONObject().put("day", p.day).put("accountId", p.accountId ?: JSONObject.NULL).put("amount", p.amount).put("time", p.time).put("fxAmount", p.fxAmount).put("units", p.units).put("offsetId", p.offsetId))
        }
    }

    fun fromJson(arr: JSONArray?): List<DebtPay> {
        if (arr == null) return emptyList()
        val out = ArrayList<DebtPay>()
        for (n in 0 until arr.length()) {
            val o = arr.getJSONObject(n)
            out.add(DebtPay(o.optLong("day", 0L), if (o.isNull("accountId")) null else o.optLong("accountId"), o.optLong("amount", 0L), o.optInt("time", -1), o.optLong("fxAmount", 0L), o.optLong("units", 0L), o.optLong("offsetId", 0L)))
        }
        return out
    }

    /** 記一筆畫面暫存欠款名單用的文字 */
    fun encode(list: List<DebtItem>): String = if (list.isEmpty()) "" else itemsToJson(list).toString()

    fun decode(s: String): List<DebtItem> = if (s.isBlank()) emptyList() else try { itemsFromJson(JSONArray(s)) } catch (e: Exception) { emptyList() }

    fun itemsToJson(list: List<DebtItem>): JSONArray = JSONArray().apply {
        list.forEach { i -> put(JSONObject().put("who", i.who).put("amount", i.amount).put("units", i.units).put("done", i.done).put("pays", toJson(i.pays))) }
    }

    fun itemsFromJson(arr: JSONArray?): List<DebtItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<DebtItem>()
        for (n in 0 until arr.length()) {
            val o = arr.getJSONObject(n)
            out.add(DebtItem(o.optString("who", ""), o.optLong("amount", 0L), o.optLong("units", 0L), fromJson(o.optJSONArray("pays")), o.optBoolean("done", false)))
        }
        return out
    }

    /**
     * 第一版欠款（10/16 的測試版）只有一個對象：debtTo、debtOrig、debtDone、debtPays，還清時 amount 會改成實際還的總額。
     * 轉成一項：金額回到記的金額（還清後的實際金額由還款記錄算），整筆都是欠的（自己付 0）；外幣欠款不用請款。
     */
    fun migrateV1(t: Txn, o: JSONObject): Txn {
        val who = o.optString("debtTo", "")
        if (t.debtItems.isNotEmpty() || who.isBlank()) return t
        val orig = o.optLong("debtOrig", t.amount).takeIf { it > 0L } ?: t.amount
        val item = DebtItem(who, orig, if (t.fxSpendAmount > 0L) t.fxSpendAmount else 0L, fromJson(o.optJSONArray("debtPays")), o.optBoolean("debtDone", false))
        return t.copy(amount = orig, debtItems = listOf(item), debtSelf = 0L, fxPending = false, accountId = null)
    }
}

/** 報銷明細的 JSON 轉換（存檔用；記一筆畫面也用它把明細暫存成文字） */
object ReimbCodec {
    fun toJson(list: List<ReimbItem>): JSONArray = JSONArray().apply {
        list.forEach { i ->
            put(
                JSONObject().put("who", i.who).put("amount", i.amount).put("closed", i.closed)
                    .put(
                        "pays",
                        JSONArray().apply {
                            i.pays.forEach { p ->
                                put(JSONObject().put("day", p.day).put("accountId", p.accountId ?: JSONObject.NULL).put("amount", p.amount).put("time", p.time).put("fxAmount", p.fxAmount).put("offsetId", p.offsetId))
                            }
                        },
                    )
            )
        }
    }

    fun fromJson(arr: JSONArray?): List<ReimbItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<ReimbItem>()
        for (n in 0 until arr.length()) {
            val o = arr.getJSONObject(n)
            val pa = o.optJSONArray("pays")
            val pays = ArrayList<ReimbPay>()
            if (pa != null) for (k in 0 until pa.length()) {
                val po = pa.getJSONObject(k)
                pays.add(ReimbPay(po.optLong("day", 0L), if (po.isNull("accountId")) null else po.getLong("accountId"), po.optLong("amount", 0L), po.optInt("time", -1), po.optLong("fxAmount", 0L), po.optLong("offsetId", 0L)))
            }
            out.add(ReimbItem(o.optString("who", ""), o.optLong("amount", 0L), pays, o.optBoolean("closed", false)))
        }
        return out
    }

    fun encode(list: List<ReimbItem>): String = if (list.isEmpty()) "" else toJson(list).toString()

    fun decode(s: String): List<ReimbItem> = if (s.isBlank()) emptyList() else try { fromJson(JSONArray(s)) } catch (e: Exception) { emptyList() }
}

/**
 * 子分類的顏色一律跟大分類一樣（App 裡只有大分類能選顏色，改大分類時子分類跟著改）。
 * 讀資料時對齊一次：萬一有子分類存到別的顏色（例如 11/21 使用者回報「宵夜」跟吃喝其他子分類不同色），畫出來還是跟大分類一致。
 */
fun alignSubColors(cats: List<Category>): List<Category> {
    val byId = cats.associateBy { it.id }
    return cats.map { c -> c.parentId?.let { byId[it] }?.let { p -> if (p.color != c.color) c.copy(color = p.color) else c } ?: c }
}
