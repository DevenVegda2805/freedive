package dev.freedive

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Test

@SdkSuppress(minSdkVersion = 31)
class AppDirectoryTest {
    @Suppress("DEPRECATION")
    @Test fun rechecksTheInstalledPlaylistWithoutLaunchingIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixture = "dev.freedive.playlist"
        val installed = try {
            context.packageManager.getPackageInfo(fixture, 0)
        } catch (missing: PackageManager.NameNotFoundException) {
            if (InstrumentationRegistry.getArguments().getString("playlist") == "true") throw missing
            assumeNoException("Install the Playlists fixture", missing)
            return
        }

        val directory = AppDirectory(context)
        val entries = directory.entries()
        assertFalse(entries.any { it.packageName == "dev.freedive" || it.packageName == "dev.freedive.assistant" })
        assertEquals(entries.size, entries.distinctBy { it.packageName to it.className }.size)
        val target = entries.single { it.packageName == fixture }
        assertTrue(target.label == "Playlists" || target.label == "歌单")
        assertEquals(requireNotNull(installed.applicationInfo).uid, target.uid)
        assertEquals(installed.longVersionCode, target.versionCode)
        assertEquals(installed.lastUpdateTime, target.lastUpdateTime)
        assertEquals(target, resolveApp(requireNotNull(requestedApp("启动应用 ${target.label}")), entries))

        val intent = requireNotNull(directory.checkedIntent(target))
        assertEquals(ComponentName(fixture, "$fixture.PlaylistActivity"), intent.component)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertEquals(setOf(Intent.CATEGORY_LAUNCHER), intent.categories)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, intent.flags)
        assertNull(intent.extras)
        assertNull(intent.data)
        assertNull(intent.selector)
        assertNull(intent.clipData)
        assertNull(directory.checkedIntent(target.copy(lastUpdateTime = target.lastUpdateTime + 1)))
    }
}
