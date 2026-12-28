package io.github.overcuriousity.learnharness

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.ContentValues
import android.content.Intent
import android.provider.MediaStore
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.isInternal
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.overcuriousity.learnharness.AppRobot.Companion.settle
import io.github.overcuriousity.learnharness.AppRobot.Companion.waitUntil
import mockwebserver3.MockResponse
import org.hamcrest.CoreMatchers.not
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    private lateinit var app: AppRobot
    private lateinit var server: TestServer
    private var body = ""

    @Before
    fun start() {
        app = AppRobot()
        server = TestServer {
            when {
                it.target == "/" -> TestServer.page("Page /", "<style>button, a, input { display: block; font-size: 40px; margin: 30px }</style>$body")
                it.target.startsWith("/api/subscriptions/browser") ->
                    MockResponse.Builder().code(303).addHeader("Location", "https://provider.example/login?x=1").build()
                it.target == "/file.zip" ->
                    MockResponse.Builder().addHeader("Content-Type", "application/zip").addHeader("Content-Disposition", "attachment; filename=file.zip").body("zip").build()
                else -> null
            }
        }
        Intents.init()
        intending(not(isInternal())).respondWith(ActivityResult(Activity.RESULT_CANCELED, null))
    }

    @After
    fun stop() {
        Intents.release()
        app.close()
        server.close()
    }

    private fun open(body: String) {
        this.body = body
        app.launchTrusting(server)
    }

    private fun sent() = Intents.getIntents().filter { it.component?.packageName != AppRobot.context.packageName }

    private fun expectBrowser(vararg urls: String) {
        waitUntil({ "sent ${sent()}" }) { sent().size >= urls.size }
        settle()
        assertEquals(urls.toList(), sent().map { it.dataString })
        assertEquals(List(urls.size) { Intent.ACTION_VIEW }, sent().map { it.action })
        assertEquals("Page /", app.pageText())
    }

    @Test
    fun otherSitesOpenInTheBrowser() {
        open("""<a id="link" href="https://other.example/a?b=c">x</a>""")
        app.click("link")
        expectBrowser("https://other.example/a?b=c")
    }

    @Test
    fun otherSitesInANewWindowOpenInTheBrowser() {
        open("""<a id="link" href="https://other.example/a?b=c" target="_blank">x</a>""")
        app.click("link")
        expectBrowser("https://other.example/a?b=c")
    }

    @Test
    fun theServersPagesInANewWindowStayInTheAppAndBackReturns() {
        open("""<a id="link" href="/second" target="_blank">x</a>""")
        app.click("link")
        app.waitForPage("Page /second")
        assertEquals(1, server.count("/second"))
        app.back()
        app.waitForPage("Page /")
        app.back()
        waitUntil({ "the app is still open" }) { app.isClosed() }
        assertEquals(emptyList<Intent>(), sent())
    }

    @Test
    fun signInHandsOnlyTheProvidersAddressToTheBrowser() {
        open(
            """<button id="button" onclick="const w = window.open('about:blank', '_blank');
            setTimeout(() => { w.location.href = '/api/subscriptions/browser?id=1' }, 300)">x</button>""",
        )
        app.click("button")
        expectBrowser("https://provider.example/login?x=1")
        val request = server.requests.single { it.target.startsWith("/api/subscriptions/") }
        assertEquals("same-origin", request.headers["Sec-Fetch-Site"])
        assertEquals("yes", app.js("document.getElementById('button') ? 'yes' : 'no'"))
    }

    @Test
    fun otherKindsOfLinksDoNothing() {
        open(
            """<a id="intent" href="intent://x#Intent;action=android.intent.action.VIEW;end">x</a>
            <a id="file" href="file:///etc/hosts">x</a>
            <a id="window" href="intent://x#Intent;end" target="_blank">x</a>""",
        )
        for (id in listOf("intent", "file", "window")) app.click(id)
        settle()
        assertEquals(emptyList<Intent>(), sent())
        app.waitForPage("Page /")
    }

    @Test
    fun aChosenFileReachesThePage() {
        open("""<input id="files" type="file" multiple accept=".md,.txt,image/png">""")
        app.click("files")
        waitUntil({ "no picker" }) { sent().size == 1 }
        val picker = sent().single()
        assertEquals(Intent.ACTION_GET_CONTENT, picker.action)
        assertEquals(true, picker.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        assertEquals("0", app.js("document.getElementById('files').files.length"))

        // After cancelling, the button has to work again.
        val files = AppRobot.context.contentResolver
        val chosen = files.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, "note.txt"); put(MediaStore.Downloads.MIME_TYPE, "text/plain") },
        )!!
        files.openOutputStream(chosen)!!.use { it.write("hello".toByteArray()) }
        intending(not(isInternal())).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(chosen)))
        app.click("files")
        waitUntil({ "no file in the page" }) { app.js("document.getElementById('files').files.length") == "1" }
        app.js("document.getElementById('files').files[0].text().then((text) => window.fileText = text, (e) => window.fileText = String(e))")
        waitUntil({ "the page read ${app.js("window.fileText")}" }) { app.js("window.fileText ?? ''") == "hello" }
    }

    @Test
    fun downloadsSayThatTheyAreNotSupported() {
        open(
            """<a id="download" href="/file.zip">x</a>
            <button id="blob" onclick="const a = document.createElement('a'); a.download = 'x.txt';
            a.href = window.URL.createObjectURL(new Blob(['x'])); a.click()">x</button>""",
        )
        for (id in listOf("download", "blob")) {
            app.click(id)
            app.waitForText("Downloads aren't supported in the app yet.")
            waitUntil({ "the note stays" }) { !app.isShown("Downloads") }
        }
        app.waitForPage("Page /")
    }

    @Test
    fun theMicrophoneIsRefused() {
        open("")
        app.js("navigator.mediaDevices.getUserMedia({ audio: true }).then(() => window.microphone = 'given', (e) => window.microphone = e.name)")
        waitUntil({ "no answer" }) { app.js("window.microphone ?? ''").isNotEmpty() }
        assertEquals("NotAllowedError", app.js("window.microphone"))
    }
}
