package io.github.overcuriousity.learnharness

import android.annotation.SuppressLint
import android.net.http.SslError
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.net.HttpURLConnection
import java.security.cert.X509Certificate

/** Applies the app's rules to what the web view reports about the [server]. */
class ServerWebViewClient(
    private val server: ServerAddress,
    private val settings: AppSettings,
    private val credentials: CredentialStore,
    private val events: Events,
) : WebViewClient() {
    interface Events {
        /** The page is on the screen. */
        fun onPageShown()

        /** [provider] is the host of the login provider if that failed, not the server. */
        fun onPageFailed(reason: String, provider: String?)

        fun onLeave(url: String)

        fun onAddressChanged(path: String)

        /** Ask the user; [answer] must be called exactly once. */
        fun onUnknownCertificate(certificate: X509Certificate, old: String?, answer: (Boolean) -> Unit)

        /** Ask the user; [rejected] is what the server just refused. [answer] must be called exactly once. */
        fun onLoginNeeded(rejected: Login?, answer: (Login?) -> Unit)

        /** The page's process is gone; the web view can't be used any more. */
        fun onPageProcessGone()
    }

    private val login = WebLogin(server)
    private var loginEnded = false

    /** The provider's page that was asked for last. */
    private var providerPage: String? = null

    /** Several requests can fail on the same certificate at once; they share one question. */
    private var askingAbout: String? = null
    private val waiting = mutableListOf<SslErrorHandler>()

    // The whole point of the app's certificate handling: only the certificate
    // the user has confirmed for this server gets through.
    @SuppressLint("WebViewClientOnReceivedSslError")
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        val certificate = error.certificate.x509Certificate
        val (host, port) = originOf(error.url) ?: return handler.cancel()
        if (certificate == null) return handler.cancel()
        val seen = fingerprint(certificate.encoded)
        when (val decision = decideCertificate(server, host, port, seen, settings.pinnedFingerprint)) {
            CertificateDecision.Accept -> handler.proceed()
            CertificateDecision.Refuse -> {
                handler.cancel()
                // Not reported to onReceivedError().
                if (error.url == providerPage) events.onPageFailed(view.context.getString(R.string.provider_certificate), host)
            }
            CertificateDecision.AskFirst -> ask(certificate, seen, null, handler)
            is CertificateDecision.AskChanged -> ask(certificate, seen, decision.old, handler)
        }
    }

    private fun ask(certificate: X509Certificate, seen: String, old: String?, handler: SslErrorHandler) {
        if (askingAbout != null && askingAbout != seen) return handler.cancel()
        waiting += handler
        if (askingAbout == seen) return
        askingAbout = seen
        events.onUnknownCertificate(certificate, old) { trusted ->
            if (trusted) settings.pinnedFingerprint = seen
            askingAbout = null
            val handlers = waiting.toList()
            waiting.clear()
            for (each in handlers) if (trusted) each.proceed() else each.cancel()
        }
    }

    private val waitingForLogin = mutableListOf<HttpAuthHandler>()

    override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) {
        if (!mayLogIn(server, host)) return handler.cancel()
        if (waitingForLogin.isNotEmpty()) {
            waitingForLogin += handler
            return
        }
        val stored = credentials.load()
        if (stored != null && handler.useHttpAuthUsernamePassword()) return handler.proceed(stored.user, stored.password)
        credentials.delete()
        waitingForLogin += handler
        events.onLoginNeeded(rejected = stored) { login ->
            if (login != null) credentials.save(login)
            val handlers = waitingForLogin.toList()
            waitingForLogin.clear()
            for (each in handlers) if (login != null) each.proceed(login.user, login.password) else each.cancel()
        }
    }

    /** Only what the page itself becomes is judged; demos inside it load what they want. */
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame) return false
        val url = request.url.toString()
        when (linkTarget(server, url)) {
            LinkTarget.STAY, LinkTarget.SIGN_IN -> return false
            LinkTarget.BROWSER -> {
                if (login.leadsTo(url)) {
                    providerPage = url
                    return false
                }
                events.onLeave(url)
            }
            LinkTarget.BLOCK -> Unit
        }
        return true
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) events.onPageFailed(error.description.toString(), providerOf(request))
    }

    /** A proxy that finds no LearnHarness behind it answers in its place. */
    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
        if (request.isForMainFrame && response.statusCode in HttpURLConnection.HTTP_BAD_GATEWAY..HttpURLConnection.HTTP_GATEWAY_TIMEOUT) {
            events.onPageFailed("${response.statusCode} ${response.reasonPhrase}".trim(), providerOf(request))
        }
    }

    private fun providerOf(request: WebResourceRequest): String? =
        originOf(request.url.toString())?.takeUnless { (host, port) -> isServer(server, host, port) }?.first

    override fun onPageCommitVisible(view: WebView, url: String) {
        if (loginEnded) view.clearHistory()
        loginEnded = false
        events.onPageShown()
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
        if (login.onPage(url)) loginEnded = true
        val (host, port) = originOf(url) ?: return
        if (isServer(server, host, port)) events.onAddressChanged("/" + url.substringAfter("://").substringAfter('/', ""))
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        events.onPageProcessGone()
        return true
    }
}
