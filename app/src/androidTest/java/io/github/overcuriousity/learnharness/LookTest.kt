package io.github.overcuriousity.learnharness

import android.content.pm.ActivityInfo
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.overcuriousity.learnharness.AppRobot.Companion.settle
import io.github.overcuriousity.learnharness.AppRobot.Companion.shell
import io.github.overcuriousity.learnharness.AppRobot.Companion.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** The page script inside the real web view. What it does to LearnHarness itself is checked by look/look.mjs. */
@RunWith(AndroidJUnit4::class)
class LookTest {
    private lateinit var app: AppRobot
    private lateinit var server: TestServer

    @Before
    fun start() {
        app = AppRobot()
        // LearnHarness has two viewport tags as well.
        server = TestServer {
            if (it.target != "/") null else TestServer.html(
                """<!doctype html><html class="dark"><head>
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
                <script>window.first = [document.documentElement.className, innerWidth].join()</script>
                <style>:root { --background: #141414 } body { background: var(--background) }</style></head><body>
                <h1 id="text">Page /</h1><p id="p" style="font-size:20px">Some text</p>
                <script>addEventListener('message', (e) => window.answer = e.data)</script>
                <iframe id="demo" srcdoc="<html class='dark'><body style='background:rgb(1,2,3)'>demo</body></html>"></iframe>
                <iframe id="inner" src="/inner"></iframe>
                <iframe sandbox="allow-scripts" srcdoc="<script>parent.postMessage(typeof lhApp, '*')</script>"></iframe>
                </body></html>""",
            )
        }
    }

    @After
    fun stop() {
        app.close()
        server.close()
    }

    /** The web view may round a width down that isn't a whole number of pixels. */
    private fun waitForWidth(width: Int) =
        waitUntil({ "innerWidth ${app.js("innerWidth")}, visible ${app.js("visualViewport.width")}" }) {
            (app.js("innerWidth").toInt() - width) in -1..0 && abs(app.js("visualViewport.width").toDouble() - width) < 1
        }

    @Test
    fun theLayoutIsAsWideAsApprovedAndTurnsWithoutReload() {
        app.launchTrusting(server)
        waitForWidth(930)
        app.js("window.stillHere = 'yes'")
        app.turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        waitForWidth(1240)
        app.turn(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        waitForWidth(930)
        assertEquals("yes", app.js("window.stillHere"))
    }

    @Test
    fun aSmallerWindowGetsANarrowerPageNotSmallerText() {
        app.launchTrusting(server)
        waitForWidth(930)
        app.withWebView { it.layoutParams = FrameLayout.LayoutParams(it.width / 2, FrameLayout.LayoutParams.MATCH_PARENT) }
        waitForWidth(465)
    }

    @Test
    fun largerTextNarrowsTheLayout() {
        AppSettings(AppRobot.context).textPercent = 125
        app.launchTrusting(server)
        waitForWidth(744)
    }

    @Test
    fun androidsFontSizeChangesNothing() {
        shell("settings put system font_scale 1.3")
        try {
            app.launchTrusting(server)
            waitForWidth(930)
            assertEquals("20px", app.js("getComputedStyle(p).fontSize"))
        } finally {
            shell("settings put system font_scale 1.0")
        }
    }

    @Test
    fun theLookIsThereFromTheStart() {
        app.launchTrusting(server)
        assertEquals("light", app.js("document.documentElement.className"))
        assertEquals("rgb(255, 255, 255)", app.js("getComputedStyle(document.body).backgroundColor"))
        assertEquals("light", app.js("window.first").substringBefore(','))
    }

    @Test
    fun withoutTheLookThePageKeepsItsColours() {
        AppSettings(AppRobot.context).ePaperLook = false
        app.launchTrusting(server)
        waitForWidth(930)
        assertEquals("dark", app.js("document.documentElement.className"))
        assertEquals("rgb(20, 20, 20)", app.js("getComputedStyle(document.body).backgroundColor"))
    }

    @Test
    fun demosInsideThePageAreLeftAlone() {
        app.launchTrusting(server)
        assertEquals("dark", app.js("demo.contentDocument.documentElement.className"))
        assertEquals("rgb(1, 2, 3)", app.js("demo.contentWindow.getComputedStyle(demo.contentDocument.body).backgroundColor"))
    }

    @Test
    fun onlyTheServersPageCanTalkToTheApp() {
        app.launchTrusting(server)
        assertEquals("object", app.js("typeof lhApp"))
        waitUntil({ "no answer from the frame" }) { app.js("window.answer ?? ''") == "undefined" }
        assertEquals("object", app.js("typeof inner.contentWindow.lhApp"))
        app.js("inner.contentWindow.lhApp.postMessage('{\"type\":\"settings\"}')")
        settle()
        assertFalse(app.isShown("Text size"))
    }
}
