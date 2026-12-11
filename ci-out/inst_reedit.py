# -*- coding: utf-8 -*-
# 分期整組重新編輯（使用者 12/12：什麼時候會改？應該只有填錯數字或時間）→ 用記一筆的畫面帶入當初的內容，整組換掉
from PIL import Image, ImageDraw, ImageFont

F = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjh.ttc', s)
FB = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjhbd.ttc', s)
INK = (77, 59, 49); SUB = (115, 95, 82); PRI = (176, 127, 87); BG = (247, 239, 230); CARD = (255, 252, 248)
SOFT = (239, 221, 203); NEW = (88, 160, 110); LINE = (200, 185, 170); DIM = (120, 110, 100); RED = (200, 90, 80)
PW, PH, GAP, TOP = 360, 760, 18, 64
W = GAP + 3 * (PW + GAP)
img = Image.new('RGB', (W, TOP + PH + 30), 'white')
d = ImageDraw.Draw(img)
d.text((GAP, 16), '分期記錯了：整組重新編輯（綠框＝新加或改的；例子：$14,808 分 12 期已繳 5 期，記成第 6～12 期）', font=FB(18), fill=(40, 32, 28))

def phone(i, title):
    x = GAP + i * (PW + GAP)
    d.rounded_rectangle((x, TOP, x + PW, TOP + PH), radius=26, fill=DIM)
    d.text((x + 18, TOP + 16), title, font=FB(16), fill='white')
    d.rounded_rectangle((x + 14, TOP + 52, x + PW - 14, TOP + PH - 14), radius=24, fill=BG)
    return x

def wrap(x, y, text, w, font=F(12), fill=SUB, lh=18):
    line = ''
    for ch in text:
        if d.textlength(line + ch, font=font) > w:
            d.text((x, y), line, font=font, fill=fill); y += lh; line = ch
        else:
            line += ch
    if line: d.text((x, y), line, font=font, fill=fill); y += lh
    return y

def chips(x, y, items):
    cx = x + 34
    for t, on, new in items:
        w = d.textlength(t, font=F(13)) + 26
        d.rounded_rectangle((cx, y, cx + w, y + 32), radius=16, fill=SOFT if on else CARD, outline=NEW if new else SOFT, width=3 if new else 2)
        d.text((cx + 13, y + 16), t, font=F(13), fill=INK, anchor='lm')
        cx += w + 6
    return y + 44

def amount(x, y, label, v):
    d.rounded_rectangle((x + 30, y, x + PW - 30, y + 70), radius=18, fill=CARD, outline=LINE)
    d.text((x + 46, y + 35), label, font=FB(16), fill=INK, anchor='lm')
    d.text((x + PW - 46, y + 35), v, font=FB(24), fill=RED, anchor='rm')
    return y + 84

def field(x, y, k, v):
    d.rounded_rectangle((x + 30, y, x + PW - 30, y + 44), radius=14, fill=CARD, outline=LINE)
    d.text((x + 46, y + 22), k, font=F(13), fill=SUB, anchor='lm')
    d.text((x + PW - 46, y + 22), v, font=F(14), fill=INK, anchor='rm')
    return y + 52

# ① 修改一期（跟現在一樣，只改這一期）
x = phone(0, '① 點某一期：修改這一期（跟現在一樣）')
y = TOP + 80
d.text((x + 34, y), '‹  修改記錄', font=FB(16), fill=INK); y += 44
y = amount(x, y, '購物', '$1,234')
y = chips(x, y, [('12/11', False, False), ('測試信用卡', False, False), ('分期 6/12 ›', True, True)])
for k, v in [('分類', '購物'), ('備註', '新冰箱'), ('店家', '家電行')]:
    y = field(x, y, k, v)
y += 6
y = wrap(x + 36, y, '在這裡改金額、分類、備註，按儲存只改這一期（跟現在一樣）。', PW - 72)
y += 10
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 110), radius=16, fill=CARD, outline=NEW, width=3)
y2 = wrap(x + 44, y + 12, '點「分期 6/12 ›」：當初記錯了（總額、期數、已繳幾期、日期、分類…），整組重新編輯', PW - 90, font=F(13), fill=INK, lh=20)

# ② 整組重新編輯：記一筆的畫面帶入當初的內容
x = phone(1, '② 整組重新編輯（記一筆的畫面）')
y = TOP + 80
d.text((x + 34, y), '‹  修改整組分期', font=FB(16), fill=INK); y += 34
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 46), radius=14, fill=SOFT, outline=NEW, width=3)
wrap(x + 42, y + 6, '整組 7 筆（第 6～12 期）會照這裡重新拆，可以復原', PW - 84, font=F(12), fill=INK)
y += 58
y = amount(x, y, '購物', '$14,808')
d.text((x + 40, y - 10), '金額是分期總額（照每期 $1,234 推回來的）', font=F(11), fill=SUB); y += 12
y = chips(x, y, [('12/11', False, False), ('測試信用卡', False, False), ('分 12 期・已繳 5', True, True)])
for k, v in [('分類', '購物'), ('備註', '新冰箱'), ('店家', '家電行')]:
    y = field(x, y, k, v)
y += 6
y = wrap(x + 36, y, '日期＝下一期（第 6 期）那天；分類、帳戶、備註、店家帶的是點進來那一期的。哪裡錯改哪裡。', PW - 72)
d.rounded_rectangle((x + 30, TOP + PH - 90, x + PW - 30, TOP + PH - 44), radius=18, fill=PRI)
d.text((x + PW / 2, TOP + PH - 67), '儲存', font=FB(16), fill='white', anchor='mm')

# ③ 例：期數填錯，點分期改成 24 期
x = phone(2, '③ 例：期數填錯 → 點「分 12 期」改 24')
y = TOP + 80
ov = Image.new('RGBA', (PW - 28, PH - 66), (0, 0, 0, 90)); img.paste(ov, (x + 14, TOP + 52), ov)
d.rounded_rectangle((x + 30, y + 60, x + PW - 30, y + 400), radius=22, fill=CARD)
yy = y + 78
d.text((x + 50, yy), '分期付款（跟記一筆一樣）', font=FB(16), fill=INK); yy += 36
cx = x + 48
for t in ['3 期', '6 期', '12 期', '24 期']:
    w = d.textlength(t, font=F(13)) + 22; on = t == '24 期'
    d.rounded_rectangle((cx, yy, cx + w, yy + 30), radius=15, fill=PRI if on else BG, outline=SOFT, width=2)
    d.text((cx + 11, yy + 15), t, font=F(13), fill='white' if on else INK, anchor='lm'); cx += w + 5
yy += 44
d.text((x + 50, yy), '已經繳了幾期：5', font=F(14), fill=INK); yy += 34
d.text((x + 50, yy), '只記第 6～24 期，共 19 筆', font=FB(13), fill=INK); yy += 22
d.text((x + 50, yy), '每期 $617，還要繳 $11,723', font=F(13), fill=INK); yy += 40
d.text((x + PW - 60, yy), '好', font=FB(15), fill=PRI, anchor='mm')
sy = TOP + PH - 120
d.rounded_rectangle((x + 26, sy, x + PW - 26, sy + 50), radius=14, fill=(60, 50, 44), outline=NEW, width=3)
d.text((x + 40, sy + 25), '已改成 24 期分期（已繳 5 期），共 19 筆', font=F(12), fill='white', anchor='lm')
d.text((x + PW - 42, sy + 25), '復原', font=FB(14), fill=(240, 200, 160), anchor='rm')
d.text((x + 34, sy - 30), '按儲存後：', font=F(12), fill='white')

img.save('ci-out/inst_reedit.png')
