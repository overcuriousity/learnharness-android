package io.github.overcuriousity.learnharness

import org.junit.Assert.assertEquals
import org.junit.Test

class LinksTest {
    private val server = ServerAddress("learn.example.org", 8443)

    private fun check(expected: LinkTarget, vararg urls: String) {
        for (url in urls) assertEquals(url, expected, linkTarget(server, url))
    }

    @Test
    fun theServersPagesStay() = check(
        LinkTarget.STAY,
        "https://learn.example.org:8443/",
        "https://LEARN.example.org:8443/chat/1?x=1#y",
        "about:blank",
    )

    @Test
    fun theSignInAddressIsSpecial() {
        check(LinkTarget.SIGN_IN, "https://learn.example.org:8443/api/subscriptions/browser?id=1")
        check(LinkTarget.STAY, "https://learn.example.org:8443/api/subscriptions/browser2", "https://learn.example.org:8443/x?/api/subscriptions/browser")
        check(LinkTarget.BROWSER, "https://other.example/api/subscriptions/browser?id=1")
    }

    @Test
    fun otherSitesOpenInTheBrowser() = check(
        LinkTarget.BROWSER,
        "https://example.org/",
        "http://learn.example.org:8443/",
        "https://learn.example.org/",
        "https://learn.example.org:8443@evil.example/",
        "https://learn.example.org.evil.example:8443/",
        "mailto:someone@example.org",
    )

    @Test
    fun nothingElseIsOpened() = check(
        LinkTarget.BLOCK,
        "javascript:alert(1)", "file:///etc/hosts", "content://x/y", "intent://x#Intent;end", "market://x", "data:text/html,x", "about:srcdoc", "not a url", "",
    )

    @Test
    fun onlyTheServerGetsTheLogin() {
        assertEquals(true, mayLogIn(server, "learn.example.org"))
        assertEquals(true, mayLogIn(server, "LEARN.example.org"))
        for (host in listOf("other.example", "learn.example.org.evil.example", "example.org", "")) assertEquals(host, false, mayLogIn(server, host))
        val ipv6 = ServerAddress("[fd00::1]", 443)
        assertEquals(true, mayLogIn(ipv6, "[fd00::1]"))
        assertEquals(true, mayLogIn(ipv6, "fd00::1"))
    }

    @Test
    fun theDefaultPortMayBeWritten() {
        val plain = ServerAddress("learn.example.org", 443)
        assertEquals(LinkTarget.STAY, linkTarget(plain, "https://learn.example.org:443/a"))
        assertEquals(LinkTarget.STAY, linkTarget(plain, "https://learn.example.org/a b|c"))
        assertEquals(LinkTarget.STAY, linkTarget(ServerAddress("[fd00::1]", 443), "https://[fd00::1]/a"))
    }
}
