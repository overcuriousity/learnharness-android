package io.github.overcuriousity.learnharness

import android.content.pm.PackageManager
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchTest {
    @Test
    fun showsAWebView() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val content = activity.findViewById<FrameLayout>(android.R.id.content)
                val views = ArrayDeque(listOf<android.view.View>(content))
                var found = false
                while (views.isNotEmpty()) {
                    val view = views.removeFirst()
                    if (view is WebView) found = true
                    if (view is android.view.ViewGroup) (0 until view.childCount).forEach { views.add(view.getChildAt(it)) }
                }
                assertTrue("no WebView in the activity", found)
            }
        }
    }

    @Test
    fun asksForNoPermissionButInternet() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val permissions = info.requestedPermissions.orEmpty().filterNot { it.startsWith(context.packageName) }
        assertEquals(listOf("android.permission.INTERNET"), permissions)
    }
}
