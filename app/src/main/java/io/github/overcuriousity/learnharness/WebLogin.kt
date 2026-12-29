package io.github.overcuriousity.learnharness

import android.content.Context
import android.webkit.CookieManager

private const val LOGIN_PAGES = "/auth/"
private const val ACCOUNT_PAGE = "/auth/account"

/**
 * Follows the web interface's own login. It may lead to another site, the
 * user's login provider, and only then may another site be shown in the app.
 */
class WebLogin(private val server: ServerAddress) {
    private var onLoginPage = false
    private var atProvider = false
    private var unfinished = false

    /** Whether [url], an address outside the server, is a step of the login. */
    fun leadsTo(url: String): Boolean {
        if (!onLoginPage && !atProvider || originOf(url) == null) return false
        atProvider = true
        unfinished = true
        return true
    }

    /** A page has opened. True if a login has just ended with it, so that Back must not lead into it again. */
    fun onPage(url: String): Boolean {
        val (host, port) = originOf(url) ?: return false
        if (!isServer(server, host, port)) return false
        val path = pathOf(url)
        val finished = unfinished && (path == ACCOUNT_PAGE || !path.startsWith(LOGIN_PAGES))
        atProvider = false
        onLoginPage = path.startsWith(LOGIN_PAGES)
        unfinished = onLoginPage && path != ACCOUNT_PAGE
        return finished
    }
}

/** Whether the app can open here the next time. */
fun isWorthRemembering(path: String) = !path.startsWith("/api/") && !path.startsWith(LOGIN_PAGES)

/** Forgets the login the web view keeps in a cookie and the one asked for by the app; then calls [done]. */
fun forgetLogin(context: Context, done: () -> Unit) {
    CredentialStore(context).delete()
    CookieManager.getInstance().run {
        removeAllCookies {
            flush()
            done()
        }
    }
}
