package tw.moneybook.app

import android.graphics.Color
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import tw.moneybook.app.ui.LocalAuth
import tw.moneybook.app.ui.MoneyApp
import tw.moneybook.app.ui.MoneyTheme

class MainActivity : ComponentActivity() {
    /** 桌面小工具點下去要開哪一頁：add（記一筆）、reimb（報銷） */
    private val openRequest = mutableStateOf<String?>(null)

    private val vm: MoneyViewModel by lazy { ViewModelProvider(this)[MoneyViewModel::class.java] }

    /** 舊手機（Android 9 以前）用手機的「確認螢幕鎖」畫面解鎖：結果回來 */
    private var credResult: ((Boolean) -> Unit)? = null
    private val credLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val cb = credResult
        credResult = null
        vm.authing = false
        cb?.invoke(r.resultCode == RESULT_OK)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openRequest.value = sharedOpen(intent) ?: intent.getStringExtra("open")
    }

    /** 從別的 App 分享文字過來（欠款分享）：記下文字、打開匯入畫面；不是分享回傳 null */
    private fun sharedOpen(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() ?: return null
        vm.shareText = text
        return "share-import"
    }

    /**
     * 叫出手機的解鎖視窗（指紋、臉或螢幕鎖密碼，見 Lock.kt）：Android 11 以上指紋／臉都可以、也可以改用螢幕鎖；
     * Android 9、10 一樣但要先試指紋；更舊的手機直接開「確認螢幕鎖」的畫面。手機沒有螢幕鎖就是 false
     */
    fun authenticate(title: String, cb: (Boolean) -> Unit) {
        vm.authing = true
        val done: (Boolean) -> Unit = { ok -> vm.authing = false; cb(ok) }
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                val b = android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle(title).setSubtitle("用指紋、臉或螢幕鎖")
                if (Build.VERSION.SDK_INT >= 30) {
                    b.setAllowedAuthenticators(
                        android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } else {
                    @Suppress("DEPRECATION")
                    b.setDeviceCredentialAllowed(true)
                }
                b.build().authenticate(
                    android.os.CancellationSignal(), mainExecutor,
                    object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) = done(true)
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = done(false)
                    },
                )
            } else {
                val km = getSystemService(android.app.KeyguardManager::class.java)
                @Suppress("DEPRECATION")
                val i = km?.createConfirmDeviceCredentialIntent(title, "用螢幕鎖解鎖")
                if (i == null) done(false) else {
                    credResult = cb
                    credLauncher.launch(i)
                }
            }
        } catch (e: Exception) {
            // 叫不出解鎖視窗（不要什麼都沒反應）
            vm.toast("叫不出手機的解鎖視窗：${e.message ?: e.javaClass.simpleName}")
            done(false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openRequest.value = sharedOpen(intent) ?: intent?.getStringExtra("open")
        // 自組小工具過了半夜換天（見 WidgetTick）
        tw.moneybook.app.widget.WidgetTick.schedule(this)
        // 離開、回到 App：超過設定的時間就重新鎖起來（見 Lock.kt）
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) = vm.onLeave(System.currentTimeMillis())
            override fun onStart(owner: LifecycleOwner) = vm.onReturn(System.currentTimeMillis())
        })
        setContent {
            val vm: MoneyViewModel = viewModel()
            val prefs = vm.data.prefs
            val systemDark = isSystemInDarkTheme()
            val dark = when (prefs.dark) {
                1 -> false
                2 -> true
                else -> systemDark
            }
            // 讓狀態列圖示的深淺跟著 App 的深色設定走
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            // 開了解鎖＋「切換 App 時把畫面蓋住」：最近使用的 App 看不到內容、不能截圖
            val secure = prefs.lockOn && prefs.lockSecure
            DisposableEffect(secure) {
                if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                onDispose {}
            }
            CompositionLocalProvider(LocalAuth provides { title, cb -> authenticate(title, cb) }) {
                // 自訂配色要照規則算一整套，配色有變才重算
                val pal = androidx.compose.runtime.remember(prefs.palette, prefs.customPal) { tw.moneybook.app.ui.palOf(prefs) }
                MoneyTheme(pal, dark) {
                    MoneyApp(vm, openRequest.value) { openRequest.value = null }
                }
            }
        }
    }
}
