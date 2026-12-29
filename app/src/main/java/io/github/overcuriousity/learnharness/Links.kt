package io.github.overcuriousity.learnharness

enum class LinkTarget {
    /** Load it in the app. */
    STAY,

    /** Hand it to the tablet's browser. */
    BROWSER,

    /** The server's one-use sign-in address: follow its redirect, then hand that to the browser. */
    SIGN_IN,

    /** Do nothing. */
    BLOCK,
}

private val WEB_URL = Regex("""(https?)://([^/?#\\]*)([^?#]*).*""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private const val SIGN_IN_PATH = "/api/subscriptions/browser"

/** Splits "host" or "host:port"; null for anything with a user name in it. */
internal fun hostAndPort(authority: String, defaultPort: Int): Pair<String, Int>? {
    if ('@' in authority) return null
    val colon = authority.lastIndexOf(':').takeIf { it > authority.lastIndexOf(']') } ?: return authority to defaultPort
    return authority.substring(0, colon) to (authority.substring(colon + 1).toIntOrNull() ?: return null)
}

internal fun isServer(server: ServerAddress, host: String, port: Int) =
    host.equals(server.host, ignoreCase = true) && port == server.port

fun linkTarget(server: ServerAddress, url: String): LinkTarget {
    if (url == "about:blank") return LinkTarget.STAY
    if (url.startsWith("mailto:", ignoreCase = true)) return LinkTarget.BROWSER
    val (scheme, authority, path) = WEB_URL.matchEntire(url)?.destructured ?: return LinkTarget.BLOCK
    val (host, port) = hostAndPort(authority, 443) ?: return LinkTarget.BROWSER
    if (!scheme.equals("https", ignoreCase = true) || !isServer(server, host, port)) return LinkTarget.BROWSER
    return if (path == SIGN_IN_PATH) LinkTarget.SIGN_IN else LinkTarget.STAY
}

/** Host and port of an https address, or null for everything else. */
internal fun originOf(url: String): Pair<String, Int>? {
    val (scheme, authority) = WEB_URL.matchEntire(url)?.destructured ?: return null
    return if (scheme.equals("https", ignoreCase = true)) hostAndPort(authority, 443) else null
}

/** The path of a web address, without what follows it. */
internal fun pathOf(url: String): String = WEB_URL.matchEntire(url)?.groupValues?.get(3).orEmpty()

/** Whether [host], as the web view names it when a login is asked for, is the server. It leaves out the port. */
internal fun mayLogIn(server: ServerAddress, host: String) =
    host.removeSurrounding("[", "]").equals(server.host.removeSurrounding("[", "]"), ignoreCase = true)
