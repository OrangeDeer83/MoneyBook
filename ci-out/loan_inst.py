# -*- coding: utf-8 -*-
# 已經繳了幾期的分期（A）、貸款每月還款提醒（B）（使用者 12/8）
from PIL import Image, ImageDraw, ImageFont

F = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjh.ttc', s)
FB = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjhbd.ttc', s)
INK = (77, 59, 49); SUB = (115, 95, 82); PRI = (176, 127, 87); BG = (247, 239, 230); CARD = (255, 252, 248)
SOFT = (239, 221, 203); NEW = (88, 160, 110); LINE = (200, 185, 170); DIM = (120, 110, 100); EXP = (196, 96, 86)
PW, PH, GAP, TOP = 380, 800, 18, 64
W = GAP + 4 * (PW + GAP)
img = Image.new('RGB', (W, TOP + PH + 40), 'white')
d = ImageDraw.Draw(img)
d.text((GAP, 16), '已經繳了幾期的分期、貸款每月還款（綠框＝新加的）', font=FB(20), fill=(40, 32, 28))

# 信貸試算：借 50 萬、年利率 3.5%、60 期、已繳 12 期
P, rate, N, paid = 500000, 0.035, 60, 12
r = rate / 12
M = round(P * r / (1 - (1 + r) ** -N))
bal = P
for i in range(paid):
    it = round(bal * r); bal -= M - it
it13 = round(bal * r); pr13 = M - it13


def phone(i, title):
    x = GAP + i * (PW + GAP)
    d.rounded_rectangle((x, TOP, x + PW, TOP + PH), radius=26, fill=DIM)
    d.text((x + 18, TOP + 16), title, font=FB(17), fill='white')
    d.rounded_rectangle((x + 14, TOP + 52, x + PW - 14, TOP + PH - 14), radius=24, fill=BG)
    return x


def field(x, y, label, value='', new=False, focus=False, h=40):
    d.text((x + 36, y), label, font=FB(13), fill=SUB)
    box = (x + 34, y + 22, x + PW - 34, y + 22 + h)
    d.rounded_rectangle(box, radius=14, fill=CARD, outline=PRI if focus else LINE, width=2 if focus else 1)
    d.text((x + 48, y + 22 + h / 2), value, font=F(15), fill=INK, anchor='lm')
    if new:
        d.rounded_rectangle((x + 26, y - 6, x + PW - 26, y + 22 + h + 6), radius=18, outline=NEW, width=3)
    return y + 22 + h + 12


def chips(x, y, items, sel=None):
    cx = x + 36
    for s in items:
        w = d.textlength(s, font=F(13)) + 24
        on = s == sel
        d.rounded_rectangle((cx, y, cx + w, y + 28), radius=14, fill=PRI if on else CARD, outline=SOFT, width=2)
        d.text((cx + 12, y + 14), s, font=F(13), fill='white' if on else INK, anchor='lm')
        cx += w + 6
    return y + 38


def lines(x, y, ss, col=SUB, size=13, step=21, ind=36):
    for s in ss:
        d.text((x + ind, y), s, font=F(size), fill=col); y += step
    return y


def money(v): return f'${v:,}'


# ① A：分期視窗
x = phone(0, '① A：分期視窗加「已經繳了幾期」')
d.text((x + 34, TOP + 72), '分期付款', font=FB(19), fill=INK)
y = TOP + 104
y = lines(x, y, ['金額：$12,000（填原本的分期總額）'], INK, 14)
y = chips(x, y + 6, ['3 期', '6 期', '12 期', '24 期'], '12 期')
y = field(x, y, '期數', '12')
y = field(x, y, '已經繳了幾期（沒有就空白）', '5', new=True, focus=True)
d.rounded_rectangle((x + 34, y, x + PW - 34, y + 104), radius=14, fill=CARD, outline=NEW, width=2)
lines(x, y + 10, ['只記第 6～12 期，共 7 筆', '每期 $1,000，還要繳 $7,000', '第 6 期從選的日期開始，之後每月一筆',
                  '記錄寫「分期 6/12」…「12/12」'], INK, 13, 22, 48)
y += 116
y = lines(x, y, ['・零頭、手續費、優惠都算第 1 期，', '  已經繳掉了，這次不記'])
d.text((x + PW - 140, y + 14), '不分期', font=FB(15), fill=PRI)
d.text((x + PW - 60, y + 14), '好', font=FB(15), fill=PRI)
y += 60
d.line((x + 30, y, x + PW - 30, y), fill=LINE, width=1)
lines(x, y + 12, ['日期指「第 6 期」那天（下一期）', '→ 要問你：這樣對嗎，還是填原本', '   第 1 期的日期、App 自己往後推？'], EXP)

# ② B：設定每月還款
x = phone(1, '② B：貸款帳戶頁「設定每月還款」')
d.text((x + 34, TOP + 72), '信貸・每月還款', font=FB(19), fill=INK)
y = TOP + 108
y = field(x, y, '從哪個帳戶扣', '台新銀行')
y = field(x, y, '每月幾號', '10 號')
y = field(x, y, '每期還多少', money(M))
y = field(x, y, '總共幾期／已經繳了幾期', '60 期 ／ 已繳 12 期')
d.text((x + 36, y), '利息怎麼記（要問你）', font=FB(13), fill=SUB)
y += 24
d.rounded_rectangle((x + 26, y - 30, x + PW - 26, y + 170), radius=18, outline=NEW, width=3)
for i, (t, s) in enumerate([('甲 填年利率，App 自己算', '年利率 3.5% → 每期拆本金＋利息'),
                            ('乙 每次記的時候自己填利息', '看銀行簡訊／帳單，預設上次的'),
                            ('丙 不分，整筆都當還本金', '最簡單，欠款會跟銀行對不上')]):
    cy = y + i * 50
    d.ellipse((x + 40, cy + 4, x + 56, cy + 20), outline=PRI, width=2)
    if i == 0: d.ellipse((x + 44, cy + 8, x + 52, cy + 16), fill=PRI)
    d.text((x + 66, cy), t, font=F(14), fill=INK)
    d.text((x + 66, cy + 22), s, font=F(12), fill=SUB)
y += 170
y = field(x, y, '年利率', '3.5 %')
lines(x, y, ['存好後也會出現在「固定扣款」清單裡'])

# ③ B：首頁提醒
x = phone(2, '③ B：到了還款日，首頁提醒')
y = TOP + 76
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 118), radius=18, fill=CARD, outline=NEW, width=3)
d.text((x + 46, y + 12), '固定扣款到期了', font=FB(15), fill=INK)
d.ellipse((x + 46, y + 48, x + 80, y + 82), fill=SOFT)
d.text((x + 63, y + 65), '貸', font=FB(14), fill=INK, anchor='mm')
d.text((x + 90, y + 46), f'信貸 {paid + 1}/{N} 期', font=F(15), fill=INK)
d.text((x + 90, y + 70), '今天・台新銀行', font=F(12), fill=SUB)
d.text((x + 252, y + 58), money(M), font=FB(14), fill=EXP, anchor='rm')
d.rounded_rectangle((x + 258, y + 46, x + 300, y + 72), radius=13, fill=SOFT)
d.text((x + 279, y + 59), '略過', font=F(12), fill=INK, anchor='mm')
d.rounded_rectangle((x + 304, y + 46, x + 340, y + 72), radius=13, fill=PRI)
d.text((x + 322, y + 59), '記', font=FB(12), fill='white', anchor='mm')
d.text((x + 46, y + 92), f'本金 {money(pr13)}＋利息 {money(it13)}', font=F(12), fill=SUB)
y += 140
d.text((x + 34, y), '按「記」會記成兩筆：', font=FB(14), fill=INK); y += 28
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 64), radius=14, fill=CARD)
d.text((x + 46, y + 10), f'轉帳 台新銀行 → 信貸', font=F(14), fill=INK)
d.text((x + PW - 46, y + 10), money(pr13), font=FB(14), fill=INK, anchor='ra')
d.text((x + 46, y + 36), '還本金：欠款變少，不算支出', font=F(12), fill=SUB)
y += 74
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 64), radius=14, fill=CARD)
d.text((x + 46, y + 10), '利息（支出）・台新銀行', font=F(14), fill=INK)
d.text((x + PW - 46, y + 10), '-' + money(it13), font=FB(14), fill=EXP, anchor='ra')
d.text((x + 46, y + 36), '分類「利息」，會算進支出統計', font=F(12), fill=SUB)
y += 84
y = lines(x, y, ['・選「乙」的話，按「記」先跳出小視窗填利息', '・選「丙」的話，只記一筆轉帳',
                 '・有通知的話，手機通知也會提醒', '・最後一期記完，提醒自動結束'])

# ④ B：貸款帳戶頁
x = phone(3, '④ B：信貸帳戶頁')
y = TOP + 76
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 90), radius=18, fill=CARD)
d.text((x + 46, y + 12), '信貸', font=FB(16), fill=INK)
d.text((x + 46, y + 40), '還欠', font=F(13), fill=SUB)
d.text((x + PW - 46, y + 40), '-' + money(bal), font=FB(22), fill=EXP, anchor='ra')
y += 104
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 150), radius=18, fill=CARD, outline=NEW, width=3)
d.text((x + 46, y + 12), '每月還款', font=FB(15), fill=INK)
d.text((x + PW - 46, y + 12), '改設定 ›', font=F(13), fill=PRI, anchor='ra')
yy = lines(x, y + 42, [f'每月 10 號從台新銀行扣 {money(M)}', f'已繳 {paid} 期，還剩 {N - paid} 期',
                       '預計 2030 年 11 月還完', f'下一期：本金 {money(pr13)}＋利息 {money(it13)}'], INK, 13, 24, 46)
y += 166
d.text((x + 34, y), '還沒設定的話，這裡是一顆按鈕：', font=F(13), fill=SUB); y += 26
d.rounded_rectangle((x + 34, y, x + PW - 34, y + 40), radius=20, fill=PRI)
d.text((x + PW / 2, y + 20), '設定每月還款', font=FB(14), fill='white', anchor='mm')
y += 60
d.text((x + 34, y), '下面是原本的明細（轉帳、餘額調整…）', font=F(13), fill=SUB)

img.save('ci-out/loan_inst.png')
print(M, bal, pr13, it13)
