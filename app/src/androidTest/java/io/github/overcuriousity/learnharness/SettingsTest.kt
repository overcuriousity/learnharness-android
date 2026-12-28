package io.github.overcuriousity.learnharness

import android.content.pm.ShortcutManager
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.overcuriousity.learnharness.AppRobot.Companion.settle
import io.github.overcuriousity.learnharness.AppRobot.Companion.waitUntil
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Forgetting restarts the app's process, which would end these tests too; scripts/restart-test.sh checks that. */
@RunWith(AndroidJUnit4::class)
class SettingsTest {
    private lateinit var app: AppRobot
    private lateinit var server: TestServer
    private var refuse: (RecordedRequest) -> Boolean = { false }
    private val settings get() = AppSettings(AppRobot.context)

    @Before
    fun start() {
        app = AppRobot()
        server = TestServer(answer = ::answer)
    }

    private fun answer(request: RecordedRequest) = when {
        refuse(request) -> MockResponse.Builder().code(403).body("{}").build()
        request.method == "POST" -> MockResponse.Builder().code(404).build()
        request.target.startsWith("/api/") -> MockResponse.Builder().body("[]").build()
        else -> TestServer.page("Page ${request.target}", """<button data-testid="settings-entry"><svg width="9"></svg> Settings</button>""")
    }

    @After
    fun stop() {
        app.close()
        server.close()
    }

    private fun openSettings() {
        waitUntil({ "no App settings in the page" }) { app.js("document.querySelector('[data-lh-app]')?.textContent.trim() ?? ''") == "App settings" }
        app.js("document.querySelector('[data-lh-app]').click()")
        app.waitForText("Text size")
    }

    @Test
    fun thePagesEntryOpensThem() {
        app.launchTrusting(server)
        openSettings()
        assertTrue(app.isShown(server.address.shown))
        assertTrue(app.isShown("LearnHarness ${BuildConfig.VERSION_NAME}"))
        app.back()
        app.waitForMainScreen()
        app.waitForPage("Page /")
        assertEquals("nothing changed, so nothing is loaded", 1, server.count("/"))
    }

    @Test
    fun theErrorScreenOpensThem() {
        settings.server = ServerAddress("localhost", 1)
        app.launch().waitForText("The server can't be reached")
        app.tap("App settings")
        app.waitForText("Text size")
        app.type(server.address.shown)
        app.tap("Save")
        app.back()
        app.waitForText("Trust this server?")
    }

    @Test
    fun theIconsMenuOpensThem() {
        val shortcut = AppRobot.context.getSystemService(ShortcutManager::class.java).manifestShortcuts.single()
        assertEquals("App settings", shortcut.shortLabel.toString())
        app.launchTrusting(server)
        // The home screen starts it with these flags.
        val intents = shortcut.intents!!
        intents[0].addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        AppRobot.context.startActivities(intents)
        app.waitForText("Text size")
        app.back()
        app.waitForMainScreen()
        app.waitForPage("Page /")
    }

    @Test
    fun textSizeAppliesWithoutReloadAndStays() {
        app.launchTrusting(server)
        for ((choice, width) in listOf("125 %" to 744, "150 %" to 620, "110 %" to 845, "Normal" to 930, "125 %" to 744)) {
            openSettings()
            app.tap(choice)
            app.back()
            app.waitForMainScreen()
            waitUntil({ "$choice: ${app.js("innerWidth")}" }) { app.js("innerWidth").toInt() - width in -1..0 }
        }
        assertEquals(1, server.count("/"))
        app.restart()
        app.waitForPage("Page /")
        waitUntil({ "after restart: ${app.js("innerWidth")}" }) { app.js("innerWidth").toInt() in 743..744 }
    }

    @Test
    fun theLookCanBeSwitchedOff() {
        app.launchTrusting(server)
        val white = "getComputedStyle(document.documentElement).getPropertyValue('--background')"
        assertEquals("#fff", app.js(white))
        openSettings()
        app.tap("E-paper look")
        app.back()
        app.waitForMainScreen()
        waitUntil({ "still ${app.js(white)}" }) { app.js(white) == "" }
        app.restart()
        app.waitForPage("Page /")
        assertEquals("", app.js(white))
    }

    @Test
    fun aBadAddressIsNotSaved() {
        app.launchTrusting(server)
        openSettings()
        app.type("http://x.example")
        app.tap("Save")
        app.waitForText("Only https:// addresses work.")
        assertEquals(server.address, settings.server)
    }

    @Test
    fun anotherAddressStartsFromNothing() {
        CredentialStore(AppRobot.context).save(Login("a", "b"))
        settings.apply { this.server = this@SettingsTest.server.address; pinnedFingerprint = "AA"; lastPath = "/chat/1" }
        CredentialStore(AppRobot.context).save(Login("a", "b"))
        settings.server = server.address
        assertEquals("the same address changes nothing", "AA", settings.pinnedFingerprint)
        settings.server = ServerAddress("other.example", 443)
        assertEquals(null, settings.pinnedFingerprint)
        assertEquals("/", settings.lastPath)
        assertEquals(null, CredentialStore(AppRobot.context).load())
    }

    @Test
    fun goingBackToAnEarlierServerAsksAgain() {
        TestServer(answer = ::answer).use { other ->
            app.launchTrusting(server)
            for (next in listOf(other, server)) {
                openSettings()
                app.type(next.address.shown)
                app.tap("Save")
                app.back()
                app.waitForText("Trust this server?")
                assertTrue(app.isShown(next.fingerprint))
                app.tap("Trust this certificate")
                app.waitForPage("Page /")
            }
        }
    }

    private fun expectRefused() {
        app.waitForText("The server refuses this address")
        assertTrue(app.isShown("Set LH_PUBLIC_ORIGIN on the server to exactly ${server.address.origin}"))
        assertTrue(app.isShown("App settings"))
        refuse = { false }
        app.tap("Try again")
        app.waitForPage("Page /")
    }

    @Test
    fun refusedReadsAreExplained() {
        settings.apply { this.server = this@SettingsTest.server.address; pinnedFingerprint = this@SettingsTest.server.fingerprint }
        refuse = { it.target == "/api/chats" }
        app.launch()
        expectRefused()
    }

    @Test
    fun refusedWritesAreExplained() {
        settings.apply { this.server = this@SettingsTest.server.address; pinnedFingerprint = this@SettingsTest.server.fingerprint }
        refuse = { it.method == "POST" && it.target == "/api/app-address-check" }
        app.launch()
        expectRefused()
    }

    @Test
    fun otherRefusalsAreLeftToThePage() {
        refuse = { it.target == "/api/other" }
        app.launchTrusting(server)
        app.js("fetch('/api/other').then((r) => window.other = r.status)")
        waitUntil({ "no answer" }) { app.js("window.other ?? ''") == "403" }
        settle()
        assertFalse(app.isShown("refuses"))
        assertEquals(1, server.count("/api/app-address-check"))
        assertEquals(0L, server.requests.single { it.method == "POST" }.bodySize)
    }
}
