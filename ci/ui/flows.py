# -*- coding: utf-8 -*-
"""跨用例共用的操作步驟"""
import driver as d
import seed as S


def today():
    return d.dev_today()


def base_seed(**kw):
    return S.base(today(), **kw).json()


def cal_show_month_of(day):
    """日曆切到 day 所在的月份：日曆預設只顯示這個月，月初時「昨天」在上個月"""
    t = today()
    if (day.year, day.month) != (t.year, t.month):
        d.tap(d.wait(lambda n: n.desc == "上個月", 10, "上個月按鈕"))
        d.time.sleep(1.5)


def open_add():
    d.tap(d.wait(lambda n: n.desc == "記一筆", 15, "記一筆按鈕"))
    d.wait_text("備註（選填）", timeout=15)


def edit_open(timeout=15):
    """等「編輯既有記錄／常用記帳」的畫面出現：只有編輯才有右上角的刪除鈕（沒有「正在編輯」提示條了）"""
    d.wait(lambda n: n.desc == "刪除", timeout, "編輯畫面（刪除鈕）")


def keypad(digits):
    for ch in digits:
        ns = d.nodes()
        c = [n for n in ns if n.text == ch]
        if not c:
            raise TimeoutError(f"鍵盤上找不到 {ch}")
        d.tap(max(c, key=lambda n: n.cy), settle=0.4)


def save_edit():
    """記一筆畫面右下角的「完成」（有運算時是「=」，要按兩次）"""
    ns = d.nodes()
    c = [n for n in ns if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.wait(lambda n: n.text in ("明細", "帳戶", "統計", "我的") and n.cy > 2000, 15, "回到主畫面")


def save_edit_to_account():
    """從帳戶明細進入的記一筆，按完成後會回到帳戶明細（不是主畫面）"""
    ns = d.nodes()
    c = [n for n in ns if n.text == "完成"]
    d.tap(max(c, key=lambda n: n.cy))
    d.wait_text("更新餘額", timeout=15)
    d.time.sleep(1)


def _tap_tab(name):
    ns = d.nodes()
    h = max([n.y2 for n in ns] + [1])          # 螢幕高度（縮小螢幕的用例也能用）
    c = [n for n in ns if n.text == name and n.cy > 0.83 * h]
    if not c:
        raise TimeoutError(f"找不到底部分頁 {name}")
    d.tap(c[0])


def _view(mode):
    """明細分頁標題列的切換鈕：目前不是想要的顯示方式就點一下"""
    d.time.sleep(0.8)
    ns = d.nodes()
    want = "切換成日曆" if mode == "calendar" else "切換成明細列表"
    sw = [n for n in ns if n.desc == want]
    if sw:
        d.tap(sw[0])
        d.time.sleep(1)


def tab(name):
    """底部分頁。日曆已併進「明細」分頁：tab("日曆") = 明細分頁 + 切成日曆，tab("明細") = 明細分頁 + 切成列表"""
    if name == "日曆":
        _tap_tab("明細")
        _view("calendar")
    elif name == "明細":
        _tap_tab("明細")
        _view("list")
    else:
        _tap_tab(name)


def is_disabled(ns, node):
    """停用的按鈕，在畫面結構裡是另一個 enabled=false 的方塊蓋在文字上（文字節點本身仍是 enabled）"""
    return any((not n.enabled) and n.x1 <= node.cx <= n.x2 and n.y1 <= node.cy <= n.y2 for n in ns)


def open_acc(name):
    """進帳戶分頁並點開某個帳戶的明細（分組標題可能跟帳戶同名，例如「現金」，帳戶卡片在標題下面）"""
    tab("帳戶")
    d.wait_text("總資產", timeout=15)
    d.time.sleep(0.8)
    c = sorted([n for n in d.nodes() if n.text == name and n.cy < 2000], key=lambda n: n.cy)
    if not c:
        raise TimeoutError(f"帳戶分頁找不到「{name}」")
    d.tap(c[-1])
    d.time.sleep(1)


def me_show(label, tries=5):
    """「我的」頁：把某一列捲到畫面裡（項目越來越多，下面幾列會在畫面外；模擬器的狀態列也變高了）"""
    h = d._screen()[1]
    for _ in range(tries):
        n = next((x for x in d.nodes() if x.text == label), None)
        if n and n.y2 < h * 0.78:
            return n
        d.swipe(540, int(h * 0.7), 540, int(h * 0.45), 500)
        d.time.sleep(0.6)
    return next((x for x in d.nodes() if x.text == label), None)


def me_page(label):
    tab("我的")
    d.wait(lambda n: n.text in ("帳本管理", label), 10, "我的")
    n = me_show(label)
    d.tap(n if n else d.wait(lambda n: n.text == label, 10, label))
    d.time.sleep(1)


def chip_scroll(label, anchor, tries=10):
    """可橫向捲動的一排按鈕：找不到就往左捲（每次捲一小段、慢慢滑，不然一下子滑過頭就錯過了）"""
    for _ in range(tries):
        ns = d.nodes()
        r = d.find(ns, label, exact=True) or [n for n in ns if n.text.startswith(label)]
        if r:
            d.tap(r[0])
            return r[0]
        row = next((n for n in ns if anchor in n.text), None)
        y = row.cy if row else 1440
        d.swipe(800, y, 380, y, 900)
    raise TimeoutError(f"找不到按鈕「{label}」")


def pick_from_list(target, anchor=None, via=None):
    """選擇鈕（帳戶、幣別）：點開跳出的清單，選 target。按鈕用「上面的小標籤 anchor」或「按鈕上目前的字 via」找；
    清單裡同名的（常用帳戶、類型標題、帳戶）選最下面那個"""
    ns = d.nodes()
    if via:
        btn = next(n for n in ns if n.text == via)
    else:
        lab = next(n for n in ns if n.text == anchor)
        below = [n for n in ns if n.text and 0 < n.cy - lab.cy < 180 and n.x1 < 400]
        btn = min(below, key=lambda n: n.cy)
    d.tap(btn)
    d.wait_text("關閉", timeout=10)
    d.time.sleep(0.6)
    hits = [n for n in d.nodes() if n.text == target]
    if not hits:
        raise TimeoutError(f"清單裡找不到「{target}」")
    d.tap(max(hits, key=lambda n: n.cy))
    d.time.sleep(0.8)


def confirm_dialog():
    return d.tap_any(["好", "完成", "儲存", "確定", "新增", "OK"], exact=True)


def reimb_row_texts():
    return [n.text for n in d.nodes() if n.text]


def open_reimb_home():
    me_page("報銷／欠款")
    d.wait_text("別人欠我", timeout=15)


def tap_person(who):
    """報銷／欠款總覽：點人名（卡片有進度 bar 比較高，人多時要往下捲才看得到）"""
    for _ in range(6):
        n = next((x for x in d.nodes() if x.text == who), None)
        if n is not None:
            d.tap(n)
            return
        d.swipe(540, 1800, 540, 900, 600)
        d.time.sleep(0.8)
    d.tap(d.wait(lambda n: n.text == who, 5, who))


def person_page(timeout=10):
    """某個人的報銷／欠款頁：等分頁列出現（最後一個分頁是「紀錄 N」）"""
    d.wait(lambda n: n.text.startswith("紀錄 "), timeout, "某人頁的分頁")
    d.time.sleep(0.6)


def person_tab(name):
    """某個人的頁面切分頁：name＝「欠我」「我欠」「紀錄」（分頁上寫「Amy欠我 3」「我欠Amy 2」「紀錄 9」）"""
    def hit(n):
        if name == "紀錄":
            return n.text.startswith("紀錄 ")
        return name in n.text and n.text.rsplit(" ", 1)[-1].isdigit()
    d.tap(d.wait(hit, 8, "分頁 " + name))
    d.time.sleep(0.8)


def open_rec(what=""):
    """報銷／欠款的紀錄：展開第一次（what＝「收款」「還款」「抵銷」「免除」「結清」，空白＝不分哪種）；已經展開的不動"""
    ns = d.nodes()
    if any(n.desc.startswith("收起這次" + what) for n in ns):
        return
    d.tap(d.wait(lambda n: n.desc.startswith("展開這次" + what), 8, "展開這次" + what))
    d.time.sleep(0.8)


def rec_bill(name=""):
    """報銷／欠款的紀錄展開後：點底下的一筆（name＝那筆寫的名稱，空白＝第一筆），跳出「這一筆帳」"""
    if name:
        d.tap_text(name, exact=True, timeout=8)
    else:
        d.tap(d.wait(lambda n: n.desc == "看這筆帳", 8, "展開後的明細"))
    d.wait_text("這一筆帳", timeout=8)
    d.time.sleep(0.5)


def rec_to_person(who):
    """總覽的紀錄：展開某個人的第一次，按「看 某人 的帳」，切到他的紀錄分頁（那一次還是展開的）"""
    d.tap(d.wait(lambda n: n.text in (f"{who} 還我", f"還 {who}"), 8, who + " 的紀錄"))
    d.tap_text(f"看 {who} 的帳", exact=True, timeout=8)
    person_page()
    person_tab("紀錄")


def person_unfold():
    """某個人的頁面：展開「已收齊的 N 筆」「已還清的 N 筆」"""
    n = d.wait(lambda n: n.text.startswith("已收齊的") or n.text.startswith("已還清的"), 8, "已結清的 N 筆")
    d.tap(n)
    d.time.sleep(0.8)


def to_receive(who):
    """報銷／欠款總覽：點人名進他的頁面，再按下面的「收款」"""
    tap_person(who)
    person_page()
    d.tap_text("收款", exact=True, lowest=True)
    d.wait_text("這次收到多少", timeout=15)


def reimb_fill_full():
    """記一筆的報銷／欠款頁沒有開關了：第一列金額填滿實付（等於以前打開開關後的預設：一列、全額）"""
    import re as _re
    ns = d.nodes()
    # 上面一行寫「實付 $400」（舊版是「實付」標籤下面一個金額）
    one = next((n for n in ns if _re.fullmatch(r"實付 (NT)?\$[0-9,]+", n.text)), None)
    lab = d.first(ns, "實付", True)
    vals = [n for n in ns if lab and n.cy > lab.cy and _re.fullmatch(r"(NT)?\$[0-9,]+", n.text)]
    v = one.text if one else min(vals, key=lambda n: n.cy).text if vals else ""
    digits = _re.sub(r"[^0-9]", "", v)
    if digits and digits != "0":
        ed = d.edits()
        d.fill(ed[1], digits)
        d.hide_ime()


def swipe_row_left(node):
    y = node.cy
    d.swipe(1000, y, 250, y, 400)


def stats_show_cat():
    """統計頁：往下捲到分類卡片（上面有本月重點、收支兩張卡片），讓「依分類」在畫面上半部"""
    for _ in range(4):
        n = d.first(d.nodes(), "依分類", True)
        if n is not None and n.cy < 700:
            return
        d.swipe(540, 1600, 540, 1000, 500)


def acc_button(timeout=10):
    """記一筆的帳戶按鈕（時間按鈕右邊那一顆；預設是常用帳戶的第一個，不一定是現金）"""
    import re as _re
    def find():
        ns = d.nodes()
        t = next((n for n in ns if _re.fullmatch(r"\d{2}:\d{2}|未設定時間", n.text)), None)
        if t is None:
            return None
        row = sorted([n for n in ns if abs(n.cy - t.cy) < 30 and n.cx > t.cx and n.text and n.text != "外幣"], key=lambda n: n.cx)
        return row[0] if row else None
    return _wait_node(find, timeout, "帳戶按鈕")


def _wait_node(fn, timeout, what):
    end = d.time.time() + timeout
    while d.time.time() < end:
        n = fn()
        if n is not None:
            return n
        d.time.sleep(0.8)
    raise TimeoutError(f"找不到{what}")
