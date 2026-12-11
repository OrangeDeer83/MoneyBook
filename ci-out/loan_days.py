# -*- coding: utf-8 -*-
# 貸款利息照實際天數算（使用者 12/12：銀行第 8 期 8,990＋2,301，驗證＝欠款×2.46%×30 天÷365）
from PIL import Image, ImageDraw, ImageFont
import datetime

F = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjh.ttc', s)
FB = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjhbd.ttc', s)
INK = (77, 59, 49); SUB = (115, 95, 82); PRI = (176, 127, 87); BG = (247, 239, 230); CARD = (255, 252, 248)
SOFT = (239, 221, 203); NEW = (88, 160, 110); LINE = (200, 185, 170); DIM = (120, 110, 100)
PW, PH, GAP, TOP = 400, 840, 18, 64
W = GAP + 2 * (PW + GAP)
img = Image.new('RGB', (W, TOP + PH + 30), 'white')
d = ImageDraw.Draw(img)
d.text((GAP, 16), '利息照實際天數算（綠框＝新加的；日期 12/20 只是舉例）', font=FB(19), fill=(40, 32, 28))

OWE, RATE, PMT, N = 1137802, 0.0246, 11291, 113
def addm(dt, k):
    y, mo = dt.year + (dt.month - 1 + k) // 12, (dt.month - 1 + k) % 12 + 1
    return datetime.date(y, mo, dt.day)
first = datetime.date(2026, 12, 20)
rows, bal = [], OWE
for k in range(N):
    day = addm(first, k); prev = addm(first, k - 1)
    days = (day - prev).days
    it = round(bal * RATE * days / 365)
    pr = PMT - it if k < N - 1 else bal
    bal -= pr
    rows.append((k + 8, day, days, pr, it, pr + it, bal))

def phone(i, title):
    x = GAP + i * (PW + GAP)
    d.rounded_rectangle((x, TOP, x + PW, TOP + PH), radius=26, fill=DIM)
    d.text((x + 18, TOP + 16), title, font=FB(17), fill='white')
    d.rounded_rectangle((x + 14, TOP + 52, x + PW - 14, TOP + PH - 14), radius=24, fill=BG)
    return x

def field(x, y, label, value, h=40, hint=None):
    d.text((x + 36, y), label, font=FB(13), fill=SUB)
    d.rounded_rectangle((x + 34, y + 22, x + PW - 34, y + 22 + h), radius=14, fill=CARD, outline=LINE)
    d.text((x + 48, y + 22 + h / 2), value, font=F(15), fill=INK, anchor='lm')
    yy = y + 22 + h + 12
    for t in (hint or []):
        d.text((x + 40, yy - 8), t, font=F(12), fill=SUB); yy += 18
    return yy + 4

def chips(x, y, items, sel):
    cx = x + 36
    for s in items:
        w = d.textlength(s, font=F(13)) + 24
        on = s == sel
        d.rounded_rectangle((cx, y, cx + w, y + 30), radius=15, fill=PRI if on else CARD, outline=SOFT, width=2)
        d.text((cx + 12, y + 15), s, font=F(13), fill='white' if on else INK, anchor='lm')
        cx += w + 6
    return y + 40

def m(v): return f'${v:,}'

# ① 設定頁
x = phone(0, '① 設定每月還款：年利率下面多一個選項')
y = TOP + 70
y = chips(x, y, ['本息平均攤還', '本金平均攤還'], '本息平均攤還')
y = field(x, y, '總共幾期／已經繳了幾期', '120　　　　　　7')
y = field(x, y, '下一期哪天扣', '2026/12/20')
y = field(x, y, '年利率（%）', '2.46')
y0 = y
d.text((x + 36, y), '利息怎麼算', font=FB(13), fill=SUB); y += 22
y = chips(x, y, ['照實際天數', '每個月一樣'], '照實際天數')
for t in ['還欠的本金 × 年利率 × 這期天數 ÷ 365。',
          '上次扣款到這次有幾天就算幾天，30 天和 31 天',
          '的月份利息會差一點（大部分銀行這樣算）']:
    d.text((x + 40, y - 6), t, font=F(12), fill=SUB); y += 18
d.rounded_rectangle((x + 26, y0 - 6, x + PW - 26, y + 2), radius=18, outline=NEW, width=3); y += 16
y = field(x, y, '每期還多少（本金＋利息）', m(PMT), hint=['照還欠的 $1,137,802、年利率、還剩 113 期算是 $11,291'])
# 試算框
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 150), radius=16, fill=SOFT)
yy = y + 12
d.text((x + 44, yy), '下一期 12/20（第 8/120 期）：', font=F(14), fill=INK); yy += 22
d.text((x + 44, yy), f'本金 {m(rows[0][3])}＋利息 {m(rows[0][4])}（30 天）', font=F(14), fill=INK); yy += 26
tot = sum(r[4] for r in rows)
d.text((x + 44, yy), '還剩 113 期，預計 2036 年 4 月還完', font=F(12), fill=SUB); yy += 20
d.text((x + 44, yy), f'之後總共還要付利息 {m(tot)}', font=F(12), fill=SUB); yy += 28
d.text((x + 44, yy), '每期明細', font=FB(14), fill=PRI); d.text((x + PW - 50, yy), '▼', font=FB(16), fill=PRI)
d.text((x + 36, y + 168), '↑ 銀行明細第 8 期：本金 8,990＋利息 2,301', font=FB(13), fill=NEW)

# ② 每期明細（展開）
x = phone(1, '② 每期明細：多一欄「天數」')
y = TOP + 72
d.text((x + 36, y), '每期明細', font=FB(15), fill=PRI); d.text((x + PW - 50, y), '▲', font=FB(16), fill=PRI); y += 34
cols = [x + 32, x + 80, x + 132, x + 196, x + 254, x + PW - 32]
heads = ['期數', '天數', '本金', '利息', '合計', '還欠']
def rowtxt(vals, font, fill):
    for i, (c, t) in enumerate(zip(cols, vals)):
        d.text((c, y), t, font=font, fill=fill, anchor='ra' if i == 5 else 'la')
rowtxt(heads, FB(12), SUB)
d.rounded_rectangle((x + 74, y - 6, x + 126, y + 22 * 24 + 8), radius=10, outline=NEW, width=3)
y += 24
for i, (k, day, days, pr, it, t, b) in enumerate(rows[:21]):
    if i == 0:
        d.rounded_rectangle((x + 24, y - 3, x + PW - 24, y + 19), radius=6, fill=SOFT)
    rowtxt([f'{k}', f'{days}', f'{pr:,}', f'{it:,}', f'{t:,}', f'{b:,}'], F(12), INK)
    y += 24
d.text((cols[0], y), '…', font=F(12), fill=SUB); y += 26
for t in ['（反白的是下一期；之後每期照那時候還欠的重算，',
          '實際以記下來的為準）',
          '本息平均攤還：每期合計一樣，利息隨天數上下，',
          '本金＝合計－利息，所以本金也會跟著上下']:
    d.text((x + 32, y), t, font=F(11), fill=SUB); y += 18

img.save('ci-out/loan_days.png')
for r in rows[:4]: print(r)
