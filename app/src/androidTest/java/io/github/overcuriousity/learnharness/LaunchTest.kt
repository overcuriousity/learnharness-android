package io.github.overcuriousity.learnharness

import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchTest {
    @Test
    fun starts() {
        AppRobot().use { app ->
            app.launch()
            AppRobot.waitUntil({ "no web view on the screen" }) { app.withWebView { it.isAttachedToWindow } }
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
