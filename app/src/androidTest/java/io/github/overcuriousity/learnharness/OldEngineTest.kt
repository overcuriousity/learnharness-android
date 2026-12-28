package io.github.overcuriousity.learnharness

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs only on the emulator whose web engine is older than LearnHarness needs. */
annotation class OldEngine

@OldEngine
@RunWith(AndroidJUnit4::class)
class OldEngineTest {
    @Test
    fun anOldEngineIsNamedAndNothingIsSent() {
        AppRobot().use { app ->
            TestServer().use { server ->
                AppSettings(AppRobot.context).apply { this.server = server.address; pinnedFingerprint = server.fingerprint }
                app.launch().waitForText("The web engine on this tablet is too old")
                assertTrue(app.isShown("Installed: 74."))
                assertTrue(app.isShown("Android System WebView 111 or newer is needed. Update it, then try again."))
                app.tap("Try again")
                AppRobot.settle()
                assertTrue(app.isShown("The web engine on this tablet is too old"))
                assertTrue(app.isShown("App settings"))
                assertEquals(0, server.requests.size)
            }
        }
    }
}
