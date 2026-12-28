package app.drossel

import android.Manifest.permission
import android.content.pm.PackageManager
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The build doesn't notice a mistyped permission, but Android stops the app without it. */
@RunWith(RobolectricTestRunner::class)
class PermissionsTest {
    @Test
    fun `asks for everything a transfer needs`() {
        val app = RuntimeEnvironment.getApplication()
        val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
        val requested =
            app.packageManager
                .getPackageInfo(app.packageName, flags)
                .requestedPermissions
                .orEmpty()
                .toSet()
        val needed =
            setOf(
                permission.INTERNET,
                permission.ACCESS_NETWORK_STATE,
                permission.CHANGE_NETWORK_STATE,
                permission.FOREGROUND_SERVICE,
                permission.FOREGROUND_SERVICE_CONNECTED_DEVICE,
                permission.WAKE_LOCK,
                permission.POST_NOTIFICATIONS,
            )
        assertEquals(emptySet(), needed - requested, "Missing in AndroidManifest.xml")
    }
}
