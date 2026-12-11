# -*- coding: utf-8 -*-
# 每期明細加日期（使用者 12/12：期數可以加日期）：三種放法
from PIL import Image, ImageDraw, ImageFont
import datetime

F = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjh.ttc', s)
FB = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjhbd.ttc', s)
INK = (77, 59, 49); SUB = (115, 95, 82); PRI = (176, 127, 87); BG = (247, 239, 230); CARD = (255, 252, 248)
SOFT = (239, 221, 203); NEW = (88, 160, 110); DIM = (120, 110, 100)
PW, PH, GAP, TOP = 380, 760, 18, 64
W = GAP + 4 * (PW + GAP)
img = Image.new('RGB', (W, TOP + PH + 30), 'white')
d = ImageDraw.Draw(img)
d.text((GAP, 16), '每期明細加日期：三種放法（你的信貸：17 號扣、還欠 1,137,887、照實際天數）', font=FB(19), fill=(40, 32, 28))

OWE, RATE, PMT, N = 1137887, 0.0246, 11291, 113
def addm(dt, k):
    y, mo = dt.year + (dt.month - 1 + k) // 12, (dt.month - 1 + k) % 12 + 1
    return datetime.date(y, mo, dt.day)
first = datetime.date(2026, 12, 17)
rows, bal = [], OWE
for k in range(N):
    day = addm(first, k); prev = addm(first, k - 1)
    it = round(bal * RATE * (day - prev).days / 365)
    pr = PMT - it if k < N - 1 else bal
    bal -= pr
    rows.append((k + 8, day, pr, it, pr + it, bal))

def phone(i, title):
    x = GAP + i * (PW + GAP)
    d.rounded_rectangle((x, TOP, x + PW, TOP + PH), radius=26, fill=DIM)
    d.text((x + 18, TOP + 16), title, font=FB(17), fill='white')
    d.rounded_rectangle((x + 14, TOP + 52, x + PW - 14, TOP + PH - 14), radius=24, fill=BG)
    d.text((x + 34, TOP + 70), '每期明細', font=FB(15), fill=PRI); d.text((x + PW - 50, TOP + 70), '▲', font=FB(14), fill=PRI)
    return x

def table(x, cols, heads, cells, y, two=None, years=False, n=16):
    for i, (c, t) in enumerate(zip(cols, heads)):
        d.text((c, y), t, font=FB(12), fill=SUB, anchor='ra' if i > 0 else 'la')
    y += 24
    lasty = None
    for i, r in enumerate(rows[:n]):
        if years and r[1].year != lasty:
            if lasty is not None or True:
                d.text((cols[0], y), f'{r[1].year} 年', font=FB(12), fill=PRI); y += 22
            lasty = r[1].year
        h = 36 if two else 24
        if i == 0:
            d.rounded_rectangle((x + 26, y - 3, x + PW - 26, y + h - 5), radius=6, fill=SOFT)
        for j, (c, t) in enumerate(zip(cols, cells(r))):
            d.text((c, y), t, font=F(12), fill=INK, anchor='ra' if j > 0 else 'la')
        if two:
            d.text((cols[0], y + 16), two(r), font=F(10), fill=SUB)
        y += h
    d.text((cols[0], y), '…', font=F(12), fill=SUB)

# 甲：期數下面一行小字日期
x = phone(0, '甲：期數下面小字寫日期')
cols = [x + 34, x + 128, x + 190, x + 256, x + PW - 34]
table(x, cols, ['期數', '本金', '利息', '合計', '還欠'],
      lambda r: [f'{r[0]}', f'{r[2]:,}', f'{r[3]:,}', f'{r[4]:,}', f'{r[5]:,}'],
      TOP + 104, two=lambda r: f'{r[1].year % 100}/{r[1].month}/{r[1].day}', n=13)
d.rounded_rectangle((x + 28, TOP + 122, x + 84, TOP + 600), radius=10, outline=NEW, width=3)

# 乙：多一欄日期（月/日），跨年插一行「2027 年」
x = phone(1, '乙：多一欄日期，跨年插一行年份')
cols = [x + 32, x + 112, x + 162, x + 208, x + 270, x + PW - 32]
table(x, cols, ['期數', '日期', '本金', '利息', '合計', '還欠'],
      lambda r: [f'{r[0]}', f'{r[1].month}/{r[1].day}', f'{r[2]:,}', f'{r[3]:,}', f'{r[4]:,}', f'{r[5]:,}'],
      TOP + 104, years=True, n=20)
d.rounded_rectangle((x + 60, TOP + 98, x + 112, TOP + 680), radius=10, outline=NEW, width=3)

# 丙：期數欄直接寫日期「8・12/17」
x = phone(2, '丙：期數欄寫「8・12/17」')
cols = [x + 32, x + 150, x + 208, x + 270, x + PW - 32]
table(x, cols, ['期數・日期', '本金', '利息', '合計', '還欠'],
      lambda r: [f'{r[0]}・{r[1].month}/{r[1].day}', f'{r[2]:,}', f'{r[3]:,}', f'{r[4]:,}', f'{r[5]:,}'],
      TOP + 104, years=True, n=20)
d.rounded_rectangle((x + 26, TOP + 98, x + 112, TOP + 680), radius=10, outline=NEW, width=3)

# 丁：使用者 12/12 選「分兩欄，日期在前、期數在後」
x = phone(3, '丁：日期在前、期數在後（使用者選）')
cols = [x + 32, x + 100, x + 162, x + 218, x + 278, x + PW - 32]
table(x, cols, ['日期', '期數', '本金', '利息', '合計', '還欠'],
      lambda r: [f'{r[1].month}/{r[1].day}', f'{r[0]}', f'{r[2]:,}', f'{r[3]:,}', f'{r[4]:,}', f'{r[5]:,}'],
      TOP + 104, years=True, n=20)
d.rounded_rectangle((x + 26, TOP + 98, x + 106, TOP + 680), radius=10, outline=NEW, width=3)
img.save('ci-out/loan_sched_date.png')
