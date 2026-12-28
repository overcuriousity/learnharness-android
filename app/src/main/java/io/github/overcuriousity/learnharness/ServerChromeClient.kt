package io.github.overcuriousity.learnharness

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * New windows and file pickers. Everything not named here, such as the
 * microphone, the web view refuses by itself.
 */
class ServerChromeClient(
    private val server: ServerAddress,
    private val certificates: ServerWebViewClient,
    private val events: Events,
) : WebChromeClient() {
    interface Events {
        fun openInApp(url: String)

        fun openInBrowser(url: String)

        fun onSignInFailed()

        fun pickFiles(intent: Intent)
    }

    /**
     * A page opens a window before it is known where that leads. So it gets a
     * web view that nobody sees, which goes away as soon as its target is known.
     */
    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
        val window = WebView(view.context)
        window.webViewClient = WindowClient()
        (resultMsg.obj as WebView.WebViewTransport).webView = window
        resultMsg.sendToTarget()
        return true
    }

    private inner class WindowClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            when (linkTarget(server, url)) {
                LinkTarget.STAY -> if (url == "about:blank") return false else events.openInApp(url)
                LinkTarget.SIGN_IN -> return false // Its answer redirects to the provider, which comes here again.
                LinkTarget.BROWSER -> events.openInBrowser(url)
                LinkTarget.BLOCK -> Unit
            }
            close(view)
            return true
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) =
            certificates.onReceivedSslError(view, handler, error)

        override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) =
            certificates.onReceivedHttpAuthRequest(view, handler, host, realm)

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (!request.isForMainFrame) return
            events.onSignInFailed()
            close(view)
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            close(view)
            return true
        }

        private fun close(view: WebView) {
            // Not from inside its own callback.
            Handler(Looper.getMainLooper()).post(view::destroy)
        }
    }

    private var waitingForFiles: ValueCallback<Array<Uri>>? = null

    override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, parameters: FileChooserParams): Boolean {
        waitingForFiles?.onReceiveValue(null)
        waitingForFiles = callback
        // Pages name file endings here, which pickers don't understand; the page checks what it gets anyway.
        val onlyImages = parameters.acceptTypes.filter { it.isNotBlank() }.let { types -> types.isNotEmpty() && types.all { it.startsWith("image/") } }
        val intent = Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(if (onlyImages) "image/*" else "*/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, parameters.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
        try {
            events.pickFiles(intent)
        } catch (_: ActivityNotFoundException) {
            onFilesPicked(null)
        }
        return true
    }

    /** Must be answered also after cancelling, or the page's button stays dead. */
    fun onFilesPicked(data: Intent?) {
        val several = data?.clipData?.let { clip -> List(clip.itemCount) { clip.getItemAt(it).uri } }
        val files = several ?: listOfNotNull(data?.data)
        waitingForFiles?.onReceiveValue(files.filterNotNull().toTypedArray().takeIf { it.isNotEmpty() })
        waitingForFiles = null
    }
}
