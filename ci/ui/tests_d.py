# -*- coding: utf-8 -*-
"""0.2.0 之後新增的用例：帳戶分頁、明細／日曆切換、更新餘額、投資帳戶與持股、帳本切換、記一筆選帳戶……
每個用例都用自己的小資料（seed.py），結果寫進 cases.json 對應的編號。"""
import os
import driver as d
import flows as f
import seed as S
from runner import case

D = "d"


# ───────────────────────── 共用小工具 ─────────────────────────
def empty_seed(**kw):
    """沒有任何記錄：現金 $1,000、測試銀行 $50,000、測試信用卡 $0"""
    return S.Seed(f.today(), **kw)


def value_below(ns, label):
    """某個標籤正下方最近的金額文字（例如「本月支出」下面的 $835）"""
    labs = sorted([n for n in ns if n.text == label], key=lambda n: n.cy)
    if not labs:
        return None
    lab = labs[0]
    cand = [n for n in ns if n.text.startswith(("$", "-$", "NT$", "-NT$")) and n.cy > lab.cy and abs(n.x1 - lab.x1) < 60]
    return min(cand, key=lambda n: n.cy).text if cand else None


def to_main():
    """在帳戶明細等子頁時先返回，直到看得到底部分頁"""
    for _ in range(3):
        ns = d.nodes()
        h = max([n.y2 for n in ns] + [1])          # 螢幕高度（縮小螢幕的用例也能用）
        if [n for n in ns if n.text == "明細" and n.cy > 0.83 * h]:
            return
        d.tap_back()


def disabled(ns, label):
    t = d.first(ns, label, True)
    return bool(t) and f.is_disabled(ns, t)


def acc_tab():
    to_main()
    f.tab("帳戶")
    # 帳戶分頁會記得上次捲到哪：如果「總資產」不在畫面上，先捲回最上面
    try:
        d.wait_text("總資產", timeout=4)
    except TimeoutError:
        d.scroll_up(3)
        d.wait_text("總資產", timeout=15)
    d.time.sleep(0.8)


def open_account(name):
    acc_tab()
    # 帳戶分組多的時候，要找的帳戶可能在畫面下面：找不到就往下捲
    for _ in range(4):
        found = [n for n in d.nodes() if n.text == name and n.cy < 2000]
        if found:
            d.tap(found[0])
            break
        d.scroll_down(1)
    else:
        raise TimeoutError(f"找不到帳戶「{name}」")
    # 總值自動算的投資帳戶沒有「更新餘額」，上面寫「帳戶總值」
    d.wait(lambda n: n.text in ("更新餘額", "帳戶總值"), 10, "帳戶明細")
    d.time.sleep(0.8)


def fill_dialog(values):
    """依序填對話框裡的輸入框（每填一格就收鍵盤，位置不會被推走）；None 代表跳過"""
    for i, v in enumerate(values):
        if v is None:
            continue
        ed = d.edits()
        d.fill(ed[i], v)
        d.hide_ime()


REMIND_TITLES = {"扣款": ("固定扣款到期了", "筆固定扣款還沒記"), "預購": ("買好了嗎？", "樣預購買好了嗎？"), "刷卡": ("刷卡等你確認",),
                 "試刷": ("筆試刷還沒填實際金額",), "預估": ("筆預估的刷卡還沒填實際金額",)}


def remind_chip(ns, kind):
    """首頁吉祥物下面的提醒膠囊（扣款 2、預購 1、刷卡 3）"""
    return next((n for n in ns if n.desc.startswith(f"提醒：{kind} ")), None)


def remind_card(ns, kind):
    return any(any(t in n.text for t in REMIND_TITLES[kind]) for n in ns)


def home_open(kind, timeout=8):
    """首頁的提醒收在吉祥物下面的膠囊裡（草圖 ci-out/home_todo.png 甲）：點開那一種（已經開著就不動）；沒有那一種回傳 False"""
    end = d.time.time() + timeout
    while d.time.time() < end:
        ns = d.nodes()
        if remind_card(ns, kind):
            return True
        c = remind_chip(ns, kind)
        if c:
            d.tap(c)
            d.time.sleep(0.8)
            continue
        d.time.sleep(0.5)
    return False


def no_remind(ns, kind):
    """那一種提醒都處理完了：膠囊、卡片都不見"""
    return remind_chip(ns, kind) is None and not remind_card(ns, kind)


def home_values():
    """回到明細分頁（列表），回傳 (本月支出, 收入)"""
    to_main()
    f.tab("明細")
    d.time.sleep(1)
    ns = d.nodes()
    return value_below(ns, "本月支出"), value_below(ns, "收入")


# ───────────────────────── 記一筆與帳本 ─────────────────────────
@case(D, "記一筆選帳戶可以往下滑")
def t_pick_account_scroll():
    d.fresh(S.base(f.today(), extra_accounts=14).json())
    f.open_add()
    # 帳戶按鈕顯示目前的帳戶名稱（預設是常用帳戶的第一個）
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    ns = d.shot("選擇帳戶清單（一開始）")
    d.check("一開始看得到最上面的帳戶「測試銀行」", d.has(ns, "測試銀行", True))
    d.check("一開始看不到最後一個帳戶「帳戶14」（超出畫面）", not d.has(ns, "帳戶14", True))
    for _ in range(4):
        d.swipe(540, 1500, 540, 800)
        if d.has(d.nodes(), "帳戶14", True):
            break
    ns = d.shot("清單往下滑之後")
    d.check("往下滑之後看得到最後一個帳戶「帳戶14」", d.has(ns, "帳戶14", True))
    c = [n for n in ns if n.text == "帳戶14"]
    if c:
        d.tap(c[0])
        d.time.sleep(1)
        ns = d.shot("選了帳戶14")
        d.check("對話框關閉，帳戶按鈕顯示「帳戶14」", d.has(ns, "帳戶14", True) and not d.has(ns, "選擇帳戶", True))


@case(D, "切換帳本的清單可以往下滑")
def t_pick_book_scroll():
    d.fresh(empty_seed(extra_books=30).json())
    d.tap(d.wait(lambda n: n.text == "我的帳本", 10, "帳本按鈕"))
    d.wait_text("切換帳本", timeout=10)
    ns = d.shot("切換帳本（一開始）")
    d.check("一開始看得到「帳本02」", d.has(ns, "帳本02", True))
    d.check("一開始看不到最後一個帳本「帳本31」（超出畫面）", not d.has(ns, "帳本31", True))
    for _ in range(12):   # 31 個帳本，一次約滑過 6 個
        d.swipe(540, 1500, 540, 800)
        if d.has(d.nodes(), "帳本31", True):
            break
    ns = d.shot("往下滑之後")
    d.check("往下滑之後看得到「帳本31」", d.has(ns, "帳本31", True))
    c = [n for n in ns if n.text == "帳本31"]
    if c:
        d.tap(c[0])
        d.time.sleep(1.5)
        ns = d.shot("切換到帳本31")
        d.check("對話框關閉，標題列顯示「帳本31」", d.has(ns, "帳本31", True) and not d.has(ns, "切換帳本", True))


# ───────────────────────── 帳戶分頁 ─────────────────────────
@case(D, "帳戶分頁依類型分組並顯示小計")
def t_acc_groups():
    d.fresh(empty_seed().json())
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("顯示總資產 $51,000", d.has(ns, "$51,000", True), [n.text for n in ns if n.text.startswith("$")][:8])
    heads = {k: [n for n in ns if n.text == k] for k in ("現金", "銀行", "信用卡")}
    d.check("有「現金」「銀行」「信用卡」三個分組標題", all(len(v) >= 1 for v in heads.values()))
    if all(heads.values()):
        hc = min(heads["現金"], key=lambda n: n.cy)
        hb, hk = heads["銀行"][0], heads["信用卡"][0]
        d.check("分組由上到下：現金 → 銀行 → 信用卡", hc.cy < hb.cy < hk.cy, (hc.cy, hb.cy, hk.cy))
        bank = d.first(ns, "測試銀行", True)
        card = d.first(ns, "測試信用卡", True)
        d.check("測試銀行在「銀行」組底下、測試信用卡在「信用卡」組底下", bool(bank and card) and hb.cy < bank.cy < hk.cy < card.cy)
    d.check("沒有帳戶的類型不顯示（電子票證、電子支付、投資、其他）", not any(d.has(ns, t, True) for t in ("電子票證", "電子支付", "投資", "其他")))
    d.check("每組小計：現金 $1,000、銀行 $50,000", d.has(ns, "$1,000", True) and d.has(ns, "$50,000", True))
    d.check("有「編輯排序」按鈕與「新增帳戶」按鈕", d.has(ns, "編輯排序", True) and d.has(ns, "＋ 新增帳戶", True))


@case(D, "帳戶分頁編輯排序")
def t_acc_reorder():
    d.fresh(empty_seed(extra_accounts=3).json())
    acc_tab()
    ns = d.shot("帳戶分頁（一般模式）")
    d.check("一般模式沒有拖曳把手", not d.has(ns, "按住拖曳排序", True))
    d.tap_text("編輯排序", exact=True)
    d.time.sleep(1)
    ns = d.shot("編輯排序模式")
    handles = d.find(ns, "按住拖曳排序", True)
    d.check("按下「編輯排序」後每個帳戶右邊出現拖曳把手（6 個）", len(handles) == 6, len(handles))
    d.check("按鈕變成「完成」", d.has(ns, "完成", True))
    bank, a1 = d.first(ns, "測試銀行", True), d.first(ns, "帳戶01", True)
    d.check("一開始測試銀行在帳戶01上面", bool(bank and a1) and bank.cy < a1.cy)
    # 編輯模式點帳戶不會進明細
    if a1:
        d.tap(a1)
        d.time.sleep(1)
        d.check("編輯排序時點帳戶不會跳進明細", not d.has(d.nodes(), "更新餘額", True))
    # 把「測試銀行」的把手拖到帳戶02的位置
    ns = d.nodes()
    bank, a2 = d.first(ns, "測試銀行", True), d.first(ns, "帳戶02", True)
    hs = [h for h in d.find(ns, "按住拖曳排序", True) if bank and abs(h.cy - bank.cy) < 80]
    if hs and a2:
        h = hs[0]
        d.swipe(h.cx, h.cy, h.cx, a2.cy + 40, 1200)
        d.time.sleep(1)
    ns = d.shot("拖曳之後")
    bank, a1 = d.first(ns, "測試銀行", True), d.first(ns, "帳戶01", True)
    d.check("拖曳後測試銀行排到帳戶01下面", bool(bank and a1) and bank.cy > a1.cy, (bank and bank.cy, a1 and a1.cy))
    d.tap_text("完成", exact=True)
    d.time.sleep(1)
    ns = d.shot("按完成之後")
    d.check("按「完成」後把手消失、按鈕回到「編輯排序」", not d.has(ns, "按住拖曳排序", True) and d.has(ns, "編輯排序", True))
    f.tab("統計")
    d.time.sleep(1)
    acc_tab()
    ns = d.shot("切到統計再回來")
    bank, a1 = d.first(ns, "測試銀行", True), d.first(ns, "帳戶01", True)
    d.check("排序有保留（切分頁再回來，測試銀行仍在帳戶01下面）", bool(bank and a1) and bank.cy > a1.cy)


@case(D, "點帳戶進入明細再返回帳戶分頁")
def t_acc_open_back():
    d.fresh(empty_seed().json())
    open_account("測試銀行")
    ns = d.shot("測試銀行的明細")
    d.check("顯示餘額 $50,000 與「編輯」「更新餘額」", d.has(ns, "$50,000") and d.has(ns, "編輯", True) and d.has(ns, "更新餘額", True))
    d.tap_back()
    d.wait_text("總資產", timeout=10)
    ns = d.shot("返回之後")
    d.check("返回後停在帳戶分頁（有總資產與編輯排序）", d.has(ns, "總資產", True) and d.has(ns, "編輯排序", True))


# ───────────────────────── 明細與日曆 ─────────────────────────
@case(D, "明細與日曆用切換鈕切換")
def t_home_cal_toggle():
    d.fresh(f.base_seed())
    ns = d.shot("明細（列表）")
    d.check("底部分頁沒有「日曆」", not [n for n in ns if n.text == "日曆" and n.cy > 2000])
    d.check("明細頁有「切換成日曆」按鈕與「本月支出」", d.has(ns, "切換成日曆", True) and d.has(ns, "本月支出", True))
    d.tap(d.first(ns, "切換成日曆", True))
    d.wait_text("切換成明細列表", timeout=10)
    ns = d.shot("日曆")
    d.check("切成日曆：標題「日曆」、本月收入／本月支出", d.has(ns, "日曆", True) and d.has(ns, "本月收入") and d.has(ns, "本月支出"))
    f._tap_tab("統計")
    d.time.sleep(1)
    f._tap_tab("明細")
    d.time.sleep(1.2)
    ns = d.shot("統計→再回明細分頁")
    d.check("切到別的分頁再回來，仍是日曆", d.has(ns, "切換成明細列表", True))
    d.tap(d.first(ns, "切換成明細列表", True))
    d.wait_text("切換成日曆", timeout=10)
    ns = d.shot("切回明細")
    d.check("切回明細列表：有「本月支出」大字", d.has(ns, "本月支出", True) and d.has(ns, "切換成日曆", True))


# ───────────────────────── 更新餘額 ─────────────────────────
def kp(s):
    """更新餘額視窗用 App 的計算機鍵盤輸入（- 是「−」鍵）"""
    f.keypad(s.replace("-", "−"))


@case(D, "更新餘額補平差額且不算收支")
def t_adjust_balance():
    d.fresh(empty_seed().json())
    open_account("測試銀行")
    d.tap_text("更新餘額", exact=True)
    d.wait_text("實際的餘額", exact=False, timeout=10)
    ns = d.shot("更新餘額對話框")
    d.check("顯示目前記錄的餘額 $50,000", d.has(ns, "目前記錄的餘額：$50,000"))
    kp("52000")
    ns = d.shot("輸入 52000")
    d.check("預覽：會補記 +$2,000，不算收入", d.has(ns, "會補記 +$2,000，不算收入"))
    d.tap_text("更新", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("更新之後")
    d.check("帳戶餘額變成 $52,000", d.has(ns, "$52,000", True))
    d.check("明細出現「餘額調整」+$2,000", d.has(ns, "餘額調整", True) and d.has(ns, "+$2,000", True))
    d.check("出現提示「已更新餘額…」", d.has(ns, "已更新餘額"))
    exp, inc = home_values()
    d.shot("明細分頁的本月收支")
    d.check("本月支出仍是 $0、收入仍是 $0（餘額調整不算收支）", exp == "$0" and inc == "$0", (exp, inc))


@case(D, "更新餘額：數字相同與信用卡欠款")
def t_adjust_edge():
    d.fresh(empty_seed().json())
    open_account("測試信用卡")
    d.tap_text("更新餘額", exact=True)
    d.wait_text("實際的餘額", exact=False, timeout=10)
    ns = d.shot("信用卡的更新餘額")
    d.check("信用卡有「欠款：先按 − 再輸入金額」的提示", d.has(ns, "先按 − 再輸入金額"))
    kp("0")
    ns = d.shot("輸入和目前一樣的 0")
    d.check("數字相同：提示「不用調整」", d.has(ns, "和記錄的一樣，不用調整"))
    kp("C")
    d.tap_text("更新", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("沒填金額按更新")
    d.check("清空後按更新：提示「請輸入帳戶那時候實際的餘額」且視窗還在", d.has(ns, "請輸入帳戶那時候實際的餘額") and d.has(ns, "實際的餘額"), [n.text for n in ns if n.text][:20])
    kp("-3000")
    ns = d.shot("輸入 -3000")
    d.check("第一個按 − 就是負數：顯示 -$3,000，預覽會補記 -$3,000，不算支出",
            d.has(ns, "-$3,000", True) and d.has(ns, "會補記 -$3,000，不算支出"), [n.text for n in ns if n.text][:20])
    d.tap_text("更新", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("更新之後")
    d.check("信用卡餘額變成 -$3,000", d.has(ns, "-$3,000", True))


@case(D, "更新餘額可以復原")
def t_adjust_undo():
    d.fresh(empty_seed().json())
    open_account("測試銀行")
    d.tap_text("更新餘額", exact=True)
    d.wait_text("實際的餘額", exact=False, timeout=10)
    kp("52000")
    d.tap_text("更新", exact=True)
    d.tap_text("復原", exact=True, timeout=6)   # 提示只停 4 秒，不能先截圖再點
    d.time.sleep(1.5)
    ns = d.shot("按復原之後")
    d.check("餘額回到 $50,000", d.has(ns, "$50,000", True) and not d.has(ns, "$52,000", True))
    d.check("「餘額調整」那一筆消失", not d.has(ns, "餘額調整", True))


# ───────────────────────── 投資帳戶與持股 ─────────────────────────
def invest_seed(with_price=None):
    """測試證券已經買了 0050：100 股、單價 100、手續費 20（現金轉進去 10,000，手續費 20 另外扣）"""
    s = empty_seed(invest=True)
    t = s.transfer(0, 10000, S.CASH, S.INVEST, fee=20, note="買進 0050 100 @ 100.00")
    s.trade(0, "0050", True, 100, 100, 20, "元大50", txn=t)
    s.price("0050", 0, with_price if with_price else 100)
    return s


@case(D, "投資帳戶顯示持股區")
def t_invest_empty():
    d.fresh(empty_seed(invest=True).json())
    acc_tab()
    ns = d.shot("帳戶分頁（有投資帳戶）")
    d.check("有「投資」分組與「測試證券」", d.has(ns, "投資", True) and d.has(ns, "測試證券", True))
    open_account("測試證券")
    ns = d.shot("測試證券的明細")
    d.check("顯示持股市值、成本、未實現損益、已實現損益", all(d.has(ns, t, True) for t in ("持股市值", "成本", "未實現損益", "已實現損益")))
    d.check("有「買進」「賣出」按鈕與還沒有持股的提示", d.has(ns, "買進", True) and d.has(ns, "賣出", True) and d.has(ns, "還沒有持股"))
    d.check("沒有持股時不顯示「抓最新價格」", not d.has(ns, "抓最新價格"))


@case(D, "買進一檔：持股、成本、損益與轉帳")
def t_invest_buy():
    d.fresh(empty_seed(invest=True).json())
    open_account("測試證券")
    d.tap_text("買進", exact=True)
    d.wait_text("買進", timeout=10)
    d.time.sleep(1)
    d.shot("買進對話框")
    fill_dialog(["0050", "ETF50", "100", "100", "20"])
    ns = d.shot("填好之後")
    d.check("預覽：金額 $10,000＋手續費 $20，會同時記一筆轉帳", d.has(ns, "金額 $10,000＋手續費 $20"))
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("買進之後")
    d.check("持股列出「ETF50 0050」", d.has(ns, "ETF50 0050", True))
    d.check("持股市值 $10,000、成本 $10,020", d.has(ns, "$10,000", True) and d.has(ns, "$10,020", True))
    d.check("數量 100 股", d.has(ns, "100 股"))
    d.check("未實現損益 −$20（因為手續費）", d.has(ns, "−$20"), [n.text for n in ns if "$" in n.text][:12])
    d.check("買賣記錄出現這一筆", d.has(ns, "買賣與股利記錄", True))
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金 -$9,020（轉出 10,000＋手續費 20）、測試證券 $10,000", d.has(ns, "-$9,020", True) and d.has(ns, "$10,000", True))
    exp, inc = home_values()
    d.check("本月支出只有手續費 $20，收入 $0", exp == "$20" and inc == "$0", (exp, inc))


@case(D, "手動更新現價並重算損益")
def t_invest_price():
    d.fresh(invest_seed().json())
    open_account("測試證券")
    ns = d.shot("持股")
    d.tap(d.first(ns, "元大50 0050", True))
    d.wait_text("這一檔的買賣與股利記錄", timeout=10)
    d.time.sleep(0.8)
    d.shot("持股頁")
    d.tap_text("更新現價", exact=True)
    d.wait_text("今天的價格", exact=False, timeout=10)
    fill_dialog(["120"])
    d.shot("輸入現價 120")
    d.tap_text("更新", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("更新之後（持股頁）")
    d.check("持股頁：市值 $12,000、未實現損益 +$1,980（+19.8%）", d.has(ns, "$12,000", True) and d.has(ns, "+$1,980（+19.8%）"), [n.text for n in ns if "$" in n.text][:12])
    d.tap_back()
    d.time.sleep(1.2)
    ns = d.shot("回到帳戶頁")
    d.check("持股市值 $12,000", d.has(ns, "$12,000", True))
    d.check("未實現損益 +$1,980（+19.8%）", d.has(ns, "+$1,980（+19.8%）"), [n.text for n in ns if "%" in n.text])


@case(D, "賣出一部分：已實現損益與資金轉回")
def t_invest_sell():
    d.fresh(invest_seed().json())
    open_account("測試證券")
    d.tap_text("賣出", exact=True)
    d.wait_text("賣出", timeout=10)
    d.time.sleep(1)
    fill_dialog([None, None, "200", "120", None])
    ns = d.shot("賣出 200 股（超過持有）")
    d.check("賣出超過持有的股數：股數欄當場提示「超過持有的 100 股」", d.has(ns, "超過持有的 100 股"), [n.text for n in ns if "持有" in n.text])
    d.tap_text("記錄", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("超過持有按記錄")
    d.check("按記錄：提示還在，對話框還在、沒有記錄", d.has(ns, "超過持有的 100 股") and d.has(ns, "股數"), [n.text for n in ns if n.text][:20])
    fill_dialog([None, None, "40", "120", "10"])
    ns = d.shot("賣出 40 股")
    d.check("預覽：金額 $4,800＋手續費 $10", d.has(ns, "金額 $4,800＋手續費 $10"))
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("賣出之後")
    d.check("剩下 60 股", d.has(ns, "60 股"))
    d.check("已實現損益 +$782（賣出 4,800−手續費 10−成本 4,008）", d.has(ns, "+$782"), [n.text for n in ns if "$" in n.text][:14])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金 -$4,230（轉出 10,020 後收回 4,790）", d.has(ns, "-$4,230", True))


@case(D, "投資帳戶總值自動等於持股市值：帳戶明細、帳戶分頁、總資產都用市值，不用同步，也不算收入")
def t_invest_auto_value():
    d.fresh(invest_seed(with_price=120).json())
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("測試證券是市值 $12,000（買進花 10,000）", d.has(ns, "$12,000", True), [n.text for n in ns if "$" in n.text][:14])
    d.check("總資產 $52,980（現金 -9,020＋銀行 50,000＋證券 12,000）", d.has(ns, "$52,980", True), [n.text for n in ns if "$" in n.text][:14])
    open_account("測試證券")
    ns = d.shot("帳戶明細")
    d.check("上面寫「帳戶總值」$12,000、自動算：持股市值", d.has(ns, "帳戶總值", True) and d.has(ns, "$12,000", True) and d.has(ns, "自動算：持股市值", True), [n.text for n in ns if n.text][:14])
    d.check("沒有「更新餘額」「同步市值到餘額」", not d.has(ns, "更新餘額", True) and not d.has(ns, "同步市值到餘額"))
    exp, inc = home_values()
    d.check("本月收入仍是 $0（市值變動不算收入）", inc == "$0", (exp, inc))


@case(D, "刪除買賣記錄連動轉帳一起刪")
def t_invest_delete_trade():
    d.fresh(invest_seed().json())
    open_account("測試證券")
    ns = d.shot("買賣記錄")
    rows = sorted([n for n in ns if n.text == "元大50 0050"], key=lambda n: n.cy)
    d.check("持股與買賣記錄各有一列", len(rows) == 2, len(rows))
    f.swipe_row_left(rows[-1])
    d.tap_text("刪除", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("刪除之後")
    d.check("持股清空（還沒有持股）", d.has(ns, "還沒有持股"))
    d.check("出現「復原」", d.has(ns, "復原", True))
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金回到 $1,000（連動的轉帳一起刪了）", d.has(ns, "$1,000", True) and not d.has(ns, "-$9,020", True))


@case(D, "上網抓價預設關閉：先說明再詢問")
def t_invest_fetch_ask():
    d.fresh(invest_seed().json())
    open_account("測試證券")
    d.tap_text("抓最新價格", exact=True)
    d.wait_text("上網抓最新價格？", timeout=10)
    ns = d.shot("詢問是否上網")
    d.check("說明只送出代號、不傳記帳資料", d.has(ns, "不會傳送任何記帳資料"))
    d.tap_text("不要", exact=True)
    d.time.sleep(1)
    ns = d.shot("按不要之後")
    d.check("對話框關閉，沒有開啟抓價（仍可看到「抓最新價格」，沒有關閉抓價的提示）",
            not d.has(ns, "上網抓最新價格？", True) and d.has(ns, "抓最新價格", True) and not d.has(ns, "點這裡關閉網路抓價"))


@case(D, "買進時要選市場並顯示在持股上")
def t_invest_market():
    d.fresh(empty_seed(invest=True).json())
    open_account("測試證券")
    d.tap_text("買進", exact=True)
    d.wait_text("買進", timeout=10)
    d.time.sleep(1)
    ns = d.shot("買進對話框")
    d.check("有市場選項：台股、美股、日股、韓股（一排可以橫向滑）", all(d.has(ns, m, True) for m in ("台股", "美股", "日股", "韓股")))
    row = d.first(ns, "台股", True)
    if row:
        d.swipe(800, row.cy, 250, row.cy, 500)   # 在那一排裡往左撥，看後面的選項
    ns2 = d.shot("市場選項往右滑")
    d.check("往右滑可以看到港股、加密貨幣", d.has(ns2, "港股", True) and d.has(ns2, "加密貨幣", True))
    row = d.first(ns2, "港股", True)
    if row:
        d.swipe(250, row.cy, 800, row.cy, 500)   # 撥回來，後面要選日股
    d.check("說明名稱只是方便自己辨認", d.has(ns, "名稱（選填，自己看得懂就好"))
    d.tap_text("日股", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("選了日股")
    d.check("代號提示跟著市場變：日股填 7203", d.has(ns, "7203"))
    fill_dialog(["7203", "TOYOTA", "10", "3000", "0.21"])      # 日股單價用日圓記，要填匯率（1 JPY = 幾元台幣）
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("買進之後")
    d.check("持股列出「TOYOTA 7203」並標示「日股」", d.has(ns, "TOYOTA 7203", True) and d.has(ns, "日股", True))


@case(D, "抓最新價格要列出沒抓到的是哪一檔")
def t_invest_fetch_fail():
    s = empty_seed(invest=True)
    t = s.transfer(0, 5000, S.CASH, S.INVEST)
    s.trade(0, "ZZZZ9999", True, 10, 500, 0, "FAKE", txn=t, market="US")
    d.fresh(s.json())
    open_account("測試證券")
    d.tap_text("抓最新價格", exact=True)
    d.wait_text("上網抓最新價格？", timeout=10)
    d.tap_text("開啟並抓價", exact=True)
    d.wait_text("抓價結果", timeout=60)
    ns = d.shot("抓價結果")
    d.check("結果裡列出沒抓到的代號 ZZZZ9999", d.has(ns, "ZZZZ9999"))
    d.check("有「沒抓到」的分類與處理建議（確認市場、代號，或手動輸入）", d.has(ns, "沒抓到") and d.has(ns, "手動輸入"))
    d.check("寫出原因：Yahoo 找不到這個代號", d.has(ns, "原因：Yahoo 找不到這個代號", True), [n.text for n in ns if "原因" in n.text])
    d.tap_text("關閉", exact=True)
    d.time.sleep(1)
    ns = d.shot("關閉之後")
    d.check("持股那一列標示「抓不到價格」", d.has(ns, "抓不到價格"))


@case(D, "抓最新價格會更新持股現價")
def t_invest_fetch_real():
    # 持股是今天記的、成交價故意設成 1 元；抓到的真實價格（0050 約一百多元）一定不是 1。
    # 這個用例會真的連 Yahoo Finance，雲端沒有網路時會失敗（失敗訊息會寫是沒抓到）
    s = empty_seed(invest=True)
    s.trade(0, "0050", True, 10, 1, 0, "ETF", market="TW")
    d.fresh(s.json())
    open_account("測試證券")
    ns = d.shot("抓價前")
    d.check("抓價前現價是成交價 1.00", d.has(ns, "現價 1.00"))
    d.tap_text("抓最新價格", exact=True)
    d.wait_text("上網抓最新價格？", timeout=10)
    d.tap_text("開啟並抓價", exact=True)
    d.wait_text("抓價結果", timeout=60)
    ns = d.shot("抓價結果")
    d.check("結果顯示「1 檔都更新了」（沒有的話代表網路不通或抓不到）", d.has(ns, "1 檔都更新了", True), [n.text for n in ns if "檔" in n.text])
    d.tap_text("關閉", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("抓價後")
    import re
    nums = [float(m.group(1).replace(",", "")) for n in ns for m in [re.search(r"現價 ([\d,\.]+)", n.text)] if m]
    d.check("持股現價已經不是 1.00（抓到的價格有套用）", bool(nums) and nums[0] > 5, nums)
    d.check("沒有出現「抓不到價格」", not d.has(ns, "抓不到價格"))


# ───────────────────────── 帳戶分頁：收折、隱藏帳戶、貸款 ─────────────────────────
@case(D, "帳戶分頁的分組可以收折")
def t_acc_collapse():
    d.fresh(empty_seed(extra_accounts=2).json())
    acc_tab()
    ns = d.shot("全部展開")
    d.check("展開時看得到銀行組的帳戶", d.has(ns, "測試銀行", True) and d.has(ns, "帳戶01", True))
    head = d.first(ns, "銀行", True)
    d.check("有「銀行」分組標題", head is not None)
    if head:
        d.tap(head)
        d.time.sleep(1)
        ns = d.shot("收折銀行組")
        d.check("收折後銀行組的帳戶不顯示，標題與其他組還在", not d.has(ns, "測試銀行", True) and not d.has(ns, "帳戶01", True) and d.has(ns, "銀行", True) and d.has(ns, "信用卡", True))
        d.check("總資產不受收折影響", d.has(ns, "$51,000", True))
        d.tap(d.first(ns, "銀行", True))
        d.time.sleep(1)
        ns = d.shot("再展開")
        d.check("再點一次就展開", d.has(ns, "測試銀行", True) and d.has(ns, "帳戶01", True))


@case(D, "隱藏的帳戶不在帳戶分頁顯示但可以打開")
def t_acc_hidden():
    d.fresh(empty_seed(hidden_account=True).json())
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("隱藏的帳戶不顯示", not d.has(ns, "隱藏帳戶"))
    d.check("總資產不含隱藏帳戶（$51,000）", d.has(ns, "$51,000", True))
    d.check("有「顯示已隱藏的帳戶（1）」", d.has(ns, "顯示已隱藏的帳戶（1）", True))
    sw, first = d.first(ns, "顯示已隱藏的帳戶（1）", True), d.first(ns, "現金", True)
    d.check("開關在最上方（在第一個分組「現金」之前，比較好按）", bool(sw and first) and sw.cy < first.cy, (sw and sw.cy, first and first.cy))
    d.tap_text("顯示已隱藏的帳戶（1）", exact=True)
    d.time.sleep(1)
    ns = d.shot("打開隱藏的帳戶")
    d.check("打開後看得到「隱藏帳戶（已隱藏）」", d.has(ns, "隱藏帳戶（已隱藏）", True))
    d.check("按鈕變成「收起已隱藏的帳戶」，總資產仍是 $51,000", d.has(ns, "收起已隱藏的帳戶", True) and d.has(ns, "$51,000", True))
    d.tap_text("收起已隱藏的帳戶", exact=True)
    d.time.sleep(1)
    ns = d.shot("再收起")
    d.check("再收起後又看不到", not d.has(ns, "隱藏帳戶"))


@case(D, "貸款帳戶：和信用卡同屬負債，還款是轉帳不算支出")
def t_acc_loan():
    s = empty_seed(loan=True)
    s.transfer(0, 11291, S.BANK, S.LOAN, note="信貸第1期")
    d.fresh(s.json())
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("有「貸款」分組與「信貸」帳戶", d.has(ns, "貸款", True) and d.has(ns, "信貸", True))
    d.check("信貸餘額 -$188,709（初始 -200,000 加上還款 11,291）", d.has(ns, "-$188,709", True), [n.text for n in ns if "$" in n.text][:10])
    d.check("總資產 -$149,000（把欠款算進去）", d.has(ns, "-$149,000", True))
    exp, inc = home_values()
    d.check("還款是轉帳：本月支出 $0", exp == "$0", (exp, inc))
    open_account("信貸")
    d.tap_text("更新餘額", exact=True)
    d.wait_text("實際的餘額", exact=False, timeout=10)
    ns = d.shot("貸款的更新餘額")
    d.check("貸款的更新餘額也提示欠款先按 −", d.has(ns, "先按 − 再輸入金額"))
    d.check("有日期和時間可以改（預設現在）", any(n.text.startswith("今天") for n in ns) and any(len(n.text) == 5 and n.text[2] == ":" for n in ns), [n.text for n in ns if n.text][:20])


# ───────────────────────── 記一筆：選帳戶分類與常用帳戶 ─────────────────────────
@case(D, "記一筆選帳戶：常用帳戶在最上面，其餘依類型分組")
def t_pick_account_groups():
    d.fresh(f.base_seed())
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    ns = d.shot("選擇帳戶")
    d.check("有「常用帳戶」分組", d.has(ns, "常用帳戶", True))
    fav = d.first(ns, "常用帳戶", True)
    bank_h, card_h = d.first(ns, "銀行", True), d.first(ns, "信用卡", True)
    d.check("有「銀行」「信用卡」分組標題（依類型分組）", bank_h is not None and card_h is not None)
    if fav and bank_h and card_h:
        d.check("由上到下：常用帳戶 → 銀行 → 信用卡", fav.cy < bank_h.cy < card_h.cy, (fav.cy, bank_h.cy, card_h.cy))
    names = [n for n in ns if n.text == "測試銀行"]
    d.check("常用的測試銀行會在常用帳戶與原本的分組各出現一次", len(names) == 2, len(names))
    d.check("沒用過的信用卡不會出現在常用帳戶裡", len([n for n in ns if n.text == "測試信用卡"]) == 1)


@case(D, "帳戶分組的收折狀態重開 App 後保留")
def t_acc_collapse_persist():
    d.fresh(empty_seed(extra_accounts=2).json())
    acc_tab()
    d.tap(d.first(d.nodes(), "銀行", True))
    d.time.sleep(1)
    ns = d.shot("收折銀行組")
    d.check("收折後看不到銀行組的帳戶", not d.has(ns, "測試銀行", True) and not d.has(ns, "帳戶01", True))
    d.restart()
    acc_tab()
    ns = d.shot("重開 App 後")
    d.check("重開後銀行組仍然是收折的（帳戶沒顯示，標題還在）", not d.has(ns, "測試銀行", True) and not d.has(ns, "帳戶01", True) and d.has(ns, "銀行", True))
    d.tap(d.first(ns, "銀行", True))
    d.time.sleep(1)
    d.restart()
    acc_tab()
    ns = d.shot("展開後再重開")
    d.check("展開之後再重開，仍然是展開的", d.has(ns, "測試銀行", True) and d.has(ns, "帳戶01", True))


@case(D, "常用帳戶：標了星號的固定在最上面，其餘自動補")
def t_favorite_first():
    d.fresh(S.base(f.today(), fav_card=True).json())    # 測試信用卡從沒用過，但標了星號
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    ns = d.shot("選擇帳戶")
    fav = d.first(ns, "常用帳戶", True)
    star = sorted([n for n in ns if n.desc == "取消常用帳戶"], key=lambda n: n.cy)      # 實心星號 = 已設為常用
    d.check("標了星號的測試信用卡（沒用過）也出現在常用帳戶，右邊是實心星號", bool(star))
    cash_lines = [n for n in ns if n.text == "現金"]
    if fav and star and cash_lines:
        d.check("星號帳戶排在最前面：常用帳戶標題 → 實心星號的測試信用卡 → 其他自動補的帳戶（現金…）",
                fav.cy < star[0].cy < min(n.cy for n in cash_lines), (fav.cy, star[0].cy, min(n.cy for n in cash_lines)))
    d.check("自動補的常用帳戶還在（用過的現金、測試銀行）", len(cash_lines) >= 2 and len([n for n in ns if n.text == "測試銀行"]) >= 2)


@case(D, "帳戶編輯可以設為常用帳戶")
def t_favorite_switch():
    d.fresh(f.base_seed())
    open_account("測試銀行")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    ns = d.shot("編輯帳戶")
    label = d.first(ns, "常用帳戶", True)
    d.check("編輯帳戶有「常用帳戶」開關", label is not None)
    if label:
        sw = [n for n in ns if n.checkable and abs(n.cy - label.cy) < 100]   # 開關在畫面結構裡是 checkable 的 View
        d.check("找得到那個開關", bool(sw))
        if sw:
            d.tap(sw[0])
            d.time.sleep(0.8)
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("儲存之後")
    d.tap_back()
    to_main()
    f.tab("明細")
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    ns = d.shot("選擇帳戶")
    d.check("測試銀行標了星號：選擇帳戶時出現實心星號", d.has(ns, "取消常用帳戶", True))


def star_near(ns, y, desc=None):
    """某個高度附近的星號按鈕（desc 可指定「設為常用帳戶」或「取消常用帳戶」）"""
    c = [n for n in ns if n.desc in ("設為常用帳戶", "取消常用帳戶") and abs(n.cy - y) < 90 and (desc is None or n.desc == desc)]
    return min(c, key=lambda n: abs(n.cy - y)) if c else None


@case(D, "帳戶分頁：點星號直接設為常用帳戶")
def t_star_in_account_tab():
    d.fresh(f.base_seed())
    acc_tab()
    ns = d.shot("帳戶分頁")
    bank = d.first(ns, "測試銀行", True)
    d.check("找得到測試銀行", bank is not None)
    stars = [n for n in ns if n.desc in ("設為常用帳戶", "取消常用帳戶")]
    d.check("每個帳戶列都有星號按鈕", len(stars) >= 3, len(stars))
    st = star_near(ns, bank.cy) if bank else None
    d.check("測試銀行的星號一開始是空心（設為常用帳戶）", st is not None and st.desc == "設為常用帳戶", st.desc if st else None)
    bal = [n for n in ns if bank and (n.text.startswith("$") or n.text.startswith("-$")) and abs(n.cy - bank.cy) < 70 and n.cx > bank.cx]
    d.check("星號在餘額的右邊（餘額在前、星號在後）", bool(bal) and st is not None and st.cx > bal[0].cx, (st.cx if st else None, bal[0].cx if bal else None))
    if st:
        d.tap(st)
        d.time.sleep(1)
        ns = d.shot("點星號之後")
        bank = d.first(ns, "測試銀行", True)
        st = star_near(ns, bank.cy) if bank else None
        d.check("點了之後變成實心（取消常用帳戶）", st is not None and st.desc == "取消常用帳戶", st.desc if st else None)
    f.tab("明細")
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    ns = d.shot("記一筆選帳戶")
    fav = d.first(ns, "常用帳戶", True)
    solid = sorted([n for n in ns if n.desc == "取消常用帳戶"], key=lambda n: n.cy)
    d.check("記一筆選帳戶：常用帳戶區有實心星號的測試銀行", bool(fav) and bool(solid) and solid[0].cy > fav.cy)


@case(D, "記一筆選帳戶：在清單裡直接點星號設為常用")
def t_star_in_picker():
    d.fresh(f.base_seed())
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    ns = d.shot("選擇帳戶")
    before = len([n for n in ns if n.desc == "取消常用帳戶"])
    cards = sorted([n for n in ns if n.text == "測試信用卡"], key=lambda n: n.cy)
    d.check("找得到測試信用卡那一列", bool(cards))
    st = star_near(ns, cards[-1].cy, "設為常用帳戶") if cards else None
    d.check("測試信用卡的星號是空心", st is not None)
    if st:
        d.tap(st)
        d.time.sleep(1)
        ns = d.shot("點星號之後")
        after = len([n for n in ns if n.desc == "取消常用帳戶"])
        d.check("點了之後多出實心星號（常用帳戶區和類型分組各一個）", after >= before + 2, (before, after))
        d.check("點星號不會選走帳戶、對話框還在", d.has(ns, "選擇帳戶", True))
    d.tap_text("關閉", exact=True)
    d.time.sleep(0.8)
    acc_tab()
    ns = d.shot("帳戶分頁")
    row = d.first(ns, "測試信用卡", True)
    st = star_near(ns, row.cy) if row else None
    d.check("帳戶分頁的測試信用卡也是實心星號", st is not None and st.desc == "取消常用帳戶", st.desc if st else None)


# ───────────────────────── 記錄時間 ─────────────────────────
def wheel_hours(ns):
    """時間滾輪：小時那一列（左半邊）的數字，由上到下"""
    import re
    return sorted([n for n in ns if re.fullmatch(r"\d\d", n.text) and n.cx < 540 and 900 < n.cy < 1700], key=lambda n: n.cy)


def wheel_minutes(ns):
    import re
    return sorted([n for n in ns if re.fullmatch(r"\d\d", n.text) and n.cx >= 540 and 900 < n.cy < 1700], key=lambda n: n.cy)


def tap_wheel_to_type():
    """點一下滾輪上的小時（正中間那個）→ 直接變成鍵盤輸入，不用按任何切換按鈕"""
    hs = wheel_hours(d.nodes())
    d.tap(hs[len(hs) // 2])
    for _ in range(10):         # 等螢幕鍵盤真的出來再打字，太早打會被吃掉
        d.time.sleep(0.5)
        if d.ime_shown():
            break
    d.time.sleep(0.5)


def type_time(hh, mm):
    """鍵盤輸入的時間：一出現小時就已經選取，直接打；小時輸入滿 2 位數會自動跳到分鐘（也是選取狀態）。
    輸入太快會吃掉字，所以分兩段、中間等一下。畫面上同時只有一格是輸入框，不能用重試（重試會打到分鐘那格）"""
    # 一個數字一個數字打、中間等一下：adb 一次送兩個字太快，第二個字會被套在還沒更新的舊內容上（真人打不出這個速度）
    for ch in hh:
        d.type_text(ch)
        d.time.sleep(0.5)
    d.time.sleep(0.8)
    for ch in mm:
        d.type_text(ch)
        d.time.sleep(0.5)
    d.time.sleep(0.6)


@case(D, "記一筆可以設定時間並在編輯時看得到")
def t_txn_time():
    import re
    d.fresh(empty_seed().json())
    f.open_add()
    ns = d.shot("記一筆")
    chip = next((n for n in ns if re.fullmatch(r"\d\d:\d\d", n.text)), None)
    d.check("日期旁邊有時間按鈕，預設是現在的時間（HH:mm）", chip is not None, [n.text for n in ns if ":" in n.text][:5])
    if chip:
        d.tap(chip)
        d.wait_text("選擇時間", timeout=10)
        d.shot("選擇時間對話框")
        # 預設是滾輪；點一下滾輪就直接變鍵盤輸入
        tap_wheel_to_type()
        type_time("09", "30")
        d.shot("輸入 09:30")
        d.tap_text("確定", exact=True)
        d.time.sleep(1)
    ns = d.shot("設定後")
    d.check("時間按鈕變成 09:30", d.has(ns, "09:30", True))
    f.keypad("100")
    f.save_edit()
    d.time.sleep(1)
    d.wait(lambda n: n.text == "-$100", 10, "剛記的這一筆")
    # 畫面上有兩個 -$100：上面「結餘」卡片，和下面的明細列；要點明細列（比較下面那個）
    row = max([n for n in d.nodes() if n.text == "-$100"], key=lambda n: n.cy)
    d.tap(row)
    f.edit_open()
    ns = d.shot("編輯這一筆")
    d.check("編輯時時間按鈕顯示 09:30（有存下來）", d.has(ns, "09:30", True))
    d.tap(d.first(d.nodes(), "關閉"))
    d.time.sleep(1.2)
    d.check("返回列表後，明細列沒有出現 09:30", not d.has(d.nodes(), "09:30"))


@case(D, "舊記錄沒有時間：編輯時顯示未設定")
def t_txn_time_unset():
    s = empty_seed()
    s.expense(0, 85, S.C_FOOD, note="old")      # 沒有 time 欄位，就是舊資料
    d.fresh(s.json())
    d.wait(lambda n: n.text == "-$85", 10, "舊記錄")
    row = max([n for n in d.nodes() if n.text == "-$85"], key=lambda n: n.cy)   # 明細列，不是上面的結餘卡片
    d.tap(row)
    f.edit_open()
    ns = d.shot("編輯舊記錄")
    d.check("時間按鈕顯示「未設定時間」", d.has(ns, "未設定時間", True))


@case(D, "帳戶明細每一筆都顯示做完之後的餘額")
def t_running_balance():
    # 測試銀行初始 $50,000。昨天（沒有時間）支出 300；今天 10:00 支出 100、11:40 收入 1,000、15:00 支出 200
    # 帳戶明細只顯示這個月：1 號時「昨天」那筆改記今天，沒有時間的排在當天最下面，順序一樣
    s = empty_seed()
    s.expense(s.back(1), 300, S.C_FOOD, acc=S.BANK, note="y")
    s.expense(0, 100, S.C_FOOD, acc=S.BANK, note="a", time=600)
    s.income(0, 1000, S.C_SALARY, acc=S.BANK, note="b", time=700)
    s.expense(0, 200, S.C_FOOD, acc=S.BANK, note="c", time=900)
    d.fresh(s.json())
    open_account("測試銀行")
    ns = d.shot("測試銀行的明細")
    want = ["餘額 $50,400", "餘額 $50,600", "餘額 $49,600", "餘額 $49,700"]   # 由上到下（新到舊）
    nodes = [d.first(ns, w, True) for w in want]
    d.check("每一筆下面都有「餘額」：15:00 之後 $50,400、11:40 之後 $50,600、10:00 之後 $49,600、昨天之後 $49,700",
            all(nodes), [n.text for n in ns if n.text.startswith("餘額")])
    if all(nodes):
        ys = [n.cy for n in nodes]
        d.check("同一天依時間排：15:00 在最上面，再來 11:40、10:00，最後是昨天", ys == sorted(ys), ys)
    d.check("最新一筆的餘額等於帳戶目前的餘額（標題 $50,400）", d.has(ns, "$50,400", True))
    amt = d.first(ns, "-$200", True)
    bal = d.first(ns, "餘額 $50,400", True)
    d.check("餘額就在金額的正下方（一大一小，列不會變高）", bool(amt and bal) and bal.cy > amt.cy and abs(bal.x2 - amt.x2) < 60 and bal.cy - amt.cy < 80,
            (amt and (amt.cx, amt.cy), bal and (bal.cx, bal.cy)))


@case(D, "選時間：預設滾輪，可以滑動，點一下滾輪就變鍵盤輸入")
def t_time_wheel():
    import re
    d.fresh(empty_seed().json())
    f.open_add()
    ns = d.nodes()
    chip = next(n for n in ns if re.fullmatch(r"\d\d:\d\d", n.text))
    h0 = int(chip.text[:2])
    d.tap(chip)
    d.wait_text("選擇時間", timeout=10)
    ns = d.shot("選擇時間（滾輪）")
    d.check("預設是滾輪（沒有輸入框），而且沒有「改用鍵盤輸入」按鈕", not d.edits() and not d.has(ns, "改用鍵盤輸入"))
    # 小時那一列的各個數字（左半邊、兩位數），中間那個是目前選的
    hours = wheel_hours(ns)
    d.check("看得到小時的滾輪（多個數字上下排列）", len(hours) >= 3, [n.text for n in hours])
    if len(hours) >= 3:
        mid = hours[len(hours) // 2]
        step = hours[1].cy - hours[0].cy
        # 手指由下往上滑 2 格 → 小時 +2；已經太晚（12 點以後）就反方向（-2）。慢慢滑，滑完會自動對齊
        up = h0 < 12
        if up:
            d.swipe(mid.cx, mid.cy + step, mid.cx, mid.cy - step, 1200)
        else:
            d.swipe(mid.cx, mid.cy - step, mid.cx, mid.cy + step, 1200)
        d.time.sleep(1.2)
        d.shot("滑動之後")
    d.tap_text("確定", exact=True)
    d.time.sleep(1)
    ns = d.shot("確定之後")
    chip2 = next((n for n in ns if re.fullmatch(r"\d\d:\d\d", n.text)), None)
    h1 = int(chip2.text[:2]) if chip2 else -1
    d.check("滑動滾輪後小時改變了（約 ±2）", chip2 is not None and 1 <= abs(h1 - h0) <= 3, (h0, h1))
    # 點一下滾輪 → 直接變鍵盤輸入，打字設成 09:30
    d.tap(chip2)
    d.wait_text("選擇時間", timeout=10)
    tap_wheel_to_type()
    ns = d.shot("點滾輪之後")
    d.check("點一下滾輪就變成鍵盤輸入（出現輸入框）", bool(d.edits()))
    d.check("沒有任何切換按鈕（改用滾輪／改用鍵盤輸入）", not d.has(ns, "改用滾輪") and not d.has(ns, "改用鍵盤輸入"))
    type_time("09", "30")
    d.tap_text("確定", exact=True)
    d.time.sleep(1)
    ns = d.shot("鍵盤輸入之後")
    d.check("用鍵盤輸入 09:30 後時間按鈕是 09:30", d.has(ns, "09:30", True))


@case(D, "選時間滾輪可以循環：23 之後接 00、59 之後接 00")
def t_time_wheel_loop():
    import re
    d.fresh(empty_seed().json())
    f.open_add()
    chip = next(n for n in d.nodes() if re.fullmatch(r"\d\d:\d\d", n.text))
    d.tap(chip)
    d.wait_text("選擇時間", timeout=10)
    tap_wheel_to_type()
    type_time("23", "59")
    d.tap_text("確定", exact=True)
    d.time.sleep(1)
    d.check("先把時間設成 23:59", d.has(d.nodes(), "23:59", True))
    d.tap(next(n for n in d.nodes() if n.text == "23:59"))
    d.wait_text("選擇時間", timeout=10)
    d.time.sleep(1)
    ns = d.shot("23:59 的滾輪")
    hs = [n.text for n in wheel_hours(ns)]
    ms = [n.text for n in wheel_minutes(ns)]
    d.check("小時滾輪：23 的下面接 00、01（循環）", hs == ["21", "22", "23", "00", "01"], hs)
    d.check("分鐘滾輪：59 的下面接 00、01（循環）", ms == ["57", "58", "59", "00", "01"], ms)


@case(D, "日曆選了日期，記一筆預設是那一天")
def t_add_uses_calendar_day():
    import datetime
    d.fresh(f.base_seed())
    f.tab("日曆")
    d.time.sleep(1.5)
    yday = f.today() - datetime.timedelta(days=1)
    f.cal_show_month_of(yday)
    ns = d.nodes()
    cells = [n for n in ns if n.text == str(yday.day) and 400 < n.cy < 1300]
    d.check("日曆裡找得到昨天的日期格", bool(cells))
    if cells:
        d.tap(cells[0])
        d.time.sleep(1.2)
    f.open_add()
    ns = d.shot("日曆選了昨天後按記一筆")
    want = f"昨天・{yday.month}/{yday.day}"
    d.check(f"記一筆的日期預設是日曆選的那天（{want}）", d.has(ns, want, True), [n.text for n in ns if "・" in n.text][:4])
    d.tap(d.first(d.nodes(), "關閉"))
    d.time.sleep(1)
    f.tab("明細")                      # 切回列表（不是日曆）
    f.open_add()
    ns = d.shot("列表模式按記一筆")
    d.check("在明細列表按記一筆，日期仍是今天", d.has(ns, "今天・", False), [n.text for n in ns if "・" in n.text][:4])


# ───────────────────────── 帳戶徽章：銀行／行動支付預設 ─────────────────────────
def icon_open(ns=None):
    """點編輯畫面的圖示（右下角有小鉛筆），打開選圖示的視窗"""
    d.tap(d.wait(lambda n: n.desc == "換圖示", 10, "換圖示"))
    d.wait_text("選了先在這裡看樣子", timeout=8)
    d.time.sleep(0.6)


def icon_tab(t):
    d.tap_text(t, exact=True)
    d.time.sleep(0.8)


def icon_ok():
    """選圖示的視窗按「完成」，回到編輯畫面"""
    d.tap_text("完成", exact=True, lowest=True)
    d.time.sleep(1)


@case(D, "帳戶徽章可以直接選銀行或行動支付")
def t_badge_presets():
    d.fresh(f.base_seed())
    open_account("測試銀行")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    icon_open()
    icon_tab("文字")
    ns = d.shot("點圖示 → 文字")
    d.check("有「常見銀行」與「常見行動支付」兩排預設可以選", d.has(ns, "常見銀行", True) and d.has(ns, "常見行動支付", True), [n.text for n in ns][:30])
    d.check("銀行那排有台新，行動支付那排有街口支付", d.has(ns, "台新", True) and d.has(ns, "街口支付", True))
    d.tap_text("台新", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("選了台新")
    texts = [e.text for e in d.edits()]
    d.check("選了台新：文字變成「台新」", "台新" in texts, texts)
    icon_ok()
    ns = d.shot("按完成回到編輯帳戶")
    texts = [e.text for e in d.edits()]
    d.check("回到編輯帳戶：圖示是「台新」，帳戶名稱不變", d.has(ns, "台新", True) and "測試銀行" in texts, texts)
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("儲存之後")
    d.check("帳戶頁的圖示是「台新」徽章，名稱仍是測試銀行", d.has(ns, "台新", True) and d.has(ns, "測試銀行", True))
    # 再改成行動支付
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    icon_open()                      # 用文字當圖示：直接打開在「文字」
    d.tap_text("街口支付", exact=True)
    d.time.sleep(0.8)
    texts = [e.text for e in d.edits()]
    d.check("改選街口支付：文字變成「街口」", "街口" in texts, texts)
    icon_ok()
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("改成街口之後")
    d.check("帳戶頁的圖示變成「街口」，不再是「台新」", d.has(ns, "街口", True) and not d.has(ns, "台新", True))


# ───────────────────────── 信用卡共用額度 ─────────────────────────
@case(D, "信用卡共用額度：兩張卡共用一份額度，已用金額加總")
def t_shared_limit():
    # 測試信用卡額度 100,000，花了 30,000；第二張卡沒有自己的額度，花了 20,000
    s = empty_seed(card2=True)
    s.expense(-1, 30000, S.C_SHOP, acc=S.CARD, note="a")
    s.expense(-1, 20000, S.C_SHOP, acc=S.CARD2, note="b")
    d.fresh(s.json())
    open_account("第二張卡")
    ns = d.shot("第二張卡（還沒共用）")
    d.check("還沒設定共用時，第二張卡沒有額度資訊", not d.has(ns, "額度 $"))
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    for _ in range(4):                 # 對話框內容比較長，往下滑到「共用額度」
        if d.has(d.nodes(), "可以多選", False):
            break
        d.swipe(540, 1400, 540, 800, 500)
        d.time.sleep(0.6)
    ns = d.shot("編輯第二張卡")
    d.check("信用卡編輯有「共用額度」選項，列出其他信用卡可以點選（可以多選）", d.has(ns, "共用額度", False) and d.has(ns, "可以多選", False) and d.has(ns, "測試信用卡", True),
            [n.text for n in ns if n.text][:40])
    d.tap_text("測試信用卡", exact=True)
    d.time.sleep(0.8)
    d.shot("選了測試信用卡")
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("儲存之後")
    d.check("第二張卡顯示共用的額度：已用 $50,000（兩張加總）・可用 $50,000・額度 $100,000",
            d.has(ns, "已用 $50,000・可用 $50,000・額度 $100,000", True), [n.text for n in ns if "已用" in n.text])
    d.check("有說明和哪些卡共用額度", d.has(ns, "共用額度", False) and d.has(ns, "測試信用卡", False))
    # 主卡（測試信用卡）也看得到同樣的共用資訊
    d.tap_back()
    to_main()
    open_account("測試信用卡")
    ns = d.shot("測試信用卡")
    d.check("主卡也顯示加總後的已用 $50,000、可用 $50,000", d.has(ns, "已用 $50,000・可用 $50,000・額度 $100,000", True), [n.text for n in ns if "已用" in n.text])
    # 帳戶分頁：第二張卡顯示共用後的可用額度
    d.tap_back()
    to_main()
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("帳戶分頁兩張卡都顯示「可用 $50,000」", len([n for n in ns if n.text == "可用 $50,000"]) == 2, [n.text for n in ns if n.text.startswith("可用")])



def scroll_to(text, tries=6):
    """帳戶編輯對話框比較長，往下滑到某段文字出現"""
    for _ in range(tries):
        if d.has(d.nodes(), text, False):
            return True
        d.swipe(540, 1400, 540, 800, 500)
        d.time.sleep(0.6)
    return d.has(d.nodes(), text, False)


@case(D, "信用卡共用額度可以多選：一次選好所有一起共用的卡")
def t_shared_limit_multi():
    # 主卡（測試信用卡）額度 100,000，花 30,000；第二張卡花 20,000、第三張卡花 10,000，這兩張沒有自己的額度
    s = empty_seed(card2=True, card3=True)
    s.expense(-1, 30000, S.C_SHOP, acc=S.CARD, note="a")
    s.expense(-1, 20000, S.C_SHOP, acc=S.CARD2, note="b")
    s.expense(-1, 10000, S.C_SHOP, acc=S.CARD3, note="c")
    d.fresh(s.json())
    open_account("測試信用卡")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    found = scroll_to("可以多選")
    ns = d.shot("主卡的編輯畫面")
    d.check("主卡的編輯畫面有「和這張卡共用額度的信用卡（可以多選）」", found)
    d.check("清單同時列出第二張卡和第三張卡", d.has(ns, "第二張卡", True) and d.has(ns, "第三張卡", True), [n.text for n in ns if n.text][:40])
    d.tap_text("第二張卡", exact=True)
    d.tap_text("第三張卡", exact=True)
    d.shot("兩張都選了")
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("儲存之後")
    d.check("主卡顯示三張卡加總：已用 $60,000・可用 $40,000・額度 $100,000",
            d.has(ns, "已用 $60,000・可用 $40,000・額度 $100,000", True), [n.text for n in ns if "已用" in n.text])
    d.tap_back()
    to_main()
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("帳戶分頁三張卡都顯示「可用 $40,000」", len([n for n in ns if n.text == "可用 $40,000"]) == 3, [n.text for n in ns if n.text.startswith("可用")])
    # 再編輯一次，取消第三張卡
    open_account("測試信用卡")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    scroll_to("可以多選")
    ns = d.shot("再次編輯主卡")
    d.check("已選的卡會是選取狀態，仍然列出第二張卡和第三張卡", d.has(ns, "第二張卡", True) and d.has(ns, "第三張卡", True))
    d.tap_text("第三張卡", exact=True)
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("取消第三張卡之後")
    d.check("只剩第二張卡共用：已用 $50,000・可用 $50,000・額度 $100,000",
            d.has(ns, "已用 $50,000・可用 $50,000・額度 $100,000", True), [n.text for n in ns if "已用" in n.text])
    d.tap_back()
    to_main()
    open_account("第三張卡")
    ns = d.shot("第三張卡")
    d.check("第三張卡不再共用：沒有額度資訊（它自己沒設額度）", not d.has(ns, "額度 $"), [n.text for n in ns if "額度" in n.text])


def ab_seed(**kw):
    """測試信用卡（額度 100,000、花 30,000）和第二張卡（花 20,000）已經共用額度"""
    s = empty_seed(card2=True, card2_shared=True, **kw)
    s.expense(-1, 30000, S.C_SHOP, acc=S.CARD, note="a")
    s.expense(-1, 20000, S.C_SHOP, acc=S.CARD2, note="b")
    return s


def chip_in_row(ns, label, anchor):
    """和 anchor 同一排的 label（例如對話框裡的帳戶類型按鈕）"""
    a = d.first(ns, anchor, True)
    c = [n for n in ns if n.text == label and a is not None and abs(n.cy - a.cy) < 25]
    return c[0] if c else None


@case(D, "新增信用卡時可以選已經共用的組")
def t_new_card_join_group():
    d.fresh(ab_seed().json())
    acc_tab()
    d.tap_text("新增帳戶", exact=False)
    d.wait_text("新增帳戶", timeout=10)
    d.fill(d.edits()[0], "NewC")
    d.hide_ime()
    ns = d.nodes()
    t = chip_in_row(ns, "信用卡", "電子票證")
    d.check("找得到帳戶類型的「信用卡」", t is not None)
    if t:
        d.tap(t)
        d.time.sleep(0.8)
    scroll_to("和其他信用卡共用額度")
    ns = d.shot("新增信用卡的共用額度選項")
    grp = [n for n in ns if "測試信用卡" in n.text and "第二張卡" in n.text]
    d.check("可以直接選「測試信用卡＋第二張卡」這個共用組", bool(grp), [n.text for n in ns if n.text][:40])
    if grp:
        d.tap(grp[0])
        d.time.sleep(0.8)
        d.tap_text("儲存", exact=True)
        d.time.sleep(1.2)
        open_account("NewC")
        ns = d.shot("新卡的明細")
        d.check("新卡加入後顯示整組共用：已用 $50,000・可用 $50,000・額度 $100,000",
                d.has(ns, "已用 $50,000・可用 $50,000・額度 $100,000", True), [n.text for n in ns if "已用" in n.text])


@case(D, "離開共用之後可以馬上重新選回原本的卡")
def t_leave_then_reselect():
    d.fresh(ab_seed().json())
    # (1) 副卡按「離開共用」，還沒儲存就應該能再選回原本的主卡
    open_account("第二張卡")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    found = scroll_to("離開共用")
    d.check("副卡的編輯畫面有「離開共用」", found)
    d.tap_text("離開共用", exact=True)
    d.time.sleep(0.8)
    scroll_to("可以多選")
    ns = d.shot("按離開共用之後（還沒儲存）")
    d.check("按了離開共用之後，原本的主卡「測試信用卡」馬上可以再選", d.has(ns, "測試信用卡", True), [n.text for n in ns if n.text][:40])
    d.tap_text("測試信用卡", exact=True)
    d.time.sleep(0.8)
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("重新選回測試信用卡並儲存")
    d.check("仍然是兩張共用：已用 $50,000・可用 $50,000・額度 $100,000",
            d.has(ns, "已用 $50,000・可用 $50,000・額度 $100,000", True), [n.text for n in ns if "已用" in n.text])
    # (2) 主卡取消第二張卡、儲存後立刻再編輯，第二張卡要可以再選
    d.tap_back()
    to_main()
    open_account("測試信用卡")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    scroll_to("可以多選")
    d.tap_text("第二張卡", exact=True)
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    scroll_to("可以多選")
    ns = d.shot("取消共用、儲存後再編輯主卡")
    d.check("取消之後馬上再編輯，第二張卡仍然在清單裡可以選", d.has(ns, "第二張卡", True))
    d.tap_text("第二張卡", exact=True)
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("再選回第二張卡")
    d.check("再次共用：已用 $50,000・可用 $50,000・額度 $100,000",
            d.has(ns, "已用 $50,000・可用 $50,000・額度 $100,000", True), [n.text for n in ns if "已用" in n.text])


@case(D, "帳戶分頁最底下的說明不會被記一筆按鈕擋住")
def t_acc_bottom_space():
    d.fresh(S.base(f.today(), extra_accounts=12).json())
    acc_tab()
    for _ in range(8):
        if d.has(d.nodes(), "點帳戶可以看它的明細", False):
            break
        d.swipe(540, 1700, 540, 700, 500)
        d.time.sleep(0.6)
    d.swipe(540, 1700, 540, 700, 500)       # 再多滑一次，確保已經到最底
    d.time.sleep(0.8)
    ns = d.shot("帳戶分頁捲到最底")
    hint = d.first(ns, "點帳戶可以看它的明細", False)
    fab = d.first(ns, "記一筆", True)
    d.check("找得到最底下的說明和記一筆按鈕", hint is not None and fab is not None)
    if hint and fab:
        gap = fab.y1 - hint.y2
        d.check("說明文字在記一筆按鈕上方，至少留 50 像素的空隙（小螢幕、說明折成兩行時才不會被擋住）", gap >= 50, gap)
        d.check("空隙也不能太大（最多 160 像素），不然底下一大塊空白", gap <= 160, gap)


# ───────────────────────── 鍵盤輸入時間：自動回滾輪、報銷收款時間 ─────────────────────────
def open_time_typing():
    """記一筆 → 時間按鈕 → 點一下滾輪變鍵盤輸入"""
    import re
    f.open_add()
    chip = next(n for n in d.nodes() if re.fullmatch(r"\d\d:\d\d", n.text))
    d.tap(chip)
    d.wait_text("選擇時間", timeout=10)
    tap_wheel_to_type()


@case(D, "選時間：鍵盤輸入時收起鍵盤，自動回到滾輪")
def t_time_collapse_keyboard():
    d.fresh(empty_seed().json())
    open_time_typing()
    ns = d.shot("鍵盤輸入")
    d.check("先確認變成鍵盤輸入：有輸入框、螢幕鍵盤有出現", bool(d.edits()) and d.ime_shown(), (len(d.edits()), d.ime_shown()))
    d.hide_ime()
    d.time.sleep(1.5)
    ns = d.shot("收起鍵盤之後")
    d.check("收起鍵盤後自動回到滾輪：輸入框不見了", not d.edits(), [n.text for n in d.edits()])
    d.check("看得到小時的滾輪", len(wheel_hours(ns)) >= 3, [n.text for n in wheel_hours(ns)])
    d.check("對話框還在（沒有被關掉）", d.has(ns, "選擇時間", True) and d.has(ns, "確定", True))
    d.check("提示文字回到「點一下數字可以直接輸入」", d.has(ns, "點一下數字可以直接輸入"))


@case(D, "選時間：鍵盤輸入時點旁邊，回到滾輪並保留已輸入的時間")
def t_time_tap_outside():
    d.fresh(empty_seed().json())
    open_time_typing()
    type_time("09", "30")
    ns = d.shot("輸入 09:30")
    hint = d.first(ns, "收起鍵盤或點旁邊空白處", False)
    d.check("鍵盤輸入時有提示「收起鍵盤或點旁邊空白處，回到滾輪」", hint is not None, [n.text for n in ns if n.text][:20])
    if hint:
        d.tap(hint)
        d.time.sleep(1.5)
    ns = d.shot("點旁邊之後")
    d.check("回到滾輪：輸入框不見了、螢幕鍵盤收起來", not d.edits() and not d.ime_shown(), (len(d.edits()), d.ime_shown()))
    d.check("滾輪正中間是剛輸入的 09:30", [n.text for n in wheel_hours(ns)][2:3] == ["09"] and [n.text for n in wheel_minutes(ns)][2:3] == ["30"],
            ([n.text for n in wheel_hours(ns)], [n.text for n in wheel_minutes(ns)]))
    d.tap_text("確定", exact=True)
    d.time.sleep(1)
    d.check("按確定後時間按鈕是 09:30", d.has(d.nodes(), "09:30", True))


def set_time_in_dialog(hh, mm):
    d.wait_text("選擇時間", timeout=10)
    tap_wheel_to_type()
    d.shot("點滾輪之後")
    type_time(hh, mm)
    d.shot(f"輸入 {hh}:{mm} 之後")
    d.hide_ime()
    d.time.sleep(1.2)
    d.shot("收起鍵盤之後")
    d.tap_text("確定", exact=True)
    d.time.sleep(1)


@case(D, "報銷收款可以設定收到的時間")
def t_reimb_receive_time():
    import re
    d.fresh(reimb_seed2())
    f.me_page("報銷／欠款")
    d.wait_text("別人欠我", timeout=15)
    f.to_receive("Hua")
    ns = d.shot("收款頁")
    chip = next((n for n in ns if re.fullmatch(r"\d\d:\d\d", n.text)), None)
    d.check("日期旁邊有時間按鈕，預設是現在的時間", chip is not None, [n.text for n in ns if ":" in n.text][:5])
    if chip:
        d.tap(chip)
        set_time_in_dialog("09", "30")
    ns = d.shot("設定時間後")
    d.check("時間按鈕變成 09:30", d.has(ns, "09:30", True))
    d.tap_text("確認收款", exact=False)
    d.time.sleep(1.5)
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    ns = d.shot("已收款分頁")
    d.check("「Hua 還我」那一列顯示收到的時間 09:30", d.has(ns, "Hua 還我", True) and any(n.text.endswith("・09:30") for n in ns), [n.text for n in ns if n.text][:20])
    f.rec_to_person("Hua")
    ns = d.shot("Hua 的收款紀錄")
    d.check("Hua 的紀錄顯示 09:30、+$800", any(n.text.endswith("・09:30") for n in ns) and d.has(ns, "+$800", True), [n.text for n in ns if n.text][:20])


@case(D, "修改收款紀錄可以改時間；舊的收款顯示未設定時間")
def t_reimb_edit_pay_time():
    import re
    d.fresh(reimb_seed2())
    f.me_page("報銷／欠款")
    d.wait_text("別人欠我", timeout=15)
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    f.rec_to_person("Lin")
    ns = d.shot("Lin 的明細")
    d.check("舊的收款 +$200 沒有時間", d.has(ns, "+$200", True) and not any(re.search(r"・\d\d:\d\d$", n.text) for n in ns), [n.text for n in ns if n.text][:20])
    f.rec_bill()
    d.tap_text("修改這筆收款", exact=True)
    d.wait_text("修改收款", timeout=8)
    ns = d.shot("修改收款")
    d.check("時間按鈕顯示「未設定時間」", d.has(ns, "未設定時間", True))
    d.tap(d.first(ns, "未設定時間", True))
    set_time_in_dialog("08", "15")
    ns = d.shot("設定時間之後")
    d.check("時間按鈕變成 08:15", d.has(ns, "08:15", True))
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("儲存後")
    d.check("收款紀錄顯示 08:15、+$200", any(n.text.endswith("・08:15") for n in ns) and d.has(ns, "+$200", True), [n.text for n in ns if n.text][:20])


def reimb_seed2():
    s = S.with_reimb(f.today())
    return s.json()


# ───────────────────────── 外幣 ─────────────────────────
def usd_seed(**kw):
    return empty_seed(usd=True, **kw).json()


@case(D, "外幣：帳戶分頁顯示外幣餘額與約當台幣，總資產用匯率換算")
def t_fx_accounts_tab():
    d.fresh(usd_seed())
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("有「外幣」類型分組", d.has(ns, "外幣", True))
    d.check("美元帳戶餘額是外幣格式 US$987.50（1,000.00 − 12.50）", d.has(ns, "US$987.50", True), [n.text for n in ns if "US$" in n.text])
    d.check("美元帳戶下面有約當台幣「約 NT$31,106」（987.5 × 31.5，匯率取最近一次買賣）", d.has(ns, "約 NT$31,106", True), [n.text for n in ns if "約" in n.text])
    # 總資產 = 現金 1,000 + 測試銀行 50,000 − 31,500 + 約當 31,106
    d.check("總資產把外幣換成台幣後加總：NT$50,606", d.has(ns, "NT$50,606", True), [n.text for n in ns if n.text.startswith("$")][:8])


@case(D, "外幣：帳戶明細顯示外幣金額、匯率與平均成本")
def t_fx_account_detail():
    d.fresh(usd_seed())
    open_account("美元帳戶")
    ns = d.shot("美元帳戶明細")
    d.check("標題餘額 US$987.50", d.has(ns, "US$987.50", True))
    d.check("約當 NT$31,106", d.has(ns, "約當 NT$31,106", True), [n.text for n in ns if "約當" in n.text])
    d.check("目前匯率 31.5（最近一次買賣）", d.has(ns, "目前匯率 31.5（最近一次買賣）", True), [n.text for n in ns if "匯率" in n.text])
    d.check("平均買進成本 31.5", d.has(ns, "平均買進成本 31.5", False), [n.text for n in ns if "成本" in n.text])
    d.check("買進那一筆：+US$1,000.00，備註 NT$31,500 @ 31.5", d.has(ns, "+US$1,000.00", True) and any("NT$31,500 @ 31.5" in n.text for n in ns),
            [n.text for n in ns if "US$" in n.text or "@" in n.text])
    d.check("消費那一筆：-US$12.50，備註約 NT$394", d.has(ns, "-US$12.50", True) and any("約 NT$394" in n.text for n in ns))
    d.check("每一筆下面的餘額也是外幣：餘額 US$1,000.00、餘額 US$987.50", d.has(ns, "餘額 US$1,000.00", True) and d.has(ns, "餘額 US$987.50", True),
            [n.text for n in ns if n.text.startswith("餘額")])


@case(D, "外幣：設定匯率後約當台幣和總資產跟著變")
def t_fx_set_rate():
    d.fresh(usd_seed())
    open_account("美元帳戶")
    d.tap_text("設定匯率", exact=True)
    d.wait_text("設定 USD 匯率", timeout=10)
    d.shot("設定匯率對話框")
    d.fill(d.edits()[0], "33")
    d.hide_ime()
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("設定匯率後")
    d.check("約當變成 NT$32,588（987.5 × 33）", d.has(ns, "約當 NT$32,588", True), [n.text for n in ns if "約當" in n.text])
    d.check("匯率顯示 33（手動設定）", d.has(ns, "目前匯率 33（手動設定）", True), [n.text for n in ns if "匯率" in n.text])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("帳戶分頁約當也更新：約 NT$32,588", d.has(ns, "約 NT$32,588", True))
    d.check("總資產跟著變：1,000 + 18,500 + 32,588 = NT$52,088", d.has(ns, "NT$52,088", True), [n.text for n in ns if n.text.startswith("$")][:8])


@case(D, "外幣：新增日圓帳戶（初始金額、沒有匯率的提醒）")
def t_fx_new_account():
    d.fresh(empty_seed().json())
    acc_tab()
    d.tap_text("新增帳戶", exact=False)
    d.wait_text("新增帳戶", timeout=10)
    d.fill(d.edits()[0], "JPWallet")      # adb 打不了中文，名稱用英文
    d.hide_ime()
    # 類型那一排要往左滑才看得到「外幣」
    for _ in range(4):
        ns = d.nodes()
        if d.has(ns, "外幣", True):
            break
        a = next((x for x in (d.first(ns, t, True) for t in ("電子票證", "電子支付", "貸款", "信用卡", "銀行")) if x), None)
        if a:
            d.swipe(820, a.cy, 260, a.cy, 600)       # 在對話框裡面滑（對話框左右各約 100px 的邊）
        d.time.sleep(0.8)
    d.tap_text("外幣", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("選了外幣")
    d.check("選了外幣類型後出現幣別選擇鈕（預設 USD 美元），點開是清單", d.has(ns, "USD 美元", True) or scroll_to("USD 美元"), [n.text for n in ns if n.text][:30])
    f.pick_from_list("JPY", via="USD 美元")
    d.time.sleep(0.6)
    scroll_to("初始金額")
    ed = [n for n in d.edits()]
    d.fill(ed[-1], "10000")
    d.hide_ime()
    ns = d.shot("填了初始金額")
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("新增後的帳戶分頁")
    d.check("帳戶分頁有 ¥10,000", d.has(ns, "¥10,000", True), [n.text for n in ns if "¥" in n.text])
    d.check("還沒有匯率：帳戶下面提示「還沒有匯率」", d.has(ns, "還沒有匯率", True))
    d.check("總資產提醒 JPWallet 還沒有匯率、沒有算進去", any("JPWallet還沒有匯率" in n.text for n in ns), [n.text for n in ns if "匯率" in n.text])


@case(D, "外幣：更新外幣帳戶餘額，補記外幣差額")
def t_fx_adjust_balance():
    d.fresh(usd_seed())
    open_account("美元帳戶")
    d.tap_text("更新餘額", exact=True)
    d.wait_text("實際的餘額", timeout=10)
    kp("1000.5")
    ns = d.shot("輸入實際餘額")
    d.check("對話框顯示目前記錄的餘額 US$987.50", d.has(ns, "目前記錄的餘額：US$987.50", True), [n.text for n in ns if "餘額" in n.text])
    d.check("提示會補記 +US$13.00，不算收入", d.has(ns, "會補記 +US$13.00，不算收入", True), [n.text for n in ns if "補記" in n.text])
    d.tap_text("更新", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("更新之後")
    d.check("餘額變成 US$1,000.50", d.has(ns, "US$1,000.50", True))
    d.check("多一筆餘額調整 +US$13.00", d.has(ns, "+US$13.00", True), [n.text for n in ns if "US$" in n.text])


def save_to_detail():
    """從帳戶明細進入記一筆，按完成後會回到帳戶明細（不是主畫面）"""
    ns = d.nodes()
    c = [n for n in ns if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.wait_text("更新餘額", timeout=15)
    d.time.sleep(1)


def edit_with_text(txt):
    """記一筆畫面裡目前文字是 txt 的輸入框"""
    for n in d.edits():
        if n.text == txt:
            return n
    return None


@case(D, "買進外幣：付出台幣，收到的外幣依匯率帶入，可以改成實際拿到的金額")
def t_fx_buy():
    d.fresh(usd_seed())
    open_account("美元帳戶")
    d.tap_text("買進 USD", exact=True)
    d.wait_text("備註（選填）", timeout=15)
    ns = d.shot("買進外幣（還沒輸入）")
    d.check("轉帳畫面出現「收到的外幣（USD）」輸入框", d.has(ns, "收到的外幣（USD）", False), [n.text for n in ns if n.text][:25])
    f.keypad("3000")
    d.time.sleep(1)
    ns = d.shot("付出 3,000 之後")
    d.check("依匯率 31.5 自動帶入收到的外幣 95.24（3000 ÷ 31.5）", edit_with_text("95.24") is not None, [n.text for n in d.edits()])
    d.check("金額下面顯示付出 NT$3,000、收到 US$95.24", any("付出 NT$3,000" in n.text and "收到 US$95.24" in n.text for n in ns), [n.text for n in ns if "付出" in n.text])
    # 銀行實際只給 95.00：手動改
    d.fill(edit_with_text("95.24"), "95")
    d.hide_ime()
    ns = d.shot("改成實際拿到的 95")
    d.check("收到 US$95.00，成交匯率 3000 ÷ 95 = 31.5789", any("收到 US$95.00" in n.text and "31.5789" in n.text for n in ns), [n.text for n in ns if "收到" in n.text])
    save_to_detail()
    ns = d.shot("買進之後的美元帳戶")
    d.check("美元帳戶餘額 US$1,082.50（987.50 + 95.00）", d.has(ns, "US$1,082.50", True), [n.text for n in ns if "US$" in n.text])
    d.check("明細多一筆 +US$95.00，備註 NT$3,000 @ 31.5789", d.has(ns, "+US$95.00", True) and any("NT$3,000 @ 31.5789" in n.text for n in ns),
            [n.text for n in ns if "@" in n.text])


@case(D, "賣出外幣：賣出的外幣依匯率換算收到的台幣")
def t_fx_sell():
    d.fresh(usd_seed())
    open_account("美元帳戶")
    d.tap_text("賣出 USD", exact=True)
    d.wait_text("備註（選填）", timeout=15)
    ns = d.shot("賣出外幣（還沒輸入）")
    d.check("出現「收到的台幣」輸入框", d.has(ns, "收到的台幣", False), [n.text for n in ns if n.text][:25])
    d.check("計算機有小數點鍵（外幣可以輸入小數）", d.has(ns, ".", True))
    f.keypad("100")
    d.time.sleep(1)
    ns = d.shot("賣出 100 之後")
    d.check("依匯率 31.5 自動帶入收到的台幣 3150", edit_with_text("3,150") is not None, [n.text for n in d.edits()])
    d.check("金額下面顯示賣出 US$100.00、收到 NT$3,150", any("賣出 US$100.00" in n.text and "收到 NT$3,150" in n.text for n in ns), [n.text for n in ns if "賣出" in n.text])
    save_to_detail()
    ns = d.shot("賣出之後的美元帳戶")
    d.check("美元帳戶餘額 US$887.50（987.50 − 100.00）", d.has(ns, "US$887.50", True), [n.text for n in ns if "US$" in n.text])
    d.check("明細多一筆 -US$100.00，備註 NT$3,150 @ 31.5", d.has(ns, "-US$100.00", True) and any("NT$3,150 @ 31.5" in n.text for n in ns), [n.text for n in ns if "@" in n.text])
    # 賣出收到的台幣進了現金：1,000 + 3,150
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金增加 3,150：NT$4,150", d.has(ns, "NT$4,150", True), [n.text for n in ns if n.text.startswith("$")][:8])


@case(D, "外幣帳戶消費：輸入外幣金額（可以有小數），自動換算成台幣統計")
def t_fx_spend():
    d.fresh(usd_seed())
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    d.tap_text("美元帳戶", exact=True)
    d.time.sleep(1)
    ns = d.shot("選了美元帳戶")
    d.check("計算機出現小數點鍵，金額前面是 US$", d.has(ns, ".", True) and d.has(ns, "US$0", True), [n.text for n in ns if "US$" in n.text])
    d.check("不顯示手續費、報銷、分期（外幣帳戶消費用不到）", not d.has(ns, "手續費", False) and not d.has(ns, "報銷", True) and not d.has(ns, "分期", True))
    f.keypad("20.5")
    d.time.sleep(1)
    ns = d.shot("輸入 20.5")
    d.check("金額顯示 US$20.5", d.has(ns, "US$20.5", True), [n.text for n in ns if "US$" in n.text])
    d.check("下面換算成台幣：≈ NT$646（20.5 × 31.5 = 645.75）", any("≈ NT$646" in n.text and "匯率 31.5" in n.text for n in ns), [n.text for n in ns if "≈" in n.text])
    f.save_edit()
    ns = d.shot("記好之後的明細")
    d.check("主頁明細這一筆金額是約當台幣 -NT$646，備註 US$20.50", d.has(ns, "-NT$646", False) and any("US$20.50" in n.text for n in ns), [n.text for n in ns if "US$" in n.text or "646" in n.text])
    open_account("美元帳戶")
    ns = d.shot("美元帳戶明細")
    d.check("美元帳戶餘額 US$967.00（987.50 − 20.50）", d.has(ns, "US$967.00", True), [n.text for n in ns if "US$" in n.text])
    d.check("明細這一筆 -US$20.50、備註約 NT$646", d.has(ns, "-US$20.50", True) and any("約 NT$646" in n.text for n in ns))


@case(D, "編輯既有的外幣記錄：外幣金額和匯率都放得回去，不改直接存也不會變")
def t_fx_edit_existing():
    d.fresh(usd_seed())
    open_account("美元帳戶")
    # 先編輯買進那一筆（台幣 31,500 → US$1,000.00）
    d.tap(d.wait(lambda n: n.text == "+US$1,000.00", 10, "買進那一筆"))
    f.edit_open()
    ns = d.shot("編輯買進那一筆")
    d.check("付出金額 NT$31,500 放回計算機", d.has(ns, "NT$31,500", True), [n.text for n in ns if n.text.startswith("$")][:6])
    d.check("收到的外幣放回輸入框 1000", edit_with_text("1,000") is not None, [n.text for n in d.edits()])
    save_to_detail()
    ns = d.shot("原封不動存回去")
    d.check("美元帳戶餘額還是 US$987.50", d.has(ns, "US$987.50", True), [n.text for n in ns if "US$" in n.text])
    # 再編輯外幣消費那一筆
    d.tap(d.wait(lambda n: n.text == "-US$12.50", 10, "消費那一筆"))
    f.edit_open()
    ns = d.shot("編輯外幣消費")
    d.check("金額放回 US$12.5，換算 ≈ NT$394", d.has(ns, "US$12.5", True) and any("≈ NT$394" in n.text for n in ns), [n.text for n in ns if "US$" in n.text or "≈" in n.text])
    save_to_detail()
    ns = d.shot("消費原封不動存回去")
    d.check("美元帳戶餘額還是 US$987.50，這一筆仍是約 NT$394", d.has(ns, "US$987.50", True) and any("約 NT$394" in n.text for n in ns))


@case(D, "外幣：上網更新匯率要先同意，不同意就不連網")
def t_fx_online_rate_consent():
    d.fresh(usd_seed())
    open_account("美元帳戶")
    d.tap_text("上網更新", exact=True)
    d.wait_text("上網更新匯率？", timeout=10)
    ns = d.shot("同意視窗")
    d.check("說明只傳幣別代碼、不傳記帳資料", any("不會傳送任何記帳資料" in n.text for n in ns), [n.text for n in ns if "傳" in n.text])
    d.tap_text("不要", exact=True)
    d.time.sleep(1)
    ns = d.shot("按不要之後")
    d.check("視窗關掉，匯率沒變（31.5，最近一次買賣）", not d.has(ns, "上網更新匯率？") and d.has(ns, "目前匯率 31.5（最近一次買賣）", True))
    d.tap_text("設定匯率", exact=True)
    d.wait_text("設定 USD 匯率", timeout=10)
    ns = d.shot("設定匯率對話框")
    d.check("設定匯率裡有「允許上網更新匯率與股價」開關（預設關閉，可以隨時關）", d.has(ns, "允許上網更新匯率與股價", True))


@case(D, "外幣消費可以標待報銷：報銷金額用換算的台幣，收款存進台幣帳戶")
def t_fx_spend_reimb():
    d.fresh(usd_seed())
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    d.tap_text("美元帳戶", exact=True)
    d.time.sleep(1)
    f.keypad("20.5")
    f.chip_scroll("報銷", "新增標籤")
    d.wait_text("這筆的報銷／欠款", timeout=10)
    ns = d.shot("外幣消費的報銷頁")
    d.check("報銷頁顯示實付是換算的台幣 NT$646", d.has(ns, "NT$646", True), [n.text for n in ns if n.text.startswith("$")])
    ed = d.edits()
    d.fill(ed[0], "Amy")
    d.hide_ime()
    done = [n for n in d.nodes() if n.text == "完成"]
    d.tap(min(done, key=lambda n: n.cy))
    d.time.sleep(1)
    ns = d.shot("回到記一筆")
    d.check("報銷鈕變成「待報銷」", any(n.text.startswith("待報銷") for n in ns), [n.text for n in ns if "報銷" in n.text])
    f.save_edit()
    ns = d.shot("記好之後的明細")
    d.check("明細這一筆有「待報銷」標籤", any(n.text.startswith("待報銷") and "筆" not in n.text for n in ns), [n.text for n in ns if "報銷" in n.text])
    f.me_page("報銷／欠款")
    d.wait_text("別人欠我", timeout=15)
    ns = d.shot("報銷總覽")
    d.check("還沒收到的報銷款 NT$646，對象 Amy", d.has(ns, "NT$646", True) and d.has(ns, "Amy", True), [n.text for n in ns if n.text.startswith("$") or n.text == "Amy"])
    f.to_receive("Amy")
    ns = d.shot("收款頁")
    d.check("預設收款金額是還欠的 NT$646", "646" in [n.text for n in d.edits()], [n.text for n in d.edits()])
    d.check("預設收台幣（沒有「可以用 USD 收」的外幣提示），外幣帳戶要自己選", not any("可以用 USD 收的" in n.text for n in ns), [n.text for n in ns if "USD" in n.text])
    d.tap_text("確認收款", exact=False)
    d.time.sleep(1.5)
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    ns = d.shot("已收款分頁")
    d.check("已收款出現 +NT$646", d.has(ns, "+NT$646", True))


def fx_claim():
    """用美元帳戶花 US$20.5（約當 NT$646），標待報銷給 Amy，存好後停在主畫面"""
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    d.tap_text("美元帳戶", exact=True)
    d.time.sleep(1)
    f.keypad("20.5")
    f.chip_scroll("報銷", "新增標籤")
    d.wait_text("這筆的報銷／欠款", timeout=10)
    d.fill(d.edits()[0], "Amy")
    d.hide_ime()
    done = [n for n in d.nodes() if n.text == "完成"]
    d.tap(min(done, key=lambda n: n.cy))
    d.time.sleep(1)
    f.save_edit()


def open_fx_receive():
    f.me_page("報銷／欠款")
    d.wait_text("別人欠我", timeout=15)
    f.to_receive("Amy")


@case(D, "外幣報銷：對方還外幣，存進外幣帳戶，用消費當時的匯率沖銷")
def t_fx_reimb_receive_foreign():
    d.fresh(usd_seed())
    fx_claim()
    open_fx_receive()
    ns = d.shot("收款頁（還沒選外幣帳戶）")
    d.check("有提示可以選外幣帳戶收", any("對方還外幣的話" in n.text for n in ns), [n.text for n in ns if "外幣" in n.text])
    f.pick_from_list("美元帳戶", anchor="存進哪個帳戶")
    d.time.sleep(1)
    ns = d.shot("選了美元帳戶")
    d.check("顯示其中可以用 USD 收的 US$20.50", any("可以用 USD 收的：US$20.50" in n.text for n in ns), [n.text for n in ns if "USD" in n.text])
    d.check("預設收款金額是 20.5（外幣）", "20.5" in [n.text for n in d.edits()], [n.text for n in d.edits()])
    d.check("確認收款按鈕顯示 US$20.50", any(n.text.startswith("確認收款") and "US$20.50" in n.text for n in ns), [n.text for n in ns if n.text.startswith("確認收款")])
    d.check("提示這次沖掉 NT$646", any("沖掉 NT$646" in n.text for n in ns), [n.text for n in ns if "沖掉" in n.text])
    d.tap_text("確認收款", exact=False)
    d.time.sleep(1.5)
    ns = d.shot("收款後的報銷總覽")
    d.check("收齊了：Amy 不在待收清單", not d.has(ns, "Amy", True))
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    ns = d.shot("已收款分頁")
    d.check("已收款 +NT$646，存入美元帳戶（US$20.50）", d.has(ns, "+NT$646", True) and any("美元帳戶（US$20.50）" in n.text for n in ns), [n.text for n in ns if "帳戶" in n.text])
    open_account("美元帳戶")
    ns = d.shot("美元帳戶明細")
    d.check("美元帳戶餘額 US$987.50（987.50 − 20.50 + 20.50）", d.has(ns, "US$987.50", True), [n.text for n in ns if "US$" in n.text])
    d.check("明細有「收款・Amy」+US$20.50", d.has(ns, "收款・Amy", True) and d.has(ns, "+US$20.50", True), [n.text for n in ns if "報銷" in n.text or "US$" in n.text])


@case(D, "外幣報銷：只收一部分外幣，剩下的台幣照那筆消費的匯率算")
def t_fx_reimb_partial_foreign():
    d.fresh(usd_seed())
    fx_claim()
    open_fx_receive()
    f.pick_from_list("美元帳戶", anchor="存進哪個帳戶")
    d.time.sleep(1)
    d.fill(d.edits()[0], "10")
    d.hide_ime()
    ns = d.shot("輸入 10")
    d.check("顯示還差 US$10.50，要繼續追嗎", any("還差 US$10.50" in n.text for n in ns), [n.text for n in ns if "還差" in n.text])
    d.tap_text("確認收款", exact=False)
    d.wait_text("還有沒收到的款項", timeout=10)
    d.tap_text("繼續追", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("收款後的報銷總覽")
    d.check("還欠 NT$331（646 − 10×646÷20.5≈315）", d.has(ns, "NT$331", True), [n.text for n in ns if n.text.startswith("$")])
    open_account("美元帳戶")
    ns = d.shot("美元帳戶明細")
    d.check("美元帳戶餘額 US$977.00（987.50 − 20.50 + 10.00）", d.has(ns, "US$977.00", True), [n.text for n in ns if "US$" in n.text])


@case(D, "小螢幕買進外幣：「收到的外幣」欄位完整顯示，不會被下面的按鈕列蓋住")
def t_fx_buy_small_screen():
    d.small_screen(True)       # 720x1280、280dpi，高度和使用者的手機差不多（約 730dp）
    try:
        d.fresh(usd_seed())
        open_account("美元帳戶")
        d.tap_text("買進 USD", exact=True)
        d.wait_text("備註（選填）", timeout=15)
        d.time.sleep(1)
        ns = d.shot("小螢幕：買進外幣")
        label = d.first(ns, "收到的外幣", False)
        hint = d.first(ns, "還沒有匯率", False) or d.first(ns, "目前匯率", False) or d.first(ns, "匯率", False)    # 在金額卡片那一行
        chip = d.first(ns, "今天", False)
        d.check("看得到「收到的外幣（USD）」欄位和日期按鈕列", label is not None and chip is not None, [n.text for n in ns if n.text][:20])
        if label and chip:
            d.check("欄位的標題在日期按鈕列上方，沒有被蓋住", label.y2 <= chip.y1, (label.y1, label.y2, chip.y1))
        if hint and chip:
            d.check("匯率說明（金額卡片那一行）也看得到", hint.y2 > 0, (hint.y1, hint.y2, chip.y1))
        else:
            d.check("找得到匯率說明", False, [n.text for n in ns if n.text][:20])
    finally:
        d.small_screen(False)


@case(D, "外幣報銷：同一個人一次收外幣和台幣（外幣先沖同幣別的帳，台幣補剩下的）")
def t_fx_reimb_mixed_receipt():
    d.fresh(usd_seed())
    fx_claim()
    open_fx_receive()
    d.tap_text("＋ 再加一種幣別", exact=False)
    d.time.sleep(1)
    ns = d.shot("加了第二種幣別")
    d.check("出現「第 1 種」「第 2 種」兩張收款卡", d.has(ns, "第 1 種", False) and d.has(ns, "第 2 種", False), [n.text for n in ns if "種" in n.text])
    ed = d.edits()
    d.check("兩個金額框（台幣、美元）", len(ed) >= 2, [n.text for n in ed])
    d.fill(ed[0], "331")
    d.hide_ime()
    d.fill(d.edits()[1], "10")
    d.hide_ime()
    d.scroll_down()
    d.time.sleep(0.6)
    ns = d.shot("台幣 331 ＋ 美元 10")
    d.check("這筆帳顯示 US$10.00＋NT$331，沖掉 NT$646", any("US$10.00＋NT$331" in n.text and "沖掉 NT$646" in n.text for n in ns), [n.text for n in ns if "沖掉" in n.text])
    d.check("按鈕顯示 確認收款 NT$331＋US$10.00", any(n.text.startswith("確認收款") and "NT$331" in n.text and "US$10.00" in n.text for n in ns), [n.text for n in ns if n.text.startswith("確認收款")])
    d.check("剛好收齊：沒有「要繼續追嗎」", not d.has(ns, "要繼續追嗎", False))
    d.tap_text("確認收款", exact=False)
    d.time.sleep(1.5)
    ns = d.shot("收款後的報銷總覽")
    d.check("收齊了：Amy 不在待收清單", not d.has(ns, "Amy", True))
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    ns = d.shot("已收款分頁")
    d.check("已收款有兩筆：+NT$315（外幣）和 +NT$331（台幣）", d.has(ns, "+NT$315", True) and d.has(ns, "+NT$331", True), [n.text for n in ns if n.text.startswith("+")])
    d.check("外幣那筆存入美元帳戶（US$10.00）", any("美元帳戶（US$10.00）" in n.text for n in ns), [n.text for n in ns if "帳戶" in n.text])
    open_account("美元帳戶")
    ns = d.shot("美元帳戶明細")
    d.check("美元帳戶餘額 US$977.00（987.50 − 20.50 + 10.00）", d.has(ns, "US$977.00", True), [n.text for n in ns if "US$" in n.text])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金增加 331：NT$1,331", d.has(ns, "NT$1,331", True), [n.text for n in ns if n.text.startswith("$")][:8])


@case(D, "外幣報銷：外幣消費分給多人，直接用外幣輸入每個人的金額")
def t_fx_reimb_split_in_foreign():
    d.fresh(usd_seed())
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    d.tap_text("美元帳戶", exact=True)
    d.time.sleep(1)
    f.keypad("20.5")
    f.chip_scroll("報銷", "新增標籤")
    d.wait_text("這筆的報銷／欠款", timeout=10)
    d.time.sleep(0.8)
    ns = d.shot("報銷頁（外幣）")
    d.check("實付旁邊有外幣金額 US$20.50", d.has(ns, "US$20.50", False), [n.text for n in ns if "US$" in n.text])
    # 沒有開關了：只有一個人時，填了名字金額就預設填滿（外幣 20.5）
    d.fill(d.edits()[0], "Amy")
    d.hide_ime()
    d.check("填了名字後，第一列金額預設是外幣 20.5", "20.5" in [n.text for n in d.edits()], [n.text for n in d.edits()])
    ed = d.edits()
    d.fill(ed[0], "Amy")
    d.hide_ime()
    d.fill(d.edits()[1], "12")
    d.hide_ime()
    d.tap_text("＋ 加一個人", exact=False)
    d.time.sleep(0.8)
    ed = d.edits()
    d.fill(ed[2], "Bob")
    d.hide_ime()
    d.fill(d.edits()[3], "8.5")
    d.hide_ime()
    ns = d.shot("Amy US$12、Bob US$8.5")
    d.check("每個人旁邊顯示約當台幣：≈ NT$378、≈ NT$268", d.has(ns, "≈ NT$378", True) and d.has(ns, "≈ NT$268", True), [n.text for n in ns if "≈" in n.text])
    d.check("合計可報銷 NT$646，自己負擔 NT$0", d.has(ns, "NT$646", True) and d.has(ns, "US$20.50", False))
    done = [n for n in d.nodes() if n.text == "完成"]
    d.tap(min(done, key=lambda n: n.cy))
    d.time.sleep(1)
    f.save_edit()
    f.me_page("報銷／欠款")
    d.wait_text("別人欠我", timeout=15)
    ns = d.shot("報銷總覽")
    d.check("依對象：Amy NT$378、Bob NT$268", d.has(ns, "Amy", True) and d.has(ns, "Bob", True) and d.has(ns, "NT$378", True) and d.has(ns, "NT$268", True), [n.text for n in ns if n.text.startswith("$") or n.text in ("Amy", "Bob")])


@case(D, "美股單價用美金記：持股顯示美金單價，市值與成本用台幣（複委託：台幣帳戶付款）")
def t_us_stock_in_usd():
    d.fresh(empty_seed(invest=True, usd=True).json())
    open_account("測試證券")
    d.tap_text("買進", exact=True)
    d.wait_text("買進", timeout=10)
    d.time.sleep(1)
    d.tap_text("美股", exact=True)
    d.time.sleep(1)
    ns = d.shot("選了美股")
    d.check("單價欄標示美金：單價（USD）", d.has(ns, "單價（USD）", False), [n.text for n in ns if "單價" in n.text])
    d.check("有匯率欄，預設是目前匯率 31.5", d.has(ns, "匯率（1 USD = 幾元台幣）", False) and "31.5" in [n.text for n in d.edits()], [n.text for n in d.edits()])
    fill_dialog(["VOO", None, "10", "500"])
    ns = d.shot("VOO 10 股 @ US$500")
    d.check("預覽：金額 US$5,000.00（約 NT$157,500）", d.has(ns, "金額 US$5,000.00（約 NT$157,500）"), [n.text for n in ns if "金額" in n.text])
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("買進之後")
    d.check("持股列：10 股・均價 US$500.00・現價 US$500.00（每股用美金）", any("10 股" in n.text and "均價 US$500.00" in n.text and "現價 US$500.00" in n.text for n in ns), [n.text for n in ns if "均價" in n.text])
    d.check("持股市值 NT$157,500（台幣）", d.has(ns, "NT$157,500", True), [n.text for n in ns if n.text.startswith("$")][:8])
    d.check("說明單價是 USD、市值成本用台幣", any("單價是 USD" in n.text for n in ns))
    d.check("買賣記錄顯示 @ US$500.00・匯率 31.5", any("@ US$500.00" in n.text for n in ns) and any("匯率 31.5" in n.text for n in ns), [n.text for n in ns if "@" in n.text])


@case(D, "用美金帳戶買美股：美金餘額扣掉（含手續費），台幣成本照匯率換算")
def t_us_stock_paid_in_usd():
    d.fresh(empty_seed(invest=True, usd=True).json())
    open_account("測試證券")
    d.tap_text("買進", exact=True)
    d.wait_text("買進", timeout=10)
    d.time.sleep(1)
    d.tap_text("美股", exact=True)
    d.time.sleep(1)
    f.pick_from_list("美元帳戶", anchor="從哪個帳戶付款")
    d.time.sleep(1)
    ns = d.shot("選了美元帳戶付款")
    d.check("匯率預設是美元帳戶的平均買進成本 31.5", "31.5" in [n.text for n in d.edits()], [n.text for n in d.edits()])
    fill_dialog(["VOO", None, "2", "100", None, "1.5"])
    ns = d.shot("2 股 @ US$100、手續費 US$1.5")
    d.check("預覽：金額 US$200.00（約 NT$6,300）＋手續費 NT$47", d.has(ns, "金額 US$200.00（約 NT$6,300）＋手續費 NT$47"), [n.text for n in ns if "金額" in n.text])
    d.check("說明會從美元帳戶扣掉美金（含手續費）", any("會從「美元帳戶」扣掉美金" in n.text for n in ns), [n.text for n in ns if "會從" in n.text])
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("買進之後")
    d.check("持股成本 NT$6,347（2×100×31.5 + 手續費 47）", d.has(ns, "NT$6,347", True), [n.text for n in ns if n.text.startswith("$")][:8])
    d.check("均價 US$100.00", any("均價 US$100.00" in n.text for n in ns), [n.text for n in ns if "均價" in n.text])
    open_account("美元帳戶")
    ns = d.shot("美元帳戶明細")
    d.check("美元帳戶餘額 US$786.00（987.50 − 201.50）", d.has(ns, "US$786.00", True), [n.text for n in ns if "US$" in n.text])
    d.check("明細有 -US$201.50", d.has(ns, "-US$201.50", True))


@case(D, "新增帳戶沒填名稱：亮紅框與提示，填了才存", visual=True)
def t_need_account_name():
    d.fresh(empty_seed().json())
    acc_tab()
    d.tap_text("＋ 新增帳戶", exact=True)
    d.wait_text("新增帳戶", timeout=10)
    d.time.sleep(0.8)
    d.tap_text("儲存", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("沒填名稱按儲存（名稱欄要亮紅框、下方有提示）")
    d.check("名稱欄下方提示「請輸入帳戶名稱」，對話框還在", d.has(ns, "請輸入帳戶名稱") and d.has(ns, "新增帳戶"), [n.text for n in ns if n.text][:20])
    d.fill(d.edits()[0], "Zed")
    d.hide_ime()
    ns = d.shot("填了名稱")
    d.check("填了名稱，提示消失", not d.has(ns, "請輸入帳戶名稱"))
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("儲存之後")
    d.check("新帳戶「Zed」出現在帳戶清單", d.has(ns, "Zed", True), [n.text for n in ns if n.text][:30])


@case(D, "買進沒填：由上到下一次只提示一項（代號、股數、單價）", visual=True)
def t_need_trade_fields():
    d.fresh(empty_seed(invest=True).json())
    open_account("測試證券")
    d.tap_text("買進", exact=True)
    d.wait_text("買進", timeout=10)
    d.time.sleep(1)
    d.tap_text("記錄", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("全空按記錄（只提示代號）")
    d.check("只提示「請輸入代號」，股數、單價的提示還沒出現", d.has(ns, "請輸入代號") and not d.has(ns, "請輸入股數") and not d.has(ns, "請輸入單價"), [n.text for n in ns if "請輸入" in n.text])
    fill_dialog(["0051"])
    ns = d.shot("填了代號")
    d.check("代號的提示消失，換成「請輸入股數」", not d.has(ns, "請輸入代號") and d.has(ns, "請輸入股數") and not d.has(ns, "請輸入單價"), [n.text for n in ns if "請輸入" in n.text])
    fill_dialog([None, None, "10"])
    ns = d.shot("填了股數")
    d.check("換成「請輸入單價」", not d.has(ns, "請輸入股數") and d.has(ns, "請輸入單價"), [n.text for n in ns if "請輸入" in n.text])
    d.tap_text("記錄", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("單價沒填再按記錄")
    d.check("對話框還在（沒有記錄）", d.has(ns, "請輸入單價") and d.has(ns, "買進"))
    fill_dialog([None, None, None, "50"])
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("記錄之後")
    d.check("持股出現 0051", d.has(ns, "0051"), [n.text for n in ns if n.text][:30])


@case(D, "修改持股的名稱與代號：打錯了可以改，賣出選項跟著變", visual=True)
def t_edit_holding():
    d.fresh(invest_seed().json())
    open_account("測試證券")
    d.tap_text("元大50 0050", exact=False)
    d.wait_text("這一檔的買賣與股利記錄", timeout=10)
    d.time.sleep(0.8)
    ns = d.shot("點持股列：打開持股頁")
    d.check("持股頁有「更新現價」「編輯」「買進」「賣出」", all(d.has(ns, t, True) for t in ("更新現價", "編輯", "買進", "賣出")), [n.text for n in ns if n.text][:30])
    d.tap_text("編輯", exact=True)
    d.wait_text("修改持股", timeout=10)
    d.time.sleep(0.8)
    d.clear(d.edits()[0])
    d.hide_ime()
    d.tap_text("儲存", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("代號清空按儲存")
    d.check("代號空白：提示「請輸入代號」，對話框還在", d.has(ns, "請輸入代號") and d.has(ns, "修改持股"), [n.text for n in ns if n.text][:20])
    fill_dialog(["0051", "Renamed"])
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("改完之後（持股頁）")
    d.check("持股頁標題跟著變成「Renamed 0051」", d.has(ns, "Renamed 0051", True), [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1.2)
    ns = d.shot("改完之後")
    d.check("持股列顯示「Renamed 0051」", d.has(ns, "Renamed 0051"), [n.text for n in ns if n.text][:30])
    d.check("買賣記錄也跟著改", sum(1 for n in ns if "Renamed 0051" in n.text) >= 2, [n.text for n in ns if "0051" in n.text])
    d.check("持股市值、成本沒變（$10,000、$10,020）", d.has(ns, "$10,000", True) and d.has(ns, "$10,020", True), [n.text for n in ns if n.text.startswith("$")][:10])
    d.tap_text("賣出", exact=True)
    d.wait_text("賣出", timeout=10)
    d.time.sleep(1)
    ns = d.shot("賣出視窗")
    d.check("賣出的持股選項是新代號 0051，舊的 0050 沒有了", d.has(ns, "0051", True) and not d.has(ns, "0050", True), [n.text for n in ns if n.text][:30])


@case(D, "更新全部價格：帳戶總覽有按鈕，單一投資帳戶只抓自己的", visual=True)
def t_fetch_scope():
    d.fresh(invest_seed().json())
    acc_tab()
    ns = d.shot("帳戶總覽（有投資帳戶）")
    d.check("投資分組有「更新全部價格」", d.has(ns, "更新全部價格", True), [n.text for n in ns if n.text][:30])
    d.tap_text("更新全部價格", exact=True)
    d.time.sleep(1)
    ns = d.shot("按更新全部價格")
    d.check("還沒同意上網抓價：先詢問「上網抓最新價格？」", d.has(ns, "上網抓最新價格") and d.has(ns, "開啟並抓價"))
    d.tap_text("不要", exact=True)
    d.time.sleep(0.8)
    open_account("測試證券")
    d.tap_text("抓最新價格", exact=True)
    d.time.sleep(1)
    ns = d.shot("投資帳戶按抓最新價格")
    d.check("詢問的內容說明只傳這個帳戶持股的代號", any("這個帳戶持股的代號" in n.text for n in ns), [n.text for n in ns if "代號" in n.text])
    d.tap_text("不要", exact=True)


@case(D, "修改持股的市場：台股改成美股要填匯率，單價改用美金解讀", visual=True)
def t_edit_holding_market():
    d.fresh(invest_seed().json())
    open_account("測試證券")
    d.tap_text("元大50 0050", exact=False)
    d.wait_text("這一檔的買賣與股利記錄", timeout=10)
    d.time.sleep(0.8)
    d.tap_text("編輯", exact=True)
    d.wait_text("修改持股", timeout=10)
    d.time.sleep(0.8)
    ns = d.shot("修改持股視窗")
    d.check("市場有台股、美股等選項", d.has(ns, "美股", True) and d.has(ns, "台股", True))
    d.check("還沒換市場，沒有匯率欄", not d.has(ns, "匯率（1 USD"))
    d.tap_text("美股", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("換成美股")
    d.check("出現匯率欄，說明單價改當美金", d.has(ns, "匯率（1 USD = 幾元台幣）") and d.has(ns, "改當 USD"), [n.text for n in ns if n.text][:20])
    d.tap_text("儲存", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("沒填匯率按儲存")
    d.check("提示「請輸入匯率」，對話框還在", d.has(ns, "請輸入匯率") and d.has(ns, "修改持股"), [n.text for n in ns if n.text][:20])
    fill_dialog([None, None, "30"])
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    d.shot("改完之後（持股頁）")
    d.tap_back()
    d.time.sleep(1.2)
    ns = d.shot("改完之後")
    d.check("持股列：均價 US$100.00・現價 US$100.00", any("均價 US$100.00" in n.text and "現價 US$100.00" in n.text for n in ns), [n.text for n in ns if "均價" in n.text])
    d.check("市值 NT$300,000、成本 NT$300,020（100 股 × 100 × 匯率 30＋手續費 20）", d.has(ns, "NT$300,000", True) and d.has(ns, "NT$300,020", True), [n.text for n in ns if "$" in n.text][:12])
    d.check("買賣記錄顯示 @ US$100.00・匯率 30", any("@ US$100.00" in n.text for n in ns) and any("匯率 30" in n.text for n in ns), [n.text for n in ns if "@" in n.text])


@case(D, "有外幣資料時台幣金額標 NT$，沒有外幣就維持 $", visual=True)
def t_ntd_prefix():
    d.fresh(usd_seed())
    to_main()
    f.tab("明細")
    d.time.sleep(1)
    ns = d.shot("有外幣帳戶：明細首頁")
    d.check("明細首頁的台幣金額是 NT$", any(n.text.startswith("NT$") for n in ns), [n.text for n in ns if "$" in n.text][:10])
    d.check("沒有單獨的「$」開頭金額", not any(n.text.startswith("$") for n in ns), [n.text for n in ns if n.text.startswith("$")][:10])
    acc_tab()
    ns = d.shot("有外幣帳戶：帳戶分頁")
    d.check("總資產是 NT$、美元帳戶是 US$", any(n.text.startswith("NT$") for n in ns) and any("US$" in n.text for n in ns), [n.text for n in ns if "$" in n.text][:10])
    d.fresh(empty_seed().json())
    to_main()
    f.tab("明細")
    d.time.sleep(1)
    ns = d.shot("沒有外幣：明細首頁")
    d.check("沒有外幣資料：維持「$」，不出現 NT$", any(n.text.startswith("$") for n in ns) and not any("NT$" in n.text for n in ns), [n.text for n in ns if "$" in n.text][:10])


@case(D, "徽章預設：將來銀行，名稱有空格的標籤要完整顯示", visual=True)
def t_badge_next_bank():
    d.fresh(f.base_seed())
    open_account("測試銀行")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    icon_open()
    icon_tab("文字")
    ns = d.nodes()
    lab = d.first(ns, "常見銀行", True)
    w = max([n.x2 for n in ns] + [1])
    y = lab.cy + 110 if lab else 900
    for _ in range(14):
        if d.has(d.nodes(), "將來銀行", True):
            break
        d.swipe(int(w * 0.8), y, int(w * 0.2), y)
        d.time.sleep(0.6)
    ns = d.shot("銀行那排滑到最後（要看到 LINE Bank 與將來銀行，名稱完整）")
    d.check("銀行那排有「將來銀行」與「LINE Bank」", d.has(ns, "將來銀行", True) and d.has(ns, "LINE Bank", True), [n.text for n in ns if n.text][:40])
    d.tap_text("將來銀行", exact=True)
    d.time.sleep(0.8)
    texts = [e.text for e in d.edits()]
    d.check("選了將來銀行：文字變成「將來」", "將來" in texts, texts)
    icon_ok()
    texts = [e.text for e in d.edits()]
    d.check("按完成：帳戶名稱不變", "測試銀行" in texts, texts)


@case(D, "帳戶明細右下角可以記一筆，帳戶自動帶入", visual=True)
def t_account_add():
    d.fresh(empty_seed().json())
    open_account("測試銀行")
    ns = d.shot("帳戶明細（右下角有 + 記一筆）")
    d.check("帳戶明細右下角有「記一筆」按鈕", d.has(ns, "記一筆", True))
    d.tap_text("記一筆", exact=True)
    d.wait_text("備註（選填）", timeout=10)
    d.time.sleep(0.8)
    ns = d.shot("從帳戶明細按記一筆")
    d.check("記一筆畫面的帳戶是「測試銀行」（自動帶入），不是第一個帳戶「現金」", d.has(ns, "測試銀行") and not d.has(ns, "現金", True), [n.text for n in ns if n.text][:20])
    f.keypad("50")
    f.save_edit_to_account()
    ns = d.shot("存完回到帳戶明細")
    d.check("回到測試銀行明細，餘額 $49,950", d.has(ns, "$49,950", True), [n.text for n in ns if n.text.startswith("$")][:6])


@case(D, "外幣帳戶明細記一筆：自動帶入外幣帳戶，計算機是外幣", visual=True)
def t_account_add_fx():
    d.fresh(usd_seed())
    open_account("美元帳戶")
    d.tap_text("記一筆", exact=True)
    d.wait_text("備註（選填）", timeout=10)
    d.time.sleep(0.8)
    ns = d.shot("外幣帳戶按記一筆")
    d.check("帳戶是「美元帳戶」，金額顯示 US$", d.has(ns, "美元帳戶") and d.has(ns, "US$0"), [n.text for n in ns if n.text][:20])


def month_label(ns):
    import re
    for n in ns:
        if re.fullmatch(r"\d{4} 年 \d{1,2} 月", n.text or ""):
            return n.text
    return None


@case(D, "帳戶明細看上個月的帳，點進去再返回要留在那個月")
def t_account_month_stays():
    import datetime
    first = datetime.date.today().replace(day=1)
    prev = (first - datetime.timedelta(days=1)).replace(day=15)
    off = (prev - datetime.date.today()).days
    sd = empty_seed()
    sd.expense(off, 123, S.C_FOOD, acc=S.BANK, note="oldbank")
    d.fresh(sd.json())
    open_account("測試銀行")
    now_label = month_label(d.nodes())
    d.tap(next(n for n in d.nodes() if n.desc == "上個月"))
    d.time.sleep(1)
    ns = d.shot("切到上個月")
    prev_label = month_label(ns)
    d.check("切到上個月，月份標題變了", prev_label is not None and prev_label != now_label, (now_label, prev_label))
    row = next((n for n in ns if "oldbank" in n.text), None)
    d.check("上個月有那一筆（備註 oldbank）", row is not None, [n.text for n in ns if n.text][:20])
    d.tap(row)
    d.wait(lambda n: n.desc == "刪除", 15, "編輯畫面")
    d.tap(next(n for n in d.nodes() if n.desc == "關閉"))
    d.wait_text("更新餘額", timeout=15)
    d.time.sleep(1)
    ns = d.shot("點進去再返回")
    d.check("返回後仍是上個月，不是跳回本月", month_label(ns) == prev_label, (month_label(ns), prev_label))
    d.tap_back()
    d.wait_text("總資產", timeout=15)
    open_account("測試銀行")
    d.check("從帳戶清單重新點進來，回到本月", month_label(d.nodes()) == now_label, (month_label(d.nodes()), now_label))


@case(D, "信用卡入帳月份：指定這筆算進哪一期帳單", visual=True)
def t_card_bill_month():
    import datetime
    t = datetime.date.today()
    auto = (t.year * 12 + t.month - 1) + (0 if t.day <= 25 else 1)       # 結帳日 25 號：25 號以前算這個月的帳單，之後算下個月
    nxt = auto + 1
    ny, nm = nxt // 12, nxt % 12 + 1
    d.fresh(empty_seed().json())
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    d.tap_text("測試信用卡", exact=True)
    d.time.sleep(0.8)
    f.keypad("100")
    ns = d.shot("選了信用卡")
    chip = next((n for n in ns if n.text.startswith("入帳 ")), None)
    d.check("選了有結帳日的信用卡，多了「入帳 N月」按鈕", chip is not None, [n.text for n in ns if n.text][:20])
    d.tap(chip)
    d.wait_text("入帳月份", timeout=10)
    ns = d.shot("入帳月份選單")
    d.check("選單有五期帳單，第一個自動的標示「依日期自動」", d.has(ns, "依日期自動") and sum(1 for n in ns if n.text.endswith("月帳單")) == 4, [n.text for n in ns if "帳單" in n.text])
    d.tap_text(f"{ny} 年 {nm} 月帳單", exact=False)
    d.time.sleep(0.8)
    ns = d.shot("指定下一期")
    chip = next((n for n in ns if n.text.startswith("入帳 ")), None)
    d.check(f"按鈕變成指定的 {nm} 月", chip is not None and f"{nm}月" in chip.text, chip and chip.text)
    f.save_edit()
    open_account("測試信用卡")
    ns = d.shot("信用卡明細（本月）")
    d.check("指定入帳到之後的帳單：這個月的明細不再顯示這一筆", not any(f"入帳 {nm} 月" in n.text for n in ns), [n.text for n in ns if "入帳" in n.text])
    d.check("帳單卡：本期累積 $100（上期帳單月份之後所有月份的合計，和「已用」一致）", value_below(ns, "本期累積") == "$100", [n.text for n in ns if "$" in n.text][:14])
    steps = (ny * 12 + nm - 1) - auto                    # 信用卡明細預設停在現在這一期
    for _ in range(steps):
        d.tap(next(n for n in d.nodes() if n.desc == "下個月"))
        d.time.sleep(0.8)
    ns = d.shot(f"切到 {nm} 月")
    d.check(f"{nm} 月的明細出現這一筆，標「入帳 {nm} 月」", any(f"入帳 {nm} 月" in n.text for n in ns), [n.text for n in ns if n.text][:20])


@case(D, "明細列：帳戶用膠囊、手續費在金額上面、外幣備註接在備註後面", visual=True)
def t_txn_row_layout():
    s = empty_seed(usd=True)
    s.expense(0, 1000, S.C_FOOD, acc=S.BANK, fee=50, disc=20, note="row note", tags=["trip"])
    d.fresh(s.json())
    d.wait_text("row note", timeout=20)
    ns = d.shot("首頁明細")
    amt = d.first(ns, "-NT$1,030")
    fee = d.first(ns, "手續費 NT$50・優惠 -NT$20")
    d.check("手續費與優惠在金額 -NT$1,030 的上方", amt is not None and fee is not None and fee.cy < amt.cy and abs(fee.x2 - amt.x2) < 30,
            [n.text for n in ns if "NT$" in n.text][:10])
    d.check("備註那行只有備註", d.has(ns, "row note", True))
    d.check("帳戶是獨立的膠囊「測試銀行」，標籤也是膠囊「#trip」", d.has(ns, "測試銀行", True) and d.has(ns, "#trip", True), [n.text for n in ns if n.text][:30])
    d.check("外幣消費的備註是「fx lunch・US$12.50」", d.has(ns, "fx lunch・US$12.50", True), [n.text for n in ns if "fx" in n.text])
    open_account("美元帳戶")
    ns = d.shot("美元帳戶明細")
    d.check("美元帳戶明細：備註「fx lunch・約 NT$394」", d.has(ns, "fx lunch・約 NT$394", True), [n.text for n in ns if "fx" in n.text])
    d.tap_back()
    open_account("測試銀行")
    ns = d.shot("測試銀行明細")
    d.check("帳戶明細裡看得到這筆，但不再標帳戶膠囊", d.has(ns, "row note", True) and not [n for n in ns if n.text == "測試銀行" and n.cy > 600],
            [(n.text, n.cy) for n in ns if n.text == "測試銀行"])


def _scroll_to_row(text, max_swipes=14):
    """往下捲到某一列出現在畫面中段（不在底部導覽列下面）為止，回傳那個節點"""
    _, h = d._screen()
    for _ in range(max_swipes):
        hit = [n for n in d.nodes() if n.text == text and 0.15 * h < n.cy < 0.75 * h]
        if hit:
            return hit[0]
        d.scroll_down()
        d.time.sleep(0.5)
    raise TimeoutError(f"捲不到 {text}")


@case(D, "存好之後回到列表，那一筆會捲到畫面中間（帳戶明細與首頁）", visual=True)
def t_center_on_saved():
    s = empty_seed()
    for i in range(30):
        s.expense(0, 100 + i, S.C_FOOD, acc=S.BANK, note=f"row{i:02d}")
    d.fresh(s.json())
    _, h = d._screen()
    open_account("測試銀行")
    # 帳戶明細：捲到中段的一筆，點進去不改直接存
    d.tap(_scroll_to_row("row10"))
    f.edit_open()
    d.tap(max([n for n in d.nodes() if n.text == "完成"], key=lambda n: n.cy))
    d.wait(lambda n: n.text == "row10", 15, "回到帳戶明細")
    d.time.sleep(1.5)
    ns = d.shot("帳戶明細存好之後")
    row = d.first(ns, "row10")
    d.check("帳戶明細：存好的那一筆在畫面中間（高度 30%～70%）", row is not None and 0.3 * h < row.cy < 0.7 * h, (row and row.cy, h))
    d.tap_back()
    to_main()
    f.tab("明細")
    d.time.sleep(1)
    d.tap(_scroll_to_row("row20"))
    f.edit_open()
    f.save_edit()
    d.wait(lambda n: n.text == "row20", 15, "回到首頁")
    d.time.sleep(1.5)
    ns = d.shot("首頁存好之後")
    row = d.first(ns, "row20")
    d.check("首頁：存好的那一筆在畫面中間（高度 30%～70%）", row is not None and 0.3 * h < row.cy < 0.7 * h, (row and row.cy, h))


@case(D, "記在別的月份：存好後自動切到那個月並捲到那一筆", visual=True)
def t_jump_to_saved_month():
    d.fresh(empty_seed().json())
    d.wait_text("本月支出", timeout=20)
    now_label = month_label(d.nodes())
    d.tap(next(n for n in d.nodes() if n.desc == "上個月"))
    d.time.sleep(1)
    prev_label = month_label(d.nodes())
    d.check("先切到上個月看", prev_label is not None and prev_label != now_label, (prev_label, now_label))
    f.open_add()
    f.keypad("77")
    f.save_edit()
    d.time.sleep(1.5)
    ns = d.shot("存好之後")
    d.check("記的是今天，現在看的是上個月 → 自動切回本月", month_label(ns) == now_label, (month_label(ns), now_label))
    d.check("本月的明細看得到剛記的 -$77", d.has(ns, "-$77", True), [n.text for n in ns if "$" in n.text][:8])


@case(D, "收款也列在明細裡：首頁、日曆、帳戶明細；點了打開那個人的紀錄、展開那一次", visual=True)
def t_reimb_in_ledger():
    s = empty_seed()
    s.expense(0, 600, S.C_FOOD, note="lunch", reimb=1, reimb_amount=600,
              items=[S.reimb_item("Lin", 600, False, [S.pay(f.today(), S.BANK, 200, time=900)])])
    d.fresh(s.json())
    d.wait_text("lunch", timeout=20)
    ns = d.shot("首頁明細")
    d.check("首頁有「收款・Lin」與 +$200", d.has(ns, "收款・Lin", True) and d.has(ns, "+$200", True), [n.text for n in ns if n.text][:30])
    d.check("第二行是原本那筆的分類路徑和備註", d.has(ns, "餐飲・lunch", True), [n.text for n in ns if "lunch" in n.text])
    # 600 全額待報銷，本月支出是 $0；收款 200 不算收入，收入維持 $0
    d.check("收款不算收入：本月收入仍是 $0，待報銷還剩 $400", value_below(ns, "收入") == "$0" and any(n.text.startswith("報銷／欠款 淨收 $400") for n in ns), [n.text for n in ns if "$" in n.text][:10])
    d.tap_text("收款・Lin", exact=True)
    f.person_page()
    ns = d.shot("點收款列之後")
    d.check("打開 Lin 的紀錄，那一次展開著（有刪除這次收款）", d.has(ns, "Lin 還我", True) and d.has(ns, "刪除這次收款", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.wait(lambda n: n.desc == "切換成日曆", 10, "回到首頁")
    d.tap(next(n for n in d.nodes() if n.desc == "切換成日曆"))
    d.time.sleep(1.5)
    ns = d.shot("日曆")
    d.check("日曆選到今天，也列出「收款・Lin」", d.has(ns, "收款・Lin", True), [n.text for n in ns if n.text][:30])
    d.tap(next(n for n in d.nodes() if n.desc == "切換成明細列表"))
    d.time.sleep(1)
    open_account("測試銀行")
    ns = d.shot("測試銀行帳戶明細")
    d.check("帳戶明細有「收款・Lin」+$200", d.has(ns, "收款・Lin", True) and d.has(ns, "+$200", True), [n.text for n in ns if n.text][:30])


@case(D, "修改股票買賣記錄：股數與手續費改了，持股、成本與連動的轉帳都跟著變", visual=True)
def t_invest_edit_trade():
    d.fresh(invest_seed().json())
    open_account("測試證券")
    d.tap_text("100 股 @", exact=False)
    d.wait_text("修改買進", timeout=10)
    d.time.sleep(1)
    ns = d.shot("修改買進視窗")
    ed = d.edits()
    d.check("預填：股數 100、單價 100、手續費 20", [e.text for e in ed][-3:] == ["100", "100", "20"], [e.text for e in ed])
    d.fill(ed[-3], "50")
    d.hide_ime()
    ed = d.edits()
    d.fill(ed[-1], "10")
    d.hide_ime()
    ns = d.shot("改成 50 股、手續費 10")
    d.check("預覽：金額 $5,000＋手續費 $10", d.has(ns, "金額 $5,000＋手續費 $10"), [n.text for n in ns if "金額" in n.text])
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("儲存之後")
    d.check("持股 50 股、成本 $5,010", d.has(ns, "50 股") and d.has(ns, "$5,010", True), [n.text for n in ns if "$" in n.text][:12])
    d.check("買賣記錄那一筆變成 50 股", any(n.text.startswith("50 股 @") for n in ns), [n.text for n in ns if "股" in n.text])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金 -$4,010（原本 $1,000，轉出 5,000＋手續費 10）", d.has(ns, "-$4,010", True), [n.text for n in ns if "$" in n.text][:12])


def _reach_cash_chips():
    """修改／買賣視窗：往下捲到「從哪個帳戶付款（賣出時是轉到哪個帳戶）」那一排"""
    for _ in range(8):
        ns = d.nodes()
        if d.has(ns, "從哪個帳戶付款", True) or d.has(ns, "賣出的錢轉到哪個帳戶", True):
            return
        d.scroll_down()
        d.time.sleep(0.4)
    raise TimeoutError("找不到付款帳戶那一排")


def sell_seed():
    """invest_seed ＋ 賣出 40 股 @120、手續費 10（收進現金 4,790）"""
    s = invest_seed()
    t2 = s.transfer(0, 4790, S.INVEST, S.CASH, note="賣出 0050 40 @ 120.00")
    s.trade(0, "0050", False, 40, 120, 10, "元大50", txn=t2)
    return s


@case(D, "修改股票賣出記錄：賣價改了，已實現損益與連動的轉帳都跟著變", visual=True)
def t_invest_edit_sell():
    d.fresh(sell_seed().json())
    open_account("測試證券")
    d.tap_text("40 股 @", exact=False)
    d.wait_text("修改賣出", timeout=10)
    d.time.sleep(1)
    ed = d.edits()
    d.check("預填：股數 40、單價 120、手續費 10", [e.text for e in ed][-3:] == ["40", "120", "10"], [e.text for e in ed])
    d.fill(ed[-2], "130")
    d.hide_ime()
    ns = d.shot("賣價改成 130")
    d.check("預覽：金額 $5,200＋手續費 $10", d.has(ns, "金額 $5,200＋手續費 $10"), [n.text for n in ns if "金額" in n.text])
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("儲存之後")
    d.check("已實現損益 +$1,182（40×130 − 10 − 成本 4,008）", d.has(ns, "+$1,182"), [n.text for n in ns if "$" in n.text][:14])
    d.check("買賣記錄那一筆變成 @ 130.00", any(n.text.startswith("40 股 @") and "130" in n.text for n in ns), [n.text for n in ns if "股 @" in n.text])
    acc_tab()
    ns = d.shot("帳戶分頁")
    # 現金：1,000 − 10,020（買進）+ 5,190（賣出 5,200 − 手續費 10）= −3,830
    d.check("現金 -$3,830（賣出收進的錢跟著變）", d.has(ns, "-$3,830", True), [n.text for n in ns if "$" in n.text][:12])


@case(D, "修改股票買賣：改成不連動會刪掉轉帳，再改回連動會重新產生", visual=True)
def t_invest_edit_unlink_relink():
    d.fresh(invest_seed().json())
    open_account("測試證券")
    d.tap_text("100 股 @", exact=False)
    d.wait_text("修改買進", timeout=10)
    d.time.sleep(1)
    _reach_cash_chips()
    f.pick_from_list("不連動（只記買賣，不動帳戶）", anchor="從哪個帳戶付款")
    d.time.sleep(0.5)
    ns = d.shot("選了不連動")
    d.check("說明只記買賣，不動其他帳戶", any("只記買賣" in n.text for n in ns), [n.text for n in ns if "只記" in n.text])
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    acc_tab()
    ns = d.shot("不連動之後的帳戶分頁")
    d.check("現金回到 $1,000（那筆轉帳被刪掉了）", d.has(ns, "$1,000", True) and not d.has(ns, "-$9,020", True), [n.text for n in ns if "$" in n.text][:12])
    open_account("測試證券")
    d.tap_text("100 股 @", exact=False)
    d.wait_text("修改買進", timeout=10)
    d.time.sleep(1)
    _reach_cash_chips()
    f.pick_from_list("現金", anchor="從哪個帳戶付款")
    d.time.sleep(0.5)
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    acc_tab()
    ns = d.shot("改回連動之後的帳戶分頁")
    d.check("現金又變回 -$9,020（轉出 10,000＋手續費 20）", d.has(ns, "-$9,020", True), [n.text for n in ns if "$" in n.text][:12])


@case(D, "買賣連動的轉帳：點進去改成提示，前往修改會開那一筆買賣的修改視窗", visual=True)
def t_linked_transfer_edit_prompt():
    d.fresh(invest_seed().json())
    d.wait_text("本月支出", timeout=20)
    d.tap_text("轉帳", exact=True)
    d.wait_text("買賣連動的轉帳", timeout=10)
    ns = d.shot("連動轉帳的提示")
    d.check("說明是「買進 0050」時一起記的，要到買賣記錄修改", any("買進 0050" in n.text and "一起記的" in n.text for n in ns) and any("要修改請到投資帳戶的買賣與股利記錄" in n.text for n in ns), [n.text for n in ns if "轉帳" in n.text or "買進" in n.text])
    d.check("沒有進到一般的編輯畫面", not d.has(ns, "備註（選填）"))
    d.tap_text("取消", exact=True)
    d.time.sleep(1)
    ns = d.shot("按取消之後")
    d.check("提示關掉、還在首頁", not d.has(ns, "買賣連動的轉帳") and d.has(ns, "本月支出", True))
    d.tap_text("轉帳", exact=True)
    d.wait_text("買賣連動的轉帳", timeout=10)
    d.tap_text("前往修改", exact=True)
    d.wait_text("修改買進", timeout=15)
    ns = d.shot("前往修改之後")
    d.check("開了「修改買進」，預填 100 股", d.has(ns, "修改買進", True) and "100" in [e.text for e in d.edits()], [e.text for e in d.edits()])
    # 已經在投資帳戶頁時，帳戶明細裡的轉帳也一樣
    d.tap_text("取消", exact=True)
    d.time.sleep(1)
    ns = d.shot("取消修改之後")
    d.check("回到測試證券的帳戶頁", d.has(ns, "買賣與股利記錄", True))
    d.tap_text("轉帳", exact=True)
    d.wait_text("買賣連動的轉帳", timeout=10)
    d.tap_text("前往修改", exact=True)
    d.wait_text("修改買進", timeout=15)
    d.check("在投資帳戶頁點轉帳 → 前往修改，同樣開了修改視窗", d.has(d.nodes(), "修改買進", True))


@case(D, "買賣連動的轉帳：左滑刪除要連買賣一起刪，可以復原", visual=True)
def t_linked_transfer_delete():
    def swipe_delete():
        """左滑那一列；有時只滑出紅色的「刪除」鈕、沒滑到底，就再點一下刪除"""
        row = d.wait(lambda n: n.text == "轉帳", 10, "轉帳那一列")
        f.swipe_row_left(row)
        d.time.sleep(1.2)
        if not d.has(d.nodes(), "買賣連動的轉帳", False):
            d.tap_text("刪除", exact=True)
        d.wait_text("買賣連動的轉帳", timeout=10)

    d.fresh(invest_seed().json())
    d.wait_text("本月支出", timeout=20)
    swipe_delete()
    ns = d.shot("刪除連動轉帳的提示")
    d.check("說明會連同這筆買賣一起刪掉", any("連同這筆買賣一起刪掉" in n.text for n in ns), [n.text for n in ns if "刪" in n.text])
    d.tap_text("取消", exact=True)
    d.time.sleep(1)
    ns = d.shot("按取消之後")
    d.check("按取消：轉帳還在", d.has(ns, "轉帳", True))
    swipe_delete()
    d.tap_text("一起刪除", exact=True)
    # 「復原」提示只停 4 秒：馬上找、馬上點，中間不要再做別的事
    d.tap(d.wait(lambda n: n.text == "復原", 8, "復原提示"))
    d.time.sleep(1.5)
    ns = d.shot("按復原之後")
    d.check("復原：轉帳回來了", d.has(ns, "轉帳", True))
    open_account("測試證券")
    ns = d.shot("測試證券（復原後）")
    d.check("復原：買賣和持股也回來了", d.has(ns, "100 股", False) and d.has(ns, "買賣與股利記錄", True), [n.text for n in ns if "股" in n.text])
    to_main()
    f.tab("明細")
    d.time.sleep(1)
    swipe_delete()
    d.tap_text("一起刪除", exact=True)
    d.time.sleep(5)
    ns = d.nodes()
    d.check("轉帳從明細消失", not d.has(ns, "轉帳", True))
    open_account("測試證券")
    ns = d.shot("再刪一次之後的測試證券")
    d.check("買賣也一起刪掉了：沒有持股", d.has(ns, "還沒有持股"), [n.text for n in ns if "持股" in n.text])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金回到 $1,000", d.has(ns, "$1,000", True), [n.text for n in ns if "$" in n.text][:12])


@case(D, "修改外幣買賣：用美元帳戶付款，股數與手續費改了，美金餘額與台幣成本都跟著變", visual=True)
def t_invest_edit_us_trade_paid_in_usd():
    d.fresh(empty_seed(invest=True, usd=True).json())
    open_account("測試證券")
    d.tap_text("買進", exact=True)
    d.wait_text("買進", timeout=10)
    d.time.sleep(1)
    d.tap_text("美股", exact=True)
    d.time.sleep(1)
    f.pick_from_list("美元帳戶", anchor="從哪個帳戶付款")
    d.time.sleep(1)
    fill_dialog(["VOO", None, "2", "100", None, "1.5"])
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    d.tap_text("2 股 @", exact=False)
    d.wait_text("修改買進", timeout=10)
    d.time.sleep(1)
    ed = d.edits()
    d.check("預填：股數 2、單價 100、匯率 31.5、手續費 1.5（外幣）", [e.text for e in ed][-4:] == ["2", "100", "31.5", "1.5"], [e.text for e in ed])
    d.fill(ed[-4], "3")
    d.hide_ime()
    ed = d.edits()
    d.fill(ed[-1], "2")
    d.hide_ime()
    ns = d.shot("改成 3 股、手續費 US$2")
    d.check("預覽：金額 US$300.00（約 NT$9,450）＋手續費 NT$63", d.has(ns, "金額 US$300.00（約 NT$9,450）＋手續費 NT$63"), [n.text for n in ns if "金額" in n.text])
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("儲存之後")
    d.check("持股成本 NT$9,513（3×100×31.5 + 手續費 63）", d.has(ns, "NT$9,513", True), [n.text for n in ns if n.text.startswith("$")][:8])
    open_account("美元帳戶")
    ns = d.shot("美元帳戶明細")
    d.check("美元帳戶餘額 US$685.50（987.50 − 302.00）", d.has(ns, "US$685.50", True), [n.text for n in ns if "US$" in n.text])


@case(D, "信用卡明細一期一期看：x 月帳單用結帳月份稱呼，結帳日當天算這一期", visual=True)
def t_card_statement_view():
    import datetime
    t = datetime.date.today()
    prev = (t.replace(day=1) - datetime.timedelta(days=1))          # 上個月的最後一天（用它取得上個月的年月）
    s = empty_seed()
    # 結帳日 25 號：上個月 25 號算上個月的帳單；26 號起算這個月（結帳月份）的帳單
    s.expense((datetime.date(prev.year, prev.month, 25) - t).days, 111, S.C_FOOD, acc=S.CARD, note="d25")
    s.expense((datetime.date(prev.year, prev.month, 26) - t).days, 222, S.C_FOOD, acc=S.CARD, note="d26")
    d.fresh(s.json())
    open_account("測試信用卡")
    import re

    def bill_label(ns):
        for n in ns:
            m = re.fullmatch(r"(\d{4}) 年 (\d{1,2}) 月帳單", n.text or "")
            if m:
                return int(m.group(1)), int(m.group(2))
        return None

    def goto(y, m):
        for _ in range(8):
            cur = bill_label(d.nodes())
            if cur == (y, m):
                return
            step = (y * 12 + m) - (cur[0] * 12 + cur[1])
            d.tap(next(n for n in d.nodes() if n.desc == ("下個月" if step > 0 else "上個月")))
            d.time.sleep(0.8)
        raise TimeoutError(f"切不到 {y} 年 {m} 月帳單")

    ns = d.shot("信用卡明細（現在這一期）")
    cur = bill_label(ns)
    want = (t.year, t.month) if t.day <= 25 else ((t.year + 1, 1) if t.month == 12 else (t.year, t.month + 1))
    d.check("預設停在現在這一期的 x 月帳單", cur == want, (cur, want))
    d.check("標題下面有這一期的期間（月/日～月/日）", any("～" in n.text and "/" in n.text for n in ns), [n.text for n in ns if "～" in n.text])
    # 26 號那筆 → 結帳月份是上個月之後的那個月；25 號那筆 → 上個月
    b26 = (prev.year + 1, 1) if prev.month == 12 else (prev.year, prev.month + 1)
    b25 = (prev.year, prev.month)
    goto(*b26)
    ns = d.shot(f"{b26[1]} 月帳單")
    d.check("26 號那筆在後一期的帳單（結帳日後算下一期）", d.has(ns, "d26", True) and not d.has(ns, "d25", True), [n.text for n in ns if n.text.startswith("d2")])
    goto(*b25)
    ns = d.shot(f"{b25[1]} 月帳單")
    d.check("25 號那筆在前一期的帳單（結帳日當天算這一期）", d.has(ns, "d25", True) and not d.has(ns, "d26", True), [n.text for n in ns if n.text.startswith("d2")])


@case(D, "帳戶明細同一天的報銷收款：由下往上讀、餘額一筆筆加上去，最上面最多", visual=True)
def t_ledger_same_day_order():
    import re
    s = empty_seed()
    # 三筆待報銷的支出日期亂排，報銷款都在今天收進測試銀行（沒有時間）
    # 三個人各還一筆（同一個人同一天的會合併成一列）
    for off, amt, who in ((-3, 100, "Amy"), (-1, 200, "Bob"), (-2, 300, "Cat")):
        s.expense(off, amt, S.C_FOOD, note=f"r{amt}", reimb=1, reimb_amount=amt,
                  items=[S.reimb_item(who, amt, False, [S.pay(f.today(), S.BANK, amt)])])
    d.fresh(s.json())
    open_account("測試銀行")
    ns = d.shot("測試銀行明細")
    rows = sorted([n for n in ns if n.text.startswith("餘額 $")], key=lambda n: n.cy)
    vals = [int(re.sub(r"[^0-9]", "", n.text)) for n in rows]
    d.check("三筆報銷收款的餘額由上到下遞減（最上面最多）", len(vals) >= 3 and vals[:3] == [50_600, 50_300, 50_100], vals)


def _pending_fx_seed():
    """測試信用卡有一筆還沒請款的外幣消費：12,000 日圓，預估 2,640 台幣（匯率 0.22）"""
    s = empty_seed()
    t = s.expense(0, 2640, S.C_FOOD, acc=S.CARD, note="ramen")
    t.update(fxSpendAmount=12000, fxSpendCur="JPY", fxPending=True)
    return s


@case(D, "台幣信用卡刷外幣：預估、標待請款、首頁提醒、清單請款後改成實際匯率", visual=True)
def t_fx_spend_record_and_settle():
    d.fresh(empty_seed().json())
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    d.tap_text("測試信用卡", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("選了信用卡")
    chip = f.chip_scroll("外幣", "今天")                # 在可以橫向捲動的那一排
    d.check("選了台幣信用卡，多了灰色的「外幣」按鈕", chip.text == "外幣", chip.text)
    d.wait_text("外幣消費", timeout=10)
    d.time.sleep(0.8)
    fill_dialog(["12000", "0.22"])
    ns = d.shot("外幣消費對話框")
    d.check("預估 $2,640（¥12,000 × 0.22）", any(n.text.startswith("預估 $2,640") for n in ns), [n.text for n in ns if "預估" in n.text])
    d.tap_text("確定", exact=True)
    d.time.sleep(1)
    ns = d.shot("設定外幣之後")
    d.check("金額欄位變成預估的台幣 $2640", d.has(ns, "$2,640", True), [n.text for n in ns if "$" in n.text][:8])
    d.check("下面寫「¥12,000 @ 0.22（預估，待請款）」", d.has(ns, "¥12,000 @ 0.22（預估，待請款）", True), [n.text for n in ns if "¥" in n.text])
    d.check("按鈕變成「外幣 JPY・待請款」", d.has(ns, "外幣 JPY・待請款", True), [n.text for n in ns if "外幣" in n.text])
    f.save_edit()
    d.time.sleep(1)
    ns = d.shot("首頁明細")
    d.check("明細列：標「待請款」、備註「¥12,000 @ 0.22（預估）」、下面寫「預估」", d.has(ns, "待請款", True) and d.has(ns, "¥12,000 @ 0.22（預估）", True) and d.has(ns, "預估", True), [n.text for n in ns if n.text][:30])
    d.check("有外幣所以金額都標 NT$", d.has(ns, "-NT$2,640", True), [n.text for n in ns if "$" in n.text][:8])
    chip = next((n for n in ns if n.text.startswith("待請款外幣 1 筆")), None)
    d.check("首頁提醒「待請款外幣 1 筆」", chip is not None, [n.text for n in ns if "待請款" in n.text])
    d.tap(chip)
    d.wait_text("還沒請款的外幣消費", timeout=10)
    ns = d.shot("待請款外幣清單")
    d.check("清單：預估 NT$2,640、這一筆是 ramen 之外的分類與備註、剛刷是「今天」", d.has(ns, "預估 NT$2,640", True) and any("今天" in n.text for n in ns), [n.text for n in ns if n.text][:20])
    d.tap_text("已請款", exact=True)
    d.time.sleep(1.2)
    fill_dialog(["2689"])
    ns = d.shot("填實際金額")
    d.check("實際匯率 0.2241，比預估多 $49", any("實際匯率 0.2241" in n.text and "多 NT$49" in n.text for n in ns), [n.text for n in ns if "實際匯率" in n.text])
    d.tap_text("已請款", exact=True, lowest=True)
    d.time.sleep(1.5)
    ns = d.shot("請款之後")
    d.check("清單空了：沒有待請款的外幣消費", d.has(ns, "沒有待請款的外幣消費", False), [n.text for n in ns if n.text][:12])
    d.tap_back()
    d.wait_text("本月支出", timeout=15)
    ns = d.shot("回到首頁")
    d.check("明細列：標記消失，備註改成「¥12,000 @ 0.2241（實際）」，金額 -NT$2,689", not d.has(ns, "待請款", True) and d.has(ns, "¥12,000 @ 0.2241（實際）", True) and d.has(ns, "-NT$2,689", True), [n.text for n in ns if n.text][:30])
    d.check("首頁的提醒也消失了", not any(n.text.startswith("待請款外幣") for n in ns))


@case(D, "外幣待請款：信用卡頁有提醒，從修改畫面填實際金額請款", visual=True)
def t_fx_spend_settle_from_edit():
    d.fresh(_pending_fx_seed().json())
    open_account("測試信用卡")
    ns = d.shot("測試信用卡明細")
    d.check("頁面上方提醒「1 筆外幣還沒請款（預估約 NT$2,640）」", any(n.text.startswith("1 筆外幣還沒請款（預估約 NT$2,640）") for n in ns), [n.text for n in ns if "請款" in n.text])
    d.tap(d.wait(lambda n: n.text.startswith("ramen"), 10, "那一筆"))
    f.edit_open()
    ns = d.shot("修改外幣消費")
    d.check("金額下面寫「¥12,000 @ 0.22（預估，待請款）」", d.has(ns, "¥12,000 @ 0.22（預估，待請款）", True), [n.text for n in ns if "¥" in n.text])
    chip = f.chip_scroll("外幣 JPY", "今天")            # 按鈕在可以橫向捲動的那一排，要往左捲才看得到
    d.check("按鈕是「外幣 JPY・待請款」", chip.text == "外幣 JPY・待請款", chip.text)
    d.wait_text("外幣消費", timeout=10)
    d.tap_text("已請款（填實際台幣）", exact=True)
    d.time.sleep(0.8)
    ed = d.edits()
    d.check("外幣金額預填 12000", "12,000" in [e.text for e in ed], [e.text for e in ed])
    fill_dialog([None, "2689"])
    ns = d.shot("已請款：填實際台幣")
    d.check("實際匯率 0.2241", any("實際匯率" in n.text and "0.2241" in n.text for n in ns), [n.text for n in ns if "匯率" in n.text])
    d.tap_text("確定", exact=True)
    d.time.sleep(1)
    ns = d.shot("確定之後")
    d.check("金額改成實際的 NT$2,689，下面寫「¥12,000 @ 0.2241（已請款）」", d.has(ns, "NT$2,689", True) and d.has(ns, "¥12,000 @ 0.2241（已請款）", True), [n.text for n in ns if "$" in n.text or "¥" in n.text][:10])
    f.save_edit_to_account()
    ns = d.shot("存好之後的信用卡明細")
    d.check("提醒消失、這一筆沒有待請款標記", not any(n.text.startswith("1 筆外幣還沒請款") for n in ns) and not d.has(ns, "待請款", True))
    d.check("備註「¥12,000 @ 0.2241（實際）」", any("¥12,000 @ 0.2241（實際）" in n.text for n in ns), [n.text for n in ns if "¥" in n.text])


@case(D, "轉帳選了帳戶：按鈕上寫現在的餘額", visual=True)
def t_transfer_shows_balance():
    d.fresh(empty_seed().json())
    f.open_add()
    d.tap_text("轉帳", exact=True, nth=0)
    d.time.sleep(1.2)
    ns = d.shot("轉帳畫面")
    d.check("「從」那一格寫帳戶名稱與餘額（現金 $1,000）", d.has(ns, "現金", True) and d.has(ns, "$1,000", True), [n.text for n in ns if n.text][:20])
    d.check("「轉到」那一格寫帳戶名稱與餘額（測試銀行 $50,000）", d.has(ns, "測試銀行", True) and d.has(ns, "$50,000", True), [n.text for n in ns if n.text][:20])
    # 換成別的帳戶，餘額跟著變
    d.tap_text("測試銀行", exact=True)
    d.wait_text("關閉", timeout=10)
    d.time.sleep(0.6)
    d.tap(max([n for n in d.nodes() if n.text == "測試信用卡"], key=lambda n: n.cy))
    d.time.sleep(1)
    ns = d.shot("轉到換成測試信用卡")
    d.check("「轉到」換成測試信用卡，餘額 $0", d.has(ns, "測試信用卡", True) and d.has(ns, "$0", True), [n.text for n in ns if n.text][:20])


@case(D, "外幣消費：選幣別用清單，可以自訂幣別代碼", visual=True)
def t_fx_spend_currency_list():
    d.fresh(empty_seed().json())
    f.open_add()
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    d.tap_text("測試信用卡", exact=True)
    d.time.sleep(0.8)
    f.chip_scroll("外幣", "今天")
    d.wait_text("外幣消費", timeout=10)
    d.time.sleep(0.8)
    d.tap_text("JPY 日圓", exact=True)
    d.wait_text("選擇幣別", timeout=10)
    ns = d.shot("幣別清單")
    d.check("清單列出內建的幣別（USD、EUR、GBP…）和「其他幣別…」", all(d.has(ns, t, True) for t in ("USD", "EUR", "GBP", "其他幣別…")), [n.text for n in ns if n.text][:30])
    d.tap_text("USD", exact=True)
    d.time.sleep(0.8)
    fill_dialog(["100", "31"])
    d.tap_text("確定", exact=True)
    d.time.sleep(1)
    ns = d.shot("設了美元")
    d.check("下面寫「US$100.00 @ 31（預估，待請款）」", d.has(ns, "US$100.00 @ 31（預估，待請款）", True), [n.text for n in ns if "@" in n.text])
    f.chip_scroll("外幣 USD", "今天")
    d.wait_text("外幣消費", timeout=10)
    d.time.sleep(0.8)
    d.tap_text("USD 美元", exact=True)
    d.wait_text("選擇幣別", timeout=10)
    d.tap_text("其他幣別…", exact=True)
    d.time.sleep(0.6)
    fill_dialog(["CAD"])
    d.tap_text("確定", exact=True, lowest=True)
    d.time.sleep(1)
    ns = d.shot("自訂加幣")
    d.check("幣別按鈕變成 CAD", d.has(ns, "CAD", True), [n.text for n in ns if n.text][:20])


@case(D, "快速加入庫存：還沒有持股的投資帳戶，一次填兩檔台股，持股與成本對、現金不動", visual=True)
def t_quick_holdings_tw():
    d.fresh(empty_seed(invest=True).json())
    open_account("測試證券")
    ns = d.shot("還沒有持股的投資帳戶")
    d.check("有「已經有股票了？」卡片", d.has(ns, "已經有股票了？", True), [n.text for n in ns if n.text][:20])
    d.tap_text("已經有股票了？", exact=True)
    d.wait_text("只記持股", exact=False, timeout=10)
    d.time.sleep(0.8)
    fill_dialog(["2330", "1000", "580"])
    d.tap_text("＋ 再加一檔", exact=True)
    d.time.sleep(0.8)
    fill_dialog([None, None, None, "0050", "2000", "152.3"])
    ns = d.shot("填了兩檔")
    d.check("每列下面即時顯示市場與成本", d.has(ns, "成本 $580,000", False) and d.has(ns, "成本 $304,600", False), [n.text for n in ns if "成本" in n.text])
    d.check("下面寫已填 2 檔、成本合計 $884,600", d.has(ns, "已填 2 檔") and d.has(ns, "$884,600"), [n.text for n in ns if "已填" in n.text])
    d.tap_text("全部加入（2 檔）", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("加入之後")
    d.check("持股列：2330 與 0050 的股數與均價", any("1000 股・均價 580.00" in n.text for n in ns) and any("2000 股・均價 152.30" in n.text for n in ns), [n.text for n in ns if "股" in n.text])
    d.check("持股市值（用成本價）$884,600", d.has(ns, "$884,600", True), [n.text for n in ns if "$" in n.text][:12])
    # 「已加入 2 檔持股」的提示會蓋住第二筆買賣記錄：等它消失、往下捲一點再看
    d.gone("已加入 2 檔持股", timeout=8)
    d.swipe(540, 1600, 540, 1100, 500)
    d.time.sleep(1)
    ns = d.nodes()
    d.check("沒有買賣記錄的連動轉帳：買賣記錄兩筆買進", sum(1 for n in ns if n.text.startswith("1000 股 @") or n.text.startswith("2000 股 @")) == 2, [n.text for n in ns if "@" in n.text])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金還是 $1,000（沒有動到任何帳戶餘額）", d.has(ns, "$1,000", True), [n.text for n in ns if "$" in n.text][:12])


@case(D, "快速加入庫存：美股用美金、填總成本、匯率只填一次，也可以換市場", visual=True)
def t_quick_holdings_us():
    d.fresh(empty_seed(invest=True).json())
    open_account("測試證券")
    d.tap_text("已經有股票了？", exact=True)
    d.wait_text("只記持股", exact=False, timeout=10)
    d.time.sleep(0.8)
    d.tap_text("總成本", exact=True)
    d.time.sleep(0.5)
    fill_dialog(["AAPL"])
    ns = d.shot("填了 AAPL：自動判斷美股、出現匯率欄")
    d.check("市場標籤「美股」、出現匯率欄", d.has(ns, "美股", False) and d.has(ns, "匯率（1 USD = 幾元台幣）"), [n.text for n in ns if n.text][:25])
    ed = d.edits()
    # 由上到下：匯率、代號、股數、總成本
    d.fill(ed[0], "31.5")
    d.hide_ime()
    ed = d.edits()
    d.fill(ed[2], "10")
    d.hide_ime()
    ed = d.edits()
    d.fill(ed[3], "1852")
    d.hide_ime()
    ns = d.shot("填了股數與總成本")
    d.check("成本 US$1,852.00（約 $58,338）", d.has(ns, "（約 $58,338）"), [n.text for n in ns if "成本" in n.text])
    d.tap_text("全部加入（1 檔）", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("加入之後")
    d.check("持股列：10 股・均價 US$185.20（總成本除以股數）", any("10 股" in n.text and "均價 US$185.20" in n.text for n in ns), [n.text for n in ns if "股" in n.text])
    d.check("市值 NT$58,338（用匯率換成台幣；有外幣時台幣標 NT$）", d.has(ns, "NT$58,338", True), [n.text for n in ns if "$" in n.text][:12])


@case(D, "快速加入庫存：沒填完按全部加入，亮紅框與提示；已經有持股時入口是「快速加入庫存」小按鈕", visual=True)
def t_quick_holdings_need_and_entry():
    d.fresh(invest_seed().json())
    open_account("測試證券")
    ns = d.shot("已經有持股")
    d.check("有持股時沒有「已經有股票了？」卡片，一排按鈕最後有「快速加入庫存」", not d.has(ns, "已經有股票了？"), [n.text for n in ns if n.text][:25])
    f.chip_scroll("快速加入庫存", "買進")
    d.wait_text("只記持股", exact=False, timeout=10)
    d.time.sleep(0.8)
    d.tap_text("全部加入", exact=False)
    d.time.sleep(0.8)
    ns = d.shot("什麼都沒填就按全部加入")
    d.check("提示「請至少填一檔持股」，視窗還在", d.has(ns, "請至少填一檔持股") and d.has(ns, "只記持股", False), [n.text for n in ns if n.text][:20])
    fill_dialog(["2330", "100"])
    d.tap_text("全部加入（1 檔）", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("股數填了、沒填成本")
    d.check("提示「請輸入每股成本」", d.has(ns, "請輸入每股成本"), [n.text for n in ns if n.text][:20])
    fill_dialog([None, None, "600"])
    d.tap_text("全部加入（1 檔）", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("加入之後")
    d.check("持股多了 2330（100 股・均價 600.00），原本的 0050 還在", any("100 股・均價 600.00" in n.text for n in ns) and d.has(ns, "0050", False), [n.text for n in ns if "股" in n.text])


@case(D, "新增投資帳戶：存好後問要不要現在加入持股，選現在加入會打開快速加入庫存", visual=True)
def t_quick_holdings_after_new_account():
    d.fresh(empty_seed().json())
    acc_tab()
    d.tap_text("＋ 新增帳戶", exact=True)
    d.wait_text("新增帳戶", timeout=10)
    d.fill(d.edits()[0], "Broker")
    d.hide_ime()
    for _ in range(5):
        ns = d.nodes()
        if d.has(ns, "投資", True):
            break
        a = next((x for x in (d.first(ns, t, True) for t in ("電子票證", "電子支付", "貸款", "信用卡", "銀行")) if x), None)
        if a:
            d.swipe(820, a.cy, 260, a.cy, 600)
        d.time.sleep(0.8)
    d.tap_text("投資", exact=True)
    d.time.sleep(0.6)
    d.tap_text("儲存", exact=True)
    d.wait_text("現在加入持股嗎？", timeout=10)
    ns = d.shot("存好投資帳戶之後的詢問")
    d.check("詢問「現在加入持股嗎？」有「現在加入」「之後再說」", d.has(ns, "現在加入", True) and d.has(ns, "之後再說", True), [n.text for n in ns if n.text][:20])
    d.tap_text("現在加入", exact=True)
    d.wait_text("只記持股", exact=False, timeout=10)
    ns = d.shot("快速加入庫存畫面")
    d.check("打開快速加入庫存", d.has(ns, "全部加入", False), [n.text for n in ns if n.text][:20])


def debt_seed():
    """今天有兩筆欠 Amy 的支出：機票 2,000、晚餐 800（都是別人先付，沒有帳戶）"""
    s = empty_seed()
    for amount, cat, note in ((2000, S.C_TRAFFIC, "機票"), (800, S.C_DINNER, "晚餐")):
        t = s.expense(0, amount, cat, acc=None, note=note)
        t.update(debtItems=[dict(who="Amy", amount=amount, units=0, done=False, pays=[])], debtSelf=0)
    return s


def open_reimb_debt_home():
    """首頁的「報銷／欠款」提醒 → 總覽"""
    ns = d.nodes()
    chip = next((n for n in ns if n.text.startswith("報銷／欠款") and "›" in n.text), None)
    if chip is None:
        raise TimeoutError("首頁找不到「報銷／欠款」提醒")
    d.tap(chip)
    d.wait_text("別人欠我", timeout=10)
    d.time.sleep(0.8)


def open_repay(who, label="還款"):
    """總覽 → 點人名進他的頁面 → 按下面的「還款」"""
    f.tap_person(who)
    f.person_page()
    d.tap_text(label, exact=True, lowest=True)
    d.wait_text("這次還了多少", timeout=10, exact=False)
    d.time.sleep(0.8)


def open_debt_tab(name, amount=None):
    """記一筆 → 報銷／欠款頁 → 切到「欠款」，第一列填欠誰（金額只有一個人時自動填滿）"""
    f.chip_scroll("報銷", "今天")
    d.wait_text("這筆的報銷／欠款", timeout=10)
    d.time.sleep(0.6)
    d.tap_text("欠款", exact=True)
    d.time.sleep(0.6)
    ed = d.edits()
    d.fill(ed[0], name)
    d.hide_ime()
    if amount is not None:
        d.fill(d.edits()[1], str(amount))
        d.hide_ime()


@case(D, "欠款：記一筆在「報銷／欠款」選欠款，不扣帳戶；明細標「還沒付」、寫我付／欠多少；統計算支出；總資產先扣掉", visual=True)
def t_debt_record():
    d.fresh(empty_seed().json())
    f.open_add()
    f.keypad("800")
    open_debt_tab("Amy")
    ns = d.shot("報銷／欠款頁：欠款填 Amy")
    d.check("只有一個人：金額自動填滿 800", "800" in [e.text for e in d.edits()], [e.text for e in d.edits()])
    d.check("下方固定的摘要：誰付的「我 0%・別人 100%」、誰負擔「我 100%・報銷 0%」",
            d.has(ns, "誰付的", True) and d.has(ns, "我 0%・別人 100%", True) and d.has(ns, "我 100%・報銷 0%", True), [n.text for n in ns if n.text][:30])
    d.tap_text("點一下展開完整四行", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("展開完整四行")
    d.check("展開後：我付（從帳戶扣）、別人先付（欠款）$800", d.has(ns, "我付（從帳戶扣）", True) and d.has(ns, "別人先付（欠款）", True) and d.has(ns, "$800", True), [n.text for n in ns if n.text][:30])
    d.tap_text("完成", exact=True)
    d.time.sleep(1)
    ns = d.nodes()
    fx = d.first(ns, "外幣", True)
    if fx is not None and not d.has(ns, "別人先付", True):
        d.swipe(150, fx.cy, 950, fx.cy, 300)      # 那排按鈕停在捲到右邊的位置：捲回最左邊
        d.time.sleep(0.6)
    ns = d.shot("回到記一筆")
    d.check("帳戶按鈕寫「別人先付」", d.has(ns, "別人先付", True), [n.text for n in ns if n.text][:30])
    for _ in range(6):
        if d.has(d.nodes(), "欠 Amy", True):
            break
        y = next((n.cy for n in d.nodes() if n.text == "別人先付"), 1440)
        d.swipe(800, y, 380, y, 900)
    ns = d.shot("往左滑看報銷／欠款按鈕")
    d.check("報銷／欠款按鈕寫「欠 Amy」", d.has(ns, "欠 Amy", True), [n.text for n in ns if n.text][:30])
    f.save_edit()
    d.time.sleep(1)
    ns = d.shot("首頁明細")
    d.check("明細標「還沒付・欠 Amy」、小字「我付 $0・欠 Amy $800」、金額 -$800",
            d.has(ns, "還沒付・欠 Amy", True) and d.has(ns, "我付 $0・欠 Amy $800", True) and d.has(ns, "-$800", True), [n.text for n in ns if n.text][:30])
    d.check("本月支出 $800（記的那天就算支出）", value_below(ns, "本月支出") == "$800", value_below(ns, "本月支出"))
    d.check("首頁提醒「報銷／欠款 淨欠 $800」", any(n.text.startswith("報銷／欠款 淨欠 $800") for n in ns), [n.text for n in ns if "欠" in n.text])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("總資產 $50,200，寫「已扣掉欠款 $800」", d.has(ns, "$50,200", True) and d.has(ns, "已扣掉欠款 $800", True), [n.text for n in ns if "$" in n.text][:12])
    d.check("現金還是 $1,000（欠著不動帳戶）", d.has(ns, "$1,000", True), [n.text for n in ns if "$" in n.text][:12])


@case(D, "還款：勾選帳目、少付選「這樣就算還清」，被免掉的從支出扣掉；帳戶明細有「還款」", visual=True)
def t_debt_repay_short_settle():
    d.fresh(debt_seed().json())
    ns = d.shot("首頁")
    d.check("本月支出 $2,800", value_below(ns, "本月支出") == "$2,800", value_below(ns, "本月支出"))
    open_reimb_debt_home()
    ns = d.shot("報銷／欠款總覽")
    d.check("我欠別人 $2,800，Amy 淨欠 $2,800", d.has(ns, "我欠別人", True) and d.has(ns, "淨欠", False) and d.has(ns, "$2,800", True), [n.text for n in ns if n.text][:25])
    open_repay("Amy")
    ns = d.shot("還款頁（預設全選）")
    d.check("這次勾選 2 筆，金額預設 2800", d.has(ns, "這次勾選 2 筆，合計") and "2,800" in [e.text for e in d.edits()], [n.text for n in ns if n.text][:25])
    d.fill(d.edits()[0], "2500")
    d.hide_ime()
    ns = d.shot("還了 2500")
    d.check("顯示「比勾選的少 $300」與兩個選項", d.has(ns, "比勾選的少 $300", True) and d.has(ns, "這樣就算還清了", True) and d.has(ns, "還沒還完，剩下的繼續欠", True), [n.text for n in ns if n.text][:30])
    d.tap_text("這樣就算還清了", exact=True)
    d.time.sleep(0.5)
    f.pick_from_list("測試銀行", via="現金")
    d.time.sleep(0.5)
    d.tap_text("確認還款", exact=False)
    d.time.sleep(1.5)
    ns = d.shot("還款之後（回到總覽）")
    d.check("還清了：總覽沒有 Amy、顯示沒有待報銷或欠款", not d.has(ns, "Amy", True) and d.has(ns, "沒有待報銷或欠款", False), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("回到首頁")
    d.check("本月支出變成 $2,500（免掉的 $300 從晚餐扣掉）", value_below(ns, "本月支出") == "$2,500", value_below(ns, "本月支出"))
    d.check("晚餐那一列：粗體 -$500、灰色總額 800", d.has(ns, "-$500", True) and d.has(ns, "800", True), [n.text for n in ns if "$" in n.text or n.text.isdigit()][:20])
    d.check("首頁沒有報銷／欠款提醒了", not any(n.text.startswith("報銷／欠款") for n in ns))
    open_account("測試銀行")
    ns = d.shot("測試銀行明細")
    d.check("測試銀行 $47,500；明細「還款・Amy」一列 -$2,500（2 筆）", d.has(ns, "$47,500", True) and sum(1 for n in ns if n.text == "還款・Amy") == 1 and d.has(ns, "-$2,500", True) and any(n.text.startswith("2 筆：") for n in ns), [n.text for n in ns if n.text][:25])


@case(D, "還款：少付選「還沒還完」剩下的繼續欠；刪掉還款會還原", visual=True)
def t_debt_repay_continue_and_delete():
    d.fresh(debt_seed().json())
    open_reimb_debt_home()
    open_repay("Amy")
    d.fill(d.edits()[0], "2500")
    d.hide_ime()
    d.tap_text("確認還款", exact=False)
    d.time.sleep(1.5)
    ns = d.shot("還了 2500 沒還完（回到總覽）")
    d.check("總覽：Amy 淨欠 $300", d.has(ns, "$300", True), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text == "Amy", 10, "Amy"))
    f.person_page()
    f.person_unfold()
    ns = d.shot("Amy 的頁面（我欠 Amy，展開已還清的）")
    d.check("欠款（台幣）已還 63%、還欠 $300；晚餐「待還 $300」、機票「已還清」", d.has(ns, "欠款（台幣）", True) and d.has(ns, "已還 63%", True) and d.has(ns, "$300", True) and d.has(ns, "待還 $300", True) and d.has(ns, "已還清", True), [n.text for n in ns if n.text][:30])
    f.person_tab("紀錄")
    ns = d.shot("Amy 的紀錄")
    d.check("一次還款一列：「還 Amy」-$2,500、2 筆", sum(1 for n in ns if n.text == "還 Amy") == 1 and d.has(ns, "-$2,500", True) and any(n.text.startswith("2 筆・") for n in ns), [n.text for n in ns if n.text][:30])
    f.open_rec("還款")
    ns = d.shot("展開這次還款")
    d.check("展開後有晚餐、機票兩筆，都可以點開看", sum(1 for n in ns if n.desc == "看這筆帳") == 2 and d.has(ns, "刪除這次還款", True), [n.text for n in ns if n.text][:30])
    f.rec_bill()
    ns = d.shot("點一筆：這一筆帳")
    d.check("視窗寫我欠 Amy 多少、這次還款，可以刪除這筆還款", d.has(ns, "這筆我欠誰", True) and any(n.text.startswith("Amy ") for n in ns)
            and d.has(ns, "這次還款", True) and d.has(ns, "修改這筆帳", True), [n.text for n in ns if n.text][:30])
    d.tap_text("刪除這筆還款", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("刪掉一筆還款")
    d.check("刪掉一筆還款後欠得比較多（$800 或 $2,300）", d.has(ns, "$800", True) or d.has(ns, "$2,300", True), [n.text for n in ns if "$" in n.text][:10])


@case(D, "還款：多還了算還清，多出來的加在最後一筆的支出上", visual=True)
def t_debt_repay_over():
    d.fresh(debt_seed().json())
    open_reimb_debt_home()
    open_repay("Amy")
    d.fill(d.edits()[0], "2900")
    d.hide_ime()
    ns = d.shot("還了 2900")
    d.check("顯示「比勾選的多 $100」", any(n.text.startswith("比勾選的多 $100") for n in ns), [n.text for n in ns if n.text][:25])
    d.tap_text("確認還款", exact=False)
    d.time.sleep(1.5)
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("首頁")
    d.check("本月支出 $2,900", value_below(ns, "本月支出") == "$2,900", value_below(ns, "本月支出"))
    d.check("沒有報銷／欠款提醒", not any(n.text.startswith("報銷／欠款") for n in ns))


@case(D, "外幣欠款：記一筆預估、欠款填外幣，用台幣還填實際金額，支出改成實際", visual=True)
def t_debt_foreign():
    d.fresh(empty_seed().json())
    f.open_add()
    f.chip_scroll("外幣", "今天")
    d.wait_text("外幣消費", timeout=10)
    d.time.sleep(0.8)
    fill_dialog(["12000", "0.22"])
    d.tap_text("確定", exact=True)
    d.time.sleep(1)
    open_debt_tab("Ken")
    ns = d.shot("外幣欠款：Ken")
    d.check("欠款金額用外幣輸入，自動填滿 12000", "12,000" in [e.text for e in d.edits()], [e.text for e in d.edits()])
    d.tap_text("完成", exact=True)
    d.time.sleep(1)
    ns = d.shot("設了外幣欠款")
    d.check("下面寫「¥12,000 @ 0.22（預估，還款時填實際台幣）」", d.has(ns, "¥12,000 @ 0.22（預估，還款時填實際台幣）", True), [n.text for n in ns if "¥" in n.text])
    f.save_edit()
    d.time.sleep(1)
    ns = d.shot("首頁")
    d.check("明細標「還沒付・欠 Ken」，不是「待請款」", d.has(ns, "還沒付・欠 Ken", True) and not d.has(ns, "待請款", False), [n.text for n in ns if n.text][:25])
    open_reimb_debt_home()
    open_repay("Ken")
    ed = d.edits()
    d.check("有「還了多少外幣」與「實際扣掉的台幣」，台幣預設預估 2640", len(ed) >= 2 and ed[0].text == "12,000" and ed[1].text == "2,640", [e.text for e in ed])
    d.fill(ed[1], "2700")
    d.hide_ime()
    ns = d.shot("實際 2700")
    d.check("寫「預估 NT$2,640 → 實際 NT$2,700，多 NT$60」", any("實際 NT$2,700" in n.text and "多 NT$60" in n.text for n in ns), [n.text for n in ns if "預估" in n.text])
    d.tap_text("確認還款", exact=False)
    d.time.sleep(1.5)
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("還款後首頁")
    d.check("本月支出改成實際的 NT$2,700", d.has(ns, "NT$2,700", True), [n.text for n in ns if "$" in n.text][:12])
    d.check("提醒消失", not any(n.text.startswith("報銷／欠款") for n in ns))


@case(D, "報銷和欠款同一筆：我付 100、欠 A、B 各 100、報銷 C、D 各 150；粗體實際支出 $0、灰色總額 300", visual=True)
def t_debt_and_reimb_together():
    d.fresh(empty_seed().json())
    f.open_add()
    f.keypad("300")
    f.chip_scroll("報銷", "今天")
    d.wait_text("這筆的報銷／欠款", timeout=10)
    d.time.sleep(0.6)
    # 報銷：C、D 各 150
    ed = d.edits()
    d.fill(ed[0], "C")
    d.hide_ime()
    d.fill(d.edits()[1], "150")
    d.hide_ime()
    d.tap_text("＋ 加一個人", exact=False)
    d.time.sleep(0.6)
    d.fill(d.edits()[2], "D")
    d.hide_ime()
    d.fill(d.edits()[3], "150")
    d.hide_ime()
    # 欠款：A、B 各 100
    d.tap_text("欠款", exact=True)
    d.time.sleep(0.6)
    d.fill(d.edits()[0], "A")
    d.hide_ime()
    d.fill(d.edits()[1], "100")
    d.hide_ime()
    d.tap_text("＋ 加一個人", exact=False)
    d.time.sleep(0.6)
    d.fill(d.edits()[2], "B")
    d.hide_ime()
    d.fill(d.edits()[3], "100")
    d.hide_ime()
    ns = d.shot("報銷 2 人、欠款 2 人")
    d.check("下方摘要的比例：誰付的「我 33%・別人 67%」、誰負擔「我 0%・報銷 100%」",
            all(d.has(ns, t, True) for t in ("報銷 2 人", "欠款 2 人", "我 33%・別人 67%", "我 0%・報銷 100%")), [n.text for n in ns if n.text][:30])
    d.tap_text("點一下展開完整四行", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("展開完整四行")
    d.check("摘要：我付 $100、別人先付 $200、可報銷 $300、自己負擔 $0",
            d.has(ns, "$100", True) and d.has(ns, "$200", True) and d.has(ns, "$300", True), [n.text for n in ns if n.text][:30])
    d.tap_text("完成", exact=True)
    d.time.sleep(1)
    ns = d.shot("回到記一筆")
    d.check("按鈕寫「待報銷 $300＋欠 $200」", d.has(ns, "待報銷 $300＋欠 $200", True), [n.text for n in ns if "報銷" in n.text])
    f.save_edit()
    d.time.sleep(1)
    ns = d.shot("首頁")
    d.check("粗體 -$0、灰色總額 300（放不下時寫「總額 300」）", d.has(ns, "-$0", True) and (d.has(ns, "300", True) or d.has(ns, "總額 300", True)), [n.text for n in ns if "$" in n.text or "300" in n.text][:20])
    d.check("小字：我付 $100（現金）・欠 A、B 共 $200・報銷 C、D 共 $300", d.has(ns, "我付 $100（現金）・欠 A、B 共 $200・報銷 C、D 共 $300", True), [n.text for n in ns if "我付" in n.text])
    d.check("本月支出 $0", value_below(ns, "本月支出") == "$0", value_below(ns, "本月支出"))
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金只扣 $100：$900", d.has(ns, "$900", True), [n.text for n in ns if "$" in n.text][:12])


@case(D, "互相抵銷：同一個人他欠我、我也欠他，抵掉較小的一邊，不動帳戶", visual=True)
def t_debt_offset():
    s = debt_seed()
    t = s.expense(0, 1000, S.C_LUNCH, note="午餐")
    t.update(reimb=1, reimbAmount=1000, reimbItems=[S.reimb_item("Amy", 1000)])
    d.fresh(s.json())
    open_reimb_debt_home()
    ns = d.shot("總覽：Amy 兩個方向都有")
    d.check("Amy 淨欠 $1,800，有「互相抵銷」", d.has(ns, "$1,800", True) and d.has(ns, "互相抵銷", True), [n.text for n in ns if n.text][:30])
    d.tap_text("互相抵銷", exact=True)
    d.wait_text("這次抵銷", timeout=10)
    d.time.sleep(0.6)
    ns = d.shot("抵銷頁")
    d.check("這次抵銷 $1,000（取兩邊較小的）", d.has(ns, "$1,000", True), [n.text for n in ns if "$" in n.text][:10])
    d.tap_text("確認抵銷", exact=False)
    d.time.sleep(1.5)
    ns = d.shot("抵銷後的總覽")
    d.check("Amy 淨欠 $1,800 不變", d.has(ns, "$1,800", True), [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("首頁")
    d.check("明細有「互相抵銷・Amy」", d.has(ns, "互相抵銷・Amy", True), [n.text for n in ns if n.text][:30])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("帳戶都沒動：銀行 $50,000、現金 $0（午餐 1000 是現金付的）", d.has(ns, "$50,000", True) and d.has(ns, "$0", True), [n.text for n in ns if "$" in n.text][:12])


def debt_multi_seed():
    """欠 Ken 兩種幣別：台幣晚餐 800、日圓拉麵 ¥12,000（預估 0.22 → 2,640）"""
    s = empty_seed()
    t = s.expense(0, 800, S.C_DINNER, acc=None, note="晚餐")
    t.update(debtItems=[dict(who="Ken", amount=800, units=0, done=False, pays=[])], debtSelf=0)
    t = s.expense(0, 2640, S.C_FOOD, acc=None, note="ramen")
    t.update(fxSpendAmount=12000, fxSpendCur="JPY", debtItems=[dict(who="Ken", amount=2640, units=12000, done=False, pays=[])], debtSelf=0)
    return s


@case(D, "還款：一頁還完台幣和外幣，每種幣別一區，一顆確認一起還", visual=True)
def t_debt_repay_multi_currency():
    d.fresh(debt_multi_seed().json())
    open_reimb_debt_home()
    ns = d.shot("總覽：Ken 只有一顆「還款」")
    d.check("Ken 的卡片只有一顆「還款」（沒有「還款（JPY）」）", d.has(ns, "還款", True) and not any(n.text.startswith("還款（") or n.text == "還款 JPY" for n in ns), [n.text for n in ns if "還款" in n.text])
    d.check("卡片的欠款寫「我欠Ken NT$800＋¥12,000（約 NT$3,440・共 2 筆）」、細 bar「已還 0%」", d.has(ns, "我欠Ken NT$800＋¥12,000（約 NT$3,440・共 2 筆）", True) and d.has(ns, "已還 0%", True), [n.text for n in ns if "欠" in n.text or "%" in n.text])
    open_repay("Ken")
    ns = d.shot("還款頁：台幣、日圓各一區")
    d.check("總結一行一種幣別：台幣 NT$800、日圓 ¥12,000（約 NT$2,640）",
            d.has(ns, "台幣", True) and d.has(ns, "日圓 JPY", True) and any("¥12,000（約 NT$2,640" in n.text for n in ns), [n.text for n in ns if n.text][:30])
    d.check("台幣區金額預設 800", d.edits() and d.edits()[0].text == "800", [e.text for e in d.edits()])
    btn = next((n.text for n in ns if n.text.startswith("確認還款")), "")
    d.check("按鈕寫「確認還款 NT$800＋¥12,000」", "800" in btn and "＋¥12,000" in btn, btn)
    for _ in range(4):
        if d.has(d.nodes(), "實際扣掉的台幣", False) and len(d.edits()) >= 2 and d.edits()[-1].text == "2640":
            break
        d.swipe(540, 1500, 540, 700, 600)
        d.time.sleep(0.6)
    ed = d.edits()
    d.check("日圓區：還了 12000，實際扣掉的台幣預設 2640", len(ed) >= 2 and ed[-2].text == "12,000" and ed[-1].text == "2,640", [e.text for e in ed])
    d.fill(ed[-1], "2700")
    d.hide_ime()
    d.tap_text("確認還款", exact=False)
    d.time.sleep(1.5)
    ns = d.shot("還款之後（回到總覽）")
    d.check("兩種都還清：總覽沒有 Ken", not d.has(ns, "Ken", True) and d.has(ns, "沒有待報銷或欠款", False), [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("首頁")
    d.check("本月支出 NT$3,500（800＋實際 2,700）", d.has(ns, "NT$3,500", True), [n.text for n in ns if "$" in n.text][:12])
    d.check("提醒消失", not any(n.text.startswith("報銷／欠款") for n in ns))


@case(D, "互相抵銷：外幣欠款也可以抵，匯率先帶預估、改日圓匯率跟著變，紀錄寫抵掉多少日圓", visual=True)
def t_debt_offset_foreign():
    s = empty_seed()
    t = s.expense(0, 1000, S.C_LUNCH, note="午餐")
    t.update(reimb=1, reimbAmount=1000, reimbItems=[S.reimb_item("Ken", 1000)])
    t = s.expense(0, 2640, S.C_FOOD, acc=None, note="ramen")
    t.update(fxSpendAmount=12000, fxSpendCur="JPY", debtItems=[dict(who="Ken", amount=2640, units=12000, done=False, pays=[])], debtSelf=0)
    d.fresh(s.json())
    open_reimb_debt_home()
    ns = d.shot("總覽：Ken 他欠我台幣、我欠他日圓")
    d.check("Ken 的卡片有「互相抵銷」（外幣欠款也可以抵）", d.has(ns, "互相抵銷", True), [n.text for n in ns if n.text][:30])
    d.tap_text("互相抵銷", exact=True)
    d.wait_text("這次抵銷", timeout=10)
    d.time.sleep(0.8)
    for _ in range(3):
        if len(d.edits()) >= 2:
            break
        d.swipe(540, 1500, 540, 800, 600)
        d.time.sleep(0.6)
    ns = d.shot("抵銷頁：日圓欠款抵掉多少")
    ed = d.edits()
    d.check("這次抵銷 1,000；出現「日圓欠款：這次抵掉多少」", any(n.text.endswith("1,000") for n in ns) and d.has(ns, "日圓欠款：這次抵掉多少", True), [n.text for n in ns if n.text][:30])
    d.check("匯率預設 0.22、抵掉的日圓預設 4545", len(ed) >= 2 and ed[-2].text == "0.22" and ed[-1].text == "4,545", [e.text for e in ed])
    d.fill(ed[-1], "4500")
    d.hide_ime()
    d.time.sleep(0.5)
    ed = d.edits()
    d.check("改填 4500：匯率跟著變成 0.2222", len(ed) >= 2 and ed[-2].text == "0.2222", [e.text for e in ed])
    d.tap_text("確認抵銷", exact=False)
    d.time.sleep(1.5)
    ns = d.shot("抵銷後的總覽")
    d.check("Ken 還欠 ¥7,500（約 1,650）：淨欠 1,650", any(n.text.endswith("1,650") for n in ns), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text == "Ken", 10, "Ken"))
    f.person_page()
    f.person_tab("紀錄")
    ns = d.shot("Ken 的頁面（紀錄）")
    d.check("紀錄「和 Ken 抵銷」1,000、小字寫「抵掉 ¥4,500」", d.has(ns, "和 Ken 抵銷", True) and any("1,000" in n.text for n in ns) and any("抵掉 ¥4,500" in n.text for n in ns), [n.text for n in ns if n.text][:40])
    d.check("欠款（日圓）已還 38%、還欠 ¥7,500", d.has(ns, "欠款（日圓）", True) and d.has(ns, "已還 38%", True) and d.has(ns, "¥7,500", True), [n.text for n in ns if n.text][:30])


def _narrow_seed():
    """一筆 34,483 的高鐵：全部欠 Ken、待報銷 Amy 30,170 → 實際支出 4,313"""
    s = empty_seed()
    t = s.expense(0, 34483, S.C_HSR, acc=None, note="rental")
    t.update(debtItems=[dict(who="Ken", amount=34483, units=0, done=False, pays=[])], debtSelf=0,
             reimb=1, reimbAmount=30170, reimbItems=[S.reimb_item("Amy", 30170)])
    return s


@case(D, "明細列：畫面變窄時標籤自動縮短（完整 → 拿掉金額、總額移到金額下面 → 標籤移到下一行）", visual=True)
def t_row_narrow_tags():
    d.fresh(_narrow_seed().json())
    try:
        # 約 576dp：寬，標籤寫完整、灰色總額在粗體旁邊
        d.sh("wm density 300")
        d.time.sleep(3)
        ns = d.shot("寬（約 576dp）")
        d.check("寬：標籤寫完整「還沒付・欠 Ken」「待報銷 $30,170」、灰色 34,483",
                d.has(ns, "還沒付・欠 Ken", True) and d.has(ns, "待報銷 $30,170", True) and d.has(ns, "34,483", True), [n.text for n in ns if n.text][:30])
        # 約 393dp：一般手機，標籤拿掉金額、總額移到金額下面
        d.sh("wm density 440")
        d.time.sleep(3)
        ns = d.shot("一般（約 393dp）")
        title = next((n for n in ns if "高鐵" in n.text), None)
        tag = d.first(ns, "待報銷", True)
        d.check("一般：標籤縮成「欠 Ken」「待報銷」，在標題同一行；寫「總額 34,483」",
                d.has(ns, "欠 Ken", True) and tag is not None and title is not None and abs(tag.cy - title.cy) < 30 and d.has(ns, "總額 34,483", True),
                [(n.text, n.cy) for n in ns if n.text][:30])
        # 約 288dp：很窄，標籤移到小字下面那一行
        d.sh("wm density 600")
        d.time.sleep(3)
        # 很窄時上面的摘要變高，那一筆可能在畫面外：往下捲到看得到
        for _ in range(4):
            if any(n.text.startswith("我付") for n in d.nodes()):
                break
            d.swipe(540, 1700, 540, 900, 600)
            d.time.sleep(0.8)
        ns = d.shot("很窄（約 288dp）")
        info = next((n for n in ns if n.text.startswith("我付")), None)
        tag = d.first(ns, "待報銷", True)
        title = next((n for n in ns if "交通" in n.text), None)
        d.check("很窄：標籤移到下面（在「我付…」那行下面），標題至少看得到「交通」",
                tag is not None and info is not None and tag.cy > info.cy and title is not None, [(n.text, n.cy) for n in ns if n.text][:30])
        d.check("標籤不會直的一個字一個字排（高度不超過一行）", tag is not None and (tag.y2 - tag.y1) < 2.2 * max(1, (info.y2 - info.y1) if info else 40), (tag.y1, tag.y2) if tag else None)
        d.check("粗體實際支出 -$4,313 還在", d.has(ns, "-$4,313", True), [n.text for n in ns if "$" in n.text][:10])
    finally:
        d.small_screen(False)


@case(D, "報銷／欠款人頁：點帳單進記一筆修改那筆帳，返回或存好都回到這個人的頁面", visual=True)
def t_person_bill_opens_edit():
    s = empty_seed()
    t = s.expense(0, 1000, S.C_LUNCH, note="team lunch")
    t.update(reimb=1, reimbAmount=1000, reimbItems=[S.reimb_item("Amy", 1000)])
    t = s.expense(0, 800, S.C_DINNER, acc=None, note="dinner")
    t.update(debtItems=[dict(who="Amy", amount=800, units=0, done=False, pays=[])], debtSelf=0)
    d.fresh(s.json())
    open_reimb_debt_home()
    f.tap_person("Amy")
    f.person_page()
    d.tap(d.wait(lambda n: n.text.startswith("team lunch"), 10, "team lunch 那張卡片"))
    d.time.sleep(1.5)
    ns = d.shot("點報銷的帳單：進記一筆")
    d.check("進到記一筆修改那筆（看得到備註 team lunch 和「完成」）", d.has(ns, "team lunch", True) and d.has(ns, "完成", True) and not d.has(ns, "Amy欠我 1", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1.2)
    ns = d.shot("返回")
    d.check("返回後停在 Amy 的頁面（不是總覽）", d.has(ns, "Amy欠我 1", True) and not d.has(ns, "依對象", True), [n.text for n in ns if n.text][:30])
    f.person_tab("我欠")
    d.tap(d.wait(lambda n: n.text.startswith("dinner"), 10, "dinner 那張卡片"))
    d.time.sleep(1.5)
    ns = d.shot("點欠款的帳單：進記一筆")
    d.check("欠款的帳單也可以點進記一筆（備註 dinner）", d.has(ns, "dinner", True) and d.has(ns, "完成", True), [n.text for n in ns if n.text][:30])
    c = [n for n in d.nodes() if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.time.sleep(1.5)
    ns = d.shot("按完成")
    d.check("存好後也回到 Amy 的頁面（還在我欠 Amy 分頁）", d.has(ns, "我欠Amy 1", True) and any(n.text.startswith("dinner") for n in ns), [n.text for n in ns if n.text][:30])


@case(D, "抓價結果：價格變動很大的用警示色列出，成功的只列市值最大的 3 檔、其他可以展開", visual=True)
def t_fetch_report_compact():
    # 這個用例會真的連 Yahoo Finance，雲端沒有網路時會失敗
    s = empty_seed(invest=True)
    # 0050 上次記的價格是 1.00，抓到的一定差超過 30%：要出現在「價格變動很大」
    s.trade(-10, "0050", True, 10, 1, 0, "ETF", market="TW")
    s.price("0050", -5, 1.0)
    # 另外 4 檔沒有記過價格：只列市值最大的 3 檔，其他收起來
    for i, sym in enumerate(("2330", "2317", "2454", "0056")):
        s.trade(-10, sym, True, 100 * (4 - i), 10, 0, sym, market="TW")
    d.fresh(s.json())
    open_account("測試證券")
    d.tap_text("抓最新價格", exact=True)
    d.wait_text("上網抓最新價格？", timeout=10)
    d.tap_text("開啟並抓價", exact=True)
    d.wait_text("抓價結果", timeout=90)
    d.time.sleep(1)
    ns = d.shot("抓價結果")
    d.check("「價格變動很大 1 檔（請確認）」列出 0050，寫上次的價格", d.has(ns, "價格變動很大 1 檔（請確認）", True) and any(n.text.startswith("上次 ") and "1.00 →" in n.text for n in ns), [n.text for n in ns if n.text][:30])
    d.check("其他 4 檔只列 3 檔，有「還有 1 檔　全部列出」", d.has(ns, "其他 4 檔都更新了", True) and any(n.text.startswith("還有 1 檔") for n in ns), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text.startswith("還有 1 檔"), 5, "全部列出"))
    d.time.sleep(0.8)
    ns = d.shot("全部列出")
    d.check("展開後 4 檔都看得到（含市值最小的 0056）", d.has(ns, "0056 0056", True) and not any(n.text.startswith("還有 ") for n in ns), [n.text for n in ns if n.text][:30])


@case(D, "趨勢：長按存錢曲線、收支長條圖顯示那個月的數字，點其他地方才收起來", visual=True)
def t_trend_long_press():
    import re
    d.fresh(f.base_seed())
    f.tab("統計")
    d.time.sleep(2)
    d.tap_text("趨勢", exact=True)
    d.time.sleep(2)
    ns = d.nodes()
    title = d.first(ns, "存錢趨勢", True)
    legend = d.first(ns, " 累積存款", True) or next((n for n in ns if n.text.strip() == "累積存款"), None)
    y = (title.cy + legend.cy) // 2 + 30
    d.swipe(880, y, 880, y, 900)      # 長按最右邊（最近的那個月）
    d.time.sleep(0.8)
    ns = d.shot("長按存錢曲線")
    d.check("跳出資訊框：年月、每月結餘、累積存款",
            any(re.fullmatch(r"\d{4} 年 \d{1,2} 月", n.text) for n in ns) and d.has(ns, "每月結餘", True) and d.has(ns, "累積存款", True), [n.text for n in ns if n.text][:40])
    d.time.sleep(1.5)
    ns = d.nodes()
    d.check("放開手指後資訊框還在", d.has(ns, "每月結餘", True), [n.text for n in ns if n.text][:30])
    d.tap(d.first(ns, "存錢趨勢", True))
    d.time.sleep(0.8)
    ns = d.shot("點其他地方")
    d.check("點其他地方後資訊框收起來", not d.has(ns, "每月結餘", True), [n.text for n in ns if n.text][:30])
    # 收支長條圖
    for _ in range(3):
        ns = d.nodes()
        bt = next((n for n in ns if n.text.startswith("近 ") and n.text.endswith("個月收支")), None)
        if bt is not None and bt.cy < 1300:
            break
        d.swipe(540, 1700, 540, 1100, 600)
        d.time.sleep(0.8)
    ns = d.nodes()
    bt = next(n for n in ns if n.text.startswith("近 ") and n.text.endswith("個月收支"))
    lg = min((n for n in ns if n.text.strip() == "收入" and n.cy > bt.cy), key=lambda n: n.cy)
    y = (bt.cy + lg.cy) // 2 + 20
    d.swipe(880, y, 880, y, 900)
    d.time.sleep(0.8)
    ns = d.shot("長按收支長條圖")
    d.check("長條圖的資訊框：年月、收入、支出、結餘",
            any(re.fullmatch(r"\d{4} 年 \d{1,2} 月", n.text) for n in ns) and d.has(ns, "結餘", True) and sum(1 for n in ns if n.text == "支出") >= 1, [n.text for n in ns if n.text][:40])


def card_menu(ns, title):
    """卡片標題旁邊的 •••（同一列、在標題右邊）"""
    t = d.first(ns, title, True)
    if t is None:
        return None
    ms = [n for n in ns if n.desc == "卡片選單" and abs(n.cy - t.cy) < 60 and n.cx > t.cx]
    return min(ms, key=lambda n: n.cx - t.cx) if ms else None


def open_card_menu(title, item, settle=1.2):
    m = card_menu(d.nodes(), title)
    d.check(f"「{title}」右上角有 •••", m is not None)
    if m is None:
        return False
    d.tap(m)
    d.time.sleep(0.8)
    d.tap_text(item, exact=True)
    d.time.sleep(settle)
    return True


@case(D, "統計頁卡片：••• 隱藏這張可以復原；調整排版改半排、隱藏分類、再加回來、恢復預設", visual=True)
def t_stat_cards_menu():
    d.fresh(f.base_seed())
    f.tab("統計")
    d.time.sleep(2)
    ns = d.shot("統計：月（預設排版）")
    d.check("最上面一張是「收支」卡片，下面是分類（依分類／依標籤在卡片裡）",
            d.has(ns, "收支", True) and d.has(ns, "依分類", True) and d.first(ns, "收支", True).cy < d.first(ns, "依分類", True).cy, [n.text for n in ns if n.text][:30])
    # ••• 隱藏這張 → 復原
    open_card_menu("收支", "隱藏這張", settle=0.2)   # 提示只停 4 秒：馬上讀、馬上點復原
    ns = d.nodes()
    gone = not d.has(ns, "收支", True)
    msg = d.has(ns, "已隱藏「收支」", True)
    undo = d.first(ns, "復原", True)    # 提示只停 4 秒：用同一次讀到的位置馬上點
    if undo:
        d.tap(undo)
        d.time.sleep(1.2)
    d.check("按「隱藏這張」後收支卡片不見，跳「已隱藏「收支」」", gone and msg, [n.text for n in ns if n.text][:20])
    ns = d.shot("按復原")
    d.check("按復原後收支卡片回來", d.has(ns, "收支", True))
    # 調整排版
    open_card_menu("收支", "調整排版…")
    ns = d.shot("調整排版：月・年・區間")
    d.check("進到「調整排版・月・年・區間」，有 3 張卡片和隱藏區", d.has(ns, "調整排版・月・年・區間", True) and d.has(ns, "分類（圓環圖＋清單）", True)
            and d.has(ns, "每月收支（只有年）", True) and d.has(ns, "隱藏的卡片（0）", True), [n.text for n in ns if n.text][:30])
    open_card_menu("收支", "半排")
    ns = d.shot("收支改半排")
    sum_ = d.first(ns, "收支", True)
    d.check("改半排後右邊出現「空位」", d.has(ns, "空位", True) and sum_ is not None and d.first(ns, "空位", True).cx > sum_.cx, [n.text for n in ns if n.text][:30])
    open_card_menu("分類（圓環圖＋清單）", "隱藏")
    ns = d.shot("隱藏分類")
    d.check("分類放進「隱藏的卡片（1）」，有「＋ 顯示」", d.has(ns, "隱藏的卡片（1）", True) and d.has(ns, "＋ 顯示", True))
    d.tap_text("完成", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("回統計頁：收支半排、分類隱藏")
    sum_ = d.first(ns, "收支", True)
    w = d._screen()[0] if hasattr(d, "_screen") else 1080
    d.check("統計頁上收支在左半邊、分類不見了", sum_ is not None and sum_.cx < w * 0.5 and not d.has(ns, "依分類", True), [n.text for n in ns if n.text][:30])
    d.check("統計頁上不顯示「有 N 張卡片隱藏中」", not any("隱藏中" in n.text for n in ns))
    # 再進去把分類加回來
    open_card_menu("收支", "調整排版…")
    d.tap_text("＋ 顯示", exact=True)
    d.time.sleep(1)
    ns = d.shot("分類加回最下面")
    cat, yb = d.first(ns, "分類（圓環圖＋清單）", True), d.first(ns, "每月收支（只有年）", True)
    d.check("分類加回來、放在最下面", cat is not None and yb is not None and cat.cy > yb.cy and d.has(ns, "隱藏的卡片（0）", True))
    d.tap_text("恢復預設", exact=True)
    d.time.sleep(1)
    ns = d.shot("恢復預設")
    cat, yb, s2 = d.first(ns, "分類（圓環圖＋清單）", True), d.first(ns, "每月收支（只有年）", True), d.first(ns, "收支", True)
    d.check("恢復預設：收支、分類、每月收支，沒有空位", bool(cat and yb and s2) and s2.cy < cat.cy < yb.cy and not d.has(ns, "空位", True), [n.text for n in ns if n.text][:30])


@case(D, "調整排版：長按拖曳卡片換位置、拖進隱藏區；趨勢的「這個月存下」預設隱藏", visual=True)
def t_stat_cards_drag():
    d.fresh(f.base_seed())
    f.tab("統計")
    d.time.sleep(2)
    d.tap_text("趨勢", exact=True)
    d.time.sleep(2)
    ns = d.nodes()
    d.check("趨勢預設沒有「這個月存下」", not d.has(ns, "這個月存下", True))
    open_card_menu("存錢趨勢", "調整排版…")
    ns = d.shot("調整排版：趨勢")
    d.check("「這個月存下」在隱藏區", d.has(ns, "調整排版・趨勢", True) and d.has(ns, "隱藏的卡片（1）", True) and d.has(ns, "這個月存下", True), [n.text for n in ns if n.text][:30])
    # 存錢趨勢拖到每月明細下面
    sv, mo = d.first(ns, "存錢趨勢", True), d.first(ns, "每月明細", True)
    d.drag_long(sv.cx, sv.cy, mo.cx, mo.cy + 70)
    ns = d.shot("存錢趨勢拖到最下面")
    sv, mo = d.first(ns, "存錢趨勢", True), d.first(ns, "每月明細", True)
    d.check("存錢趨勢排到每月明細下面", bool(sv and mo) and sv.cy > mo.cy, (sv, mo))
    # 近幾個月收支拖進隱藏區
    bars, hid = d.first(ns, "近幾個月收支", True), d.first(ns, "隱藏的卡片（1）", True)
    d.drag_long(bars.cx, bars.cy, hid.cx, hid.cy)
    ns = d.shot("拖進隱藏區")
    d.check("近幾個月收支被拖進隱藏區", d.has(ns, "隱藏的卡片（2）", True), [n.text for n in ns if n.text][:30])
    # 這個月存下加回來
    rows = [n for n in ns if n.text == "＋ 顯示"]
    saved = d.first(ns, "這個月存下", True)
    btn = min(rows, key=lambda n: abs(n.cy - saved.cy)) if rows and saved else None
    if btn:
        d.tap(btn)
        d.time.sleep(1)
    d.tap_text("完成", exact=True)
    d.time.sleep(1.5)
    d.shot("回趨勢頁")
    # 卡片比較多（中間有分類走勢），一個畫面放不下：往下捲，記下卡片標題出現的順序
    titles = ("總資產", "分類走勢", "每月明細", "存錢趨勢", "這個月存下")
    seen, bars_seen = [], False
    for _ in range(6):
        ns = d.nodes()
        bars_seen = bars_seen or any(n.text.startswith("近 ") and n.text.endswith("個月收支") for n in ns)
        for n in sorted(ns, key=lambda n: n.cy):
            if n.text in titles and n.text not in seen:
                seen.append(n.text)
        if "這個月存下" in seen:
            break
        d.swipe(540, 1700, 540, 1000, 500)
    d.check("趨勢頁：沒有近幾個月收支、每月明細在存錢趨勢上面",
            not bars_seen and "每月明細" in seen and "存錢趨勢" in seen and seen.index("每月明細") < seen.index("存錢趨勢"), seen)
    ns = d.shot("最下面是這個月存下")
    d.check("加回來的「這個月存下」在最下面", d.has(ns, "這個月存下", True))


def asset_seed():
    """初始：現金 1,000、測試銀行 50,000；兩個多月前收入 20,000、一個多月前支出 3,000、今天支出 1,000（都是銀行）→ 現在 67,000，上個月底 68,000"""
    s = S.Seed(f.today())
    s.income(-65, 20000, acc=S.BANK, note="bonus")
    s.expense(-35, 3000, S.C_SHOP, acc=S.BANK, note="shoes")
    s.expense(0, 1000, S.C_FOOD, acc=S.BANK, note="dinner")
    return s.json()


@case(D, "總資產：帳戶頁卡片有小折線和比上個月，點進去看組成、長按堆疊柱、變化的原因跟著換月份", visual=True)
def t_asset_page():
    import re
    d.fresh(asset_seed())
    f.tab("帳戶")
    d.time.sleep(2)
    ns = d.shot("帳戶頁總資產卡片")
    d.check("總資產卡片：$67,000、比上個月 -$1,000、右上角「近 12 個月 ›」",
            d.has(ns, "$67,000", True) and d.has(ns, "比上個月 -$1,000", True) and d.has(ns, "近 12 個月 ›", True), [n.text for n in ns if n.text][:20])
    d.tap_text("總資產", exact=True)
    d.time.sleep(2)
    ns = d.shot("總資產頁")
    d.check("總資產頁有：現在的組成、總資產變化、變化的原因；投資佔資產的比例預設隱藏",
            d.has(ns, "現在的組成", True) and d.has(ns, "總資產變化", True) and any(n.text.endswith("月變化的原因") for n in ns)
            and not d.has(ns, "投資佔資產的比例", True), [n.text for n in ns if n.text][:30])
    d.check("組成：現金銀行 $67,000・100%", d.has(ns, " 現金銀行 $67,000・100%", True) or d.has(ns, "現金銀行 $67,000・100%", False), [n.text for n in ns if "現金銀行" in n.text])
    m = f.today().month
    d.check(f"{m} 月變化的原因 -$1,000，收入－支出 -$1,000",
            d.has(ns, f"{m} 月變化的原因", True) and sum(1 for n in ns if n.text == "-$1,000") >= 2, [n.text for n in ns if n.text][:30])
    # 長按堆疊柱倒數第二根（上個月）
    title = d.first(ns, "總資產變化", True)
    leg = next((n for n in ns if n.text.strip() == "負債" and n.cy > title.cy), None)
    w = d._screen()[0]
    left, right = int(w * 32 / 411), int(w * (411 - 32) / 411)
    slot = (right - left) / 12
    x = int(left + slot * 10.5)
    y = (title.cy + leg.cy) // 2 + 40
    d.swipe(x, y, x, y, 900)
    d.time.sleep(1)
    ns = d.shot("長按上個月")
    last = (f.today().replace(day=1) - S.datetime.timedelta(days=1))
    d.check(f"資訊框：{last.year} 年 {last.month} 月、現金銀行、負債、總資產",
            d.has(ns, f"{last.year} 年 {last.month} 月", True) and d.has(ns, "總資產", True) and d.has(ns, "$68,000", True), [n.text for n in ns if n.text][:40])
    d.check(f"變化的原因換成 {last.month} 月", d.has(ns, f"{last.month} 月變化的原因", True), [n.text for n in ns if "原因" in n.text])
    d.tap_text("總資產變化", exact=True)
    d.time.sleep(1)
    ns = d.shot("點其他地方，資訊框收起來")
    d.check(f"資訊框收起來後，變化的原因回到 {m} 月", d.has(ns, f"{m} 月變化的原因", True) and not d.has(ns, "$68,000", True), [n.text for n in ns if "原因" in n.text])
    d.tap_text("全部", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("全部")
    first = f.today() - S.datetime.timedelta(days=65)
    d.check(f"切到全部：從第一筆記錄的月份開始（{first.year}/{first.month} ～ …），寫「這段期間多了」",
            any(n.text.startswith(f"{first.year}/{first.month} ～ ") for n in ns) and any(n.text.startswith("這段期間") for n in ns), [n.text for n in ns if n.text][:30])
    d.check("月份標籤只寫「N月」，沒有 26/5 這種寫法", not any(re.fullmatch(r"\d{2}/\d{1,2}", n.text) for n in ns), [n.text for n in ns if "/" in n.text])


@case(D, "總資產：趨勢頁的總資產捷徑卡片點進總資產頁；總資產頁也可以調整排版", visual=True)
def t_asset_shortcut():
    d.fresh(asset_seed())
    f.tab("統計")
    d.time.sleep(2)
    d.tap_text("趨勢", exact=True)
    d.time.sleep(2)
    ns = d.shot("趨勢：總資產捷徑")
    d.check("趨勢最上面是總資產卡片：$67,000、比上個月 -$1,000、看變化 ›",
            d.has(ns, "$67,000", True) and d.has(ns, "比上個月 -$1,000", True) and d.has(ns, "看變化 ›", True), [n.text for n in ns if n.text][:20])
    d.tap_text("看變化 ›", exact=True)
    d.time.sleep(2)
    ns = d.nodes()
    d.check("進到總資產頁", d.has(ns, "現在的組成", True))
    open_card_menu("現在的組成", "調整排版…")
    ns = d.shot("調整排版：總資產")
    d.check("調整排版・總資產：投資佔資產的比例在隱藏區", d.has(ns, "調整排版・總資產", True) and d.has(ns, "隱藏的卡片（1）", True) and d.has(ns, "投資佔資產的比例", True))
    d.tap_text("＋ 顯示", exact=True)
    d.time.sleep(1)
    d.tap_text("完成", exact=True)
    d.time.sleep(1.5)
    for _ in range(4):
        if d.has(d.nodes(), "投資佔資產的比例", True):
            break
        d.swipe(540, 1700, 540, 900, 500)
    ns = d.shot("加回投資佔資產的比例")
    d.check("總資產頁最下面多了「投資佔資產的比例」", d.has(ns, "投資佔資產的比例", True))


def tip_node(ns):
    """本月重點對話框裡的那一句（吉祥物名字下面、最長的那段字）"""
    title = next((n for n in ns if n.text in ("本月重點", "這段期間的重點")), None)
    if title is None:
        return None
    cand = [n for n in ns if n.cy > title.cy and n.cy < title.cy + 450 and len(n.text) >= 8 and n.text not in ("本月重點", "這段期間的重點")]
    return min(cand, key=lambda n: n.cy) if cand else None


@case(D, "本月重點：吉祥物一次講一句，預算固定第一句；左右滑、點對話框換句子；年沒有、區間寫這段期間", visual=True)
def t_tips():
    s = S.Seed(f.today(), budget=10000)
    s.expense(0, 1200, S.C_LUNCH, note="lunch")
    s.expense(0, 300, S.C_METRO)
    s.expense(-1 if f.today().day > 1 else 0, 2500, S.C_SHOP, note="shoes")
    s.income(0, 30000, S.C_SALARY, acc=S.BANK)
    d.fresh(s.json())
    f.tab("統計")
    d.time.sleep(2)
    ns = d.shot("本月重點")
    tip = tip_node(ns)
    d.check("最上面是「本月重點」，第一句是預算（有設預算）", d.has(ns, "本月重點", True) and tip is not None and tip.text.startswith("預算"), [n.text for n in ns if n.text][:20])
    d.check("吉祥物名字「小鹿」在對話框上面", d.has(ns, "小鹿", True))
    first = tip.text if tip else ""
    # 往左滑：下一句
    if tip:
        d.swipe(tip.cx + 250, tip.cy, tip.cx - 250, tip.cy, 250)
        d.time.sleep(1)
    ns = d.shot("往左滑")
    t2 = tip_node(ns)
    d.check("往左滑換成另一句", t2 is not None and t2.text != first, (first, t2 and t2.text))
    # 往右滑：回到第一句
    if t2:
        d.swipe(t2.cx - 250, t2.cy, t2.cx + 250, t2.cy, 250)
        d.time.sleep(1)
    t3 = tip_node(d.nodes())
    d.check("往右滑回到第一句", t3 is not None and t3.text == first, t3 and t3.text)
    # 點對話框：下一句
    if t3:
        d.tap(t3)
        d.time.sleep(1)
    t4 = tip_node(d.nodes())
    d.check("點對話框換下一句", t4 is not None and t4.text != first, t4 and t4.text)
    d.tap_text("年", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("年沒有本月重點")
    d.check("切到年沒有本月重點", not d.has(ns, "本月重點", True) and not d.has(ns, "這段期間的重點", True))
    d.tap_text("區間", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("區間")
    d.check("區間寫「這段期間的重點」", d.has(ns, "這段期間的重點", True), [n.text for n in ns if n.text][:20])


@case(D, "常用備註與名字：點備註出現用過 2 次以上的備註，打字篩選、點一下填上；報銷名字打字時列出符合的名字", visual=True)
def t_suggest_notes_names():
    s = S.Seed(f.today())
    for k in range(2):
        s.expense(-1 - k, 120, S.C_LUNCH, note="Lunch Box")
        s.expense(-1 - k, 80, S.C_DRINK, note="Late Coffee")
    s.expense(-3, 50, S.C_LUNCH, note="Lucky")      # 只用過一次：不列
    s.expense(-4, 300, S.C_DINNER, reimb=1, reimb_amount=300, items=[S.reimb_item("Amy", 300)])
    s.expense(-5, 200, S.C_DINNER, reimb=1, reimb_amount=200, items=[S.reimb_item("Amanda", 200)])
    s.expense(-6, 100, S.C_DINNER, reimb=1, reimb_amount=100, items=[S.reimb_item("Bob", 100)])
    d.fresh(s.json())
    f.open_add()
    d.tap_text("備註（選填）", exact=True)
    d.time.sleep(1)
    ns = d.shot("點備註")
    d.check("出現「常用備註」：Lunch Box、Late Coffee；只用過一次的 Lucky 不列",
            d.has(ns, "常用備註", True) and d.has(ns, "Lunch Box", True) and d.has(ns, "Late Coffee", True) and not d.has(ns, "Lucky", True), [n.text for n in ns if n.text][:30])
    d.type_text("lun")
    d.time.sleep(1)
    ns = d.shot("打 lun")
    d.check("打 lun 只剩 Lunch Box", d.has(ns, "Lunch Box", True) and not d.has(ns, "Late Coffee", True), [n.text for n in ns if n.text][:30])
    d.tap_text("Lunch Box", exact=True)
    d.time.sleep(1)
    ns = d.shot("點一下填上")
    d.check("備註填上「Lunch Box」、建議收起來", any(e.text == "Lunch Box" for e in d.edits()) and not d.has(ns, "常用備註", True), [e.text for e in d.edits()])
    # 報銷名字
    f.keypad("600")
    f.chip_scroll("報銷", "新增標籤")
    d.wait_text("這筆的報銷／欠款", timeout=15)
    ed = d.edits()
    d.tap(ed[0])
    d.type_text("am")
    d.time.sleep(1)
    ns = d.shot("名字打 am")
    d.check("名字欄打 am：下面列出 Amy、Amanda，沒有 Bob", d.has(ns, "以前的對象", True) and d.has(ns, "Amy", True) and d.has(ns, "Amanda", True)
            and sum(1 for n in ns if n.text == "Bob") <= 1, [n.text for n in ns if n.text][:40])
    lab = d.first(ns, "以前的對象", True)
    amanda = next((n for n in ns if n.text == "Amanda" and lab and n.cy > lab.cy), None)
    if amanda:
        d.tap(amanda)
        d.time.sleep(1)
    ns = d.shot("點 Amanda")
    d.check("名字填上 Amanda", any(e.text == "Amanda" for e in d.edits()), [e.text for e in d.edits()])


def find_scroll(text, exact=True, tries=4):
    """在畫面（或視窗）裡往下捲找字"""
    for _ in range(tries):
        n = d.first(d.nodes(), text, exact)
        if n is not None and n.cy < 2050:
            return n
        d.swipe(540, 1500, 540, 1000, 500)
    return d.first(d.nodes(), text, exact)


@case(D, "投資帳戶設定買賣預設的扣款帳戶：買進時預設從那個帳戶付款", visual=True)
def t_invest_pay_account():
    d.fresh(empty_seed(invest=True).json())
    open_account("測試證券")
    d.tap_text("買進", exact=True)
    d.wait_text("買進", timeout=10)
    lab = find_scroll("從哪個帳戶付款")
    ns = d.shot("沒設定時的預設")
    d.check("沒設定時預設是常用／第一個台幣帳戶（現金）", lab is not None and d.has(ns, "現金", True), [n.text for n in ns if n.text][-12:])
    d.tap_text("取消", exact=True)
    d.time.sleep(1)
    n = next((x for x in d.nodes() if x.desc == "編輯" or x.text == "編輯"), None)
    d.tap(n)
    d.wait_text("編輯帳戶", timeout=10)
    pick = find_scroll("沒設定（用常用帳戶）")
    ns = d.shot("編輯帳戶：買賣預設的扣款帳戶")
    d.check("投資帳戶有「買賣預設的扣款帳戶」，預設寫「沒設定（用常用帳戶）」", d.has(ns, "買賣預設的扣款帳戶", True) and pick is not None, [n.text for n in ns if n.text][-15:])
    d.tap(pick)
    d.time.sleep(1)
    d.tap_text("測試銀行", exact=True, lowest=True)
    d.time.sleep(1)
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    d.tap_text("買進", exact=True)
    d.wait_text("買進", timeout=10)
    find_scroll("從哪個帳戶付款")
    ns = d.shot("設定後買進")
    lab = d.first(ns, "從哪個帳戶付款", True)
    btn = next((x for x in ns if lab and x.cy > lab.cy and x.text == "測試銀行"), None)
    d.check("買進視窗預設從「測試銀行」付款", btn is not None, [x.text for x in ns if x.text][-12:])


@case(D, "報銷名單打了相同的名字：按完成自動合成一個人、金額加總", visual=True)
def t_reimb_merge_same_name():
    d.fresh(S.Seed(f.today()).json())
    f.open_add()
    f.keypad("600")
    f.chip_scroll("報銷", "新增標籤")
    d.wait_text("這筆的報銷／欠款", timeout=15)
    ed = d.edits()
    d.fill(ed[0], "Amy")
    d.hide_ime()
    ed = d.edits()
    d.fill(ed[1], "200")
    d.hide_ime()
    d.tap_text("加一個人", exact=False)
    d.time.sleep(0.8)
    ed = d.edits()
    d.fill(ed[2], "amy")
    d.hide_ime()
    ed = d.edits()
    d.fill(ed[3], "300")
    d.hide_ime()
    d.shot("兩欄都是 Amy")
    d.tap_text("完成", exact=True)
    d.time.sleep(1)
    # 再打開報銷／欠款頁
    ns = d.nodes()
    btn = next((n for n in ns if n.text.startswith("待報銷")), None)
    if btn is None:
        f.chip_scroll("待報銷", "新增標籤")
        btn = next((n for n in d.nodes() if n.text.startswith("待報銷")), None)
    d.check("記一筆的按鈕寫待報銷 $500", btn is not None and "500" in btn.text, btn and btn.text)
    if btn:
        d.tap(btn)
    d.wait_text("這筆的報銷／欠款", timeout=15)
    ns = d.shot("再打開")
    ed = d.edits()
    d.check("只剩一個人 Amy，金額 500", [e.text for e in ed[:2]] == ["Amy", "500"] and len(ed) == 2, [e.text for e in ed])


def settle_seed(snack=False):
    """東京旅行（標籤 tokyo）：Amy 欠我 600、Bob 欠我 300、我欠 Carol 200；另外 Dan 欠我 150（沒有標籤）
    snack：再加 Amy 欠我零食 80（沒有標籤，結清旅行的帳後 Amy 還在總覽上）"""
    s = S.Seed(f.today())
    s.expense(-5, 1000, S.C_FOOD, note="sushi", tags=("tokyo",), reimb=1, reimb_amount=600, items=[S.reimb_item("Amy", 600)])
    s.expense(-4, 500, S.C_TRAFFIC, note="train", tags=("tokyo",), reimb=1, reimb_amount=300, items=[S.reimb_item("Bob", 300)])
    t = s.expense(-3, 200, S.C_HOME, note="hotel", tags=("tokyo",))
    t["accountId"] = None
    t["debtSelf"] = 0
    t["debtItems"] = [dict(who="Carol", amount=200, units=0, pays=[], done=False)]
    s.expense(-2, 150, S.C_PLAY, note="movie", reimb=1, reimb_amount=150, items=[S.reimb_item("Dan", 150)])
    if snack:
        s.expense(-1, 80, S.C_FOOD, note="snack", reimb=1, reimb_amount=80, items=[S.reimb_item("Amy", 80)])
    return s.json()


def settle_summary(timeout=10):
    """依分帳結論結清第一步：底下的「照理說你會收到」被「下一步」擋住時往上捲一點（模擬器的狀態列變高了）"""
    d.wait_text("下一步", timeout=timeout)
    h = d._screen()[1]
    for _ in range(4):
        n = next((x for x in d.nodes() if x.text.startswith("照理說你")), None)
        if n and n.y2 < h - 320:
            return n
        d.swipe(540, int(h * 0.62), 540, int(h * 0.47), 500)
        d.time.sleep(0.6)
    return None


def amount_right_of(ns, label):
    lb = d.first(ns, label, True)
    if not lb:
        return None
    row = [n for n in ns if "$" in n.text and abs(n.cy - lb.cy) < 30 and n.x1 > lb.x1]
    return min(row, key=lambda n: n.x1).text if row else None


@case(D, "依分帳結論結清：用標籤篩出旅行的帳，Bob 給我 700，Amy、Bob、Carol 一次結清；帳戶只動 700", visual=True)
def t_settle_group():
    d.fresh(settle_seed())
    f.open_reimb_home()
    d.tap_text("依分帳結論結清", exact=True)
    settle_summary()
    ns = d.shot("第一步：全部")
    d.check("列出 Amy、Bob、Dan 欠我、我欠 Carol；照理說收到 $850", all(d.has(ns, t, True) for t in ("Amy欠我", "Bob欠我", "Dan欠我", "我欠Carol"))
            and amount_right_of(ns, "照理說你會收到") == "$850", [n.text for n in ns if n.text][:40])
    # 捲回最上面點標籤
    d.swipe(540, 900, 540, 1700, 500)
    d.time.sleep(0.6)
    d.tap_text("#tokyo", exact=True)
    d.time.sleep(1)
    settle_summary()
    ns = d.shot("篩 #tokyo")
    d.check("篩 #tokyo：沒有 Dan，照理說收到 $700", not d.has(ns, "Dan欠我", True) and amount_right_of(ns, "照理說你會收到") == "$700", [n.text for n in ns if n.text][:40])
    d.tap_text("下一步", exact=True)
    d.wait_text("分帳軟體的結論", timeout=10)
    ed = d.edits()
    d.check("第二步：預設一筆「我收到」，金額帶 700", len(ed) >= 1 and ed[0].text == "700", [e.text for e in ed])
    d.tap_text("從誰（選填）", exact=True)
    d.wait_text("這次結清的人", timeout=8)
    ns = d.shot("從誰：名單")
    d.check("名單有這次結清的人 Amy、Bob、Carol，其他人有 Dan", all(d.has(ns, n, True) for n in ("Amy", "Bob", "Carol", "Dan")) and d.has(ns, "其他人", True), [n.text for n in ns if n.text][:30])
    d.tap_text("Bob", exact=True)
    d.time.sleep(1)
    ns = d.shot("選 Bob")
    d.check("「從誰」變成 Bob", d.has(ns, "Bob", True) and not d.has(ns, "從誰（選填）", True))
    d.check("剛好，勾的帳全部結清", d.has(ns, "剛好，勾的帳全部結清", True))
    d.tap_text("確認結清", exact=True)
    d.wait_text("別人欠我", timeout=10)
    ns = d.shot("結清之後的總覽")
    d.check("總覽只剩 Dan 欠我 $150、我欠別人 $0", amount_right_of(ns, "別人欠我") == "$150" and amount_right_of(ns, "我欠別人") == "$0", [n.text for n in ns if n.text][:20])
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    ns = d.shot("紀錄")
    d.check("紀錄有一筆「分帳結清」：收 Bob $700", any(n.text.endswith("分帳結清") for n in ns) and any("收 Bob $700" in n.text for n in ns), [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1)
    f.tab("明細")
    d.time.sleep(1.5)
    ns = d.shot("首頁明細")
    d.check("明細有「分帳結清・收 Bob」+$700", d.has(ns, "分帳結清・收 Bob", True) and d.has(ns, "+$700", True), [n.text for n in ns if n.text][:30])


def settle_keep_open(actual):
    """篩 #tokyo（照理說收到 700），實際收到改成 actual，選「繼續欠」，捲到人名都看得到"""
    d.fresh(settle_seed())
    f.open_reimb_home()
    d.tap_text("依分帳結論結清", exact=True)
    d.wait_text("下一步", timeout=10)
    d.tap_text("#tokyo", exact=True)
    d.time.sleep(1)
    d.tap_text("下一步", exact=True)
    d.wait_text("分帳軟體的結論", timeout=10)
    d.fill(d.edits()[0], actual)
    d.hide_ime()
    short = 700 - int(actual)
    ns = d.nodes()
    d.check(f"提示少了 ${short}", any(f"少了 ${short}" in n.text for n in ns), [n.text for n in ns if n.text][-20:])
    for _ in range(3):
        if d.has(d.nodes(), "繼續欠", True):
            break
        d.swipe(540, 1600, 540, 1000, 500)
    d.tap_text("繼續欠", exact=True)
    d.time.sleep(1)
    for _ in range(4):
        ns = d.nodes()
        if d.has(ns, "Amy", True) and d.has(ns, "Bob", True):
            break
        d.swipe(540, 1600, 540, 1000, 500)
        d.time.sleep(0.5)


def keep_person_box(name):
    ns = d.nodes()
    row = d.first(ns, name, True)
    boxes = [n for n in ns if n.checkable and row and abs(n.cy - row.cy) < 60 and n.x1 < row.x1]
    return boxes[0] if boxes else None


@case(D, "依分帳結論結清：實際少收 50 選「繼續欠」，勾 Amy＝差的全部留給她（Amy 還欠 50）", visual=True)
def t_settle_keep():
    settle_keep_open("650")
    ns = d.shot("選繼續欠")
    d.check("依人列出 Amy、Bob（可留多的 Amy 在前），還沒勾人", d.has(ns, "差的留給誰（可以勾好幾個人）", True) and d.has(ns, "要留 $50・已留 $0", True)
            and d.first(ns, "Amy", True).cy < d.first(ns, "Bob", True).cy, [n.text for n in ns if n.text][-20:])
    d.tap(keep_person_box("Amy"))
    d.time.sleep(0.8)
    ns = d.shot("勾 Amy")
    d.check("勾 Amy：已留 $50", d.has(ns, "要留 $50・已留 $50", True) and d.has(ns, "留 $50", True), [n.text for n in ns if n.text][-20:])
    d.tap_text("確認結清", exact=True)
    d.wait_text("別人欠我", timeout=10)
    ns = d.shot("結清之後")
    d.check("別人欠我 $200（Dan 150＋Amy 還欠 50）", amount_right_of(ns, "別人欠我") == "$200", [n.text for n in ns if n.text][:20])


@case(D, "依分帳結論結清「繼續欠」：勾兩個人自己填各留多少（Amy 180、Bob 120），展開可以排序", visual=True)
def t_settle_keep_two():
    settle_keep_open("400")
    d.tap(keep_person_box("Amy"))
    d.time.sleep(0.8)
    d.tap(keep_person_box("Bob"))
    d.time.sleep(0.8)
    ns = d.shot("勾 Amy、Bob")
    ed = d.edits()
    d.check("勾兩個人：多兩格留多少，先填滿 Amy（300）、Bob 0", len(ed) >= 3 and ed[-2].text == "300" and d.has(ns, "要留 $300・已留 $300", True), [e.text for e in ed])
    d.fill(ed[-1], "120")
    d.hide_ime()
    d.time.sleep(0.8)
    ns = d.shot("Bob 改 120")
    ed = d.edits()
    d.check("Bob 改 120：Amy 自動補成 180", ed[-2].text == "180" and d.has(ns, "要留 $300・已留 $300", True), [e.text for e in ed])
    d.tap_text("展開", exact=True)
    d.time.sleep(0.8)
    # 展開的那幾筆可能在畫面外（模擬器的狀態列變高了）：捲到看得到「留 $180」
    for _ in range(3):
        if d.has(d.nodes(), "留 $180", True):
            break
        d.swipe(540, 1500, 540, 1150, 500)
        d.time.sleep(0.6)
    ns = d.shot("展開 Amy")
    d.check("展開：看得到排序和 Amy 那筆留 $180", d.has(ns, "金額大到小", True) and d.has(ns, "留 $180", True), [n.text for n in ns if n.text][-20:])
    d.tap_text("確認結清", exact=True)
    d.wait_text("別人欠我", timeout=10)
    ns = d.shot("結清之後")
    d.check("別人欠我 $450（Dan 150＋Amy 180＋Bob 120）", amount_right_of(ns, "別人欠我") == "$450" and d.has(ns, "$180", True) and d.has(ns, "$120", True),
            [n.text for n in ns if n.text][:30])


@case(D, "依分帳結論結清「繼續欠」：只勾一個人但他的帳不夠留，那一列顯示實際留的（紅色），再勾別人補齊", visual=True)
def t_settle_keep_short():
    settle_keep_open("50")
    d.tap(keep_person_box("Amy"))
    d.time.sleep(0.8)
    ns = d.shot("只勾 Amy（不夠留）")
    d.check("只勾 Amy：那一列留 $600、上面已留 $600", d.has(ns, "留 $600", True) and d.has(ns, "要留 $650・已留 $600", True), [n.text for n in ns if n.text][-20:])
    d.tap_text("確認結清", exact=True)
    d.time.sleep(0.8)
    # 提示在人名列下面、不會自動捲過去，可能在畫面外：往上捲一點找，記下捲了幾次
    moved = 0
    for _ in range(3):
        if any("只能留 $600" in n.text for n in d.nodes()):
            break
        d.swipe(540, 1600, 540, 1300, 400)
        moved += 1
        d.time.sleep(0.5)
    ns = d.shot("按確認")
    d.check("按確認：提示 Amy 勾的帳只能留 $600", any("只能留 $600" in n.text for n in ns), [n.text for n in ns if n.text][-20:])
    # 原路捲回去，上面那條和 Amy 的格子才會在畫面上
    for _ in range(moved):
        d.swipe(540, 1300, 540, 1600, 400)
        d.time.sleep(0.5)
    bob = keep_person_box("Bob")
    if not d.check("看得到 Bob 的框", bob is not None, [n.text for n in d.nodes() if n.text][-20:]):
        return
    d.tap(bob)
    d.time.sleep(0.8)
    ns = d.shot("再勾 Bob")
    ed = d.edits()
    d.check("再勾 Bob：Amy 600、Bob 補 50，已留 $650", len(ed) >= 3 and ed[-2].text == "600" and ed[-1].text == "50" and d.has(ns, "要留 $650・已留 $650", True), [e.text for e in ed])
    d.tap_text("確認結清", exact=True)
    d.wait_text("別人欠我", timeout=10)
    ns = d.shot("結清之後")
    d.check("別人欠我 $800（Dan 150＋Amy 600＋Bob 50）", amount_right_of(ns, "別人欠我") == "$800", [n.text for n in ns if n.text][:30])


@case(D, "報銷／欠款：從某人的頁面、從記一筆改帳回來，停在原本捲到的位置", visual=True)
def t_reimb_keep_scroll():
    s = S.Seed(f.today())
    for k in range(10):
        s.expense(-1 - k, 100 + k, S.C_FOOD, note=f"bill{k}", reimb=1, reimb_amount=100 + k, items=[S.reimb_item(f"P{k}", 100 + k)])
    for k in range(10):
        s.expense(-20 - k, 50, S.C_FOOD, note=f"pz{k}", reimb=1, reimb_amount=50, items=[S.reimb_item("P0", 50)])
    d.fresh(s.json())
    f.open_reimb_home()
    target = None
    for _ in range(8):
        target = next((n for n in d.nodes() if n.text == "P8"), None)
        if target is not None and target.cy < 1900:
            break
        d.swipe(540, 1700, 540, 1000, 500)
    d.check("往下捲找到 P8", target is not None)
    d.tap(target)
    d.wait_text("P8欠我", exact=False, timeout=8)
    d.tap_back()
    d.time.sleep(1.2)
    ns = d.shot("從 P8 的頁面返回")
    d.check("回到總覽時停在原本的位置（看得到 P8，看不到最上面的「別人欠我」）", d.has(ns, "P8", True) and not d.has(ns, "別人欠我", True), [n.text for n in ns if n.text][:12])
    # 某人的頁面：捲到最下面點最舊的帳去修改，返回後還在下面
    d.swipe(540, 900, 540, 1800, 400)
    for _ in range(10):
        if d.has(d.nodes(), "別人欠我", True):
            break
        d.swipe(540, 900, 540, 1800, 400)
    f.tap_person("P0")
    d.wait_text("P0欠我", exact=False, timeout=8)
    bill = None
    for _ in range(10):
        bill = next((n for n in d.nodes() if n.text.startswith("pz9")), None)
        if bill is not None and bill.cy < 1900:
            break
        d.swipe(540, 1700, 540, 1000, 500)
    d.check("P0 的頁面往下捲找到最舊的 pz9", bill is not None)
    d.tap(bill)
    f.edit_open()
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.shot("改帳返回 P0 的頁面")
    d.check("返回 P0 的頁面時還停在下面（看得到 pz9）", any(n.text.startswith("pz9") for n in ns), [n.text for n in ns if n.text][:12])


@case(D, "點進記一筆修改再返回：帳戶明細停在原本捲到的位置、搜尋的關鍵字和結果還在", visual=True)
def t_back_keeps_page_state():
    s = S.Seed(f.today())
    # 都記在這個月（帳戶明細只顯示這個月），月初會有好幾筆擠在 1 號；由舊到新加，同一天時 row00 仍在最上面
    for k in reversed(range(25)):
        s.expense(s.back(k), 100 + k, S.C_FOOD, acc=S.BANK, note=f"row{k:02d}")
    d.fresh(s.json())
    open_account("測試銀行")
    row = None
    for _ in range(12):
        row = next((n for n in d.nodes() if n.text == "row20"), None)
        if row is not None and row.cy < 1900:
            break
        d.swipe(540, 1700, 540, 1000, 500)
    d.check("帳戶明細往下捲找到 row20", row is not None)
    d.tap(row)
    f.edit_open()
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.shot("改帳返回帳戶明細")
    d.check("返回後還停在下面（看得到 row20、看不到最上面的「更新餘額」）", d.has(ns, "row20", True) and not d.has(ns, "更新餘額", True), [n.text for n in ns if n.text][:12])
    # 搜尋
    d.tap_back()
    d.time.sleep(1)
    f.tab("統計")
    d.time.sleep(1.5)
    d.tap(d.wait(lambda n: n.text.startswith("搜尋記錄"), 8, "搜尋列"))
    d.time.sleep(1.5)
    d.fill(d.edits()[0], "row07")
    d.hide_ime()
    d.time.sleep(1)
    d.tap_text("row07", exact=True, lowest=True)
    f.edit_open()
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.shot("改帳返回搜尋")
    d.check("返回搜尋頁：關鍵字 row07 和結果都還在", any(e.text == "row07" for e in d.edits()) and sum(1 for n in ns if n.text == "row07") >= 2, [n.text for n in ns if n.text][:20])


@case(D, "信用卡多選：勾兩筆一次改到下一期帳單，停在原本這一期、可以復原", visual=True)
def t_card_bill_batch():
    s = S.Seed(f.today())
    for n in ("cardA", "cardB", "cardC"):
        s.expense(0, 300, S.C_FOOD, acc=S.CARD, note=n)
    d.fresh(s.json())
    open_account("測試信用卡")
    d.tap_text("多選", exact=True)
    d.time.sleep(1)
    for n in ("cardA", "cardB"):
        d.tap_text(n, exact=True)
        d.time.sleep(0.5)
    ns = d.shot("勾兩筆")
    d.check("上面寫已選 2 筆，下面有「改入帳月份（2 筆）」", d.has(ns, "已選 2 筆", True) and d.has(ns, "改入帳月份（2 筆）", True), [n.text for n in ns if n.text][:20])
    t = f.today()
    cur = (t.year, t.month) if t.day <= 25 else ((t.year + (t.month == 12)), t.month % 12 + 1)
    nxt = (cur[0] + (cur[1] == 12), cur[1] % 12 + 1)
    d.tap_text("改入帳月份（2 筆）", exact=True)
    d.wait_text("2 筆改到哪一期帳單", timeout=8)
    d.tap_text(f"{nxt[0]} 年 {nxt[1]} 月帳單", exact=True)
    d.time.sleep(0.6)
    ns = d.nodes()      # 提示只停 4 秒：先讀畫面，等一下馬上點復原，截圖放到後面
    d.check(f"停在 {cur[1]} 月帳單：cardA、cardB 不見了，cardC 還在，提示改到 {nxt[1]} 月帳單",
            not d.has(ns, "cardA", True) and not d.has(ns, "cardB", True) and d.has(ns, "cardC", True)
            and any(n.text == f"2 筆改到 {nxt[1]} 月帳單" for n in ns) and d.has(ns, f"{cur[0]} 年 {cur[1]} 月帳單", True), [n.text for n in ns if n.text][:25])
    undo = d.first(ns, "復原", True)
    if undo:
        d.tap(undo)
        d.time.sleep(1.2)
    else:
        d.shot("改完（找不到復原）")
    ns = d.shot("復原")
    d.check("按復原後 cardA、cardB 回來", d.has(ns, "cardA", True) and d.has(ns, "cardB", True), [n.text for n in ns if n.text][:25])


def out_seed(budget=10000):
    """預算 10,000；醫療預設不算預算。今天午餐 lunchX 3,000、看醫生 doctor 2,000"""
    import json
    s = S.Seed(f.today(), budget=budget)
    s.expense(0, 3000, S.C_LUNCH, note="lunchX")
    s.expense(0, 2000, S.C_MED, note="doctor")
    j = json.loads(s.json())
    for c in j["categories"]:
        if c["id"] == S.C_MED:
            c["budgetMode"] = 1
    return json.dumps(j, ensure_ascii=False)


def tag_near(ns, text, tag="預算外"):
    """明細列 text（備註）旁邊（同一列）有沒有 tag"""
    row = d.first(ns, text, True)
    return row is not None and any(n.text == tag and abs(n.cy - row.cy) < 90 for n in ns)


@case(D, "預算外：分類預設不算預算的支出不算進首頁預算、另寫一行，明細標預算外；記一筆可以單筆改成預算外", visual=True)
def t_budget_out_home():
    d.fresh(out_seed())
    d.time.sleep(1.5)
    ns = d.shot("首頁預算")
    d.check("預算只算午餐：已花 $3,000・還剩 $7,000（預算 $10,000）", d.has(ns, "已花 $3,000・還剩 $7,000（預算 $10,000）", True), [n.text for n in ns if n.text][:25])
    d.check("下面多一行「另有預算外 $2,000（不算在預算裡）」", d.has(ns, "另有預算外 $2,000（不算在預算裡）", True))
    d.check("本月支出還是全部 $5,000", d.has(ns, "$5,000", True))
    row = find_scroll("doctor")
    ns = d.shot("明細列")
    d.check("看醫生那筆標「預算外」，午餐沒有", tag_near(ns, "doctor") and not tag_near(ns, "lunchX"), [n.text for n in ns if n.text][-20:])
    d.tap_text("lunchX", exact=True)
    f.edit_open()
    f.chip_scroll("預算外", "新增標籤")
    d.time.sleep(0.6)
    d.shot("午餐按預算外")
    f.save_edit()
    d.time.sleep(1.5)
    d.swipe(540, 900, 540, 1700, 400)
    d.time.sleep(1)
    ns = d.shot("改完的首頁")
    d.check("午餐也改成預算外：已花 $0・還剩 $10,000，另有預算外 $5,000",
            d.has(ns, "已花 $0・還剩 $10,000（預算 $10,000）", True) and d.has(ns, "另有預算外 $5,000（不算在預算裡）", True), [n.text for n in ns if n.text][:25])


@case(D, "預算外：分類管理的大分類有「預設不算預算」開關、子分類三選一，清單標預算外", visual=True)
def t_budget_out_category():
    d.fresh(out_seed())
    f.me_page("分類管理")
    find_scroll("醫療")
    ns = d.shot("分類管理")
    d.check("醫療旁邊標「預算外」", tag_near(ns, "醫療"), [n.text for n in ns if n.text][:30])
    d.tap_text("醫療", exact=True)
    d.wait_text("編輯分類", timeout=8)
    ns = d.shot("編輯醫療")
    sw = next((n for n in ns if n.checkable and n.cy > (d.first(ns, "預設不算預算", True) or ns[0]).cy - 60), None)
    d.check("大分類有「預設不算預算」開關，醫療是打開的", d.has(ns, "預設不算預算", True) and sw is not None and sw.checked, [n.text for n in ns if n.text])
    d.tap_text("取消", exact=True)
    d.time.sleep(1)
    d.tap_text("捷運", exact=True)
    d.wait_text("編輯分類", timeout=8)
    ns = d.shot("編輯捷運")
    d.check("子分類可以選：跟著大分類／預算外／算預算", all(d.has(ns, t, True) for t in ("跟著大分類", "預算外", "算預算")), [n.text for n in ns if n.text])
    d.tap_text("預算外", exact=True)
    d.time.sleep(0.5)
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("捷運改成預算外")
    d.check("捷運旁邊也標「預算外」、交通沒有", tag_near(ns, "捷運") and not tag_near(ns, "交通"), [n.text for n in ns if n.text][:30])


@case(D, "預算外：統計多一張「預算內／外」，點預算外看那些記錄", visual=True)
def t_budget_out_stats():
    d.fresh(out_seed())
    f.tab("統計")
    d.time.sleep(2)
    find_scroll("預算內／外")
    ns = d.shot("預算內／外卡片")
    d.check("預算內 $3,000・60%、預算外 $2,000・40% ›", d.has(ns, "$3,000・60%", True) and d.has(ns, "$2,000・40% ›", True), [n.text for n in ns if n.text][:30])
    d.check("整排時列預算外主要是醫療", d.has(ns, "預算外主要是", True) and d.has(ns, "醫療", True))
    d.tap_text("$2,000・40% ›", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("預算外的記錄")
    d.check("點進去是預算外：只有 doctor", d.has(ns, "預算外", True) and d.has(ns, "doctor", True) and not d.has(ns, "lunchX", True), [n.text for n in ns if n.text][:20])


@case(D, "什麼時候花錢：平日／週末、時段（長按看金額筆數）、每天熱度；點熱度某一天開那一天的明細，返回回到熱度", visual=True)
def t_when_spend():
    t = f.today()
    s = S.Seed(t)
    s.expense(0, 900, S.C_DINNER, note="night", time=19 * 60)
    s.expense(0, 300, S.C_LUNCH, note="noon", time=12 * 60)
    s.expense(0, 100, S.C_DRINK, note="notime")
    d.fresh(s.json())
    f.tab("統計")
    d.time.sleep(2)
    find_scroll("平日／週末")
    d.swipe(540, 1500, 540, 900, 500)      # 讓兩張卡片整張露出來
    d.time.sleep(1)
    ns = d.shot("平日／週末、時段")
    d.check("平日／週末和時段兩張並排", d.has(ns, "平日／週末", True) and d.has(ns, "時段", True)
            and abs(d.first(ns, "平日／週末", True).cy - d.first(ns, "時段", True).cy) < 30, [n.text for n in ns if n.text][:30])
    d.check("時段：最常在晚上、有 2 筆記了時間", d.has(ns, "最常在晚上", True) and d.has(ns, "有 2 筆記了時間", True), [n.text for n in ns if n.text][:30])
    # 長按「晚」那根柱子
    lab = next((n for n in ns if n.text == "晚" and n.cy > d.first(ns, "時段", True).cy), None)
    if lab:
        d.swipe(lab.cx, lab.cy - 120, lab.cx, lab.cy - 120, 900)
        d.time.sleep(1)
    ns = d.shot("長按晚上")
    d.check("資訊框：晚上 18～23、$900、1 筆", d.has(ns, "晚上 18～23", True) and d.has(ns, "$900", True) and d.has(ns, "1 筆", True), [n.text for n in ns if n.text][:40])
    find_scroll("每天熱度")
    for _ in range(4):      # 捲到整張卡片露出來（最下面那行「花最多」）
        if any(n.text.startswith("花最多") and n.cy < 2000 for n in d.nodes()):
            break
        d.swipe(540, 1500, 540, 1000, 500)
    d.time.sleep(0.8)
    ns = d.shot("每天熱度")
    d.check(f"每天熱度寫花最多：{t.month}/{t.day} $1,300", d.has(ns, f"花最多：{t.month}/{t.day} $1,300（點了看那天）", True), [n.text for n in ns if n.text][-20:])
    title = d.first(ns, "每天熱度", True)
    cell = next((n for n in ns if n.text == str(t.day) and title and n.cy > title.cy), None)
    d.check("找到今天那一格", cell is not None)
    d.tap(cell)
    d.time.sleep(1.5)
    wk = "一二三四五六日"[t.weekday()]
    ns = d.shot("那一天的明細")
    d.check(f"開「{t.month} 月 {t.day} 日 週{wk}」：這天支出 $1,300，三筆都在", d.has(ns, f"{t.month} 月 {t.day} 日 週{wk}", True) and d.has(ns, "這天支出", True)
            and d.has(ns, "$1,300", True) and all(d.has(ns, x, True) for x in ("night", "noon", "notime")), [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.shot("返回統計")
    d.check("返回統計、還看得到每天熱度", d.has(ns, "每天熱度", True) and d.has(ns, "統計", True), [n.text for n in ns if n.text][:20])
    for _ in range(8):      # 捲回最上面才看得到「年」
        if d.has(d.nodes(), "年", True):
            break
        d.swipe(540, 700, 540, 1700, 300)
    d.tap_text("年", exact=True)
    d.time.sleep(1.5)
    for _ in range(5):
        d.swipe(540, 1600, 540, 900, 400)
    ns = d.shot("年")
    d.check("年：有平日／週末、時段，沒有每天熱度", d.has(ns, "平日／週末", True) and not d.has(ns, "每天熱度", True), [n.text for n in ns if n.text][:30])


def tpl_seed():
    """常用記帳：早餐 65、捷運 35、午餐 120（備註 tplnote、標籤 work）"""
    s = S.Seed(f.today())
    s.template("早餐", 65, S.C_BREAKFAST)
    s.template("捷運", 35, S.C_METRO)
    s.template("午餐", 120, S.C_LUNCH, note="tplnote")
    s.templates[-1]["tags"] = ["work"]
    return s


@case(D, "常用記帳按「編輯排序」才出現把手、可以拖曳排序，離開再進來還是新的順序", visual=True)
def t_tpl_reorder():
    d.fresh(tpl_seed().json())
    f.me_page("常用記帳")
    ns = d.shot("常用記帳")
    d.check("平常沒有拖曳把手，右上角有「編輯排序」", not d.has(ns, "按住拖曳排序", True) and d.has(ns, "編輯排序", True))
    d.tap_text("編輯排序", exact=True)
    d.time.sleep(1)
    ns = d.shot("編輯排序")
    handles = d.find(ns, "按住拖曳排序", True)
    d.check("每個常用記帳右邊有拖曳把手（3 個）、按鈕變成「完成」、沒有新增按鈕", len(handles) == 3 and d.has(ns, "完成", True) and not d.has(ns, "＋ 新增常用記帳", True), len(handles))
    a, c = d.first(ns, "早餐", True), d.first(ns, "午餐", True)
    hs = [h for h in handles if a and abs(h.cy - a.cy) < 90]
    if hs and c:
        d.swipe(hs[0].cx, hs[0].cy, hs[0].cx, c.cy + 60, 1200)
        d.time.sleep(1)
    def order(ns):
        names = [n for n in ns if n.text in ("早餐", "捷運", "午餐")]
        return [n.text for n in sorted(names, key=lambda n: n.cy)]
    ns = d.shot("早餐拖到最下面")
    d.check("順序變成捷運、午餐、早餐", order(ns) == ["捷運", "午餐", "早餐"], order(ns))
    d.tap_text("完成", exact=True)
    d.time.sleep(0.8)
    d.check("按完成：把手不見", not d.has(d.nodes(), "按住拖曳排序", True))
    d.tap_back()
    d.time.sleep(1)
    f.me_page("常用記帳")
    ns = d.shot("再進來")
    d.check("離開再進來還是捷運、午餐、早餐", order(ns) == ["捷運", "午餐", "早餐"], order(ns))


@case(D, "常用記帳小工具：點一格打開記一筆、內容帶好，按完成才記", visual=True)
def t_tpl_widget_open():
    s = tpl_seed()
    tid = s.templates[-1]["id"]
    d.fresh(s.json())
    # 小工具點一格送出的就是 open=tpl:<id>（和真的點小工具一樣的進入方式）
    d.sh(f"am start -n {d.PKG}/tw.moneybook.app.MainActivity --es open tpl:{tid}")
    d.wait_text("完成", timeout=15)      # 備註帶好了，沒有「備註（選填）」的提示字
    d.time.sleep(1)
    ns = d.shot("小工具打開的記一筆")
    d.check("記一筆帶好午餐的內容：金額 $120、備註 tplnote",
            d.has(ns, "$120", True) and any(e.text == "tplnote" for e in d.edits()), [n.text for n in ns if n.text][:40])
    f.save_edit()
    d.time.sleep(1.5)
    ns = d.shot("按完成之後")
    d.check("按完成後首頁多一筆 tplnote -$120", d.has(ns, "tplnote", True) and d.has(ns, "-$120", True), [n.text for n in ns if n.text][:30])
    # 沒有常用記帳時：open=templates 打開常用記帳頁
    d.sh(f"am start -n {d.PKG}/tw.moneybook.app.MainActivity --es open templates")
    d.time.sleep(2)
    ns = d.shot("open=templates")
    d.check("open=templates 打開常用記帳頁", d.has(ns, "＋ 新增常用記帳", True), [n.text for n in ns if n.text][:20])


def person_tabs_seed():
    """Amy 欠我 15 筆待收（b00 最新～b14 最舊，各 100）＋2 筆已收齊（c0、c1）；我欠 Amy 2 筆（d0、d1，各 50）"""
    s = empty_seed()
    t0 = f.today()
    for k in range(15):
        s.expense(-1 - k, 100, S.C_FOOD, note=f"b{k:02d}", reimb=1, reimb_amount=100, items=[S.reimb_item("Amy", 100)])
    for k in range(2):
        s.expense(-20 - k, 100, S.C_FOOD, note=f"c{k}", reimb=2, reimb_amount=100,
                  items=[S.reimb_item("Amy", 100, True, [S.pay(t0 - S.datetime.timedelta(days=18 + k), S.CASH, 100)])])
    for k in range(2):
        t = s.expense(-1 - k, 50, S.C_DINNER, acc=None, note=f"d{k}")
        t.update(debtItems=[dict(who="Amy", amount=50, units=0, done=False, pays=[])], debtSelf=0)
    return s


def scroll_to_row(prefix, tries=10):
    """往下捲到開頭是 prefix 的那一列出現在畫面上"""
    for _ in range(tries):
        n = next((x for x in d.nodes() if x.text.startswith(prefix)), None)
        if n is not None and 400 < n.cy < 1900:
            return n
        d.swipe(540, 1700, 540, 1100, 500)
        d.time.sleep(0.4)
    return next((x for x in d.nodes() if x.text.startswith(prefix)), None)


@case(D, "某個人的頁面分成欠我／我欠／紀錄三個分頁（分頁列捲動時停在上面）；已收齊的收起來；切分頁、點帳單再返回都停在原本的位置", visual=True)
def t_person_tabs():
    d.fresh(person_tabs_seed().json())
    open_reimb_debt_home()
    f.tap_person("Amy")
    f.person_page()
    ns = d.shot("Amy 的頁面")
    d.check("三個分頁：Amy欠我 15、我欠Amy 2、紀錄 2；一進來是欠比較多的「Amy欠我」",
            all(d.has(ns, t, True) for t in ("Amy欠我 15", "我欠Amy 2", "紀錄 2")) and d.has(ns, "b00", False) and not any(n.text.startswith("d0") for n in ns),
            [n.text for n in ns if n.text][:30])
    row = scroll_to_row("b13")
    d.check("往下捲找到 b13", row is not None)
    ns = d.shot("捲到下面")
    d.check("捲到下面時分頁列還在畫面上", any(n.text.startswith("我欠Amy") for n in ns), [n.text for n in ns if n.text][:12])
    y0 = row.cy if row else 0
    # 切到我欠 Amy，再切回來：停在 b13 那裡
    d.tap(d.wait(lambda n: n.text.startswith("我欠Amy"), 8, "我欠Amy"))
    d.time.sleep(1)
    ns = d.shot("我欠 Amy")
    d.check("我欠 Amy 分頁：d0、d1", any(n.text.startswith("d0") for n in ns) and any(n.text.startswith("d1") for n in ns), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text.startswith("Amy欠我"), 8, "Amy欠我"))
    d.time.sleep(1)
    ns = d.shot("切回 Amy 欠我")
    r1 = next((n for n in ns if n.text.startswith("b13")), None)
    d.check("切回來還停在 b13 那裡", r1 is not None and abs(r1.cy - y0) < 40, (r1, y0))
    # 點 b13 修改再返回
    if r1:
        d.tap(r1)
        f.edit_open()
        d.tap_back()
        d.time.sleep(1.5)
    ns = d.shot("改帳返回")
    r2 = next((n for n in ns if n.text.startswith("b13")), None)
    d.check("返回後還在 Amy欠我 分頁、停在 b13 那裡", r2 is not None and abs(r2.cy - y0) < 40, (r2, y0))
    # 最下面「已收齊的 2 筆」：點了展開
    fold = scroll_to_row("已收齊的 2 筆")
    d.check("已收齊的收在最下面「已收齊的 2 筆」，還沒展開時沒有 c0", fold is not None and not any(n.text.startswith("c0") for n in d.nodes()))
    f.person_unfold()
    scroll_to_row("c1")
    ns = d.shot("展開已收齊的")
    d.check("展開後列出 c0、c1（已收齊）", any(n.text.startswith("c0") for n in ns) or any(n.text.startswith("c1") for n in ns), [n.text for n in ns if n.text][-12:])
    f.person_tab("紀錄")
    ns = d.shot("紀錄分頁")
    d.check("紀錄分頁：兩筆收款", sum(1 for n in ns if n.text == "+$100") == 2, [n.text for n in ns if n.text][:30])


@case(D, "記一筆計算機的乘除：先乘除後加減、台幣也能乘小數、除以 0 不能存", visual=True)
def t_calc_muldiv():
    d.fresh(empty_seed().json())
    f.open_add()
    f.keypad("1200")
    d.tap_text("×", exact=True, lowest=True)
    f.keypad("3")
    d.tap_text("+", exact=True, lowest=True)
    f.keypad("50")
    ns = d.shot("1200 × 3 + 50")
    d.check("顯示 $1,200 × 3 + 50，結果 = $3,650（先乘除後加減）", d.has(ns, "$1,200 × 3 + 50", True) and d.has(ns, "= $3,650", True), [n.text for n in ns if "$" in n.text])
    d.tap_text("C", exact=True, lowest=True)
    f.keypad("1200")
    d.tap_text("×", exact=True, lowest=True)
    f.keypad("1.1")
    ns = d.shot("1200 × 1.1")
    d.check("台幣乘小數：= $1,320", d.has(ns, "= $1,320", True), [n.text for n in ns if "$" in n.text])
    d.tap_text("÷", exact=True, lowest=True)
    f.keypad("0")
    d.tap_text("=", exact=True, lowest=True)
    d.time.sleep(0.8)
    ns = d.shot("÷ 0 按 =")
    d.check("除以 0：顯示「不能除以 0」，按 = 算式還在", d.has(ns, "不能除以 0", True) and d.has(ns, "$1,200 × 1.1 ÷ 0", True), [n.text for n in ns if n.text][:20])
    d.tap_text("⌫", exact=True, lowest=True)
    f.keypad("4")
    ns = d.shot("1200 × 1.1 ÷ 4")
    d.check("改成 ÷ 4：= $330", d.has(ns, "= $330", True), [n.text for n in ns if "$" in n.text])
    d.tap_text("=", exact=True, lowest=True)
    d.time.sleep(0.8)
    ns = d.shot("按 = 之後")
    d.check("按 = 之後金額是 $330", d.has(ns, "$330", True), [n.text for n in ns if "$" in n.text])
    f.save_edit()
    d.wait(lambda n: n.text == "-$330", 10, "剛記的這一筆 -$330")


@case(D, "金額欄位點了跳出小算盤：可以算 45 ÷ 3、除以 0 不能完成、取消不改", visual=True)
def t_amount_field_keypad():
    d.fresh(empty_seed().json())
    f.open_add()
    f.keypad("1000")
    f.chip_scroll("手續費／優惠", "標籤")
    d.time.sleep(1)
    ed = [n for n in d.edits() if d.is_amount(n)]
    d.check("手續費、優惠是金額欄位（不是手機鍵盤的輸入框）", len(ed) == 2, [repr(n) for n in d.edits()])
    if len(ed) < 2:
        return
    d.tap(ed[0])
    d.wait_text("÷", timeout=10)
    ns = d.shot("點手續費：跳出小算盤")
    d.check("跳出小算盤視窗，沒有手機鍵盤", d.has(ns, "÷", True) and d.has(ns, "完成", True) and not d.ime_shown(), [n.text for n in ns if n.text][:20])
    f.keypad("45")
    d.tap_text("÷", exact=True, lowest=True)
    f.keypad("3")
    ns = d.shot("45 ÷ 3")
    d.check("算式 $45 ÷ 3，下面 = $15", d.has(ns, "$45 ÷ 3", True) and d.has(ns, "= $15", True), [n.text for n in ns if "$" in n.text])
    d.tap_text("=", exact=True, lowest=True)
    d.tap_text("完成", exact=True, lowest=True)
    d.time.sleep(0.8)
    ed = [n for n in d.edits() if d.is_amount(n)]
    d.check("手續費欄位填回 15", ed and ed[0].text == "15", [n.text for n in ed])
    d.tap(ed[1])
    d.wait_text("÷", timeout=10)
    f.keypad("10")
    d.tap_text("÷", exact=True, lowest=True)
    f.keypad("0")
    d.tap_text("=", exact=True, lowest=True)
    d.time.sleep(0.6)
    ns = d.shot("優惠 10 ÷ 0 按 =")
    d.check("除以 0：顯示「不能除以 0」，視窗還在", d.has(ns, "不能除以 0", True) and d.has(ns, "取消", True), [n.text for n in ns if n.text][:20])
    d.tap_text("取消", exact=True)
    d.time.sleep(0.8)
    ed = [n for n in d.edits() if d.is_amount(n)]
    d.check("按取消：優惠還是空的", len(ed) == 2 and ed[1].text == "", [n.text for n in ed])
    f.confirm_dialog()
    d.time.sleep(1)
    ns = d.shot("設定手續費之後")
    d.check("記一筆顯示 + 手續費 $15、實付 $1,015", any("手續費 $15" in n.text and "$1,015" in n.text for n in ns), [n.text for n in ns if "手續費" in n.text])


@case(D, "同一筆裡同一個人兩邊都有：按完成問要不要互相抵銷，選「不用」不抵、再按完成會再問，選「抵銷」存檔時才抵", visual=True)
def t_same_txn_offset():
    d.fresh(empty_seed().json())
    f.open_add()
    f.keypad("1200")
    f.chip_scroll("報銷", "今天")
    d.wait_text("這筆的報銷／欠款", timeout=10)
    d.time.sleep(0.6)
    d.fill(d.edits()[0], "Amy")
    d.hide_ime()
    d.fill(d.edits()[1], "400")
    d.tap_text("欠款", exact=True)
    d.time.sleep(0.6)
    d.fill(d.edits()[0], "Amy")
    d.hide_ime()
    d.fill(d.edits()[1], "300")
    d.tap_text("完成", exact=True)
    d.wait_text("要和 Amy 互相抵銷嗎？", timeout=10)
    ns = d.shot("按完成：問要不要抵銷")
    d.check("寫兩邊各多少和抵完的結果", d.has(ns, "Amy 欠你 $400，你也欠 Amy $300。", True) and d.has(ns, "抵掉 $300 之後：Amy 還欠你 $100，你不欠 Amy", True),
            [n.text for n in ns if n.text][:20])
    d.check("按鈕「抵銷」「不用」", d.has(ns, "抵銷", True) and d.has(ns, "不用", True), [n.text for n in ns if n.text][:20])
    d.tap_text("不用", exact=True)
    d.time.sleep(1)
    ns = d.shot("選不用：回到記一筆")
    d.check("按鈕寫「待報銷 $400＋欠 $300」、沒有抵銷提示", d.has(ns, "待報銷 $400＋欠 $300", True) and not any(n.text.startswith("儲存時互相抵銷") for n in ns),
            [n.text for n in ns if "報銷" in n.text or "抵銷" in n.text])
    f.chip_scroll("待報銷", "今天")
    d.wait_text("這筆的報銷／欠款", timeout=10)
    d.time.sleep(0.6)
    d.tap_text("完成", exact=True)
    try:
        d.wait_text("要和 Amy 互相抵銷嗎？", timeout=10)
        asked = True
    except TimeoutError:
        asked = False
    d.check("再進去按完成會再問", asked, "")
    if not asked:
        return
    d.tap_text("抵銷", exact=True)
    d.time.sleep(1)
    ns = d.shot("選抵銷：回到記一筆")
    d.check("顯示「儲存時互相抵銷：Amy $300」", d.has(ns, "儲存時互相抵銷：Amy $300", True), [n.text for n in ns if "抵銷" in n.text])
    # 提示只停 4 秒：按儲存後直接等提示，不先等回到主畫面
    ns = d.nodes()
    d.tap(max([n for n in ns if n.text == "完成"], key=lambda n: n.cy))
    try:
        d.wait_text("已互相抵銷：Amy $300", timeout=8)
        toast = True
    except TimeoutError:
        toast = False
    ns = d.shot("存檔後的提示")
    d.check("提示「已互相抵銷：Amy $300」", toast, [n.text for n in ns if n.text][:20])
    d.time.sleep(4)
    ns = d.shot("首頁")
    d.check("明細有「互相抵銷・Amy」", d.has(ns, "互相抵銷・Amy", True), [n.text for n in ns if n.text][:30])
    open_reimb_debt_home()
    ns = d.shot("報銷／欠款總覽")
    d.check("Amy 只剩欠你 $100", d.has(ns, "$100", True), [n.text for n in ns if "$" in n.text][:20])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("現金 $1,000 只扣自己付的 900，剩 $100（抵銷不動帳戶）", d.has(ns, "$100", True), [n.text for n in ns if "$" in n.text][:12])


def same_txn_offset_seed():
    """燒肉 1,200（現金付 900）：Amy 欠我 400、我欠 Amy 300，已經在這一筆裡互相抵銷 300"""
    s = empty_seed()
    t = s.expense(0, 1200, S.C_FOOD, note="bbq")
    oid = 9001
    t.update(
        reimb=1, reimbAmount=400,
        reimbItems=[S.reimb_item("Amy", 400, pays=[dict(day=s.day(0), accountId=None, amount=300, time=-1, fxAmount=0, offsetId=oid)])],
        debtItems=[dict(who="Amy", amount=300, units=0, done=True, pays=[dict(day=s.day(0), accountId=None, amount=300, time=-1, fxAmount=0, units=300, offsetId=oid)])],
        debtSelf=900,
    )
    return s


def open_bbq():
    """首頁點燒肉那一筆（-$800；上面結餘卡片也是 -$800，點下面那個）"""
    d.wait(lambda n: n.text == "-$800", 15, "燒肉那一筆")
    row = max([n for n in d.nodes() if n.text == "-$800"], key=lambda n: n.cy)
    d.tap(row)
    f.edit_open()
    d.time.sleep(0.6)


@case(D, "抵銷後金額不能改：改金額被擋時按「前往刪除」直接到那個人的紀錄，刪掉抵銷後返回、就能改金額", visual=True)
def t_offset_goto_from_amount():
    d.fresh(same_txn_offset_seed().json())
    open_bbq()
    d.tap_text("C", exact=True, lowest=True)
    f.keypad("1500")
    ns = d.nodes()
    d.tap(max([n for n in ns if n.text == "完成"], key=lambda n: n.cy))
    d.time.sleep(0.8)
    ns = d.shot("改金額被擋")
    d.check("顯示「已有還款或抵銷紀錄，金額不能改…」和「前往刪除 ›」",
            d.has(ns, "已有還款或抵銷紀錄", False) and d.has(ns, "前往刪除 ›", True), [n.text for n in ns if n.text][:30])
    d.tap_text("前往刪除 ›", exact=True)
    try:
        f.person_page()
        ok = True
    except TimeoutError:
        ok = False
    ns = d.shot("前往之後")
    d.check("只改了金額：不問要不要存，直接到 Amy 的紀錄分頁", ok and not d.has(ns, "修改還沒儲存", True) and d.has(ns, "和 Amy 抵銷", True),
            [n.text for n in ns if n.text][:30])
    if not ok:
        return
    d.check("那次抵銷已經展開：直接有「刪除這次抵銷」", d.has(ns, "刪除這次抵銷", True), [n.text for n in ns if n.text][:30])
    d.tap_text("刪除這次抵銷", exact=True, timeout=6)
    d.time.sleep(1)
    d.tap_back()
    try:
        d.wait(lambda n: n.text == "明細" and n.cy > 2000, 10, "回到主畫面")
        home = True
    except TimeoutError:
        home = False
    ns = d.shot("返回")
    d.check("返回直接回到首頁（不是報銷／欠款總覽）", home, [n.text for n in ns if n.text][:20])
    if not home:
        return
    d.time.sleep(4)   # 等「已刪除這次抵銷」的提示消失
    open_bbq()
    d.tap_text("C", exact=True, lowest=True)
    f.keypad("1500")
    f.save_edit()
    d.time.sleep(1)
    ns = d.shot("刪掉抵銷後改金額")
    d.check("可以改成 1,500：總額 1,500", d.has(ns, "總額 1,500", False) or d.has(ns, "1,500", False), [n.text for n in ns if "$" in n.text or "1,500" in n.text][:20])


@case(D, "報銷／欠款頁鎖住的那一列有「前往」：有沒存的修改先問，「儲存並前往」存好再到那個人的紀錄", visual=True)
def t_offset_goto_from_sheet():
    d.fresh(same_txn_offset_seed().json())
    open_bbq()
    note = next(n for n in d.edits() if not d.is_amount(n))
    d.fill(note, "bbq2")
    d.hide_ime()
    f.chip_scroll("待報銷", "標籤")
    d.wait_text("這筆的報銷／欠款", timeout=10)
    d.time.sleep(0.6)
    d.tap(d.wait(lambda n: n.text.startswith("欠款 "), 8, "欠款分頁"))
    d.time.sleep(0.6)
    ns = d.shot("欠款分頁：鎖住的 Amy")
    d.check("鎖住的那一列有「前往 ›」", d.has(ns, "前往 ›", True), [n.text for n in ns if n.text][:30])
    d.tap_text("前往 ›", exact=True)
    try:
        d.wait_text("修改還沒儲存", timeout=8)
        asked = True
    except TimeoutError:
        asked = False
    ns = d.shot("先問要不要存")
    d.check("改了備註：先問「修改還沒儲存」，有儲存並前往、不儲存、取消",
            asked and all(d.has(ns, t, True) for t in ("儲存並前往", "不儲存", "取消")), [n.text for n in ns if n.text][:20])
    if not asked:
        return
    d.tap_text("儲存並前往", exact=True)
    try:
        f.person_page()
        ok = True
    except TimeoutError:
        ok = False
    ns = d.shot("到 Amy 的紀錄")
    d.check("到 Amy 的紀錄，有「和 Amy 抵銷」$300", ok and d.has(ns, "和 Amy 抵銷", True) and d.has(ns, "$300", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.shot("返回首頁")
    d.check("備註存成 bbq2", d.has(ns, "bbq2", False), [n.text for n in ns if n.text][:30])


def settle_once(seed=None):
    """篩 #tokyo，Bob 給我 700，Amy、Bob、Carol 一次結清，停在總覽"""
    d.fresh(seed or settle_seed())
    f.open_reimb_home()
    d.tap_text("依分帳結論結清", exact=True)
    # 帳多的時候「照理說你會收到」在畫面外，等最上面的標籤
    d.wait_text("#tokyo", timeout=10)
    d.tap_text("#tokyo", exact=True)
    d.time.sleep(1)
    d.tap_text("下一步", exact=True)
    d.wait_text("分帳軟體的結論", timeout=10)
    d.tap_text("從誰（選填）", exact=True)
    d.wait_text("這次結清的人", timeout=8)
    d.tap_text("Bob", exact=True)
    d.time.sleep(1)
    d.tap_text("確認結清", exact=True)
    d.wait_text("別人欠我", timeout=10)
    d.time.sleep(4)   # 等「已結清」的提示消失


@case(D, "總覽紀錄展開分帳結清、按「查看這次結清」：跳視窗看實際轉的錢、結清了哪幾筆；按修改打開分帳結清頁（內容帶好），改成 650 存檔取代原本那次", visual=True)
def t_settle_detail_edit():
    settle_once()
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    row = next((n for n in d.nodes() if n.text.endswith("分帳結清")), None)
    d.check("紀錄有分帳結清", row is not None, "")
    if row is None:
        return
    f.open_rec("結清")
    d.tap_text("查看這次結清", exact=True)
    try:
        d.wait_text("實際轉的錢", timeout=8)
        ok = True
    except TimeoutError:
        ok = False
    ns = d.shot("分帳結清的內容")
    d.check("跳視窗：實際轉的錢有收 Bob +$700、結清了這 3 筆（Amy、Bob 欠我、我欠 Carol）",
            ok and any(n.text.startswith("收 Bob") for n in ns) and d.has(ns, "+$700", True) and d.has(ns, "結清了這 3 筆", True)
            and all(d.has(ns, t, True) for t in ("Amy 欠我", "Bob 欠我", "我欠 Carol")), [n.text for n in ns if n.text][:30])
    d.check("有刪除、修改、關閉", all(d.has(ns, t, True) for t in ("刪除", "修改", "關閉")), [n.text for n in ns if n.text][-8:])
    if not ok:
        return
    d.tap_text("修改", exact=True)
    try:
        d.wait_text("修改分帳結清", timeout=8)
        ok = True
    except TimeoutError:
        ok = False
    settle_summary()
    ns = d.shot("修改分帳結清")
    d.check("打開修改分帳結清：原本勾的 Amy、Bob、Carol 勾好（照理說收到 $700，Dan 沒勾）", ok and amount_right_of(ns, "照理說你會收到") == "$700", [n.text for n in ns if n.text][:30])
    if not ok:
        return
    d.tap_text("下一步", exact=True)
    d.wait_text("分帳軟體的結論", timeout=10)
    ed = d.edits()
    ns = d.shot("第二步帶好")
    d.check("第二步：收 Bob 700 帶好、按鈕寫「儲存修改」", len(ed) >= 1 and ed[0].text == "700" and d.has(ns, "Bob", True) and d.has(ns, "儲存修改", True),
            [e.text for e in ed] + [n.text for n in ns if "儲存" in n.text])
    d.fill(ed[0], "650")
    d.hide_ime()
    d.tap_text("儲存修改", exact=True)
    try:
        d.wait_text("已修改分帳結清", timeout=8)
        toast = True
    except TimeoutError:
        toast = False
    d.check("提示「已修改分帳結清」", toast, "")
    d.wait_text("別人欠我", timeout=10)
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    ns = d.shot("修改後的紀錄")
    d.check("紀錄只有一筆分帳結清，變成收 Bob $650", sum(1 for n in ns if n.text.endswith("分帳結清")) == 1 and any("收 Bob $650" in n.text for n in ns),
            [n.text for n in ns if n.text][:20])


@case(D, "人頁分帳結清紀錄展開後有「查看這次結清」，視窗裡可以刪除，那幾筆恢復成沒結清", visual=True)
def t_settle_detail_from_person():
    settle_once(settle_seed(snack=True))
    f.tap_person("Amy")
    f.person_page()
    f.person_tab("紀錄")
    f.open_rec("結清")
    d.tap_text("查看這次結清", exact=True, timeout=6)
    try:
        d.wait_text("實際轉的錢", timeout=8)
        ok = True
    except TimeoutError:
        ok = False
    ns = d.shot("從人頁查看")
    d.check("打開這次結清的內容（結清了這 3 筆）", ok and d.has(ns, "結清了這 3 筆", True), [n.text for n in ns if n.text][:30])
    if not ok:
        return
    d.tap_text("刪除", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("刪除之後")
    d.check("Amy 的紀錄沒了、Amy 又欠 $680（旅行 600＋零食 80）", d.has(ns, "紀錄 0", True) and d.has(ns, "$680", False), [n.text for n in ns if n.text][:30])


def hold_drag(x, y1, y2, hold, press=0.3):
    """按住 (x, y1) 拖到 (x, y2)，在那裡停 hold 秒才放開（測拖到邊界自動捲動）；要長按才能拖的地方 press 給 1 秒"""
    d.sh(f"input motionevent DOWN {x} {y1}")
    d.time.sleep(press)
    for i in range(1, 9):
        d.sh(f"input motionevent MOVE {x} {y1 + (y2 - y1) * i // 8}")
    d.time.sleep(hold)
    d.sh(f"input motionevent UP {x} {y2}")
    d.time.sleep(1.5)


@case(D, "拖曳排序碰到清單上下邊界會一路捲動：常用記帳第一個拖到底部停住，捲到最後放開就排到最後；再拖到頂部停住就回到第一個", visual=True)
def t_drag_autoscroll():
    s = S.Seed(f.today())
    names = [f"項目{i:02d}" for i in range(1, 17)]
    for i, n in enumerate(names):
        s.template(n, 10 + i, S.C_BREAKFAST)
    d.fresh(s.json())
    f.me_page("常用記帳")
    d.tap_text("編輯排序", exact=True)
    d.time.sleep(1)
    ns = d.shot("常用記帳 16 個")
    w, h = d._screen()
    title = d.first(ns, "常用記帳", True)

    def handle_of(ns, name):
        a = d.first(ns, name, True)
        hs = [x for x in d.find(ns, "按住拖曳排序", True) if a and abs(x.cy - a.cy) < 90]
        return hs[0] if hs else None

    def order(ns):
        return [n.text for n in sorted([n for n in ns if n.text in names], key=lambda n: n.cy)]

    hd = handle_of(ns, "項目01")
    d.check("畫面放不下全部（看不到項目16）", hd is not None and not d.has(ns, "項目16", True), order(ns))
    if not hd:
        return
    hold_drag(hd.cx, hd.cy, h - 30, 6)
    ns = d.shot("拖到底部停住後放開")
    d.check("捲到最下面，項目01 排在最後", order(ns)[-1:] == ["項目01"] and d.has(ns, "項目16", True), order(ns))
    hd = handle_of(ns, "項目01")
    if not hd or not title:
        return
    hold_drag(hd.cx, hd.cy, title.y2 + 40, 6)
    ns = d.shot("拖到頂部停住後放開")
    d.check("捲回最上面，項目01 排在第一個", order(ns)[:2] == ["項目01", "項目02"], order(ns))
    d.tap_back()
    d.time.sleep(1)
    f.me_page("常用記帳")
    ns = d.shot("再進來")
    d.check("再進來還是項目01、項目02…", order(ns)[:2] == ["項目01", "項目02"], order(ns))


@case(D, "統計調整排版：長按卡片拖到清單頂部停住會一路往上捲，放開排到第一個（字放大、放不下時）", visual=True)
def t_card_edit_autoscroll():
    d.fresh(f.base_seed())
    names = ["本月重點（年沒有）", "收支", "預算內／外（有設預算外才有）", "分類（圓環圖＋清單）", "平日／週末", "時段", "每天熱度（只有月）", "每月收支（只有年）"]

    def order(ns):
        return [n.text for n in sorted([n for n in ns if n.text in names], key=lambda n: (n.cy, n.cx))]

    try:
        # 把字放大，讓卡片放不下一個畫面
        d.sh("wm density 700")
        d.time.sleep(3)
        f.tab("統計")
        d.time.sleep(2)
        # 字放大時「本月重點」可能佔滿一整個畫面：往下捲到看得到「收支」的 •••
        for _ in range(4):
            if card_menu(d.nodes(), "收支") is not None:
                break
            d.swipe(540, 1600, 540, 1000, 600)
            d.time.sleep(0.8)
        open_card_menu("收支", "調整排版…")
        ns = d.shot("調整排版（字放大）")
        d.check("一個畫面放不下（看不到隱藏區）", not d.has(ns, "隱藏的卡片（0）", True), order(ns))
        for _ in range(3):
            d.swipe(540, 1900, 540, 700, 500)
        ns = d.shot("捲到最下面")
        last = d.first(ns, "每月收支（只有年）", True)
        top = d.first(ns, "調整排版・月・年・區間", True) or d.first(ns, "完成", True)
        d.check("捲到最下面看得到「每月收支（只有年）」、看不到「本月重點」", last is not None and not d.has(ns, "本月重點（年沒有）", True), order(ns))
        if not last or not top:
            return
        hold_drag(last.cx, last.cy, top.y2 + 40, 5, press=1.2)
        ns = d.shot("拖到頂部停住後放開")
        d.check("捲回最上面，「每月收支（只有年）」排在第一個", order(ns)[:2] == ["每月收支（只有年）", "本月重點（年沒有）"], order(ns))
    finally:
        d.sh("wm density reset")
        d.time.sleep(2)


def cat_trend_seed():
    """過去 5 個月每個月餐飲 1,000（每月 10 號），這個月餐飲 2,000；這個月另外交通 800、購物 500、醫療 100"""
    s = S.Seed(f.today())
    t = f.today()
    for k in range(1, 6):
        y, m = t.year, t.month - k
        while m <= 0:
            y, m = y - 1, m + 12
        s.expense((t.replace(year=y, month=m, day=10) - t).days, 1000, S.C_LUNCH)
    s.expense(s.back(1), 2000, S.C_DINNER)
    s.expense(s.back(1), 800, S.C_METRO)
    s.expense(s.back(1), 500, S.C_3C)
    s.expense(s.back(1), 100, S.C_MED)
    return s


@case(D, "分類走勢：統計點分類進去，上面有近 12 個月的折線、平均虛線，比平均多 30% 以上標紅點；長按某個月下面換成那個月，點圖或按鈕回到原本", visual=True)
def t_drill_cat_trend():
    d.fresh(cat_trend_seed().json())
    f.tab("統計")
    d.time.sleep(2)
    # 點清單那一列（最下面的「餐飲」，上面的是圓環圖旁的標籤）
    f.stats_show_cat()
    d.swipe(540, 1700, 540, 900, 500)
    d.tap_text("餐飲", exact=True, lowest=True)
    d.wait_text("近 12 個月", timeout=10)
    d.time.sleep(1)
    ns = d.shot("點餐飲進去")
    d.check("上面有「近 12 個月」走勢、平均 $1,000（前 5 個月，這個月不算）",
            d.has(ns, "近 12 個月", True) and d.has(ns, "平均 $1,000", False), [n.text for n in ns if n.text][:20])
    d.check("寫這個月 $2,000，比平均 $1,000 多 100%", d.has(ns, "這個月 $2,000，比平均 $1,000 多 100%", False), [n.text for n in ns if n.text][:20])
    d.check("有紅點的說明「比平均多 30% 以上」", d.has(ns, "比平均多 30% 以上", False))
    # 長按這個月（最右邊）看金額
    chart = d.first(ns, "這個月 $2,000", False)
    leg = d.first(ns, "比平均多 30% 以上", False)   # 圖下面的圖例（「平均 $1,000」上面那行也有，不能用）
    if chart and leg:
        w, _ = d._screen()
        x = int(w * 0.87)          # 最右邊那個月（12 格的最後一格）
        y = int((chart.cy + leg.cy) / 2)
        d.sh(f"input swipe {x} {y} {x} {y} 1200")
        d.time.sleep(1)
        ns = d.shot("長按這個月")
        d.check("長按跳出資訊框：2026 年 N 月（這個月）、餐飲 $2,000、平均 $1,000；長按的就是這個月，沒有「回到」按鈕",
                sum(1 for n in ns if n.text.endswith(" 月") and " 年 " in n.text) >= 2 and d.has(ns, "平均 $1,000", True)
                and not any(n.text.startswith("回到 ") for n in ns), [n.text for n in ns if n.text][:25])
        # 長按上個月（12 格的倒數第二格）：下面的明細換成上個月（只有一筆午餐 $1,000），多一顆「回到 N 月」
        t = f.today()
        pm = t.month - 1 or 12
        py = t.year if t.month > 1 else t.year - 1
        left, right = w * 32 / 411, w - w * 32 / 411
        def slot_x(i):
            return int(left + (right - left) * (i + 0.5) / 12)
        back = f"回到 {t.month} 月"
        d.sh(f"input swipe {slot_x(10)} {y} {slot_x(10)} {y} 1200")
        d.time.sleep(1.2)
        ns = d.shot("長按上個月")
        d.check(f"明細換成 {py} 年 {pm} 月：$1,000、共 1 筆、餐飲 › 午餐，有「{back}」",
                d.has(ns, f"{py} 年 {pm} 月", True) and d.has(ns, "共 1 筆・點一筆可以修改，左滑可以刪除", True) and d.has(ns, "餐飲 › 午餐", True)
                and d.has(ns, back, True), [n.text for n in ns if n.text][:30])
        # 點一下圖：回到這個月
        d.sh(f"input tap {slot_x(3)} {y}")
        d.time.sleep(1.2)
        ns = d.shot("點一下圖")
        d.check(f"點一下圖回到 {t.year} 年 {t.month} 月，沒有「{back}」", d.has(ns, f"{t.year} 年 {t.month} 月", True) and not d.has(ns, back, True)
                and d.has(ns, "餐飲 › 晚餐", True), [n.text for n in ns if n.text][:30])
        # 再長按上個月，這次按「回到 N 月」
        d.sh(f"input swipe {slot_x(10)} {y} {slot_x(10)} {y} 1200")
        d.time.sleep(1.2)
        btn = d.first(d.nodes(), back, True)
        if btn:
            d.tap(btn)
            d.time.sleep(1.2)
        ns = d.shot(f"按{back}")
        d.check(f"按「{back}」也回到這個月", btn is not None and not d.has(ns, back, True) and d.has(ns, "餐飲 › 晚餐", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1.5)
    # 依標籤點進去沒有走勢
    ns = d.nodes()
    tag = d.first(ns, "依標籤", True)
    if tag:
        d.tap(tag)
        d.time.sleep(1)
        d.tap_text("未加標籤", exact=True, lowest=True)
        d.time.sleep(1.5)
        ns = d.shot("依標籤點進去")
        d.check("依標籤點進去沒有走勢圖", not d.has(ns, "近 12 個月", True), [n.text for n in ns if n.text][:12])


@case(D, "趨勢頁「分類走勢」卡片：預設花最多的 3 個大分類；「切換分類」大分類可以收折、最多選 3 個，換成早餐後記住", visual=True)
def t_trend_cat_card():
    d.fresh(cat_trend_seed().json())
    f.tab("統計")
    d.time.sleep(2)
    d.tap_text("趨勢", exact=True)
    d.time.sleep(2)
    names = ("餐飲", "交通", "購物", "醫療", "早餐")

    def to_card():
        # 「切換分類」要捲到畫面中間以上：太下面時卡片的分類標籤會被底部分頁、記一筆按鈕蓋住
        for _ in range(8):
            b = d.first(d.nodes(), "切換分類", True)
            if b and b.cy < d._screen()[1] * 0.6:
                break
            d.swipe(540, 1700, 540, 1100, 500)
        d.time.sleep(1)

    def card_chips():
        ns = d.nodes()
        b = d.first(ns, "切換分類", True)
        t = d.first(ns, "分類走勢", True)
        return [n.text for n in ns if t and b and n.text in names and t.cy < n.cy < b.cy + 120]

    to_card()
    ns = d.shot("分類走勢卡片")
    btn = d.first(ns, "切換分類", True)
    chips = card_chips()
    d.check("預設是花最多的 3 個大分類：餐飲、交通、購物（沒有醫療）", btn is not None and sorted(chips) == sorted(["餐飲", "交通", "購物"]), chips)
    if not btn:
        return
    d.tap(btn)
    d.wait_text("要看哪幾個分類", timeout=8)
    ns = d.shot("切換分類視窗（都收起來）")
    d.check("只選了大分類：大分類都收起來（看不到早餐、捷運），醫療不用捲就看得到",
            d.has(ns, "最多 3 個（已選 3）", True) and not d.has(ns, "挑分類：早餐", True) and not d.has(ns, "挑分類：捷運", True)
            and d.has(ns, "挑分類：醫療", True) and d.has(ns, "展開餐飲", True))
    d.tap(d.first(ns, "挑分類：醫療", True))
    d.time.sleep(0.8)
    ns = d.nodes()
    d.check("已經 3 個再點醫療：提示「最多 3 個，先取消一個再選」", d.has(ns, "最多 3 個，先取消一個再選", True))
    d.tap(d.first(ns, "挑分類：購物", True))
    d.time.sleep(0.6)
    d.tap(d.first(d.nodes(), "展開餐飲", True))
    d.time.sleep(0.8)
    ns = d.nodes()
    d.check("點餐飲的箭頭展開：看得到早餐、午餐", d.has(ns, "挑分類：早餐", True) and d.has(ns, "挑分類：午餐", True))
    d.tap(d.first(ns, "挑分類：早餐", True))
    d.time.sleep(0.6)
    d.tap(d.first(d.nodes(), "收起餐飲", True))
    d.time.sleep(0.8)
    ns = d.shot("選了早餐再收起來")
    d.check("收起來後餐飲旁邊寫「已選 早餐」", d.has(ns, "已選 早餐", True) and not d.has(ns, "挑分類：早餐", True), [n.text for n in ns if n.text][:20])
    d.tap_text("完成", exact=True, lowest=True)
    d.time.sleep(1.5)
    got = card_chips()
    d.shot("換成早餐之後")
    d.check("卡片換成餐飲、交通、早餐", sorted(got) == sorted(["餐飲", "交通", "早餐"]), got)
    # 再打開：選了子分類的餐飲一開始就展開
    d.tap_text("切換分類", exact=True)
    d.wait_text("要看哪幾個分類", timeout=8)
    ns = d.shot("再打開切換分類")
    d.check("再打開時，選了早餐的餐飲自動展開；交通（只選大分類）收起來",
            d.has(ns, "挑分類：早餐", True) and d.has(ns, "收起餐飲", True) and d.has(ns, "展開交通", True))
    d.tap_text("取消", exact=True, lowest=True)
    d.time.sleep(1)
    # 切到明細再回到統計還是一樣（統計頁往下捲過，上面的「月」看不到，用下面的分頁）
    f.tab("明細")
    d.time.sleep(1)
    f.tab("統計")
    d.time.sleep(1.5)
    to_card()
    got = card_chips()
    d.check("切到明細再回來，還是餐飲、交通、早餐", sorted(got) == sorted(["餐飲", "交通", "早餐"]), got)


@case(D, "信用卡轉出的轉帳（儲值悠遊卡）也能改入帳月份；繳卡費不能", visual=True)
def t_card_transfer_bill():
    s = S.Seed(f.today())
    s.transfer(0, 500, frm=S.CARD, to=S.CASH, note="topup")
    s.transfer(0, 200, frm=S.BANK, to=S.CARD, note="paycard")
    d.fresh(s.json())
    open_account("測試信用卡")
    d.time.sleep(1)
    # 修改這筆轉帳：有「入帳 N月」按鈕
    d.tap_text("topup", exact=True)
    f.edit_open()
    ns = d.shot("修改信用卡轉出的轉帳")
    chip = next((n for n in ns if n.text.startswith("入帳 ")), None)
    d.check("從信用卡轉出的轉帳也有「入帳 N月」按鈕", chip is not None, [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1.5)
    d.tap_text("多選", exact=True)
    d.time.sleep(1)
    d.tap_text("topup", exact=True)
    d.time.sleep(0.5)
    d.tap_text("paycard", exact=True)
    d.time.sleep(0.5)
    ns = d.shot("多選：點儲值和繳卡費")
    d.check("儲值可以勾、繳卡費不能勾：已選 1 筆", d.has(ns, "已選 1 筆", True) and d.has(ns, "改入帳月份（1 筆）", True), [n.text for n in ns if n.text][:20])
    t = f.today()
    cur = (t.year, t.month) if t.day <= 25 else ((t.year + (t.month == 12)), t.month % 12 + 1)
    nxt = (cur[0] + (cur[1] == 12), cur[1] % 12 + 1)
    d.tap_text("改入帳月份（1 筆）", exact=True)
    d.wait_text("1 筆改到哪一期帳單", timeout=8)
    d.tap_text(f"{nxt[0]} 年 {nxt[1]} 月帳單", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("改到下一期")
    d.check(f"這一期看不到 topup，paycard 還在", not d.has(ns, "topup", True) and d.has(ns, "paycard", True), [n.text for n in ns if n.text][:25])
    d.tap(next(n for n in d.nodes() if n.desc == "下個月"))
    d.time.sleep(1)
    ns = d.shot(f"切到 {nxt[1]} 月")
    d.check(f"{nxt[1]} 月那一期有 topup，標「入帳 {nxt[1]} 月」", d.has(ns, "topup", True) and any(f"入帳 {nxt[1]} 月" in n.text for n in ns), [n.text for n in ns if n.text][:25])


def sub_list():
    f.me_page("訂閱／固定扣款")
    d.wait_text("每月固定扣款", timeout=10)
    d.time.sleep(0.8)


def sub_save():
    """訂閱的新增／修改頁：往下捲到「儲存」按下去"""
    for _ in range(8):
        b = [n for n in d.nodes() if n.text == "儲存"]
        if b:
            d.tap(b[-1])
            d.time.sleep(1.2)
            return
        d.swipe(540, 1700, 540, 900, 400)
        d.time.sleep(0.4)
    raise TimeoutError("找不到「儲存」")


def sub_today_wd():
    return (f.today().weekday() + 1) % 7     # 0＝星期日


@case(D, "訂閱：從我的新增一個每月扣款，沒填名稱會提示，存好後清單有到期日和每月合計，首頁出現提醒", visual=True)
def t_sub_add():
    d.fresh(S.Seed(f.today()).json())
    sub_list()
    ns = d.shot("訂閱清單（空的）")
    d.check("空的：有說明、合計 $0", d.has(ns, "還沒有訂閱", False) and d.has(ns, "$0", True), [n.text for n in ns if n.text][:12])
    d.tap_text("＋ 新增訂閱", exact=True)
    d.wait_text("新增訂閱", timeout=8)
    d.time.sleep(0.8)
    sub_save()
    ns = d.shot("沒填就按儲存")
    d.check("名稱下面提示「請輸入名稱，例如 Netflix」", d.has(ns, "請輸入名稱，例如 Netflix", True), [n.text for n in ns if n.text][:15])
    d.fill(d.edits()[0], "Netflix")
    d.hide_ime()
    d.time.sleep(0.5)
    d.fill(next(e for e in d.edits() if d.is_amount(e)), "390")
    d.time.sleep(0.6)
    # 帳戶：點目前的（預設現金）換成測試信用卡
    d.tap(d.first(d.nodes(), "現金", False))
    d.wait_text("從哪個帳戶扣", timeout=8)
    d.tap_text("測試信用卡", exact=False, lowest=True)
    d.time.sleep(0.8)
    d.tap_text("選擇分類", exact=True)
    d.time.sleep(1)
    d.tap_text("娛樂", exact=True, lowest=True)
    d.time.sleep(0.8)
    ns = d.shot("填好")
    d.check("帳戶是測試信用卡、分類娛樂、每月", d.has(ns, "測試信用卡", False) and d.has(ns, "娛樂", True) and d.has(ns, "每月", True), [n.text for n in ns if n.text][:25])
    sub_save()
    d.wait_text("每月固定扣款", timeout=8)
    ns = d.shot("存好回到清單")
    t = f.today()
    d.check(f"清單有 Netflix $390、每月 {t.day} 號・測試信用卡、今天到期；合計 $390",
            d.has(ns, "Netflix", True) and d.has(ns, f"每月 {t.day} 號・測試信用卡", True) and d.has(ns, "今天到期", True)
            and sum(1 for n in ns if n.text == "$390") >= 2, [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1)
    ns = d.nodes()
    d.check("我的：寫「1 個・每月 $390」", d.has(ns, "1 個・每月 $390", True), [n.text for n in ns if n.text][:20])
    f.tab("明細")
    d.time.sleep(1.5)
    home_open("扣款")
    ns = d.shot("首頁提醒")
    d.check("首頁最上面：固定扣款到期了、Netflix、略過", d.has(ns, "固定扣款到期了", True) and d.has(ns, "Netflix", True) and d.has(ns, "略過", True),
            [n.text for n in ns if n.text][:20])


def sub_due_seed(**kw):
    """今天到期：Spotify $149（每月今天這一號・信用卡）、iCloud $90（每週今天星期幾・銀行）"""
    s = S.Seed(f.today(), **kw)
    s.sub("Spotify", 149, [f.today().day], cat=S.C_PLAY, acc=S.CARD, done_off=-1)
    s.sub("iCloud", 90, [sub_today_wd()], freq=0, cat=S.C_HOME, acc=S.BANK, done_off=-1)
    return s


@case(D, "訂閱：首頁提醒卡略過可以復原、按「記」記成一筆（標 #訂閱），記完提醒消失", visual=True)
def t_sub_home():
    d.fresh(sub_due_seed().json())
    d.time.sleep(1.5)
    home_open("扣款")
    ns = d.shot("兩筆到期")
    d.check("有 2 筆固定扣款還沒記、有「全部記」", d.has(ns, "有 2 筆固定扣款還沒記", True) and d.has(ns, "全部記", True), [n.text for n in ns if n.text][:20])
    skips = [n for n in ns if n.text == "略過"]
    d.tap(max(skips, key=lambda n: n.cy))       # 第二筆 iCloud
    d.time.sleep(0.6)
    ns = d.nodes()
    undo = d.first(ns, "復原", True)
    d.check("略過 iCloud：剩 1 筆，提示可以復原", d.has(ns, "固定扣款到期了", True) and not d.has(ns, "iCloud", True) and undo is not None, [n.text for n in ns if n.text][:20])
    if undo:
        d.tap(undo)
        d.time.sleep(1)
    ns = d.shot("復原略過")
    d.check("復原後 iCloud 回來，又是 2 筆", d.has(ns, "有 2 筆固定扣款還沒記", True) and d.has(ns, "iCloud", True), [n.text for n in ns if n.text][:20])
    d.tap(d.wait(lambda n: n.desc == "記 Spotify", 8, "記 Spotify"))
    d.time.sleep(1.2)
    ns = d.shot("記 Spotify")
    d.check("記好 Spotify：剩 iCloud；明細多一筆標 #訂閱",
            d.has(ns, "固定扣款到期了", True) and d.has(ns, "#訂閱", True) and d.has(ns, "已記 Spotify $149", True), [n.text for n in ns if n.text][:25])
    d.tap(d.wait(lambda n: n.desc == "記 iCloud", 8, "記 iCloud"))
    d.time.sleep(1.2)
    ns = d.shot("都記好")
    d.check("都記好：提醒卡不見了", no_remind(ns, "扣款") and not d.has(ns, "略過", True), [n.text for n in ns if n.text][:20])
    sub_list()
    ns = d.shot("清單")
    d.check("清單：兩個都寫下次扣款日", not any(n.text.endswith("到期") for n in ns) and sum(1 for n in ns if n.text.startswith("下次 ")) == 2, [n.text for n in ns if n.text][:20])


@case(D, "訂閱：好幾筆按「全部記」一次記好，可以一起復原", visual=True)
def t_sub_all():
    d.fresh(sub_due_seed().json())
    d.time.sleep(1.5)
    home_open("扣款")
    d.tap_text("全部記", exact=True)
    d.time.sleep(0.6)
    ns = d.nodes()
    undo = d.first(ns, "復原", True)
    d.check("全部記：提示「已記 2 筆固定扣款」、提醒卡不見", d.has(ns, "已記 2 筆固定扣款", True) and not d.has(ns, "全部記", True), [n.text for n in ns if n.text][:20])
    if undo:
        d.tap(undo)
        d.time.sleep(1.2)
    home_open("扣款")
    ns = d.shot("復原全部記")
    d.check("復原：又是 2 筆還沒記，明細沒有 #訂閱", d.has(ns, "有 2 筆固定扣款還沒記", True) and not d.has(ns, "#訂閱", True), [n.text for n in ns if n.text][:20])


@case(D, "訂閱：美金計價刷台幣卡，按「記」先確認匯率記成外幣消費；扣美元帳戶的直接記", visual=True)
def t_sub_fx():
    s = S.Seed(f.today(), usd=True)
    s.sub("Netflix", 1549, [f.today().day], cur="USD", acc=S.CARD, done_off=-1)
    s.sub("Domain", 500, [f.today().day], cur="USD", acc=S.USD, done_off=-1)
    d.fresh(s.json())
    d.time.sleep(1.5)
    home_open("扣款")
    ns = d.shot("外幣訂閱到期")
    d.check("提醒卡寫 US$15.49、US$5.00", d.has(ns, "US$15.49", True) and d.has(ns, "US$5.00", True), [n.text for n in ns if n.text][:20])
    d.tap(d.wait(lambda n: n.desc == "記 Netflix", 8, "記 Netflix"))
    d.wait_text("還沒請款（預估）", timeout=8)
    d.time.sleep(0.8)
    ns = d.shot("確認匯率")
    d.check("跳出 Netflix 視窗：預估 $488（匯率 31.5）", d.has(ns, "Netflix", True) and any("$488（US$15.49" in n.text for n in ns), [n.text for n in ns if n.text][:25])
    d.tap_text("確定", exact=True, lowest=True)
    d.time.sleep(1.2)
    ns = d.shot("記好 Netflix")
    d.check("記成外幣消費：剩 Domain，明細有 #訂閱", d.has(ns, "固定扣款到期了", True) and d.has(ns, "#訂閱", True), [n.text for n in ns if n.text][:25])
    d.tap(d.wait(lambda n: n.desc == "記 Domain", 8, "記 Domain"))
    d.time.sleep(1.2)
    ns = d.shot("記好 Domain")
    d.check("美元帳戶的直接記好（不跳視窗），提醒卡不見", no_remind(ns, "扣款") and not d.has(ns, "還沒請款（預估）", True), [n.text for n in ns if n.text][:20])


@case(D, "訂閱：修改記錄右上角 •••「設成固定扣款」，帶入那筆的內容，存好不會馬上再提醒", visual=True)
def t_sub_from_txn():
    s = S.Seed(f.today())
    s.expense(0, 1288, S.C_PLAY, acc=S.BANK, note="gym")
    d.fresh(s.json())
    d.time.sleep(1.5)
    d.tap_text("gym", exact=True)
    f.edit_open()
    d.tap(d.wait(lambda n: n.desc == "更多", 8, "更多"))
    d.time.sleep(0.6)
    d.tap_text("設成固定扣款", exact=True)
    d.wait_text("新增訂閱", timeout=8)
    d.time.sleep(0.8)
    ns = d.shot("帶入那筆的內容")
    d.check("名稱 gym、金額 1,288、帳戶測試銀行、分類娛樂",
            any(e.text == "gym" for e in d.edits()) and any("1,288" in n.text or "1288" in n.text for n in ns)
            and d.has(ns, "測試銀行", False) and d.has(ns, "娛樂", True), [n.text for n in ns if n.text][:25])
    sub_save()
    f.edit_open()
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.shot("回到首頁")
    d.check("今天這一次已經記了：首頁沒有提醒", no_remind(ns, "扣款"), [n.text for n in ns if n.text][:20])
    sub_list()
    ns = d.shot("清單")
    d.check("清單有 gym，寫下次扣款日", d.has(ns, "gym", True) and any(n.text.startswith("下次 ") for n in ns), [n.text for n in ns if n.text][:20])


@case(D, "訂閱：修改頁有「店家」，點了列出用過的店家；存好後按「記」，記出來的那筆帶上店家", visual=True)
def t_sub_shop():
    # 使用者 12/5：訂閱不能填店家（草圖 ci-out/sub_shop.png，選甲＋A）
    s = sub_due_seed()
    # 金額跟 Spotify 不一樣，免得被當成「已經有一筆」
    s.expense(s.back(3), 120, S.C_PLAY, acc=S.CARD)["shop"] = "Spotify AB"
    d.fresh(s.json())
    d.time.sleep(1.5)
    sub_list()
    d.tap_text("Spotify", exact=True)
    d.wait_text("修改訂閱", timeout=8)
    d.time.sleep(0.8)
    # 捲到標籤那格，店家格就不會貼在畫面最下面
    _scroll_find(lambda n: n.text.startswith("標籤（選填"))
    shop = d.first(d.nodes(), "店家", True) or _scroll_find(lambda n: n.desc == "店家")
    d.check("修改訂閱有「店家」格（在備註上面）", shop is not None)
    if shop is None:
        return
    d.tap(shop)
    d.time.sleep(1)
    ns = d.shot("點店家格")
    d.check("列出用過的店家 Spotify AB", d.has(ns, "用過的店家", True) and d.has(ns, "Spotify AB", True), [n.text for n in ns if n.text][:25])
    d.fill(d.wait(lambda n: n.desc == "店家", 8, "店家"), "SpotifyFamily")      # adb 打不了中文和空白
    d.hide_ime()
    d.time.sleep(0.5)
    sub_save()
    d.wait_text("每月固定扣款", timeout=8)
    d.tap_text("Spotify", exact=True)
    d.wait_text("修改訂閱", timeout=8)
    d.time.sleep(0.8)
    shop = _scroll_find(lambda n: n.text == "SpotifyFamily")
    d.shot("存好再打開")
    d.check("存好再打開：店家是 SpotifyFamily", shop is not None, [n.text for n in d.nodes() if n.text][-15:])
    d.tap_back()
    d.time.sleep(1)
    d.tap_back()
    d.time.sleep(1)
    f.tab("明細")
    d.time.sleep(1.5)
    home_open("扣款")
    d.tap(d.wait(lambda n: n.desc == "記 Spotify", 8, "記 Spotify"))
    d.time.sleep(1.2)
    ns = d.shot("記好 Spotify")
    d.check("記出來的那筆店家是 SpotifyFamily、標 #訂閱", d.has(ns, "SpotifyFamily", False) and d.has(ns, "#訂閱", True), [n.text for n in ns if n.text][:25])


@case(D, "訂閱：改成每 2 週、星期可以複選；暫停後清單寫已暫停、不算合計", visual=True)
def t_sub_week_pause():
    s = S.Seed(f.today())
    s.sub("Gym", 1000, [f.today().day], acc=S.BANK, done_off=0)
    d.fresh(s.json())
    sub_list()
    d.tap_text("Gym", exact=True)
    d.wait_text("修改訂閱", timeout=8)
    d.time.sleep(0.8)
    for _ in range(4):
        if d.has(d.nodes(), "每週", True):
            break
        d.swipe(540, 1600, 540, 1000, 400)
    d.tap_text("每週", exact=True)
    d.time.sleep(0.6)
    d.tap(next(n for n in d.nodes() if n.desc == "增加"))
    d.time.sleep(0.4)
    wd = sub_today_wd()
    other = 0 if wd != 0 else 3
    names = ["星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"]
    sw = None
    for _ in range(4):
        sw = next((n for n in d.nodes() if n.desc == names[other]), None)
        if sw:
            break
        d.swipe(540, 1600, 540, 1100, 400)
    d.tap(sw)
    d.time.sleep(0.5)
    ns = d.shot("每 2 週、開兩天")
    d.check("間隔寫「每 2 週」", d.has(ns, "每 2 週", True), [n.text for n in ns if n.text][:25])
    sub_save()
    d.wait_text("每月固定扣款", timeout=8)
    ns = d.shot("清單：每 2 週")
    want = "每 2 週的星期" + "、".join("日一二三四五六"[i] for i in sorted({wd, other}))
    d.check(f"清單寫「{want}・測試銀行」", d.has(ns, f"{want}・測試銀行", True), [n.text for n in ns if n.text][:20])
    d.tap_text("Gym", exact=True)
    d.wait_text("修改訂閱", timeout=8)
    p = None
    for _ in range(8):
        p = next((n for n in d.nodes() if n.desc == "暫停"), None)
        if p:
            break
        d.swipe(540, 1700, 540, 900, 400)
    # 剛捲完畫面可能還在動，點下去只會停住：確認開關真的打開了，沒有就再點一次
    for _ in range(3):
        d.tap(p)
        p = d.wait(lambda n: n.desc == "暫停", 5, "暫停開關")
        if p.checked:
            break
    sub_save()
    d.wait_text("每月固定扣款", timeout=8)
    ns = d.shot("暫停")
    d.check("清單寫已暫停，合計 $0", d.has(ns, "已暫停", True) and d.has(ns, "$0", True), [n.text for n in ns if n.text][:20])


@case(D, "預算卡點了跳出「錢花在哪」：依分類排行（點一列直接看明細）、改預算回到排行、單筆最大", visual=True)
def t_budget_rank():
    t = f.today()
    s = S.Seed(t, budget=1000)
    s.expense(0, 600, S.C_LUNCH, note="lunchR")
    s.expense(0, 500, S.C_3C, note="gadgetR")
    s.expense(0, 300, S.C_METRO, note="metroR")
    y, m = (t.year, t.month - 1) if t.month > 1 else (t.year - 1, 12)
    s.expense((t.replace(year=y, month=m, day=10) - t).days, 400, S.C_LUNCH, note="lastR")
    d.fresh(s.json())
    d.time.sleep(1.5)
    ns = d.shot("超出預算的卡片")
    d.check("預算卡寫已經超出預算、有「點這裡看錢花在哪 ›」", d.has(ns, "已經超出預算了！", True) and d.has(ns, "點這裡看錢花在哪  ›", True), [n.text for n in ns if n.text][:20])
    d.tap_text("點這裡看錢花在哪  ›", exact=True)
    d.wait_text(f"{t.month} 月錢花在哪", timeout=8)
    d.time.sleep(0.8)
    ns = d.shot("依分類")
    names = [n for n in ns if n.text in ("餐飲", "購物", "交通")]
    order = [n.text for n in sorted(names, key=lambda n: n.cy)]
    d.check("算預算的 $1,400・超出 $400；預算 $1,000；餐飲 > 購物 > 交通",
            d.has(ns, "算預算的 $1,400・超出 $400", True) and d.has(ns, "預算 $1,000", True) and order == ["餐飲", "購物", "交通"], ([n.text for n in ns if n.text][:25], order))
    d.check("每一列右邊是「›」（點了看明細），不會就地展開折線", any(n.desc == "看餐飲的明細" for n in ns) and not any(n.desc == "近 6 個月：餐飲" for n in ns),
            [n.desc for n in ns if n.desc][:25])
    # 改預算：換成預算設定，存好回到排行
    d.tap_text("預算 $1,000", exact=True)
    d.wait_text("預算設定", timeout=8)
    ns = d.nodes()
    d.check("排行收起來，只剩預算設定一層", not d.has(ns, f"{t.month} 月錢花在哪", True))
    d.fill(next(e for e in d.edits() if d.is_amount(e)), "2000")
    d.tap_text("儲存", exact=True, lowest=True)
    d.time.sleep(1.2)
    ns = d.shot("改好預算回到排行")
    d.check("回到排行：預算 $2,000、還剩 $600", d.has(ns, f"{t.month} 月錢花在哪", True) and d.has(ns, "預算 $2,000", True)
            and d.has(ns, "算預算的 $1,400・還剩 $600", True), [n.text for n in ns if n.text][:25])
    d.tap_text("單筆最大", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("單筆最大")
    amts = [n.text for n in sorted([n for n in ns if n.text in ("$600", "$500", "$300", "$400")], key=lambda n: n.cy)]
    d.check("單筆最大：$600、$500、$300（上個月的不算）", amts == ["$600", "$500", "$300"], amts)
    d.tap_text("lunchR", exact=False)
    f.edit_open()
    d.check("點一筆打開修改畫面", d.has(d.nodes(), "lunchR", False))
    d.tap_back()
    d.time.sleep(1.5)
    # 再打開：記得上次看的是單筆最大；切回依分類，點餐飲直接看明細
    d.tap_text("點這裡看錢花在哪  ›", exact=True)
    d.wait_text(f"{t.month} 月錢花在哪", timeout=8)
    d.time.sleep(0.6)
    d.check("再打開還是單筆最大", d.has(d.nodes(), "lunchR", False))
    d.tap_text("依分類", exact=True)
    d.time.sleep(0.6)
    d.tap_text("餐飲", exact=True)
    d.wait_text("近 12 個月", timeout=10)
    ns = d.shot("看明細")
    d.check("打開餐飲的下鑽頁：近 12 個月、這個月 $600", d.has(ns, "近 12 個月", True) and d.has(ns, "$600", True), [n.text for n in ns if n.text][:20])


@case(D, "常用記帳往左滑可以刪除、可以復原；修改頁的垃圾桶是紅色", visual=True)
def t_tpl_swipe_delete():
    d.fresh(tpl_seed().json())
    f.me_page("常用記帳")
    row = d.first(d.nodes(), "捷運", True)
    f.swipe_row_left(row)
    d.time.sleep(0.8)
    d.tap_text("刪除", exact=True)
    d.time.sleep(0.6)
    ns = d.nodes()
    undo = d.first(ns, "復原", True)
    d.check("捷運不見了，提示可以復原", not d.has(ns, "捷運", True) and d.has(ns, "已刪除常用記帳「捷運」", True) and undo is not None, [n.text for n in ns if n.text][:20])
    if undo:
        d.tap(undo)
        d.time.sleep(1)
    names = [n for n in d.nodes() if n.text in ("早餐", "捷運", "午餐")]
    order = [n.text for n in sorted(names, key=lambda n: n.cy)]
    d.shot("復原")
    d.check("復原後捷運回到原本的位置（第二個）", order == ["早餐", "捷運", "午餐"], order)
    d.tap_text("午餐", exact=True)
    d.time.sleep(1.5)
    d.shot("修改常用記帳：紅色垃圾桶")
    d.check("修改頁右上角有刪除", any(n.desc == "刪除" for n in d.nodes()))


# ───────────────────────── 投資成效折線 ─────────────────────────
def trend_desc(ns):
    """投資成效折線的說明文字（範圍、金額或報酬率、幾點）"""
    return next((n.desc for n in ns if n.desc.startswith("投資成效折線")), "")


@case(D, "投資帳戶頁有投資成效折線：買超過 3 個月預設看 3 個月、可以切換報酬率和範圍，點持股打開持股頁", visual=True)
def t_invest_trend():
    s = empty_seed(invest=True)
    s.trade(-100, "0050", True, 10, 100, 0, "元大50", market="TW")
    s.price("0050", -60, 110)
    s.price("0050", -30, 120)
    s.price("0050", 0, 130)
    d.fresh(s.json())
    open_account("測試證券")
    ns = d.shot("投資帳戶頁")
    desc = trend_desc(ns)
    d.check("有「投資成效」卡片，預設看 3 個月、金額", d.has(ns, "投資成效", True) and desc.startswith("投資成效折線（3 個月，金額"), desc)
    d.check("現值 $1,300、成本 $1,000", "現值 $1,300" in desc and "成本 $1,000" in desc, desc)
    d.check("圖下面：3 個月來 +$300", d.has(ns, "3 個月來 +$300", True), [n.text for n in ns if "來" in n.text])
    d.check("有範圍 1 個月／3 個月／1 年／全部", all(d.has(ns, t, True) for t in ("1 個月", "3 個月", "1 年", "全部")))
    d.tap_text("報酬率", exact=True)
    d.time.sleep(1)
    ns = d.shot("切換報酬率")
    d.check("切成報酬率：目前 +30.0%", trend_desc(ns).startswith("投資成效折線（3 個月，報酬率") and d.has(ns, "目前 +30.0%", True), [trend_desc(ns)] + [n.text for n in ns if "%" in n.text])
    d.tap_text("1 個月", exact=True)
    d.time.sleep(1)
    ns = d.shot("切到 1 個月")
    d.check("範圍換成 1 個月", trend_desc(ns).startswith("投資成效折線（1 個月"), trend_desc(ns))
    row = d.first(ns, "元大50 0050", True)
    if row is None:
        d.scroll_down(1)
        row = d.first(d.nodes(), "元大50 0050", True)
    d.tap(row)
    d.wait_text("這一檔的買賣與股利記錄", timeout=10)
    d.time.sleep(1)
    ns = d.shot("持股頁")
    d.check("持股頁有「這一檔的成效」折線（自己的範圍，預設 3 個月）", d.has(ns, "這一檔的成效", True) and trend_desc(ns).startswith("投資成效折線（3 個月"), trend_desc(ns))
    d.check("持股頁：市值 $1,300、10 股、均價 → 現價", d.has(ns, "$1,300", True) and any("10 股・均價" in n.text for n in ns), [n.text for n in ns if n.text][:20])


@case(D, "帳戶頁投資標題有「看成效 ›」：全部投資帳戶加起來、各帳戶報酬率；剛開始投資預設看 1 個月；總資產頁也有投資成效卡片", visual=True)
def t_invest_all():
    s = empty_seed(invest=True)
    s.trade(-20, "0050", True, 10, 100, 0, "元大50", market="TW")
    s.price("0050", 0, 150)
    d.fresh(s.json())
    acc_tab()
    ns = d.shot("帳戶頁")
    d.check("投資分組有「看成效 ›」", d.has(ns, "看成效 ›", True), [n.text for n in ns if n.text][:30])
    d.tap_text("看成效 ›", exact=True)
    d.wait_text("全部投資", timeout=10)
    d.time.sleep(1)
    ns = d.shot("全部投資")
    d.check("持股市值 $1,500、投資成效、各帳戶", d.has(ns, "$1,500", True) and d.has(ns, "投資成效", True) and d.has(ns, "各帳戶", True), [n.text for n in ns if n.text][:30])
    d.check("第一次買進不到 3 個月：預設看 1 個月", trend_desc(ns).startswith("投資成效折線（1 個月"), trend_desc(ns))
    acc = [n for n in ns if n.text == "測試證券"]
    if not acc:
        d.scroll_down(1)
        acc = [n for n in d.nodes() if n.text == "測試證券"]
    d.check("各帳戶列出測試證券、+$500（+50.0%）", bool(acc) and d.has(d.nodes(), "+$500（+50.0%）", True))
    if acc:
        d.tap(acc[0])
        d.wait_text("帳戶總值", timeout=10)
        d.time.sleep(1)
        ns = d.shot("點了進測試證券")
        d.check("進到測試證券的帳戶頁", d.has(ns, "持股市值", True))
    acc_tab()
    d.tap_text("總資產", exact=True)
    d.time.sleep(2)
    for _ in range(3):
        ns = d.nodes()
        if d.has(ns, "投資成效", True):
            break
        d.scroll_down(1)
    ns = d.shot("總資產頁")
    d.check("總資產頁有「投資成效」卡片", d.has(ns, "投資成效", True) and trend_desc(ns).startswith("投資成效折線"), [n.text for n in ns if n.text][:30])


@case(D, "訂閱到期通知：打開開關要通知權限，到期那天由吉祥物發通知，按「記好了」就記一筆", visual=True)
def t_sub_notify():
    s = S.Seed(f.today())
    s.sub("Netflix", 390, [f.today().day], done_off=-1)
    d.fresh(s.json())
    sub_list()
    ns = d.shot("訂閱頁")
    sw = next((n for n in ns if n.desc == "到期通知" and n.checkable), None)
    d.check("最上面有「到期通知」開關，預設關著", sw is not None and not sw.checked, [n.desc for n in ns if n.checkable])
    if sw:
        d.tap(sw)
        d.time.sleep(2)
        allow = next((n for n in d.nodes() if n.text in ("Allow", "允許", "ALLOW")), None)
        if allow:
            d.shot("系統問通知權限")
            d.tap(allow)
            d.time.sleep(1.5)
    ns = d.shot("打開到期通知")
    d.check("打開後有幾點提醒（早上 9:00）、沒記的話再提醒（預設 2 天）、提前提醒",
            d.has(ns, "早上 9:00 ›", True) and d.has(ns, "每天", True) and d.has(ns, "前 1 天", True) and d.has(ns, "之後 2 天同一時間再提醒"),
            [n.text for n in ns if n.text][:30])
    d.tap_text("每天", exact=True)
    d.time.sleep(1)
    ns = d.shot("改成每天")
    d.check("選「每天」：說明變成每天再提醒直到記了或略過", d.has(ns, "每天同一時間再提醒，直到記了或略過"), [n.text for n in ns if "提醒" in n.text])
    # 模擬到了提醒時間（App 每天定時做的檢查）
    d.sh(f"am broadcast -n {d.PKG}/tw.moneybook.app.notify.SubBootReceiver -a tw.moneybook.app.SUB_CHECK")
    d.time.sleep(2)
    d.sh("cmd statusbar expand-notifications")
    d.time.sleep(2)
    ns = d.shot("通知欄")
    d.check("吉祥物發的通知：小鹿：Netflix 今天扣款喔", d.has(ns, "小鹿：Netflix 今天扣款喔"), [n.text for n in ns if n.text][:25])
    btn = d.first(ns, "記好了", True)
    d.check("通知上有「記好了」「略過這次」", btn is not None and d.has(ns, "略過這次", True))
    if btn:
        d.tap(btn)
        d.time.sleep(2.5)
    ns = d.shot("按了記好了")
    d.check("按了之後通知收掉", not d.has(ns, "小鹿：Netflix 今天扣款喔"), [n.text for n in ns if n.text][:25])
    d.sh("cmd statusbar collapse")
    d.time.sleep(1)
    to_main()
    f.tab("明細")
    d.time.sleep(1.5)
    ns = d.shot("首頁")
    d.check("首頁的到期提醒卡不見了，多了一筆 $390", no_remind(ns, "扣款") and d.has(ns, "$390"), [n.text for n in ns if n.text][:25])


@case(D, "刷卡通知第一步：先帶你開通知存取權，再選 App、對應卡片；勾選的 App 跳的通知會列在收到的通知", visual=True)
def t_card_noti():
    d.fresh(S.Seed(f.today()).json())
    comp = f"{d.PKG}/tw.moneybook.app.notify.CardNotiListener"
    d.sh(f"cmd notification disallow_listener {comp}")
    f.me_page("刷卡通知")
    ns = d.shot("還沒開通知存取權")
    d.check("先帶你開權限：有「打開通知存取權」和「前往」", d.has(ns, "打開通知存取權", True) and d.has(ns, "前往", True), [n.text for n in ns if n.text][:20])
    # 用指令打開通知存取權（等同使用者在系統設定打開），通知欄先放一則「銀行」通知（由 Shell 發的）
    d.sh(f"cmd notification allow_listener {comp}")
    d.sh("cmd notification post -t '國泰世華銀行' bank1 '刷卡測試：這則是勾選前發的'")
    d.time.sleep(2)
    d.tap_back()
    d.time.sleep(1)
    f.me_page("刷卡通知")
    d.time.sleep(1)
    ns = d.shot("選 App")
    row = next((n for n in ns if n.text in ("Shell", "com.android.shell")), None)
    d.check("開好權限自動到「選 App」，通知欄裡有通知的 App（Shell）列在前面", row is not None and d.has(ns, "下一步", True), [n.text for n in ns if n.text][:25])
    d.tap_text("下一步", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("沒勾就按下一步")
    d.check("沒勾任何 App：提示「請至少勾選一個 App」", d.has(ns, "請至少勾選一個 App", True))
    if row:
        d.tap(row)
        d.time.sleep(0.6)
    d.tap_text("下一步", exact=True)
    d.time.sleep(1)
    ns = d.shot("對應卡片")
    d.check("下一步是「Shell 的通知是哪幾張卡？」", any(n.text.endswith("的通知是哪幾張卡？") for n in ns), [n.text for n in ns if n.text][:20])
    d.tap_text("測試信用卡", exact=True)
    d.time.sleep(0.6)
    d.tap_text("完成", exact=True)
    d.time.sleep(1)
    ns = d.shot("總覽")
    d.check("總覽：正在收集、讀哪些 App 寫了測試信用卡；勾選前發的那則不算", d.has(ns, "正在收集刷卡通知", True) and d.has(ns, "測試信用卡", False)
            and not d.has(ns, "這則是勾選前發的"), [n.text for n in ns if n.text][:25])
    d.sh("cmd notification post -S bigtext -t '國泰世華銀行' bank2 '【刷卡通知】金額NT$2元 卡號末四碼1234於 2026/11/13 09:11在OP錢包統一超商刷卡，點擊查看消費明細'")
    d.time.sleep(3)
    ns = d.shot("收到一則")
    d.check("勾選的 App 跳的通知出現在「收到的通知」：標題和內文都在", d.has(ns, "國泰世華銀行", True) and d.has(ns, "統一超商刷卡"), [n.text for n in ns if n.text][-12:])


def push_test_picture():
    """放一張測試用的圖片到手機相簿：淺灰底、中間一個橘色圓（給選相片、去背用），用純 Python 產生 PNG"""
    import zlib, struct, os
    n = 300
    rows = []
    for y in range(n):
        row = bytearray([0])
        for x in range(n):
            inside = (x - 150) ** 2 + (y - 150) ** 2 < 90 ** 2
            row += bytes((240, 140, 60) if inside else (232, 232, 228))
        rows.append(bytes(row))
    raw = b"".join(rows)
    def chunk(t, data):
        return struct.pack(">I", len(data)) + t + data + struct.pack(">I", zlib.crc32(t + data) & 0xffffffff)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", n, n, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")
    path = os.path.join(d.OUT, "_pic.png")
    with open(path, "wb") as f_:
        f_.write(png)
    d.adb("push", path, "/sdcard/Pictures/moneybook_test_icon.png")
    d.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/moneybook_test_icon.png")
    d.sh("content call --uri content://media --method scan_volume --arg external_primary")
    d.time.sleep(2)


def pick_first_picture(label):
    """在手機內建的選相片畫面點第一張圖"""
    for _ in range(10):
        ns = d.nodes()
        cands = [n for n in ns if ("Photo" in n.desc or "相片" in n.desc or "圖片" in n.desc) and n.clickable and n.cy > 300]
        if cands:
            d.shot(label)
            d.tap(sorted(cands, key=lambda n: (n.cy, n.cx))[0])
            d.time.sleep(2.5)
            return True
        d.time.sleep(1)
    d.shot(label + "（找不到圖片）")
    return False


@case(D, "帳戶、分類可以用自己的圖片：選相片、調整位置；分類還可以點背景去背", visual=True)
def t_own_pictures():
    d.fresh(f.base_seed())
    push_test_picture()
    open_account("測試銀行")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    ns = d.shot("編輯帳戶")
    d.check("編輯帳戶只有帳戶資訊，圖示的東西不在這裡", d.has(ns, "帳戶類型", True) and not d.has(ns, "文字徽章", True) and not d.has(ns, "圖片", True), [n.text for n in ns if n.text][:20])
    icon_open()
    ns = d.nodes()
    d.check("選圖示分「圖示」「文字」「圖片」", all(d.has(ns, t, True) for t in ("圖示", "文字", "圖片")), [n.text for n in ns if n.text][:20])
    icon_tab("圖片")
    d.tap_text("從相簿選一張", exact=True)
    d.time.sleep(3)
    ok = pick_first_picture("選相片（帳戶）")
    d.check("打開手機內建的選相片、點了第一張", ok)
    try:
        d.wait_text("調整圖示範圍", timeout=10)
        ns = d.shot("調整位置")
        d.check("跳出調整位置：有「重來」「完成」", d.has(ns, "重來", True) and d.has(ns, "完成", True))
        # 拖動圖片（會跑到限制圖片範圍的地方；圖片剛好跟框一樣大時曾經閃退）
        area = next((n for n in ns if n.desc == "調整圖示範圍"), None)
        if area:
            d.swipe(area.cx, area.cy, area.cx + 200, area.cy + 150, 400)
            d.time.sleep(0.6)
            d.swipe(area.cx, area.cy, area.cx - 300, area.cy - 300, 400)
            d.time.sleep(0.8)
        ns = d.shot("拖動之後")
        d.check("拖動之後沒有閃退，還在調整位置", d.has(ns, "調整圖示範圍", True), [n.text for n in ns if n.text][:10])
        d.check("九宮格預設開著", any(n.desc == "格線：開" for n in ns), [n.desc for n in ns if n.desc][:10])
        g = next((n for n in ns if n.desc == "格線：開"), None)
        if g:
            d.tap(g)
            d.time.sleep(0.6)
            ns = d.shot("關掉格線")
            d.check("按「格線」關掉，再按打開", any(n.desc == "格線：關" for n in ns))
            d.tap(next(n for n in ns if n.desc == "格線：關"))
            d.time.sleep(0.6)
        d.tap_text("完成", exact=True, lowest=True)
        d.wait_text("加貼紙、文字", timeout=8)     # 調整位置之後多一步加貼紙（這裡略過）
        d.tap_text("略過", exact=True)
        d.time.sleep(1.5)
    except TimeoutError:
        d.check("跳出調整位置、加貼紙", False)
    ns = d.shot("帳戶用了圖片")
    d.check("回到選圖示：有「加貼紙」「調整位置」", d.has(ns, "加貼紙", True) and d.has(ns, "調整位置", True), [n.text for n in ns if n.text][:25])
    icon_ok()
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    d.shot("存好的帳戶")
    # 分類
    to_main()
    f.me_page("分類管理")
    find_scroll("餐飲")
    d.tap_text("餐飲", exact=True)
    d.wait_text("編輯分類", timeout=8)
    icon_open()
    ns = d.shot("選圖示")
    d.check("分類選圖示分「圖示」「圖片」，沒有「文字」", d.has(ns, "圖示", True) and d.has(ns, "圖片", True) and not d.has(ns, "文字", True), [n.text for n in ns if n.text][:15])
    icon_tab("圖片")
    d.tap_text("從相簿選一張", exact=True)
    d.time.sleep(3)
    pick_first_picture("選相片（分類）")
    try:
        d.wait_text("調整圖示範圍", timeout=10)
        d.tap_text("完成", exact=True, lowest=True)
        d.wait_text("去背", timeout=8)
        ns = d.shot("去背")
        d.check("調整位置之後到去背：有點背景、擦掉、補回、不去背", all(d.has(ns, t, True) for t in ("點背景", "擦掉", "補回", "不去背")), [n.text for n in ns if n.text][:20])
        area = next((n for n in ns if n.desc == "去背的圖"), None)
        if area:
            d.tap_xy(area.x1 + 20, area.y1 + 20)          # 點左上角的淺灰背景
            d.time.sleep(1)
        d.shot("點了背景")
        d.tap_text("完成", exact=True, lowest=True)
        d.wait_text("加貼紙、文字", timeout=8)
        d.tap_text("略過", exact=True)
        d.time.sleep(1.5)
    except TimeoutError:
        d.check("跳出調整位置、去背、加貼紙", False)
    ns = d.shot("分類用了圖片")
    d.check("回到選圖示：有「去背」「加貼紙」", d.has(ns, "去背", True) and d.has(ns, "加貼紙", True), [n.text for n in ns if n.text][:25])
    icon_ok()
    ns = d.shot("按完成回到編輯分類")
    d.check("編輯分類只有名稱、顏色、預算設定，沒有圖片的按鈕", d.has(ns, "顏色", True) and not d.has(ns, "去背", True), [n.text for n in ns if n.text][:20])
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    d.shot("分類管理")


def push_tall_picture():
    """放一張很長的橘色圖（120×1000）到相簿：調整畫面一打開，圖的上下就會超出中間那塊範圍"""
    import zlib, struct, os
    w, h = 120, 1000
    row = b"\x00" + bytes((240, 140, 60)) * w
    raw = row * h
    def chunk(t, data):
        return struct.pack(">I", len(data)) + t + data + struct.pack(">I", zlib.crc32(t + data) & 0xffffffff)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")
    path = os.path.join(d.OUT, "_tall.png")
    with open(path, "wb") as f_:
        f_.write(png)
    d.adb("push", path, "/sdcard/Pictures/moneybook_test_tall.png")
    d.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/moneybook_test_tall.png")
    d.sh("content call --uri content://media --method scan_volume --arg external_primary")
    d.time.sleep(2)


def orange_ratio(png_path, n):
    """截圖裡某個元件範圍內，橘色（測試圖的顏色）佔多少"""
    from PIL import Image
    im = Image.open(png_path).convert("RGB")
    crop = im.crop((max(n.x1, 0), max(n.y1, 0), min(n.x2, im.width), min(n.y2, im.height)))
    px = list(crop.getdata())
    if not px:
        return 0.0
    return sum(1 for r, g, b in px if r > 215 and 115 < g < 165 and b < 90) / len(px)


@case(D, "調整圖示範圍：很長的圖超出範圍時，不會蓋到上面的「格線」「取消」和下面的按鈕", visual=True)
def t_crop_clip():
    import os
    d.fresh(f.base_seed())
    push_tall_picture()
    open_account("測試銀行")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    icon_open()
    icon_tab("圖片")
    d.tap_text("從相簿選一張", exact=True)
    d.time.sleep(3)
    d.check("選了那張很長的圖", pick_first_picture("選相片"))
    try:
        d.wait_text("調整圖示範圍", timeout=10)
    except TimeoutError:
        d.check("跳出調整位置", False)
        return
    d.time.sleep(1)
    ns = d.shot("很長的圖剛打開")
    png = os.path.join(d.CURRENT.dir, f"{d.CURRENT._n:02d}.png")
    for label in ("取消", "重來", "完成"):
        n = d.first(ns, label, True)
        r = orange_ratio(png, n) if n else 1.0
        d.check(f"「{label}」沒有被圖蓋住", n is not None and r < 0.05, f"橘色 {r:.0%}")
    g = next((n for n in ns if n.desc.startswith("格線")), None)
    r = orange_ratio(png, g) if g else 1.0
    d.check("「格線」按鈕沒有被圖蓋住", g is not None and r < 0.05, f"橘色 {r:.0%}")
    area = next((n for n in ns if n.desc == "調整圖示範圍"), None)
    r = orange_ratio(png, area) if area else 0.0
    d.check("中間那塊範圍裡看得到圖", r > 0.15, f"橘色 {r:.0%}")
    if area:
        # 往下拖到底：圖的上面露出來，還是不能蓋到上面的按鈕
        d.swipe(area.cx, area.y1 + 80, area.cx, area.y2 - 40, ms=600)
        d.time.sleep(1)
    ns = d.shot("往下拖之後")
    png = os.path.join(d.CURRENT.dir, f"{d.CURRENT._n:02d}.png")
    n = d.first(ns, "取消", True)
    r = orange_ratio(png, n) if n else 1.0
    d.check("拖動之後「取消」還是沒有被蓋住", n is not None and r < 0.05, f"橘色 {r:.0%}")
    d.tap_text("完成", exact=True, lowest=True)
    try:
        d.wait_text("加貼紙、文字", timeout=8)     # 調整位置之後多一步加貼紙（這裡略過）
        d.tap_text("略過", exact=True)
    except TimeoutError:
        pass
    d.time.sleep(1.5)
    ns = d.shot("回到選圖示")
    d.check("按「完成」、略過加貼紙，回到選圖示", d.has(ns, "調整位置", True))


def deco_area():
    ns = d.nodes()
    return next((n for n in ns if n.desc.startswith("加貼紙的圖")), None), ns


def deco_count(area):
    import re
    m = re.search(r"(\d+) 個", area.desc if area else "")
    return int(m.group(1)) if m else -1


def deco_pos(area):
    import re
    m = re.search(r"位置 (\d+),(\d+)", area.desc if area else "")
    return (int(m.group(1)), int(m.group(2))) if m else None


def deco_point(area, fx, fy):
    """加貼紙畫面上，圖片的 (fx, fy)（0～1）在螢幕上的位置（圖片四周留了 24dp 給「×」）"""
    import re
    out = d.sh("wm density")
    nums = [int(x) for x in re.findall(r"(\d+)", out or "")]
    dens = (nums[-1] if nums else 420) / 160
    m = 24 * dens
    side = (area.x2 - area.x1) - 2 * m
    return int(area.x1 + m + fx * side), int(area.y1 + m + fy * side)


def deco_add_sticker(tab=None):
    d.tap_text("＋ 貼紙", exact=True)
    d.wait_text("選一個貼紙", timeout=8)
    if tab:
        d.tap_text(tab, exact=True)
        d.time.sleep(0.8)
    ns = d.shot("選貼紙" + (f"（{tab}）" if tab else ""))
    first = next((n for n in ns if n.desc.startswith("貼紙 ")), None)
    if first:
        d.tap(first)
        d.time.sleep(1)
    return first


def deco_add_text(t):
    d.tap_text("＋ 文字", exact=True)
    d.wait_text("加文字", timeout=8)
    e = d.edits()
    if e:
        d.fill(e[0], t)
    d.hide_ime()
    d.tap_text("放上去", exact=True)
    d.time.sleep(1)


@case(D, "自己的圖片加貼紙、文字：選貼紙、拖動、加文字、刪掉、復原，存好後再打開還能改", visual=True)
def t_pic_stickers():
    d.fresh(f.base_seed())
    push_test_picture()
    open_account("測試銀行")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    icon_open()
    icon_tab("圖片")
    d.tap_text("從相簿選一張", exact=True)
    d.time.sleep(3)
    d.check("選了圖片", pick_first_picture("選相片"))
    d.wait_text("調整圖示範圍", timeout=10)
    d.tap_text("完成", exact=True, lowest=True)
    try:
        d.wait_text("加貼紙、文字", timeout=8)
    except TimeoutError:
        d.check("調整位置之後到「加貼紙、文字」", False)
        return
    area, ns = deco_area()
    d.shot("加貼紙、文字")
    d.check("有「＋ 貼紙」「＋ 文字」「復原」「略過」「完成」「實際大小」",
            all(d.has(ns, t, True) for t in ("＋ 貼紙", "＋ 文字", "復原", "略過", "完成", "實際大小")), [n.text for n in ns if n.text][:20])
    d.check("一開始沒有貼紙", deco_count(area) == 0, area.desc if area else "找不到圖")
    # 選貼紙：四個分頁
    d.tap_text("＋ 貼紙", exact=True)
    d.wait_text("選一個貼紙", timeout=8)
    ns = d.shot("選貼紙")
    d.check("貼紙有圖案、表情、吉祥物、自己的四個分頁", all(d.has(ns, t, True) for t in ("圖案", "表情", "吉祥物", "自己的")))
    d.tap_text("吉祥物", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("吉祥物分頁")
    d.check("吉祥物分頁有吉祥物貼紙", any(n.desc.startswith("貼紙 mascot:") for n in ns))
    d.tap_text("圖案", exact=True)
    d.time.sleep(0.8)
    ns = d.nodes()
    first = next((n for n in ns if n.desc.startswith("貼紙 img:")), None)
    d.check("圖案分頁有內建圖案", first is not None)
    if first:
        d.tap(first)
        d.time.sleep(1)
    area, ns = deco_area()
    d.shot("放了一個貼紙")
    d.check("放上去 1 個、自動選取", deco_count(area) == 1 and "選取 貼紙" in area.desc, area.desc if area else "")
    d.check("選取時左上角有「×」", any(n.desc == "刪掉這個" for n in ns))
    # 拖動
    before = deco_pos(area)
    if before and area:
        x, y = deco_point(area, before[0] / 100, before[1] / 100)
        d.swipe(x, y, x + 180, y + 120, ms=700)
        d.time.sleep(1)
    area, ns = deco_area()
    after = deco_pos(area)
    d.shot("拖動之後")
    d.check("拖動後位置往右下移", before and after and after[0] > before[0] + 5 and after[1] > before[1] + 5, f"{before} → {after}")
    # 點空白處取消選取
    if area:
        x, y = deco_point(area, 0.95, 0.05)
        d.tap_xy(x, y)
        d.time.sleep(0.8)
    area, ns = deco_area()
    d.check("點空白的地方取消選取（「×」不見）", area and "選取" not in area.desc and not any(n.desc == "刪掉這個" for n in ns), area.desc if area else "")
    # 文字：沒打字按「放上去」會提示
    d.tap_text("＋ 文字", exact=True)
    d.wait_text("加文字", timeout=8)
    ns = d.shot("加文字")
    d.check("加文字有顏色、白色外框", any(n.desc.startswith("文字顏色") for n in ns) and d.has(ns, "白色外框", True))
    d.tap_text("放上去", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("沒打字就按放上去")
    d.check("沒打字會提示「請輸入文字」", d.has(ns, "請輸入文字", True))
    e = d.edits()
    if e:
        d.fill(e[0], "AB")
    d.hide_ime()
    col = next((n for n in d.nodes() if n.desc.startswith("文字顏色 5")), None)
    if col:
        d.tap(col)
    d.tap_text("放上去", exact=True)
    d.time.sleep(1)
    area, ns = deco_area()
    d.shot("加了文字")
    d.check("加了文字：2 個、選取文字「AB」", deco_count(area) == 2 and "文字「AB」" in area.desc, area.desc if area else "")
    # 再點一下選取中的文字：可以改
    pos = deco_pos(area)
    if pos and area:
        x, y = deco_point(area, pos[0] / 100, pos[1] / 100)
        d.tap_xy(x, y)
        d.time.sleep(1)
    ns = d.shot("點選取中的文字")
    d.check("點選取中的文字跳出「改文字」", d.has(ns, "改文字", True))
    if d.has(ns, "改文字", True):
        e = d.edits()
        if e:
            d.fill(e[0], "CD")
        d.hide_ime()
        d.tap_text("好", exact=True)
        d.time.sleep(1)
    area, ns = deco_area()
    d.check("文字改成「CD」", area and "文字「CD」" in area.desc, area.desc if area else "")
    # 刪掉、復原
    x_btn = next((n for n in ns if n.desc == "刪掉這個"), None)
    if x_btn:
        d.tap(x_btn)
        d.time.sleep(1)
    area, ns = deco_area()
    d.check("按「×」刪掉：剩 1 個", deco_count(area) == 1, area.desc if area else "")
    d.tap_text("復原", exact=True)
    d.time.sleep(1)
    area, ns = deco_area()
    d.shot("復原之後")
    d.check("按「復原」回來：2 個", deco_count(area) == 2, area.desc if area else "")
    d.tap_text("完成", exact=True, lowest=True)
    d.time.sleep(1.5)
    ns = d.shot("回到選圖示")
    d.check("回到選圖示：有「加貼紙」「調整位置」", all(d.has(ns, t, True) for t in ("加貼紙", "調整位置")), [n.text for n in ns if n.text][:25])
    icon_ok()
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    d.shot("存好的帳戶")
    # 重開 App 再打開：貼紙、文字還在，可以再改
    d.restart()
    open_account("測試銀行")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    icon_open()
    ns = d.nodes()
    d.check("重開後打開在「圖片」、還有「加貼紙」（沒有這次選的原圖，所以沒有「調整位置」）", d.has(ns, "加貼紙", True) and not d.has(ns, "調整位置", True))
    d.tap_text("加貼紙", exact=True)
    try:
        d.wait_text("加貼紙、文字", timeout=8)
        area, ns = deco_area()
        d.shot("重開後再加貼紙")
        d.check("貼紙、文字都還在（2 個），可以再改", deco_count(area) == 2, area.desc if area else "")
        d.check("已經存好的圖，左下是「取消」", d.has(ns, "取消", True))
        d.tap_text("取消", exact=True)
        d.time.sleep(1)
    except TimeoutError:
        d.check("重開後按「加貼紙」打開加貼紙畫面", False)
    d.tap_text("取消", exact=True, lowest=True)


@case(D, "分類、帳本的自己的圖片也能加貼紙；再去背後貼紙還在", visual=True)
def t_pic_stickers_cat_book():
    d.fresh(f.base_seed())
    push_test_picture()
    to_main()
    f.me_page("分類管理")
    find_scroll("餐飲")
    d.tap_text("餐飲", exact=True)
    d.wait_text("編輯分類", timeout=8)
    icon_open()
    icon_tab("圖片")
    d.tap_text("從相簿選一張", exact=True)
    d.time.sleep(3)
    pick_first_picture("選相片（分類）")
    try:
        d.wait_text("調整圖示範圍", timeout=10)
        d.tap_text("完成", exact=True, lowest=True)
        d.wait_text("不去背", timeout=8)
        d.tap_text("不去背", exact=True)
        d.wait_text("加貼紙、文字", timeout=8)
        d.shot("分類：不去背之後到加貼紙")
        d.check("分類：調整位置 → 去背（不去背）→ 加貼紙", True)
        d.tap_text("略過", exact=True)
        d.time.sleep(1.2)
    except TimeoutError:
        d.check("分類：調整位置 → 去背 → 加貼紙", False)
        return
    ns = d.shot("分類用了圖片")
    d.check("選圖示有「去背」「加貼紙」「調整位置」", all(d.has(ns, t, True) for t in ("去背", "加貼紙", "調整位置")), [n.text for n in ns if n.text][:25])
    d.tap_text("加貼紙", exact=True)
    d.wait_text("加貼紙、文字", timeout=8)
    deco_add_sticker("吉祥物")
    area, ns = deco_area()
    d.check("分類的圖加了一個吉祥物貼紙", deco_count(area) == 1 and "mascot:" in area.desc, area.desc if area else "")
    d.tap_text("完成", exact=True, lowest=True)
    d.time.sleep(1.2)
    # 再去背：點背景後貼紙還在
    d.tap_text("去背", exact=True)
    try:
        d.wait_text("點背景", timeout=8)
        ns = d.nodes()
        a = next((n for n in ns if n.desc == "去背的圖"), None)
        if a:
            d.tap_xy(a.x1 + 20, a.y1 + 20)
            d.time.sleep(1)
        d.shot("再去背")
        d.tap_text("完成", exact=True, lowest=True)
        d.time.sleep(1.2)
    except TimeoutError:
        d.check("按「去背」打開去背畫面", False)
    d.tap_text("加貼紙", exact=True)
    try:
        d.wait_text("加貼紙、文字", timeout=8)
        area, ns = deco_area()
        d.shot("去背後再看貼紙")
        d.check("去背之後貼紙還在（1 個）", deco_count(area) == 1, area.desc if area else "")
        d.tap_text("取消", exact=True)
        d.time.sleep(1)
    except TimeoutError:
        d.check("去背後還能加貼紙", False)
    icon_ok()
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    d.shot("分類管理")
    # 帳本
    to_main()
    f.me_page("帳本管理")
    d.tap_text("我的帳本", exact=True)
    d.wait_text("編輯帳本", timeout=8)
    icon_open()
    ns = d.shot("帳本選圖示")
    d.check("帳本選圖示分「圖示」「圖片」", d.has(ns, "圖示", True) and d.has(ns, "圖片", True))
    icon_tab("圖片")
    d.tap_text("從相簿選一張", exact=True)
    d.time.sleep(3)
    pick_first_picture("選相片（帳本）")
    try:
        d.wait_text("調整圖示範圍", timeout=10)
        d.tap_text("完成", exact=True, lowest=True)
        d.wait_text("加貼紙、文字", timeout=8)
        deco_add_text("GO")
        area, ns = deco_area()
        d.shot("帳本加文字")
        d.check("帳本的圖加了文字", deco_count(area) == 1 and "文字「GO」" in area.desc, area.desc if area else "")
        d.tap_text("完成", exact=True, lowest=True)
        d.time.sleep(1.2)
    except TimeoutError:
        d.check("帳本：調整位置 → 加貼紙", False)
    ns = d.shot("帳本用了圖片")
    d.check("帳本選圖示有「加貼紙」「調整位置」、沒有「去背」", all(d.has(ns, t, True) for t in ("加貼紙", "調整位置")) and not d.has(ns, "去背", True), [n.text for n in ns if n.text][:20])
    icon_ok()
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    d.shot("帳本管理")


class _Box:
    """截圖裡的一塊範圍（給 orange_ratio 用）"""
    def __init__(self, x1, y1, x2, y2):
        self.x1, self.y1, self.x2, self.y2 = x1, y1, x2, y2


def last_png():
    import os
    return os.path.join(d.CURRENT.dir, f"{d.CURRENT._n:02d}.png")


def bubble_left_of(ns, png, text):
    """清單裡某個名稱左邊那一塊（同一列的圖示）有多少橘色（測試圖的顏色）；找不到名稱回傳 -1"""
    n = next((x for x in ns if x.text == text), None)
    if not n:
        return -1.0
    return orange_ratio(png, _Box(0, n.y1 - 40, n.x1, n.y2 + 40))


def tpl_meta_open(name, via_menu=False):
    """常用記帳清單：點那一張卡片的圖示（或三個點 → 改名稱和圖示）打開改名稱和圖示的視窗"""
    ns = d.nodes()
    t = d.first(ns, name, True)
    if t is None:
        raise TimeoutError(f"清單找不到 {name}")
    desc = "更多" if via_menu else "改名稱和圖示"
    b = min((n for n in ns if n.desc == desc), key=lambda n: abs(n.cy - t.cy) + (0 if abs(n.cy - t.cy) < 120 else 9999))
    d.tap(b)
    if via_menu:
        d.time.sleep(0.6)
        d.tap_text("改名稱和圖示", exact=True)
    d.wait(lambda n: n.desc == "換圖示", 8, "改名稱和圖示的視窗")
    d.time.sleep(0.6)


def tpl_meta_hint(ns=None):
    """改名稱和圖示視窗裡圖示右邊的說明：沒換過／換過了"""
    ns = ns or d.nodes()
    if d.has(ns, "點圖示可以換；沒換就用分類的圖示", True):
        return "沒換過"
    if d.has(ns, "點圖示可以再換或改回分類的圖示", True):
        return "換過了"
    return ""


def tap_lowest(label):
    ns = d.nodes()
    b = [n for n in ns if n.text == label]
    d.tap(max(b, key=lambda n: n.cy))


def pick_builtin(nth=2):
    """選圖示的「圖示」頁：點看得到的第 nth 個還沒選的內建圖片"""
    c = [n for n in d.nodes() if n.desc.startswith("內建圖片") and "選了" not in n.desc]
    d.tap(c[nth])
    d.time.sleep(0.8)


@case(D, "常用記帳可以換圖示：內建圖片、自己的圖片（可以加貼紙）、改回分類的圖示；清單和記一筆的常用都顯示", visual=True)
def t_tpl_icon():
    # 使用者 12/21：名稱和圖示改在清單的彈出視窗改（點圖示或三個點）
    d.fresh(tpl_seed().json())
    push_test_picture()
    to_main()
    f.me_page("常用記帳")
    d.time.sleep(0.8)
    tpl_meta_open("早餐")
    ns = d.shot("點早餐的圖示：改名稱和圖示")
    d.check("點清單的圖示跳出「改名稱和圖示」，名稱是早餐、圖示跟分類一樣",
            d.has(ns, "改名稱和圖示", True) and any(e.text == "早餐" for e in d.edits()) and tpl_meta_hint(ns) == "沒換過", [n.text for n in ns if n.text][:20])
    icon_open()
    ns = d.shot("選圖示（還沒換過）")
    d.check("有「圖示」「圖片」兩頁、下面可以自己輸入表情符號，還沒換過時沒有「用分類的圖示」",
            all(d.has(ns, t, True) for t in ("圖示", "圖片", "自己輸入表情符號")) and not d.has(ns, "用分類的圖示", True))
    pick_builtin()
    icon_ok()
    d.check("選了內建圖片按完成：說明變「點圖示可以再換或改回分類的圖示」", tpl_meta_hint() == "換過了")
    # 換成自己的圖片
    icon_open()
    d.check("換過之後有「用分類的圖示」", d.has(d.nodes(), "用分類的圖示", True))
    icon_tab("圖片")
    d.tap_text("從相簿選一張", exact=True)
    d.time.sleep(3)
    pick_first_picture("選相片（常用記帳）")
    try:
        d.wait_text("調整圖示範圍", timeout=10)
        d.tap_text("完成", exact=True, lowest=True)
        d.wait_text("加貼紙、文字", timeout=8)
        d.check("自己的圖片：調整位置 → 加貼紙（不去背）", True)
        deco_add_text("AM")
        d.tap_text("完成", exact=True, lowest=True)
        d.time.sleep(1.2)
    except TimeoutError:
        d.check("自己的圖片：調整位置 → 加貼紙", False)
        return
    icon_ok()
    ns = d.shot("選好自己的圖片，回到改名稱和圖示")
    d.check("回到改名稱和圖示的視窗，名稱還是早餐", d.has(ns, "改名稱和圖示", True) and any(e.text == "早餐" for e in d.edits()), [n.text for n in ns if n.text][:20])
    icon_open()
    ns = d.shot("圖片分頁")
    d.check("圖片分頁：有「加貼紙」「調整位置」", d.has(ns, "加貼紙", True) and d.has(ns, "調整位置", True), [n.text for n in ns if n.text][:20])
    d.tap_text("加貼紙", exact=True)
    try:
        d.wait_text("加貼紙、文字", timeout=8)
        area, _ = deco_area()
        if area:
            # 沒選取時描述只寫幾個，點一下文字（第一個放在 40%,40%）選取才看得到內容
            d.tap_xy(*deco_point(area, 0.4, 0.4))
            d.time.sleep(0.8)
            area, _ = deco_area()
        d.check("再打開加貼紙：剛加的文字還在", deco_count(area) == 1 and "AM" in area.desc, area.desc if area else "")
        tap_lowest("取消")      # 加貼紙的取消在畫面最下面（底下還有改名稱和圖示的視窗）
        d.time.sleep(1)
    except TimeoutError:
        d.check("從選圖示打開加貼紙", False)
    icon_ok()
    d.tap_text("儲存", exact=True)
    d.wait_text("＋ 新增常用記帳", timeout=10)
    d.time.sleep(1)
    ns = d.shot("常用記帳清單")
    r1, r2 = bubble_left_of(ns, last_png(), "早餐"), bubble_left_of(ns, last_png(), "捷運")
    d.check("清單：早餐用自己的圖（橘色），捷運還是分類的圖示", r1 > 0.02 and 0 <= r2 < 0.005, f"早餐 {r1:.1%}、捷運 {r2:.1%}")
    # 記一筆的常用
    to_main()
    f.open_add()
    d.time.sleep(1)
    d.tap_text("常用", exact=True)
    d.time.sleep(1)
    ns = d.shot("記一筆的常用")
    b = next((n for n in ns if n.text == "早餐"), None)
    ratio = orange_ratio(last_png(), _Box(b.x1 - 40, b.y1 - 180, b.x2 + 40, b.y1)) if b else -1
    d.check("記一筆的常用：早餐上面是自己的圖", ratio > 0.02, f"{ratio:.1%}")
    d.tap_back()
    d.time.sleep(1)
    # 重開 App 還在，從三個點打開，改回分類的圖示
    d.restart()
    f.me_page("常用記帳")
    d.time.sleep(0.8)
    tpl_meta_open("早餐", via_menu=True)
    d.check("重開後從三個點打開：還是換過的圖示", tpl_meta_hint() == "換過了")
    icon_open()
    ns = d.shot("重開後選圖示")
    d.check("圖片分頁有「之前存過的」圖片", d.has(ns, "之前存過的", True) and any(n.desc == "存過的圖片" for n in ns))
    d.tap_text("用分類的圖示", exact=True)
    d.time.sleep(0.8)
    icon_ok()
    d.check("按「用分類的圖示」：說明變回「沒換就用分類的圖示」", tpl_meta_hint() == "沒換過")
    d.tap_text("儲存", exact=True)
    d.wait_text("＋ 新增常用記帳", timeout=10)
    d.time.sleep(1)
    ns = d.shot("改回分類的圖示")
    r1 = bubble_left_of(ns, last_png(), "早餐")
    d.check("清單：早餐變回分類的圖示（沒有橘色）", 0 <= r1 < 0.005, f"{r1:.1%}")


@case(D, "訂閱可以換圖示：名稱左邊點一下換成自己的圖片，清單和首頁到期提醒都顯示；可以改回分類的圖示", visual=True)
def t_sub_icon():
    s = S.Seed(f.today())
    s.sub("影音平台", 390, [f.today().day], done_off=-1)
    s.sub("音樂", 149, [f.today().day], done_off=-1)
    d.fresh(s.json())
    push_test_picture()
    to_main()
    sub_list()
    d.tap_text("影音平台", exact=True)
    d.wait_text("修改訂閱", timeout=8)
    d.time.sleep(0.8)
    ns = d.shot("修改訂閱")
    ic = next((n for n in ns if n.desc == "換圖示"), None)
    nm = next((e for e in d.edits() if e.text == "影音平台"), None)
    d.check("名稱左邊有圖示、下面寫「點圖示可以換；沒換就用分類的圖示」",
            ic is not None and nm is not None and ic.cx < nm.x1 and d.has(ns, "點圖示可以換；沒換就用分類的圖示", True),
            [n.text for n in ns if n.text][:15])
    if not ic:
        return
    d.tap(ic)
    d.wait_text("選了先在這裡看樣子", timeout=8)
    d.time.sleep(0.6)
    icon_tab("圖片")
    d.tap_text("從相簿選一張", exact=True)
    d.time.sleep(3)
    pick_first_picture("選相片（訂閱）")
    try:
        d.wait_text("調整圖示範圍", timeout=10)
        d.tap_text("完成", exact=True, lowest=True)
        d.wait_text("加貼紙、文字", timeout=8)
        d.tap_text("略過", exact=True)
        d.time.sleep(1.2)
    except TimeoutError:
        d.check("自己的圖片：調整位置 → 加貼紙", False)
        return
    icon_ok()
    ns = d.shot("換好圖示")
    ic = next((n for n in ns if n.desc == "換圖示"), None)
    r = orange_ratio(last_png(), ic) if ic else 0
    d.check("名稱左邊變成自己的圖、提示改成「點圖示可以再換或改回分類的圖示」",
            r > 0.05 and d.has(ns, "點圖示可以再換或改回分類的圖示", True), f"橘色 {r:.0%}")
    sub_save()
    d.wait_text("每月固定扣款", timeout=8)
    ns = d.shot("訂閱清單")
    r1, r2 = bubble_left_of(ns, last_png(), "影音平台"), bubble_left_of(ns, last_png(), "音樂")
    d.check("清單：影音平台用自己的圖，音樂還是分類的圖示", r1 > 0.02 and 0 <= r2 < 0.005, f"影音平台 {r1:.1%}、音樂 {r2:.1%}")
    to_main()
    f.tab("明細")
    d.time.sleep(1.5)
    home_open("扣款")
    ns = d.shot("首頁到期提醒")
    r1, r2 = bubble_left_of(ns, last_png(), "影音平台"), bubble_left_of(ns, last_png(), "音樂")
    d.check("首頁到期提醒：影音平台用自己的圖", r1 > 0.02 and 0 <= r2 < 0.005, f"影音平台 {r1:.1%}、音樂 {r2:.1%}")
    # 重開後改回分類的圖示
    d.restart()
    sub_list()
    d.tap_text("影音平台", exact=True)
    d.wait_text("修改訂閱", timeout=8)
    d.time.sleep(0.8)
    ic = next((n for n in d.nodes() if n.desc == "換圖示"), None)
    if not ic:
        d.check("重開後名稱左邊還有圖示", False)
        return
    d.tap(ic)
    d.wait_text("選了先在這裡看樣子", timeout=8)
    d.time.sleep(0.6)
    ns = d.shot("重開後選圖示")
    d.check("重開後還是自己的圖：打開在「圖片」、有「用分類的圖示」", d.has(ns, "從相簿選一張", True) and d.has(ns, "用分類的圖示", True))
    d.tap_text("用分類的圖示", exact=True)
    d.time.sleep(0.8)
    icon_ok()
    d.check("改回後提示變回「點圖示可以換；沒換就用分類的圖示」", d.has(d.nodes(), "點圖示可以換；沒換就用分類的圖示", True))
    sub_save()
    d.wait_text("每月固定扣款", timeout=8)
    ns = d.shot("改回分類的圖示")
    r1 = bubble_left_of(ns, last_png(), "影音平台")
    d.check("清單：影音平台變回分類的圖示", 0 <= r1 < 0.005, f"{r1:.1%}")


SHELL_PKG = "com.android.shell"


def card_noti_seed(s, nos=("1234",), app_cards=(S.CARD,), extra_nos=None):
    """Seed 加上刷卡通知設定：Shell 發的通知當成「X 銀行」App（對應 app_cards 這幾張卡）、測試信用卡的末四碼"""
    import json as _json
    root = _json.loads(s.json())
    for a in root["accounts"]:
        if a["id"] == S.CARD:
            a["cardNos"] = [{"d": n} for n in nos]
        if extra_nos and a["id"] in extra_nos:
            a["cardNos"] = [{"d": n} for n in extra_nos[a["id"]]]
    root["notiApps"] = [{"pkg": SHELL_PKG, "label": "X 銀行", "cardIds": list(app_cards), "defaultCard": None}]
    return _json.dumps(root, ensure_ascii=False)


def card_noti_on():
    """打開記帳本的通知存取權和發通知的權限（等同使用者在系統設定打開），清掉通知欄。
    先關再開：前一個用例強制停止過 App 時，系統不會自己重新連上讀通知的服務"""
    d.sh(f"cmd notification disallow_listener {d.PKG}/tw.moneybook.app.notify.CardNotiListener")
    d.time.sleep(0.5)
    d.sh(f"cmd notification allow_listener {d.PKG}/tw.moneybook.app.notify.CardNotiListener")
    d.sh(f"pm grant {d.PKG} android.permission.POST_NOTIFICATIONS")
    d.sh("service call notification 1")
    d.time.sleep(2)


def bank_post(tag, text, title="X 銀行"):
    """Shell 發一則「銀行」通知（勾選的 App），等讀通知的服務收到"""
    d.sh(f"cmd notification post -S bigtext -t '{title}' {tag} '{text}'")
    d.time.sleep(2.5)


def today_slash():
    return f.today().strftime("%Y/%m/%d")


def pend_texts(ns):
    return [n.text for n in ns if n.text][:40]


@case(D, "刷卡通知第二步：讀出來的消費出現在首頁待確認，分類直接帶好；按記記到那張卡、可以復原；沒分類先選；吉祥物通知上可以直接記", visual=True)
def t_card_pend():
    s = S.Seed(f.today())
    s.expense(-3, 60, S.C_DRINK, acc=S.CARD, note="統一超商 信義門市")
    d.fresh(card_noti_seed(s))
    card_noti_on()
    day = today_slash()
    bank_post("b1", f"【刷卡通知】金額NT$85元 卡號末四碼1234於{day} 09:11在ＯＰ錢包統一超商刷卡，點擊查看消費明細")
    bank_post("b2", f"您的信用卡末四碼1234於{day} 12:31在全聯福利中心消費NT$350")
    bank_post("b3", "您已獲得 2 點")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("首頁待確認")
    d.check("首頁出現「有 2 筆刷卡等你確認」（點數通知不算）", d.has(ns, "有 2 筆刷卡等你確認", True), pend_texts(ns))
    d.check("統一超商：卡、錢包、時間、分類直接寫（上次記成飲料），沒有「猜」",
            d.has(ns, "統一超商", True) and d.has(ns, "測試信用卡・OP錢包・今天 09:11・飲料", True) and not d.has(ns, "猜"), pend_texts(ns))
    d.check("全聯福利中心：找不到分類寫「還沒有分類」", d.has(ns, "測試信用卡・今天 12:31・還沒有分類", True))
    btn = d.first(ns, "記 統一超商", True)
    d.check("每一筆有「記」「改一下」「不是消費」", btn is not None and d.has(ns, "改一下", True) and d.has(ns, "不是消費", True))
    if not btn:
        return
    d.tap(btn)
    d.tap_text("復原", exact=True, timeout=6)   # 提示只停 4 秒
    d.time.sleep(1.5)
    ns = d.shot("復原")
    d.check("按了記再復原：回到 2 筆", d.has(ns, "有 2 筆刷卡等你確認", True) and not d.has(ns, "#刷卡通知", True), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "記 統一超商", 8, "記 統一超商"))
    # 等下面的提示收起來（停 4 秒）：12 月首頁多一顆「年度回顧」，那一筆的標籤會被提示蓋住、讀不到
    d.time.sleep(6)
    ns = d.shot("記好統一超商")
    d.check("記好了：剩 1 筆，明細多一筆店家「統一超商」#刷卡通知（錢包不放進店家）",
            d.has(ns, "刷卡等你確認", False) and len(d.find(ns, "統一超商", True)) >= 1 and d.has(ns, "#刷卡通知", True), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "記 全聯福利中心", 8, "記 全聯福利中心"))
    try:
        d.wait_text("選擇分類", timeout=8)
        d.shot("沒有分類：先選分類")
        d.check("沒有分類：按記先跳出選分類", True)
        d.tap_text("購物", exact=True)
        d.time.sleep(1.5)
    except TimeoutError:
        d.check("沒有分類：按記先跳出選分類", False)
        return
    ns = d.shot("都記好了")
    d.check("都記好了：待確認卡片不見，明細有全聯福利中心", no_remind(ns, "刷卡") and d.has(ns, "全聯福利中心", True), pend_texts(ns))
    # 收到的通知旁邊的標籤
    f.me_page("刷卡通知")
    d.time.sleep(1)
    for _ in range(3):
        ns = d.nodes()
        if d.has(ns, "您已獲得2點") or d.has(ns, "您已獲得 2 點"):
            break
        d.scroll_down(1)
    ns = d.shot("收到的通知標籤")
    d.check("收到的通知（刷卡紀錄）：記了的標「已記」", len(d.find(ns, "已記", True)) >= 1, pend_texts(ns))
    noti_tab("其他")
    ns = d.shot("其他分頁")
    d.check("其他分頁：點數通知標「不是消費」", d.has(ns, "不是消費", True), pend_texts(ns))
    noti_tab("刷卡紀錄")
    # 吉祥物通知：收到 1 分鐘後才發；只有一筆、卡和分類都有，通知上可以直接記
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    bank_post("b4", f"您的信用卡末四碼1234於{day} 18:40在統一超商消費NT$45")
    d.time.sleep(66)
    d.sh("cmd statusbar expand-notifications")
    d.time.sleep(2.5)
    ns = d.shot("吉祥物通知")
    d.check("1 分鐘後吉祥物發通知：小鹿：刷了一筆 $45", d.has(ns, "小鹿：刷了一筆 $45", True), [n.text for n in ns if n.text][:30])
    rec = d.first(ns, "記好了", True)
    d.check("通知上有「記好了」「不是消費」", rec is not None and d.has(ns, "不是消費", True))
    if rec:
        d.tap(rec)
        d.time.sleep(2.5)
    d.sh("cmd statusbar collapse")
    d.time.sleep(1)
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("通知上記好了")
    d.check("通知上按了記好了：首頁沒有待確認，明細有 $45 的統一超商", no_remind(ns, "刷卡") and d.has(ns, "$45"), pend_texts(ns))


@case(D, "刷卡待確認：可能已經記過、對不到卡時選卡片並記住末四碼、改一下打開記一筆並帶好內容", visual=True)
def t_card_pend_more():
    s = S.Seed(f.today(), card2=True)
    s.expense(0, 120, S.C_LUNCH, acc=S.CARD, note="午餐")
    # X 銀行的 App 沒設定卡：末四碼對不到就要問
    d.fresh(card_noti_seed(s, app_cards=()))
    card_noti_on()
    day = today_slash()
    bank_post("c1", f"末四碼1234於{day} 12:05在鼎泰豐消費NT$120")
    bank_post("c2", f"末四碼1234於{day} 13:00在誠品書店消費NT$480")
    bank_post("c3", f"末四碼9012於{day} 18:40在7-ELEVEN消費NT$65")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("三筆待確認")
    d.check("有 3 筆刷卡等你確認", d.has(ns, "有 3 筆刷卡等你確認", True), pend_texts(ns))
    d.check("鼎泰豐：今天測試信用卡已經有一筆 $120，按鈕是「已經記過了／還是要記」",
            d.has(ns, "已經有一筆 $120") and d.first(ns, "已經記過了 鼎泰豐", True) is not None and d.has(ns, "還是要記", True), pend_texts(ns))
    d.check("7-ELEVEN：問「X 銀行 的 9012 是哪張卡？」，按鈕是「選卡片」", d.has(ns, "X 銀行 的 9012 是哪張卡？", True) and d.first(ns, "選卡片 7-ELEVEN", True) is not None)
    d.tap(d.first(ns, "已經記過了 鼎泰豐", True))
    d.time.sleep(1.5)
    ns = d.shot("已經記過了")
    d.check("按「已經記過了」：剩 2 筆，沒有多記一筆 $120", d.has(ns, "有 2 筆刷卡等你確認", True) and len(d.find(ns, "$120", True)) <= 1, pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "選卡片 7-ELEVEN", 8, "選卡片"))
    try:
        d.wait_text("X 銀行 的 9012 是哪張卡？", timeout=8)
    except TimeoutError:
        d.check("打開選卡片視窗", False)
        return
    ns = d.shot("選卡片")
    d.check("選卡片：列出信用卡、「記住」預設打勾", d.has(ns, "測試信用卡", True) and d.has(ns, "第二張卡", True) and d.has(ns, "記住：9012 是這張卡", True)
            and any(n.checkable and n.checked for n in ns), pend_texts(ns))
    d.tap_text("第二張卡", exact=True)
    d.time.sleep(0.6)
    d.tap_text("記到第二張卡", exact=True)
    try:
        d.wait_text("選擇分類", timeout=8)
        d.tap_text("餐飲", exact=True)
        d.time.sleep(1.5)
    except TimeoutError:
        d.check("選了卡、沒有分類：先選分類", False)
    ns = d.shot("記到第二張卡")
    d.check("記到第二張卡：剩 1 筆，明細有 7-ELEVEN", d.has(ns, "有 1 筆刷卡等你確認", True) and d.has(ns, "7-ELEVEN", True), pend_texts(ns))
    # 改一下：打開記一筆、內容帶好
    d.tap_text("改一下", exact=True)
    try:
        d.wait(lambda n: n.desc == "刷卡通知寫的", 10, "右上角信用卡圖示")
    except TimeoutError:
        d.check("改一下打開記一筆、右上角有信用卡圖示", False)
        return
    d.time.sleep(1)
    ns = d.shot("改一下")
    shop = next((e for e in d.edits() if "誠品書店" in e.text), None)
    d.check("改一下：右上角有信用卡圖示、店家是商店、金額 480、沒有藍框",
            shop is not None and d.has(ns, "480", False) and not d.has(ns, "從刷卡通知帶入", False), pend_texts(ns))
    d.tap(d.first(ns, "刷卡通知寫的", True))
    d.time.sleep(1)
    ns = d.shot("刷卡通知寫的")
    d.check("點信用卡圖示：彈出通知原文、X 銀行、末四碼 1234、商店誠品書店",
            d.has(ns, "在誠品書店消費NT$480", False) and d.has(ns, "X 銀行", False) and d.has(ns, "末四碼 1234", False)
            and d.has(ns, "商店對錯了", True) and not d.has(ns, "錢包", False), pend_texts(ns))
    d.tap_text("關閉", exact=True)
    d.time.sleep(0.8)
    d.tap_text("購物", exact=True)
    d.time.sleep(0.6)
    f.save_edit()
    d.time.sleep(1.5)
    ns = d.shot("改一下存好")
    d.check("存好之後待確認沒有了，明細有誠品書店", no_remind(ns, "刷卡") and d.has(ns, "誠品書店", True), pend_texts(ns))
    # 記住：9012 存到第二張卡的末四碼
    open_account("第二張卡")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    for _ in range(6):
        if d.has(d.nodes(), "卡號末四碼", True):
            break
        d.swipe(540, 1700, 540, 1000, 400)
        d.time.sleep(0.5)
    d.swipe(540, 1700, 540, 1200, 400)
    d.time.sleep(0.5)
    ns = d.shot("第二張卡的末四碼")
    d.check("第二張卡的末四碼有 9012，寫著是從通知學的", d.has(ns, "9012", True) and d.has(ns, "從通知學的"), pend_texts(ns))


@case(D, "刷卡通知對到訂閱：首頁只出現一次（標訂閱），按記照訂閱記；訂閱提醒先手動記過的可以按「已經記過了」", visual=True)
def t_card_pend_sub():
    s = S.Seed(f.today())
    s.sub("影音平台", 390, [f.today().day], done_off=-1)
    s.sub("健身房", 1288, [f.today().day], cat=S.C_MED, done_off=-1)
    s.expense(-1, 1288, S.C_MED, acc=S.CARD, note="健身")
    d.fresh(card_noti_seed(s))
    card_noti_on()
    day = today_slash()
    bank_post("s1", f"末四碼1234於{day} 03:12在NETFLIX.COM刷卡NT$390")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("訂閱和刷卡")
    # 提醒收在膠囊裡、一次只開一張：刷卡（影音平台）和扣款（健身房）各一顆
    d.check("影音平台只出現一次：在刷卡待確認、標「訂閱」；另外有「扣款 1」（健身房）",
            len(d.find(ns, "影音平台", True)) == 1 and d.has(ns, "訂閱", True) and d.first(ns, "記 影音平台", True) is not None
            and remind_chip(ns, "扣款") is not None and remind_chip(ns, "扣款").desc == "提醒：扣款 1", pend_texts(ns))
    home_open("扣款")
    ns = d.shot("訂閱提醒剩健身房")
    d.check("健身房：昨天測試信用卡已經有一筆 $1,288，按鈕是「已經記過了／還是要記」；影音平台不在訂閱提醒裡",
            d.has(ns, "已經有一筆 $1,288") and d.first(ns, "已經記過了 健身房", True) is not None and not d.has(ns, "影音平台", True), pend_texts(ns))
    home_open("刷卡")
    d.tap(d.wait(lambda n: n.desc == "記 影音平台", 8, "記 影音平台"))
    d.time.sleep(1.5)
    ns = d.shot("記了影音平台")
    d.check("按記：照訂閱記一筆 $390，刷卡待確認不見", no_remind(ns, "刷卡") and d.has(ns, "$390"), pend_texts(ns))
    home_open("扣款")
    ns = d.nodes()
    b = d.first(ns, "已經記過了 健身房", True)
    if b:
        d.tap(b)
        d.time.sleep(0.8)
        ns = d.shot("已經記過了")
        d.check("按「已經記過了」：提示標成訂閱，訂閱提醒不見", d.has(ns, "的那筆標成訂閱了") or no_remind(ns, "扣款"), pend_texts(ns))
    d.time.sleep(3)
    ns = d.shot("都處理好了")
    d.check("訂閱提醒不見了；自己記的健身那筆加上 #訂閱", no_remind(ns, "扣款") and d.has(ns, "#訂閱", True), pend_texts(ns))
    # 訂閱已經記了，才又收到一則同金額的刷卡通知：首頁不出現
    bank_post("s2", f"末四碼1234於{day} 03:13在NETFLIX.COM刷卡NT$390")
    d.time.sleep(1)
    ns = d.shot("訂閱記過了才收到")
    d.check("訂閱這次已經記了：再收到的刷卡通知不出現在首頁", no_remind(ns, "刷卡"), pend_texts(ns))
    f.me_page("刷卡通知")
    d.time.sleep(1)
    ns = d.shot("收到的通知")
    d.check("收到的通知標「已記（訂閱：影音平台）」", d.has(ns, "已記（訂閱：影音平台）", True), pend_texts(ns))


@case(D, "信用卡的卡號末四碼：新增（4 碼、備註）、刪掉；已經在別張卡的問要不要移過來", visual=True)
def t_card_nos():
    s = S.Seed(f.today(), card2=True)
    d.fresh(card_noti_seed(s, nos=("1234",), extra_nos={S.CARD2: ["7788"]}))
    open_account("測試信用卡")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)

    def to_section():
        for _ in range(6):
            if d.has(d.nodes(), "＋ 新增", True):
                break
            d.swipe(540, 1700, 540, 1000, 400)
            d.time.sleep(0.5)
    to_section()
    ns = d.shot("卡號末四碼")
    d.check("編輯信用卡有「卡號末四碼」：1234、＋ 新增、說明", d.has(ns, "卡號末四碼", True) and d.has(ns, "1234", True)
            and d.has(ns, "刷卡通知用來分辨是哪張卡，可以不填", True), pend_texts(ns))
    d.tap_text("＋ 新增", exact=True)
    d.wait_text("新增末四碼", timeout=8)
    d.tap_text("加入", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("沒打就加入")
    d.check("沒打滿 4 碼：提示「請輸入 4 碼」", d.has(ns, "請輸入 4 碼", True))
    d.type_text("5566")
    d.tap_text("手機", exact=True)
    d.time.sleep(0.4)
    d.tap_text("加入", exact=True)
    d.time.sleep(1)
    to_section()     # 鍵盤收起來時視窗會捲動一點，那一區可能跑到畫面外
    ns = d.shot("加了 5566")
    d.check("加了 5566（手機）", d.has(ns, "5566", True) and d.has(ns, "手機", False))
    # 7788 在第二張卡：問要不要移過來（加了一組之後「＋ 新增」可能換到下一行，先捲過去）
    to_section()
    d.tap_text("＋ 新增", exact=True)
    d.wait_text("新增末四碼", timeout=8)
    d.type_text("7788")
    d.tap_text("加入", exact=True)
    try:
        d.wait_text("移到這張卡？", timeout=6)
        ns = d.shot("移過來？")
        d.check("7788 已經在第二張卡：問要不要移過來", d.has(ns, "第二張卡", False))
        d.tap_text("移過來", exact=True)
        d.time.sleep(1)
    except TimeoutError:
        d.check("7788 已經在第二張卡：問要不要移過來", False)
    to_section()
    b = d.first(d.nodes(), "刪掉末四碼 1234", True)
    if b:
        d.tap(b)
        d.time.sleep(0.6)
    ns = d.shot("刪掉 1234")
    d.check("點 × 刪掉 1234；5566、7788 還在", not d.has(ns, "1234", True) and d.has(ns, "5566", True) and d.has(ns, "7788", True), pend_texts(ns))
    d.tap_text("儲存", exact=True, lowest=True)
    d.time.sleep(1.5)
    d.tap_back()
    d.time.sleep(1)
    open_account("第二張卡")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    to_section()
    ns = d.shot("第二張卡")
    d.check("第二張卡的 7788 移走了", not d.has(ns, "7788", True), pend_texts(ns))
    d.tap_text("取消", exact=True, lowest=True)
    d.time.sleep(1)
    d.tap_back()
    d.time.sleep(1)
    open_account("測試信用卡")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    to_section()
    ns = d.shot("重開測試信用卡")
    d.check("測試信用卡存好了：5566、7788，沒有 1234", d.has(ns, "5566", True) and d.has(ns, "7788", True) and not d.has(ns, "1234", True), pend_texts(ns))


def put_old_notis(items):
    """模擬更新前（第一步）就收到的通知：寫進「收到的通知」的檔案，拿掉「已經補過」的記號"""
    import json as _json, os
    path = os.path.join(d.OUT, "_notis.json")
    with open(path, "w", encoding="utf-8") as f_:
        f_.write(_json.dumps(items, ensure_ascii=False))
    d.adb("push", path, "/data/local/tmp/card_notis.json")
    d.sh(f"run-as {d.PKG} cp /data/local/tmp/card_notis.json files/card_notis.json")
    d.sh(f"run-as {d.PKG} rm -f files/card_backfill_done files/card_pending.json")


@case(D, "更新後第一次打開 App：之前收到的刷卡通知補進待確認（只補一次），已經手動記過的顯示可能已經記過", visual=True)
def t_card_backfill():
    import time as _t
    s = S.Seed(f.today())
    s.expense(-1, 350, S.C_SHOP, acc=S.CARD, note="全聯")
    d.fresh(card_noti_seed(s))
    now = int(_t.time() * 1000)
    day = 86_400_000
    y = (f.today() - S.datetime.timedelta(days=1)).strftime("%Y/%m/%d")
    y2 = (f.today() - S.datetime.timedelta(days=2)).strftime("%Y/%m/%d")
    put_old_notis([
        dict(id=now - 2 * day, pkg=SHELL_PKG, label="X 銀行", title="X 銀行", text=f"末四碼1234於{y2} 19:20在鼎泰豐消費NT$880", time=now - 2 * day),
        dict(id=now - day, pkg=SHELL_PKG, label="X 銀行", title="X 銀行", text=f"末四碼1234於{y} 12:31在全聯福利中心消費NT$350", time=now - day),
        dict(id=now - day + 5, pkg=SHELL_PKG, label="X 銀行", title="X 銀行", text="您已獲得 2 點", time=now - day + 5),
    ])
    d.stop_app()
    d.launch()
    d.wait_main()
    try:
        d.wait_text("之前收到的 2 筆刷卡放進待確認了", timeout=8)
        d.check("打開 App 提示「之前收到的 2 筆刷卡放進待確認了」", True)
    except TimeoutError:
        d.check("打開 App 提示「之前收到的 2 筆刷卡放進待確認了」", False, pend_texts(d.nodes()))
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("補進待確認")
    d.check("前天的鼎泰豐、昨天的全聯補進待確認（點數通知不算）", d.has(ns, "有 2 筆刷卡等你確認", True) and d.has(ns, "鼎泰豐", True)
            and d.has(ns, "全聯福利中心", True), pend_texts(ns))
    d.check("昨天已經手動記了全聯 $350：顯示可能已經記過", d.has(ns, "已經有一筆 $350") and d.first(ns, "已經記過了 全聯福利中心", True) is not None, pend_texts(ns))
    d.restart()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("再打開一次")
    d.check("再打開一次不會再補：還是 2 筆", d.has(ns, "有 2 筆刷卡等你確認", True) and not d.has(ns, "放進待確認了"), pend_texts(ns))


def relearn_open(note):
    """點明細裡那一筆打開修改頁，帳戶改成第二張卡，按完成"""
    d.tap_text(note, exact=True)
    f.edit_open()
    d.time.sleep(1)


@case(D, "刷卡通知記的那一筆事後改成別張卡：按儲存問「以後 1234 也記到這張嗎」，以後都記到／只改這一筆", visual=True)
def t_card_relearn():
    s = S.Seed(f.today(), card2=True)
    s.expense(-3, 60, S.C_DRINK, acc=S.CARD, note="統一超商 信義門市")
    d.fresh(card_noti_seed(s))
    card_noti_on()
    day = today_slash()
    bank_post("r1", f"末四碼1234於{day} 09:11在統一超商消費NT$85")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.tap(d.wait(lambda n: n.desc == "記 統一超商", 10, "記 統一超商"))
    d.time.sleep(2)
    relearn_open("統一超商")
    ns = d.shot("修改刷卡通知記的那一筆")
    d.check("修改頁右上角有信用卡圖示、沒有藍框", d.first(ns, "刷卡通知寫的", True) is not None and not d.has(ns, "這筆是刷卡通知記的", False), pend_texts(ns))
    d.tap(d.first(ns, "刷卡通知寫的", True))
    d.time.sleep(1)
    ns = d.shot("刷卡通知寫的")
    d.check("點信用卡圖示：X 銀行、末四碼 1234", d.has(ns, "X 銀行", False) and d.has(ns, "末四碼 1234", False), pend_texts(ns))
    d.tap_text("關閉", exact=True)
    d.time.sleep(0.8)
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    d.time.sleep(0.6)
    d.tap(max([n for n in d.nodes() if n.text == "第二張卡"], key=lambda n: n.cy))
    d.time.sleep(0.8)
    d.tap(max([n for n in d.nodes() if n.text == "完成"], key=lambda n: n.cy))
    try:
        d.wait_text("以後 1234 也記到第二張卡嗎？", timeout=8)
    except TimeoutError:
        d.check("改成第二張卡按完成：問「以後 1234 也記到第二張卡嗎？」", False, pend_texts(d.nodes()))
        return
    ns = d.shot("問以後也記到這張嗎")
    d.check("問「以後 1234 也記到第二張卡嗎？」，說明現在記到測試信用卡，有「以後都記到第二張卡」「只改這一筆」",
            d.has(ns, "記帳本現在把 1234 記到測試信用卡") and d.has(ns, "以後都記到第二張卡", True) and d.has(ns, "只改這一筆", True), pend_texts(ns))
    d.tap_text("以後都記到第二張卡", exact=True)
    try:
        d.wait_text("以後 1234 記到第二張卡", timeout=6)
        d.check("存好：提示「以後 1234 記到第二張卡」", True)
    except TimeoutError:
        d.check("存好：提示「以後 1234 記到第二張卡」", False, pend_texts(d.nodes()))
    d.time.sleep(4)
    # 再刷一筆 1234：記到第二張卡
    bank_post("r2", f"末四碼1234於{day} 12:31在全聯福利中心消費NT$350")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("以後的 1234 記到第二張卡")
    d.check("之後的 1234 通知直接對到第二張卡", d.has(ns, "第二張卡・今天 12:31", False), pend_texts(ns))
    # 只改這一筆：改回測試信用卡，不記住
    relearn_open("統一超商")
    d.tap(f.acc_button())
    d.wait_text("選擇帳戶", timeout=10)
    d.time.sleep(0.6)
    d.tap(max([n for n in d.nodes() if n.text == "測試信用卡"], key=lambda n: n.cy))
    d.time.sleep(0.8)
    d.tap(max([n for n in d.nodes() if n.text == "完成"], key=lambda n: n.cy))
    try:
        d.wait_text("以後 1234 也記到測試信用卡嗎？", timeout=8)
        d.tap_text("只改這一筆", exact=True)
        d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    except TimeoutError:
        d.check("改回測試信用卡也會問", False, pend_texts(d.nodes()))
        return
    d.time.sleep(1.5)
    ns = d.shot("只改這一筆")
    d.check("只改這一筆：待確認的全聯還是第二張卡", d.has(ns, "第二張卡・今天 12:31", False) and not d.has(ns, "以後 1234 記到測試信用卡"), pend_texts(ns))


def noti_tab(name):
    """收到的通知切到那一頁（「刷卡紀錄 3」這種，比開頭）"""
    for _ in range(4):
        ns = d.nodes()
        t = next((n for n in ns if n.text.startswith(name + " ")), None)
        if t is not None:
            d.tap(t)
            d.time.sleep(0.8)
            return t
        d.scroll_down(1)
    raise TimeoutError(f"找不到「{name}」分頁")


def to_noti(text, tab=None):
    """我的 → 刷卡通知，（切到那一頁）捲到收到的那則通知"""
    f.me_page("刷卡通知")
    d.time.sleep(1)
    if tab:
        noti_tab(tab)
    for _ in range(4):
        ns = d.nodes()
        if d.has(ns, text, True):
            return d.first(ns, text, True)
        d.scroll_down(1)
    raise TimeoutError(f"收到的通知裡找不到「{text}」")


@case(D, "刷卡通知教範本：點讀錯的通知標出商店、看讀出來的結果、確認頁試讀、存好後待確認重讀，下一則同格式的用範本讀", visual=True)
def t_card_tpl():
    s = S.Seed(f.today())
    d.fresh(card_noti_seed(s))
    card_noti_on()
    # 不寫卡號：「卡片1234」這種會被 Android 當成驗證碼，內容藏起來（Sensitive notification content hidden）
    t1 = "交易提醒 店家 COSTCO 已扣款 NTD 2,350"
    bank_post("t1", t1)
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("通用規則讀錯商店")
    d.check("通用規則讀成一筆 $2,350，但商店不是 COSTCO", d.has(ns, "$2,350", True) and not d.has(ns, "COSTCO", True), pend_texts(ns))
    try:
        d.tap(to_noti(t1))
        d.wait_text("教它讀這種通知", timeout=8)
    except TimeoutError as e:
        d.check("點收到的通知打開教範本", False, str(e))
        return
    d.time.sleep(1)
    ns = d.shot("教範本")
    d.check("教範本：有 1.選欄位 2.點字 3.讀出來的結果，一開始照通用規則標好金額",
            d.has(ns, "1. 選要標的欄位", True) and d.has(ns, "3. 讀出來的結果", True) and d.has(ns, "$2,350", True), pend_texts(ns))
    sample = "交易提醒店家COSTCO已扣款NTD 2,350"
    a = sample.index("COSTCO")
    d.tap(d.wait(lambda n: n.desc == "標商店", 8, "標商店"))
    d.tap(d.wait(lambda n: n.desc == f"字{a}", 8, f"字{a}"))
    d.tap(d.wait(lambda n: n.desc == f"字{a + 5}", 8, f"字{a + 5}"))
    d.time.sleep(1)
    ns = d.shot("標好商店")
    d.check("標好商店：讀出來的結果商店是 COSTCO", d.has(ns, "COSTCO", True), pend_texts(ns))
    # 同一個字點兩下：取消那段，再標回來
    d.tap(d.wait(lambda n: n.desc == f"字{a + 2}", 8, "字"))
    d.tap(d.wait(lambda n: n.desc == f"字{a + 2}", 8, "字"))
    d.time.sleep(0.8)
    ns = d.nodes()
    d.check("商店那段裡同一個字點兩下：取消，商店變成沒標", not d.has(ns, "COSTCO", True) and d.has(ns, "沒標", True), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == f"字{a}", 8, "字"))
    d.tap(d.wait(lambda n: n.desc == f"字{a + 5}", 8, "字"))
    d.time.sleep(0.8)
    d.tap_text("存成 X 銀行 的範本", exact=True)
    try:
        d.wait_text("確認範本", timeout=8)
    except TimeoutError:
        d.check("打開確認範本", False, pend_texts(d.nodes()))
        return
    d.time.sleep(1)
    ns = d.shot("確認範本")
    d.check("確認範本：最近 7 天 1 則，對得上 1 則，列出 COSTCO $2,350",
            d.has(ns, "X 銀行 最近 7 天 1 則，對得上 1 則", True) and d.has(ns, "COSTCO", True), pend_texts(ns))
    d.tap_text("存好", exact=True)
    try:
        d.wait_text("範本存好了，重讀了 1 則通知", timeout=6)
        d.check("存好：提示「範本存好了，重讀了 1 則通知」", True)
    except TimeoutError:
        d.check("存好：提示「範本存好了，重讀了 1 則通知」", False, pend_texts(d.nodes()))
    d.time.sleep(1.5)
    ns = d.shot("讀哪些 App")
    d.check("總覽沒有範本那張；X 銀行那列寫「範本 1 個 ›」", not d.has(ns, "X 銀行・交易", True) and d.has(ns, "範本 1 個 ›", True), pend_texts(ns))
    d.tap_text("範本 1 個 ›", exact=True)
    d.time.sleep(1)
    ns = d.shot("X 銀行的範本")
    d.check("點 X 銀行：記到哪張卡＋範本「1 X 銀行・交易」、最近 7 天用它讀了 1 則、格式有商店和金額色塊",
            d.has(ns, "記到哪張卡", True) and d.has(ns, "X 銀行・交易", True) and d.has(ns, "最近 7 天用它讀了 1 則", False)
            and d.has(ns, " 商店 ", False) and d.has(ns, " 金額 ", False), pend_texts(ns))
    d.back()
    d.time.sleep(1)
    bank_post("t2", "交易提醒 店家 UNIQLO 已扣款 NTD 990")
    d.time.sleep(1)
    ns = d.shot("用範本")
    d.check("下一則同格式的通知標「用範本」", d.has(ns, "用範本", True), pend_texts(ns))
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("待確認重讀")
    d.check("首頁待確認：COSTCO $2,350（重讀）、UNIQLO $990（用範本讀）", d.has(ns, "COSTCO", True) and d.has(ns, "UNIQLO", True)
            and d.has(ns, "有 2 筆刷卡等你確認", True), pend_texts(ns))


def wait_toast(text, what, timeout=6):
    """提示只停 4 秒：等它出現就算過"""
    try:
        d.wait_text(text, timeout=timeout)
        d.check(what, True)
        return True
    except TimeoutError:
        d.check(what, False, pend_texts(d.nodes()))
        return False


@case(D, "刷卡通知退款：待確認寫退的是哪一筆，按記記成不算收入的退款，本月支出扣掉、明細標退哪一筆", visual=True)
def t_card_refund():
    s = S.Seed(f.today())
    s.expense(s.back(2), 350, S.C_SHOP, acc=S.CARD, note="全聯福利中心")
    d.fresh(card_noti_seed(s))
    card_noti_on()
    bank_post("r1", f"末四碼1234於{today_slash()}在全聯福利中心之消費退款NT$350")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("待確認的退款")
    d.check("待確認：標「退款」、金額 +$350、寫「退的是 … 全聯福利中心 $350」和從購物扣掉",
            d.has(ns, "退款", True) and d.has(ns, "+$350", True) and any(n.text.startswith("退的是") and "全聯福利中心 $350" in n.text for n in ns)
            and d.has(ns, "（購物，統計時從購物扣掉）", True), pend_texts(ns))
    d.check("按鈕是「記」「改一下」「不用記」", d.first(ns, "記 全聯福利中心", True) is not None and d.has(ns, "不用記", True), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "記 全聯福利中心", 8, "記 全聯福利中心"))
    wait_toast("已記 退款 $350，統計從購物扣掉", "提示「已記 退款 $350，統計從購物扣掉」")
    d.time.sleep(4)
    ns = d.shot("記好退款")
    d.check("待確認不見；明細的退款標「退 … 全聯福利中心 $350」",
            no_remind(ns, "刷卡") and any(n.text.startswith("退 ") and "全聯福利中心 $350" in n.text for n in ns), pend_texts(ns))
    d.check("本月支出扣掉退款變 $0、收入還是 $0", value_below(ns, "本月支出") == "$0" and value_below(ns, "收入") == "$0",
            (value_below(ns, "本月支出"), value_below(ns, "收入")))


@case(D, "手動記退款：收入選不算收入的分類，選退的是哪一筆，明細標退哪一筆、本月支出扣掉", visual=True)
def t_manual_refund():
    s = S.Seed(f.today())
    s.extra_cats.append(dict(id=90, name="退款", emoji="img:cat_box", color=7, kind="INCOME", parentId=None, order=3, noIncome=True))
    s.expense(s.back(2), 350, S.C_SHOP, acc=S.CARD, note="UNIQLO")
    s.expense(s.back(1), 100, S.C_FOOD, note="早餐")
    d.fresh(s.json())
    f.open_acc("測試信用卡")
    d.tap_text("記一筆", exact=True)
    d.wait_text("備註（選填）", timeout=10)
    d.tap_text("收入", exact=True, nth=0)
    d.time.sleep(0.8)
    d.tap_text("退款", exact=True)
    d.time.sleep(0.8)
    f.keypad("350")
    ns = d.shot("選了不算收入的分類")
    field = d.first(ns, "退的是哪一筆", True)
    d.check("多一格「退的是哪一筆（選填）」，還沒選寫「點這裡選」",
            field is not None and d.has(ns, "退的是哪一筆（選填）", True) and d.has(ns, "點這裡選", True), pend_texts(ns))
    if field is None:
        return
    d.tap(field)
    d.wait_text("退的是哪一筆？", timeout=8)
    d.time.sleep(0.6)
    ns = d.shot("選退的是哪一筆")
    d.check("列出測試信用卡的支出 UNIQLO $350（現金的早餐不列）", d.has(ns, "UNIQLO", False) and not d.has(ns, "早餐", False), pend_texts(ns))
    d.tap(d.first(ns, "UNIQLO", False))
    d.time.sleep(0.8)
    ns = d.shot("選好了")
    d.check("那格寫「… UNIQLO $350（購物）」、下面寫統計時從購物扣掉",
            any("UNIQLO $350（購物）" in n.text for n in ns) and d.has(ns, "統計時從購物扣掉這筆退款", True), pend_texts(ns))
    f.save_edit_to_account()
    ns = d.shot("帳戶明細")
    d.check("帳戶明細的退款標「退 … UNIQLO $350」", any(n.text.startswith("退 ") and "UNIQLO $350" in n.text for n in ns), pend_texts(ns))
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1)
    ns = d.shot("首頁")
    d.check("本月支出 $450 − $350 = $100，收入 $0", value_below(ns, "本月支出") == "$100" and value_below(ns, "收入") == "$0",
            (value_below(ns, "本月支出"), value_below(ns, "收入")))


@case(D, "刷卡通知預先授權：記成預估、明細標預估；同一家店請款通知來了問改成實際金額，按了金額改好、預估拿掉", visual=True)
def t_card_preauth():
    s = S.Seed(f.today())
    d.fresh(card_noti_seed(s))
    card_noti_on()
    bank_post("p1", f"末四碼1234於{today_slash()} 15:10在福華飯店預先授權NT$10,000")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("待確認的預先授權")
    d.check("待確認：標「預先授權」、寫「實際金額請款時才知道」，按鈕「記成預估」",
            d.has(ns, "預先授權", True) and d.has(ns, "預先授權：實際金額請款時才知道", True) and d.first(ns, "記成預估 福華飯店", True) is not None, pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "記成預估 福華飯店", 8, "記成預估 福華飯店"))
    try:
        d.wait_text("選擇分類", timeout=8)
        d.tap_text("居住", exact=True)
    except TimeoutError:
        d.check("沒有分類：先選分類", False, pend_texts(d.nodes()))
        return
    wait_toast("已記成預估 福華飯店 $10,000，請款時再改", "提示「已記成預估 福華飯店 $10,000，請款時再改」")
    d.time.sleep(4)
    ns = d.shot("記成預估")
    d.check("明細有福華飯店 -$10,000、標「預估」", d.has(ns, "-$10,000", True) and d.has(ns, "預估", True), pend_texts(ns))
    bank_post("p2", f"末四碼1234於{today_slash()}在福華飯店消費NT$8,200")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("請款通知")
    d.check("待確認：標「請款」、寫「… 記的預估是 $10,000」，按鈕「改成 $8,200」「是另一筆」",
            d.has(ns, "請款", True) and any(n.text.endswith("記的預估是 $10,000") for n in ns)
            and d.first(ns, "改成 $8,200 福華飯店", True) is not None and d.has(ns, "是另一筆", True), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "改成 $8,200 福華飯店", 8, "改成 $8,200"))
    wait_toast("已改成 $8,200（原本預估 $10,000）", "提示「已改成 $8,200（原本預估 $10,000）」")
    d.time.sleep(4)
    ns = d.shot("改好了")
    d.check("待確認不見；明細福華飯店 -$8,200、沒有「預估」；本月支出 $8,200",
            no_remind(ns, "刷卡") and d.has(ns, "-$8,200", True) and not d.has(ns, "預估", True) and value_below(ns, "本月支出") == "$8,200",
            pend_texts(ns))


@case(D, "刷卡通知分期：寫「分 12 期」的待確認標分期、寫每期多少，按記直接記成 12 期", visual=True)
def t_card_inst():
    s = S.Seed(f.today())
    d.fresh(card_noti_seed(s))
    card_noti_on()
    bank_post("i1", f"末四碼1234於{today_slash()}在燦坤消費NT$12,000，分12期")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("待確認的分期")
    d.check("待確認：標「分 12 期」、寫「每期 $1,000」，分類照同名分類帶「3C」",
            d.has(ns, "分 12 期", True) and d.has(ns, "分 12 期，每期 $1,000", True) and any(n.text.endswith("・3C") for n in ns), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "記 燦坤", 8, "記 燦坤"))
    wait_toast("已記 燦坤 分 12 期，每期 $1,000", "提示「已記 燦坤 分 12 期，每期 $1,000」")
    d.time.sleep(4)
    ns = d.shot("記成分期")
    d.check("明細有燦坤 -$1,000、標「分期 1/12」；本月支出 $1,000",
            d.has(ns, "-$1,000", True) and d.has(ns, "分期 1/12", False) and value_below(ns, "本月支出") == "$1,000", pend_texts(ns))


@case(D, "店家欄位：店家和備註同一列（店家在左、約 4 成寬）、點店家格變一整列和用過的店家；按「<」收成小圓鈕，重開 App 還是收起來；明細寫「店家・備註」", visual=True)
def t_shop_field():
    d.fresh(f.base_seed())
    f.open_add()
    ns = d.shot("記一筆有店家格")
    shop = d.first(ns, "店家", True)
    note = d.first(ns, "備註（選填）", True)
    d.check("店家和備註同一列、店家在左邊而且比較窄",
            shop is not None and note is not None and abs(shop.cy - note.cy) < 40 and shop.cx < note.cx, pend_texts(ns))
    if shop is None:
        return
    d.tap(shop)
    d.time.sleep(0.6)
    d.type_text("7-11")
    d.time.sleep(0.6)
    ns = d.nodes()
    wide = next((e for e in d.edits() if e.text == "7-11"), None)
    note = d.first(ns, "備註（選填）", True)
    d.check("打字時店家變一整列、備註到下一列", wide is not None and note is not None and wide.x2 - wide.x1 > 600 and note.cy > wide.cy + 40, pend_texts(ns))
    d.tap(d.first(d.nodes(), "備註（選填）", True))
    d.type_text("tuna rice")
    d.hide_ime()
    f.keypad("45")
    f.save_edit()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1)
    ns = d.shot("明細")
    d.check("明細那筆寫「7-11・tuna rice」", d.has(ns, "7-11・tuna rice", True), pend_texts(ns))
    # 再記一筆：點店家格列出用過的店家
    f.open_add()
    d.tap(d.first(d.nodes(), "店家", True))
    d.time.sleep(0.8)
    ns = d.shot("用過的店家")
    d.check("點店家格列出「用過的店家」7-11", d.has(ns, "用過的店家", True) and len(d.find(ns, "7-11", True)) >= 1, pend_texts(ns))
    d.hide_ime()
    done = sorted(d.find(d.nodes(), "完成", True), key=lambda n: n.cy)
    if done and done[0].cy < 900:
        d.tap(done[0])
    d.tap(d.wait(lambda n: n.desc == "收起店家", 8, "收起店家"))
    d.time.sleep(0.8)
    ns = d.shot("收起來")
    btn = d.first(ns, "打開店家", True)
    note = d.first(ns, "備註（選填）", True)
    d.check("收起來：店家格不見，備註左邊剩一個小圓鈕",
            d.first(ns, "店家", True) is None and btn is not None and note is not None and btn.cx < note.cx and abs(btn.cy - note.cy) < 40, pend_texts(ns))
    d.back()
    d.time.sleep(1)
    d.restart()
    f.open_add()
    ns = d.shot("重開 App 再記一筆")
    d.check("重開 App 後還是收起來", d.first(ns, "店家", True) is None and d.first(ns, "打開店家", True) is not None, pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "打開店家", 8, "打開店家"))
    d.time.sleep(0.8)
    ns = d.shot("打開")
    d.check("點小圓鈕打開店家格", d.first(ns, "店家", True) is not None, pend_texts(ns))


@case(D, "刷卡通知照上次的記法：同一家店、金額一樣帶店家・備註和分類（不寫照哪天的記法）；別的金額只帶店家的叫法", visual=True)
def t_card_shop_memo():
    s = S.Seed(f.today())
    t = s.expense(s.back(1), 45, S.C_BREAKFAST, acc=S.CARD, note="雙蔬鮪魚飯糰")
    t["shop"] = "7-11"
    t["bankShop"] = "統一超商"
    d.fresh(card_noti_seed(s))
    card_noti_on()
    bank_post("s1", f"【刷卡通知】金額NT$45元 卡號末四碼1234於{today_slash()} 08:42在OP錢包統一超商刷卡")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("照上次的記法")
    d.check("待確認：名稱「7-11・雙蔬鮪魚飯糰」、不寫「照 … 的記法」、分類早餐、第二行有 OP錢包",
            d.has(ns, "7-11・雙蔬鮪魚飯糰", True) and not any(n.text.startswith("照") and n.text.endswith("的記法") for n in ns)
            and any("OP錢包" in n.text and "早餐" in n.text for n in ns), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "記 統一超商", 8, "記 統一超商"))
    wait_toast("已記 7-11・雙蔬鮪魚飯糰 $45", "提示「已記 7-11・雙蔬鮪魚飯糰 $45」")
    d.time.sleep(4)
    ns = d.shot("記好了")
    d.check("待確認不見；明細有兩筆「7-11・雙蔬鮪魚飯糰」", no_remind(ns, "刷卡") and len(d.find(ns, "7-11・雙蔬鮪魚飯糰", True)) >= 2, pend_texts(ns))
    # 別的金額：只帶店家
    bank_post("s2", f"【刷卡通知】金額NT$35元 卡號末四碼1234於{today_slash()} 15:10在OP錢包統一超商刷卡")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("別的金額")
    d.check("$35：名稱「7-11」、沒有「照 … 的記法」", d.has(ns, "7-11", True) and not any(n.text.startswith("照") and n.text.endswith("的記法") for n in ns), pend_texts(ns))


@case(D, "確認已經有一筆時補上銀行寫的：修改頁右上角有信用卡圖示，點開寫商店統一超商，按「商店對錯了」視窗不關、變「復原」，按復原變回來；再按一次、存檔後圖示不見、下次不照它帶", visual=True)
def t_card_shop_had():
    s = S.Seed(f.today())
    s.expense(0, 45, S.C_BREAKFAST, acc=S.CARD, note="雙蔬鮪魚飯糰", time=500)
    d.fresh(card_noti_seed(s))
    card_noti_on()
    bank_post("h1", f"【刷卡通知】金額NT$45元 卡號末四碼1234於{today_slash()} 08:42在OP錢包統一超商刷卡")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    d.tap(d.wait(lambda n: n.desc == "已經記過了 統一超商", 8, "已經記過了 統一超商"))
    d.time.sleep(4.5)
    ns = d.shot("已經記過了")
    row = d.first(ns, "統一超商・雙蔬鮪魚飯糰", True)
    d.check("自己記的那筆補上店家：明細寫「統一超商・雙蔬鮪魚飯糰」", row is not None, pend_texts(ns))
    if row is None:
        return
    d.tap(row)
    f.edit_open()
    ns = d.shot("修改頁")
    icon = d.first(ns, "刷卡通知寫的", True)
    d.check("修改頁店家是統一超商、右上角有信用卡圖示", d.has(ns, "統一超商", True) and icon is not None, pend_texts(ns))
    if icon is None:
        return
    d.tap(icon)
    d.time.sleep(1)
    ns = d.shot("刷卡通知寫的")
    d.check("彈出：商店統一超商、說明寫任何一張卡和 NT$45、有「商店對錯了」、沒有錢包那行",
            d.has(ns, "統一超商", True) and d.has(ns, "任何一張卡", False) and d.has(ns, "45 的話", False)
            and d.has(ns, "商店對錯了", True) and not d.has(ns, "錢包", True), pend_texts(ns))
    d.tap(d.first(ns, "商店對錯了", True))
    d.time.sleep(0.8)
    ns = d.shot("按了商店對錯了")
    d.check("視窗不關：商店寫「統一超商（已拿掉）」、按鈕變「復原」",
            d.has(ns, "統一超商（已拿掉）", True) and d.has(ns, "復原", True) and not d.has(ns, "商店對錯了", True), pend_texts(ns))
    d.tap(d.first(ns, "復原", True))
    d.time.sleep(0.8)
    ns = d.shot("按了復原")
    d.check("按復原：商店變回統一超商、按鈕變回「商店對錯了」",
            d.has(ns, "商店對錯了", True) and not d.has(ns, "（已拿掉）", False), pend_texts(ns))
    d.tap(d.first(ns, "商店對錯了", True))
    d.time.sleep(0.6)
    d.tap_text("關閉", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("拿掉後關閉")
    gray = d.first(ns, "刷卡通知寫的", True)
    d.check("關掉視窗：信用卡圖示還在（變灰，存檔前還能復原）", gray is not None, pend_texts(ns))
    f.save_edit()
    d.time.sleep(1.5)
    row = d.first(d.shot("存好"), "統一超商・雙蔬鮪魚飯糰", True)
    if row is not None:
        d.tap(row)
        f.edit_open()
        ns = d.shot("存檔後再打開")
        d.check("存檔後再打開：信用卡圖示不見（這筆不是通知記的）", d.first(ns, "刷卡通知寫的", True) is None, pend_texts(ns))
        d.back()
        d.time.sleep(1)
    bank_post("h2", f"【刷卡通知】金額NT$45元 卡號末四碼1234於{today_slash()} 12:30在OP錢包統一超商刷卡")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("下一則通知")
    d.check("下一則統一超商 $45 不照那筆帶：名稱是「統一超商」、沒有「照 … 的記法」",
            d.first(ns, "記 統一超商", True) is not None and not d.has(ns, "統一超商・雙蔬鮪魚飯糰・", False)
            and not any(n.text.startswith("照") and n.text.endswith("的記法") for n in ns), pend_texts(ns))


@case(D, "像廣告的通知：不放進待確認、收到的通知標「像廣告，不記」；點進去按「其實是刷卡」放回待確認", visual=True)
def t_card_ad():
    s = S.Seed(f.today())
    d.fresh(card_noti_seed(s))
    card_noti_on()
    ad = "冬天來吃築間集團燒肉/鍋物/銅盤/港點品牌，TWQR條碼付最高拿500元！"
    bank_post("ad1", ad)
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("收到廣告")
    d.check("廣告沒放進待確認：首頁沒有「刷卡等你確認」、沒有 $500", no_remind(ns, "刷卡") and not d.has(ns, "$500", True), pend_texts(ns))
    try:
        row = to_noti(ad, tab="廣告")
    except TimeoutError as e:
        d.check("收到的通知裡有那則廣告", False, str(e))
        return
    ns = d.shot("收到的通知")
    d.check("收到的通知標「像廣告，不記」", d.has(ns, "像廣告，不記", True), pend_texts(ns))
    d.tap(row)
    try:
        d.wait_text("教它讀這種通知", timeout=8)
    except TimeoutError:
        d.check("點那則打開教範本", False, pend_texts(d.nodes()))
        return
    d.time.sleep(1)
    ns = d.shot("教範本上面")
    d.check("教範本上面寫「這則看起來像廣告，沒放進待確認」、理由有「最高」、有「其實是刷卡」",
            d.has(ns, "這則看起來像廣告，沒放進待確認", True) and d.has(ns, "「最高」", False) and d.has(ns, "其實是刷卡", True), pend_texts(ns))
    d.tap_text("其實是刷卡", exact=True)
    try:
        d.wait_text("放回待確認了", timeout=4, exact=False)
        d.check("提示「放回待確認了」", True)
    except (TimeoutError, TypeError):
        d.check("提示「放回待確認了」", any("放回待確認了" in n.text for n in d.nodes()), pend_texts(d.nodes()))
    d.time.sleep(1)
    ns = d.shot("按了其實是刷卡")
    d.check("那塊不見了", not d.has(ns, "其實是刷卡", True), pend_texts(ns))
    d.back()
    d.time.sleep(1)
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("放回待確認")
    d.check("首頁待確認有那筆 $500", d.has(ns, "刷卡等你確認", False) and d.has(ns, "$500", True), pend_texts(ns))


@case(D, "收到的通知分成刷卡紀錄／廣告／其他三頁，旁邊寫幾則，預設在刷卡紀錄", visual=True)
def t_card_noti_tabs():
    s = S.Seed(f.today())
    d.fresh(card_noti_seed(s))
    card_noti_on()
    spend = f"您的信用卡末四碼1234於{today_slash()} 12:10在全聯福利中心消費NT$350"
    # 「立即登錄」加數字會被 Android 當成驗證碼藏起來（Sensitive notification content hidden），用 TC300 那則
    ad = "冬天來吃築間集團燒肉/鍋物/銅盤/港點品牌，TWQR條碼付最高拿500元！"
    pts = "您已獲得 2 點"
    bank_post("tb1", spend)
    bank_post("tb2", ad)
    bank_post("tb3", pts)
    to_main()
    f.me_page("刷卡通知")
    d.time.sleep(1)
    for _ in range(4):
        ns = d.nodes()
        if any(n.text.startswith("刷卡紀錄 ") for n in ns):
            break
        d.scroll_down(1)
    ns = d.shot("三個分頁")
    d.check("三個分頁：刷卡紀錄 1、廣告 1、其他 1",
            d.has(ns, "刷卡紀錄 1", True) and d.has(ns, "廣告 1", True) and d.has(ns, "其他 1", True), pend_texts(ns))
    d.check("預設在刷卡紀錄：看得到全聯那則，看不到廣告和點數",
            d.has(ns, spend, True) and not d.has(ns, ad, True) and not d.has(ns, pts, True), pend_texts(ns))
    noti_tab("廣告")
    ns = d.shot("廣告分頁")
    d.check("廣告分頁：只有那則廣告、標「像廣告，不記」",
            d.has(ns, ad, True) and d.has(ns, "像廣告，不記", True) and not d.has(ns, spend, True), pend_texts(ns))
    noti_tab("其他")
    ns = d.shot("其他分頁")
    d.check("其他分頁：只有點數通知、標「不是消費」",
            d.has(ns, pts, True) and d.has(ns, "不是消費", True) and not d.has(ns, ad, True), pend_texts(ns))


@case(D, "範本照仔細程度排：點 App 看範本 1、2；教範本那頁列出這個 App 的範本和跟這則的關係", visual=True)
def t_card_tpl_order():
    import json as _json
    s = S.Seed(f.today())
    root = _json.loads(card_noti_seed(s))
    smp = "交易提醒店家COSTCO已扣款NTD 2,350"
    amt = {"f": "AMOUNT", "s": smp.index("2,350"), "e": len(smp) - 1}
    c0 = smp.index("COSTCO")
    # 1 仔細：交易提醒店家【商店】已扣款NTD【金額】；2 寬鬆（後來才存）：交易提醒【商店】已扣款NTD【金額】
    root["notiTpls"] = [
        {"id": 900, "pkg": SHELL_PKG, "sample": smp, "created": f.today().toordinal() - 719163,
         "marks": [{"f": "MERCHANT", "s": c0, "e": c0 + 5}, amt]},
        {"id": 901, "pkg": SHELL_PKG, "sample": smp, "created": f.today().toordinal() - 719163,
         "marks": [{"f": "MERCHANT", "s": smp.index("店家"), "e": c0 + 5}, amt]},
    ]
    root["nextId"] = max(root.get("nextId", 1000), 1000)
    d.fresh(_json.dumps(root, ensure_ascii=False))
    card_noti_on()
    t1 = "交易提醒 店家 UNIQLO 已扣款 NTD 990"
    bank_post("o1", t1)
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=6)
    d.time.sleep(1.5)
    ns = d.shot("仔細的先讀")
    d.check("用比較仔細的範本讀：待確認商店是 UNIQLO（不是「店家UNIQLO」）",
            d.has(ns, "UNIQLO", True) and not d.has(ns, "店家UNIQLO", True), pend_texts(ns))
    f.me_page("刷卡通知")
    d.time.sleep(1)
    d.tap_text("範本 2 個 ›", exact=True)
    d.time.sleep(1)
    ns = d.shot("App 的範本")
    names = [n.text for n in ns if n.text.startswith("X 銀行・交易")]
    d.check("點 App：兩個範本照 1、2 排，比較仔細的在前、它讀了 1 則",
            d.has(ns, "1", True) and d.has(ns, "2", True) and len(names) == 2 and d.has(ns, "最近 7 天用它讀了 1 則", False)
            and d.has(ns, "最近 7 天用它讀了 0 則", False), pend_texts(ns))
    d.back()
    d.time.sleep(1)
    # 回到刷卡通知總覽（沒有底部分頁），往下找那則
    try:
        row = None
        for _ in range(4):
            ns = d.nodes()
            row = d.first(ns, t1, True)
            if row is not None:
                break
            d.scroll_down(1)
        if row is None:
            raise TimeoutError(f"收到的通知裡找不到「{t1}」")
        d.tap(row)
        d.wait_text("教它讀這種通知", timeout=8)
    except TimeoutError as e:
        d.check("點那則打開教範本", False, str(e))
        return
    d.time.sleep(1)
    for _ in range(3):
        ns = d.nodes()
        if d.has(ns, "對得上，但排後面", True):
            break
        d.scroll_down(1)
    ns = d.shot("4. 這個 App 的範本")
    d.check("教範本：有「4. X 銀行 的範本」，正在改的寫「存好後排第 1，這則用它讀」，另一個寫「對得上，但排後面」",
            d.has(ns, "4. X 銀行 的範本（寫得比較仔細的先比）", True) and d.has(ns, "存好後排第 1，這則用它讀", True)
            and d.has(ns, "對得上，但排後面", True), pend_texts(ns))


@case(D, "免除：Amy 的頁面按「免除」，勾報銷免掉（寫原因）、不動帳戶、紀錄有一列可以刪；我不用還 Amy 那邊也可以", visual=True)
def t_waive():
    s = empty_seed()
    t = s.expense(0, 1000, S.C_LUNCH, note="team lunch")
    t.update(reimb=1, reimbAmount=1000, reimbItems=[S.reimb_item("Amy", 1000)])
    t = s.expense(0, 800, S.C_DINNER, acc=None, note="dinner")
    t.update(debtItems=[dict(who="Amy", amount=800, units=0, done=False, pays=[])], debtSelf=0)
    d.fresh(s.json())
    open_reimb_debt_home()
    f.tap_person("Amy")
    f.person_page()
    d.tap_text("免除", exact=True)
    try:
        d.wait_text("免除・Amy", timeout=8)
    except TimeoutError:
        d.check("按「免除」打開免除頁", False, [n.text for n in d.nodes() if n.text][:30])
        return
    d.time.sleep(1)
    ns = d.shot("免除頁")
    d.check("免除頁：上面選 Amy 不用還我／我不用還 Amy，列出 team lunch 待收 $1,000、寫算你自己的支出",
            d.has(ns, "Amy 不用還我", True) and d.has(ns, "我不用還 Amy", True) and any(n.text.startswith("team lunch") for n in ns)
            and d.has(ns, "待收 $1,000", True) and d.has(ns, "改算你自己的支出", False), [n.text for n in ns if n.text][:30])
    # 沒勾就按：紅框提示
    c = [n for n in d.nodes() if n.text.startswith("免除 $")]
    d.tap(max(c, key=lambda n: n.cy))
    d.time.sleep(0.8)
    ns = d.shot("沒勾")
    d.check("沒勾就按：提示「請至少勾一筆要免除的帳」", d.has(ns, "請至少勾一筆要免除的帳", True), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text.startswith("team lunch"), 8, "team lunch"))
    d.time.sleep(0.5)
    d.fill(d.edits()[0], "birthday")
    d.hide_ime()
    d.time.sleep(0.5)
    ns = d.shot("勾好")
    d.check("勾好：按鈕寫「免除 $1,000」", d.has(ns, "免除 $1,000", True), [n.text for n in ns if n.text][:30])
    c = [n for n in d.nodes() if n.text == "免除 $1,000"]
    d.tap(max(c, key=lambda n: n.cy))
    wait_toast("已免除：Amy 不用還 $1,000", "提示「已免除：Amy 不用還 $1,000」")
    d.time.sleep(4)
    ns = d.shot("免除後")
    d.check("回到 Amy 的頁面：淨額變成你還欠 Amy $800", d.has(ns, "你還欠Amy $800", True), [n.text for n in ns if n.text][:30])
    f.person_tab("紀錄")
    ns = d.shot("紀錄")
    d.check("紀錄有「Amy 不用還我」$1,000、寫 team lunch、沒有動帳戶、原因 birthday",
            d.has(ns, "Amy 不用還我", True) and d.has(ns, "$1,000", True) and any("team lunch" in n.text and "沒有動帳戶" in n.text and "birthday" in n.text for n in ns),
            [n.text for n in ns if n.text][:30])
    # 我不用還 Amy
    d.tap_text("免除", exact=True)
    d.wait_text("免除・Amy", timeout=8)
    d.time.sleep(1)
    ns = d.shot("剩欠款")
    d.check("報銷都結清了：不用選方向，直接列 dinner 待還 $800",
            not d.has(ns, "Amy 不用還我", True) and any(n.text.startswith("dinner") for n in ns) and d.has(ns, "待還 $800", True), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text.startswith("dinner"), 8, "dinner"))
    d.time.sleep(0.5)
    c = [n for n in d.nodes() if n.text == "免除 $800"]
    d.tap(max(c, key=lambda n: n.cy))
    wait_toast("已免除：不用還Amy $800", "提示「已免除：不用還Amy $800」")
    d.time.sleep(4)
    ns = d.shot("兩清")
    d.check("兩邊都免除：淨額兩清", d.has(ns, "兩清", True), [n.text for n in ns if n.text][:30])
    # 刪掉第一次免除：Amy 又欠我 $1,000
    f.person_tab("紀錄")
    ns = d.nodes()
    d.tap(next(n for n in ns if n.text == "Amy 不用還我"))
    d.time.sleep(0.8)
    d.tap_text("刪除這次免除", exact=True)
    wait_toast("已刪除這次免除", "提示「已刪除這次免除」")
    d.time.sleep(4)
    ns = d.shot("刪掉一次")
    d.check("刪掉 team lunch 那次：Amy 還欠你 $1,000", d.has(ns, "Amy還欠你 $1,000", True), [n.text for n in ns if n.text][:30])


def ym_add(y, m, k):
    t = y * 12 + (m - 1) + k
    return t // 12, t % 12 + 1


def ym_count(a, b):
    return (b[0] * 12 + b[1]) - (a[0] * 12 + a[1]) + 1


@case(D, "統計自訂期間：趨勢分頁有全部、自訂，點自訂跳出月份表選開始、結束（最少 2 個月）；總資產頁的自訂分開記", visual=True)
def t_stats_custom_range():
    d.fresh(asset_seed())
    today = f.today()
    first = today - S.datetime.timedelta(days=65)
    fm = (first.year, first.month)
    now = (today.year, today.month)
    lm = ym_add(now[0], now[1], -1)
    f.tab("統計")
    d.time.sleep(2)
    d.tap_text("趨勢", exact=True)
    d.time.sleep(2)
    ns = d.shot("趨勢：四顆期間按鈕")
    d.check("趨勢分頁有：近 6 個月、近 12 個月、全部、自訂",
            all(d.has(ns, t, True) for t in ("近 6 個月", "近 12 個月", "全部", "自訂")), [n.text for n in ns if n.text][:20])
    d.tap_text("全部", exact=True)
    d.time.sleep(1.5)
    n_all = max(ym_count(fm, now), 2)
    ns = d.shot("全部")
    d.check(f"全部：從第一筆的月份到這個月，卡片寫「這 {n_all} 個月」",
            any(n.text.startswith(f"這 {n_all} 個月一共") for n in ns), [n.text for n in ns if n.text][:20])
    d.tap_text("自訂", exact=True)
    d.wait_text("自訂期間", timeout=10)
    ns = d.shot("自訂視窗：一開始是現在看的期間")
    d.check(f"視窗有開始、結束、先點開始的月份、共 {n_all} 個月",
            d.has(ns, "開始", True) and d.has(ns, "結束", True) and d.has(ns, "先點開始的月份", True) and d.has(ns, f"共 {n_all} 個月", True),
            [n.text for n in ns if n.text][:30])
    if now[1] < 12 and fm[0] == now[0]:
        d.tap_text(f"{now[0]} 年 {now[1] + 1} 月", exact=True, lowest=True)
        ns = d.nodes()
        d.check("這個月以後的月份點不了（點了開始、共幾個月都沒變）",
                d.has(ns, "先點開始的月份", True) and d.has(ns, f"共 {n_all} 個月", True), [n.text for n in ns if n.text][:30])
    # 開始、結束都點同一個月：只有 1 個月，按好要提示
    d.tap_text(f"{fm[0]} 年 {fm[1]} 月", exact=True, lowest=True)
    ns = d.nodes()
    d.check("點了開始，自動換成選結束", d.has(ns, "再點結束的月份（按 ‹ › 換年）", True), [n.text for n in ns if n.text][:30])
    d.tap_text(f"{fm[0]} 年 {fm[1]} 月", exact=True, lowest=True)
    d.tap_text("好", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("只選 1 個月按好")
    d.check("提示「至少要選 2 個月」、視窗沒關", d.has(ns, "至少要選 2 個月", True) and d.has(ns, "自訂期間", True), [n.text for n in ns if n.text][:30])
    if lm[0] != fm[0]:
        d.tap(next(n for n in d.nodes() if n.desc == "下一年"))
    d.tap_text(f"{lm[0]} 年 {lm[1]} 月", exact=True, lowest=True)
    k = ym_count(fm, lm)
    ns = d.shot("選好開始、結束")
    d.check(f"共 {k} 個月，提示消失", d.has(ns, f"共 {k} 個月", True) and not d.has(ns, "至少要選 2 個月", True), [n.text for n in ns if n.text][:30])
    d.tap_text("好", exact=True)
    d.time.sleep(1.5)
    span = f"{fm[0]}/{fm[1]} ～ {lm[0]}/{lm[1]}"
    ns = d.shot("自訂期間的趨勢")
    d.check(f"那顆寫 {span}，卡片寫「這 {k} 個月」",
            not d.has(ns, "自訂期間", True) and d.has(ns, span, True) and any(n.text.startswith(f"這 {k} 個月一共") for n in ns),
            [n.text for n in ns if n.text][:20])
    d.tap_text("近 6 個月", exact=True)
    d.time.sleep(1)
    ns = d.nodes()
    d.check("切回近 6 個月，自訂那顆還是寫剛剛的期間", d.has(ns, span, True) and any(n.text.startswith("近 6 個月一共") for n in ns),
            [n.text for n in ns if n.text][:20])
    # 總資產頁的自訂分開記
    d.tap_text("看變化 ›", exact=True)
    d.wait_text("現在的組成", timeout=10)
    ns = d.shot("總資產頁")
    d.check("總資產頁：全部後面是「自訂」（跟趨勢分開記）", d.has(ns, "自訂", True) and not d.has(ns, span, True), [n.text for n in ns if n.text][:20])
    d.tap_text("自訂", exact=True)
    d.wait_text("自訂期間", timeout=10)
    s12 = ym_add(now[0], now[1], -11)
    d.check("一開始是近 12 個月", d.has(d.nodes(), "共 12 個月", True))
    d.tap_text("好", exact=True)
    d.time.sleep(1.5)
    span12 = f"{s12[0]}/{s12[1]} ～ {now[0]}/{now[1]}"
    ns = d.shot("總資產自訂")
    d.check(f"總資產頁那顆寫 {span12}，總資產變化寫「這段期間」",
            d.find(ns, span12, True) != [] and any(n.text.startswith("這段期間") for n in ns), [n.text for n in ns if n.text][:20])
    d.back()
    d.time.sleep(1.5)
    ns = d.nodes()
    d.check("回到趨勢，自訂那顆還是趨勢自己的期間", d.has(ns, span, True), [n.text for n in ns if n.text][:20])


@case(D, "快速加入庫存：股數按鍵盤「下一個」跳出成本的小算盤，「下一檔」跳到新一列的代號、「完成」只關掉", visual=True)
def t_quick_holdings_next():
    d.fresh(empty_seed(invest=True).json())
    open_account("測試證券")
    d.tap_text("已經有股票了？", exact=True)
    d.wait_text("只記持股", exact=False, timeout=10)
    d.time.sleep(0.8)

    def kp(s):
        for ch in s:
            c = [x for x in d.nodes() if x.text == ch]
            d.tap(max(c, key=lambda x: x.cy), settle=0.3)

    def codes():
        return [n.text for n in d.nodes() if n.cls.endswith("EditText") and n.cx < d._screen()[0] // 3]

    w = d._screen()[0]

    def enter(ok):
        """按「下一個」。模擬器用實體鍵盤：還在輸入中時，輸入法會把第一個 Enter 拿去確定文字，沒跳就再按一次"""
        for _ in range(3):
            d.sh("input keyevent 66")
            d.time.sleep(1.2)
            if any(ok(n) for n in d.nodes()):
                return

    def on_qty(n):
        return n.cls.endswith("EditText") and n.focused and n.cx > w // 3

    ed = d.edits()
    d.tap(ed[0])
    d.type_text("2330")
    enter(on_qty)
    d.type_text("1000")
    enter(lambda n: n.text == "2330 的每股均價")
    ns = d.shot("股數按下一個：跳出小算盤")
    d.check("代號按下一個跳到股數、股數按下一個跳出「2330 的每股均價」小算盤，有完成和下一檔",
            d.has(ns, "÷", True) and d.has(ns, "2330 的每股均價", True) and d.has(ns, "下一檔 ›", True), [n.text for n in ns if n.text][:30])
    kp("580")
    d.tap_text("下一檔 ›", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("按下一檔：多一列、鍵盤跳到新的代號")
    # 模擬器用實體鍵盤、不會跳出手機鍵盤：游標有沒有跳到新的代號，看下面打的 0050 有沒有進到第二列
    d.check("多了一列", len(codes()) == 2, codes())
    d.type_text("0050")
    enter(on_qty)
    d.type_text("2000")
    enter(lambda n: n.text == "0050 的每股均價")
    d.check("第二列也跳出小算盤", d.has(d.nodes(), "0050 的每股均價", True), [n.text for n in d.nodes() if n.text][:30])
    kp("152.3")
    d.tap_text("完成", exact=True, lowest=True)
    d.time.sleep(1)
    ns = d.shot("按完成：只關掉")
    d.check("按完成只關掉，沒有多一列", len(codes()) == 2 and not d.has(ns, "÷", True), codes())
    d.check("「下一檔」後游標跳到新的代號（0050 打在第二列），成本 $580,000、$304,600",
            codes() == ["2330", "0050"] and d.has(ns, "成本 $580,000", False) and d.has(ns, "成本 $304,600", False), [n.text for n in ns if "成本" in n.text or n.text in ("2330", "0050")])
    d.tap(next(n for n in d.nodes() if n.desc == "金額欄位：0050 的每股均價"))
    d.wait_text("÷", timeout=8)
    d.tap_text("下一檔 ›", exact=True)
    d.time.sleep(1.5)
    d.hide_ime()
    d.check("最後一檔按下一檔：多一列", len(codes()) == 3, codes())
    d.tap_text("全部加入（2 檔）", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("加入之後")
    d.check("空的那列不算：持股 1000 股・均價 580.00、2000 股・均價 152.30",
            any("1000 股・均價 580.00" in n.text for n in ns) and any("2000 股・均價 152.30" in n.text for n in ns), [n.text for n in ns if "股" in n.text])


def preorder_seed():
    """預算 $10,000、今天花了 $1,000；預購 headphone $2,980 預計今天買（還沒回答）"""
    import json as _json
    s = S.Seed(f.today(), budget=10000)
    s.expense(0, 1000, S.C_FOOD, note="lunch")
    root = _json.loads(s.json())
    t = f.today().toordinal() - S.datetime.date(1970, 1, 1).toordinal()
    root["preorders"] = [dict(id=9001, bookId=S.BOOK, amount=2980, categoryId=S.C_SHOP, accountId=S.CARD, day=t, note="headphone",
                              shop="", tags=[], created=t - 10, status=0, txnId=0, doneDay=0)]
    root["nextId"] = 9100
    return _json.dumps(root, ensure_ascii=False)


@case(D, "預購：首頁預算先扣預留、「買好了嗎」按買了照實際記；預購清單新增一筆（記一筆有預購按鈕）、按沒買放回預算", visual=True)
def t_preorder():
    d.fresh(preorder_seed())
    d.time.sleep(2)
    home_open("預購")
    ns = d.shot("首頁：買好了嗎、預算扣預留")
    d.check("首頁有「買好了嗎？」：headphone 預計今天、預估 $2,980",
            d.has(ns, "買好了嗎？", True) and d.has(ns, "headphone", True) and d.has(ns, "預估 $2,980", True), [n.text for n in ns if n.text][:30])
    d.check("預算：已花 $1,000・還剩 $6,020，其中預留給預購 $2,980（headphone）",
            d.has(ns, "已花 $1,000・還剩 $6,020（預算 $10,000）", True) and d.has(ns, "其中預留給預購 $2,980（headphone）  ›", True),
            [n.text for n in ns if "預算" in n.text or "預留" in n.text])
    # 點那行：預購清單只列這個月預留的
    d.tap_text("其中預留給預購 $2,980（headphone）  ›", exact=True)
    m = f.today().month
    d.wait_text(f"{m} 月預留", timeout=10)
    ns = d.shot("這個月預留給誰")
    d.check(f"打開預購清單：{m} 月預留 $2,980、有「{m} 月」「全部」、列 headphone",
            d.has(ns, "$2,980", True) and d.has(ns, f"{m} 月", True) and d.has(ns, "全部", True) and d.has(ns, "headphone", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)
    home_open("預購")
    d.tap(next(n for n in d.nodes() if n.desc == "買了 headphone"))
    # 備註已經帶好 headphone，看不到「備註（選填）」：等「買了預購」那行
    d.wait(lambda n: n.text.startswith("買了預購"), 15, "買了預購那行")
    d.time.sleep(1)
    ns = d.shot("買了：記一筆帶好")
    d.check("記一筆帶好 headphone、$2,980，寫「買了預購」",
            any(n.text.startswith("買了預購「headphone」") for n in ns) and d.has(ns, "headphone", True) and d.has(ns, "2,980", False),
            [n.text for n in ns if n.text][:30])
    f.keypad("C")
    f.keypad("2500")
    f.save_edit()
    d.time.sleep(1.5)
    ns = d.shot("買好了")
    d.check("買好了嗎不見了；預算照實際的：已花 $3,500・還剩 $6,500，沒有預留那行",
            no_remind(ns, "預購") and d.has(ns, "已花 $3,500・還剩 $6,500（預算 $10,000）", True) and not d.has(ns, "其中預留", False),
            [n.text for n in ns if n.text][:30])
    f.tab("我的")
    d.time.sleep(1)
    d.tap_text("預購清單", exact=True)
    d.wait_text("已經預留", timeout=10)
    d.tap_text("買了 1", exact=True)
    d.time.sleep(1)
    ns = d.shot("買了分頁")
    d.check("買了分頁：實際 $2,500（比預估少 $480）", any("實際 $2,500（比預估少 $480）" in n.text for n in ns), [n.text for n in ns if n.text][:30])
    d.tap_text("＋ 新增預購", exact=True)
    d.wait_text("備註（選填）", timeout=15)
    d.time.sleep(1)
    ns = d.shot("新增預購：預購已經開著")
    week = f.today() + S.datetime.timedelta(days=7)
    d.check(f"預購按鈕亮著、寫先從 {week.month} 月的預算扣掉、{week.month}/{week.day} 會問",
            d.has(ns, "預購", True) and any(n.text.startswith(f"預購：先從 {week.month} 月的預算扣掉") and f"{week.month}/{week.day} 會問你買了沒" in n.text for n in ns),
            [n.text for n in ns if n.text][:30])
    d.tap_text("備註（選填）", exact=True)
    d.type_text("switch")
    d.hide_ime()
    f.keypad("5000")
    c = [n for n in d.nodes() if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.wait_text("已經預留", timeout=15)
    d.time.sleep(0.5)
    ns = d.shot("加入預購清單")
    d.check("等著買：switch $5,000、還有 7 天；已經預留 $5,000",
            d.has(ns, "switch", True) and any(n.text.endswith("還有 7 天") for n in ns) and d.has(ns, "$5,000", True), [n.text for n in ns if n.text][:30])
    d.tap_text("switch", exact=True)
    d.wait_text("延後", timeout=8)
    d.tap_text("沒買", exact=True, lowest=True)
    d.time.sleep(1)
    ns = d.shot("沒買")
    d.check("按沒買：提示預留的放回預算、沒買 1", d.has(ns, "沒買 1", True) and any("放回預算了" in n.text for n in ns), [n.text for n in ns if n.text][:30])


@case(D, "刷卡通知剛好 $1：標「可能是試刷」、多一顆「是試刷」；記成預估出現在信用卡還沒請款、之後同一家店請款可以改金額；不記標「試刷，不記」", visual=True)
def t_card_test_charge():
    s = S.Seed(f.today())
    s.expense(-3, 900, S.C_TRAFFIC, acc=S.CARD, note="台灣中油")
    d.fresh(card_noti_seed(s))
    card_noti_on()
    day = today_slash()
    bank_post("t1", f"您的信用卡末四碼1234於{day} 08:12在台灣中油消費NT$1")
    bank_post("t2", f"您的信用卡末四碼1234於{day} 09:30在UBER消費NT$1")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=8)
    d.time.sleep(1)
    ns = d.shot("兩筆 $1")
    d.check("兩筆都標「可能是試刷」、寫真正的金額之後才會知道、有「是試刷」",
            len(d.find(ns, "可能是試刷", True)) == 2 and any(n.text.startswith("剛好 $1：可能是試刷") for n in ns) and len(d.find(ns, "是試刷", True)) == 2,
            pend_texts(ns))
    # 台灣中油：是試刷 → 記成預估
    btns = sorted(d.find(ns, "是試刷", True), key=lambda n: n.cy)
    d.tap(btns[0])
    d.wait_text("台灣中油 $1 是試刷", timeout=8)
    ns = d.shot("是試刷：記或不記")
    d.check("視窗有實際金額欄、「先記 $1，之後再填」「不記」",
            any(n.desc == "金額欄位：台灣中油 實際金額" for n in ns) and d.has(ns, "先記 $1，之後再填", True) and d.has(ns, "不記", True), pend_texts(ns))
    d.tap_text("先記 $1，之後再填", exact=True)
    d.time.sleep(0.6)
    ns = d.nodes()
    d.check("提示「已記成預估 台灣中油 $1，請款時再改」", any(n.text.startswith("已記成預估") and "台灣中油" in n.text for n in ns), pend_texts(ns))
    d.time.sleep(4)
    # Uber：是試刷 → 不記
    home_open("刷卡", timeout=6)
    d.tap(d.wait(lambda n: n.text == "是試刷", 8, "是試刷"))
    d.wait_text("UBER $1 是試刷", timeout=8)
    d.tap_text("不記", exact=True)
    d.time.sleep(0.6)
    ns = d.nodes()
    d.check("提示「已拿掉 … （試刷，不記）」", any("試刷，不記" in n.text for n in ns), pend_texts(ns))
    d.time.sleep(4)
    ns = d.shot("兩筆都處理好")
    d.check("待確認沒有了", no_remind(ns, "刷卡"), pend_texts(ns))
    open_account("測試信用卡")
    d.time.sleep(1)
    ns = d.shot("信用卡還沒請款")
    d.check("信用卡頁：1 筆試刷／預先授權還沒請款（預估 $1）", d.has(ns, "1 筆試刷／預先授權還沒請款（預估 $1）", True), pend_texts(ns))
    # 真正的金額來了：同一家店，問要不要改成實際金額
    bank_post("t3", f"您的信用卡末四碼1234於{day} 08:15在台灣中油消費NT$1,280")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=8)
    d.time.sleep(1)
    ns = d.shot("請款")
    d.check("待確認：台灣中油標「請款」、寫預估是 $1、按鈕「改成 $1,280」",
            d.has(ns, "請款", True) and any("記的預估是 $1" in n.text for n in ns) and d.first(ns, "改成 $1,280 台灣中油", True) is not None, pend_texts(ns))
    b = d.first(ns, "改成 $1,280 台灣中油", True)
    if b:
        d.tap(b)
        d.time.sleep(1.5)
    ns = d.shot("改好了")
    d.check("改好了：待確認沒有了、明細台灣中油 -$1,280", no_remind(ns, "刷卡") and d.has(ns, "-$1,280", True), pend_texts(ns))
    f.me_page("刷卡通知")
    d.time.sleep(1)
    for _ in range(4):
        if d.has(d.nodes(), "試刷，不記", True):
            break
        d.scroll_down(1)
    ns = d.shot("收到的通知")
    d.check("收到的通知：UBER 那則標「試刷，不記」", d.has(ns, "試刷，不記", True), pend_texts(ns))


@case(D, "刷卡通知沒寫商店（只有玉山一則）：收到的通知標灰色「通知沒寫商店」；按記先問店家，可以點用過的店家，記好明細有店家", visual=True)
def t_card_no_shop():
    s = S.Seed(f.today())
    t = s.expense(-2, 300, S.C_FOOD, acc=S.CARD, note="lunch")
    t["shop"] = "全聯"
    d.fresh(card_noti_seed(s))
    card_noti_on()
    bank_post("n1", "信用卡消費450元通知", title="玉山銀行")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=8)
    d.time.sleep(1)
    ns = d.shot("沒寫商店的待確認")
    d.check("待確認寫「（通知沒寫商店）」$450", d.has(ns, "（通知沒寫商店）", True) and d.has(ns, "$450", True), pend_texts(ns))
    b = d.first(ns, "記 $450", True)
    d.check("有「記」", b is not None, pend_texts(ns))
    if not b:
        return
    d.tap(b)
    try:
        d.wait_text("選擇分類", timeout=4)
        d.tap_text("餐飲", exact=True)
        d.time.sleep(1)
    except TimeoutError:
        pass
    d.wait(lambda n: n.text.endswith("的通知沒寫商店"), 8, "問店家的視窗")
    ns = d.shot("按記先問店家")
    d.check("視窗：通知沒寫商店、店家（選填）、用過的店家有全聯、記／略過",
            d.has(ns, "店家（選填，例如 全聯）", True) and d.has(ns, "全聯", True) and d.has(ns, "略過", True) and d.has(ns, "記", True), pend_texts(ns))
    # 視窗後面的明細也有「全聯」「記」：只找視窗裡的（「用過的店家」到「略過」之間、跟「略過」同一排）
    lab = d.first(ns, "用過的店家", True)
    sk = d.first(ns, "略過", True)
    chip = next((n for n in ns if n.text == "全聯" and lab and sk and lab.cy < n.cy < sk.cy), None)
    d.check("用過的店家有「全聯」", chip is not None, pend_texts(ns))
    if not chip:
        return
    d.tap(chip)
    d.time.sleep(0.5)
    ok = next((n for n in d.nodes() if n.text == "記" and abs(n.cy - sk.cy) < 80), None)
    d.tap(ok)
    d.time.sleep(1.5)
    ns = d.shot("記好了")
    d.check("記好了：待確認沒有了、明細有店家全聯的 $450", no_remind(ns, "刷卡") and d.has(ns, "-$450", True) and len(d.find(ns, "全聯", False)) >= 2, pend_texts(ns))
    f.me_page("刷卡通知")
    d.time.sleep(1)
    ns = d.shot("收到的通知")
    d.check("收到的通知標「已記」（記好了就不寫沒寫商店）", d.has(ns, "已記", True) and not d.has(ns, "少了商店", True), pend_texts(ns))


@case(D, "是試刷：沒填實際金額按下一步，金額欄亮紅框「要填實際金額」；用小算盤填 1,280，按「下一步：確認店家、分類」打開記一筆（金額 1,280、店家列出用過的、分類能改），按完成記成實際金額（不是預估）", visual=True)
def t_card_test_charge_fill():
    # 使用者 12/8：試刷填了金額直接記，不會建議店家、不能選分類 → 選乙（草圖 ci-out/test_charge_shop.png）打開記一筆
    s = S.Seed(f.today())
    s.expense(-3, 900, S.C_TRAFFIC, acc=S.CARD, note="台灣中油")
    s.expense(-5, 1100, S.C_TRAFFIC, acc=S.CARD)["shop"] = "Shell"
    d.fresh(card_noti_seed(s))
    card_noti_on()
    day = today_slash()
    bank_post("t1", f"您的信用卡末四碼1234於{day} 08:12在台灣中油消費NT$1")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=8)
    d.tap(d.wait(lambda n: n.text == "是試刷", 8, "是試刷"))
    d.wait_text("台灣中油 $1 是試刷", timeout=8)
    d.time.sleep(0.5)
    d.tap(d.wait(lambda n: n.desc == "下一步：確認店家、分類", 6, "下一步"))
    d.time.sleep(0.8)
    ns = d.shot("沒填金額按下一步")
    d.check("金額欄下面寫「要填實際金額」、視窗還開著", d.has(ns, "要填實際金額", True) and d.has(ns, "台灣中油 $1 是試刷", True), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "金額欄位：台灣中油 實際金額", 6, "實際金額欄"))
    d.time.sleep(0.8)
    f.keypad("1280")
    c = [n for n in d.nodes() if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.time.sleep(0.8)
    ns = d.shot("填好 1,280")
    d.check("按鈕寫「下一步：確認店家、分類 ›」、紅字不見", d.has(ns, "下一步：確認店家、分類 ›", True) and not d.has(ns, "要填實際金額", True), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "下一步：確認店家、分類", 6, "下一步"))
    d.wait_text("備註（選填）", timeout=10)
    d.time.sleep(0.8)
    ns = d.shot("打開記一筆")
    d.check("記一筆的金額是 $1,280（不是 $1）", d.has(ns, "$1,280") and not d.has(ns, "台灣中油 $1 是試刷", True), pend_texts(ns))
    shop = d.first(ns, "店家", True) or next((e for e in d.edits() if e.text == "台灣中油"), None)
    if shop is not None:
        d.tap(shop)
        d.time.sleep(0.8)
    ns = d.shot("點店家格")
    d.check("點店家格列出用過的店家 Shell（銀行寫的台灣中油不會把它篩掉）", d.has(ns, "用過的店家", True) and d.has(ns, "Shell", True), pend_texts(ns))
    d.hide_ime()
    done = sorted(d.find(d.nodes(), "完成", True), key=lambda n: n.cy)
    if done and done[0].cy < 900:
        d.tap(done[0])
        d.time.sleep(0.5)
    ns = d.nodes()
    d.check("記一筆畫面有分類可以選（交通）", d.has(ns, "交通", True), pend_texts(ns))
    f.save_edit()
    d.time.sleep(1)
    f.tab("明細")
    d.time.sleep(1)
    ns = d.shot("記好了")
    d.check("待確認沒有了、明細 -$1,280、沒有試刷提醒", no_remind(ns, "刷卡") and d.has(ns, "-$1,280", True) and remind_chip(ns, "試刷") is None, pend_texts(ns))
    open_account("測試信用卡")
    d.time.sleep(1)
    ns = d.shot("信用卡頁")
    d.check("信用卡頁沒有「還沒請款」那行（不是預估）", not any("還沒請款" in n.text for n in ns), pend_texts(ns))


@case(D, "試刷記成預估 $1：隔天起首頁多一顆「試刷」膠囊（今天記的還沒有）；定時檢查發一次吉祥物通知，點了回首頁展開，再檢查不會再發；填金額改成實際金額、可以復原；刪掉", visual=True)
def t_est_due():
    s = S.Seed(f.today())
    for off, shop in ((-1, "台灣中油"), (-2, "全國加油站"), (0, "今天的試刷")):
        t = s.expense(off, 1, S.C_TRAFFIC, acc=S.CARD)
        t["est"] = True
        t["shop"] = shop
    d.fresh(s.json())
    d.sh(f"pm grant {d.PKG} android.permission.POST_NOTIFICATIONS")
    d.sh("service call notification 1")
    to_main()
    f.tab("明細")
    d.time.sleep(1.5)
    ns = d.shot("首頁")
    chip = remind_chip(ns, "試刷")
    d.check("吉祥物下面有「試刷 2」膠囊（今天記的不算）", chip is not None and chip.desc == "提醒：試刷 2",
            [n.desc for n in ns if n.desc.startswith("提醒")])
    # 模擬到了提醒時間（每天定時做的檢查）
    d.sh(f"am broadcast -n {d.PKG}/tw.moneybook.app.notify.SubBootReceiver -a tw.moneybook.app.SUB_CHECK")
    d.time.sleep(2)
    d.sh("cmd statusbar expand-notifications")
    d.time.sleep(2)
    ns = d.shot("通知欄")
    nt = d.first(ns, "小鹿：有 2 筆預估的刷卡還沒填實際金額", True)
    d.check("吉祥物通知：小鹿：有 2 筆預估的刷卡還沒填實際金額", nt is not None, [n.text for n in ns if n.text][:25])
    if nt:
        d.tap(nt)
        d.time.sleep(2.5)
    else:
        d.sh("cmd statusbar collapse")
        d.time.sleep(1)
    ns = d.shot("點通知回首頁")
    # 今天記的那筆在下面的明細看得到，只看提醒卡（預算、本月支出上面）
    lim = min([n.cy for n in ns if n.text in ("設定每月預算", "本月支出")] + [10 ** 6])
    d.check("回到首頁、展開「2 筆試刷還沒填實際金額」，今天記的不在裡面",
            d.has(ns, "2 筆試刷還沒填實際金額", True) and d.has(ns, "台灣中油", True) and d.has(ns, "全國加油站", True)
            and not any(n.text == "今天的試刷" and n.cy < lim for n in ns), pend_texts(ns))
    # 再檢查一次：通知過的不再發
    d.sh("service call notification 1")
    d.sh(f"am broadcast -n {d.PKG}/tw.moneybook.app.notify.SubBootReceiver -a tw.moneybook.app.SUB_CHECK")
    d.time.sleep(2)
    d.sh("cmd statusbar expand-notifications")
    d.time.sleep(2)
    ns = d.shot("再檢查一次")
    d.check("同樣的兩筆不再發通知", not any("還沒填實際金額" in n.text for n in ns), [n.text for n in ns if n.text][:25])
    d.sh("cmd statusbar collapse")
    d.time.sleep(1)
    to_main()
    f.tab("明細")
    home_open("試刷", timeout=8)
    # 填金額：台灣中油 1,280
    d.tap(d.wait(lambda n: n.desc == "填金額 台灣中油", 8, "填金額 台灣中油"))
    d.time.sleep(0.8)
    f.keypad("1280")
    c = [n for n in d.nodes() if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.time.sleep(0.6)
    ns = d.shot("填好金額")
    d.check("提示「已改成 $1,280（原本預估 $1）」、剩 1 筆",
            d.has(ns, "已改成 $1,280（原本預估 $1）", True) and d.has(ns, "1 筆試刷還沒填實際金額", True), pend_texts(ns))
    und = d.first(ns, "復原", True)
    if und:
        d.tap(und)
        d.time.sleep(1)
    ns = d.shot("復原")
    d.check("復原：又是 2 筆", d.has(ns, "2 筆試刷還沒填實際金額", True), pend_texts(ns))
    d.tap(d.wait(lambda n: n.desc == "填金額 台灣中油", 8, "填金額 台灣中油"))
    d.time.sleep(0.8)
    f.keypad("1280")
    c = [n for n in d.nodes() if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.time.sleep(4.5)
    # 刪掉全國加油站
    d.tap_text("刪掉", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("刪掉")
    d.check("提示「已刪除」、試刷提醒都沒有了", any(n.text.startswith("已刪除") for n in ns) and no_remind(ns, "試刷"), pend_texts(ns))
    d.time.sleep(4)
    ns = d.shot("首頁")
    d.check("明細有 -$1,280、膠囊還是沒有「試刷」", d.has(ns, "-$1,280", True) and remind_chip(ns, "試刷") is None, pend_texts(ns))


def w_find(pred, what, tries=8, up=False):
    """排版頁（可以捲）：往下（或往上）捲直到找到"""
    for _ in range(tries):
        ns = d.nodes()
        n = next((x for x in ns if pred(x)), None)
        if n is not None:
            return n
        if up:
            d.scroll_up(1)
        else:
            d.scroll_down(1)
        d.time.sleep(0.4)
    raise TimeoutError(f"找不到{what}")


def block_menu(title, tries=8):
    """排版頁上那個區塊的 •••（同一列、在名字右邊；預覽裡同名的字旁邊沒有 •••）"""
    for _ in range(tries):
        ns = d.nodes()
        for t in [n for n in ns if n.text.startswith(title)]:
            ms = [n for n in ns if n.desc == "區塊選單" and abs(n.cy - t.cy) < 70 and n.cx > t.cx]
            if ms:
                return min(ms, key=lambda n: n.cx - t.cx)
        d.scroll_down(1)
        d.time.sleep(0.4)
    return None


def widget_seed():
    s = S.Seed(f.today(), budget=20000)
    s.template("Breakfast", 60, S.C_BREAKFAST)
    s.template("Lunch", 120, S.C_LUNCH)
    s.template("Metro", 30, S.C_METRO)
    s.template("Dinner", 200, S.C_DINNER)
    s.expense(0, 300, S.C_LUNCH)
    return s


@case(D, "自組小工具排版頁：我的 → 桌面小工具 → 新增一份，照範例排好、上面即時預覽；切 2×2 寫放不下哪些、區塊標「放不下」；加區塊、••• 改記一筆打開收入、挑常用記帳", visual=True)
def t_widget_layout_edit():
    d.fresh(widget_seed().json())
    f.me_page("桌面小工具")
    ns = d.shot("桌面小工具頁")
    d.check("有「＋ 新增一份排版」、原本的五種", d.has(ns, "＋ 新增一份排版", True) and d.has(ns, "原本的五種", True), [n.text for n in ns if n.text][:20])
    d.tap_text("＋ 新增一份排版", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("新增的排版")
    d.check("排版頁：名字每天看、上面有預覽，預覽裡有本月支出、剩餘預算、常用記帳的 Breakfast",
            d.has(ns, "名字：每天看", True) and any(n.desc == "小工具預覽" for n in ns) and d.has(ns, "本月支出", True)
            and d.has(ns, "剩餘預算", True) and d.has(ns, "Breakfast", True), [n.text for n in ns if n.text][:40])
    d.tap_text("2×2", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("2×2")
    d.check("2×2：寫「放不下：…」", any(n.text.startswith("放不下：") for n in ns), [n.text for n in ns if n.text][:40])
    d.tap_text("5×5", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("5×5")
    # 高幾格就是幾排（12/5）：範例 6 排，5×5 只畫前 5 排
    d.check("5×5：只畫前 5 排，寫「放不下：每天還能花」", any(n.text.startswith("放不下：每天還能花（") for n in ns), [n.text for n in ns if n.text][:40])
    d.tap_text("2×2", exact=True)
    d.time.sleep(0.8)
    tag = w_find(lambda n: n.text == "放不下", "區塊上的「放不下」")
    d.check("下面的區塊標「放不下」", tag is not None)
    # 加「近 7 天支出」
    row = w_find(lambda n: n.text == "近 7 天支出", "可以加的近 7 天支出")
    ns = d.nodes()
    plus = [n for n in ns if n.text == "＋ 加" and abs(n.cy - row.cy) < 60]
    d.check("可以加的區塊有「近 7 天支出」和「＋ 加」", bool(plus), [n.text for n in ns if n.text][:40])
    if plus:
        d.tap(plus[0])
        d.time.sleep(1)
    w_find(lambda n: n.text == "5×5", "5×5", up=True)
    d.tap_text("5×5", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("加了近 7 天")
    # 加在最下面：5×5 也放不下第 7 排，寫在「放不下：近 7 天支出」
    d.check("加到最下面：預覽下面寫「放不下：近 7 天支出」", any(n.text.startswith("放不下：") and "近 7 天支出" in n.text for n in ns),
            [n.text for n in ns if n.text][:40])
    # ＋ 記一筆 → 打開：收入
    m = block_menu("＋ 記一筆")
    d.check("「＋ 記一筆」有 •••", m is not None)
    if m:
        d.tap(m)
        d.time.sleep(0.8)
        d.tap_text("打開：收入", exact=True)
        d.time.sleep(1)
    w_find(lambda n: n.desc == "小工具預覽", "預覽", up=True)
    ns = d.shot("記一筆改收入")
    d.check("預覽的按鈕變成「＋ 記收入」、排版清單那塊還是叫「＋ 記一筆」", d.has(ns, "＋ 記收入", True), [n.text for n in ns if n.text][:40])
    # 常用記帳：多勾 Dinner
    m = block_menu("常用記帳")
    d.check("「常用記帳」有 •••", m is not None)
    if m:
        d.tap(m)
        d.time.sleep(0.8)
        d.tap_text("挑常用記帳…", exact=True)
        d.wait_text("小工具上放哪幾個常用記帳", timeout=8)
        d.tap_text("Dinner", exact=True)
        d.time.sleep(0.4)
        ns = d.shot("挑常用記帳")
        d.check("勾的順序：Dinner 是第 4 個", d.has(ns, "4", True), [n.text for n in ns if n.text][:30])
        d.tap_text("好", exact=True)
        d.time.sleep(1)
    n = w_find(lambda n: n.text.startswith("常用記帳："), "常用記帳那塊")
    d.check("那塊寫「常用記帳：Breakfast、Lunch、Metro、Dinner」", n.text == "常用記帳：Breakfast、Lunch、Metro、Dinner", n.text)
    # 外觀：字大、深色
    w_find(lambda n: n.text == "字的大小", "外觀")
    d.tap_text("大", exact=True)
    d.tap_text("深色", exact=True)
    d.time.sleep(0.8)
    w_find(lambda n: n.desc == "小工具預覽", "預覽", up=True, tries=12)
    d.shot("字大、深色")
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("排版清單")
    d.check("清單：每天看、桌面上沒有", d.has(ns, "每天看", True) and any("桌面上沒有" in n.text for n in ns), [n.text for n in ns if n.text][:20])
    # 左滑刪除、復原
    f.swipe_row_left(d.first(ns, "每天看", True))
    d.time.sleep(1.2)
    if not any(n.text.startswith("已刪除排版") for n in d.nodes()):
        d.tap_text("刪除", exact=True)
        d.time.sleep(0.6)
    ns = d.shot("刪掉")
    d.check("提示「已刪除排版「每天看」」", any(n.text.startswith("已刪除排版") for n in ns), [n.text for n in ns if n.text][:20])
    und = d.first(ns, "復原", True)
    if und:
        d.tap(und)
        d.time.sleep(1)
    ns = d.shot("復原")
    d.check("復原：每天看又回來", d.has(ns, "每天看", True), [n.text for n in ns if n.text][:20])


@case(D, "自組小工具高幾格就是幾排：排版頁左邊標第幾排、寫「共 N 排」；••• 沒有靠左／靠右，拖到旁邊那塊上面就對調；預覽拉高時每排一起變高", visual=True)
def t_widget_rows():
    # 使用者 12/5（草圖 ci-out/widget_rows2.png）
    d.fresh(widget_seed().json())
    f.me_page("桌面小工具")
    d.tap_text("＋ 新增一份排版", exact=True)
    d.time.sleep(1.2)
    lab = w_find(lambda n: n.desc == "第 1 排", "第 1 排")
    d.check("排版左邊標第幾排（第 1 排）", lab is not None)
    tot = w_find(lambda n: n.text.startswith("共 6 排"), "共 6 排")
    ns = d.shot("排版頁：第幾排、共 6 排")
    d.check("寫「共 6 排・桌面上拉到 6 格高才會全部看到」", tot is not None and tot.text == "共 6 排・桌面上拉到 6 格高才會全部看到", tot.text if tot else None)
    d.check("每一排都標了（第 6 排）", any(n.desc == "第 6 排" for n in ns), [n.desc for n in ns if n.desc.startswith("第 ")])
    # ••• 只剩整排／半排、拿掉
    m = block_menu("本月支出")
    d.check("「本月支出」有 •••", m is not None)
    if m:
        d.tap(m)
        d.time.sleep(0.8)
        ns = d.shot("本月支出的 •••")
        d.check("••• 有整排、半排、拿掉，沒有靠左／靠右",
                d.has(ns, "整排", True) and d.has(ns, "半排", True) and d.has(ns, "拿掉", True) and not d.has(ns, "靠左", True) and not d.has(ns, "靠右", True),
                [n.text for n in ns if n.text][-10:])
        d.back()
        d.time.sleep(0.6)
    # 拖「剩餘預算」到「本月支出」上面：對調
    ns = d.nodes()
    spend = max([n for n in ns if n.text == "本月支出"], key=lambda n: n.cy)
    left = max([n for n in ns if n.text == "剩餘預算"], key=lambda n: n.cy)
    d.check("一開始：本月支出在左、剩餘預算在右", spend.cx < left.cx, (spend.cx, left.cx))
    d.drag_long(left.cx, left.cy, spend.cx, spend.cy)
    d.time.sleep(1)
    ns = d.shot("拖過去對調")
    spend = max([n for n in ns if n.text == "本月支出"], key=lambda n: n.cy)
    left = max([n for n in ns if n.text == "剩餘預算"], key=lambda n: n.cy)
    d.check("對調了：剩餘預算在左、本月支出在右，還是同一排", left.cx < spend.cx and abs(left.cy - spend.cy) < 30, (left.cx, spend.cx, left.cy, spend.cy))
    # 預覽：2×2 只畫前 2 排；5×5 畫 5 排，第 6 排放不下
    w_find(lambda n: n.text == "2×2", "2×2", up=True)
    d.tap_text("2×2", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("2×2 只畫前 2 排")
    # 預覽變高後「放不下：…」那行可能捲到上面：看區塊的「放不下」標籤（第 3～6 排：常用記帳、報銷｜記一筆、收入、每天還能花＝5 塊）
    tags = [n for n in ns if n.text == "放不下"]
    bar = [n for n in ns if n.text == "預算進度條"]
    d.check("2×2：放不下常用記帳以後的（5 塊標放不下，進度條以上沒有）",
            len(tags) == 5 and bar and all(t.cy > bar[0].cy + 60 for t in tags), [(t.text, t.cy) for t in tags] + [(n.text, n.cy) for n in bar])


@case(D, "分期：$1,050 分 24 期，視窗寫「第 1 期 $61、之後每期 $43」（尾數併入第 1 期），存好的提示一樣，第 1 期記 $61", visual=True)
def t_inst_split_text():
    # 使用者 12/8：寫「每期約 $43」，記出來第 1 期卻是 $61
    d.fresh(f.base_seed())
    f.open_add()
    d.tap_text("午餐", exact=True)
    f.keypad("1050")
    f.chip_scroll("分期", "標籤")
    d.wait_text("分期付款", timeout=8)
    d.tap_text("24 期", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("分 24 期")
    d.check("視窗寫「第 1 期 $61、之後每期 $43」、沒有「每期約」",
            d.has(ns, "第 1 期 $61、之後每期 $43", True) and not any("每期約" in n.text for n in ns), [n.text for n in ns if "期" in n.text])
    d.tap_text("好", exact=True)
    d.time.sleep(0.5)
    ns = d.nodes()
    c = [n for n in ns if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    wait_toast("已建立 24 期分期，第 1 期 $61、之後每期 $43", "提示「已建立 24 期分期，第 1 期 $61、之後每期 $43」")
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(4)
    ns = d.shot("記好了")
    d.check("今天那筆是 -$61（第 1 期）", d.has(ns, "-$61", True), [n.text for n in ns if n.text.startswith("-$")])


@case(D, "分期已經繳了 5 期：$14,808 分 12 期，只記第 6～12 期（7 筆、每期 $1,234），已繳期數不能大於等於期數", visual=True)
def t_inst_paid():
    # 使用者 12/8：已經繳了幾期的分期要能加進來（草圖 ci-out/loan_inst.png ①）
    d.fresh(f.base_seed())
    f.open_add()
    d.tap_text("午餐", exact=True)
    f.keypad("14808")
    f.chip_scroll("分期", "標籤")
    d.wait_text("分期付款", timeout=8)
    d.tap_text("12 期", exact=True)
    d.time.sleep(0.5)
    # 對話框裡輸入框的標籤不一定在畫面結構裡：「已經繳了幾期」是最下面那個輸入框
    d.tap(max([n for n in d.nodes() if n.cls.endswith("EditText")], key=lambda n: n.cy))
    d.time.sleep(0.5)
    d.type_text("12")
    d.tap_text("好", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("已繳 12 期")
    d.check("已繳 12 期（等於期數）按好：寫「已經繳的期數要比期數少」、視窗還在",
            d.has(ns, "已經繳的期數要比期數少") and d.has(ns, "分期付款", True), [n.text for n in ns if "期" in n.text])
    d.sh("input keyevent 67"); d.sh("input keyevent 67")
    d.type_text("5")
    d.time.sleep(0.6)
    ns = d.shot("已繳 5 期")
    d.check("寫「只記第 6～12 期，共 7 筆」「每期 $1,234，還要繳 $8,638」",
            d.has(ns, "只記第 6～12 期，共 7 筆", True) and d.has(ns, "每期 $1,234，還要繳 $8,638", True), [n.text for n in ns if "期" in n.text])
    d.tap_text("好", exact=True)
    d.time.sleep(0.6)
    ns = d.nodes()
    d.check("按鈕寫「分 12 期・已繳 5」", d.has(ns, "分 12 期・已繳 5"), [n.text for n in ns if "期" in n.text])
    c = [n for n in ns if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    wait_toast("已建立 7 期分期（已繳 5 期），第 6～12 期，每期 $1,234", "提示「已建立 7 期分期（已繳 5 期），第 6～12 期，每期 $1,234」")
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(4)
    ns = d.shot("記好了")
    d.check("今天那筆是 -$1,234、寫「分期 6/12」", d.has(ns, "-$1,234", True) and d.has(ns, "分期 6/12"),
            [n.text for n in ns if n.text.startswith("-$") or "分期" in n.text])


@case(D, "貸款每月還款：信貸帳戶頁設定（$10,000、24 期已繳 3 期、今天扣、年利率 3.6%），首頁提醒第 4/24 期本金 $9,400＋利息 $600，按記記成轉帳＋利息", visual=True)
def t_loan_plan():
    # 使用者 12/8：信貸要能設定每月還款（草圖 ci-out/loan_inst.png ②～④）；信貸欠 200,000 × 3.6% ÷ 12 ＝ 利息 600
    s = empty_seed(loan=True)
    d.fresh(s.json())
    open_account("信貸")
    d.wait_text("設定每月還款", timeout=10)
    ns = d.shot("信貸帳戶頁")
    d.check("貸款帳戶頁有「每月還款」卡片和「設定每月還款」按鈕", d.has(ns, "每月還款", True) and d.has(ns, "設定每月還款", True))
    d.tap_text("設定每月還款", exact=True)
    d.wait_text("下一期哪天扣（之後每個月同一天）", timeout=10)
    ns = d.nodes()
    d.check("扣款帳戶預設測試銀行", d.has(ns, "測試銀行"), [n.text for n in ns if n.text][:20])
    scroll_to("儲存")   # 12/12 起多了「利息怎麼算」，儲存在更下面
    d.tap_text("儲存", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("沒填就儲存")
    d.check("沒填金額就儲存：提示「請輸入每期還多少」", d.has(ns, "請輸入每期還多少", True))
    d.fill(d.wait(lambda n: d.is_amount(n), 8, "每期還多少"), "10000")
    d.time.sleep(0.5)
    d.scroll_up(4)   # 每期還多少在年利率下面（12/9 起），填完捲回最上面
    d.time.sleep(0.4)
    d.tap_text("總共幾期", exact=True); d.time.sleep(0.4); d.type_text("24")
    d.tap_text("已經繳了幾期", exact=True); d.time.sleep(0.4); d.type_text("3")
    d.back()
    d.time.sleep(0.5)
    d.tap_text("選擇日期", exact=True)
    d.wait_text("下一期哪天扣", timeout=8)
    d.tap_text("確定", exact=True)
    d.time.sleep(0.5)
    d.fill(d.wait(lambda n: n.desc == "年利率", 8, "年利率"), "3.6")
    d.back()
    d.time.sleep(0.8)
    scroll_to("每個月一樣")   # 12/12 起新設定預設照實際天數算利息，這個用例照每個月一樣（÷ 12）算
    d.tap_text("每個月一樣", exact=True)
    d.time.sleep(0.6)
    scroll_to("還剩 21 期，預計")
    ns = d.shot("試算")
    d.check("試算：下一期今天（第 4/24 期）本金 $9,400＋利息 $600、還剩 21 期",
            d.has(ns, "下一期 今天（第 4/24 期）：本金 $9,400＋利息 $600", True) and d.has(ns, "還剩 21 期，預計"), [n.text for n in ns if "期" in n.text])
    scroll_to("儲存")   # 12/9 起多了算好的金額說明、每期明細，儲存在更下面
    d.time.sleep(0.5)
    d.tap_text("儲存", exact=True)
    wait_toast("已設定每月還款", "提示「已設定每月還款」")
    d.wait_text("改設定 ›", timeout=10)
    ns = d.shot("設定好了")
    d.check("帳戶頁寫「已繳 3 期，還剩 21 期」", d.has(ns, "已繳 3 期，還剩 21 期", True), [n.text for n in ns if "期" in n.text])
    to_main()
    f.tab("明細")
    d.time.sleep(1.5)
    home_open("扣款")
    ns = d.shot("首頁提醒")
    d.check("首頁提醒：信貸還款、今天・測試銀行・第 4/24 期、本金 $9,400＋利息 $600",
            d.has(ns, "信貸還款", True) and d.has(ns, "今天・測試銀行・第 4/24 期", True) and d.has(ns, "本金 $9,400＋利息 $600", True),
            [n.text for n in ns if n.text][:20])
    d.tap(d.wait(lambda n: n.desc == "記 信貸還款", 8, "記"))
    wait_toast("已記 信貸還款 第 4/24 期：還本金 $9,400＋利息 $600", "提示「已記 信貸還款 第 4/24 期：還本金 $9,400＋利息 $600」")
    exp, inc = home_values()
    d.check("只有利息算支出：本月支出 $600", exp == "$600", (exp, inc))
    open_account("信貸")
    d.time.sleep(1)
    ns = d.shot("信貸還了一期")
    d.check("信貸欠款變成 -$190,600（還了本金 9,400）、還剩 20 期", d.has(ns, "-$190,600", True) and d.has(ns, "已繳 4 期，還剩 20 期", True),
            [n.text for n in ns if "$" in n.text or "期" in n.text][:12])


@case(D, "貸款還款方式：本息平均攤還 App 算好每期金額、每期明細按了才展開；本金平均攤還每期本金一樣", visual=True)
def t_loan_method():
    # 使用者 12/9：本金和利息每期都一樣，要能選本息／本金平均攤還（草圖 ci-out/loan_method.png、loan_expand.png）
    # 信貸欠 200,000、3.6%、總共 36 期已繳 12 期：本息每期 8,649（第 13 期本金 8,049＋利息 600、第 14 期 8,073＋576、總利息 7,585）
    # 本金平均攤還：每期本金 8,333（第 13 期利息 600、第 14 期 575、總利息 7,500）
    s = empty_seed(loan=True)
    d.fresh(s.json())
    open_account("信貸")
    d.wait_text("設定每月還款", timeout=10)
    d.tap_text("設定每月還款", exact=True)
    d.wait_text("還款方式", timeout=10)
    ns = d.shot("設定頁")
    d.check("有「還款方式」，預設本息平均攤還", d.has(ns, "本息平均攤還", True) and d.has(ns, "本金平均攤還", True) and d.has(ns, "每期金額一樣，前面利息多、後面本金多（信貸大多是這種）", True))
    d.tap_text("總共幾期", exact=True); d.time.sleep(0.4); d.type_text("36")
    d.tap_text("已經繳了幾期", exact=True); d.time.sleep(0.4); d.type_text("12")
    d.back()
    d.time.sleep(0.5)
    d.tap_text("選擇日期", exact=True)
    d.wait_text("下一期哪天扣", timeout=8)
    d.tap_text("確定", exact=True)
    d.time.sleep(0.5)
    d.fill(d.wait(lambda n: n.desc == "年利率", 8, "年利率"), "3.6")
    d.back()
    d.time.sleep(0.8)
    scroll_to("每個月一樣")   # 12/12 起新設定預設照實際天數，這個用例照每個月一樣（÷ 12）算
    d.tap_text("每個月一樣", exact=True)
    d.time.sleep(0.6)
    scroll_to("之後總共還要付利息")
    d.time.sleep(0.6)
    ns = d.shot("自動算每期金額")
    d.check("每期還多少自動填 $8,649，下面寫怎麼算的",
            d.has(ns, "照還欠的 $200,000、年利率、還剩 24 期算是 $8,649，跟帳單不一樣可以改", True) and d.has(ns, "8,649"),
            [n.text for n in ns if n.text][:30])
    d.check("試算：第 13/36 期本金 $8,049＋利息 $600、之後總共還要付利息 $7,585",
            d.has(ns, "下一期 今天（第 13/36 期）：本金 $8,049＋利息 $600", True) and d.has(ns, "之後總共還要付利息 $7,585", True),
            [n.text for n in ns if "期" in n.text or "利息" in n.text])
    d.check("每期明細一開始收起來", not d.has(ns, "期數", True))
    scroll_to("到了還款日首頁會提醒")   # 12/17 起多了「利息算不算預算」，每期明細更下面，先捲到看得到整列再按
    d.time.sleep(0.4)
    d.tap(d.wait(lambda n: n.desc == "每期明細", 8, "每期明細"))
    d.time.sleep(0.8)
    scroll_to("576")   # 12/12 起明細多了年份行，第 14 期在更下面
    d.time.sleep(0.4)
    ns = d.shot("展開每期明細")
    d.check("展開後列出每一期：第 14 期本金 8,073、利息 576、合計 8,649",
            d.has(ns, "期數", True) and d.has(ns, "8,073", True) and d.has(ns, "576", True) and d.has(ns, "191,951", True),
            [n.text for n in ns if n.text][:40])
    if not any(n.desc == "每期明細" for n in d.nodes()):
        d.scroll_up(1)
        d.time.sleep(0.5)
    d.tap(d.wait(lambda n: n.desc == "每期明細", 8, "每期明細"))
    d.time.sleep(0.8)
    ns = d.nodes()
    d.check("再按一次「每期明細」收起來", not d.has(ns, "期數", True))
    d.scroll_up(3)
    d.time.sleep(0.5)
    d.tap_text("本金平均攤還", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("本金平均攤還")
    d.check("本金平均攤還：說明換成每期本金一樣、沒有「每期還多少」",
            d.has(ns, "每期本金一樣，利息越來越少，每期要繳的也越來越少", True) and not d.has(ns, "每期還多少（本金＋利息）", True))
    scroll_to("之後總共還要付利息")
    d.time.sleep(0.6)
    ns = d.nodes()
    d.check("本金平均攤還試算：本金 $8,333＋利息 $600、總利息 $7,500",
            d.has(ns, "下一期 今天（第 13/36 期）：本金 $8,333＋利息 $600", True) and d.has(ns, "之後總共還要付利息 $7,500", True),
            [n.text for n in ns if "期" in n.text or "利息" in n.text])
    scroll_to("儲存")
    d.tap_text("儲存", exact=True)
    wait_toast("已設定每月還款", "提示「已設定每月還款」")
    d.wait_text("改設定 ›", timeout=10)
    ns = d.shot("帳戶頁")
    d.check("帳戶頁寫還款方式「（本金平均攤還）」、每期明細收起來",
            any("扣（本金平均攤還）" in n.text for n in ns) and d.has(ns, "每期明細", True) and not d.has(ns, "期數", True),
            [n.text for n in ns if n.text][:20])
    d.tap(d.wait(lambda n: n.desc == "每期明細", 8, "每期明細"))
    d.time.sleep(0.8)
    ns = d.shot("帳戶頁展開明細")
    d.check("帳戶頁展開明細：第 14 期本金 8,333、利息 575",
            d.has(ns, "期數", True) and d.has(ns, "8,333", True) and d.has(ns, "575", True), [n.text for n in ns if n.text][:40])
    to_main()
    f.tab("明細")
    d.time.sleep(1.5)
    home_open("扣款")
    ns = d.shot("首頁提醒")
    d.check("首頁提醒：這一期 $8,933（本金 $8,333＋利息 $600）",
            d.has(ns, "$8,933", True) and d.has(ns, "本金 $8,333＋利息 $600", True), [n.text for n in ns if n.text][:20])


@case(D, "刷卡通知頁：點收到的一則通知（教它讀）再返回，清單停在原本捲到的地方、分頁也還是原本選的", visual=True)
def t_noti_back_keeps_scroll():
    # 使用者 12/8：在刷卡通知的頁面點進一則通知，按返回會跳到畫面最上方
    import time as _t
    s = S.Seed(f.today())
    d.fresh(card_noti_seed(s))
    now = int(_t.time() * 1000)
    day = today_slash()
    items = [dict(id=now - i * 60_000, pkg=SHELL_PKG, label="X 銀行", title="X 銀行",
                  text=f"末四碼1234於{day} 10:{i:02d}在測試店{i:02d}消費NT${100 + i}", time=now - i * 60_000) for i in range(1, 13)]
    items.append(dict(id=now - 30 * 60_000, pkg=SHELL_PKG, label="X 銀行", title="X 銀行", text="您已獲得 2 點", time=now - 30 * 60_000))
    put_old_notis(items)
    d.sh(f"run-as {d.PKG} touch files/card_backfill_done")   # 不要補進待確認
    card_noti_on()
    d.stop_app()
    d.launch()
    d.wait_main()
    f.me_page("刷卡通知")
    d.wait_text("正在收集刷卡通知", timeout=10)
    d.scroll_down(2)
    d.time.sleep(1)
    ns = d.nodes()
    h = max(n.y2 for n in ns) if ns else 2400
    vis = [n for n in ns if "消費NT$" in n.text and n.cy < h * 0.8]
    d.check("往下捲以後看得到收到的通知", len(vis) > 0 and not d.has(ns, "正在收集刷卡通知", True), [n.text for n in ns if n.text][:20])
    if not vis:
        return
    t = max(vis, key=lambda n: n.cy)
    d.tap(t)
    d.wait_text("教它讀這種通知", timeout=10)
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.shot("教完返回")
    d.check(f"返回後停在原本的地方：還看得到「{t.text[-14:]}」、沒有跳回最上面",
            d.has(ns, t.text, True) and not d.has(ns, "正在收集刷卡通知", True), [n.text for n in ns if n.text][:20])
    # 分頁：切到「其他」點那則點數通知再返回，還是「其他」（分頁在上面，先捲回去）
    for _ in range(3):
        if any(n.text.startswith("其他 ") for n in d.nodes()):
            break
        d.scroll_up(1)
        d.time.sleep(0.5)
    noti_tab("其他")
    d.time.sleep(1)
    d.tap(d.wait(lambda n: n.text == "您已獲得 2 點", 8, "點數通知"))
    d.wait_text("教它讀這種通知", timeout=10)
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.shot("其他分頁返回")
    d.check("返回後還在「其他」分頁：看得到點數通知、沒有刷卡紀錄",
            d.has(ns, "您已獲得 2 點", True) and not any("消費NT$" in n.text for n in ns), [n.text for n in ns if n.text][:20])


def widget_cfg(wid):
    """等同把自組小工具放到桌面（或長按 → 設定）：系統打開選排版的畫面"""
    d.sh(f"am start -n {d.PKG}/tw.moneybook.app.widget.WidgetConfigActivity --ei appWidgetId {wid}")
    d.time.sleep(2.5)


def widget_list_info(name):
    """我的 → 桌面小工具 清單上那一份排版下面那行小字"""
    ns = d.nodes()
    t = d.first(ns, name, True)
    if t is None:
        return ""
    sub = [n for n in ns if "塊・" in n.text and 0 < n.cy - t.cy < 90]
    return sub[0].text if sub else ""


@case(D, "自組小工具放到桌面：還沒有排版時直接新增一份範例、打開排版頁；有排版時問用哪一份，可以新增一份、長按 → 設定換一份；點區塊打開的地方（記收入、錢花在哪、這個月的預購）", visual=True)
def t_widget_config():
    d.fresh(widget_seed().json())
    widget_cfg(4101)
    ns = d.shot("第一次放：直接新增")
    d.check("還沒有排版：直接打開新的排版頁「每天看」", d.has(ns, "名字：每天看", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("排版清單")
    d.check("清單：每天看・桌面上有 1 個", "桌面上有 1 個" in widget_list_info("每天看"), [n.text for n in ns if n.text][:20])
    # 第二個小工具：問用哪一份
    widget_cfg(4102)
    d.wait_text("這個小工具用哪一份排版？", timeout=8)
    ns = d.shot("問用哪一份")
    d.check("有每天看、＋ 新增一份、用這份、改這份排版",
            d.has(ns, "每天看", True) and d.has(ns, "＋ 新增一份", True) and d.has(ns, "用這份", True) and d.has(ns, "改這份排版 ›", True),
            [n.text for n in ns if n.text][:20])
    d.tap_text("＋ 新增一份", exact=True)
    d.time.sleep(2.5)
    ns = d.shot("新增第二份")
    d.check("打開新的排版頁「排版 2」", d.has(ns, "名字：排版 2", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)
    d.shot("兩份")
    d.check("兩份各有 1 個小工具", "桌面上有 1 個" in widget_list_info("每天看") and "桌面上有 1 個" in widget_list_info("排版 2"),
            [widget_list_info("每天看"), widget_list_info("排版 2")])
    # 長按第一個 → 設定：預設選目前那份，改選排版 2
    widget_cfg(4101)
    d.wait_text("這個小工具用哪一份排版？", timeout=8)
    d.tap_text("排版 2", exact=True)
    d.time.sleep(0.4)
    d.shot("改選排版 2")
    d.tap_text("用這份", exact=True)
    d.time.sleep(1.5)
    # 選完回到原本的畫面（排版清單）；不在清單上才從「我的」進去
    if not d.has(d.nodes(), "自己組的排版", True):
        f.me_page("桌面小工具")
    d.time.sleep(1)
    d.shot("換了之後")
    d.check("每天看・桌面上沒有；排版 2・桌面上有 2 個", "桌面上沒有" in widget_list_info("每天看") and "桌面上有 2 個" in widget_list_info("排版 2"),
            [widget_list_info("每天看"), widget_list_info("排版 2")])
    # 點區塊打開的地方（小工具點下去送的就是這些）
    d.sh(f"am start -n {d.PKG}/tw.moneybook.app.MainActivity --es open add:INCOME")
    d.time.sleep(2.5)
    ns = d.shot("記收入")
    d.check("＋ 記收入：打開記一筆、是收入（看得到薪資分類）", d.has(ns, "薪資", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)
    d.sh(f"am start -n {d.PKG}/tw.moneybook.app.MainActivity --es open rank")
    d.time.sleep(2.5)
    ns = d.shot("錢花在哪")
    d.check("預算的區塊：首頁打開「錢花在哪」", any(n.text.endswith("月錢花在哪") for n in ns), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)
    m = f.today().strftime("%Y-%m")
    d.sh(f"am start -n {d.PKG}/tw.moneybook.app.MainActivity --es open po-month:{m}")
    d.time.sleep(2.5)
    ns = d.shot("這個月的預購")
    d.check("預購預留：打開預購清單", d.has(ns, "預購清單", True), [n.text for n in ns if n.text][:30])


@case(D, "欠款／報銷的帳沒有備註時，標題寫店家、下面小字寫分類；有備註的照舊寫備註", visual=True)
def t_debt_bill_shop():
    s = empty_seed()
    t = s.expense(0, 800, S.C_DINNER, acc=None, note="")
    t["shop"] = "MOS"
    t.update(debtItems=[dict(who="Amy", amount=800, units=0, done=False, pays=[])], debtSelf=0)
    t2 = s.expense(0, 2000, S.C_TRAFFIC, acc=None, note="ticket")
    t2["shop"] = "EVA"
    t2.update(debtItems=[dict(who="Amy", amount=2000, units=0, done=False, pays=[])], debtSelf=0)
    d.fresh(s.json())
    d.wait_text("本月支出", timeout=20)
    open_reimb_debt_home()
    f.tap_person("Amy")
    f.person_page()
    d.time.sleep(1)
    ns = d.shot("Amy 的頁面")
    mos = next((n for n in ns if n.text.startswith("MOS ")), None)
    d.check("沒有備註那筆：標題「MOS 日期」", mos is not None, [n.text for n in ns if n.text][:30])
    d.check("下面小字寫分類（晚餐）", mos is not None and any("晚餐" in n.text and 0 < n.cy - mos.cy < 90 for n in ns), [n.text for n in ns if n.text][:30])
    d.check("有備註那筆照舊寫備註「ticket」、不寫店家", any(n.text.startswith("ticket ") for n in ns) and not any(n.text.startswith("EVA ") for n in ns),
            [n.text for n in ns if n.text][:30])



NET_LINES = ["每天第一次打開 App", "快速加入持股後", "記外幣消費", "不會傳送任何記帳資料", "IP 位址"]


def net_consent_check(where):
    ns = d.shot(f"同意視窗（{where}）")
    txt = "\n".join(n.text for n in ns if n.text)
    miss = [s for s in NET_LINES if s not in txt]
    d.check(f"{where}：說明寫出所有會自動連網的時機、只送代號、Yahoo 看得到 IP", not miss, miss)
    d.check(f"{where}：不再寫「只有按…才會」「完全不連網」", "只有按" not in txt and "完全不連網" not in txt)
    d.tap_text("不要", exact=True)
    d.time.sleep(0.8)


@case(D, "貸款利息照實際天數算：新設定預設照實際天數（欠款 × 年利率 × 這期天數 ÷ 365），試算寫幾天；切每個月一樣變 ÷ 12；存了再打開還是照天數，首頁提醒同樣的金額", visual=True)
def t_loan_days():
    # 使用者 12/12：銀行第 8 期 8,990＋2,301（30 天），App 照 ÷ 12 算成 8,958＋2,333（草圖 ci-out/loan_days.png）
    # 信貸欠 200,000、3.6%、36 期已繳 12 期，每期 8,649；今天扣，天數看今天是幾號（上個月同一天到今天），所以照畫面上的天數驗算
    import re
    s = empty_seed(loan=True)
    d.fresh(s.json())
    open_account("信貸")
    d.wait_text("設定每月還款", timeout=10)
    d.tap_text("設定每月還款", exact=True)
    d.wait_text("還款方式", timeout=10)
    d.tap_text("總共幾期", exact=True); d.time.sleep(0.4); d.type_text("36")
    d.tap_text("已經繳了幾期", exact=True); d.time.sleep(0.4); d.type_text("12")
    d.back()
    d.time.sleep(0.5)
    d.tap_text("選擇日期", exact=True)
    d.wait_text("下一期哪天扣", timeout=8)
    d.tap_text("確定", exact=True)
    d.time.sleep(0.5)
    d.fill(d.wait(lambda n: n.desc == "年利率", 8, "年利率"), "3.6")
    d.back()
    d.time.sleep(0.8)
    scroll_to("每個月一樣")
    ns = d.shot("利息怎麼算")
    days_desc = "還欠的本金 × 年利率 × 這期天數 ÷ 365，其餘算還本金。上次扣款到這次有幾天就算幾天，30 天和 31 天的月份利息會差一點（大部分銀行這樣算）"
    d.check("年利率下面有「利息怎麼算」，新設定預設照實際天數",
            d.has(ns, "利息怎麼算", True) and d.has(ns, "照實際天數", True) and d.has(ns, days_desc, True),
            [n.text for n in ns if n.text][:30])
    scroll_to("之後總共還要付利息")
    d.time.sleep(0.6)
    ns = d.shot("照天數試算")
    pat = re.compile(r"下一期 今天（第 13/36 期）：本金 \$([\d,]+)＋利息 \$([\d,]+)（(\d+) 天）")
    m = next((pat.fullmatch(n.text) for n in ns if pat.fullmatch(n.text)), None)
    ok, info = False, [n.text for n in ns if "期" in n.text]
    if m:
        pr, it, dd = int(m.group(1).replace(",", "")), int(m.group(2).replace(",", "")), int(m.group(3))
        want = int(200000 * 0.036 * dd / 365 + 0.5)
        ok = 28 <= dd <= 31 and it == want and pr + it == 8649
        info = (pr, it, dd, want)
    d.check("試算：利息＝200,000 × 3.6% × 天數 ÷ 365，寫出幾天，本金＋利息還是 $8,649", ok, info)
    scroll_to("每個月一樣")
    d.tap_text("每個月一樣", exact=True)
    d.time.sleep(0.6)
    ns = d.nodes()
    d.check("切到每個月一樣：說明換成 ÷ 12", d.has(ns, "還欠的本金 × 年利率 ÷ 12，其餘算還本金。每個月天數不同也算一樣", True))
    scroll_to("之後總共還要付利息")
    ns = d.nodes()
    d.check("每個月一樣：本金 $8,049＋利息 $600，不寫天數",
            d.has(ns, "下一期 今天（第 13/36 期）：本金 $8,049＋利息 $600", True), [n.text for n in ns if "期" in n.text])
    scroll_to("照實際天數")
    d.tap_text("照實際天數", exact=True)
    d.time.sleep(0.6)
    scroll_to("儲存")
    d.tap_text("儲存", exact=True)
    wait_toast("已設定每月還款", "提示「已設定每月還款」")
    d.wait_text("改設定 ›", timeout=10)
    d.tap_text("改設定 ›", exact=True)
    d.wait_text("還款方式", timeout=10)
    scroll_to("每個月一樣")
    ns = d.shot("再打開")
    d.check("存了再打開：還是照實際天數", d.has(ns, days_desc, True), [n.text for n in ns if n.text][:30])
    d.back()
    d.time.sleep(0.8)
    to_main()
    f.tab("明細")
    d.time.sleep(1.5)
    home_open("扣款")
    ns = d.shot("首頁提醒")
    want_txt = f"本金 ${info[0]:,}＋利息 ${info[1]:,}" if m else "?"
    d.check("首頁提醒的本金＋利息跟試算一樣（照天數）", d.has(ns, want_txt, True), (want_txt, [n.text for n in ns if n.text][:20]))


@case(D, "貸款每期明細有日期：日期在前、期數在後，日期寫月/日，年份換了插一行「2027 年」", visual=True)
def t_loan_sched_date():
    # 使用者 12/12：每期明細的期數加日期，選分兩欄、日期在前（草圖 ci-out/loan_sched_date.png 丁）
    # 信貸欠 200,000、3.6%、36 期已繳 12 期、今天扣：還剩 24 期，一定會跨年
    import re
    s = empty_seed(loan=True)
    d.fresh(s.json())
    open_account("信貸")
    d.wait_text("設定每月還款", timeout=10)
    d.tap_text("設定每月還款", exact=True)
    d.wait_text("還款方式", timeout=10)
    d.tap_text("總共幾期", exact=True); d.time.sleep(0.4); d.type_text("36")
    d.tap_text("已經繳了幾期", exact=True); d.time.sleep(0.4); d.type_text("12")
    d.back()
    d.time.sleep(0.5)
    d.tap_text("選擇日期", exact=True)
    d.wait_text("下一期哪天扣", timeout=8)
    d.tap_text("確定", exact=True)
    d.time.sleep(0.5)
    ns = d.nodes()
    md = next((m.group(1) for m in (re.fullmatch(r"今天・(\d+/\d+)", n.text) for n in ns) if m), None)
    d.fill(d.wait(lambda n: n.desc == "年利率", 8, "年利率"), "3.6")
    d.back()
    d.time.sleep(0.8)
    scroll_to("儲存")
    d.tap_text("儲存", exact=True)
    wait_toast("已設定每月還款", "提示「已設定每月還款」")
    d.wait_text("改設定 ›", timeout=10)
    d.tap(d.wait(lambda n: n.desc == "每期明細", 8, "每期明細"))
    d.time.sleep(0.8)
    ns = d.shot("帳戶頁展開明細")
    texts = [n.text for n in ns if n.text]
    years = [t for t in texts if re.fullmatch(r"20\d\d 年", t)]
    ok_head = "日期" in texts and "期數" in texts and texts.index("日期") < texts.index("期數")
    d.check("表頭是「日期、期數、本金、利息、合計、還欠」，日期在前", ok_head, texts[:20])
    d.check("第一列前面有年份行", len(years) >= 1, texts[:20])
    d.check("第一列日期是今天（月/日）、期數 13", md is not None and md in texts and "13" in texts and texts.index(md) < texts.index("13"), (md, texts[:24]))
    scroll_to("（反白的是下一期；之後每期照那時候還欠的重算，實際以記下來的為準）", tries=10)
    ns = d.shot("捲到最後")
    texts2 = [n.text for n in ns if n.text]
    years2 = sorted(set(years + [t for t in texts2 if re.fullmatch(r"20\d\d 年", t)]))
    d.check("24 期會跨年：至少出現兩個年份行", len(years2) >= 2, years2)
    d.check("最後一期是 36", "36" in texts2, texts2[-20:])


def make_inst_14808():
    """記一筆午餐 $14,808 分 12 期已繳 5 期（今天是第 6 期，第 7～12 期在之後每個月）"""
    d.fresh(f.base_seed())
    f.open_add()
    d.tap_text("午餐", exact=True)
    f.keypad("14808")
    f.chip_scroll("分期", "標籤")
    d.wait_text("分期付款", timeout=8)
    d.tap_text("12 期", exact=True)
    d.time.sleep(0.5)
    d.tap(max([n for n in d.nodes() if n.cls.endswith("EditText")], key=lambda n: n.cy))
    d.time.sleep(0.5)
    d.type_text("5")
    d.tap_text("好", exact=True)
    d.time.sleep(0.6)
    c = [n for n in d.nodes() if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(4)


def open_inst_group(label="分期 6/12"):
    """點今天那一期進修改頁，再點「分期 6/12 ›」打開整組處理"""
    d.tap_text(label, exact=True)
    d.wait_text("完成", timeout=10)
    d.time.sleep(1)
    f.chip_scroll(label + " ›", "標籤")   # 按鈕那一排可以橫向捲動，「分期 6/12 ›」在後面
    d.wait(lambda n: n.desc == "整組重新編輯", 8, "整組重新編輯")


@case(D, "分期左滑刪除也問：只刪這期／整組刪除／取消，整組刪除可以復原", visual=True)
def t_inst_swipe_delete():
    # 使用者 12/12：左滑刪除也要問整組還是單筆（草圖 ci-out/inst_regroup.png ①②）
    def swipe():
        row = d.wait(lambda n: n.text == "分期 6/12", 10, "分期那一列")
        f.swipe_row_left(row)
        d.time.sleep(1.2)
        if not d.has(d.nodes(), "刪除分期記錄", True):
            d.tap_text("刪除", exact=True)
        d.wait_text("刪除分期記錄", timeout=10)

    make_inst_14808()
    swipe()
    ns = d.shot("左滑刪分期")
    d.check("問只刪這期還是整組：寫「整組記了第 6～12 期，共 7 筆」",
            any("這筆是分期 6/12（整組記了第 6～12 期，共 7 筆）" in n.text for n in ns) and d.has(ns, "只刪這期", True) and d.has(ns, "整組刪除", True) and d.has(ns, "取消", True),
            [n.text for n in ns if n.text][:20])
    d.tap_text("取消", exact=True)
    d.time.sleep(1)
    d.check("按取消：分期還在", d.has(d.nodes(), "分期 6/12", True))
    swipe()
    d.tap_text("整組刪除", exact=True)
    d.tap(d.wait(lambda n: n.text == "復原", 8, "復原提示"))
    d.time.sleep(1.5)
    ns = d.shot("整組刪除後復原")
    d.check("整組刪除可以復原：分期 6/12 回來了", d.has(ns, "分期 6/12", True))
    swipe()
    d.tap_text("只刪這期", exact=True)
    wait_toast("已刪除「午餐」", "只刪這期：提示「已刪除「午餐」」")
    d.time.sleep(4)
    d.check("只刪這期：今天那筆不見了", not d.has(d.nodes(), "分期 6/12", True))


@case(D, "分期整組重新編輯：點「分期 6/12 ›」→ 整組重新編輯，帶入總額 $14,808、分 12 期・已繳 5，改成 24 期，整組換成第 6～24 期每期 $617", visual=True)
def t_inst_regroup():
    # 使用者 12/12：分期記錯了要能整組改（草圖 ci-out/inst_manage.png ①②）
    make_inst_14808()
    open_inst_group()
    ns = d.shot("整組處理")
    d.check("點「分期 6/12 ›」：有「整組重新編輯」「剩下的期數」",
            any(n.desc == "整組重新編輯" for n in ns) and any(n.desc == "剩下的期數" for n in ns) and d.has(ns, "平常在修改頁改東西，還是只改這一期", True),
            [n.text for n in ns if n.text][:20])
    d.tap(d.wait(lambda n: n.desc == "整組重新編輯", 8, "整組重新編輯"))
    d.wait_text("整組重新編輯", timeout=10)
    d.time.sleep(1)
    ns = d.shot("整組重新編輯")
    d.check("帶入總額 14,808，寫整組 7 筆會重新拆",
            d.has(ns, "14,808", False) and d.has(ns, "整組 7 筆（第 6～12 期）會照這裡重新拆，存了可以復原", True),
            [n.text for n in ns if n.text][:30])
    chip = f.chip_scroll("分 12 期・已繳 5", "標籤")   # 按鈕那一排要橫向捲動
    d.check("分期按鈕帶入「分 12 期・已繳 5」", chip.text == "分 12 期・已繳 5", chip.text)
    d.wait_text("分期付款", timeout=8)
    ns = d.nodes()
    d.check("整組重新編輯的分期視窗沒有「不分期」", not d.has(ns, "不分期", True) and d.has(ns, "取消", True))
    d.tap_text("24 期", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("改成 24 期")
    d.check("改成 24 期：只記第 6～24 期，共 19 筆、每期 $617",
            d.has(ns, "只記第 6～24 期，共 19 筆", True) and d.has(ns, "每期 $617，還要繳 $11,723", True), [n.text for n in ns if "期" in n.text])
    d.tap_text("好", exact=True)
    d.time.sleep(0.6)
    c = [n for n in d.nodes() if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    wait_toast("已重新記好分期：24 期已繳 5 期，共 19 筆", "提示「已重新記好分期：24 期已繳 5 期，共 19 筆」")
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(4)
    ns = d.shot("重新拆好了")
    d.check("今天那筆變成 -$617、寫「分期 6/24」", d.has(ns, "-$617", True) and d.has(ns, "分期 6/24", True) and not d.has(ns, "分期 6/12", True),
            [n.text for n in ns if n.text.startswith("-$") or "分期" in n.text])


@case(D, "分期剩下的期數：不用付了刪掉第 7～12 期可以復原；提前結清改記一筆 $7,404「分期 7～12/12」", visual=True)
def t_inst_remain():
    # 使用者 12/12：提前結清、退貨／取消（草圖 ci-out/inst_manage.png ③④）；今天是第 6 期，還沒到的第一期是第 7 期
    make_inst_14808()
    open_inst_group()
    d.tap(d.wait(lambda n: n.desc == "剩下的期數", 8, "剩下的期數"))
    d.wait_text("一次付清（提前結清）", timeout=8)
    ns = d.shot("剩下的期數")
    d.check("預設從第 7 期起，共 6 筆 $7,404；預設一次付清、金額 7,404",
            any(n.text.startswith("第 7 期（") and n.text.endswith("起，共 6 筆 $7,404") for n in ns) and d.has(ns, "7,404", False),
            [n.text for n in ns if n.text][:24])
    d.tap_text("不用付了（退貨、取消）", exact=True)
    d.time.sleep(0.5)
    ns = d.nodes()
    d.check("不用付了：寫第 7～12 期直接刪掉、第 6 期保留", any("第 7～12 期直接刪掉，第 6 期保留" in n.text for n in ns), [n.text for n in ns if "期" in n.text])
    d.tap_text("刪掉", exact=True)
    d.tap(d.wait(lambda n: n.text == "復原", 8, "復原提示"))
    d.time.sleep(2)
    d.wait(lambda n: n.text == "分期 6/12", 10, "分期那一列")
    open_inst_group()
    d.tap(d.wait(lambda n: n.desc == "剩下的期數", 8, "剩下的期數"))
    d.wait_text("一次付清（提前結清）", timeout=8)
    ns = d.nodes()
    d.check("復原後第 7～12 期都回來了：還是共 6 筆 $7,404", any(n.text.endswith("起，共 6 筆 $7,404") for n in ns), [n.text for n in ns if "筆" in n.text])
    d.tap_text("結清", exact=True)
    wait_toast("已提前結清：第 7～12 期改成一筆 $7,404", "提示「已提前結清：第 7～12 期改成一筆 $7,404」")
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(4)
    ns = d.shot("提前結清")
    d.check("今天多一筆 -$7,404「分期 7～12/12」，第 6 期還在",
            d.has(ns, "-$7,404", True) and d.has(ns, "分期 7～12/12", True) and d.has(ns, "分期 6/12", True),
            [n.text for n in ns if n.text.startswith("-$") or "分期" in n.text])


@case(D, "分期整組重新編輯：第 6 期另外改成 $900，按儲存跳「這組有幾期跟別期不一樣」逐期列出，取消回畫面、仍要儲存照樣重新拆", visual=True)
def t_inst_regroup_warn():
    # 使用者 12/12：某一期另外改過，整組重新編輯存的時候要跳通知逐期列出來、不擋（草圖 ci-out/inst_regroup_warn.png）
    def tap_done():   # 整組重新編輯的「完成」：有通知時不會回主畫面（f.save_edit 會等主畫面）
        c = [n for n in d.nodes() if n.text == "完成"]
        d.tap(max(c, key=lambda n: n.cy))
    make_inst_14808()
    d.tap_text("分期 6/12", exact=True)
    d.wait_text("完成", timeout=10)
    d.time.sleep(1)
    d.tap_text("C", exact=True, lowest=True)
    f.keypad("900")
    f.save_edit()
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(4)
    d.check("第 6 期改成 -$900", d.has(d.nodes(), "-$900", True))
    open_inst_group()
    d.tap(d.wait(lambda n: n.desc == "整組重新編輯", 8, "整組重新編輯"))
    d.wait_text("整組重新編輯", timeout=10)
    d.time.sleep(1)
    tap_done()
    d.wait_text("這組有幾期跟別期不一樣", timeout=8)
    ns = d.shot("跳通知")
    d.check("逐期列出：第 6 期 金額 $900（其他期 $1,234）",
            d.has(ns, "第 6 期", False) and d.has(ns, "金額 $900（其他期 $1,234）", False) and d.has(ns, "仍要儲存", True) and d.has(ns, "取消", True),
            [n.text for n in ns if n.text][:20])
    d.tap_text("取消", exact=True)
    d.time.sleep(1)
    ns = d.nodes()
    d.check("按取消：通知關掉，還在整組重新編輯畫面", not d.has(ns, "這組有幾期跟別期不一樣", True) and d.has(ns, "整組重新編輯", True))
    tap_done()
    d.wait_text("仍要儲存", timeout=8)
    d.tap_text("仍要儲存", exact=True)
    # 總額 900 + 1,234 × 6 + 已繳 5 期 × 1,234 = 14,474，每期 1,206
    wait_toast("已重新記好分期：12 期已繳 5 期，共 7 筆", "提示「已重新記好分期：12 期已繳 5 期，共 7 筆」")
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(4)
    ns = d.shot("重新拆好了")
    d.check("仍要儲存：今天那筆變成 -$1,206、分期 6/12", d.has(ns, "-$1,206", True) and d.has(ns, "分期 6/12", True),
            [n.text for n in ns if n.text.startswith("-$") or "分期" in n.text])


def inst_log_restore_btn():
    """改回去的確認視窗裡的「改回去」（紀錄卡片上的按鈕 desc 是「改回去：…」）"""
    return d.wait(lambda n: n.text == "改回去" and not n.desc.startswith("改回去："), 8, "確認視窗的改回去")


def inst_edit_today(label, amount):
    """點今天那一期，金額改成 amount 存好"""
    d.tap_text(label, exact=True)
    d.wait_text("完成", timeout=10)
    d.time.sleep(1)
    d.tap_text("C", exact=True, lowest=True)
    f.keypad(amount)
    f.save_edit()
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(4)


@case(D, "最近分期紀錄：分期 x/y › 有「這組的紀錄」，整組重新編輯過、改過一期都記下來；改回整組重新編輯前會先確認、後面的變灰；再按那筆改回去直接取消", visual=True)
def t_inst_log_group():
    # 使用者 12/12：4 秒的復原太短，要能過很久再改回去（草圖 ci-out/inst_history.png、inst_history2.png ①②）
    make_inst_14808()
    open_inst_group()
    ns = d.nodes()
    d.check("還沒改過：有「這組的紀錄（0）」", any(n.desc == "這組的紀錄（0）" for n in ns), [n.desc for n in ns if n.desc][:20])
    # 整組改成 24 期
    d.tap(d.wait(lambda n: n.desc == "整組重新編輯", 8, "整組重新編輯"))
    d.wait_text("整組重新編輯", timeout=10)
    d.time.sleep(1)
    f.chip_scroll("分 12 期・已繳 5", "標籤")
    d.wait_text("分期付款", timeout=8)
    d.tap_text("24 期", exact=True)
    d.time.sleep(0.6)
    d.tap_text("好", exact=True)
    d.time.sleep(0.6)
    c = [n for n in d.nodes() if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(4)
    # 第 6 期改成 650
    inst_edit_today("分期 6/24", "650")
    open_inst_group("分期 6/24")
    d.tap(d.wait(lambda n: n.desc == "這組的紀錄（2）", 8, "這組的紀錄（2）"))
    d.wait_text("最近分期紀錄・午餐", timeout=10)
    d.time.sleep(1)
    ns = d.shot("這組的紀錄")
    d.check("記了整組重新編輯（12 期已繳 5，共 7 筆 → 24 期已繳 5，共 19 筆）和改了第 6 期（金額 $617 → $650）",
            d.has(ns, "整組重新編輯", True) and d.has(ns, "12 期已繳 5，共 7 筆 → 24 期已繳 5，共 19 筆", True)
            and d.has(ns, "改了第 6 期", True) and d.has(ns, "金額 $617 → $650", True),
            [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.desc == "改回去：整組重新編輯", 8, "整組重新編輯的改回去"))
    d.wait(lambda n: n.text.startswith("改回 ") and n.text.endswith("整組重新編輯前？"), 8, "確認視窗")
    ns = d.shot("改回整組重新編輯前")
    d.check("先確認：寫會變回 12 期，之後改了第 6 期也會一起回去（紅字）",
            d.has(ns, "午餐：24 期已繳 5，共 19 筆 → 12 期已繳 5，共 7 筆", True)
            and any("之後的 1 筆紀錄" in n.text and "改了第 6 期" in n.text and "也會一起回去" in n.text for n in ns),
            [n.text for n in ns if n.text][:30])
    d.tap(inst_log_restore_btn())
    d.wait(lambda n: n.text.startswith("已改回 ") and n.text.endswith("整組重新編輯前"), 6, "提示已改回")
    d.time.sleep(4.5)
    ns = d.shot("改回之後")
    grey = [n for n in ns if n.text.startswith("已經改回 ") and n.text.endswith("整組重新編輯前")]
    d.check("最上面多一筆改回（24 期 → 12 期），原本兩筆變灰、不能按",
            any(n.text.startswith("改回 ") and n.text.endswith("整組重新編輯前") for n in ns)
            and d.has(ns, "24 期已繳 5，共 19 筆 → 12 期已繳 5，共 7 筆", True) and len(grey) == 2
            and not any(n.desc in ("改回去：整組重新編輯", "改回去：改了第 6 期") for n in ns),
            [n.text for n in ns if n.text][:30])
    # 改回之後沒再動過：按那筆的改回去，直接取消、不用確認
    d.tap(d.wait(lambda n: n.desc.startswith("改回去：改回 "), 8, "改回那筆的改回去"))
    d.wait(lambda n: n.text.startswith("已取消改回 "), 6, "提示已取消改回")
    d.time.sleep(4.5)
    ns = d.shot("取消改回")
    d.check("取消改回：那筆不見了，灰的恢復能按",
            not any(n.text.startswith("已經改回") for n in ns) and not any(n.text.startswith("改回 ") for n in ns)
            and any(n.desc == "改回去：整組重新編輯" for n in ns) and any(n.desc == "改回去：改了第 6 期" for n in ns),
            [n.text for n in ns if n.text][:30])
    d.back()
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(1)
    ns = d.shot("回到 24 期")
    d.check("記錄回到 24 期、第 6 期 -$650", d.has(ns, "分期 6/24", True) and d.has(ns, "-$650", True),
            [n.text for n in ns if n.text.startswith("-$") or "分期" in n.text])


@case(D, "最近分期紀錄：我的 → 最近分期紀錄找得到整組刪除的分期，改回去整組回來；之後又改了一期再取消改回，先確認、另外記一筆「取消改回」", visual=True)
def t_inst_log_all():
    # 使用者 12/12：整組刪除的點不到「分期 ›」，在我的裡面找（草圖 ci-out/inst_history2.png ③④）
    make_inst_14808()
    row = d.wait(lambda n: n.text == "分期 6/12", 10, "分期那一列")
    f.swipe_row_left(row)
    d.time.sleep(1.2)
    if not d.has(d.nodes(), "刪除分期記錄", True):
        d.tap_text("刪除", exact=True)
    d.wait_text("刪除分期記錄", timeout=10)
    d.tap_text("整組刪除", exact=True)
    d.time.sleep(5)
    f.me_page("最近分期紀錄")
    d.wait_text("最近分期紀錄", timeout=10)
    d.time.sleep(1)
    ns = d.shot("我的 → 最近分期紀錄")
    d.check("一組一列：午餐 1 筆紀錄，最近：整組刪除",
            any(n.desc == "分期紀錄：午餐" for n in ns) or (d.has(ns, "午餐", True) and d.has(ns, "  1 筆紀錄", True)),
            [n.text for n in ns if n.text][:20])
    d.check("寫最近一次是整組刪除", d.has(ns, "最近：整組刪除", True), [n.text for n in ns if n.text][:20])
    d.tap(d.wait(lambda n: n.desc == "分期紀錄：午餐" or n.text == "最近：整組刪除", 8, "午餐那一列"))
    d.wait_text("最近分期紀錄・午餐", timeout=10)
    d.time.sleep(1)
    d.tap(d.wait(lambda n: n.desc == "改回去：整組刪除", 8, "整組刪除的改回去"))
    d.wait(lambda n: n.text.startswith("改回 ") and n.text.endswith("整組刪除前？"), 8, "確認視窗")
    ns = d.shot("改回整組刪除前")
    d.check("寫整組刪掉 → 12 期已繳 5，共 7 筆", d.has(ns, "午餐：整組刪掉 → 12 期已繳 5，共 7 筆", True), [n.text for n in ns if n.text][:20])
    d.tap(inst_log_restore_btn())
    d.wait(lambda n: n.text.startswith("已改回 ") and n.text.endswith("整組刪除前"), 6, "提示已改回")
    d.time.sleep(4.5)
    d.back()
    d.time.sleep(0.8)
    d.back()
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    f.tab("明細")
    d.time.sleep(1)
    d.check("整組回來了：今天有分期 6/12", d.has(d.nodes(), "分期 6/12", True))
    # 改回之後又改了第 6 期，再取消改回
    inst_edit_today("分期 6/12", "900")
    open_inst_group()
    d.tap(d.wait(lambda n: n.desc.startswith("這組的紀錄（"), 8, "這組的紀錄"))
    d.wait_text("最近分期紀錄・午餐", timeout=10)
    d.time.sleep(1)
    d.tap(d.wait(lambda n: n.desc.startswith("改回去：改回 ") and n.desc.endswith("整組刪除前"), 8, "改回那筆的改回去"))
    d.wait(lambda n: n.text.startswith("取消改回 ") and n.text.endswith("整組刪除前？"), 8, "確認視窗")
    ns = d.shot("取消改回要確認")
    d.check("之後又改過：先確認，紅字寫改了第 6 期也會一起回去",
            d.has(ns, "午餐：12 期已繳 5，共 7 筆 → 整組刪掉", True)
            and any("之後的 1 筆紀錄" in n.text and "改了第 6 期" in n.text for n in ns),
            [n.text for n in ns if n.text][:30])
    d.tap(inst_log_restore_btn())
    d.wait(lambda n: n.text.startswith("已取消改回 "), 6, "提示已取消改回")
    d.time.sleep(4.5)
    ns = d.shot("另外記一筆取消改回")
    d.check("最上面多一筆「取消改回 … 整組刪除前」可以再按回來，改回那筆和改了第 6 期變灰",
            any(n.desc.startswith("改回去：取消改回 ") for n in ns)
            and len([n for n in ns if n.text.startswith("已經取消改回 ")]) == 2,
            [n.text for n in ns if n.text][:30])
    d.back()
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")
    d.time.sleep(1)
    d.check("分期又整組刪掉了", not d.has(d.nodes(), "分期 6/12", True))


@case(D, "上網抓價與匯率的同意視窗：三個入口都寫出會自動連網的時機（每天打開 App、打開投資帳戶、快速加入持股、記外幣消費）、只送代號、Yahoo 看得到 IP", visual=True)
def t_net_consent_text():
    d.fresh(invest_seed().json())
    acc_tab()
    d.tap_text("更新全部價格", exact=True)
    d.wait_text("上網抓最新價格？", timeout=10)
    net_consent_check("帳戶總覽的更新全部價格")
    open_account("測試證券")
    d.tap_text("抓最新價格", exact=True)
    d.wait_text("上網抓最新價格？", timeout=10)
    net_consent_check("投資帳戶的抓最新價格")
    d.fresh(usd_seed())
    open_account("美元帳戶")
    d.tap_text("上網更新", exact=True)
    d.wait_text("上網更新匯率？", timeout=10)
    net_consent_check("美元帳戶的上網更新")
    ns = d.shot("按不要之後")
    d.check("按不要：沒有開啟（匯率還是 31.5）", d.has(ns, "目前匯率 31.5（最近一次買賣）", True))


@case(D, "系統備份的說法：我的頁最下面寫記帳資料只存在手機裡、有開 Google 備份也會備份到自己的 Google 帳戶；刷卡通知頁寫原文不跟著 Google 備份", visual=True)
def t_backup_wording():
    s = S.Seed(f.today())
    d.fresh(card_noti_seed(s))
    card_noti_on()
    f.tab("我的")
    d.wait(lambda n: n.text == "帳本管理", 10, "我的")
    foot = None
    h = d._screen()[1]
    for _ in range(8):
        foot = next((n for n in d.nodes() if "記得定期備份" in n.text), None)
        if foot:
            break
        d.swipe(540, int(h * 0.7), 540, int(h * 0.3), 400)
        d.time.sleep(0.6)
    d.shot("我的頁最下面")
    d.check("最下面寫「記帳資料只存在這支手機裡（手機有開 Google 備份的話，也會備份到你自己的 Google 帳戶）」",
            foot is not None and "記帳資料只存在這支手機裡" in foot.text and "也會備份到你自己的 Google 帳戶" in foot.text, foot.text if foot else None)
    # 捲回最上面再進刷卡通知
    for _ in range(4):
        d.swipe(540, int(h * 0.3), 540, int(h * 0.8), 300)
        d.time.sleep(0.4)
    f.me_page("刷卡通知")
    d.wait_text("正在收集刷卡通知", timeout=10)
    line = None
    for _ in range(8):
        line = next((n for n in d.nodes() if n.text.startswith("原文只存在這支手機裡")), None)
        if line:
            break
        d.swipe(540, int(h * 0.7), 540, int(h * 0.3), 400)
        d.time.sleep(0.6)
    d.shot("刷卡通知頁最下面")
    d.check("寫「原文只存在這支手機裡（不放進備份檔，也不跟著 Google 備份）」", line is not None and "也不跟著 Google 備份" in line.text, line.text if line else None)


# ───────── 淺色模式對比度（合規檢查第 14 項，使用者 12/5 選乙：只調字）
CONTRAST_PALS = {   # 配色 → 按鈕底色（使用者 12/5 選 B：白字到 3；奶茶、海洋本來就夠不變，蜜桃稍微加深）
    "milktea": (0xB0, 0x7F, 0x57),
    "peach": (0xF2, 0x6B, 0x31),
    "ocean": (0x4A, 0x90, 0xD9),
}


def _last_png():
    import os
    return os.path.join(d.CURRENT.dir, f"{d.CURRENT._n:02d}.png")


def text_ratio(png, n):
    """截圖裡一個元件的字和底的對比：最多的顏色當底，跟底差最多的當字（不縮圖，字的中間是實色）"""
    from collections import Counter
    from PIL import Image
    im = Image.open(png).convert("RGB")
    crop = im.crop((max(n.x1, 0), max(n.y1, 0), min(n.x2, im.width), min(n.y2, im.height)))
    counts = Counter(crop.getdata())
    bg = counts.most_common(1)[0][0]
    lb = d._lum(bg)
    cands = [c for c, k in counts.items() if k >= 3] or list(counts)
    fg = max(cands, key=lambda c: abs(d._lum(c) - lb))
    lf = d._lum(fg)
    return (max(lb, lf) + 0.05) / (min(lb, lf) + 0.05), bg, fg


def _hex(c):
    return "#%02X%02X%02X" % c


@case(D, "淺色模式對比度：奶茶、蜜桃、海洋三套配色，首頁的金額、預算百分比、主色的字到 4.5；記一筆的「完成」鍵白字、底色只加深到白字有 3", visual=True)
def t_light_contrast():
    import json
    import re
    for pal, fill in CONTRAST_PALS.items():
        root = json.loads(f.base_seed(budget=10000))
        root["prefs"]["palette"] = pal
        d.fresh(json.dumps(root, ensure_ascii=False))
        ns = d.shot(f"{pal} 首頁")
        png = _last_png()
        targets = [
            ("支出金額 -$120", d.first(ns, "-$120")),
            ("預算百分比", next((n for n in ns if re.fullmatch(r"\d+%", n.text)), None)),
            ("主色的字「點這裡看錢花在哪」", next((n for n in ns if n.text.startswith("點這裡看錢花在哪")), None)),
        ]
        for name, n in targets:
            if n is None:
                d.check(f"{pal}：找到{name}", False)
                continue
            r, bg, fg = text_ratio(png, n)
            d.check(f"{pal}：{name} 對比 4.5 以上", r >= 4.45, f"{r:.2f}（字 {_hex(fg)}、底 {_hex(bg)}）")
        f.open_add()
        f.keypad("5")
        ns = d.shot(f"{pal} 記一筆（打了 5）")
        png = _last_png()
        ok = [n for n in ns if n.text == "完成"]
        if not ok:
            d.check(f"{pal}：找到完成鍵", False)
        else:
            n = max(ok, key=lambda n: n.cy)
            # 完成鍵的節點是字的範圍，往外一點取底色
            from PIL import Image
            im = Image.open(png).convert("RGB")
            bgpx = im.getpixel((n.x1 + 4, max(n.y1 - 10, 0)))
            same = all(abs(a - b) <= 6 for a, b in zip(bgpx, fill))
            d.check(f"{pal}：完成鍵的底色是 {_hex(fill)}", same, _hex(bgpx))
            r, bg, fg = text_ratio(png, n)
            d.check(f"{pal}：完成鍵上是白字、對比 3 以上", r >= 2.95 and d._lum(fg) > d._lum(bg), f"{r:.2f}（字 {_hex(fg)}、底 {_hex(bg)}）")
        d.back()
        d.time.sleep(1)


# ───────── 關於記帳本（合規檢查第 1、2、3、17、19 項）
def _scroll_find(pred, times=8):
    h = d._screen()[1]
    for _ in range(times):
        hit = next((n for n in d.nodes() if pred(n)), None)
        if hit:
            return hit
        d.swipe(540, int(h * 0.7), 540, int(h * 0.35), 400)
        d.time.sleep(0.6)
    return None


@case(D, "關於記帳本：我的 → 關於記帳本，看得到版本、你的資料（Google 備份、刷卡通知原文、Yahoo）、使用前請知道、開發者 OrangeDeer83、開源授權；點授權看得到英文條文", visual=True)
def t_about_page():
    d.fresh(f.base_seed())
    f.me_page("關於記帳本")
    d.wait_text("你的資料", timeout=10)
    ns = d.shot("關於記帳本最上面")
    ver = next((n for n in ns if n.text.startswith("版本 ")), None)
    d.check("寫出版本", ver is not None, ver.text if ver else None)
    texts = " ".join(n.text for n in ns)
    for key in ("開發者收不到", "也會備份到你自己的 Google 帳戶", "原文只留在這支手機裡 7 天", "Yahoo Finance", "不會送出記帳資料"):
        d.check(f"你的資料寫「{key}」", key in texts)
    hit = _scroll_find(lambda n: "金額以銀行帳單為準" in n.text)
    d.check("使用前請知道：金額以銀行帳單為準", hit is not None)
    dev = _scroll_find(lambda n: n.text == "OrangeDeer83")
    d.check("開發者寫 OrangeDeer83", dev is not None)
    _scroll_find(lambda n: n.text == "Material 圖示")
    font = d.first(d.nodes(), "jf open 粉圓字型")
    ns = d.shot("開發者與開源授權")
    for key in ("GitHub", "回報問題、許願", "jf open 粉圓字型", "Jetpack Compose、AndroidX、Kotlin", "Material 圖示"):
        d.check(f"有「{key}」", d.has(ns, key, True))
    d.check("GitHub 寫網址", any(n.text == "github.com/OrangeDeer83/MoneyBook" for n in ns))
    if font:
        d.tap(font)
        d.wait_text("SIL Open Font License 1.1", timeout=10)
        ns = d.shot("字型授權條文")
        body = " ".join(n.text for n in ns)
        d.check("字型條文寫 jf open huninn 和 SIL OPEN FONT LICENSE", "jf open huninn" in body and "SIL OPEN FONT LICENSE" in body)
        d.tap_text("關閉")
        d.time.sleep(0.8)
    icons = d.first(d.nodes(), "Material 圖示")
    if icons:
        d.tap(icons)
        d.time.sleep(1.2)
        ns = d.shot("Apache 條文")
        body = " ".join(n.text for n in ns)
        d.check("Material 圖示的條文是 Apache License 2.0", "Apache License" in body and "Version 2.0" in body)
        d.tap_text("關閉")


# ───────── 清除所有資料（合規檢查第 20 項，使用者 12/5 選兩次確認）
@case(D, "清除所有資料：備份與匯入匯出最下面，第一次問會刪掉什麼、可以先建立備份；按清除再問一次「真的要清除？」，兩次都按清除才刪，回到剛安裝的樣子", visual=True)
def t_wipe_all():
    d.fresh(f.base_seed())
    f.me_page("備份與匯入匯出")
    d.wait_text("建立備份", timeout=10)
    _scroll_find(lambda n: n.text.startswith("小提醒：解除安裝"))
    ns = d.shot("備份與匯入匯出最下面")
    d.check("有「清除所有資料」", len(d.find(ns, "清除所有資料")) >= 2 and any("回到剛安裝的樣子" in n.text for n in ns))

    def open_first():
        d.tap_text("清除所有資料", lowest=True)
        d.wait_text("要清除所有資料嗎？", timeout=10)
        return d.nodes()

    # 第一次問：取消不會刪
    ns = open_first()
    d.shot("第一次確認")
    texts = " ".join(n.text for n in ns)
    d.check("寫出會刪掉幾本帳本、幾筆記錄", "本帳本" in texts and "筆記錄" in texts and "個帳戶" in texts, texts[:200])
    d.check("寫不能復原、備份檔不會被刪", "不能復原" in texts and "備份檔不會被刪" in texts)
    d.check("寫 Google 帳戶裡的系統備份要自己到雲端硬碟刪", "Google 帳戶裡的系統備份" in texts and "雲端硬碟" in texts)
    d.check("有「先建立備份」按鈕", d.has(ns, "先建立備份", True))
    d.tap_text("取消")
    d.gone("要清除所有資料嗎？")
    # 第二次問：取消也不會刪
    open_first()
    d.tap_text("清除")
    d.wait_text("真的要清除？", timeout=10)
    d.shot("第二次確認")
    d.tap_text("取消")
    d.gone("真的要清除？")
    d.back()
    d.time.sleep(1)
    f.tab("明細")
    d.time.sleep(1)
    d.check("兩次都取消：記錄還在", d.has(d.nodes(), "-$120", True))
    # 真的清除
    f.me_page("備份與匯入匯出")
    d.wait_text("建立備份", timeout=10)
    _scroll_find(lambda n: n.text.startswith("小提醒：解除安裝"))
    open_first()
    d.tap_text("清除")
    d.wait_text("真的要清除？", timeout=10)
    d.tap_text("清除")
    # 回到我的（停在原本捲到的位置，捲回最上面看筆數）
    d.wait(lambda n: n.text == "外觀與吉祥物", 10, "回到我的")
    d.time.sleep(1)
    d.scroll_up(4)
    ns = d.shot("清除後回到我的")
    d.check("回到我的", d.has(ns, "帳本管理", True))
    d.check("我的寫已經一起記了 0 筆", any(n.text.startswith("已經一起記了 0 筆") for n in ns), [n.text for n in ns if "已經一起記了" in n.text])
    f.tab("明細")
    d.time.sleep(1)
    ns = d.shot("清除後的明細")
    d.check("明細沒有記錄了", not d.has(ns, "-$120", True) and not d.has(ns, "-$85", True))
    # 重新打開 App 也是空的（存檔真的換掉了，舊資料沒有被搬回來）
    d.restart()
    f.tab("我的")
    d.wait(lambda n: n.text.startswith("已經一起記了"), 15, "我的")
    d.check("重新打開還是 0 筆", any(n.text.startswith("已經一起記了 0 筆") for n in d.nodes()))


# ───────────────────────── 刪掉「不追了」的收款 ─────────────────────────
def giveup_seed(with_pay=True):
    """蛋糕 1,000：Hua 要還我 800，收到 500 時選了「不追了」（with_pay=False：舊版刪掉收款後卡住的樣子，結案卻沒有收款）"""
    s = empty_seed()
    t = s.expense(0, 1000, S.C_FOOD, note="cake")
    pays = [dict(day=s.day(0), accountId=S.CASH, amount=500, time=-1, fxAmount=0, offsetId=0)] if with_pay else []
    t.update(reimb=2, reimbAmount=500 if with_pay else 0, reimbItems=[S.reimb_item("Hua", 800, True, pays)])
    return s.json()


def open_cake(amount):
    """首頁點蛋糕那一筆（上面結餘卡片可能是一樣的金額，點下面那個）"""
    d.wait(lambda n: n.text == amount, 15, "蛋糕那一筆 " + amount)
    d.tap(max([n for n in d.nodes() if n.text == amount], key=lambda n: n.cy))
    f.edit_open()
    d.time.sleep(0.6)


def open_cake_reimb(label):
    """點「已報銷 $500」或「待報銷 …」那顆"""
    f.chip_scroll(label, "標籤")
    d.wait_text("這筆的報銷／欠款", timeout=10)
    d.time.sleep(0.6)


@case(D, "刪掉「不追了」的收款：記一筆的報銷鎖住時按前往、刪掉那筆收款，回來報銷金額就能改，Hua 變回欠我 $800", visual=True)
def t_reimb_del_giveup_pay():
    # 使用者 12/12：結清的帳記錯數字，從記一筆前往刪掉重記，刪掉之後還是改不了報銷金額、前往也沒有紀錄
    d.fresh(giveup_seed())
    open_cake("-$500")
    open_cake_reimb("已報銷")
    ns = d.shot("報銷頁：Hua 已結案、鎖住")
    d.check("Hua 那一列鎖住：已收 $500・已結案、有「前往 ›」", d.has(ns, "已收 $500・已結案", True) and d.has(ns, "前往 ›", True),
            [n.text for n in ns if n.text][:30])
    d.tap_text("前往 ›", exact=True)
    f.person_page()
    ns = d.shot("Hua 的紀錄")
    d.check("紀錄裡有「Hua 還我」+$500，已經展開", d.has(ns, "Hua 還我", True) and d.has(ns, "+$500", True) and d.has(ns, "刪除這次收款", True), [n.text for n in ns if n.text][:20])
    f.rec_bill()
    d.tap_text("刪除這筆收款", exact=True, timeout=6)
    d.time.sleep(1)
    ns = d.shot("刪掉收款")
    d.check("跳「已刪除這筆收款」", d.has(ns, "已刪除這筆收款", True), [n.text for n in ns if n.text][:20])
    f.person_tab("欠我")
    ns = d.shot("欠我分頁")
    d.check("Hua 變回欠我 $800（不是收在已收齊裡）", d.has(ns, "$800", False) and not any(n.text.startswith("已收齊的") for n in ns),
            [n.text for n in ns if n.text][:20])
    d.time.sleep(4)   # 等提示消失
    d.tap_back()
    d.wait(lambda n: n.text == "明細" and n.cy > 2000, 10, "回到主畫面")
    open_cake("-$200")
    open_cake_reimb("待報銷")
    ns = d.shot("再打開報銷頁")
    d.check("沒有鎖住：沒有「已結案」、沒有「前往 ›」", not d.has(ns, "已結案", False) and not d.has(ns, "前往 ›", True),
            [n.text for n in ns if n.text][:30])
    d.check("Hua 的金額可以改（輸入框是 800）", any(n.text == "800" for n in d.edits()), [n.text for n in d.edits()])


@case(D, "舊版卡住的報銷：結案卻沒有任何收款的那一項，打開 App 恢復成還沒收（Hua 欠我 $800），記一筆可以改金額", visual=True)
def t_reimb_stuck_reopen():
    d.fresh(giveup_seed(with_pay=False))
    open_cake("-$200")
    open_cake_reimb("待報銷")
    ns = d.shot("報銷頁")
    d.check("沒有鎖住：沒有「已結案」、沒有「前往 ›」", not d.has(ns, "已結案", False) and not d.has(ns, "前往 ›", True),
            [n.text for n in ns if n.text][:30])
    d.check("Hua 的金額可以改（輸入框是 800）", any(n.text == "800" for n in d.edits()), [n.text for n in d.edits()])


# ───────────────────────── 收款、還款時一起扣掉另一邊 ─────────────────────────
def mutual_seed():
    """Hua 欠我蛋糕 $800（昨天，現金付）；我欠 Hua 計程車 $300（前天，Hua 先付）"""
    s = empty_seed()
    t = s.expense(-1, 800, S.C_FOOD, note="cake")
    t.update(reimb=1, reimbAmount=800, reimbItems=[S.reimb_item("Hua", 800)])
    t = s.expense(-2, 300, S.C_TRAFFIC, acc=None, note="taxi")
    t.update(debtItems=[dict(who="Hua", amount=300, units=0, done=False, pays=[])], debtSelf=0)
    return s.json()


def find_or_scroll(pred, what, tries=4):
    for _ in range(tries):
        n = next((x for x in d.nodes() if pred(x)), None)
        if n is not None:
            return n
        d.swipe(540, 1700, 540, 1000, 600)
        d.time.sleep(0.8)
    raise TimeoutError("找不到" + what)


@case(D, "收款時勾「我欠 Hua」的帳：從這次收的錢扣掉，該收 $800 − $300 ＝ $500，確認後蛋糕收齊、計程車用抵的還清（預設不勾）", visual=True)
def t_receive_minus_my_debt():
    # 使用者 12/12：不用先免除再收款（草圖 ci-out/receive_with_debt.png，選互相抵銷、預設不勾、還款頁也要）
    d.fresh(mutual_seed())
    f.me_page("報銷／欠款")
    d.wait_text("別人欠我", timeout=15)
    f.to_receive("Hua")
    head = find_or_scroll(lambda n: n.text == "我欠Hua（勾了就從這次收的錢扣掉）", "我欠Hua 那一區")
    ns = d.shot("收款頁：下面有我欠Hua")
    boxes = sorted([n for n in ns if n.checkable], key=lambda n: n.cy)
    d.check("有「我欠Hua」那一區，計程車預設不勾", head is not None and len(boxes) == 2 and boxes[0].checked and not boxes[1].checked,
            [(b.cy, b.checked) for b in boxes])
    if len(boxes) < 2:
        return
    d.tap(boxes[1])
    d.time.sleep(1)
    find_or_scroll(lambda n: n.text == "抵 $300", "計程車那列的抵 $300")   # 上面的合計多兩行，計程車被往下推
    ns = d.shot("勾了計程車")
    d.check("計程車那列「抵 $300」", d.has(ns, "抵 $300", True), [n.text for n in ns if n.text][:40])
    d.check("蛋糕寫「用我欠的抵掉 $300，還要收 $500」", d.has(ns, "用我欠的抵掉 $300，還要收 $500", True), [n.text for n in ns if n.text][:40])
    d.check("收到的金額變成 500", "500" in [e.text for e in d.edits()], [e.text for e in d.edits()])
    d.swipe(540, 900, 540, 1700, 600)
    d.time.sleep(0.8)
    ns = d.shot("上面的合計")
    d.check("上面多「扣掉我欠Hua的 －$300」和「這次該收 $500」",
            d.has(ns, "扣掉我欠Hua的", True) and d.has(ns, "－$300", True) and d.has(ns, "這次該收", True), [n.text for n in ns if n.text][:30])
    d.check("按鈕寫「確認收款 $500（扣掉我欠的 $300）」", d.has(ns, "確認收款 $500（扣掉我欠的 $300）", True), [n.text for n in ns if "確認" in n.text])
    d.tap_text("確認收款", exact=False)
    d.time.sleep(1)
    ns = d.shot("確認後")
    d.check("跳「已收到 $500，和 Hua 互相抵銷 $300」", d.has(ns, "已收到 $500，和 Hua 互相抵銷 $300", True), [n.text for n in ns if n.text][:20])
    d.time.sleep(4)
    # 都結清了，Hua 不在總覽的欠我清單：看總覽的紀錄
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    ns = d.shot("總覽的紀錄")
    d.check("紀錄有 Hua 的收款 +$500 和抵銷", d.has(ns, "+$500", True) and d.has(ns, "和 Hua 抵銷", True), [n.text for n in ns if n.text][:20])


@case(D, "還款時勾「Hua 欠我」的帳：從要還的錢扣掉，Hua 欠的 $800 比我欠的 $300 多就只抵 $300，按「確認抵銷」不用選帳戶（預設不勾）", visual=True)
def t_repay_minus_their_claim():
    d.fresh(mutual_seed())
    f.me_page("報銷／欠款")
    d.wait_text("別人欠我", timeout=15)
    f.tap_person("Hua")
    f.person_page()
    d.tap_text("還款", exact=True, lowest=True)
    d.wait_text("這次還了多少", timeout=15)
    head = find_or_scroll(lambda n: n.text == "Hua欠我（勾了就從要還的錢扣掉）", "Hua欠我 那一區")
    ns = d.shot("還款頁：下面有Hua欠我")
    boxes = sorted([n for n in ns if n.checkable], key=lambda n: n.cy)
    d.check("有「Hua欠我」那一區，蛋糕預設不勾", head is not None and len(boxes) >= 1 and not boxes[-1].checked, [(b.cy, b.checked) for b in boxes])
    if not boxes:
        return
    d.tap(boxes[-1])
    d.time.sleep(1)
    find_or_scroll(lambda n: "只抵 $300" in n.text, "只抵 $300 那行")
    ns = d.shot("勾了蛋糕")
    d.check("蛋糕那列「抵 $300」，下面寫只抵 $300", d.has(ns, "抵 $300", True) and d.has(ns, "只抵 $300", False), [n.text for n in ns if n.text][:40])
    d.check("按鈕變成「確認抵銷 $300」", d.has(ns, "確認抵銷 $300", True), [n.text for n in ns if "確認" in n.text])
    d.swipe(540, 900, 540, 1700, 600)
    d.time.sleep(0.8)
    ns = d.shot("上面的合計")
    d.check("台幣那區寫「扣掉Hua欠我的 －$300」「這次要還」、計程車寫全部抵掉",
            d.has(ns, "扣掉Hua欠我的", True) and d.has(ns, "這次要還", True) and d.has(ns, "全部用Hua欠我的抵掉", True), [n.text for n in ns if n.text][:30])
    d.tap_text("確認抵銷", exact=False)
    d.time.sleep(1)
    ns = d.shot("確認後")
    d.check("跳「已和 Hua 互相抵銷 $300」", d.has(ns, "已和 Hua 互相抵銷 $300", True), [n.text for n in ns if n.text][:20])


# ───────────────────────── 收款頁的金額：上面＝下面加起來 ─────────────────────────
def two_claims_seed():
    """Hua 欠我 蛋糕 $500（前天）、午餐 $300（昨天），都是現金付的"""
    s = empty_seed()
    for off, amt, note in ((-2, 500, "cake"), (-1, 300, "lunch")):
        t = s.expense(off, amt, S.C_FOOD, note=note)
        t.update(reimb=1, reimbAmount=amt, reimbItems=[S.reimb_item("Hua", amt)])
    return s.json()


@case(D, "收款頁的金額永遠一樣：改下面某一筆，上面「這次收到多少」跟著變成加起來的、按鈕也是；改上面就重新照舊到新分", visual=True)
def t_receive_amounts_sum():
    # 使用者 12/12：上面、下面都能改會讓人混亂；下面改亂了要能重來（草圖 ci-out/receive_amounts.png）
    d.fresh(two_claims_seed())
    f.me_page("報銷／欠款")
    d.wait_text("別人欠我", timeout=15)
    f.to_receive("Hua")
    ed = d.edits()
    d.check("一開始上面 800，下面蛋糕 500、午餐 300", [e.text for e in ed][:3] == ["800", "500", "300"], [e.text for e in ed])
    if len(ed) < 3:
        return
    d.fill(ed[1], "200")
    d.hide_ime()
    d.time.sleep(0.8)
    ns = d.shot("蛋糕改成 200")
    ed = d.edits()
    d.check("上面跟著變成 500（200＋300）", [e.text for e in ed][:3] == ["500", "200", "300"], [e.text for e in ed])
    d.check("上面下面寫「＝ 下面加起來；改這裡就重新照舊到新分」", d.has(ns, "＝ 下面加起來；改這裡就重新照舊到新分", True), [n.text for n in ns if n.text][:30])
    d.check("按鈕是「確認收款 $500」", d.has(ns, "確認收款 $500", True), [n.text for n in ns if "確認" in n.text])
    d.fill(ed[0], "200")
    d.hide_ime()
    d.time.sleep(0.8)
    ns = d.shot("上面改成 200：重來")
    ed = d.edits()
    d.check("改上面就重新照舊到新分：蛋糕 200、午餐 0", [e.text for e in ed][:3] == ["200", "200", "0"], [e.text for e in ed])
    d.check("按鈕是「確認收款 $200」", d.has(ns, "確認收款 $200", True), [n.text for n in ns if "確認" in n.text])


@case(D, "提醒記帳：我的 → 提醒記帳打開開關（晚上 10:00、每天），今天還沒記帳就由吉祥物發通知；按「今天沒花錢」通知收掉，今天不再提醒；只勾平日的話週末不提醒", visual=True)
def t_remind_daily():
    # 使用者 12/12：每天提醒記帳（草圖 ci-out/remind_plan.png）
    d.fresh(S.Seed(f.today()).json())
    f.me_page("提醒記帳")
    d.wait_text("每天提醒我記帳", timeout=10)
    ns = d.shot("提醒記帳頁")
    sw = next((n for n in ns if n.desc == "每天提醒我記帳" and n.checkable), None)
    d.check("有「每天提醒我記帳」開關，預設關著", sw is not None and not sw.checked, [n.desc for n in ns if n.checkable])
    if sw:
        d.tap(sw)
        d.time.sleep(2)
        allow = next((n for n in d.nodes() if n.text in ("Allow", "允許", "ALLOW")), None)
        if allow:
            d.shot("系統問通知權限")
            d.tap(allow)
            d.time.sleep(1.5)
    ns = d.shot("打開提醒")
    d.check("打開後：提醒時間晚上 10:00、哪幾天（每天）、今天已經記過就不提醒、先送一則試試看",
            d.has(ns, "晚上 10:00", True) and d.has(ns, "每天", True) and d.has(ns, "今天已經記過就不提醒", True) and d.has(ns, "先送一則試試看", True),
            [n.text for n in ns if n.text][:30])
    # 模擬到了提醒時間（App 每天定時做的檢查）
    d.sh(f"am broadcast -n {d.PKG}/tw.moneybook.app.notify.SubBootReceiver -a tw.moneybook.app.SUB_CHECK")
    d.time.sleep(2)
    d.sh("cmd statusbar expand-notifications")
    d.time.sleep(2)
    ns = d.shot("通知欄")
    d.check("吉祥物發的通知：小鹿：今天還沒記帳喔", d.has(ns, "小鹿：今天還沒記帳喔"), [n.text for n in ns if n.text][:25])
    btn = d.first(ns, "今天沒花錢", True)
    d.check("通知上有「記一筆」「今天沒花錢」", btn is not None and d.has(ns, "記一筆", True))
    if btn:
        d.tap(btn)
        d.time.sleep(2.5)
    ns = d.shot("按了今天沒花錢")
    d.check("按了之後通知收掉", not d.has(ns, "小鹿：今天還沒記帳喔"), [n.text for n in ns if n.text][:25])
    d.sh("cmd statusbar collapse")
    d.time.sleep(1)
    d.sh(f"am broadcast -n {d.PKG}/tw.moneybook.app.notify.SubBootReceiver -a tw.moneybook.app.SUB_CHECK")
    d.time.sleep(2)
    d.sh("cmd statusbar expand-notifications")
    d.time.sleep(2)
    ns = d.shot("再檢查一次")
    d.check("今天不再提醒", not d.has(ns, "小鹿：今天還沒記帳喔"), [n.text for n in ns if n.text][:25])
    d.sh("cmd statusbar collapse")
    d.time.sleep(1)
    # 只勾平日：今天是週末的話寫「平日（週一到週五）」；換成只留今天以外的天
    for ch in "六日":
        d.tap(d.wait(lambda n: n.desc == "週" + ch, 10, "週" + ch))
        d.time.sleep(0.6)
    ns = d.shot("只勾平日")
    d.check("取消週六、週日後寫「平日（週一到週五）」", d.has(ns, "平日（週一到週五）", True), [n.text for n in ns if n.text][:30])


@case(D, "提醒記帳：今天已經記過一筆就不提醒；點通知（或「記一筆」）打開記一筆", visual=True)
def t_remind_skip_done():
    import json as _j
    o = _j.loads(S.Seed(f.today()).json())
    o.setdefault("prefs", {})["remind"] = True
    d.fresh(_j.dumps(o, ensure_ascii=False))
    # 資料裡已經打開提醒（沒經過開關），先給通知權限
    d.sh(f"pm grant {d.PKG} android.permission.POST_NOTIFICATIONS")
    # 先試試看：不管今天記過沒有都會發，點通知打開記一筆
    f.me_page("提醒記帳")
    d.tap_text("先送一則試試看", exact=True)
    d.time.sleep(2)
    d.sh("cmd statusbar expand-notifications")
    d.time.sleep(2)
    ns = d.shot("試試看的通知")
    n = d.first(ns, "記一筆", True)
    d.check("先送一則試試看：收到「小鹿：今天還沒記帳喔」", d.has(ns, "小鹿：今天還沒記帳喔") and n is not None, [x.text for x in ns if x.text][:25])
    if n:
        d.tap(n)
        d.time.sleep(2.5)
    ns = d.shot("按了記一筆")
    d.check("按「記一筆」打開記一筆", d.has(ns, "備註（選填）", True) and d.has(ns, "完成", True), [x.text for x in ns if x.text][:25])
    if not d.has(ns, "完成", True):
        return
    # 記一筆 $120 → 今天記過了，到了提醒時間不發
    f.keypad("120")
    f.save_edit()
    d.time.sleep(1)
    d.sh(f"am broadcast -n {d.PKG}/tw.moneybook.app.notify.SubBootReceiver -a tw.moneybook.app.SUB_CHECK")
    d.time.sleep(2)
    d.sh("cmd statusbar expand-notifications")
    d.time.sleep(2)
    ns = d.shot("記了一筆之後到了提醒時間")
    d.check("今天記過了，不發提醒", not d.has(ns, "小鹿：今天還沒記帳喔"), [x.text for x in ns if x.text][:25])
    d.sh("cmd statusbar collapse")


def goal_seed(saved=25000):
    """存錢目標「新手機」$30,000，已經從測試銀行（$50,000）存了 saved"""
    import json as _j
    s = empty_seed()
    o = _j.loads(s.json())
    o["goals"] = [dict(id=900, name="新手機", emoji="img:ui_savings", color=2, target=30000, deadline=None, archived=False,
                       createdDay=s.day(-3), moves=[dict(id=901, day=s.day(-3), accountId=S.BANK, amount=saved)])]
    o["nextId"] = max(o.get("nextId", 1), 1000)
    return _j.dumps(o, ensure_ascii=False)


def goal_move(acc, amount, confirm):
    """目標頁「存進去／拿出來」的視窗：選帳戶、填金額（小算盤），按確認"""
    d.wait_text("從哪個帳戶存" if confirm == "存進去" else "從哪個帳戶拿出來", timeout=10)
    if acc and not d.has(d.nodes(), acc, True):
        pick = next((n for n in d.nodes() if n.text in ("現金", "選擇帳戶")), None)
        if pick:
            d.tap(pick)
            d.time.sleep(1)
            d.tap(d.wait(lambda n: n.text == acc, 10, acc))
            d.time.sleep(1)
    amt = next((n for n in d.edits() if d.is_amount(n)), None)
    if amt:
        d.fill(amt, str(amount))
        d.time.sleep(0.6)
    d.tap_text(confirm, exact=True, lowest=True)
    d.time.sleep(1.2)


@case(D, "存錢目標：我的 → 存錢目標新增「Japan $60,000」，從測試銀行存進去 $38,000；目標頁寫還差 $22,000、清單 63%，帳戶頁的測試銀行還是 $50,000，下面寫「其中存錢目標 $38,000・可以自由用 $12,000」", visual=True)
def t_goal_create_save():
    # 使用者 12/12：存錢目標（草圖 ci-out/goal_plan.png；使用者選：存進去的錢留在帳戶裡，只是標記）
    d.fresh(empty_seed().json())
    f.me_page("存錢目標")
    d.wait_text("＋ 新增目標", timeout=10)
    ns = d.shot("還沒有目標")
    d.check("還沒有目標時有說明和「＋ 新增目標」", any("還沒有存錢目標" in n.text for n in ns), [n.text for n in ns if n.text][:20])
    d.tap_text("＋ 新增目標", exact=True)
    d.wait_text("目標金額", timeout=10)
    d.tap_text("儲存", exact=True, lowest=True)
    d.time.sleep(0.8)
    ns = d.shot("沒填就按儲存")
    d.check("沒填名稱按儲存：名稱亮紅「請輸入名稱」", d.has(ns, "請輸入名稱", True), [n.text for n in ns if n.text][:20])
    name = next((n for n in d.edits() if not d.is_amount(n)), None)
    d.fill(name, "Japan")  # 模擬器的 input text 打不了中文
    d.hide_ime()
    amt = next((n for n in d.edits() if d.is_amount(n)), None)
    d.fill(amt, "60000")
    d.time.sleep(0.6)
    d.shot("填好名稱和金額")
    d.tap_text("儲存", exact=True, lowest=True)
    d.wait_text("存進去", timeout=10)
    ns = d.shot("新目標")
    d.check("存好打開目標頁：$0、目標 $60,000、還差 $60,000", d.has(ns, "目標 $60,000", True) and d.has(ns, "還差 $60,000", True), [n.text for n in ns if n.text][:25])
    d.tap_text("存進去", exact=True)
    goal_move("測試銀行", 38000, "存進去")
    ns = d.shot("存進去 $38,000")
    d.check("目標頁：$38,000、還差 $22,000、存在測試銀行", d.has(ns, "$38,000", True) and d.has(ns, "還差 $22,000", True) and d.has(ns, "測試銀行", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("目標清單")
    d.check("清單：Japan 63%、$38,000 / $60,000", d.has(ns, "63%", True) and d.has(ns, "$38,000 / $60,000", True), [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1)
    f.tab("帳戶")
    d.time.sleep(1.5)
    ns = d.shot("帳戶頁")
    d.check("測試銀行還是 $50,000，下面寫「其中存錢目標 $38,000・可以自由用 $12,000」",
            d.has(ns, "$50,000", True) and d.has(ns, "其中存錢目標 $38,000・可以自由用 $12,000", True), [n.text for n in ns if n.text][:30])


@case(D, "存錢目標：存進去超過帳戶可以自由用的會亮紅；按「填剩下的」存滿就撒花、寫達成了；封存後帳戶不再寫其中存錢目標", visual=True)
def t_goal_reach_archive():
    d.fresh(goal_seed(25000))
    f.me_page("存錢目標")
    d.tap(d.wait(lambda n: n.text == "新手機", 10, "新手機"))
    d.wait_text("存進去", timeout=10)
    d.tap_text("存進去", exact=True)
    goal_move("測試銀行", 30000, "存進去")
    ns = d.shot("存太多")
    d.check("超過可以自由用的：寫「測試銀行可以自由用的只剩 $25,000（其他的已經存給目標了）」",
            d.has(ns, "測試銀行可以自由用的只剩 $25,000（其他的已經存給目標了）", True), [n.text for n in ns if n.text][:25])
    fill_btn = d.first(ns, "填剩下的 $5,000", True)
    d.check("有「填剩下的 $5,000」", fill_btn is not None)
    if not fill_btn:
        return
    d.tap(fill_btn)
    d.time.sleep(0.6)
    d.tap_text("存進去", exact=True, lowest=True)
    d.time.sleep(1.5)
    ns = d.shot("存滿了")
    d.check("達成：寫「達成了！一共存了 $30,000」", d.has(ns, "達成了！一共存了 $30,000", True), [n.text for n in ns if n.text][:25])
    d.tap_text("封存", exact=True)
    d.time.sleep(1)
    ns = d.shot("問要不要封存")
    d.check("問封存「新手機」？", d.has(ns, "封存「新手機」？", True), [n.text for n in ns if n.text][:20])
    d.tap_text("封存", exact=True, lowest=True)
    d.time.sleep(1.5)
    ns = d.shot("封存後的清單")
    d.check("清單收到「已封存的目標（1）」", d.has(ns, "已封存的目標（1）", True), [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1)
    f.tab("帳戶")
    d.time.sleep(1.5)
    ns = d.shot("帳戶頁")
    d.check("封存後測試銀行不再寫其中存錢目標", d.has(ns, "測試銀行", True) and not any("其中存錢目標" in n.text for n in ns), [n.text for n in ns if n.text][:30])


@case(D, "把金額蓋起來：首頁「本月支出」右邊的眼睛點了，首頁、帳戶頁的金額都變成 $***；記一筆照常顯示；再點一次恢復", visual=True)
def t_hide_amounts():
    # 使用者 12/12：隱私與安全（草圖 ci-out/lock_plan.png 丙，使用者選解鎖和蓋住金額兩個都做）
    s = empty_seed()
    s.expense(0, 1234, S.C_FOOD, note="lunch")
    d.fresh(s.json())
    f.tab("明細")
    d.time.sleep(1)
    ns = d.shot("一開始")
    eye = next((n for n in ns if n.desc == "把金額蓋起來"), None)
    d.check("首頁本月支出右邊有眼睛，金額照常顯示 $1,234", eye is not None and d.has(ns, "$1,234", True), [n.text for n in ns if "$" in n.text][:10])
    if not eye:
        return
    d.tap(eye)
    d.time.sleep(1)
    ns = d.shot("蓋起來")
    d.check("點了之後首頁的金額變成 $***，看不到 $1,234", d.has(ns, "$***", True) and not any("1,234" in n.text for n in ns), [n.text for n in ns if "$" in n.text][:10])
    f.tab("帳戶")
    d.time.sleep(1)
    ns = d.shot("帳戶頁")
    d.check("帳戶頁的餘額也蓋起來", d.has(ns, "$***", True) and not d.has(ns, "$50,000", True), [n.text for n in ns if "$" in n.text][:10])
    f.open_add()
    f.keypad("88")
    d.time.sleep(0.5)
    ns = d.shot("記一筆")
    d.check("記一筆照常顯示（沒有 $***）", not d.has(ns, "$***", True), [n.text for n in ns if "$" in n.text][:10])
    d.tap_back()
    d.time.sleep(1)
    drop = d.first(d.nodes(), "不儲存", True)
    if drop:
        d.tap(drop)
        d.time.sleep(1)
    f.tab("明細")
    d.time.sleep(1)
    eye = d.wait(lambda n: n.desc == "顯示金額", 10, "顯示金額")
    d.tap(eye)
    d.time.sleep(1)
    ns = d.shot("顯示金額")
    d.check("再點一次恢復顯示 $1,234", d.has(ns, "$1,234", True), [n.text for n in ns if "$" in n.text][:10])


def focus_win():
    """目前在最上面的視窗（解鎖視窗是系統的，找不到 App 的元件）"""
    out = d.sh("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'")
    return " | ".join(x.strip() for x in out.splitlines() if x.strip())[:300]


def enter_pin(label, pin="1234"):
    """手機的解鎖視窗（沒有指紋，直接問螢幕鎖 PIN 碼）：等系統的 PIN 畫面出來再輸入"""
    win = ""
    for _ in range(10):
        d.time.sleep(1)
        win = focus_win()
        if "MainActivity" not in win.split("mFocusedApp")[0]:
            break
    d.note(f"{label}：{win}")
    d.shot(label)
    d.sh(f"input text {pin}")
    d.time.sleep(0.5)
    d.sh("input keyevent 66")
    d.time.sleep(2.5)
    d.note("輸入後：" + focus_win())
    log = d.sh("logcat -d -t 300 | grep -iE 'biometric|credential|moneybook|AndroidRuntime' | tail -25")
    d.note("logcat：" + log[-1500:])


@case(D, "開 App 要解鎖：手機設了 PIN 碼後，隱私與安全打開解鎖（要先輸入 PIN）；離開再回來是「記帳本已上鎖」，輸入 PIN 解鎖；從小工具記一筆不用解鎖，離開記一筆又鎖著", visual=True)
def t_lock_unlock():
    d.fresh(empty_seed().json())
    d.sh("locksettings set-pin 1234")
    try:
        f.me_page("隱私與安全")
        sw = d.wait(lambda n: n.desc == "開記帳本要解鎖" and n.checkable, 10, "開記帳本要解鎖")
        d.check("「開記帳本要解鎖」預設關著", not sw.checked)
        d.tap(sw)
        enter_pin("打開時先要解鎖")
        ns = d.shot("打開了")
        d.check("輸入 PIN 後打開：多了離開多久後要重新解鎖（1 分鐘）、切換 App 時把畫面蓋住、桌面小工具也隱藏金額",
                d.has(ns, "離開多久後要重新解鎖", True) and d.has(ns, "1 分鐘", True) and d.has(ns, "切換 App 時把畫面蓋住", True), [n.text for n in ns if n.text][:25])
        # 測試要截圖：關掉「切換 App 時把畫面蓋住」，改成馬上鎖
        sec = next((n for n in ns if n.desc == "切換 App 時把畫面蓋住" and n.checkable), None)
        if sec and sec.checked:
            d.tap(sec)
            d.time.sleep(0.6)
        d.tap_text("馬上", exact=True)
        d.time.sleep(0.6)
        d.sh("input keyevent 3")
        d.time.sleep(2)
        d.launch()
        d.time.sleep(2)
        ns = d.shot("回到 App")
        d.check("離開再回來：記帳本已上鎖，自動跳出手機的解鎖視窗「解鎖記帳本」（系統的 PIN 畫面不能截圖，是黑的）", any(n.text in ("記帳本已上鎖", "解鎖記帳本") for n in ns) or any("PIN" in n.text for n in ns), [n.text for n in ns if n.text][:20])
        enter_pin("解鎖記帳本")
        ns = d.shot("解鎖後")
        d.check("輸入 PIN 解鎖後回到 App（看得到隱私與安全）", d.has(ns, "隱私與安全", True) and not d.has(ns, "記帳本已上鎖", True), [n.text for n in ns if n.text][:20])
        # 從桌面小工具記一筆：鎖著也直接開記一筆
        d.sh("input keyevent 3")
        d.time.sleep(2)
        d.sh(f"am start -n {d.PKG}/tw.moneybook.app.MainActivity --es open add")
        d.time.sleep(3)
        ns = d.shot("小工具記一筆")
        d.check("鎖著從小工具記一筆：直接打開記一筆", d.has(ns, "備註（選填）", True) and not d.has(ns, "記帳本已上鎖", True), [n.text for n in ns if n.text][:20])
        d.tap_back()
        d.time.sleep(1.5)
        ns = d.shot("離開記一筆")
        d.check("離開記一筆：又是記帳本已上鎖（不自動跳解鎖）", d.has(ns, "記帳本已上鎖", True) and d.has(ns, "解鎖", True), [n.text for n in ns if n.text][:20])
    finally:
        d.sh("locksettings clear --old 1234")


@case(D, "預算沒花完的留到下個月：每月 $20,000、上個月花 $15,000，打開後這個月的預算卡寫「含 N 月留下的 $5,000」、預算 $25,000；點進去是預算怎麼來的；預算設定關掉後回到 $20,000", visual=True)
def t_budget_rollover():
    # 使用者 12/12：一直累積、超支要不要扣另外一個開關（草圖 ci-out/plan_budget_roll.png）
    import json as _j
    import datetime as _dt
    s = empty_seed(budget=20000)
    t = f.today()
    prev = (t.replace(day=1) - _dt.timedelta(days=1)).replace(day=5)
    s.expense((prev - t).days, 15000, S.C_FOOD, note="last month")
    s.expense(0, 2000, S.C_FOOD, note="today")
    o = _j.loads(s.json())
    o["books"][0].update(rollover=True, rolloverNeg=False, rolloverFrom=f"{prev.year}-{prev.month:02d}")
    d.fresh(_j.dumps(o, ensure_ascii=False))
    f.tab("明細")
    d.time.sleep(1)
    ns = d.shot("首頁預算")
    d.check(f"預算卡寫「含 {prev.month} 月留下的 $5,000」，預算 $25,000、還剩 $23,000",
            d.has(ns, f"含 {prev.month} 月留下的 $5,000") and d.has(ns, "還剩 $23,000（預算 $25,000）"), [n.text for n in ns if "$" in n.text][:12])
    line = next((n for n in ns if f"含 {prev.month} 月留下的" in n.text), None)
    if not line:
        return
    d.tap(line)
    d.wait_text("預算怎麼來的", timeout=10)
    d.time.sleep(0.8)
    ns = d.shot("預算怎麼來的")
    d.check(f"列出 {prev.month} 月（預算 $20,000、花了 $15,000、+$5,000）和這個月（$25,000、+$5,000、進行中）",
            d.has(ns, "+$5,000", True) and d.has(ns, "$25,000", True) and d.has(ns, "$15,000", True) and d.has(ns, "進行中", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)
    f.me_page("每月預算")
    d.time.sleep(0.8)
    ns = d.shot("預算設定")
    sw = next((n for n in ns if n.desc == "沒花完的留到下個月" and n.checkable), None)
    neg = next((n for n in ns if n.desc == "超支的從下個月扣" and n.checkable), None)
    d.check("預算設定有「沒花完的留到下個月」（開著）和「超支的從下個月扣」（關著）",
            sw is not None and sw.checked and neg is not None and not neg.checked, [n.text or n.desc for n in ns][:30])
    if not sw:
        return
    d.tap(sw)
    d.time.sleep(0.5)
    ns = d.nodes()
    d.check("關掉後「超支的從下個月扣」收起來", not any(n.desc == "超支的從下個月扣" for n in ns))
    d.tap_text("儲存", exact=True)
    d.time.sleep(1)
    f.tab("明細")
    d.time.sleep(1)
    ns = d.shot("關掉之後")
    d.check("關掉後預算回到 $20,000，沒有「留下的」", d.has(ns, "還剩 $18,000（預算 $20,000）") and not d.has(ns, "留下的"), [n.text for n in ns if "$" in n.text][:12])


# ───────────────────────── 年度回顧（使用者 12/12，草圖 ci-out/plan_review.png）─────────────────────────
def review_seed(hide=False):
    """今年（模擬器設成 12/20）：薪水 2 筆 $100,000、支出 15 筆 $29,900（7-ELEVEN 3 次、全聯 2 次、3/1～3/5 連續 5 天早餐、7/12 機票 $18,900）；
    去年同期花 $40,000；存錢目標「新手機」$20,000 今年 3/1 存滿"""
    import json as _j
    import datetime as _dt
    t = f.today()
    y = t.year
    s = empty_seed()

    def off(m, dd, yy=y):
        return (_dt.date(yy, m, dd) - t).days
    s.income(off(1, 5), 50000)
    s.income(off(6, 5), 50000)
    for dd, amt in ((10, 85), (11, 65), (12, 50)):
        s.expense(off(1, dd), amt, S.C_FOOD)["shop"] = "7-ELEVEN"
    s.expense(off(2, 3), 300, S.C_FOOD)["shop"] = "全聯"
    s.expense(off(2, 4), 200, S.C_FOOD)["shop"] = "全聯"
    for dd in range(1, 6):
        s.expense(off(3, dd), 60, S.C_BREAKFAST)
    s.expense(off(4, 8), 1200, S.C_METRO)
    s.expense(off(7, 12), 18900, S.C_HSR, note="機票")
    s.expense(off(7, 20), 3000, S.C_SHOP)
    s.expense(off(9, 1), 5000, S.C_3C)
    s.expense(off(11, 2), 800, S.C_FOOD)
    s.expense(off(7, 1, y - 1), 40000, S.C_FOOD, note="last year")
    o = _j.loads(s.json())
    o["goals"] = [dict(id=900, name="新手機", emoji="img:ui_savings", color=2, target=20000, deadline=None, archived=False,
                       createdDay=s.day(off(2, 1)), moves=[dict(id=901, day=s.day(off(3, 1)), accountId=S.BANK, amount=20000)])]
    o["nextId"] = max(o.get("nextId", 1), 1000)
    if hide:
        o["prefs"]["hideAmounts"] = True
    return _j.dumps(o, ensure_ascii=False)


def review_swipe():
    """年度回顧往下一張（往左滑）"""
    ns = d.nodes()
    w = max([n.x2 for n in ns] + [1080])
    h = max([n.y2 for n in ns] + [2400])
    d.swipe(int(w * 0.85), int(h * 0.45), int(w * 0.12), int(h * 0.45))
    d.time.sleep(1)


def review_open_stats():
    """統計 → 年，點今年的年度回顧卡"""
    y = f.today().year
    f.tab("統計")
    d.tap_text("年", exact=True)
    d.time.sleep(1.5)
    d.wait_text(f"{y} 年度回顧", timeout=10)


@case(D, "年度回顧：統計 → 年最上面有「今年年度回顧」卡（小鹿幫你整理了這一年），點進去左右滑 7 張：筆數／天數／最長連續、收入支出存下來＋比去年同期、花最多的前三分類、最常去的店、最省的月份＋單筆最大、存錢目標、結語；按「存成圖片分享」叫出分享；也能看去年", visual=True, time_at=(12, 20, 10, 0))
def t_year_review():
    y = f.today().year
    d.fresh(review_seed())
    review_open_stats()
    ns = d.shot("統計年的入口卡")
    d.check(f"統計 → 年最上面是「{y} 年度回顧」卡，寫「小鹿幫你整理了這一年 ›」",
            d.has(ns, f"{y} 年度回顧") and d.has(ns, "小鹿幫你整理了這一年"), [n.text for n in ns if n.text][:20])
    d.tap_text(f"{y} 年度回顧", exact=True)
    d.wait_text(f"{y} 年，你記了", timeout=10)
    d.time.sleep(1)
    ns = d.shot("第 1 張：記了幾筆")
    d.check("第 1 張：17 筆、有記帳的日子 17 天、最長連續記了 5 天，下面是第 1 張（共 7 張）",
            d.has(ns, "17 筆") and d.has(ns, "有記帳的日子 17 天") and d.has(ns, "最長連續記了 5 天") and d.has(ns, "第 1 張，共 7 張"),
            [n.text or n.desc for n in ns][:25])
    review_swipe()
    ns = d.shot("第 2 張：一整年")
    d.check(f"第 2 張：收入 $100,000、支出 $29,900、存下來 $70,100，比 {y - 1} 年同期少花 $10,100（-25%）",
            d.has(ns, "$100,000") and d.has(ns, "$29,900") and d.has(ns, "$70,100") and d.has(ns, f"比 {y - 1} 年同期少花 $10,100（-25%）"),
            [n.text for n in ns if n.text][:25])
    review_swipe()
    ns = d.shot("第 3 張：花到哪裡")
    d.check("第 3 張：錢都花到哪裡去了：1. 交通 $20,100、2. 購物 $8,000、3. 餐飲 $1,800",
            d.has(ns, "錢都花到哪裡去了") and d.has(ns, "1. 交通") and d.has(ns, "$20,100") and d.has(ns, "2. 購物") and d.has(ns, "3. 餐飲") and d.has(ns, "$1,800"),
            [n.text for n in ns if n.text][:25])
    review_swipe()
    ns = d.shot("第 4 張：最常去的店")
    d.check("第 4 張：最常去的店 7-ELEVEN 去了 3 次，一共 $200、平均一次 $66，第二名全聯 2 次",
            d.has(ns, "7-ELEVEN") and d.has(ns, "去了 3 次") and d.has(ns, "一共 $200，平均一次 $66") and d.has(ns, "第二名 全聯 2 次"),
            [n.text for n in ns if n.text][:25])
    review_swipe()
    ns = d.shot("第 5 張：月份")
    d.check("第 5 張：最省的月份 1 月只花了 $200、花最多 7 月 $21,900（機票）、單筆最大 7/12 機票 $18,900",
            d.has(ns, "1 月：只花了 $200") and d.has(ns, "花最多：7 月 $21,900（機票）") and d.has(ns, "單筆最大：7/12 機票 $18,900"),
            [n.text for n in ns if n.text][:25])
    review_swipe()
    ns = d.shot("第 6 張：存錢目標")
    d.check("第 6 張：今年存進目標 $20,000，達成了：新手機",
            d.has(ns, "今年存進目標 $20,000") and d.has(ns, "達成了：新手機"), [n.text for n in ns if n.text][:25])
    review_swipe()
    ns = d.shot("第 7 張：結語")
    d.check(f"第 7 張：「{y} 辛苦了！」、結語寫存下 $70,100 和「新手機」目標達成，有「存成圖片分享」，是第 7 張（共 7 張）",
            d.has(ns, f"{y} 辛苦了！") and d.has(ns, "今年存下了 $70,100，「新手機」目標也達成了") and d.has(ns, "存成圖片分享") and d.has(ns, "第 7 張，共 7 張"),
            [n.text or n.desc for n in ns][:25])
    d.tap_text("存成圖片分享", exact=True)
    d.time.sleep(3)
    act = d.sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -3")
    ns = d.shot("分享")
    d.check("按「存成圖片分享」叫出 Android 的分享選單（不上傳）", "hooser" in act or "esolver" in act or d.has(ns, "分享年度回顧"), act.strip()[:300])
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.nodes()
    d.check("關掉分享選單回到年度回顧", d.has(ns, "存成圖片分享"), [n.text for n in ns if n.text][:15])
    # 回到統計，看去年
    d.tap_back()
    d.time.sleep(1.5)
    d.tap(d.wait(lambda n: n.desc == "前一年", 10, "前一年"))
    d.time.sleep(1.5)
    ns = d.shot("去年的入口卡")
    d.check(f"切到 {y - 1} 年：入口卡變成「{y - 1} 年度回顧」", d.has(ns, f"{y - 1} 年度回顧") and not d.has(ns, f"{y} 年度回顧", True), [n.text for n in ns if n.text][:20])
    d.tap_text(f"{y - 1} 年度回顧", exact=True)
    d.wait_text(f"{y - 1} 年，你記了", timeout=10)
    ns = d.shot("去年第 1 張")
    d.check(f"{y - 1} 年：記了 1 筆", d.has(ns, "1 筆", True), [n.text for n in ns if n.text][:20])


@case(D, "年度回顧首頁泡泡：12/20 首頁吉祥物旁邊冒「今年年度回顧」泡泡，點了打開年度回顧、回來泡泡不見；重新開 App 也不再出現；另一份資料按 × 關掉也不再出現", visual=True, time_at=(12, 20, 10, 0))
def t_year_review_bubble():
    y = f.today().year
    d.fresh(review_seed())
    f.tab("明細")
    b = d.wait(lambda n: n.desc == f"打開 {y} 年度回顧", 10, "年度回顧泡泡")
    ns = d.shot("首頁泡泡")
    d.check(f"首頁吉祥物旁邊冒「{y} 年度回顧 ›」泡泡，有關掉的 ×", d.has(ns, f"打開 {y} 年度回顧", True) and d.has(ns, "關掉年度回顧泡泡", True))
    d.tap(b)
    d.wait_text(f"{y} 年，你記了", timeout=10)
    d.shot("點泡泡打開年度回顧")
    d.tap_back()
    d.time.sleep(1.5)
    ns = d.shot("回到首頁")
    d.check("回到首頁泡泡不見了", not d.has(ns, f"打開 {y} 年度回顧", True), [n.text or n.desc for n in ns][:20])
    d.restart()
    f.tab("明細")
    d.time.sleep(1.5)
    d.check("重新開 App 也不再出現", not d.has(d.nodes(), f"打開 {y} 年度回顧", True))
    # 按 × 關掉
    d.fresh(review_seed())
    f.tab("明細")
    x = d.wait(lambda n: n.desc == "關掉年度回顧泡泡", 10, "關掉泡泡")
    d.tap(x)
    d.time.sleep(1)
    d.restart()
    f.tab("明細")
    d.time.sleep(1.5)
    ns = d.shot("按 × 之後重開")
    d.check("按 × 關掉後重開 App 不再出現", not d.has(ns, f"打開 {y} 年度回顧", True))


@case(D, "年度回顧金額蓋起來：首頁的眼睛把金額蓋起來時，年度回顧的收入、支出、存下來和結語都顯示 $***（筆數照常）", visual=True, time_at=(12, 20, 10, 0))
def t_year_review_hidden():
    y = f.today().year
    d.fresh(review_seed(hide=True))
    review_open_stats()
    d.tap_text(f"{y} 年度回顧", exact=True)
    d.wait_text(f"{y} 年，你記了", timeout=10)
    ns = d.nodes()
    d.check("筆數照常顯示 17 筆", d.has(ns, "17 筆"))
    review_swipe()
    ns = d.shot("金額蓋起來的第 2 張")
    d.check("收入、支出、存下來都是 $***，沒有 $100,000", sum(1 for n in ns if "$***" in n.text) >= 3 and not d.has(ns, "$100,000"),
            [n.text for n in ns if n.text][:20])
    for _ in range(5):
        review_swipe()
    ns = d.shot("金額蓋起來的結語")
    d.check("結語寫「今年存下了 $***」", d.has(ns, "今年存下了 $***"), [n.text for n in ns if n.text][:20])


# ───────────────────────── 橫向版面（使用者 12/12，草圖 ci-out/plan_landscape.png） ─────────────────────────
def land(on):
    """轉成橫向（on=True）或轉回直的；關掉自動旋轉才不會被感應器轉回去"""
    d.sh("settings put system accelerometer_rotation 0")
    d.sh(f"settings put system user_rotation {1 if on else 0}")
    d.time.sleep(3)


def px_per_dp():
    """模擬器 1dp 幾個像素（wm density / 160）"""
    out = d.sh("wm density")
    nums = [int(t) for t in out.replace(":", " ").split() if t.isdigit()]
    return (nums[-1] if nums else 420) / 160.0


def rail(ns, name):
    """寬版左邊直排導覽列上的某一項（螢幕左邊那一個）"""
    w = max([n.x2 for n in ns] + [1])
    c = [n for n in ns if (n.text == name or n.desc == name) and n.cx < 0.2 * w]
    return min(c, key=lambda n: n.cx) if c else None


def land_seed():
    """首頁兩欄用：每月預算 $20,000、這個月好幾天都有記錄（右邊明細要能捲）"""
    s = S.base(f.today(), budget=20000)
    for i in range(1, 12):
        s.expense(-i, 50 + i, S.C_DRINK, note=f"drink{i}")
    return s.json()


@case(D, "橫向版面主畫面：手機橫拿時導覽列在左邊直排（明細、帳戶、＋記一筆、統計、我的），首頁左邊摘要（吉祥物、預算、本月支出）、右邊明細各自捲動；轉回直的導覽列回到下面、首頁一模一樣", visual=True, time_at=(10, 15, 12, 0))  # 固定在月中：月初時幾天前的記錄在上個月，捲不到
def t_land_home():
    d.fresh(land_seed())
    try:
        ns = d.shot("直的首頁")
        h0 = max([n.y2 for n in ns] + [1])
        d.check("直的：導覽列在下面", any(n.text == "明細" and n.cy > 0.83 * h0 for n in ns))
        land(True)
        ns = d.shot("橫拿：首頁左摘要右明細")
        w = max([n.x2 for n in ns] + [1])
        tabs = [rail(ns, t) for t in ("明細", "帳戶", "記一筆", "統計", "我的")]
        d.check("導覽列在左邊直排：明細、帳戶、＋記一筆、統計、我的由上到下", all(tabs) and [t.cy for t in tabs] == sorted(t.cy for t in tabs),
                [(n.text or n.desc, n.cx, n.cy) for n in ns if n.cx < 0.2 * w][:12])
        d.check("左邊沒有底部導覽列（下面沒有「明細」分頁）", not any(n.text == "明細" and n.cx > 0.2 * w for n in ns))
        exp = d.first(ns, "本月支出")
        bud = [n for n in ns if "月預算" in n.text or "預算" in n.text]
        d.check("左欄：本月支出、預算在畫面左半邊", bool(exp) and exp.cx < 0.6 * w and bool(bud) and bud[0].cx < 0.6 * w,
                [(n.text, n.cx) for n in ns if n.text][:20])
        rows = [n for n in ns if "lunch" in n.text]
        d.check("右欄：明細（lunch）在畫面右半邊、最上面", bool(rows) and rows[0].cx > 0.55 * w, [(n.text, n.cx, n.cy) for n in ns if n.text][:25])
        # 右邊往下捲，左邊不動
        hh = max([n.y2 for n in ns] + [1])
        for _ in range(4):
            d.swipe(int(w * 0.78), int(hh * 0.8), int(w * 0.78), int(hh * 0.25))
        ns = d.shot("右邊明細往下捲")
        d.check("右邊捲到較早的明細（drink）", any("drink" in n.text for n in ns), [n.text for n in ns if n.text][:25])
        d.check("左邊摘要沒跟著捲（本月支出還在）", d.has(ns, "本月支出", True))
        # 點左邊導覽列切分頁
        d.tap(rail(ns, "帳戶"))
        d.time.sleep(1.5)
        ns = d.shot("橫拿：帳戶分頁")
        d.check("點左邊的「帳戶」切到帳戶分頁", d.has(ns, "總資產"))
        d.tap(rail(ns, "明細"))
        d.time.sleep(1.5)
    finally:
        land(False)
    ns = d.shot("轉回直的")
    h0 = max([n.y2 for n in ns] + [1])
    d.check("轉回直的：導覽列回到下面，明細停在橫的時候捲到的地方（drink）", any(n.text == "明細" and n.cy > 0.83 * h0 for n in ns) and any("drink" in n.text for n in ns),
            [n.text for n in ns if n.text][:25])
    d.scroll_up(8)
    ns = d.shot("直的捲回最上面")
    d.check("直的捲回最上面：本月支出、預算照舊在明細上面", d.has(ns, "本月支出", True) and d.has(ns, "月預算"))


@case(D, "橫向版面統計：橫拿時統計是兩個直的併在一起（靠選單那欄有標題、期間、收支，另一欄有分類、每天熱度），兩欄各自捲；按 ＋ 另一欄沉下去、記一筆佔住它的位置，靠選單那欄不動；關掉後另一欄回來", visual=True)
def t_land_stats():
    d.fresh(land_seed())
    try:
        land(True)
        d.tap(rail(d.nodes(), "統計"))
        d.wait(lambda n: "搜尋記錄" in n.text, 10, "統計頁")
        d.time.sleep(1.5)
        ns = d.shot("橫拿：統計兩欄")
        w = max([n.x2 for n in ns] + [1])
        hh = max([n.y2 for n in ns] + [1])
        # 橫拿時畫面矮，靠選單那欄看得到的卡片是「本月重點」（收支在它下面）
        sumc = d.first(ns, "本月重點", True)
        title = [n for n in ns if n.text == "統計" and n.cx > 0.2 * w]
        other = [n for n in ns if ("依分類" in n.text or n.text == "每天熱度") and n.cx > 0.55 * w]
        d.check("靠選單那欄（左半邊）：統計標題、本月重點", bool(title) and title[0].cx < 0.55 * w and bool(sumc) and sumc.cx < 0.55 * w,
                [(n.text, n.cx, n.cy) for n in ns if n.text][:30])
        d.check("另一欄（右半邊）：分類或每天熱度", bool(other), [(n.text, n.cx, n.cy) for n in ns if n.text][:40])
        # 右欄往下捲，左欄不動
        for _ in range(3):
            d.swipe(int(w * 0.8), int(hh * 0.8), int(w * 0.8), int(hh * 0.3))
        ns = d.shot("右欄往下捲")
        s2 = d.first(ns, "本月重點", True)
        d.check("右欄捲動，左欄的「本月重點」沒動", bool(sumc and s2) and abs(s2.cy - sumc.cy) < 12, (sumc, s2))
        # 按 ＋：另一欄沉下去、記一筆浮上來佔住它
        d.tap(rail(ns, "記一筆"))
        d.wait_text("備註（選填）", timeout=15)
        d.time.sleep(1.5)
        ns = d.shot("按 ＋：記一筆佔住右欄")
        note = d.first(ns, "備註（選填）")
        s3 = d.first(ns, "本月重點", True)
        d.check("記一筆在右半邊、左欄「本月重點」還在原位", bool(note) and note.cx > 0.5 * w and bool(s3) and s3.cx < 0.5 * w and abs(s3.cy - sumc.cy) < 12,
                [(n.text, n.cx, n.cy) for n in ns if n.text][:30])
        d.check("右欄沉下去看不到（沒有分類、每天熱度）", not any("依分類" in n.text or n.text == "每天熱度" for n in ns), [n.text for n in ns if n.text][:40])
        d.back()
        d.gone("備註（選填）", timeout=10)
        d.time.sleep(1.5)
        ns = d.shot("關掉：右欄回來")
        d.check("右欄回來（分類或每天熱度在右半邊）", any(("依分類" in n.text or n.text == "每天熱度" or "顏色越深" in n.text) and n.cx > 0.55 * w for n in ns),
                [(n.text, n.cx) for n in ns if n.text][:30])
    finally:
        land(False)
    ns = d.shot("轉回直的統計")
    d.check("轉回直的統計頁一欄（收支、統計都在）", d.has(ns, "統計", True) and d.has(ns, "收支", True))


@case(D, "橫向版面日曆：橫拿時日曆在靠選單那邊、選到那天的明細在另一邊；點別天右邊換成那天；點一筆記一筆浮上來、日曆沉下去、明細移到左邊且那一筆有框；關掉後日曆回來", visual=True)
def t_land_calendar():
    d.fresh(land_seed())
    try:
        land(True)
        f._view("calendar")
        d.wait_text("日曆", timeout=10)
        d.time.sleep(1.5)
        ns = d.shot("橫拿：左日曆右明細")
        w = max([n.x2 for n in ns] + [1])
        wk = [n for n in ns if n.text in ("日", "一", "二", "三", "四", "五", "六")]
        rows = [n for n in ns if "lunch" in n.text]
        d.check("日曆（星期列）在左半邊", len(wk) >= 7 and max(n.cx for n in wk) < 0.55 * w, [(n.text, n.cx) for n in wk])
        d.check("今天的明細（lunch）在右半邊", bool(rows) and rows[0].cx > 0.55 * w, [(n.text, n.cx) for n in ns if n.text][:40])
        # 點昨天：右邊換成 drink1
        import datetime
        yd = datetime.date.today() - datetime.timedelta(days=1)
        if yd.month == datetime.date.today().month:
            cell = [n for n in ns if n.text == str(yd.day) and n.cx < 0.55 * w]
            if cell:
                d.tap(cell[0])
                d.time.sleep(1.2)
                ns = d.shot("點昨天")
                d.check("右邊換成昨天的明細（drink1）", any("drink1" == n.text or n.text.startswith("drink1") for n in ns if n.cx > 0.55 * w),
                        [(n.text, n.cx) for n in ns if n.text][:40])
        # 點右邊的一筆：記一筆浮上來、日曆沉下去
        r = [n for n in ns if n.text.startswith("drink") or "lunch" in n.text]
        r = [n for n in r if n.cx > 0.55 * w]
        d.tap(r[0])
        d.wait_text("完成", timeout=15)
        d.time.sleep(1.5)
        ns = d.shot("點一筆：日曆沉下去")
        wk2 = [n for n in ns if n.text in ("日", "一", "二", "三", "四", "五", "六") and n.cx < 0.5 * w]
        rows2 = [n for n in ns if (n.text.startswith("drink") or "lunch" in n.text) and n.cx < 0.5 * w]
        d.check("日曆沉下去（左邊沒有星期列）、明細移到左半邊", len(wk2) < 3 and bool(rows2), [(n.text, n.cx) for n in ns if n.text][:40])
        d.back()
        d.time.sleep(2)
        ns = d.shot("關掉：日曆回來")
        wk3 = [n for n in ns if n.text in ("日", "一", "二", "三", "四", "五", "六")]
        d.check("日曆回來（左半邊有星期列）", len(wk3) >= 7 and max(n.cx for n in wk3) < 0.55 * w, [(n.text, n.cx) for n in ns if n.text][:30])
    finally:
        land(False)
    f._view("list")


@case(D, "統計排版直拿、橫拿分開存：橫拿時從卡片 ••• 進調整排版，先顯示橫拿（兩欄：左欄靠選單、右欄記一筆打開時被蓋住），把「分類」拖到左欄後統計頁左欄出現分類；切成直拿的排版順序沒變", visual=True)
def t_land_layout():
    d.fresh(land_seed())
    try:
        land(True)
        d.tap(rail(d.nodes(), "統計"))
        d.wait(lambda n: "搜尋記錄" in n.text, 10, "統計頁")
        d.time.sleep(1.5)
        open_card_menu("本月重點", "調整排版…")
        d.wait_text("要改哪一種拿法的排版", timeout=10)
        d.time.sleep(1)
        ns = d.shot("橫拿的調整排版：兩欄")
        w = max([n.x2 for n in ns] + [1])
        hh = max([n.y2 for n in ns] + [1])
        lc = [n for n in ns if n.text.startswith("左欄")]
        rc = [n for n in ns if n.text.startswith("右欄")]
        d.check("有左欄（靠選單）、右欄（記一筆打開時被蓋住）兩欄", bool(lc) and bool(rc) and lc[0].cx < rc[0].cx, [(n.text, n.cx) for n in ns if n.text][:30])
        cat = d.first(ns, "分類（圓環圖＋清單）", True)
        sm = d.first(ns, "收支", True)
        d.check("預設：分類在右欄、收支在左欄", bool(cat and sm) and cat.cx > sm.cx, (cat, sm))
        # 分類拖到左欄收支下面
        if cat and sm:
            d.drag_long(cat.cx, cat.cy, sm.cx, sm.cy + int((sm.y2 - sm.y1) * 0.9))
        ns = d.shot("分類拖到左欄")
        cat2 = d.first(ns, "分類（圓環圖＋清單）", True)
        sm2 = d.first(ns, "收支", True)
        d.check("分類到了左欄", bool(cat2 and sm2) and abs(cat2.cx - sm2.cx) < 0.1 * w, (cat2, sm2))
        # 切成直拿：順序沒變（收支、預算內／外、分類…）
        d.tap_text("直拿", exact=True)
        d.time.sleep(1)
        ns = d.shot("切成直拿的排版")
        d.check("直拿的排版沒有分欄", not any(n.text.startswith("左欄") for n in ns), [n.text for n in ns if n.text][:30])
        d.tap_text("完成", exact=True)
        d.time.sleep(1.5)
        ns = d.shot("回統計")
        w = max([n.x2 for n in ns] + [1])
        hh = max([n.y2 for n in ns] + [1])
        found = False
        for _ in range(4):
            ns = d.nodes()
            if any("依分類" in n.text and n.cx < 0.55 * w for n in ns):
                found = True
                break
            d.swipe(int(w * 0.35), int(hh * 0.8), int(w * 0.35), int(hh * 0.35))
        d.shot("左欄往下捲：分類")
        d.check("統計頁左欄（左半邊）出現分類", found, [(n.text, n.cx) for n in ns if n.text][:40])
    finally:
        land(False)
    ns = d.nodes()
    d.check("轉回直的統計頁照常", d.has(ns, "收支", True))


@case(D, "橫向版面記一筆：橫拿時按 ＋，記一筆從最右邊滑出一條跟直的一樣排法的面板（備註在上、計算機鍵盤在下），左邊留著導覽列和明細、摘要收起來；填到一半轉方向（備註、金額）都還在，面板裡往上捲找得到日期、日期對話框按得到確定，記完面板收起來、明細多一筆", visual=True)
def t_land_edit():
    d.fresh(land_seed())
    try:
        land(True)
        ns = d.nodes()
        d.tap(rail(ns, "記一筆"))
        d.wait_text("備註（選填）", timeout=15)
        d.time.sleep(1.2)
        ns = d.shot("橫拿：記一筆面板在右邊")
        w = max([n.x2 for n in ns] + [1])
        hh = max([n.y2 for n in ns] + [1])
        note = d.first(ns, "備註（選填）")
        keys7 = [n for n in ns if n.text == "7"]
        done = [n for n in ns if n.text == "完成"]
        d.check("面板在右邊：備註、支出、計算機鍵盤都在畫面右半邊", bool(note) and note.cx > 0.5 * w and d.has(ns, "支出", True) and d.first(ns, "支出").cx > 0.5 * w
                and bool(keys7) and keys7[0].cx > 0.5 * w, [(n.text, n.cx) for n in ns if n.text][:30])
        d.check("跟直的一樣：備註在上、鍵盤在下，完成鍵整個看得到", bool(note) and bool(keys7) and note.cy < keys7[0].cy and bool(done) and done[0].y2 <= hh,
                [(n.text, n.cy, n.y2) for n in ns if n.text in ("備註（選填）", "7", "完成")])
        d.check("左邊留著導覽列（我的）和明細（lunch），摘要收起來（看不到本月支出）",
                bool(rail(ns, "我的")) and any("lunch" in n.text and n.cx < 0.5 * w for n in ns)
                and not any(n.text == "本月支出" and n.x2 - n.x1 > 20 for n in ns),
                [(n.text, n.cx, n.x2 - n.x1) for n in ns if n.text][:30])
        # 填到一半：備註打 rot、金額 250
        d.tap(note)
        d.type_text("rot")
        d.hide_ime()
        f.keypad("250")
        ns = d.shot("填到一半")
        d.check("金額 $250、備註 rot", d.has(ns, "$250", True) and d.has(ns, "rot"))
        land(False)
        ns = d.shot("轉成直的")
        d.check("轉成直的：還在記一筆（全螢幕），金額 $250、備註 rot 都在", d.has(ns, "$250", True) and d.has(ns, "rot"), [n.text for n in ns if n.text][:20])
        land(True)
        ns = d.shot("再轉回橫的")
        w = max([n.x2 for n in ns] + [1])
        d.check("再轉回橫的：面板在右邊，金額 $250、備註 rot 還在", d.has(ns, "$250", True) and d.has(ns, "rot") and d.first(ns, "$250").cx > 0.5 * w,
                [n.text for n in ns if n.text][:20])
        # 日期：面板矮，往上捲才看得到
        day = []
        for _ in range(5):
            ns = d.nodes()
            day = [n for n in ns if n.text.startswith("今天") and n.cx > 0.5 * w]
            if day:
                break
            # 在面板上半部能捲的那一塊（標題列和金額中間）往上滑
            d.swipe(int(w * 0.75), int(hh * 0.40), int(w * 0.75), int(hh * 0.19))
            d.time.sleep(0.8)
        d.shot("面板往上捲：日期、帳戶")
        if day:
            d.tap(day[0])
            d.wait_text("選擇日期", timeout=10)
            d.time.sleep(1)
            ns = d.shot("橫拿：日期對話框")
            hh2 = max(n.y2 for n in ns)
            ok = d.first(ns, "確定")
            last = sorted([n for n in ns if n.text.isdigit() and int(n.text) >= 28], key=lambda n: -int(n.text))
            d.check("日期對話框：確定、月曆最後一天（28～31）都在畫面裡", bool(ok) and ok.y2 <= hh2 and bool(last) and last[0].y2 <= hh2,
                    [(n.text, n.cx, n.cy) for n in ns if n.text][:45])
            if ok:
                d.tap(ok)
            else:
                d.back()
            d.time.sleep(1)
        else:
            d.check("面板往上捲找得到日期按鈕（今天）", False, [n.text for n in d.nodes() if n.text][:30])
        ns = d.nodes()
        d.tap(max([n for n in ns if n.text == "完成"], key=lambda n: n.cy))
        d.gone("備註", timeout=10)
        d.time.sleep(1.5)
        ns = d.shot("記完：面板收起來")
        w = max([n.x2 for n in ns] + [1])
        r = [n for n in ns if "rot" in n.text]
        d.check("面板收起來（沒有計算機鍵盤）、摘要回來（本月支出）", not any(n.text == "完成" for n in ns) and d.has(ns, "本月支出", True))
        d.check("右邊明細多了 rot 那筆", bool(r) and r[0].cx > 0.5 * w, [(n.text, n.cx) for n in ns if n.text][:25])
    finally:
        land(False)


@case(D, "橫向版面其他頁：我的、帳本管理等頁面在橫拿時置中、最寬 600dp，兩邊留白；轉方向後頁面堆疊還在，返回回到我的", visual=True)
def t_land_pages():
    d.fresh(land_seed())
    try:
        land(True)
        ns = d.nodes()
        d.tap(rail(ns, "我的"))
        d.wait_text("帳本管理", timeout=10)
        d.time.sleep(1)
        ns = d.shot("橫拿：我的置中")
        w = max([n.x2 for n in ns] + [1])
        k = px_per_dp()
        books = d.first(ns, "帳本管理")
        lefts = [n.x1 for n in ns if n.text and n.cx > 0.2 * w]
        rights = [n.x2 for n in ns if n.text and n.cx > 0.2 * w]
        d.check("我的：內容最寬約 600dp（文字的左右範圍不超過 600dp）", bool(lefts) and max(rights) - min(lefts) <= 600 * k + 10,
                f"寬 {max(rights) - min(lefts) if lefts else 0}px，600dp = {600 * k:.0f}px")
        d.tap(books)
        d.wait(lambda n: n.desc == "返回", 10, "帳本管理頁")
        d.time.sleep(1)
        ns = d.shot("橫拿：帳本管理置中")
        back = [n for n in ns if n.desc == "返回"][0]
        d.check("帳本管理：返回鈕不貼在最左邊（兩邊留白）", back.x1 > (w - 600 * k) / 2 - 80, f"返回 x1={back.x1}，螢幕寬 {w}")
        land(False)
        ns = d.shot("轉成直的")
        d.check("轉成直的還在帳本管理", any(n.desc == "返回" for n in ns))
        land(True)
        d.tap_back()
        d.time.sleep(1.2)
        ns = d.shot("返回")
        d.check("返回回到我的", d.has(ns, "帳本管理", True))
    finally:
        land(False)


@case(D, "橫向版面點明細換一筆：記一筆面板開著時點左邊明細的另一筆，沒改過就直接換成那一筆；改了金額再點別筆先問「這一筆改過還沒存」，繼續改留著、放棄並換過去才換；改過時點導覽列不問、面板留著", visual=True)
def t_land_switch():
    d.fresh(land_seed())
    try:
        land(True)
        ns = d.nodes()
        w = max([n.x2 for n in ns] + [1])

        def row(name, right=False):
            """明細裡的某一筆：面板開著時明細在左半邊，還沒開時在右半邊；看不到就往下捲"""
            side = (lambda n: n.cx > 0.5 * w) if right else (lambda n: n.cx < 0.5 * w)
            x = int(w * (0.78 if right else 0.3))
            for _ in range(6):
                ns = d.nodes()
                c = [n for n in ns if n.text == name and side(n)]
                if c:
                    return c[0]
                hh = max(n.y2 for n in ns)
                d.swipe(x, int(hh * 0.75), x, int(hh * 0.4))
                d.time.sleep(0.8)
            return None

        def editing_note():
            ns = d.nodes()
            return [n.text for n in ns if n.text.startswith("drink") and n.cx > 0.5 * w]

        # 點 drink2：面板打開，明細移到左邊
        r2 = row("drink2", right=True)
        d.check("首頁右邊明細找得到 drink2", bool(r2))
        d.tap(r2)
        f.edit_open()
        d.time.sleep(1.2)
        ns = d.shot("點 drink2：面板打開")
        d.check("面板是 drink2 的修改（右邊備註 drink2、有刪除鈕）", editing_note() == ["drink2"] and any(n.desc == "刪除" and n.cx > 0.5 * w for n in ns), editing_note())
        # 沒改過：點 drink3 直接換
        r3 = row("drink3")
        d.check("左邊明細看得到 drink3", bool(r3))
        if r3:
            d.tap(r3)
            d.time.sleep(1.2)
        ns = d.shot("沒改過：直接換成 drink3")
        d.check("沒改過：直接換成 drink3（沒有問）", editing_note() == ["drink3"] and not d.has(ns, "這一筆改過還沒存", True), editing_note())
        # 改金額，再點 drink4：先問
        f.keypad("9")
        r4 = row("drink4")
        if r4:
            d.tap(r4)
        d.time.sleep(1)
        ns = d.shot("改過：先問")
        d.check("改過再點 drink4：問「這一筆改過還沒存」，有繼續改、放棄並換過去", d.has(ns, "這一筆改過還沒存", True) and d.has(ns, "繼續改", True) and d.has(ns, "放棄並換過去", True))
        d.tap_text("繼續改")
        d.time.sleep(1)
        d.check("按繼續改：還是 drink3", editing_note() == ["drink3"], editing_note())
        r4 = row("drink4")
        if r4:
            d.tap(r4)
        d.time.sleep(1)
        d.tap_text("放棄並換過去")
        d.time.sleep(1.2)
        ns = d.shot("放棄並換過去：換成 drink4")
        d.check("放棄並換過去：換成 drink4", editing_note() == ["drink4"], editing_note())
        d.check("drink3 沒有被改（明細還是 -$53）", any(n.text == "-$53" for n in ns) or any("53" in n.text and n.cx < 0.5 * w for n in ns), [(n.text, n.cx) for n in ns if "$" in n.text][:20])
        # 改過時點導覽列：不問，面板留著（使用者 12/13：記一筆持續開著）
        f.keypad("9")
        d.tap(rail(d.nodes(), "帳戶"))
        d.wait_text("總資產", timeout=10)
        d.time.sleep(1.2)
        ns = d.shot("改過點導覽列：面板留著")
        d.check("改過點導覽列「帳戶」：不問、到帳戶分頁，面板還是 drink4", not d.has(ns, "這一筆改過還沒存", True) and d.has(ns, "總資產")
                and editing_note() == ["drink4"] and any(n.text == "完成" for n in ns), [(n.text, n.cx) for n in ns if n.text][:30])
    finally:
        land(False)


@case(D, "橫向版面記一筆持續開著：面板開著、填到一半時點導覽列切到統計、我的、明細，進帳本管理再按左上返回，記一筆面板和填的內容都還在、不會問要不要放棄；記完才收起來", visual=True)
def t_land_keep():
    d.fresh(land_seed())
    try:
        land(True)
        d.tap(rail(d.nodes(), "記一筆"))
        d.wait_text("備註（選填）", timeout=15)
        d.time.sleep(1.2)
        d.tap(d.first(d.nodes(), "備註（選填）"))
        d.type_text("keep")
        d.hide_ime()
        f.keypad("77")
        ns = d.shot("填到一半")
        w = max([n.x2 for n in ns] + [1])

        def still(label):
            ns = d.shot(label)
            amt = [n for n in ns if n.text == "$77" and n.cx > 0.5 * w]
            d.check(f"{label}：面板還在右邊，金額 $77、備註 keep 都在，沒有問要不要放棄",
                    bool(amt) and d.has(ns, "keep") and any(n.text == "完成" for n in ns) and not d.has(ns, "這一筆改過還沒存", True),
                    [(n.text, n.cx) for n in ns if n.text][:30])
            return ns

        d.tap(rail(d.nodes(), "統計"))
        d.wait(lambda n: "搜尋記錄" in n.text, 10, "統計頁")
        d.time.sleep(1.5)
        ns = still("切到統計")
        d.check("統計：左欄（本月重點）在左半邊", any(n.text == "本月重點" and n.cx < 0.5 * w for n in ns))
        d.tap(rail(d.nodes(), "我的"))
        d.wait_text("帳本管理", timeout=10)
        d.time.sleep(1.5)
        still("切到我的")
        d.tap(d.first(d.nodes(), "帳本管理"))
        d.wait(lambda n: n.desc == "返回", 10, "帳本管理頁")
        d.time.sleep(1.5)
        still("進帳本管理")
        d.tap_back()
        d.wait_text("帳本管理", timeout=10)
        d.time.sleep(1.5)
        still("左上返回回到我的")
        d.tap(rail(d.nodes(), "明細"))
        d.wait(lambda n: "lunch" in n.text, 10, "首頁明細")
        d.time.sleep(1.5)
        still("切回明細")
        ns = d.nodes()
        d.tap(max([n for n in ns if n.text == "完成"], key=lambda n: n.cy))
        d.gone("備註", timeout=10)
        d.time.sleep(1.5)
        ns = d.shot("記完：面板收起來")
        d.check("記完面板收起來、明細多了 keep", not any(n.text == "完成" for n in ns) and any("keep" in n.text for n in ns),
                [(n.text, n.cx) for n in ns if n.text][:25])
    finally:
        land(False)


@case(D, "橫拿時選單放右邊：我的 → 外觀與吉祥物最下面選「右邊」，導覽列移到右邊、首頁明細在左；按 ＋ 記一筆從最左邊滑出來；帳戶明細頁也有導覽列，按 ＋ 帳戶明細收到右邊、記一筆在左邊", visual=True)
def t_land_rail_right():
    d.fresh(land_seed())
    try:
        land(True)
        ns = d.nodes()
        d.tap(rail(ns, "我的"))
        d.wait_text("帳本管理", timeout=10)
        w = max([n.x2 for n in d.nodes()] + [1])
        for _ in range(10):
            ns = d.nodes()
            ap = [n for n in ns if n.text == "外觀與吉祥物"]
            if ap:
                break
            hh = max(n.y2 for n in ns)
            d.swipe(int(w * 0.55), int(hh * 0.75), int(w * 0.55), int(hh * 0.35))
            d.time.sleep(0.6)
        d.tap(ap[0] if ap else d.wait_text("外觀與吉祥物", timeout=5))
        d.wait_text("配色", timeout=10)
        for _ in range(8):
            if d.has(d.nodes(), "橫拿時選單放在", True):
                break
            d.scroll_down(1)
        d.scroll_down(1)
        ns = d.shot("外觀：橫拿時選單放在")
        d.check("外觀與吉祥物最下面有「橫拿時選單放在 左邊／右邊」", d.has(ns, "橫拿時選單放在", True) and d.has(ns, "右邊", True))
        d.tap_text("右邊")
        d.time.sleep(1.2)
        ns = d.shot("選了右邊")
        w = max([n.x2 for n in ns] + [1])
        me = [n for n in ns if n.text == "我的" and n.cx > 0.8 * w]
        d.check("導覽列移到右邊", bool(me), [(n.text, n.cx) for n in ns if n.text in ("明細", "帳戶", "統計", "我的")])
        d.tap(me[0] if me else rail(ns, "我的"))
        d.time.sleep(0.5)
        ns = d.nodes()
        d.tap(min([n for n in ns if n.text == "明細" and n.cx > 0.8 * w] or [n for n in ns if n.text == "明細"], key=lambda n: n.cy))
        d.time.sleep(1.5)
        ns = d.shot("首頁：明細在左、摘要在右")
        exp = d.first(ns, "本月支出")
        rows = [n for n in ns if "drink" in n.text or "lunch" in n.text]
        d.check("首頁：明細在左邊、摘要（本月支出）在右邊", bool(rows) and bool(exp) and rows[0].cx < exp.cx and rows[0].cx < 0.5 * w,
                [(n.text, n.cx) for n in ns if n.text][:25])
        plus = [n for n in ns if n.desc == "記一筆" and n.cx > 0.8 * w]
        d.tap(plus[0])
        d.wait_text("備註（選填）", timeout=15)
        d.time.sleep(1.2)
        ns = d.shot("記一筆從左邊出來")
        note = d.first(ns, "備註（選填）")
        rows = [n for n in ns if "drink" in n.text or "lunch" in n.text]
        d.check("記一筆面板在左邊，明細在面板和導覽列中間", bool(note) and note.cx < 0.5 * w and bool(rows) and rows[0].cx > note.cx and rows[0].cx < 0.9 * w,
                [(n.text, n.cx) for n in ns if n.text][:25])
        d.back()
        d.time.sleep(1.2)
        # 帳戶明細頁也有導覽列
        ns = d.nodes()
        d.tap(min([n for n in ns if n.text == "帳戶" and n.cx > 0.8 * w], key=lambda n: n.cy))
        d.wait_text("總資產", timeout=10)
        d.time.sleep(1)
        # 「現金」是收起來的類別標題，點帳戶卡片「測試銀行」（橫拿時畫面矮，先往下捲到看得到）
        bank = None
        for _ in range(6):
            ns = d.nodes()
            hh = max(n.y2 for n in ns)
            bank = next((n for n in ns if n.text == "測試銀行" and n.y2 < hh * 0.9), None)
            if bank:
                break
            d.swipe(int(w * 0.45), int(hh * 0.75), int(w * 0.45), int(hh * 0.4))
            d.time.sleep(0.6)
        d.tap(bank if bank else d.wait_text("測試銀行", timeout=5))
        d.wait_text("更新餘額", timeout=10)
        d.time.sleep(1)
        ns = d.shot("帳戶明細有導覽列")
        d.check("帳戶明細頁也有導覽列（右邊的我的）", any(n.text == "我的" and n.cx > 0.8 * w for n in ns))
        # 使用者 12/24：橫拿時帳戶明細頁不放自己的 ＋，只有導覽列那個（會帶這個帳戶）
        d.check("帳戶明細只有導覽列一個 ＋", len([n for n in ns if n.desc == "記一筆"]) == 1, [(n.desc, n.cx) for n in ns if n.desc == "記一筆"])
        plus = [n for n in ns if n.desc == "記一筆" and n.cx > 0.8 * w]
        d.tap(plus[0])
        d.wait_text("備註（選填）", timeout=15)
        d.time.sleep(1.2)
        ns = d.shot("帳戶明細按 ＋")
        note = d.first(ns, "備註（選填）")
        upd = d.first(ns, "更新餘額")
        d.check("記一筆在左邊，帳戶明細收到右邊（更新餘額還看得到）", bool(note) and note.cx < 0.5 * w and bool(upd) and upd.cx > note.cx,
                [(n.text, n.cx) for n in ns if n.text][:25])
        # 橫拿時記一筆的帳戶欄捲在上面看不到：記 $50，看測試銀行的餘額有沒有少 50
        f.keypad("50")
        c = [n for n in d.nodes() if n.text == "完成" and n.cx < 0.5 * w]
        d.tap(max(c, key=lambda n: n.cy))
        d.time.sleep(2)
        ns = d.shot("記了 $50")
        d.check("導覽列的 ＋ 帶入這個帳戶：測試銀行 $95,300 → $95,250", d.has(ns, "$95,250", True), [n.text for n in ns if n.text.startswith("$")][:8])
    finally:
        land(False)


@case(D, "自訂配色：外觀與吉祥物 → ＋ 自訂配色，只挑主色就自動配好（有預覽、和諧／活潑），挑色畫面有色票、色相、深淺、色碼，太淡會提醒；進階可以自己挑點綴、背景、收入、支出並對調收支；完成後換成這套、按鈕變成挑的顏色，再進來「修改」內容都還在", visual=True)
def t_custom_palette():
    d.fresh(f.base_seed())
    f.me_page("外觀與吉祥物")
    d.wait_text("配色", timeout=10)
    for _ in range(6):
        if d.has(d.nodes(), "＋ 自訂配色", True):
            break
        d.scroll_down(1)
    ns = d.shot("外觀：＋ 自訂配色")
    d.check("配色清單下面有「＋ 自訂配色」", d.has(ns, "＋ 自訂配色", True))
    d.tap_text("＋ 自訂配色")
    d.wait(lambda n: n.desc == "配色預覽", 10, "自訂配色頁")
    d.time.sleep(1)
    ns = d.shot("自訂配色頁")
    d.check("有預覽、名字、主色、和諧／活潑、進階", d.has(ns, "名字", True) and d.has(ns, "主色", True)
            and d.has(ns, "和諧（鄰近色）", True) and d.has(ns, "活潑（對比色）", True), [n.text for n in ns if n.text][:30])
    d.tap_text("深色")
    d.time.sleep(0.6)
    d.shot("預覽切到深色")
    d.tap_text("淺色")
    # 挑主色
    d.tap_text("主色")
    d.wait_text("挑主色", timeout=10)
    d.time.sleep(1)
    ns = d.shot("挑主色")
    d.check("挑色畫面：色票、色相、深淺、色碼", sum(1 for n in ns if n.desc.startswith("顏色 #")) >= 12 and any(n.desc == "色相" for n in ns)
            and any(n.desc == "深淺" for n in ns) and d.has(ns, "色碼（會的人可以直接打）", True), [n.desc for n in ns if n.desc][:30])
    hexf = [e for e in d.edits() if e.text.startswith("#")]
    d.check("色碼欄位是目前的主色（奶茶 #B07F57）", bool(hexf) and hexf[0].text == "#B07F57", [e.text for e in d.edits()])
    if hexf:
        d.fill(hexf[0], "FFE680")
        d.hide_ime()
        d.time.sleep(0.8)
    ns = d.shot("很淡的黃：提醒")
    d.check("很淡的黃：提醒按鈕上的白字不清楚、會自動加深", d.has(ns, "這個顏色比較淡，按鈕上的白字不太清楚，會自動加深一點", True))
    hexf = [e for e in d.edits() if e.text in ("FFE680", "#FFE680")]
    if hexf:
        d.fill(hexf[0], "2E6DA4")
        d.hide_ime()
        d.time.sleep(0.8)
    ns = d.shot("深藍：看得清楚")
    d.check("深藍：按鈕上的白字看得清楚", d.has(ns, "按鈕上的白字看得清楚", True))
    # 點色票也可以（點一下再改回色碼）
    d.tap_text("好了")
    d.wait(lambda n: n.desc == "配色預覽", 10, "回到自訂配色")
    d.time.sleep(0.8)
    ns = d.shot("主色換成 #2E6DA4")
    d.check("主色那列寫 #2E6DA4", any("#2E6DA4" in n.text for n in ns), [n.text for n in ns if "#" in n.text])
    d.tap_text("活潑（對比色）")
    # 進階
    for _ in range(4):
        if d.has(d.nodes(), "進階：自己挑點綴、背景、收入、支出", True):
            break
        d.scroll_down(1)
    d.tap_text("進階：自己挑點綴、背景、收入、支出")
    d.time.sleep(0.8)
    for _ in range(4):
        if d.has(d.nodes(), "收入、支出顏色對調", True):
            break
        d.scroll_down(1)
    ns = d.shot("進階展開")
    d.check("進階：點綴色、背景、收入、支出都在，沒挑的寫「自動」", all(d.has(ns, x, True) for x in ("點綴色", "背景", "收入", "支出"))
            and sum(1 for n in ns if n.text == "自動") >= 2, [n.text for n in ns if n.text][:40])
    d.tap_text("收入、支出顏色對調")
    d.time.sleep(0.8)
    ns = d.shot("對調收支")
    d.check("對調後收入、支出都變成自己挑的（有「改回自動」）", sum(1 for n in ns if n.text == "改回自動") >= 2, [n.text for n in ns if n.text][:40])
    d.check("對調後收入是紅的 #E0675B", any("收入金額、圖表・#E0675B" in n.text for n in ns), [n.text for n in ns if "#" in n.text])
    # 名字
    d.scroll_up(3)
    name = [e for e in d.edits() if not e.text.startswith("#")]
    if name:
        d.fill(name[0], "Sea")
        d.hide_ime()
    for _ in range(6):
        if d.has(d.nodes(), "完成", True):
            break
        d.scroll_down(1)
    d.tap_text("完成", lowest=True)
    d.wait_text("外觀與吉祥物", timeout=10)
    d.time.sleep(1)
    for _ in range(6):
        if d.has(d.nodes(), "Sea", True):
            break
        d.scroll_down(1)
    ns = d.shot("外觀：我的配色 Sea 選好了")
    sea = d.first(ns, "Sea")
    d.check("配色清單有 Sea、打勾、有「修改」", bool(sea) and any(n.text == "✓" and abs(n.cy - sea.cy) < 40 for n in ns)
            and any(n.text == "修改" and abs(n.cy - sea.cy) < 40 for n in ns), [(n.text, n.cy) for n in ns if n.text][:30])
    d.check("沒有「＋ 自訂配色」了（只有一套）", not d.has(ns, "＋ 自訂配色", True))
    # 按鈕變成挑的顏色：記一筆的完成鍵底色 #2E6DA4
    d.tap_back()
    f.tab("明細")
    f.open_add()
    f.keypad("5")
    ns = d.shot("記一筆（自訂配色）")
    png = _last_png()
    ok = [n for n in ns if n.text == "完成"]
    if ok:
        n = max(ok, key=lambda n: n.cy)
        from PIL import Image
        im = Image.open(png).convert("RGB")
        px = im.getpixel((n.x1 + 4, max(n.y1 - 10, 0)))
        d.check("完成鍵的底色是挑的主色 #2E6DA4", all(abs(a - b) <= 6 for a, b in zip(px, (0x2E, 0x6D, 0xA4))), _hex(px))
    else:
        d.check("找到完成鍵", False)
    d.back()
    d.tap_text("不儲存", timeout=8)
    d.time.sleep(1)
    # 再進來修改：內容都還在，沒改直接返回不會問
    f.me_page("外觀與吉祥物")
    d.wait_text("配色", timeout=10)
    for _ in range(6):
        if d.has(d.nodes(), "Sea", True):
            break
        d.scroll_down(1)
    ns = d.nodes()
    sea = d.first(ns, "Sea")
    mod = [n for n in ns if n.text == "修改" and sea and abs(n.cy - sea.cy) < 40]
    if mod:
        d.tap(mod[0])
    d.wait(lambda n: n.desc == "配色預覽", 10, "自訂配色頁")
    d.time.sleep(1)
    ns = d.shot("再進來修改")
    d.check("名字 Sea、主色 #2E6DA4 都還在", any(e.text == "Sea" for e in d.edits()) and any("#2E6DA4" in n.text for n in ns))
    for _ in range(4):
        if d.has(d.nodes(), "改回自動", True):
            break
        d.scroll_down(1)
    d.check("進階自己挑的收入、支出還在（展開著、有改回自動）", d.has(d.nodes(), "改回自動", True))
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("沒改直接返回")
    d.check("沒改：直接回到外觀，不問", not d.has(ns, "還沒儲存", True) and d.has(ns, "Sea", True))


@case(D, "貸款利息可以設定不算預算：每月還款設定的「利息算不算預算」預設算預算，選不算預算後記下來的利息標預算外、不算進首頁預算，本月支出照算；再打開還是不算，改回算預算提示只改之後記的", visual=True)
def t_loan_budget():
    # 使用者 12/17：信貸還款要可以設定不算在預算（草圖 ci-out/loan_budget.png ①；只改之後的、預設算預算）
    # 信貸欠 200,000、3.6%、每個月一樣 → 利息 600；預算 10,000
    s = S.Seed(f.today(), loan=True, budget=10000)
    d.fresh(s.json())
    open_account("信貸")
    d.wait_text("設定每月還款", timeout=10)
    d.tap_text("設定每月還款", exact=True)
    d.wait_text("還款方式", timeout=10)
    d.tap_text("總共幾期", exact=True); d.time.sleep(0.4); d.type_text("24")
    d.tap_text("已經繳了幾期", exact=True); d.time.sleep(0.4); d.type_text("3")
    d.back()
    d.time.sleep(0.5)
    d.tap_text("選擇日期", exact=True)
    d.wait_text("下一期哪天扣", timeout=8)
    d.tap_text("確定", exact=True)
    d.time.sleep(0.5)
    d.fill(d.wait(lambda n: n.desc == "年利率", 8, "年利率"), "3.6")
    d.back()
    d.time.sleep(0.8)
    scroll_to("每個月一樣")
    d.tap_text("每個月一樣", exact=True)
    d.time.sleep(0.6)
    in_desc = "每期記下來的利息算進每個月的預算。本金是轉帳，本來就不算預算"
    out_desc = "每期記下來的利息會標成預算外，不會吃掉每個月的預算；統計、支出總額照樣會算。本金是轉帳，本來就不算預算"
    later = "只改之後記的；以前記的利息要改，請自己進那筆記錄按「預算外」。"
    scroll_to("不算預算（預算外）")
    ns = d.shot("利息算不算預算")
    d.check("利息怎麼算下面有「利息算不算預算」：算預算／不算預算（預算外），新設定預設算預算",
            d.has(ns, "利息算不算預算", True) and d.has(ns, "算預算", True) and d.has(ns, "不算預算（預算外）", True) and d.has(ns, in_desc, True),
            [n.text for n in ns if n.text][:30])
    d.check("新設定不會出現「只改之後記的」", not d.has(ns, later, True))
    d.tap_text("不算預算（預算外）", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("選不算預算")
    d.check("選不算預算：說明換成預算外的", d.has(ns, out_desc, True), [n.text for n in ns if n.text][:30])
    scroll_to("儲存")
    d.tap_text("儲存", exact=True)
    wait_toast("已設定每月還款", "提示「已設定每月還款」")
    d.wait_text("改設定 ›", timeout=10)
    d.tap_text("改設定 ›", exact=True)
    d.wait_text("還款方式", timeout=10)
    scroll_to("不算預算（預算外）")
    ns = d.shot("再打開")
    d.check("存了再打開：還是不算預算，沒有「只改之後記的」", d.has(ns, out_desc, True) and not d.has(ns, later, True), [n.text for n in ns if n.text][:30])
    d.back()
    d.time.sleep(0.8)
    to_main()
    f.tab("明細")
    d.time.sleep(1.5)
    home_open("扣款")
    d.tap(d.wait(lambda n: n.desc == "記 信貸還款", 8, "記"))
    # 每期金額是 App 照欠款算好填的（沒自己改），本金多少不管，利息 $600
    try:
        # 首頁提醒本身也寫「本金…＋利息 $600」，要等「已記」開頭的提示
        t = d.wait(lambda n: n.text.startswith("已記 信貸還款 第 4/24 期：還本金"), 6, "已記提示")
        d.check("提示「已記 信貸還款 第 4/24 期：還本金…＋利息 $600」", t.text.endswith("＋利息 $600"), t.text)
    except TimeoutError:
        d.check("提示「已記 信貸還款 第 4/24 期：還本金…＋利息 $600」", False, pend_texts(d.nodes()))
    d.time.sleep(1)
    d.swipe(540, 900, 540, 1700, 400)
    d.time.sleep(1)
    ns = d.shot("首頁預算")
    d.check("利息不算預算：已花 $0・還剩 $10,000，另有預算外 $600",
            d.has(ns, "已花 $0・還剩 $10,000（預算 $10,000）", True) and d.has(ns, "另有預算外 $600（不算在預算裡）", True),
            [n.text for n in ns if n.text][:25])
    exp, inc = home_values()
    d.check("本月支出照算利息 $600", exp == "$600", (exp, inc))
    find_scroll("信貸 第 4/24 期 利息")
    ns = d.shot("明細列")
    d.check("利息那筆標「預算外」", tag_near(ns, "信貸 第 4/24 期 利息"), [n.text for n in ns if n.text][-20:])
    open_account("信貸")
    d.wait_text("改設定 ›", timeout=10)
    d.tap_text("改設定 ›", exact=True)
    d.wait_text("還款方式", timeout=10)
    scroll_to("不算預算（預算外）")
    d.tap_text("算預算", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("改回算預算")
    d.check("改回算預算：說明換回來，提示只改之後記的", d.has(ns, in_desc, True) and d.has(ns, later, True), [n.text for n in ns if n.text][:30])


def nav_bar_top():
    """導覽列（三鍵或手勢列）最上面的 y；找不到回傳 None"""
    import re
    out = d.sh("dumpsys window")
    tops = [int(m.group(2)) for m in re.finditer(r"type=navigationBars frame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", out) if int(m.group(4)) > int(m.group(2))]
    return min(tops) if tops else None


def button_boxes(ns, labels):
    """每個文字所在的可以點的方塊（Compose 的按鈕本體沒有文字，文字是裡面的子節點）"""
    out = {}
    for lab in labels:
        t = d.first(ns, lab, True)
        if t is None:
            continue
        boxes = [n for n in ns if n.clickable and n.x1 <= t.cx <= n.x2 and n.y1 <= t.cy <= n.y2]
        out[lab] = min(boxes, key=lambda n: (n.x2 - n.x1) * (n.y2 - n.y1)) if boxes else t
    return out


@case(D, "三鍵導覽列：調整圖示範圍、去背、加貼紙最下面的按鈕不會被導覽列擋住", visual=True)
def t_pic_threebutton():
    # 使用者 12/17 截圖：功能列（三鍵導覽列）的使用者，調整圖示範圍的「完成」被擋住；一般 Dialog 拿不到系統列高度，改用 FullScreenDialog
    orig = d.sh("cmd overlay list").splitlines()
    was = next((l.split()[-1] for l in orig if "navbar" in l and "[x]" in l), None)
    d.sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton")
    d.time.sleep(3)
    try:
        d.fresh(f.base_seed())
        push_test_picture()
        top = nav_bar_top()
        d.check("切成三鍵導覽列（量得到導覽列的位置）", top is not None, d.sh("cmd overlay list | grep navbar"))
        to_main()
        f.me_page("分類管理")
        find_scroll("餐飲")
        d.tap_text("餐飲", exact=True)
        d.wait_text("編輯分類", timeout=8)
        icon_open()
        icon_tab("圖片")
        d.tap_text("從相簿選一張", exact=True)
        d.time.sleep(3)
        pick_first_picture("選相片")
        top = nav_bar_top() or top or 10 ** 6

        def check_bottom(title, labels):
            ns = d.shot(title)
            bx = button_boxes(ns, labels)
            ok = len(bx) == len(labels) and all(b.y2 <= top for b in bx.values())
            d.check(f"{title}：{'、'.join(labels)}整個在導覽列（y={top}）上面", ok, {k: (b.y1, b.y2) for k, b in bx.items()})

        d.wait_text("調整圖示範圍", timeout=10)
        d.time.sleep(0.8)
        check_bottom("調整圖示範圍", ["重來", "完成"])
        d.tap_text("完成", exact=True, lowest=True)
        d.wait_text("不去背", timeout=8)
        d.time.sleep(0.8)
        check_bottom("去背", ["完成"])
        d.tap_text("不去背", exact=True)
        d.wait_text("加貼紙、文字", timeout=8)
        d.time.sleep(0.8)
        check_bottom("加貼紙", ["略過", "完成"])
        d.tap_text("略過", exact=True)
        d.time.sleep(1.2)
        ns = d.shot("回到選圖示")
        d.check("按得到略過，回到選圖示", d.has(ns, "選了先在這裡看樣子", True))
    finally:
        if was:
            d.sh(f"cmd overlay enable-exclusive --category {was}")
        else:
            d.sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
        d.time.sleep(2)


@case(D, "試刷沒寫商店：是試刷 → 先記 $1，之後再填，問店家的視窗「用過的店家」照打的字篩選；點了一個就全部列出來可以換，記好明細有店家", visual=True)
def t_test_charge_shop_filter():
    # 使用者 12/21：是試刷 > 記 1 元，之後再填 > 選店家，打字時底下的建議不會照打的字過濾（adb 不能打中文，店家用英文）
    s = S.Seed(f.today())
    for i, (shop, amt) in enumerate([("CPC Gas", 900), ("Formosa", 800), ("PX Mart", 300), ("Pxgo", 200), ("Costco", 2000)]):
        t = s.expense(-(i + 1), amt, S.C_TRAFFIC, acc=S.CARD, note=f"n{i}")
        t["shop"] = shop
    d.fresh(card_noti_seed(s))
    card_noti_on()
    bank_post("t1", "信用卡消費1元通知", title="玉山銀行")
    to_main()
    f.tab("明細")
    home_open("刷卡", timeout=8)
    d.time.sleep(1)
    d.tap(d.wait(lambda n: n.text == "是試刷", 8, "是試刷"))
    d.wait(lambda n: n.text.endswith("$1 是試刷"), 8, "是試刷視窗")
    d.tap_text("先記 $1，之後再填", exact=True)
    try:
        d.wait_text("選擇分類", timeout=4)
        d.tap_text("交通", exact=True)
        d.time.sleep(1)
    except TimeoutError:
        pass
    d.wait(lambda n: n.text.endswith("的通知沒寫商店"), 8, "問店家的視窗")
    d.time.sleep(0.5)

    def chips():
        ns = d.nodes()
        lab = d.first(ns, "用過的店家", True)
        sk = d.first(ns, "略過", True)
        names = ("CPC Gas", "Formosa", "PX Mart", "Pxgo", "Costco")
        # 視窗後面的明細也有這些店家：只算「用過的店家」到「略過」之間的；沒有「用過的店家」就是一個都沒列
        if lab is None or sk is None:
            return ns, []
        return ns, sorted(n.text for n in ns if n.text in names and lab.cy < n.cy < sk.cy)

    ns, got = chips()
    d.shot("問店家：還沒打字")
    d.check("還沒打字：用過的店家五家都列出來", got == sorted(["CPC Gas", "Formosa", "PX Mart", "Pxgo", "Costco"]), got)
    field = d.wait(lambda n: n.cls.endswith("EditText"), 8, "店家欄")
    d.tap(field)
    d.time.sleep(0.4)
    d.type_text("px")
    d.time.sleep(0.8)
    ns, got = chips()
    d.shot("打 px")
    d.check("打 px：只剩 PX Mart、Pxgo（不分大小寫）", got == ["PX Mart", "Pxgo"], got)
    d.type_text("q")
    d.time.sleep(0.8)
    ns, got = chips()
    d.shot("打 pxq")
    d.check("打 pxq：都對不到，用過的店家整段不列", got == [] and not d.has(ns, "用過的店家", True), [n.text for n in ns if n.text][-15:])
    d.sh("input keyevent 67")
    d.time.sleep(0.8)
    ns, got = chips()
    pm = next((n for n in ns if n.text == "PX Mart"), None)
    d.check("刪掉 q：又是 PX Mart、Pxgo", got == ["PX Mart", "Pxgo"] and pm is not None, got)
    if pm is None:
        return
    d.tap(pm)
    d.time.sleep(0.8)
    ns, got = chips()
    d.shot("點了 PX Mart")
    d.check("點了 PX Mart：店家欄變 PX Mart，用過的店家全部列出來可以換", d.has(ns, "PX Mart", True) and len(got) == 5, got)
    sk = d.first(ns, "略過", True)
    ok = next((n for n in ns if n.text == "記" and sk and abs(n.cy - sk.cy) < 80), None)
    d.tap(ok)
    d.time.sleep(1.5)
    to_main()
    f.tab("明細")
    d.time.sleep(1)
    ns = d.shot("記好了")
    one = d.first(ns, "-$1", True)
    d.check("明細有店家 PX Mart 的 $1（店家寫在那一列）", one is not None and any(n.text == "PX Mart" and abs(n.cy - one.cy) < 120 for n in ns), [n.text for n in ns if n.text][:30])


@case(D, "常用記帳的名稱和圖示在彈出視窗改：新增填好按完成跳出（名稱先用店家＋備註、最多 20 字），取消回去內容都在；清單三個點可以改名稱和圖示（可以復原）、刪除；記一筆「存為常用」也一樣", visual=True)
def t_tpl_meta_dialog():
    # 使用者 12/21（草圖 ci-out/tpl_name2.png）
    d.fresh(tpl_seed().json())
    f.me_page("常用記帳")
    d.time.sleep(0.8)
    ns = d.shot("常用記帳清單：右邊三個點")
    d.check("三個常用記帳右邊都有三個點、圖示可以點", sum(1 for n in ns if n.desc == "更多") == 3 and sum(1 for n in ns if n.desc == "改名稱和圖示") == 3,
            [n.desc for n in ns if n.desc][:20])
    d.tap_text("＋ 新增常用記帳", exact=True)
    d.wait_text("備註（選填）", timeout=10)
    d.time.sleep(0.8)
    ns = d.shot("新增常用記帳：填內容")
    d.check("填內容的畫面沒有「名稱：」「圖示：」按鈕", not any(n.text.startswith(("名稱：", "圖示：")) for n in ns), [n.text for n in ns if n.text][:25])
    d.tap(d.first(ns, "店家", True))
    d.time.sleep(0.6)
    d.type_text("FamilyMart")
    d.time.sleep(0.4)
    d.tap(d.first(d.nodes(), "備註（選填）", True))
    d.type_text("tuna rice")
    d.hide_ime()
    f.keypad("45")
    tap_lowest("完成")
    try:
        d.wait_text("名稱先幫你用「店家＋備註」取好了，可以直接改。", timeout=8)
    except TimeoutError:
        d.check("按完成跳出名稱和圖示的視窗", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.time.sleep(0.6)
    ns = d.shot("按完成：跳出新增常用記帳的視窗")
    name = next((e.text for e in d.edits()), "")
    d.check("名稱先用「店家＋備註」：FamilyMart tuna rice（剛好 20 字），有換圖示",
            name == "FamilyMart tuna rice" and d.has(ns, "20/20", True) and any(n.desc == "換圖示" for n in ns), [name] + [n.text for n in ns if n.text][:20])
    d.tap_text("取消", exact=True)
    d.time.sleep(1)
    ns = d.shot("按取消：回到填內容的畫面")
    d.check("按取消回到填內容的畫面，店家、備註、金額都還在",
            not d.has(ns, "名稱先幫你用「店家＋備註」取好了，可以直接改。", True) and any(e.text == "FamilyMart" for e in d.edits())
            and any(e.text == "tuna rice" for e in d.edits()) and d.has(ns, "45", False), [n.text for n in ns if n.text][:25])
    tap_lowest("完成")
    d.wait_text("名稱先幫你用「店家＋備註」取好了，可以直接改。", timeout=8)
    d.time.sleep(0.6)
    d.tap_text("儲存", exact=True)
    try:
        d.wait_text("＋ 新增常用記帳", timeout=10)
    except TimeoutError:
        d.check("按儲存回到常用記帳清單", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.time.sleep(0.8)
    ns = d.shot("存好了")
    d.check("清單多了 FamilyMart tuna rice", d.has(ns, "FamilyMart tuna rice", True), [n.text for n in ns if n.text][:25])
    # 三個點 → 改名稱和圖示
    tpl_meta_open("FamilyMart tuna rice", via_menu=True)
    d.fill(next(e for e in d.edits()), "Breakfast")
    d.hide_ime()
    d.time.sleep(0.4)
    d.tap_text("儲存", exact=True)
    d.time.sleep(0.6)
    # 提示幾秒就收起來：先抓節點、馬上點復原，截圖放在後面
    ns = d.nodes()
    undo = d.first(ns, "復原", True)
    d.check("改好名稱 Breakfast，提示「已改好「Breakfast」」可以復原",
            d.has(ns, "Breakfast", True) and not d.has(ns, "FamilyMart tuna rice", True) and d.has(ns, "已改好「Breakfast」", False) and undo is not None,
            [n.text for n in ns if n.text][:25])
    if undo:
        d.tap(undo)
        d.time.sleep(1)
        ns = d.shot("按復原")
        d.check("按復原：名稱變回 FamilyMart tuna rice", d.has(ns, "FamilyMart tuna rice", True) and not d.has(ns, "Breakfast", True), [n.text for n in ns if n.text][:25])
    # 點卡片進去只改內容
    d.tap_text("FamilyMart tuna rice", exact=True)
    f.edit_open()
    d.time.sleep(0.8)
    ns = d.shot("點卡片：改實際內容")
    d.check("點卡片進去是改內容的畫面，沒有名稱、圖示按鈕", not any(n.text.startswith(("名稱：", "圖示：")) for n in ns) and any(e.text == "FamilyMart" for e in d.edits()),
            [n.text for n in ns if n.text][:25])
    d.tap_back()
    d.time.sleep(1)
    # 三個點 → 刪除
    ns = d.nodes()
    t = d.first(ns, "FamilyMart tuna rice", True)
    more = min((n for n in ns if n.desc == "更多"), key=lambda n: abs(n.cy - t.cy)) if t else None
    if more is None:
        d.check("三個點刪除", False, [n.text for n in ns if n.text][:25])
        return
    d.tap(more)
    d.time.sleep(0.6)
    ns = d.shot("三個點選單")
    d.check("三個點選單：改名稱和圖示、刪除", d.has(ns, "改名稱和圖示", True) and d.has(ns, "刪除", True))
    d.tap_text("刪除", exact=True)
    d.time.sleep(1)
    ns = d.shot("三個點刪除")
    d.check("刪除了，提示可以復原", not d.has(ns, "FamilyMart tuna rice", True) and d.has(ns, "已刪除常用記帳「FamilyMart tuna rice」", True) and d.has(ns, "復原", True),
            [n.text for n in ns if n.text][:25])
    # 記一筆「存為常用」
    to_main()
    f.open_add()
    ns = d.nodes()
    d.tap(d.first(ns, "店家", True))
    d.time.sleep(0.6)
    d.type_text("7-11")
    d.time.sleep(0.4)
    d.tap(d.first(d.nodes(), "備註（選填）", True))
    d.type_text("milk")
    d.hide_ime()
    f.keypad("30")
    f.chip_scroll("存為常用", "未設定時間")
    try:
        d.wait(lambda n: n.desc == "換圖示", 8, "存為常用記帳的視窗")
    except TimeoutError:
        d.check("按存為常用跳出視窗", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.time.sleep(0.6)
    ns = d.shot("記一筆：存為常用記帳")
    name = next((e.text for e in d.edits() if e.text == "7-11 milk"), "")
    d.check("存為常用：一樣的視窗（有換圖示），名稱先用 7-11 milk", d.has(ns, "存為常用記帳", True) and name == "7-11 milk", [n.text for n in ns if n.text][:25])
    d.tap_text("儲存", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("存為常用：儲存")
    d.check("提示「已存成常用：7-11 milk」", d.has(ns, "已存成常用：7-11 milk", True), [n.text for n in ns if n.text][:25])


def share_code(frm, to, day, items):
    """照 DebtShare.kt 產生分享代碼：JSON（短的鍵）→ zlib 壓縮 → Base64（網址安全、不補等號）。
    items：(key, 方向, day, 備註, 店家, 大分類, 子分類, 金額)"""
    import base64
    import json
    import zlib
    arr = []
    for k, r, dd, n, s, c, b, a in items:
        o = dict(k=k, r=r, d=dd, a=a)
        if n:
            o["n"] = n
        if s:
            o["s"] = s
        if c:
            o["c"] = c
        if b:
            o["b"] = b
        arr.append(o)
    js = json.dumps(dict(v=1, f=frm, t=to, d=day, i=arr), ensure_ascii=False, separators=(",", ":"))
    return "#MB1:" + base64.urlsafe_b64encode(zlib.compress(js.encode("utf-8"), 9)).decode().rstrip("=")


def share_send(text):
    """模擬從 LINE 長按訊息 → 分享 → 記帳本（文字只能用英數字，adb 傳中文不穩）"""
    d.sh(f"am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '{text}' -n {d.PKG}/tw.moneybook.app.MainActivity")


@case(D, "欠款分享：某個人的頁面按分享，勾他欠我／我欠他、填自己的名字（沒填亮紅框）→ 交給 Android 分享；對方從 LINE 分享給記帳本，勾要匯入哪些（好像記過了的先不勾、已匯入過的灰掉），我欠他記成欠款、他欠我記成報銷；報銷頁也能貼上匯入", visual=True)
def t_debt_share():
    # 使用者 12/23（草圖 ci-out/debt_share.png）
    t = f.today()
    s = S.Seed(t)
    s.expense(-3, 1000, S.C_FOOD, note="r1", reimb=1, reimb_amount=1000, items=[S.reimb_item("Ming", 1000)])
    s.expense(-1, 500, S.C_TRAFFIC, note="r2", reimb=1, reimb_amount=500, items=[S.reimb_item("Ming", 500)])
    dt = s.expense(-2, 200, S.C_BREAKFAST, acc=None, note="brunch")
    dt.update(debtItems=[dict(who="Ming", amount=200, units=0, done=False, pays=[])], debtSelf=0)
    d.fresh(s.json())
    f.open_reimb_home()
    f.tap_person("Ming")
    f.person_page()
    d.tap_text("分享", exact=True)
    try:
        d.wait_text("分享給Ming", timeout=8)
    except TimeoutError:
        d.check("某個人的頁面右上角有「分享」，點了跳出分享視窗", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.time.sleep(0.6)
    ns = d.shot("分享給 Ming")
    d.check("分享視窗：Ming欠我 2 筆 $1,500、我欠Ming 1 筆 $200 都勾著",
            d.has(ns, "Ming欠我 2 筆 $1,500", True) and d.has(ns, "我欠Ming 1 筆 $200", True), [n.text for n in ns if n.text][:25])
    d.tap_text("分享", exact=True, lowest=True)
    d.time.sleep(0.8)
    ns = d.shot("沒填名字就按分享")
    d.check("沒填自己的名字：亮紅框「請輸入你在Ming那邊的名字」", d.has(ns, "請輸入你在Ming那邊的名字", True), [n.text for n in ns if n.text][:25])
    d.fill(d.wait(lambda n: n.desc == "我的名字", 5, "我的名字"), "Amy")
    d.hide_ime()
    d.time.sleep(0.4)
    d.tap_text("分享", exact=True, lowest=True)
    d.time.sleep(2.5)
    focus = d.sh("dumpsys window | grep mCurrentFocus")
    ns = d.shot("Android 的分享選單")
    d.check("按分享：跳出 Android 的分享選單（選 LINE 等）", "Chooser" in focus or "Resolver" in focus or "intentresolver" in focus.lower(), focus.strip()[:200])
    d.check("分享選單裡沒有記帳本自己", not any(n.text.startswith("記帳本") for n in ns), [n.text for n in ns if n.text][:25])
    d.back()
    d.time.sleep(1)
    if not d.has(d.nodes(), "分享", True):
        d.back()
        d.time.sleep(1)
    d.tap_text("分享", exact=True)
    d.wait_text("分享給Ming", timeout=8)
    d.check("再打開分享：記住了名字 Amy", any(e.text == "Amy" for e in d.edits()), [e.text for e in d.edits()])
    d.tap_text("取消", exact=True)

    # 對方（另一支手機）：本來就欠 Ming 一筆 300（前天），收到 Ming 分享的 3 筆
    s = S.Seed(t)
    old = s.expense(-2, 300, S.C_PLAY, acc=None, note="movie")
    old.update(debtItems=[dict(who="Ming", amount=300, units=0, done=False, pays=[])], debtSelf=0)
    d.fresh(s.json())
    code = share_code("Ming", "Amy", s.day(0), [
        ("mg:1:0:0", 0, s.day(-3), "dinner", "Din", "餐飲", "晚餐", 450),
        ("mg:2:0:0", 0, s.day(-2), "movie", "", "娛樂", "", 300),
        ("mg:3:0:1", 1, s.day(-4), "brunch", "", "餐飲", "早餐", 200),
    ])
    share_send(code)
    try:
        d.wait_text("匯入Ming分享的帳", timeout=10)
    except TimeoutError:
        d.check("從別的 App 分享過來：打開「匯入Ming分享的帳」", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.time.sleep(1)
    ns = d.shot("匯入Ming分享的帳")
    d.check("這是誰：Ming，已經有這個人", any(e.text == "Ming" for e in d.edits()) and d.has(ns, "已經有這個人，會跟以前的帳放在一起", True), [n.text for n in ns if n.text][:30])
    d.check("分兩段：我欠Ming（記成欠款）、Ming欠我（記成報銷）",
            d.has(ns, "我欠Ming（記成欠款支出，不從帳戶扣）", True) and d.has(ns, "Ming欠我（記成報銷：當時是你付的）", True), [n.text for n in ns if n.text][:30])
    d.check("分類照名稱對好：餐飲・晚餐、娛樂、餐飲・早餐；他欠我的有帳戶",
            d.has(ns, "分類：餐飲・晚餐 ›", True) and d.has(ns, "分類：娛樂 ›", True) and d.has(ns, "分類：餐飲・早餐 ›", True)
            and any(n.text.startswith("從哪個帳戶付的：") and "請選" not in n.text for n in ns), [n.text for n in ns if n.text][:30])
    d.check("movie 300 好像記過了（先不勾），按鈕寫「匯入 2 筆」",
            any(n.text.startswith("好像記過了：") and "記了 $300" in n.text for n in ns) and d.has(ns, "匯入 2 筆", True), [n.text for n in ns if n.text][:30])
    d.tap_text("匯入 2 筆", exact=True)
    d.time.sleep(0.6)
    ns = d.nodes()
    d.check("提示「已匯入 2 筆」可以復原", d.has(ns, "已匯入 2 筆", True) and d.has(ns, "復原", True), [n.text for n in ns if n.text][:25])
    try:
        f.person_page()
    except TimeoutError:
        d.check("匯入好了到 Ming 的頁面", False, [n.text for n in d.nodes() if n.text][:25])
        return
    ns = d.shot("匯入好了：Ming 的頁面")
    d.check("Ming 的頁面：我欠 300＋450＝$750、Ming 欠我 $200，淨額你還欠Ming $550",
            d.has(ns, "你還欠Ming $550", True), [n.text for n in ns if n.text][:30])

    # 同一則再分享一次：匯入過的灰掉
    share_send(code)
    d.wait_text("匯入Ming分享的帳", timeout=10)
    d.time.sleep(1)
    ns = d.shot("同一則再匯入一次")
    d.check("匯入過的兩筆寫「已匯入過」", sum(1 for n in ns if n.text == "已匯入過") == 2, [n.text for n in ns if n.text][:30])
    d.tap_text("匯入", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("沒有勾就按匯入")
    d.check("沒勾就按匯入：提示「沒有勾要匯入的帳」", d.has(ns, "沒有勾要匯入的帳", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)

    # 報銷頁：貼上匯入
    f.open_reimb_home()
    d.tap_text("匯入別人分享的帳", exact=True)
    d.wait(lambda n: n.desc == "貼上訊息", 8, "貼上訊息")
    d.fill(d.wait(lambda n: n.desc == "貼上訊息", 5, "貼上訊息"), "hello")
    d.hide_ime()
    d.tap_text("下一步", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("貼上讀不懂的文字")
    d.check("貼上不是分享的文字：提示沒有記帳本分享的帳",
            any(n.text.startswith("這段文字裡沒有記帳本的代碼") for n in ns), [n.text for n in ns if n.text][:25])
    # 代碼很長，adb 一次打完會掉字：分段打
    d.tap(d.wait(lambda n: n.desc == "貼上訊息", 5, "貼上訊息"))
    d.select_all_delete()
    for k in range(0, len(code), 40):
        d.type_text(code[k:k + 40])
    d.hide_ime()
    d.time.sleep(0.4)
    typed = next((e.text for e in d.edits()), "")
    d.tap_text("下一步", exact=True)
    try:
        d.wait_text("匯入Ming分享的帳", timeout=8)
        d.check("貼上整段代碼：一樣打開匯入的清單", True)
    except TimeoutError:
        d.check("貼上整段代碼：一樣打開匯入的清單", False, f"打進去 {len(typed)}／{len(code)} 字：{typed[-30:]}")
    d.shot("貼上後的匯入清單")


@case(D, "欠款分享第二版：分享時對方的名字可以改、會記住；匯入時選我是訊息裡的哪一個（欠我／我欠對調），對方用填的、下面列名字有一樣字的現有的人，打新的名字就是新的人；選分類有圖示", visual=True)
def t_debt_share2():
    # 使用者 12/24（草圖 ci-out/share2.png）
    t = f.today()
    s = S.Seed(t)
    s.expense(-1, 500, S.C_TRAFFIC, note="r2", reimb=1, reimb_amount=500, items=[S.reimb_item("Ming", 500)])
    d.fresh(s.json())
    f.open_reimb_home()
    f.tap_person("Ming")
    f.person_page()
    ns = d.shot("Ming 的頁面：條目有圖示")
    d.tap_text("分享", exact=True)
    d.wait_text("分享給Ming", timeout=8)
    other = d.wait(lambda n: n.desc == "對方的名字", 5, "對方的名字")
    d.check("分享視窗：對方叫什麼預設是 Ming", other.text == "Ming", other.text)
    d.fill(d.wait(lambda n: n.desc == "我的名字", 5, "我的名字"), "Amy")
    d.clear(d.wait(lambda n: n.desc == "對方的名字", 5, "對方的名字"))
    d.hide_ime()
    d.tap_text("分享", exact=True, lowest=True)
    d.time.sleep(0.8)
    ns = d.shot("對方的名字清空")
    d.check("對方的名字清空按分享：亮紅框「請輸入對方的名字」", d.has(ns, "請輸入對方的名字", True), [n.text for n in ns if n.text][:25])
    d.fill(d.wait(lambda n: n.desc == "對方的名字", 5, "對方的名字"), "Mingo")
    d.hide_ime()
    d.tap_text("分享", exact=True, lowest=True)
    d.time.sleep(2.5)
    d.back()
    d.time.sleep(1)
    if not d.has(d.nodes(), "分享", True):
        d.back()
        d.time.sleep(1)
    d.tap_text("分享", exact=True)
    d.wait_text("分享給Ming", timeout=8)
    d.wait(lambda n: n.desc == "對方的名字", 5, "對方的名字")
    d.time.sleep(0.4)
    # 有「上次…記住的」小字時，標了名字的是外框，字在裡面的輸入框
    d.check("再打開分享：記住了對方的名字 Mingo", any(e.text == "Mingo" for e in d.edits()), [e.text for e in d.edits()])
    d.tap_text("取消", exact=True)

    # 另一支手機：本來就有 Mingo、Bob 兩個人
    s = S.Seed(t)
    for who, amt in (("Mingo", 100), ("Bob", 200)):
        s.expense(-5, amt, S.C_SHOP, note="x" + who, reimb=1, reimb_amount=amt, items=[S.reimb_item(who, amt)])
    d.fresh(s.json())
    code = share_code("Ming", "Amy", s.day(0), [
        ("m2:1:0:0", 0, s.day(-3), "dinner", "", "餐飲", "晚餐", 450),
        ("m2:2:0:1", 1, s.day(-2), "brunch", "", "餐飲", "早餐", 200),
    ])
    share_send(code)
    d.wait_text("匯入Ming分享的帳", timeout=10)
    d.time.sleep(1)
    ns = d.shot("匯入：我是哪一個、Ming 要記成誰")
    d.check("我是哪一個：訊息裡是「Ming」和「Amy」", d.has(ns, "訊息裡是「Ming」和「Amy」，我是哪一個？", True), [n.text for n in ns if n.text][:30])
    d.check("Ming 要記成誰：填好 Ming、這邊沒有這個人寫「新的人」",
            d.has(ns, "Ming要記成誰？", True) and d.has(ns, "新的人：會新增「Ming」", True), [n.text for n in ns if n.text][:30])
    chips = [n for n in ns if n.text == "Mingo" and not n.cls.endswith("EditText")]
    d.check("下面列名字有一樣字的現有的人：Mingo（Bob 不列）", bool(chips) and not d.has(ns, "Bob", True), [n.text for n in ns if n.text][:30])
    if chips:
        d.tap(chips[0])
        d.time.sleep(0.6)
        ns = d.shot("點 Mingo")
        d.check("點 Mingo：記成現有的人，寫「已經有這個人」",
                any(e.text == "Mingo" for e in d.edits()) and d.has(ns, "已經有這個人，會跟以前的帳放在一起", True), [n.text for n in ns if n.text][:30])
        d.check("段落跟著改：我欠Mingo、Mingo欠我",
                d.has(ns, "我欠Mingo（記成欠款支出，不從帳戶扣）", True) and d.has(ns, "Mingo欠我（記成報銷：當時是你付的）", True), [n.text for n in ns if n.text][:30])
    # 選錯人：我其實是 Ming
    me = [n for n in d.nodes() if n.text == "Ming" and not n.cls.endswith("EditText")]
    d.check("我是哪一個有 Ming 可以點", bool(me), [n.text for n in d.nodes() if n.text][:30])
    if me:
        d.tap(me[0])
        d.time.sleep(0.8)
        ns = d.shot("我是 Ming：欠我／我欠對調")
        d.check("換成我是 Ming：對方變 Amy，dinner 變成 Amy欠我、brunch 變成我欠Amy",
                any(e.text == "Amy" for e in d.edits()) and d.has(ns, "Amy要記成誰？", True)
                and d.has(ns, "我欠Amy（記成欠款支出，不從帳戶扣）", True) and d.has(ns, "Amy欠我（記成報銷：當時是你付的）", True),
                [n.text for n in ns if n.text][:30])
    d.tap_text("分類：餐飲・晚餐 ›", exact=True)
    try:
        d.wait_text("選擇分類", timeout=6)
    except TimeoutError:
        d.check("點分類跳出選擇分類", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.time.sleep(0.5)
    d.shot("選擇分類（有圖示）")
    d.tap_text("午餐", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("選了午餐")
    d.check("選了午餐：寫「分類：餐飲・午餐 ›」", d.has(ns, "分類：餐飲・午餐 ›", True), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text.startswith("匯入 ") and n.text.endswith(" 筆"), 5, "匯入 N 筆"))
    try:
        f.person_page()
    except TimeoutError:
        d.check("匯入好了到 Amy 的頁面", False, [n.text for n in d.nodes() if n.text][:25])
        return
    ns = d.shot("匯入好了：Amy 的頁面")
    d.check("Amy 的頁面：Amy 欠我 450（午餐）、我欠 Amy 200，淨額 Amy還欠你 $250", d.has(ns, "Amy還欠你 $250", True), [n.text for n in ns if n.text][:30])


@case(D, "欠款分享記住對方記成誰：匯入時把 Ming 記成 Mingo 一次，下次匯入 Ming 的帳直接填好 Mingo、寫「上次 Ming 記成 Mingo」；分享給 Mingo 時對方叫什麼自動帶 Ming、寫「上次分享或匯入時記住的」", visual=True)
def t_debt_share_alias():
    # 使用者 12/24（草圖 ci-out/share_alias.png）
    t = f.today()
    s = S.Seed(t)
    for who, amt in (("Mingo", 100), ("Bob", 200)):
        s.expense(-5, amt, S.C_SHOP, note="x" + who, reimb=1, reimb_amount=amt, items=[S.reimb_item(who, amt)])
    d.fresh(s.json())
    share_send(share_code("Ming", "Amy", s.day(0), [("al:1:0:0", 0, s.day(-3), "dinner", "", "餐飲", "晚餐", 450)]))
    d.wait_text("匯入Ming分享的帳", timeout=10)
    d.time.sleep(1)
    ns = d.shot("第一次匯入 Ming 的帳")
    d.check("第一次：填 Ming、寫「新的人」", any(e.text == "Ming" for e in d.edits()) and d.has(ns, "新的人：會新增「Ming」", True),
            [n.text for n in ns if n.text][:30])
    chips = [n for n in ns if n.text == "Mingo" and not n.cls.endswith("EditText")]
    if not chips:
        d.check("下面列出 Mingo", False, [n.text for n in ns if n.text][:30])
        return
    d.tap(chips[0])
    d.time.sleep(0.6)
    ns = d.shot("點 Mingo")
    d.check("點 Mingo：寫「已經有這個人，會跟以前的帳放在一起」（還沒記過，不寫上次）",
            d.has(ns, "已經有這個人，會跟以前的帳放在一起", True) and not any("上次" in n.text for n in ns), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text == "匯入 1 筆", 5, "匯入 1 筆"))
    try:
        f.person_page()
    except TimeoutError:
        d.check("匯入好了到 Mingo 的頁面", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.time.sleep(2.5)

    # 第二次：Ming 又分享了一筆
    share_send(share_code("Ming", "Amy", s.day(0), [("al:2:0:0", 0, s.day(-1), "taxi", "", "交通", "", 300)]))
    d.wait_text("匯入Ming分享的帳", timeout=10)
    d.time.sleep(1)
    ns = d.shot("第二次匯入 Ming 的帳：直接填好 Mingo")
    d.check("第二次：直接填好 Mingo", any(e.text == "Mingo" for e in d.edits()), [e.text for e in d.edits()])
    d.check("寫「已經有這個人（上次 Ming 記成 Mingo）」", d.has(ns, "已經有這個人（上次 Ming 記成 Mingo）", True), [n.text for n in ns if n.text][:30])
    d.check("段落是「我欠Mingo」", d.has(ns, "我欠Mingo（記成欠款支出，不從帳戶扣）", True), [n.text for n in ns if n.text][:30])
    d.back()
    d.time.sleep(1.2)

    # 分享給 Mingo：對方叫什麼自動帶 Ming
    try:
        d.wait_text("別人欠我", timeout=8)
    except TimeoutError:
        f.open_reimb_home()
    f.tap_person("Mingo")
    f.person_page()
    d.tap_text("分享", exact=True)
    d.wait_text("分享給Mingo", timeout=8)
    d.time.sleep(0.5)
    other = d.wait(lambda n: n.desc == "對方的名字", 5, "對方的名字")
    ns = d.shot("分享給 Mingo：對方叫什麼帶 Ming")
    d.check("分享給 Mingo：對方叫什麼自動帶 Ming", any(e.text == "Ming" for e in d.edits()), [e.text for e in d.edits()])
    d.check("寫「上次分享或匯入時記住的」", d.has(ns, "上次分享或匯入時記住的", True), [n.text for n in ns if n.text][:30])
    d.fill(other, "Mingming")
    d.time.sleep(0.5)
    ns = d.shot("改了名字：小字不見")
    d.check("改了名字：小字不見", not d.has(ns, "上次分享或匯入時記住的", True), [n.text for n in ns if n.text][:30])
    d.tap_text("取消", exact=True)


@case(D, "欠款分享匯入時「好像記過了」放寬：日期差 3 天內、金額差一點（5% 或 $10 內）也算、別本帳本記過的也算，提醒寫記了哪天多少、在哪一本；點提醒看那一筆，可以選不是同一筆要匯入、是同一筆不匯入", visual=True)
def t_debt_share_looks():
    # 使用者 12/24：放寬到 3 天、金額差一點、所有帳本
    t = f.today()
    s = S.Seed(t, extra_books=1)
    # 目前帳本：前 3 天欠 Ming 455（對方寫 450）
    a = s.expense(-3, 455, S.C_FOOD, acc=None, note="dinner")
    a.update(debtItems=[dict(who="Ming", amount=455, units=0, done=False, pays=[])], debtSelf=0)
    # 別本帳本（帳本02）：前 1 天幫 Ming 付了 300（他要還我）
    b = s.expense(-1, 300, S.C_PLAY, note="movie", reimb=1, reimb_amount=300, items=[S.reimb_item("Ming", 300)])
    b.update(bookId=700)
    d.fresh(s.json())
    share_send(share_code("Ming", "Amy", s.day(0), [
        ("lk:1:0:0", 0, s.day(0), "dinner", "", "餐飲", "晚餐", 450),
        ("lk:2:0:1", 1, s.day(-2), "movie", "", "娛樂", "", 300),
        ("lk:3:0:0", 0, s.day(-1), "taxi", "", "交通", "", 480),
    ]))
    d.wait_text("匯入Ming分享的帳", timeout=10)
    d.time.sleep(1)
    ns = d.shot("好像記過了：放寬")
    texts = [n.text for n in ns if n.text]
    d.check("dinner 450：前 3 天記了 455，算記過（日期差 3 天、金額差 $5）",
            any(x.startswith("好像記過了：") and "記了 $455" in x and "帳本02" not in x for x in texts), texts[:30])
    d.check("movie 300：記在別本帳本，寫「在「帳本02」帳本」",
            any(x.startswith("好像記過了：") and "記了 $300（在「帳本02」帳本）" in x for x in texts), texts[:30])
    d.check("taxi 480 沒記過：照樣勾，按鈕寫「匯入 1 筆」", d.has(ns, "匯入 1 筆", True), texts[:30])

    # 點提醒看那一筆（使用者 12/24，草圖 ci-out/looks_view.png）
    d.tap(d.wait(lambda n: n.text.startswith("好像記過了：") and "記了 $455" in n.text, 5, "dinner 的好像記過了"))
    try:
        d.wait_text("你記過的這一筆", timeout=6)
    except TimeoutError:
        d.check("點好像記過了跳出「你記過的這一筆」", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.time.sleep(0.6)
    ns = d.shot("你記過的這一筆：dinner")
    texts = [n.text for n in ns if n.text]
    d.check("寫欠誰 Ming $455（還沒還）、帳戶不從帳戶扣、對照對方寫的 dinner $450",
            d.has(ns, "Ming $455（還沒還）", True) and d.has(ns, "不從帳戶扣（欠款）", True)
            and any(x.startswith("對方寫的：") and x.endswith("dinner $450") for x in texts) and not any("帳本02" in x for x in texts), texts[:30])
    d.tap_text("不是同一筆，要匯入", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("不是同一筆：勾起來")
    d.check("按「不是同一筆，要匯入」：dinner 勾起來，按鈕寫「匯入 2 筆」", d.has(ns, "匯入 2 筆", True), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text.startswith("好像記過了：") and "帳本02" in n.text, 5, "movie 的好像記過了"))
    d.wait_text("你記過的這一筆", timeout=6)
    d.time.sleep(0.6)
    ns = d.shot("你記過的這一筆：別本帳本")
    d.check("別本帳本的：寫「在「帳本02」帳本」、誰欠我 Ming $300（還沒收）",
            d.has(ns, "在「帳本02」帳本", True) and d.has(ns, "誰欠我", True) and d.has(ns, "Ming $300（還沒收）", True), [n.text for n in ns if n.text][:30])
    d.tap_text("是同一筆，不匯入", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("是同一筆：維持不勾")
    d.check("按「是同一筆，不匯入」：關掉、還是「匯入 2 筆」", not d.has(ns, "你記過的這一筆", True) and d.has(ns, "匯入 2 筆", True), [n.text for n in ns if n.text][:30])



@case(D, "多筆一起改：搜尋按右上「多選」勾 3 筆改分類（可以復原）、支出收入混在一起不能改分類（紅字）；明細長按一筆開始多選，下面換成改分類、改帳戶、改日期、更多，一起加標籤（在更多裡）、一起刪除（可以復原）", visual=True)
def t_multi_edit():
    # 使用者 12/25（草圖 ci-out/multi_edit.png）
    t = f.today()
    s = S.Seed(t)
    s.expense(0, 65, S.C_BREAKFAST, note="coffee1")
    s.expense(0, 120, S.C_LUNCH, note="coffee2")
    s.expense(0, 480, S.C_FOOD, note="coffee3")
    s.expense(0, 15, S.C_TRAFFIC, note="bus")
    s.income(0, 1000, note="coffee job")
    d.fresh(s.json())
    f.tab("統計")
    d.time.sleep(1.5)
    d.tap(d.wait(lambda n: n.text.startswith("搜尋記錄"), 8, "搜尋記錄"))
    d.time.sleep(1.2)
    d.fill(d.edits()[0], "coffee")
    d.hide_ime()
    d.time.sleep(1)
    d.tap_text("多選", exact=True)
    d.time.sleep(0.6)
    for k in ("coffee1", "coffee2", "coffee3"):
        d.tap(d.wait(lambda n, k=k: n.text == k, 5, k))
    ns = d.shot("搜尋：多選 3 筆")
    d.check("勾了 3 筆：上面寫「已選 3 筆」，下面有改分類、改帳戶、改日期、更多…",
            d.has(ns, "已選 3 筆", True) and all(d.has(ns, x, True) for x in ("改分類", "改帳戶", "改日期", "更多…")), [n.text for n in ns if n.text][:30])
    d.tap_text("改分類", exact=True)
    try:
        d.wait_text("3 筆改成哪個分類", timeout=6)
    except TimeoutError:
        d.check("點改分類跳出「3 筆改成哪個分類」", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.time.sleep(0.5)
    d.shot("3 筆改成哪個分類")
    d.tap_text("交通", exact=True)
    d.time.sleep(0.4)
    ns = d.nodes()
    msg = d.has(ns, "已把 3 筆改成「交通」", True)
    undo = next((n for n in ns if n.text == "復原"), None)
    # 提示很快就收起來：先按復原再截圖
    if undo:
        d.tap(undo, settle=0.2)
    d.check("改好提示「已把 3 筆改成「交通」」、結束多選", msg and not d.has(ns, "已選 3 筆", True), [n.text for n in ns if n.text][:30])
    d.check("3 筆都變成交通", sum(1 for n in ns if n.text == "交通") >= 3, [n.text for n in ns if n.text][:30])
    if undo:
        d.time.sleep(1)
        ns = d.shot("復原")
        d.check("按復原：分類改回來（有早餐、午餐）", any("早餐" in n.text for n in ns) and any("午餐" in n.text for n in ns), [n.text for n in ns if n.text][:30])
    # 支出收入混在一起
    d.tap_text("多選", exact=True)
    d.time.sleep(0.5)
    d.tap(d.wait(lambda n: n.text == "coffee1", 5, "coffee1"))
    d.tap(d.wait(lambda n: n.text == "coffee job", 5, "coffee job"))
    d.tap_text("改分類", exact=True)
    d.time.sleep(0.6)
    ns = d.shot("支出收入混在一起")
    d.check("支出收入混在一起：紅字「選的有支出也有收入（或轉帳），請只選一種再改分類」",
            d.has(ns, "選的有支出也有收入（或轉帳），請只選一種再改分類", True) and not d.has(ns, "2 筆改成哪個分類", True), [n.text for n in ns if n.text][:30])
    d.tap_text("取消", exact=True)
    d.time.sleep(0.4)
    d.back()
    d.time.sleep(1)

    # 明細：長按開始多選
    f.tab("明細")
    d.time.sleep(1.2)
    row = d.wait(lambda n: n.text == "coffee2", 8, "coffee2")
    d.swipe(row.cx, row.cy, row.cx, row.cy, 900)
    d.time.sleep(0.8)
    ns = d.shot("明細長按 coffee2")
    d.check("長按一筆：開始多選、那筆勾好（已選 1 筆），下面換成改分類那一排（沒有導覽列）",
            d.has(ns, "已選 1 筆", True) and d.has(ns, "改分類", True) and not d.has(ns, "帳戶", True), [n.text for n in ns if n.text][:30])
    d.tap(d.wait(lambda n: n.text == "coffee3", 5, "coffee3"))
    d.time.sleep(0.4)
    d.tap_text("更多…", exact=True)
    d.wait_text("更多（選了 2 筆）", timeout=6)
    d.tap_text("改標籤", exact=True)
    try:
        d.wait_text("標籤（選了 2 筆）", timeout=6)
    except TimeoutError:
        d.check("點標籤跳出「標籤（選了 2 筆）」", False, [n.text for n in d.nodes() if n.text][:25])
        return
    d.fill(d.wait(lambda n: n.desc == "新的標籤", 5, "新的標籤"), "trip")
    d.hide_ime()
    d.tap_text("加上", exact=True)
    d.time.sleep(0.4)
    ns = d.nodes()
    d.check("一起加標籤：提示「已把 2 筆加上「#trip」」、導覽列回來", d.has(ns, "已把 2 筆加上「#trip」", True) and d.has(ns, "帳戶", True), [n.text for n in ns if n.text][:30])
    # 一起刪除、復原
    d.time.sleep(4)
    row = d.wait(lambda n: n.text == "bus", 8, "bus")
    d.swipe(row.cx, row.cy, row.cx, row.cy, 900)
    d.time.sleep(0.8)
    # coffee1 在最下面，往下捲才看得到
    d.scroll_down(1)
    d.time.sleep(0.6)
    d.tap(d.wait(lambda n: n.text == "coffee1", 5, "coffee1"))
    d.tap_text("更多…", exact=True)
    d.wait_text("更多（選了 2 筆）", timeout=6)
    d.time.sleep(0.4)
    d.shot("更多")
    d.tap_text("刪除", exact=True)
    d.wait_text("刪除 2 筆？", timeout=6)
    d.tap_text("刪除", exact=True, lowest=True)
    d.time.sleep(0.4)
    ns = d.nodes()
    undo = next((n for n in ns if n.text == "復原"), None)
    if undo:
        d.tap(undo, settle=0.2)
    d.check("一起刪除：提示「已刪除 2 筆」、coffee1 和 bus 不見了", d.has(ns, "已刪除 2 筆", True) and not d.has(ns, "coffee1", True) and not d.has(ns, "bus", True),
            [n.text for n in ns if n.text][:30])
    if undo:
        d.time.sleep(1)
        ns = d.shot("刪除後復原")
        # coffee1 在畫面下面看不到：看本月支出回到 $680（65＋120＋480＋15）
        d.check("按復原：bus 回來了、本月支出回到 $680", d.has(ns, "$680", True) and d.has(ns, "bus", True), [n.text for n in ns if n.text][:30])


# ───────────────────────── 轉方向不取消正在做的事（使用者 12/25） ─────────────────────────
def rot_check(name, title, words=(), exact=False):
    """視窗開著時轉成橫的、再轉回直的：標題和填的內容（words）都要還在"""
    for on, label in ((True, "橫的"), (False, "直的")):
        land(on)
        ns = d.shot(f"{name}：轉成{label}")
        seen = [n.text for n in ns if n.text]
        d.check(f"{name}：轉成{label}，視窗「{title}」還開著", d.has(ns, title, exact), seen[:30])
        for w in words:
            d.check(f"{name}：轉成{label}，填的「{w}」還在", any(w in x for x in seen), seen[:30])


@case(D, "轉方向不取消開著的視窗：明細多選打到一半的標籤、首頁預購延後選日期、統計趨勢的自訂期間、投資帳戶填到一半的買進，轉成橫的再轉回來，視窗和填的內容都還在，還能照常完成", visual=True)
def t_rotate_dialogs():
    import json
    s = empty_seed(invest=True)
    s.expense(0, 120, S.C_LUNCH, note="lunch1")
    o = json.loads(s.json())
    o["preorders"] = [dict(id=950, bookId=S.BOOK, amount=2980, categoryId=S.C_3C, accountId=S.CASH, day=s.day(0), note="headphone",
                           shop="", tags=[], created=s.day(-10), status=0, txnId=0, doneDay=0)]
    o["nextId"] = max(o.get("nextId", 1), 1000)
    d.fresh(json.dumps(o, ensure_ascii=False))
    try:
        # 明細多選 → 更多 → 改標籤，打到一半
        row = d.wait(lambda n: n.text == "lunch1", 10, "lunch1")
        d.swipe(row.cx, row.cy, row.cx, row.cy, 900)
        d.time.sleep(0.8)
        d.tap_text("更多…", exact=True)
        d.tap_text("改標籤", exact=True)
        d.wait_text("標籤（選了 1 筆）", timeout=8)
        d.fill(d.wait(lambda n: n.desc == "新的標籤", 5, "新的標籤"), "trip")
        d.hide_ime()
        rot_check("多選改標籤", "標籤（選了 1 筆）", ["trip"])
        d.tap_text("加上", exact=True)
        d.time.sleep(1.2)
        ns = d.shot("加上標籤")
        d.check("轉回來按加上：lunch1 有 #trip", any("#trip" in n.text for n in ns), [n.text for n in ns if n.text][:30])
        # 首頁提醒：預購延後
        home_open("預購")
        d.tap_text("延後", exact=True)
        d.wait_text("headphone 延後到哪一天", timeout=8)
        rot_check("預購延後", "headphone 延後到哪一天")
        d.tap_text("取消", exact=True)
        d.time.sleep(0.8)
        # 統計趨勢：自訂期間
        f.tab("統計")
        d.time.sleep(1)
        d.tap_text("趨勢", exact=True)
        d.time.sleep(1)
        d.tap_text("自訂", exact=True)
        d.wait_text("自訂期間", timeout=8)
        rot_check("趨勢自訂期間", "自訂期間")
        d.back()
        d.time.sleep(0.8)
        # 投資帳戶：買進填到一半（視窗是從清單裡的一列打開的）
        open_account("測試證券")
        d.tap_text("買進", exact=True)
        d.time.sleep(1.2)
        fill_dialog(["0050", "ETF50"])
        rot_check("買進", "0050", ["ETF50"])
    finally:
        land(False)


@case(D, "轉方向不取消打到一半的內容：記一筆備註打到一半轉方向可以接著打；橫拿時新增目標填到一半、旁邊開著記一筆，轉成直的按返回先關記一筆，新增目標填的名稱還在", visual=True)
def t_rotate_typing():
    d.fresh(land_seed())
    try:
        f.open_add()
        d.tap_text("備註（選填）", exact=True)
        d.time.sleep(1)
        d.type_text("abc")
        land(True)
        d.shot("備註打 abc 後轉成橫的")
        land(False)
        # 不再點備註，直接接著打
        d.type_text("def")
        ns = d.shot("轉回來直接接著打")
        d.check("轉方向後不用重新點備註，接著打變成 abcdef", d.has(ns, "abcdef"), [n.text for n in ns if n.text][:20])
        d.hide_ime()
        # 正在打備註時，第一次返回只是離開備註
        for _ in range(3):
            if d.has(d.nodes(), "不儲存", True):
                d.tap_text("不儲存", exact=True)
                d.time.sleep(1)
                break
            d.back()
        # 橫拿：新增目標填到一半，旁邊開記一筆
        f.me_page("存錢目標")
        d.tap_text("＋ 新增目標", exact=True)
        d.wait_text("目標金額", timeout=10)
        d.fill(next(n for n in d.edits() if not d.is_amount(n)), "Japan")
        d.hide_ime()
        land(True)
        ns = d.shot("新增目標：轉成橫的")
        d.check("新增目標：轉成橫的，名稱 Japan 還在", d.has(ns, "Japan"), [n.text for n in ns if n.text][:20])
        d.tap(rail(ns, "記一筆"))
        d.wait_text("備註（選填）", timeout=15)
        d.time.sleep(1.2)
        d.shot("旁邊開著記一筆")
        land(False)
        ns = d.shot("轉成直的：記一筆蓋在上面")
        d.check("轉成直的：看到記一筆，底下的新增目標被蓋住", d.has(ns, "備註（選填）") and not d.has(ns, "Japan"), [n.text for n in ns if n.text][:30])
        d.back()
        d.time.sleep(1.5)
        ns = d.shot("返回：回到新增目標")
        d.check("按返回先關記一筆，回到新增目標、名稱 Japan 還在", d.has(ns, "新增目標", True) and d.has(ns, "Japan"), [n.text for n in ns if n.text][:20])
    finally:
        land(False)


@case(D, "投資帳戶放現金：編輯帳戶打開「帳戶裡可以放現金」選美金填 500，總值＝持股市值＋現金；買美股預設用帳戶裡的現金並扣掉，不夠時紅字提醒還是可以記；存入現金會開轉帳、更新現金可以改", visual=True)
def t_invest_cash():
    d.fresh(empty_seed(invest=True, usd=True).json())
    open_account("測試證券")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    d.time.sleep(1)
    scroll_to("帳戶裡可以放現金")
    d.swipe(540, 1400, 540, 1100, 500)
    d.time.sleep(0.8)
    ns = d.shot("編輯帳戶：還沒打開")
    lab = d.first(ns, "帳戶裡可以放現金", True)
    w, _ = d._screen()
    d.sh(f"input tap {int(w * 0.80)} {lab.cy}")
    d.time.sleep(1)
    d.check("打開後出現現金的幣別", d.has(d.nodes(), "現金的幣別", True) or scroll_to("現金的幣別"))
    d.tap_text("美金 US$", exact=True)
    d.time.sleep(0.8)
    scroll_to("現在有多少現金")
    d.fill(d.edits()[-1], "500")
    d.hide_ime()
    d.shot("選美金、填 500")
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("打開現金之後")
    d.check("現金 US$500.00（約 NT$15,750）", d.has(ns, "US$500.00（約 NT$15,750）", True), [n.text for n in ns if "$" in n.text][:12])
    d.check("帳戶總值 NT$15,750、自動算：持股市值＋現金", d.has(ns, "NT$15,750", True) and d.has(ns, "自動算：持股市值＋現金", True), [n.text for n in ns if "$" in n.text][:12])
    # 用現金買 2 股 @100、手續費 1.5
    d.tap_text("買進", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("買進：市場預設美股")
    d.check("市場預設美股：單價（USD）", d.has(ns, "單價（USD）"), [n.text for n in ns if "單價" in n.text])
    fill_dialog(["VOO", None, "2", "100", None, "1.5"])
    _reach_cash_chips()
    d.scroll_down(1)
    d.time.sleep(0.6)
    ns = d.shot("付款帳戶預設是現金")
    d.check("付款帳戶預設「測試證券 的現金」、買完剩 US$298.50", d.has(ns, "測試證券 的現金", True) and d.has(ns, "買完剩 US$298.50", True), [n.text for n in ns if n.text][-14:])
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("用現金買進之後")
    d.check("現金剩 US$298.50", any(n.text.startswith("US$298.50") for n in ns), [n.text for n in ns if "$" in n.text][:12])
    d.check("帳戶總值 NT$15,703（6,300＋9,403）", d.has(ns, "NT$15,703", True), [n.text for n in ns if "$" in n.text][:12])
    # 現金不夠：紅字提醒，還是可以記
    d.tap_text("買進", exact=True)
    d.time.sleep(1.5)
    fill_dialog(["VT", None, "4", "100"])
    _reach_cash_chips()
    d.scroll_down(1)
    d.time.sleep(0.6)
    ns = d.shot("現金不夠的提醒")
    d.check("提醒「現金不夠，買完會變成 -US$101.50」", any("現金不夠" in n.text and "101.50" in n.text for n in ns), [n.text for n in ns if n.text][-14:])
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("還是記得進去")
    d.check("記進去了，現金變成負的 101.50", any("101.50" in n.text and "約" in n.text for n in ns) and d.has(ns, "VT", True), [n.text for n in ns if "$" in n.text][:12])
    # 存入現金：開轉帳，轉到這個帳戶
    f.chip_scroll("存入現金", "買進")
    d.wait_text("轉到", timeout=10)
    d.time.sleep(1)
    ns = d.shot("存入現金：轉帳")
    d.check("轉到是測試證券，有收到的外幣那一格", any("測試證券" in n.text for n in ns) and d.has(ns, "收到"), [n.text for n in ns if n.text][:24])
    d.tap(next(n for n in d.nodes() if n.desc == "關閉"))
    d.wait_text("帳戶總值", timeout=15)
    d.time.sleep(1)
    # 更新現金：改成實際的 300
    f.chip_scroll("更新現金", "買進")
    d.wait_text("實際的現金", timeout=10)
    f.keypad("300")
    d.shot("更新現金")
    d.tap(max((n for n in d.nodes() if n.text == "更新"), key=lambda n: n.cy))
    d.time.sleep(1.5)
    ns = d.shot("更新現金之後")
    d.check("現金變成 US$300.00", any(n.text.startswith("US$300.00") for n in ns), [n.text for n in ns if "$" in n.text][:12])
    d.scroll_down(2)
    ns = d.shot("往下滑看現金的進出")
    d.check("用現金買的列成「買進股票」", d.has(ns, "買進股票", True), [n.text for n in ns if n.text][:30])
    acc_tab()
    ns = d.shot("帳戶分頁")
    d.check("帳戶分頁寫「現金 US$300.00」", d.has(ns, "現金 US$300.00", True), [n.text for n in ns if "$" in n.text][:16])
    exp, inc = home_values()
    # 種子資料的美元帳戶本來就有一筆消費 US$12.50（NT$394）
    d.check("本月支出只有原本的 NT$394、收入 0（買股票、更新現金不算收支）", exp == "NT$394" and inc == "NT$0", (exp, inc))


@case(D, "一次收款勾了 3 筆，紀錄、明細、帳戶明細都只列一列；展開看是哪幾筆，可以整次刪掉再復原", visual=True)
def t_one_receive_one_row():
    s = empty_seed()
    for off, amt, note in ((-6, 800, "party"), (-4, 400, "movie"), (-3, 300, "drinks")):
        s.expense(off, amt, S.C_FOOD, note=note, reimb=1, reimb_amount=amt, items=[S.reimb_item("Amy", amt)])
    d.fresh(s.json())
    f.open_reimb_home()
    f.to_receive("Amy")
    f.pick_from_list("測試銀行", anchor="存進哪個帳戶")
    d.tap_text("確認收款", exact=False)
    d.time.sleep(1.5)
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    ns = d.shot("總覽的紀錄")
    d.check("只有一列「Amy 還我」+$1,500，寫 3 筆・測試銀行", sum(1 for n in ns if n.text == "Amy 還我") == 1 and d.has(ns, "+$1,500", True)
            and any(n.text.startswith("3 筆・測試銀行") for n in ns), [n.text for n in ns if n.text][:25])
    d.check("上面有日期標題「今天・…」", any(n.text.startswith("今天・") for n in ns))
    f.open_rec("收款")
    ns = d.shot("展開這次收款")
    d.check("展開後有 party、movie、drinks，都可以點開看；下面有看 Amy 的帳、刪除這次收款", all(d.has(ns, t, True) for t in ("party", "movie", "drinks", "看 Amy 的帳", "刪除這次收款"))
            and sum(1 for n in ns if n.desc == "看這筆帳") == 3, [n.text for n in ns if n.text][:30])
    # 帳戶明細：一列、餘額是這一次之後的
    open_account("測試銀行")
    ns = d.shot("測試銀行明細")
    d.check("帳戶明細只有一列「收款・Amy」+$1,500、餘額 $51,500", sum(1 for n in ns if n.text == "收款・Amy") == 1 and d.has(ns, "+$1,500", True)
            and d.has(ns, "餘額 $51,500", True) and d.has(ns, "3 筆：party、movie、drinks", True), [n.text for n in ns if n.text][:30])
    d.tap_text("收款・Amy", exact=True)
    f.person_page()
    ns = d.shot("點了那一列")
    d.check("打開 Amy 的紀錄，那一次展開著", d.has(ns, "Amy 還我", True) and d.has(ns, "party", True) and d.has(ns, "刪除這次收款", True), [n.text for n in ns if n.text][:30])
    d.tap_text("刪除這次收款", exact=True)
    # 「復原」提示只停 4 秒：馬上找、馬上點，中間不要再做別的事
    d.tap(d.wait(lambda n: n.text == "復原", 8, "復原提示"))
    d.time.sleep(1.5)
    ns = d.shot("刪掉再復原")
    d.check("復原後三筆都回來", d.has(ns, "紀錄 1", True) and d.has(ns, "+$1,500", True), [n.text for n in ns if n.text][:30])
    f.open_rec("收款")
    d.tap_text("刪除這次收款", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("再整次刪掉")
    d.check("提示「已刪除這次收款」，紀錄變成 0、Amy 又欠 $1,500", d.has(ns, "已刪除這次收款", True) and d.has(ns, "紀錄 0", True) and d.has(ns, "$1,500", True), [n.text for n in ns if n.text][:30])
    d.tap_back()
    d.time.sleep(1)
    ns = d.shot("返回")
    d.check("返回回到帳戶明細", d.has(ns, "更新餘額", True), [n.text for n in ns if n.text][:20])


def div_seed():
    """invest_seed 的 0050 改成 40 天前買的（投資成效卡片才畫得出來）：100 股、成本 $10,020"""
    s = empty_seed(invest=True)
    t = s.transfer(-40, 10000, S.CASH, S.INVEST, fee=20, note="買進 0050 100 @ 100.00")
    s.trade(-40, "0050", True, 100, 100, 20, "元大50", txn=t)
    s.price("0050", 0, 100)
    return s


@case(D, "記現金股利：股數自動帶、每股 × 股數算好，扣掉費用後記成收入「股利」；持股、投資成效寫含股利的報酬率；從明細點那筆收入可以前往修改，刪除可以復原", visual=True)
def t_dividend_cash():
    d.fresh(div_seed().json())
    open_account("測試證券")
    ns = d.shot("還沒記股利")
    d.check("沒領過股利就沒有「已領股利」", not d.has(ns, "已領股利"))
    d.tap_text("記股利", exact=True)
    d.wait_text("每股配多少", timeout=10)
    d.time.sleep(0.8)
    d.tap_text("記錄", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("什麼都沒填就按記錄")
    d.check("亮紅提示要填金額，視窗還在", d.has(ns, "請輸入每股配多少，或直接打配息金額", True), [n.text for n in ns if n.text][-20:])
    d.check("股數自動帶 100", "100" in [e.text for e in d.edits()], [e.text for e in d.edits()])
    fill_dialog(["1.2"])
    d.check("配息金額自動算 120", "120" in [e.text for e in d.edits()], [e.text for e in d.edits()])
    fill_dialog([None, None, None, "10"])
    scroll_to("存入哪個帳戶")
    d.swipe(540, 1400, 540, 1150, 500)
    d.time.sleep(0.6)
    f.pick_from_list("測試銀行", anchor="存入哪個帳戶")
    d.time.sleep(0.6)
    ns = d.shot("填好了")
    d.check("實際收到 $110、記成收入「股利」", d.has(ns, "實際收到 $110", True) and any("記成收入「股利」" in n.text for n in ns), [n.text for n in ns if n.text][-14:])
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("記好之後")
    d.check("總覽有「已領股利」+$110", d.has(ns, "已領股利", True) and d.has(ns, "+$110", True), [n.text for n in ns if n.text][:20])
    d.check("投資成效：不含股利 −$20（−0.2%）、含股利 +$90（+0.9%）", d.has(ns, "−$20（−0.2%）", True) and d.has(ns, "含股利", True) and d.has(ns, "+$90（+0.9%）", True), [n.text for n in ns if "$" in n.text][:20])
    scroll_to("買賣與股利記錄")
    d.scroll_down(1)
    d.time.sleep(0.6)
    ns = d.shot("往下捲：持股和記錄")
    d.check("持股寫「已領股利 $110・含股利 +0.9%」", d.has(ns, "已領股利 $110・含股利 +0.9%", True), [n.text for n in ns if n.text][:30])
    d.check("記錄有「息」每股 1.2 × 100 股・扣 10", d.has(ns, "息", True) and d.has(ns, "每股 1.2 × 100 股・扣 10", True), [n.text for n in ns if n.text][:30])
    exp, inc = home_values()
    ns = d.shot("明細")
    d.check("本月收入 $110", inc == "$110", (exp, inc))
    d.tap_text("股利", exact=True)
    d.wait_text("股利的收入", timeout=10)
    d.shot("點那筆收入")
    d.tap_text("前往修改", exact=True)
    d.wait_text("修改股利", timeout=15)
    d.time.sleep(0.8)
    ns = d.shot("修改股利")
    d.check("預填 1.2、100、120、10", [e.text for e in d.edits()][:4] == ["1.2", "100", "120", "10"], [e.text for e in d.edits()])
    fill_dialog([None, None, None, "20"])
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("改成扣 20")
    d.check("已領股利變成 +$100", d.has(ns, "+$100", True), [n.text for n in ns if "$" in n.text][:12])
    # 左滑刪除、復原
    scroll_to("買賣與股利記錄")
    d.scroll_down(1)
    d.time.sleep(0.6)
    f.swipe_row_left(d.wait(lambda n: n.text.startswith("每股 1.2"), 10, "股利那一列"))
    d.time.sleep(0.8)
    if not d.has(d.nodes(), "已刪除這筆股利", True):
        d.tap_text("刪除", exact=True)
    d.tap(d.wait(lambda n: n.text == "復原", 8, "復原提示"))
    d.time.sleep(1.5)
    ns = d.shot("刪除再復原")
    d.check("股利那一列回來了", any(n.text.startswith("每股 1.2") for n in ns), [n.text for n in ns if n.text][:30])
    exp, inc = home_values()
    d.check("收入也回來了 $100", inc == "$100", (exp, inc))


@case(D, "記股票股利：填拿到幾股，預覽 100 股 → 110 股、均價變低；記好後股數變多、成本不變，不算收入", visual=True)
def t_dividend_stock():
    d.fresh(div_seed().json())
    open_account("測試證券")
    scroll_to("元大50 0050")
    d.tap_text("元大50 0050", exact=True)
    d.wait_text("更新現價", timeout=10)
    d.time.sleep(0.8)
    d.tap_text("記股利", exact=True)
    d.wait_text("每股配多少", timeout=10)
    d.tap_text("股票股利", exact=True)
    d.wait_text("拿到幾股", timeout=10)
    d.tap_text("記錄", exact=True)
    d.time.sleep(0.8)
    ns = d.shot("沒填就按記錄")
    d.check("亮紅提示「請輸入拿到幾股」", d.has(ns, "請輸入拿到幾股", True), [n.text for n in ns if n.text][-14:])
    fill_dialog(["10"])
    d.time.sleep(0.6)
    ns = d.shot("拿到 10 股的預覽")
    d.check("100 股 → 110 股，均價 100.20 → 91.09", d.has(ns, "100 股 → 110 股", True) and any("100.20 → 91.09" in n.text for n in ns), [n.text for n in ns if n.text][-14:])
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("記好之後")
    d.check("持股變成 110 股、市值 $11,000", any(n.text.startswith("110 股・均價 91.09") for n in ns) and d.has(ns, "$11,000", True), [n.text for n in ns if n.text][:20])
    scroll_to("+10 股")
    ns = d.shot("這一檔的記錄")
    d.check("記錄有「配」+10 股", d.has(ns, "配", True) and d.has(ns, "+10 股", True), [n.text for n in ns if n.text][:30])
    exp, inc = home_values()
    d.check("不算收入", inc == "$0", (exp, inc))


@case(D, "美股股利：可以放現金的投資帳戶預設存進自己的美金現金，用美金記、扣掉預扣的稅", visual=True)
def t_dividend_usd():
    import json as _json
    s = empty_seed(invest=True, usd=True)
    s.trade(-40, "VOO", True, 10, 100, market="US").update(currency="USD", rate=31.5)
    root = _json.loads(s.json())
    for a in root["accounts"]:
        if a["id"] == S.INVEST:
            a.update(holdCash=True, currency="USD", cashFrom=0)
    d.fresh(_json.dumps(root, ensure_ascii=False))
    open_account("測試證券")
    d.tap_text("記股利", exact=True)
    d.wait_text("每股（USD）", timeout=10)
    d.time.sleep(0.8)
    fill_dialog(["1.7", None, None, "5.1"])
    scroll_to("存入哪個帳戶")
    d.scroll_down(1)
    d.time.sleep(0.6)
    ns = d.shot("填好了")
    d.check("預設存進「測試證券 的現金」", d.has(ns, "測試證券 的現金", True), [n.text for n in ns if n.text][-14:])
    d.check("實際收到 US$11.90（約 NT$375）", d.has(ns, "實際收到 US$11.90（約 NT$375）", True), [n.text for n in ns if n.text][-14:])
    d.tap_text("記錄", exact=True)
    d.time.sleep(1.5)
    ns = d.shot("記好之後")
    d.check("現金變成 US$11.90、已領股利 +NT$375", any(n.text.startswith("US$11.90") for n in ns) and d.has(ns, "+NT$375", True), [n.text for n in ns if "$" in n.text][:16])


@case(D, "明細、日曆、統計、我的捲到最底：最後一行在記一筆的 ＋ 上面，留一點空隙不會被擋住", visual=True)
def t_tab_bottom_space():
    s = empty_seed()
    for i in range(24):
        s.expense(0, 100 + i, S.C_FOOD, note=f"n{i}")
    d.fresh(s.json())

    def bottom(name):
        """一直往上滑到畫面不再動，回傳最下面那段文字和 ＋ 的距離（像素）"""
        last = None
        for _ in range(16):
            d.swipe(540, 1700, 540, 600, 300)
            d.time.sleep(0.5)
            now = [(n.text, n.y1) for n in d.nodes() if n.text]
            if now == last:
                break
            last = now
        ns = d.shot(name)
        fab = d.first(ns, "記一筆", True)
        # 導覽列的字都在 ＋ 的上緣往下 60 像素以後，其他的就是這一頁的內容
        page = [n for n in ns if n.text and n.y1 < fab.y1 + 50]
        low = max(page, key=lambda n: n.y2)
        gap = fab.y1 - low.y2
        d.check(f"{name}：最後一行「{low.text[:12]}」和 ＋ 至少隔 50 像素", gap >= 50, gap)

    d.wait_text("本月支出", timeout=20)
    f.tab("日曆")
    d.time.sleep(1.5)
    bottom("日曆最底")
    for _ in range(12):       # 切換明細／日曆的按鈕在最上面
        d.swipe(540, 700, 540, 1700, 200)
    f.tab("明細")
    d.time.sleep(1)
    bottom("明細最底")
    f.tab("統計")
    d.time.sleep(1.5)
    bottom("統計最底")
    f.tab("我的")
    d.time.sleep(1)
    bottom("我的最底")


@case(D, "紀錄展開後點底下的一筆：跳視窗看那筆帳（內容、誰欠、這次收款），可以改收款、刪這筆收款、修改這筆帳", visual=True)
def t_rec_bill_dialog():
    s = empty_seed()
    t = s.expense(-6, 1200, S.C_FOOD, note="party", time=1170, reimb=1, reimb_amount=800, items=[S.reimb_item("Amy", 800)])
    t["shop"] = "shopA"
    s.expense(-4, 400, S.C_FOOD, note="movie", reimb=1, reimb_amount=400, items=[S.reimb_item("Amy", 400)])
    d.fresh(s.json())
    f.open_reimb_home()
    f.to_receive("Amy")
    f.pick_from_list("測試銀行", anchor="存進哪個帳戶")
    d.tap_text("確認收款", exact=False)
    d.time.sleep(1.5)
    d.tap_text("紀錄", exact=True)
    d.time.sleep(1)
    f.open_rec("收款")
    d.shot("展開這次收款（右邊沒有三個點）")
    f.rec_bill("party")
    ns = d.shot("這一筆帳")
    tx = [n.text for n in ns if n.text]
    d.check("有日期時間、店家、帳戶、自己付 $400、備註", any(x.endswith(" 19:30") for x in tx) and all(d.has(ns, t, True) for t in ("shopA", "現金", "自己付", "$400")), tx[:40])
    d.check("誰欠這一筆：Amy $800 已收齊", all(d.has(ns, t, True) for t in ("誰欠這一筆", "Amy $800", "已收齊")), tx[:40])
    d.check("這次收款：測試銀行、+$800，下面有修改、刪除這筆收款", all(d.has(ns, t, True) for t in ("這次收款", "+$800", "修改這筆收款", "刪除這筆收款", "修改這筆帳", "關閉")), tx[:40])
    d.sh("settings put system accelerometer_rotation 0")
    d.sh("settings put system user_rotation 1")
    d.time.sleep(2.5)
    ns = d.shot("轉成橫向")
    d.check("轉成橫向視窗還在", d.has(ns, "這一筆帳", True), [n.text for n in ns if n.text][:20])
    d.sh("settings put system user_rotation 0")
    d.time.sleep(2.5)
    d.tap_text("修改這筆收款", exact=True)
    d.wait_text("修改收款", timeout=8)
    d.shot("修改收款")
    d.tap_text("取消", exact=True)
    d.time.sleep(0.8)
    f.rec_bill("party")
    d.tap_text("修改這筆帳", exact=True)
    f.edit_open()
    ns = d.shot("打開那筆帳")
    d.check("打開那筆帳的修改畫面（shopA）", d.has(ns, "shopA", False), [n.text for n in ns if n.text][:20])
    d.tap_back()
    d.time.sleep(1.2)
    ns = d.shot("返回")
    d.check("返回回到紀錄，那一次還展開著", d.has(ns, "刪除這次收款", True), [n.text for n in ns if n.text][:20])
    f.rec_bill("movie")
    d.tap_text("刪除這筆收款", exact=True)
    d.time.sleep(1)
    ns = d.shot("刪掉 movie 那筆收款")
    d.check("只刪那一筆：剩 +$800，別人欠我 $400", d.has(ns, "+$800", True) and d.has(ns, "$400", True) and not d.has(ns, "這一筆帳", True), [n.text for n in ns if n.text][:25])


def emoji_box():
    """選圖示「圖示」頁最下面自己輸入表情符號的那一格"""
    e = [n for n in d.nodes() if n.cls.endswith("EditText")]
    return max(e, key=lambda n: n.cy) if e else None


@case(D, "選圖示的視窗：表情符號只收一個（打文字亮紅框、不能完成），取消不改；文字頁沒改就切走會還原；存錢目標、帳本也是同一個視窗", visual=True)
def t_icon_picker():
    # 使用者 12/28：圖示的東西都收進點圖示的視窗；草圖 acc_edit3.png、acc_edit4.png
    import json as _json
    root = _json.loads(f.base_seed())
    for a in root["accounts"]:
        if a["id"] == S.BANK:
            a["emoji"] = "🍜"
    d.fresh(_json.dumps(root, ensure_ascii=False))
    open_account("測試銀行")
    d.tap_text("編輯", exact=True)
    d.wait_text("編輯帳戶", timeout=10)
    d.time.sleep(0.6)
    d.shot("編輯帳戶（圖示右下角有小鉛筆）")
    icon_open()
    d.shot("點圖示：以前選的表情符號帶在輸入格")
    b = emoji_box()
    d.check("輸入格帶著原本的 🍜", b is not None and b.text == "🍜", b.text if b else None)
    # 複製貼上一次＝兩個表情符號
    d.tap(b)
    d.time.sleep(0.8)
    d.sh("input keycombination 113 29")
    d.sh("input keycombination 113 31")
    d.sh("input keyevent 123")
    d.sh("input keycombination 113 50")
    d.time.sleep(0.8)
    b = emoji_box()
    d.check("再貼上一個：還是只有一個", b is not None and b.text == "🍜", b.text if b else None)
    d.type_text("ab")
    d.time.sleep(0.6)
    ns = d.shot("打了文字")
    d.check("打文字：紅框寫「請輸入一個表情符號，或清空改選圖片」", d.has(ns, "請輸入一個表情符號，或清空改選圖片", True), [n.text for n in ns if n.text][:20])
    d.tap_text("完成", exact=True, lowest=True)
    d.time.sleep(0.8)
    d.check("這時按完成不會關掉", d.has(d.nodes(), "選了先在這裡看樣子", True))
    d.select_all_delete()
    d.time.sleep(0.6)
    ns = d.shot("清空")
    d.check("清空：紅框不見，回到內建圖片", not d.has(ns, "請輸入一個表情符號，或清空改選圖片", True))
    d.tap_text("取消", exact=True, lowest=True)
    d.time.sleep(1)
    icon_open()
    b = emoji_box()
    d.check("按取消：什麼都沒改，還是 🍜", b is not None and b.text == "🍜", b.text if b else None)
    # 文字頁：先帶名稱前兩個字看樣子，沒改就切走會還原
    icon_tab("文字")
    ns = d.shot("切到文字：先帶「測試」")
    d.check("文字頁先帶名稱的前兩個字", any(e.text == "測試" for e in d.edits()), [e.text for e in d.edits()])
    icon_tab("圖示")
    b = emoji_box()
    d.check("沒改就切回圖示：還是 🍜", b is not None and b.text == "🍜" and not d.has(d.nodes(), "測試", True), b.text if b else None)
    # 橫拿時視窗還在、按得到完成
    d.sh("settings put system accelerometer_rotation 0")
    d.sh("settings put system user_rotation 1")
    d.time.sleep(2.5)
    ns = d.shot("轉成橫向")
    d.check("轉成橫向視窗還在、按得到完成", d.has(ns, "帳戶圖示", True) and d.has(ns, "完成", True), [n.text for n in ns if n.text][:15])
    d.sh("settings put system user_rotation 0")
    d.time.sleep(2.5)
    pick_builtin(3)
    ns = d.shot("改選內建圖片")
    d.check("選了圖片：輸入格清空", emoji_box() is not None and "🍜" not in emoji_box().text)
    icon_ok()
    d.shot("按完成回到編輯帳戶")
    d.tap_text("儲存", exact=True)
    d.time.sleep(1.2)
    ns = d.shot("存好的帳戶")
    d.check("帳戶不再用 🍜", not d.has(ns, "🍜", True))
    # 帳本
    to_main()
    f.me_page("帳本管理")
    d.tap_text("我的帳本", exact=True)
    d.wait_text("編輯帳本", timeout=8)
    icon_open()
    ns = d.shot("帳本圖示")
    d.check("帳本：同一個視窗，分「圖示」「圖片」", d.has(ns, "帳本圖示", True) and d.has(ns, "圖片", True) and not d.has(ns, "文字", True))
    d.tap_text("取消", exact=True, lowest=True)
    d.time.sleep(0.8)
    d.tap_text("取消", exact=True)
    d.time.sleep(0.8)
    # 存錢目標
    to_main()
    f.me_page("存錢目標")
    d.time.sleep(0.8)
    d.tap_text("＋ 新增目標", exact=True)
    icon_open()
    pick_builtin(1)
    ns = d.shot("目標圖示")
    d.check("存錢目標：同一個視窗", d.has(ns, "目標圖示", True) and d.has(ns, "圖片", True))
    icon_ok()
    d.shot("新增目標換了圖示")


def mascot_diff(a, b, box):
    """兩張截圖裡吉祥物那一塊有多少比例的點不一樣"""
    from PIL import Image, ImageChops
    d1 = ImageChops.difference(Image.open(a).convert("L").crop(box), Image.open(b).convert("L").crop(box)).point(lambda v: 255 if v > 40 else 0)
    return d1.histogram()[255] / float(d1.width * d1.height)


def mascot_snap(name):
    """只截圖、不抓畫面結構（抓結構要好幾秒，動作早就做完了）"""
    p = os.path.join(d.CURRENT.dir, name + ".raw.png")
    with open(p, "wb") as fp:
        fp.write(d.adb("exec-out", "screencap", "-p", binary=True))
    return p


@case(D, "吉祥物會動：平常只有呼吸和眨眼，點首頁的吉祥物會做一次動作、做完停下來；五種表情都看得到；手機關掉動畫時不動", visual=True, time_at=(10, 10, 12, 0))
def t_mascot_moves():
    from PIL import Image
    d.sh("settings put global animator_duration_scale 1")
    try:
        sheet = []
        for kind, name in (("deer", "小鹿"), ("cat", "小貓"), ("bear", "小熊"), ("bunny", "小兔"), ("dog", "小狗"), ("schnauzer", "雪納瑞")):
            d.fresh(S.Seed(f.today(), mascot=kind).json())
            d.time.sleep(8)  # 一打開會先做一次動作（4 秒），等牠做完
            ns = d.shot(f"{name}：平常")
            n = d.first(ns, name)
            d.check(f"首頁有{name}", n is not None, d.texts(ns)[:10])
            w = n.x1 * 2 // 3
            box = (0, max(n.y1 - w // 3, 0), n.x1 - 8, n.y1 + w)
            cx, cy = (box[0] + box[2]) // 2, n.y1 + w // 3
            still = [mascot_snap(f"{kind}_still{i}") for i in range(3)]
            quiet = min(mascot_diff(still[0], still[1], box), mascot_diff(still[1], still[2], box), mascot_diff(still[0], still[2], box))
            d.sh(f"input tap {cx} {cy}")
            moves = [mascot_snap(f"{kind}_move{i}") for i in range(6)]
            act = max(mascot_diff(still[0], m, box) for m in moves)
            d.check(f"點了{name}會動（跟平常不一樣的點變多）", act > quiet + 0.01, f"平常 {quiet:.3f}、點了 {act:.3f}")
            sheet.append([Image.open(p).convert("RGB").crop(box) for p in still[:1] + moves])
            d.check("點吉祥物不會跳到別頁", d.has(d.nodes(), name))
        # 動作的每一格排成一張，方便看有沒有破圖
        cw, ch = sheet[0][0].size
        im = Image.new("RGB", (cw * 7, ch * len(sheet)), (255, 255, 255))
        for r, row in enumerate(sheet):
            for c, p in enumerate(row):
                im.paste(p.resize((cw, ch)), (c * cw, r * ch))
        im.save(os.path.join(d.CURRENT.dir, "moves.raw.png"))
        d.fresh(S.budget_case(f.today(), 0, spent=100, mascot="cat").json())
        d.time.sleep(2.2)
        d.shot("小貓：開心")
        f.me_page("外觀與吉祥物")
        d.time.sleep(1.5)
        d.shot("外觀與吉祥物")
        d.sh("settings put global animator_duration_scale 0")
        d.fresh(S.Seed(f.today(), mascot="deer").json())
        d.time.sleep(2)
        n = d.first(d.shot("關掉動畫"), "小鹿")
        w = n.x1 * 2 // 3
        box = (0, max(n.y1 - w // 3, 0), n.x1 - 8, n.y1 + w)
        a = mascot_snap("off0")
        d.time.sleep(1.5)
        b = mascot_snap("off1")
        d.check("手機關掉動畫：吉祥物不動", mascot_diff(a, b, box) < 0.001, f"{mascot_diff(a, b, box):.4f}")
    finally:
        d.sh("settings put global animator_duration_scale 0")


@case(D, "欠款分享附不附代碼：分享視窗的「附上記帳本的代碼」預設關掉，傳出去只有清單；打開再分享就有【記帳本】；每個人分開記，按取消不記", visual=True)
def t_debt_share_nocode():
    # 使用者 1/1（草圖 ci-out/share_code.png）
    t = f.today()
    s = S.Seed(t)
    for who, amt in (("Ming", 450), ("Ken", 200)):
        s.expense(-3, amt, S.C_FOOD, note="r" + who, reimb=1, reimb_amount=amt, items=[S.reimb_item(who, amt)])
    d.fresh(s.json())
    f.open_reimb_home()

    def open_share(who):
        f.tap_person(who)
        f.person_page()
        d.tap_text("分享", exact=True)
        d.wait_text("分享給" + who, timeout=8)
        d.time.sleep(0.6)

    def switch():
        return d.wait(lambda n: n.desc == "附上記帳本的代碼" and n.checkable, 5, "附上記帳本的代碼")

    def share(label):
        d.tap_text("分享", exact=True, lowest=True)
        d.time.sleep(2.5)
        ns = d.shot(label)
        txt = "\n".join(n.text for n in ns)
        d.back()
        d.time.sleep(1)
        if not d.has(d.nodes(), "分享", True):
            d.back()
            d.time.sleep(1)
        return txt

    open_share("Ming")
    d.fill(d.wait(lambda n: n.desc == "我的名字", 5, "我的名字"), "Amy")
    d.hide_ime()
    d.time.sleep(0.4)
    ns = d.shot("分享給 Ming：預設關掉")
    d.check("第一次：開關是關的，寫「Ming沒有用記帳本，只傳看得懂的清單」", not switch().checked and d.has(ns, "Ming沒有用記帳本，只傳看得懂的清單", True), [n.text for n in ns if n.text][:25])
    txt = share("關掉：Android 分享選單")
    d.check("關掉：傳出去的是清單", "Amy 和 Ming 的帳" in txt, txt[:200])
    d.check("關掉：沒有【記帳本】、沒有代碼", "【記帳本】" not in txt and "#MB1" not in txt and "有用記帳本的話" not in txt, txt[:300])
    d.tap_text("分享", exact=True)
    d.wait_text("分享給Ming", timeout=8)
    d.tap(switch())
    d.time.sleep(0.5)
    ns = d.shot("打開開關")
    d.check("打開：寫「Ming也用記帳本，可以一次匯入」", switch().checked and d.has(ns, "Ming也用記帳本，可以一次匯入", True), [n.text for n in ns if n.text][:25])
    d.tap_text("取消", exact=True)
    d.time.sleep(0.8)
    d.tap_text("分享", exact=True)
    d.wait_text("分享給Ming", timeout=8)
    d.time.sleep(0.5)
    d.check("按取消：不會記住，還是關的", not switch().checked)
    d.tap(switch())
    d.time.sleep(0.5)
    txt = share("打開：Android 分享選單")
    d.check("打開：傳出去的有【記帳本】", "【記帳本】" in txt, txt[:200])
    d.tap_text("分享", exact=True)
    d.wait_text("分享給Ming", timeout=8)
    d.time.sleep(0.5)
    d.shot("再打開 Ming：記住是開的")
    d.check("再分享給 Ming：記住是開的", switch().checked)
    d.tap_text("取消", exact=True)
    d.time.sleep(0.8)
    d.tap_back()
    d.time.sleep(1)
    open_share("Ken")
    d.shot("分享給 Ken")
    d.check("換成 Ken：還是預設關掉（每個人分開記）", not switch().checked)
    d.tap_text("取消", exact=True)
