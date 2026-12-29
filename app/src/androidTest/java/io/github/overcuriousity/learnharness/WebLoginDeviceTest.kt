package io.github.overcuriousity.learnharness

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.webkit.CookieManager
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.isInternal
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.overcuriousity.learnharness.AppRobot.Companion.onMain
import io.github.overcuriousity.learnharness.AppRobot.Companion.waitUntil
import mockwebserver3.MockResponse
import okhttp3.Headers
import org.hamcrest.CoreMatchers.not
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The login of the web interface itself, against a server that behaves like it. */
@RunWith(AndroidJUnit4::class)
class WebLoginDeviceTest {
    private lateinit var app: AppRobot
    private lateinit var server: TestServer

    private val cookie = "__Host-learnharness-session"
    private val style = "<style>button, a { display: block; font-size: 40px; margin: 30px }</style>"

    private fun signedIn(headers: Headers) = "$cookie=valid" in headers["Cookie"].orEmpty()
    private fun redirect(to: String, setCookie: Boolean = false) = MockResponse.Builder().code(303).addHeader("Location", to)
        .apply { if (setCookie) addHeader("Set-Cookie", "$cookie=valid; Path=/; Max-Age=7776000; HttpOnly; Secure; SameSite=Lax") }.build()

    @Before
    fun start() {
        app = AppRobot()
        server = TestServer {
            val path = it.target.substringBefore('?')
            when {
                path == "/auth/sign-in" && it.method == "POST" -> redirect("/chat/new", setCookie = true)
                path == "/auth/sign-in" -> TestServer.page(
                    "Sign in",
                    """$style<form method="post" action="/auth/sign-in"><button id="password">x</button></form><a id="sso" href="/auth/oidc/start">x</a>""",
                )
                path == "/auth/oidc/start" -> redirect("https://provider.invalid/authorize")
                path.startsWith("/api/") -> MockResponse.Builder().code(if (signedIn(it.headers)) 200 else 401).body("{}").build()
                !signedIn(it.headers) -> redirect("/auth/sign-in?next=/chat/new")
                else -> TestServer.page("Page $path", """$style<a id="other" href="https://other.invalid/">x</a>""")
            }
        }
        AppSettings(AppRobot.context).apply { server = this@WebLoginDeviceTest.server.address; pinnedFingerprint = this@WebLoginDeviceTest.server.fingerprint }
        Intents.init()
        intending(not(isInternal())).respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
    }

    @After
    fun stop() {
        Intents.release()
        app.close()
        server.close()
    }

    private fun sent() = Intents.getIntents().filter { it.component?.packageName != AppRobot.context.packageName }

    @Test
    fun aPasswordLoginStaysAndBackDoesNotReturnToIt() {
        app.launch().waitForPage("Sign in")
        assertEquals("the sign-in page is not where to reopen", "/", AppSettings(AppRobot.context).lastPath)
        app.click("password")
        app.waitForPage("Page /chat/new")
        app.restart()
        app.waitForPage("Page /chat/new")
        app.back()
        waitUntil({ "the app is still open" }) { app.isClosed() }
    }

    /** The provider doesn't exist, so the app names it. What counts is that the browser wasn't asked. */
    @Test
    fun theProviderOpensInTheApp() {
        app.launch().waitForPage("Sign in")
        app.click("sso")
        app.waitForText("provider.invalid")
        assertEquals(emptyList<Any>(), sent())
        app.tap("Try again")
        app.waitForPage("Sign in")
    }

    @Test
    fun afterTheLoginOtherSitesOpenInTheBrowserAgain() {
        app.launch().waitForPage("Sign in")
        app.click("password")
        app.waitForPage("Page /chat/new")
        app.click("other")
        waitUntil({ "sent ${sent()}" }) { sent().size == 1 }
        assertEquals("https://other.invalid/", sent().single().dataString)
    }

    @Test
    fun forgettingTheLoginDeletesTheCookie() {
        app.launch().waitForPage("Sign in")
        app.click("password")
        app.waitForPage("Page /chat/new")
        val cookies = onMain { CookieManager.getInstance() }
        assertTrue(cookie in cookies.getCookie(server.address.origin).orEmpty())
        val done = CountDownLatch(1)
        onMain { forgetLogin(AppRobot.context) { done.countDown() } }
        assertTrue(done.await(10, TimeUnit.SECONDS))
        assertEquals(null, cookies.getCookie(server.address.origin))
    }
}
