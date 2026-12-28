package io.github.overcuriousity.learnharness

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.annotation.VisibleForTesting
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import java.security.cert.X509Certificate

/** The server's web interface over the whole screen, and the app's own pages on top when they are needed. */
class MainActivity : Activity(), ServerWebViewClient.Events {
    private lateinit var settings: AppSettings
    private lateinit var screen: MessageScreen

    @VisibleForTesting
    internal lateinit var web: WebView
        private set

    /** True while something of the app covers the page. */
    internal val isCovered get() = !web.isVisible || screen.isVisible

    /** The page couldn't be loaded; what the web view shows now is its own error page. */
    private var failed = false
    private val showConnecting = Runnable {
        settings.server?.let { screen.showConnecting(it, openSettings) }
    }
    private val tryAgain = MessageScreen.Action(R.string.try_again) { connect() }
    private val openSettings = MessageScreen.Action(R.string.app_settings) { askForAddress(settings.server?.shown.orEmpty()) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        val root = FrameLayout(this)
        web = WebView(this)
        screen = MessageScreen(this)
        root.addView(web, MATCH_PARENT, MATCH_PARENT)
        root.addView(screen, MATCH_PARENT, MATCH_PARENT)
        setContentView(root)
        fillTheScreen(root)
        setUpWebView()
        if (settings.server == null) askForAddress("") else connect()
    }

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
        }
    }

    private fun askForAddress(current: String) {
        web.removeCallbacks(showConnecting)
        web.stopLoading()
        screen.showAddress(current) { address ->
            settings.server = address
            connect()
        }
    }

    private fun connect() {
        val server = settings.server ?: return askForAddress("")
        failed = false
        screen.hide()
        web.isInvisible = true
        web.webViewClient = ServerWebViewClient(server, settings, CredentialStore(this), this)
        web.removeCallbacks(showConnecting)
        web.postDelayed(showConnecting, CONNECTING_DELAY_MS)
        web.loadUrl(server.origin + settings.lastPath)
    }

    override fun onPageShown() {
        if (failed) return
        web.removeCallbacks(showConnecting)
        web.isVisible = true
        screen.hide()
    }

    override fun onPageFailed(reason: String) {
        // After "Cancel" the refused connection fails too; that answer is on the screen already.
        if (failed) return
        val server = settings.server ?: return
        fail { screen.showUnreachable(server, reason, tryAgain, openSettings) }
    }

    private fun fail(show: () -> Unit) {
        failed = true
        web.removeCallbacks(showConnecting)
        show()
    }

    override fun onAddressChanged(path: String) {
        if (!failed && !path.startsWith("/api/")) settings.lastPath = path
    }

    override fun onUnknownCertificate(certificate: X509Certificate, old: String?, answer: (Boolean) -> Unit) {
        val server = settings.server ?: return answer(false)
        web.removeCallbacks(showConnecting)
        screen.showCertificate(server, certificate, old, trust = {
            continueConnecting()
            answer(true)
        }, cancel = {
            fail {
                if (old == null) askForAddress(server.shown) else screen.showCertificateRefused(tryAgain, openSettings)
            }
            answer(false)
        })
    }

    override fun onLoginNeeded(rejected: Login?, answer: (Login?) -> Unit) {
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

    override fun onPageProcessGone() = recreate()

    private companion object {
        /** Quick connections shouldn't cost an extra redraw of the screen. */
        const val CONNECTING_DELAY_MS = 1000L
    }
}
