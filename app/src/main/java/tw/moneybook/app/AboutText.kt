package tw.moneybook.app

/**
 * 「關於記帳本」頁的文字（合規檢查第 1、2、3、17、19 項；草圖 ci-out/about_wipe.png ②③）。
 * repo 最上層的 PRIVACY.md 放同一份（GitHub 上看得到，之後上架可以當隱私權政策的網址），
 * AboutTextTest 檢查兩邊一字不差；改這裡要一起改 PRIVACY.md。
 */
object AboutText {
    const val DEVELOPER = "OrangeDeer83"
    const val REPO = "https://github.com/OrangeDeer83/MoneyBook"
    const val ISSUES = "$REPO/issues"

    val DATA: List<String> = listOf(
        "帳本、記錄、設定都存在這支手機裡，開發者收不到，也沒有帳號要登入",
        "手機有開 Google 備份的話，記帳資料也會備份到你自己的 Google 帳戶（刷卡通知的原文不會）",
        "刷卡通知：只讀你勾選的 App 的通知，其他 App 的通知不看內容；原文只留在這支手機裡 7 天，不放進備份",
        "網路：預設不連。開了「上網抓價」才會把股票代號、幣別代碼送給 Yahoo Finance（Yahoo 看得到手機的 IP 位址），不會送出記帳資料",
        "備份檔、匯出的 CSV 存在你自己選的地方，請自己保管",
        "要刪掉所有資料：「備份與匯入匯出」→ 清除所有資料，或解除安裝 App；Google 帳戶裡的系統備份不會跟著刪，要到 Google 雲端硬碟的「備份」自己刪",
    )

    val NOTICE: List<String> = listOf(
        "自動讀刷卡通知、自動計算的結果可能出錯，金額以銀行帳單為準",
        "股價和匯率來自 Yahoo Finance，只供參考，不是投資建議，也不保證即時或正確",
        "記帳本跟各家銀行、支付 App、Yahoo 都沒有關係",
        "換手機或手機壞掉前，請自己建立備份",
    )

    /** 用到的開源軟體；raw 是條文放在 res/raw 的檔名（英文原文，不用連網） */
    class License(val name: String, val license: String, val raw: String)

    val LICENSES: List<License> = listOf(
        License("jf open 粉圓字型", "SIL Open Font License 1.1", "license_huninn"),
        License("Jetpack Compose、AndroidX、Kotlin", "Apache License 2.0", "license_apache"),
        License("Material 圖示", "Apache License 2.0", "license_apache"),
    )
}
