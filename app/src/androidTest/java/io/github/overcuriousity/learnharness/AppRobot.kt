package io.github.overcuriousity.learnharness

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Uses the app the way a person does: reads what is visible, types, taps. */
class AppRobot : AutoCloseable {
    lateinit var scenario: ActivityScenario<MainActivity>
        private set

    init {
        onMain {
            WebView(context).apply { clearSslPreferences(); clearCache(true); destroy() }
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
        }
        for (file in listOf("settings", "login")) context.deleteSharedPreferences(file)
    }

    fun launch() = apply { scenario = ActivityScenario.launch(MainActivity::class.java) }

    /** Closes and opens the app. WebView keeps accepted certificates while the process lives, so it is told to forget them. */
    fun restart() {
        scenario.close()
        onMain { WebView(context).apply { clearSslPreferences(); destroy() } }
        launch()
    }

    /** Opens the app on [server] with its certificate already confirmed. */
    fun launchTrusting(server: TestServer) = apply {
        AppSettings(context).apply { this.server = server.address; pinnedFingerprint = server.fingerprint }
        launch()
        waitForPage("Page /")
    }

    override fun close() { if (::scenario.isInitialized) scenario.close() }

    // Native screens

    fun visibleTexts(): List<String> = views().filterIsInstance<TextView>().map { it.text.toString() }.filter { it.isNotEmpty() }

    fun waitForText(text: String) = waitUntil({ "no \"$text\" on the screen, only ${visibleTexts()}" }) { visibleTexts().any { text in it } }

    fun isShown(text: String) = visibleTexts().any { text in it }

    fun tap(text: String) {
        waitForText(text)
        onMain { views().filterIsInstance<TextView>().first { it.text.toString() == text && it.isClickable }.performClick() }
    }

    fun type(text: String, field: String = "Server address") =
        onMain { views().filterIsInstance<EditText>().first { it.hint == field }.setText(text) }

    private fun views(): List<View> {
        val found = mutableListOf<View>()
        fun walk(view: View) {
            if (view.visibility != View.VISIBLE) return
            found += view
            if (view is ViewGroup && view !is WebView) (0 until view.childCount).forEach { walk(view.getChildAt(it)) }
        }
        onMain {
            // The app's settings are an activity of their own, so ask for the one in front.
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()?.let { walk(it.window.decorView) }
        }
        return found
    }

    fun back() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    // The web page

    fun <T> withWebView(use: (WebView) -> T): T {
        var result: Result<T>? = null
        scenario.onActivity { result = runCatching { use(it.web) } }
        return result!!.getOrThrow()
    }

    fun js(expression: String): String {
        val done = CountDownLatch(1)
        var value = ""
        withWebView { it.evaluateJavascript(expression) { answer -> value = answer.orEmpty(); done.countDown() } }
        check(done.await(10, TimeUnit.SECONDS)) { "the page did not answer: $expression" }
        return value.removeSurrounding("\"")
    }

    /** A real finger on the page, in pixels of the web view. */
    fun touch(x: Float, y: Float) {
        val at = IntArray(2)
        withWebView { it.getLocationOnScreen(at) }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at[0] + x, at[1] + y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
        }
    }

    /** A real finger on an element, because pages may open windows and pickers only then. */
    fun click(id: String) {
        val (x, y, width) = js(
            "(() => { const e = document.getElementById('$id'); e.scrollIntoView({ block: 'nearest' }); const b = e.getBoundingClientRect();" +
                " return [b.left + Math.min(b.width, 40) / 2, b.top + b.height / 2, innerWidth].join(' ') })()",
        ).split(' ').map(String::toFloat)
        val scale = withWebView { it.width } / width
        touch(x * scale, y * scale)
    }

    fun waitForToast(text: String, action: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeAndWaitForEvent(
            action,
            { it.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED && it.text.any { line -> line.toString() == text } },
            10_000,
        )
    }

    fun pageText() = js("document.getElementById('text')?.textContent ?? ''")

    /** The page is there and nothing covers it. */
    fun waitForPage(text: String) = waitUntil({ "page shows \"${pageText()}\", screen shows ${visibleTexts()}" }) {
        pageText() == text && !withCover()
    }

    private fun withCover(): Boolean {
        var covered = false
        scenario.onActivity { covered = it.isCovered }
        return covered
    }

    companion object {
        val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

        fun <T> onMain(run: () -> T): T {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return run()
            var result: Result<T>? = null
            InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(run) }
            return result!!.getOrThrow()
        }

        fun waitUntil(problem: () -> String, seconds: Int = 15, condition: () -> Boolean) {
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds.toLong())
            while (!condition()) {
                if (System.nanoTime() > end) throw AssertionError(problem())
                Thread.sleep(50)
            }
        }

        fun shell(command: String): String =
            ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command))
                .use { it.readBytes().decodeToString() }

        /** For things that must not happen: long enough for them to happen. */
        fun settle() = Thread.sleep(1500)
    }
}
