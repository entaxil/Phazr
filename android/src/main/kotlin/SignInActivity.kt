package app.phazr

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.webkit.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.view.*

/** Google's own sign-in page. The app only reads the cookie that YouTube Music has set once it is over, puts it into the safe and empties this window. The password is never seen by it. */
class SignInActivity : ComponentActivity() {
    private var web: WebView? = null
    private var over = false
    private val app get() = (application as PhazrApplication).phazr

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val d = resources.displayMetrics.density; fun dp(n: Int) = (n * d).toInt()
        val place = TextView(this).apply { setTextColor(0xFFF2CB6C.toInt()); textSize = 14f; maxLines = 1; setPadding(dp(8), 0, dp(8), 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f); text = "accounts.google.com" }
        val close = Button(this, null, android.R.attr.borderlessButtonStyle).apply { text = "Cancel"; setTextColor(Color.WHITE); isAllCaps = false; setOnClickListener { finish() } }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(4), dp(4), dp(4)); addView(place); addView(close) }
        val made = runCatching { WebView(this) }.getOrNull()
        if (made == null) { app.say("This device has no Android System WebView"); finish(); return }
        web = made
        val all = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF0A090C.toInt()); addView(top, LinearLayout.LayoutParams(-1, -2)); addView(made, LinearLayout.LayoutParams(-1, 0, 1f)) }
        setContentView(all)
        ViewCompat.setOnApplyWindowInsetsListener(all) { v, i -> val s = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.displayCutout()); v.setPadding(s.left, s.top, s.right, s.bottom); WindowInsetsCompat.CONSUMED }
        made.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; javaScriptCanOpenWindowsAutomatically = false; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; setGeolocationEnabled(false) }
        CookieManager.getInstance().setAcceptCookie(true)
        made.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean { if (!r.isForMainFrame || known(r.url)) return false; app.say("Phazr only opens Google's pages here"); return true }
            override fun doUpdateVisitedHistory(v: WebView, url: String?, reload: Boolean) { place.text = url?.let { android.net.Uri.parse(it).host }.orEmpty() }
            override fun onPageFinished(v: WebView, url: String?) { if (over || android.net.Uri.parse(url.orEmpty()).host != "music.youtube.com") return
                val c = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty(); if ("SAPISID=" !in c) return
                over = true; app.accounts.youtube(c); finish() }
        }
        onBackPressedDispatcher.addCallback(this) { if (made.canGoBack()) made.goBack() else finish() }
        // A fresh window each time: no account of an earlier try is left in it.
        CookieManager.getInstance().removeAllCookies { if (!isDestroyed) made.loadUrl(START) }
    }
    override fun onDestroy() {
        web?.apply { stopLoading(); clearHistory(); clearCache(true); (parent as? android.view.ViewGroup)?.removeView(this); destroy() }; web = null
        if (!isChangingConfigurations) runCatching { CookieManager.getInstance().apply { removeAllCookies(null); flush() }; WebStorage.getInstance().deleteAllData() }
        super.onDestroy()
    }
    companion object {
        private const val START = "https://accounts.google.com/ServiceLogin?service=youtube&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Ddesktop%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F"
        private val GOOGLE = Regex("""(?:.+\.)?(?:youtube\.com|google\.(?:com|[a-z]{2}|co\.[a-z]{2}|com\.[a-z]{2}))""")
        internal fun known(u: android.net.Uri) = u.scheme == "https" && GOOGLE.matches(u.host.orEmpty().lowercase())
    }
}
