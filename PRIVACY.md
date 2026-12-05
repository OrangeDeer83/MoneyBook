# 記帳本 隱私說明

App 裡「我的 → 關於記帳本」有同樣的內容。

## 你的資料

- 帳本、記錄、設定都存在這支手機裡，開發者收不到，也沒有帳號要登入
- 手機有開 Google 備份的話，記帳資料也會備份到你自己的 Google 帳戶（刷卡通知的原文不會）
- 刷卡通知：只讀你勾選的 App 的通知，其他 App 的通知不看內容；原文只留在這支手機裡 7 天，不放進備份
- 網路：預設不連。開了「上網抓價」才會把股票代號、幣別代碼送給 Yahoo Finance（Yahoo 看得到手機的 IP 位址），不會送出記帳資料
- 備份檔、匯出的 CSV 存在你自己選的地方，請自己保管
- 要刪掉所有資料：「備份與匯入匯出」→ 清除所有資料，或解除安裝 App；Google 帳戶裡的系統備份不會跟著刪，要到 Google 雲端硬碟的「備份」自己刪

## 使用前請知道

- 自動讀刷卡通知、自動計算的結果可能出錯，金額以銀行帳單為準
- 股價和匯率來自 Yahoo Finance，只供參考，不是投資建議，也不保證即時或正確
- 記帳本跟各家銀行、支付 App、Yahoo 都沒有關係
- 換手機或手機壞掉前，請自己建立備份

## 開發者

OrangeDeer83

- GitHub：https://github.com/OrangeDeer83/MoneyBook
- 回報問題、許願：在 GitHub 開 Issue（https://github.com/OrangeDeer83/MoneyBook/issues）

## 開源授權

- jf open 粉圓字型：SIL Open Font License 1.1
- Jetpack Compose、AndroidX、Kotlin：Apache License 2.0
- Material 圖示：Apache License 2.0

授權條文的原文放在 App 裡（`app/src/main/res/raw/`），在「關於記帳本」點一列就能看。
