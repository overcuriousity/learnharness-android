package io.github.overcuriousity.learnharness

import android.content.pm.ActivityInfo
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.overcuriousity.learnharness.AppRobot.Companion.settle
import io.github.overcuriousity.learnharness.AppRobot.Companion.waitUntil
import java.io.File
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectTest {
    private lateinit var app: AppRobot
    private val open = mutableListOf<AutoCloseable>()

    @Before
    fun start() { app = AppRobot().also(open::add) }

    @After
    fun stop() = open.reversed().forEach { it.close() }

    private fun server(port: Int = 0, answer: (mockwebserver3.RecordedRequest) -> MockResponse? = { null }) =
        TestServer(port, answer).also(open::add)

    @Test
    fun firstStartAsksForTheAddress() {
        app.launch().waitForText("Server address")
        app.type("http://learn.example.org")
        app.tap("Connect")
        app.waitForText("Only https:// addresses work.")
        assertTrue(app.isShown("Server address"))
    }

    @Test
    fun anUnknownCertificateIsShownBeforeAnythingIsSent() {
        val server = server()
        app.launch().waitForText("Server address")
        app.type("localhost:${server.port}")
        app.tap("Connect")
        app.waitForText("Trust this server?")
        assertTrue(app.isShown(server.fingerprint))
        assertTrue(app.isShown(server.name))
        assertTrue(app.isShown("Valid until"))
        settle()
        assertEquals(0, server.requests.size)

        app.tap("Trust this certificate")
        app.waitForPage("Page /")
        assertEquals(server.fingerprint, AppSettings(AppRobot.context).pinnedFingerprint)
    }

    @Test
    fun cancellingTheCertificateGoesBackToTheAddress() {
        val server = server()
        app.launch().waitForText("Server address")
        app.type("localhost:${server.port}")
        app.tap("Connect")
        app.waitForText("Trust this server?")
        app.tap("Cancel")
        app.waitForText("Server address")
        settle()
        assertTrue(app.isShown("Server address"))
        assertTrue(app.isShown("localhost:${server.port}"))
        assertEquals(0, server.requests.size)
        assertEquals(null, AppSettings(AppRobot.context).pinnedFingerprint)
    }

    @Test
    fun opensAgainWhereItWasLeft() {
        val server = server()
        app.launchTrusting(server)
        app.js("history.pushState({}, '', '/chat/42?x=1')")
        waitUntil({ "last path is ${AppSettings(AppRobot.context).lastPath}" }) { AppSettings(AppRobot.context).lastPath == "/chat/42?x=1" }
        app.close()
        // Android may end the app any time from now on, so it has to be on the disk.
        waitUntil({ "the last page is not stored" }) { "/chat/42?x=1" in File(AppRobot.context.dataDir, "shared_prefs/settings.xml").readText() }
        app.restart()
        app.waitForPage("Page /chat/42?x=1")
        assertFalse(app.isShown("Trust this server?"))
    }

    @Test
    fun aChangedCertificateAsksAgain() {
        val old = server()
        app.launchTrusting(old)
        old.close()
        val new = server(old.port)
        app.restart()
        checkChangedCertificate(old, new)
        app.tap("Trust new certificate")
        app.waitForPage("Page /")
        assertEquals(new.fingerprint, AppSettings(AppRobot.context).pinnedFingerprint)
    }

    @Test
    fun aCertificateChangedWhileThePageIsOpenAsksToo() {
        val old = server()
        app.launchTrusting(old)
        old.close()
        val new = server(old.port)
        app.withWebView(WebView::reload)
        checkChangedCertificate(old, new)
        app.tap("Cancel")
        app.waitForText("The new certificate was not trusted")
        settle()
        assertEquals(0, new.requests.size)
        assertEquals(old.fingerprint, AppSettings(AppRobot.context).pinnedFingerprint)
        app.tap("Try again")
        app.waitForText("The server's certificate has changed")
    }

    private fun checkChangedCertificate(old: TestServer, new: TestServer) {
        app.waitForText("The server's certificate has changed")
        assertTrue(app.isShown(old.fingerprint))
        assertTrue(app.isShown(new.fingerprint))
        settle()
        assertEquals(0, new.requests.size)
    }

    @Test
    fun otherServersAreNeverAskedAbout() {
        val other = server()
        val server = server { if (it.target == "/") TestServer.page("Page /", """<img src="https://localhost:${other.port}/x.png">""") else null }
        app.launchTrusting(server)
        settle()
        assertEquals(0, other.requests.size)
        assertFalse(app.isShown("certificate"))
        app.waitForPage("Page /")
    }

    @Test
    fun aServerThatIsDownCanBeTriedAgain() {
        val first = server()
        app.launchTrusting(first)
        first.close()
        app.restart()
        app.waitForText("The server can't be reached")
        assertTrue(app.isShown("App settings"))
        settle()
        assertTrue(app.isShown("The server can't be reached"))
        val second = server(first.port)
        AppSettings(AppRobot.context).pinnedFingerprint = second.fingerprint
        app.tap("Try again")
        app.waitForPage("Page /")
    }

    @Test
    fun aGatewayWithoutLearnHarnessBehindItIsDownToo() {
        var up = false
        val server = server { if (up) null else MockResponse.Builder().code(502).body("Bad Gateway").build() }
        AppSettings(AppRobot.context).apply { this.server = server.address; pinnedFingerprint = server.fingerprint }
        app.launch().waitForText("The server can't be reached")
        up = true
        app.tap("Try again")
        app.waitForPage("Page /")
    }

    @Test
    fun turningTheTabletKeepsThePage() {
        val server = server()
        app.launchTrusting(server)
        app.js("window.stillHere = 'yes'")
        app.turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        waitUntil({ "not turned" }) { app.withWebView { it.width > it.height } }
        assertEquals("yes", app.js("window.stillHere"))
        assertEquals(1, server.count("/"))
    }

    @Test
    fun theKeyboardDoesNotCoverThePage() {
        val server = server { if (it.target == "/") TestServer.page("Page /", """<input id="field" style="position:fixed;bottom:0">""") else null }
        app.launchTrusting(server)
        // Emulators have a keyboard of their own and hide the one on the screen otherwise.
        AppRobot.shell("settings put secure show_ime_with_hard_keyboard 1")
        val before = app.withWebView { it.height }
        app.waitForFocus()
        app.click("field")
        waitUntil({
            "page height stayed $before; in focus: ${app.js("document.activeElement.id")}; " +
                AppRobot.shell("dumpsys input_method").lines().filter { "mInputShown" in it || "mCurMethodId" in it || "mSelectedMethodId" in it }
        }) { app.withWebView { it.height } < before - 100 }
    }
}
