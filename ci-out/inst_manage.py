# -*- coding: utf-8 -*-
# 分期整組處理（使用者 12/12：記錯數字或日期、分類備註店家選錯、提前結清、退貨／取消都會遇到）
from PIL import Image, ImageDraw, ImageFont

F = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjh.ttc', s)
FB = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjhbd.ttc', s)
INK = (77, 59, 49); SUB = (115, 95, 82); PRI = (176, 127, 87); BG = (247, 239, 230); CARD = (255, 252, 248)
SOFT = (239, 221, 203); NEW = (88, 160, 110); LINE = (200, 185, 170); DIM = (120, 110, 100); RED = (200, 90, 80)
PW, PH, GAP, TOP = 360, 780, 18, 64
W = GAP + 4 * (PW + GAP)
img = Image.new('RGB', (W, TOP + PH + 30), 'white')
d = ImageDraw.Draw(img)
d.text((GAP, 16), '分期整組處理（例子：冰箱 $14,808 分 12 期已繳 5 期，記了第 6～12 期；今天 2027/2/20，第 6～8 期已經過了）', font=FB(18), fill=(40, 32, 28))

def phone(i, title):
    x = GAP + i * (PW + GAP)
    d.rounded_rectangle((x, TOP, x + PW, TOP + PH), radius=26, fill=DIM)
    d.text((x + 18, TOP + 16), title, font=FB(16), fill='white')
    d.rounded_rectangle((x + 14, TOP + 52, x + PW - 14, TOP + PH - 14), radius=24, fill=BG)
    return x

def dim(x):
    ov = Image.new('RGBA', (PW - 28, PH - 66), (0, 0, 0, 90)); img.paste(ov, (x + 14, TOP + 52), ov)

def wrap(x, y, text, w, font=F(12), fill=SUB, lh=18):
    line = ''
    for ch in text:
        if d.textlength(line + ch, font=font) > w:
            d.text((x, y), line, font=font, fill=fill); y += lh; line = ch
        else: line += ch
    if line: d.text((x, y), line, font=font, fill=fill); y += lh
    return y

def chips(x, y, items):
    cx = x + 34
    for t, on, new in items:
        w = d.textlength(t, font=F(13)) + 26
        d.rounded_rectangle((cx, y, cx + w, y + 32), radius=16, fill=SOFT if on else CARD, outline=NEW if new else SOFT, width=3 if new else 2)
        d.text((cx + 13, y + 16), t, font=F(13), fill=INK, anchor='lm'); cx += w + 6
    return y + 44

def amount(x, y, label, v):
    d.rounded_rectangle((x + 30, y, x + PW - 30, y + 64), radius=18, fill=CARD, outline=LINE)
    d.text((x + 46, y + 32), label, font=FB(16), fill=INK, anchor='lm')
    d.text((x + PW - 46, y + 32), v, font=FB(22), fill=RED, anchor='rm'); return y + 76

def field(x, y, k, v):
    d.rounded_rectangle((x + 30, y, x + PW - 30, y + 42), radius=14, fill=CARD, outline=LINE)
    d.text((x + 46, y + 21), k, font=F(13), fill=SUB, anchor='lm'); d.text((x + PW - 46, y + 21), v, font=F(14), fill=INK, anchor='rm'); return y + 50

def toast(x, text):
    sy = TOP + PH - 110
    d.rounded_rectangle((x + 26, sy, x + PW - 26, sy + 50), radius=14, fill=(60, 50, 44), outline=NEW, width=3)
    d.text((x + 40, sy + 25), text, font=F(12), fill='white', anchor='lm')
    d.text((x + PW - 42, sy + 25), '復原', font=FB(14), fill=(240, 200, 160), anchor='rm')

# ① 修改頁點「分期 7/12 ›」→ 選要做什麼
x = phone(0, '① 點任一期 → 點「分期 7/12 ›」')
y = TOP + 80
d.text((x + 34, y), '‹  修改記錄', font=FB(16), fill=INK); y += 40
y = amount(x, y, '購物', '$1,234')
y = chips(x, y, [('1/11', False, False), ('測試信用卡', False, False), ('分期 7/12 ›', True, True)])
for k, v in [('分類', '購物'), ('備註', '冰箱')]: y = field(x, y, k, v)
dim(x)
sy = TOP + 380
d.rounded_rectangle((x + 14, sy, x + PW - 14, TOP + PH - 14), radius=24, fill=CARD, outline=NEW, width=3)
yy = sy + 18
d.text((x + 34, yy), '冰箱・分 12 期（記了第 6～12 期）', font=FB(15), fill=INK); yy += 26
d.text((x + 34, yy), '已經過了第 6～8 期，還沒到第 9～12 期', font=F(12), fill=SUB); yy += 34
for t, s in [('整組重新編輯', '記錯了：總額、期數、已繳幾期、日期、分類、備註、店家'),
             ('剩下的期數', '提前結清，或退貨／取消不用再付')]:
    d.rounded_rectangle((x + 30, yy, x + PW - 30, yy + 76), radius=16, fill=BG, outline=SOFT, width=2)
    d.text((x + 46, yy + 12), t + '  ›', font=FB(15), fill=INK)
    wrap(x + 46, yy + 38, s, PW - 100, font=F(12))
    yy += 88
d.text((x + 34, yy + 4), '平常在修改頁改東西，還是只改這一期', font=F(12), fill=SUB)

# ② 整組重新編輯
x = phone(1, '② 整組重新編輯（記一筆的畫面）')
y = TOP + 80
d.text((x + 34, y), '‹  整組重新編輯', font=FB(16), fill=INK); y += 34
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 46), radius=14, fill=SOFT, outline=NEW, width=3)
wrap(x + 42, y + 6, '整組 7 筆（第 6～12 期，包含已經過了的）會照這裡重新拆', PW - 84, font=F(12), fill=INK)
y += 58
y = amount(x, y, '購物', '$14,808')
d.text((x + 40, y - 8), '金額是分期總額（照每期 $1,234 推回來的）', font=F(11), fill=SUB); y += 14
y = chips(x, y, [('12/11', False, False), ('測試信用卡', False, False), ('分 12 期・已繳 5', True, True)])
for k, v in [('分類', '購物'), ('備註', '冰箱'), ('店家', '家電行')]: y = field(x, y, k, v)
y = wrap(x + 36, y + 4, '日期＝第 6 期（記的第一期）那天；分類、帳戶、備註、店家帶點進來那一期的。哪裡錯改哪裡。', PW - 72)
d.rounded_rectangle((x + 30, TOP + PH - 170, x + PW - 30, TOP + PH - 126), radius=18, fill=PRI)
d.text((x + PW / 2, TOP + PH - 148), '儲存', font=FB(16), fill='white', anchor='mm')
toast(x, '已重新記好分期：24 期已繳 5，共 19 筆')

# ③ 剩下的期數：提前結清
x = phone(2, '③ 剩下的期數：提前結清')
dim(x)
y0 = TOP + 90
d.rounded_rectangle((x + 26, y0, x + PW - 26, y0 + 500), radius=22, fill=CARD, outline=NEW, width=3)
yy = y0 + 18
d.text((x + 46, yy), '剩下的期數', font=FB(17), fill=INK); yy += 34
d.text((x + 46, yy), '從哪一期開始', font=FB(13), fill=SUB); yy += 20
d.rounded_rectangle((x + 44, yy, x + PW - 44, yy + 38), radius=12, fill=BG, outline=LINE)
d.text((x + 58, yy + 19), '第 9 期（3/11）起，共 4 期 $4,936', font=F(13), fill=INK, anchor='lm'); yy += 46
wrap(x + 48, yy, '預設是還沒到的第一期，可以改', PW - 100, font=F(11)); yy += 26
for t, on in [('一次付清（提前結清）', True), ('不用付了（退貨、取消）', False)]:
    d.ellipse((x + 46, yy + 2, x + 62, yy + 18), outline=PRI, width=2)
    if on: d.ellipse((x + 50, yy + 6, x + 58, yy + 14), fill=PRI)
    d.text((x + 70, yy), t, font=F(14), fill=INK); yy += 30
yy += 4
d.text((x + 46, yy), '結清金額', font=FB(13), fill=SUB); yy += 20
d.rounded_rectangle((x + 44, yy, x + PW - 44, yy + 38), radius=12, fill=BG, outline=LINE)
d.text((x + 58, yy + 19), '$4,936', font=F(15), fill=INK, anchor='lm'); yy += 44
wrap(x + 48, yy, '照剩下 4 期加起來，銀行有收手續費或少收利息可以改', PW - 100, font=F(11), lh=16); yy += 38
d.text((x + 46, yy), '哪天付', font=FB(13), fill=SUB); yy += 20
d.rounded_rectangle((x + 44, yy, x + PW - 44, yy + 38), radius=12, fill=BG, outline=LINE)
d.text((x + 58, yy + 19), '今天 2/20', font=F(14), fill=INK, anchor='lm'); yy += 50
wrap(x + 48, yy, '第 9～12 期刪掉，改記一筆 $4,936「冰箱 提前結清（第 9～12 期）」，分類、帳戶照原本的', PW - 100, font=F(12), fill=INK)
d.text((x + PW - 140, y0 + 470), '取消', font=FB(14), fill=PRI, anchor='mm')
d.text((x + PW - 70, y0 + 470), '結清', font=FB(14), fill=PRI, anchor='mm')
toast(x, '已提前結清：第 9～12 期改成一筆 $4,936')

# ④ 剩下的期數：不用付了
x = phone(3, '④ 剩下的期數：不用付了')
dim(x)
d.rounded_rectangle((x + 26, y0, x + PW - 26, y0 + 330), radius=22, fill=CARD, outline=NEW, width=3)
yy = y0 + 18
d.text((x + 46, yy), '剩下的期數', font=FB(17), fill=INK); yy += 34
d.text((x + 46, yy), '從哪一期開始', font=FB(13), fill=SUB); yy += 20
d.rounded_rectangle((x + 44, yy, x + PW - 44, yy + 38), radius=12, fill=BG, outline=LINE)
d.text((x + 58, yy + 19), '第 9 期（3/11）起，共 4 期 $4,936', font=F(13), fill=INK, anchor='lm'); yy += 60
for t, on in [('一次付清（提前結清）', False), ('不用付了（退貨、取消）', True)]:
    d.ellipse((x + 46, yy + 2, x + 62, yy + 18), outline=PRI, width=2)
    if on: d.ellipse((x + 50, yy + 6, x + 58, yy + 14), fill=PRI)
    d.text((x + 70, yy), t, font=F(14), fill=INK); yy += 30
yy += 10
wrap(x + 48, yy, '第 9～12 期直接刪掉，已經過了的第 6～8 期保留。銀行有退前面的錢，另外記退款', PW - 100, font=F(12), fill=INK)
d.text((x + PW - 140, y0 + 300), '取消', font=FB(14), fill=PRI, anchor='mm')
d.text((x + PW - 70, y0 + 300), '刪掉', font=FB(14), fill=RED, anchor='mm')
toast(x, '已刪掉第 9～12 期（4 筆）')

img.save('ci-out/inst_manage.png')
