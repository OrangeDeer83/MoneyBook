# 圖片、圖示、字型的來源

合規檢查第 18 項（12/5）：App 裡用到的圖片和字型從哪裡來、用什麼授權。
新增圖片時記得補在這裡。

## 自己產生的圖片（使用者用 Google Gemini 產生）

| 圖片 | 位置 | 數量 |
|---|---|---|
| 貼紙圖示：分類 | `app/src/main/res/drawable-nodpi/img_cat_*.png` | 84 |
| 貼紙圖示：帳戶 | `img_acc_*.png` | 18 |
| 貼紙圖示：其他（可以自己選的圖示） | `img_extra_*.png`、`img_pick_*.png` | 19 |
| 貼紙圖示：畫面用（帳本、轉帳…）、統計 | `img_ui_*.png`、`img_stat_*.png` | 8 |
| 吉祥物（6 隻 × 5 種表情；小鹿、小貓、小熊、小兔 1/1 重畫成半身） | `mascot_*.webp`、`mascot_*.png` | 30 |
| 吉祥物動畫用（閉眼 `_blink`、沒有泡泡的想睡 `_base`、泡泡）：用上面的圖以程式改的 | `mascot_*_blink.webp`、`mascot_*_base.webp`、`mascot_bubble.webp` | 13 |
| 吉祥物備用的表情（沒有放進 App） | `docs/mascot-extra/` | 3 |
| App 圖示 | `ic_launcher_fg.png`（底色在 `values/colors.xml` 的 `ic_bg`） | 1 |

- 產生的工具：Google Gemini（使用者 12/5 說明，上面的圖片全部是）
- 上架或商用前，要確認 Gemini 的使用條款允許把產生的圖用在 App 裡（條款會更新，到時候看最新版）

## 程式裡畫的圖示

- `ui/AppIcons.kt` 的 `lineIcon(...)`（`vec:` 開頭的線條圖示）：在程式裡直接寫的向量路徑
- `ui/AppIcons.kt` 的 `icon(...)`（底部分頁、箭頭、錢包…）：Material Design 圖示的路徑，Google，Apache License 2.0
- `Icons.Filled.*`（material-icons-core）：Google，Apache License 2.0

## 字型

- jf open 粉圓（jf-openhuninn 2.1，`res/font/huninn.ttf`）：justfont，SIL Open Font License 1.1；漢字部分源自 Kosugi Maru（Apache License 2.0）
- 條文放在 `res/raw/license_huninn.txt`，App 的「關於記帳本」看得到

## Emoji

- 分類可以選的 emoji 用手機系統的 emoji 字型，App 裡沒有放 emoji 圖片
