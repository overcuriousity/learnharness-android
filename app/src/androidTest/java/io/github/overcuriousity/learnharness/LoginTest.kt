package io.github.overcuriousity.learnharness

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import mockwebserver3.MockResponse
import okhttp3.Credentials
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class LoginTest {
    private lateinit var app: AppRobot
    private lateinit var server: TestServer
    private val store get() = CredentialStore(AppRobot.context)
    private val login = Login("reader", "correct horse: battery ü")

    @Before
    fun start() {
        app = AppRobot()
        server = TestServer {
            if (it.headers["Authorization"] == Credentials.basic(login.user, login.password, Charsets.UTF_8)) null
            else MockResponse.Builder().code(401).addHeader("WWW-Authenticate", "Basic realm=\"test\", charset=\"UTF-8\"").body("no").build()
        }
        AppSettings(AppRobot.context).apply { server = this@LoginTest.server.address; pinnedFingerprint = this@LoginTest.server.fingerprint }
    }

    @After
    fun stop() {
        app.close()
        server.close()
    }

    private fun logIn(user: String, password: String) {
        app.waitForText("Log in")
        app.type(user, "User name")
        app.type(password, "Password")
        app.tap("Log in")
    }

    @Test
    fun asksOnceAndRemembers() {
        app.launch()
        logIn(login.user, login.password)
        app.waitForPage("Page /")
        assertEquals(login, store.load())
        app.restart()
        app.waitForPage("Page /")
    }

    /** This server was never asked for before, so the web engine itself knows no login for it. */
    @Test
    fun aRememberedLoginIsUsedWithoutAsking() {
        store.save(login)
        app.launch()
        app.waitForPage("Page /")
    }

    @Test
    fun aWrongPasswordAsksAgainAndIsNotKept() {
        app.launch()
        logIn(login.user, "wrong")
        app.waitForText("not accepted")
        assertEquals(null, store.load())
        assertTrue("the user name stays", app.isShown(login.user))
        logIn(login.user, login.password)
        app.waitForPage("Page /")
        assertEquals(login, store.load())
    }

    @Test
    fun aRememberedLoginThatNoLongerWorksAsksAgain() {
        store.save(Login(login.user, "old password"))
        app.launch()
        logIn(login.user, login.password)
        app.waitForPage("Page /")
        assertEquals(login, store.load())
    }

    @Test
    fun cancellingOffersToTryAgain() {
        app.launch().waitForText("Log in")
        app.tap("Cancel")
        app.waitForText("The server needs a login")
        AppRobot.settle()
        assertTrue(app.isShown("App settings"))
        app.tap("Try again")
        logIn(login.user, login.password)
        app.waitForPage("Page /")
    }

    @Test
    fun theLoginIsStoredEncrypted() {
        store.save(login)
        val files = File(AppRobot.context.dataDir, "shared_prefs").listFiles().orEmpty()
        assertTrue(files.any { it.name == "login.xml" })
        for (file in files) {
            val text = file.readText()
            assertFalse(file.name, login.user in text)
            assertFalse(file.name, login.password in text)
        }
    }

    @Test
    fun aDamagedLoginCountsAsNone() {
        store.save(login)
        val file = AppRobot.context.getSharedPreferences("login", Context.MODE_PRIVATE)
        for (key in file.all.keys) file.edit().putString(key, "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA").commit()
        assertEquals(null, store.load())
        for (key in file.all.keys) file.edit().putString(key, "%").commit()
        assertEquals(null, store.load())
    }

    @Test
    fun forgettingAndChangingTheServerDeleteTheLogin() {
        store.save(login)
        store.delete()
        assertEquals(null, store.load())
        store.save(login)
        AppSettings(AppRobot.context).server = ServerAddress("other.example", 443)
        assertEquals(null, store.load())
    }
}
