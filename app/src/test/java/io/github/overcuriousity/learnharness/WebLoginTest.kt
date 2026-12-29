package io.github.overcuriousity.learnharness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebLoginTest {
    private val login = WebLogin(ServerAddress("learn.example.org", 443))
    private val server = "https://learn.example.org"
    private val provider = "https://id.example.net/authorize?x=1"

    @Test
    fun otherSitesLeaveTheAppUnlessThePageBelongsToTheLogin() {
        assertFalse(login.leadsTo(provider))
        for (page in listOf("/", "/chat/new?next=/auth/", "/authors", "/x/auth/sign-in")) {
            login.onPage(server + page)
            assertFalse(page, login.leadsTo(provider))
        }
        for (page in listOf("/auth/sign-in?next=%2Fchat", "/auth/account", "/auth/oidc/callback?code=1")) {
            login.onPage(server + page)
            assertTrue(page, login.leadsTo(provider))
        }
    }

    @Test
    fun theProviderMayLeadOnUntilTheServerIsBack() {
        login.onPage("$server/auth/sign-in")
        assertTrue(login.leadsTo(provider))
        assertFalse(login.onPage(provider))
        assertTrue(login.leadsTo("https://second-step.example.net/"))
        assertFalse(login.onPage("https://second-step.example.net/"))
        assertTrue(login.onPage("$server/chat/new"))
        assertFalse(login.leadsTo(provider))
    }

    @Test
    fun onlyEncryptedPagesAreStepsOfTheLogin() {
        login.onPage("$server/auth/sign-in")
        for (url in listOf("http://id.example.net/", "mailto:a@example.net", "intent://x")) assertFalse(url, login.leadsTo(url))
    }

    @Test
    fun aLoginEndsOnceWithThePageBehindIt() {
        fun pages(vararg paths: String) = paths.map { login.onPage(server + it) }
        assertEquals(listOf(false, false), pages("/", "/chat/new"))
        assertEquals(listOf(false, true, false), pages("/auth/sign-in", "/chat/new", "/chat/1"))
        assertEquals("a refused provider account", listOf(false, false, true), pages("/auth/sign-in", "/auth/oidc/callback?x", "/"))
        assertEquals("looking at the account", listOf(false, false), pages("/auth/account", "/"))
        login.onPage("$server/auth/account")
        login.leadsTo(provider)
        assertEquals("connecting the provider", listOf(true, false), pages("/auth/account", "/"))
    }

    @Test
    fun theAppDoesNotReopenOnLoginPages() {
        assertTrue(isWorthRemembering("/chat/1?x=/auth/"))
        assertTrue(isWorthRemembering("/authors"))
        assertFalse(isWorthRemembering("/auth/sign-in?next=%2F"))
        assertFalse(isWorthRemembering("/api/chats"))
    }
}
