package io.github.overcuriousity.learnharness

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Point
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import org.json.JSONObject
import java.security.cert.X509Certificate

/** The server's web interface over the whole screen, and the app's own pages on top when they are needed. */
class MainActivity : Activity(), ServerWebViewClient.Events, ServerChromeClient.Events {
    private lateinit var settings: AppSettings
    private lateinit var screen: MessageScreen
    private lateinit var note: TextView

    @VisibleForTesting
    internal lateinit var web: WebView
        private set

    /** True while something of the app covers the page. */
    internal val isCovered get() = !web.isVisible || screen.isVisible

    /** The page couldn't be loaded; what the web view shows now is its own error page. */
    private var failed = false
    private var startOfHistory = false
    private var chrome: ServerChromeClient? = null
    private val showConnecting = Runnable {
        settings.server?.let { screen.showConnecting(it, openSettings) }
    }
    private val tryAgain = MessageScreen.Action(R.string.try_again) { connect() }
    private val openSettings = MessageScreen.Action(R.string.app_settings) {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    /** The settings that the page on the screen was loaded with. */
    private data class Loaded(val server: ServerAddress?, val certificate: String?, val look: Boolean)
    private var loaded: Loaded? = null
    private var shownTextPercent = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        val root = FrameLayout(this)
        web = WebView(this)
        screen = MessageScreen(this)
        root.addView(web, MATCH_PARENT, MATCH_PARENT)
        root.addView(screen, MATCH_PARENT, MATCH_PARENT)
        note = layoutInflater.inflate(R.layout.note, root, false) as TextView
        root.addView(note)
        setContentView(root)
        fillTheScreen(root)
        setUpWebView()
        handleBack()
    }

    /** Back from the app's settings: apply what has changed, and load nothing if nothing has. */
    override fun onResume() {
        super.onResume()
        if (loaded != current()) connect() else if (shownTextPercent != settings.textPercent) onWidthChanged()
    }

    /** The web view writes a new login to its storage only now and then. */
    override fun onPause() {
        CookieManager.getInstance().flush()
        super.onPause()
    }

    private fun current() = Loaded(settings.server, settings.pinnedFingerprint, settings.ePaperLook)

    override fun onDestroy() {
        web.removeCallbacks(showConnecting)
        web.destroy()
        super.onDestroy()
    }

    private fun fillTheScreen(root: View) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, root).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        // The keyboard has to shrink the page, or it covers the input box.
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val taken = insets.getInsets(WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(taken.left, taken.top, taken.right, taken.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    @SuppressLint("SetJavaScriptEnabled") // The web interface is a script; only the user's own server is loaded.
    private fun setUpWebView() {
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            setSupportMultipleWindows(true)
            // The page script says how wide the page is; it is then shown as large as it fits.
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
            // Text size has its own setting in the app; Android's would break the page's layout.
            textZoom = 100
        }
        web.setDownloadListener { _, _, _, _, _ -> say(R.string.no_downloads) }
        web.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) onWidthChanged()
        }
    }

    // ---- The script in the page

    private val pageJs by lazy { assets.open("page.js").use { it.readBytes().decodeToString() } }
    private val pageCss by lazy { assets.open("eink.css").use { it.readBytes().decodeToString() } }
    private var pageScript: ScriptHandler? = null

    private fun pageWidth(): Int {
        shownTextPercent = settings.textPercent
        val display = displaySize()
        return layoutWidth(if (web.width > 0) web.width else display.x, minOf(display.x, display.y), settings.textPercent)
    }

    /** The whole display, also when the app has only a part of it. */
    private fun displaySize(): Point {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return windowManager.maximumWindowMetrics.bounds.let { Point(it.width(), it.height()) }
        }
        @Suppress("DEPRECATION")
        return Point().also(windowManager.defaultDisplay::getRealSize)
    }

    /** Only the server's pages get the script and can answer the app. */
    @SuppressLint("RequiresFeature") // connect() has checked the engine's version.
    private fun installPageScript(server: ServerAddress) {
        pageScript?.remove()
        pageScript = WebViewCompat.addDocumentStartJavaScript(
            web, buildPageScript(pageJs, pageCss, pageWidth(), settings.ePaperLook), setOf(server.origin),
        )
    }

    @SuppressLint("RequiresFeature")
    private fun listenToPage(server: ServerAddress) {
        WebViewCompat.removeWebMessageListener(web, PAGE_CHANNEL)
        WebViewCompat.addWebMessageListener(web, PAGE_CHANNEL, setOf(server.origin)) { _, message, _, isMainFrame, _ ->
            if (isMainFrame) onPageMessage(server, message.data.orEmpty())
        }
    }

    private fun onPageMessage(server: ServerAddress, message: String) {
        when (runCatching { JSONObject(message).getString("type") }.getOrNull()) {
            "settings" -> openSettings.run()
            "refused" -> if (!failed) fail { screen.showRefused(server, tryAgain, openSettings) }
        }
    }

    private fun onWidthChanged() {
        if (pageScript == null) return // Nothing is loaded yet; connect() uses the width of that moment.
        installPageScript(settings.server ?: return)
        web.evaluateJavascript("window.__lhApp && __lhApp.setWidth(${pageWidth()})", null)
    }

    // ---- Which screen shows

    private fun askForAddress(current: String) {
        web.removeCallbacks(showConnecting)
        web.stopLoading()
        screen.showAddress(current) { address ->
            settings.server = address
            connect()
        }
    }

    private fun connect() {
        web.removeCallbacks(showConnecting)
        loaded = current()
        val engine = WebViewCompat.getCurrentWebViewPackage(this)?.versionName
        if (!isEngineNewEnough(engine)) return screen.showOldEngine(engine, tryAgain, openSettings)
        val server = settings.server ?: return askForAddress("")
        failed = false
        startOfHistory = true
        screen.hide()
        web.isInvisible = true
        val client = ServerWebViewClient(server, settings, CredentialStore(this), this)
        web.webViewClient = client
        chrome = ServerChromeClient(server, client, this)
        web.webChromeClient = chrome
        installPageScript(server)
        listenToPage(server)
        web.postDelayed(showConnecting, CONNECTING_DELAY_MS)
        web.loadUrl(server.origin + settings.lastPath)
    }

    override fun onPageShown() {
        if (failed) return
        web.removeCallbacks(showConnecting)
        web.isVisible = true
        // Back must not lead to the page of an earlier attempt or server.
        if (startOfHistory) web.clearHistory()
        startOfHistory = false
        screen.hide()
    }

    override fun onPageFailed(reason: String, provider: String?) {
        // After "Cancel" the refused connection fails too; that answer is on the screen already.
        if (failed) return
        val server = settings.server ?: return
        fail {
            if (provider == null) screen.showUnreachable(server, reason, tryAgain, openSettings)
            else screen.showProviderFailed(provider, reason, tryAgain, openSettings)
        }
    }

    private fun fail(show: () -> Unit) {
        failed = true
        web.removeCallbacks(showConnecting)
        show()
    }

    override fun onAddressChanged(path: String) {
        if (!failed && isWorthRemembering(path)) settings.lastPath = path
    }

    override fun onUnknownCertificate(certificate: X509Certificate, old: String?, answer: (Boolean) -> Unit) {
        val server = settings.server ?: return answer(false)
        if (failed) return answer(false) // The user has just refused; what is left of the page asks again.
        web.removeCallbacks(showConnecting)
        screen.showCertificate(server, certificate, old, trust = {
            continueConnecting()
            answer(true)
            loaded = current()
        }, cancel = {
            fail {
                if (old == null) askForAddress(server.shown) else screen.showCertificateRefused(tryAgain, openSettings)
            }
            answer(false)
        })
    }

    override fun onLoginNeeded(rejected: Login?, answer: (Login?) -> Unit) {
        if (failed) return answer(null) // The same: the page shown instead asks once more.
        web.removeCallbacks(showConnecting)
        screen.showLogin(rejected, onLogin = {
            continueConnecting()
            answer(it)
        }, cancel = {
            fail { screen.showLoginMissing(tryAgain, openSettings) }
            answer(null)
        })
    }

    /** After a question: back to the page if there is one, else wait for it. */
    private fun continueConnecting() {
        screen.hide()
        if (!web.isVisible) web.postDelayed(showConnecting, CONNECTING_DELAY_MS)
    }

    // ---- Out of the page

    override fun onLeave(url: String) = openInBrowser(url)

    override fun openInApp(url: String) = web.loadUrl(url)

    override fun openInBrowser(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            say(R.string.no_app_for_link)
        }
    }

    override fun onSignInFailed() = say(R.string.sign_in_failed)

    @Suppress("DEPRECATION") // The replacement would need another library.
    override fun pickFiles(intent: Intent) = startActivityForResult(intent, PICK_FILES)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == PICK_FILES) chrome?.onFilesPicked(if (resultCode == RESULT_OK) data else null)
    }

    private fun handleBack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::goBack)
        }
    }

    @Deprecated("Deprecated in Java")
    @SuppressLint("GestureBackNavigation") // Only called where handleBack() does nothing.
    override fun onBackPressed() = goBack()

    private fun goBack() {
        if (!isCovered && web.canGoBack()) web.goBack() else finish()
    }

    /** Like a toast, but without its fading, which leaves traces on e-paper. */
    private fun say(text: Int) {
        note.setText(text)
        note.isVisible = true
        note.removeCallbacks(hideNote)
        note.postDelayed(hideNote, NOTE_MS)
    }

    private val hideNote = Runnable { note.isVisible = false }

    override fun onPageProcessGone() = recreate()

    private companion object {
        /** Quick connections shouldn't cost an extra redraw of the screen. */
        const val CONNECTING_DELAY_MS = 1000L

        const val NOTE_MS = 5000L

        const val PICK_FILES = 1

        /** The object through which the page script talks to the app. */
        const val PAGE_CHANNEL = "lhApp"
    }
}
