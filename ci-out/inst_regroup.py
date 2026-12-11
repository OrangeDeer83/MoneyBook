# -*- coding: utf-8 -*-
# 分期：左滑刪除也問整組／單筆、整組刪除可以復原、修改整組分期的期數（使用者 12/12 甲乙都做）
from PIL import Image, ImageDraw, ImageFont

F = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjh.ttc', s)
FB = lambda s: ImageFont.truetype(r'C:\Windows\Fonts\msjhbd.ttc', s)
INK = (77, 59, 49); SUB = (115, 95, 82); PRI = (176, 127, 87); BG = (247, 239, 230); CARD = (255, 252, 248)
SOFT = (239, 221, 203); NEW = (88, 160, 110); LINE = (200, 185, 170); DIM = (120, 110, 100); RED = (200, 90, 80)
PW, PH, GAP, TOP = 360, 760, 18, 64
W = GAP + 4 * (PW + GAP)
img = Image.new('RGB', (W, TOP + PH + 30), 'white')
d = ImageDraw.Draw(img)
d.text((GAP, 16), '分期：左滑也問整組／單筆、整組刪除可以復原、改整組的期數（綠框＝新加或改的；例子：$14,808 分 12 期已繳 5 期）', font=FB(18), fill=(40, 32, 28))

def phone(i, title):
    x = GAP + i * (PW + GAP)
    d.rounded_rectangle((x, TOP, x + PW, TOP + PH), radius=26, fill=DIM)
    d.text((x + 18, TOP + 16), title, font=FB(16), fill='white')
    d.rounded_rectangle((x + 14, TOP + 52, x + PW - 14, TOP + PH - 14), radius=24, fill=BG)
    return x

def row(x, y, title, sub, amt, shift=0, hl=False):
    if shift:
        d.rounded_rectangle((x + 26, y, x + PW - 26, y + 56), radius=18, fill=RED)
        d.text((x + PW - 60, y + 28), '刪除', font=FB(14), fill='white', anchor='mm')
    d.rounded_rectangle((x + 26 - shift, y, x + PW - 26 - shift, y + 56), radius=18, fill=CARD, outline=SOFT)
    d.text((x + 42 - shift, y + 9), title, font=FB(15), fill=INK)
    d.text((x + 42 - shift, y + 32), sub, font=F(12), fill=SUB)
    d.text((x + PW - 40 - shift, y + 28), amt, font=FB(15), fill=RED, anchor='rm')

def dim(x):
    ov = Image.new('RGBA', (PW - 28, PH - 66), (0, 0, 0, 90))
    img.paste(ov, (x + 14, TOP + 52), ov)

def dialog(x, y, h, title):
    d.rounded_rectangle((x + 30, y, x + PW - 30, y + h), radius=22, fill=CARD, outline=NEW, width=3)
    d.text((x + 50, y + 18), title, font=FB(17), fill=INK)

def wrap(x, y, text, w, font=F(13), fill=SUB, lh=20):
    line = ''
    for ch in text:
        if d.textlength(line + ch, font=font) > w:
            d.text((x, y), line, font=font, fill=fill); y += lh; line = ch
        else:
            line += ch
    if line: d.text((x, y), line, font=font, fill=fill); y += lh
    return y

# ① 左滑刪除
x = phone(0, '① 明細左滑分期那筆 → 按刪除')
y = TOP + 80
d.text((x + 34, y), '12 月 11 日 週五', font=FB(13), fill=SUB); y += 26
row(x, y, '購物', '分期 6/12・測試信用卡', '-$1,234', shift=70); y += 66
row(x, y, '午餐', '測試銀行', '-$120'); y += 66
row(x, y, '咖啡', '測試銀行', '-$85'); y += 66
dim(x)
dialog(x, TOP + 300, 230, '刪除分期記錄')
y = wrap(x + 50, TOP + 350, '這筆是分期 6/12（整組記了第 6～12 期，共 7 筆），要只刪這一期，還是整組一起刪？', PW - 100)
by = TOP + 470
for i, (t, c) in enumerate([('取消', PRI), ('只刪這期', PRI), ('整組刪除', RED)]):
    d.text((x + 70 + i * 90, by), t, font=FB(14), fill=c, anchor='mm')
d.text((x + 34, TOP + 560), '以前左滑直接刪掉那一期、不會問；', font=F(12), fill=SUB)
d.text((x + 34, TOP + 580), '現在跟修改頁的垃圾桶一樣先問', font=F(12), fill=SUB)

# ② 刪完可以復原
x = phone(1, '② 刪完下面可以「復原」')
y = TOP + 80
d.text((x + 34, y), '12 月 11 日 週五', font=FB(13), fill=SUB); y += 26
row(x, y, '午餐', '測試銀行', '-$120'); y += 66
row(x, y, '咖啡', '測試銀行', '-$85'); y += 66
sy = TOP + PH - 120
d.rounded_rectangle((x + 26, sy, x + PW - 26, sy + 50), radius=14, fill=(60, 50, 44), outline=NEW, width=3)
d.text((x + 42, sy + 25), '已刪除整組分期「購物」（7 筆）', font=F(13), fill='white', anchor='lm')
d.text((x + PW - 44, sy + 25), '復原', font=FB(14), fill=(240, 200, 160), anchor='rm')
d.text((x + 34, sy - 80), '修改頁垃圾桶的「全部刪除」也一樣', font=F(12), fill=SUB)
d.text((x + 34, sy - 60), '（以前整組刪掉不能復原）；只刪這期', font=F(12), fill=SUB)
d.text((x + 34, sy - 40), '也有復原', font=F(12), fill=SUB)

# ③ 修改頁：分期 6/12 可以點
x = phone(2, '③ 點一期進修改頁 → 點「分期 6/12」')
y = TOP + 80
d.text((x + 34, y), '‹  修改記錄', font=FB(16), fill=INK); y += 44
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 70), radius=18, fill=CARD, outline=LINE)
d.text((x + 46, y + 35), '購物', font=FB(16), fill=INK, anchor='lm')
d.text((x + PW - 46, y + 35), '$1,234', font=FB(24), fill=RED, anchor='rm'); y += 86
cx = x + 34
for t, on, new in [('今天', False, False), ('測試信用卡', False, False), ('分期 6/12 ›', True, True)]:
    w = d.textlength(t, font=F(13)) + 26
    d.rounded_rectangle((cx, y, cx + w, y + 32), radius=16, fill=SOFT if on else CARD, outline=NEW if new else SOFT, width=3 if new else 2)
    d.text((cx + 13, y + 16), t, font=F(13), fill=INK, anchor='lm')
    cx += w + 6
y += 50
y = wrap(x + 36, y, '以前這顆只是顯示、按了沒反應；現在按了打開「修改整組分期」', PW - 72, font=F(12))
y += 10
d.rounded_rectangle((x + 30, y, x + PW - 30, y + 260), radius=18, fill=CARD, outline=LINE)
d.text((x + 46, y + 14), '（其他欄位照舊：分類、備註、店家…）', font=F(12), fill=SUB)
d.text((x + 46, y + 40), '這裡改金額、分類只改這一期', font=F(12), fill=SUB)

# ④ 修改整組分期
x = phone(3, '④ 修改整組分期')
dim(x)
y0 = TOP + 80
dialog(x, y0, 600, '修改整組分期')
y = y0 + 54
d.text((x + 50, y), '分期總額', font=FB(13), fill=SUB); y += 20
d.rounded_rectangle((x + 48, y, x + PW - 48, y + 38), radius=12, fill=BG, outline=LINE)
d.text((x + 62, y + 19), '$14,808', font=F(15), fill=INK, anchor='lm'); y += 44
y = wrap(x + 52, y, '照現在每期 $1,234 × 12 期推回來的，跟帳單不一樣可以改', PW - 104, font=F(11), lh=16) + 6
d.text((x + 50, y), '期數', font=FB(13), fill=SUB); y += 20
cx = x + 48
for t in ['3 期', '6 期', '12 期', '24 期']:
    w = d.textlength(t, font=F(13)) + 22
    on = t == '24 期'
    d.rounded_rectangle((cx, y, cx + w, y + 30), radius=15, fill=PRI if on else BG, outline=SOFT, width=2)
    d.text((cx + 11, y + 15), t, font=F(13), fill='white' if on else INK, anchor='lm')
    cx += w + 5
y += 40
d.text((x + 50, y), '已經繳了幾期', font=FB(13), fill=SUB); y += 20
d.rounded_rectangle((x + 48, y, x + PW - 48, y + 38), radius=12, fill=BG, outline=LINE)
d.text((x + 62, y + 19), '5', font=F(15), fill=INK, anchor='lm'); y += 46
d.text((x + 50, y), '下一期（第 6 期）哪天', font=FB(13), fill=SUB); y += 20
d.rounded_rectangle((x + 48, y, x + PW - 48, y + 38), radius=12, fill=BG, outline=LINE)
d.text((x + 62, y + 19), '2026/12/11（原本第 6 期那天）', font=F(14), fill=INK, anchor='lm'); y += 50
d.rounded_rectangle((x + 46, y, x + PW - 46, y + 70), radius=12, fill=SOFT)
d.text((x + 58, y + 10), '只記第 6～24 期，共 19 筆', font=FB(13), fill=INK)
d.text((x + 58, y + 34), '每期 $617，還要繳 $11,723', font=F(13), fill=INK); y += 82
y = wrap(x + 50, y, '整組 7 筆會換成新的 19 筆：分類、帳戶、備註、店家照這一筆；個別改過的金額會重新拆', PW - 100, font=F(11), lh=16)
by = y0 + 570
d.text((x + PW - 150, by), '取消', font=FB(14), fill=PRI, anchor='mm')
d.text((x + PW - 80, by), '改好了', font=FB(14), fill=PRI, anchor='mm')
d.text((x + 34, TOP + PH - 50), '存好提示「已改成 24 期分期…」可以復原', font=F(12), fill='white')

img.save('ci-out/inst_regroup.png')
