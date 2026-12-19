package app.pixelmark.hylo.system

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.system.sync.HyloTeammateKeepAliveService
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DistributionFlavorContractTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun buildConfig_distributionFlavorMatchesKeepAliveCapability() {
        assertEquals("app.pixelmark.hylo", BuildConfig.APPLICATION_ID)
        when (BuildConfig.FLAVOR) {
            "foss" -> assertTrue(
                "foss flavor must enable keep-alive FGS",
                BuildConfig.ENABLE_KEEP_ALIVE_FGS,
            )
            "play" -> assertFalse(
                "play flavor must disable keep-alive FGS",
                BuildConfig.ENABLE_KEEP_ALIVE_FGS,
            )
            else -> fail("Unexpected distribution flavor: ${BuildConfig.FLAVOR}")
        }
    }

    @Test
    fun keepAliveService_startAndReconcileRespectDistributionFlavor() {
        val app = context as Application
        Shadows.shadowOf(app).clearStartedServices()

        val startResult = HyloTeammateKeepAliveService.start(context)
        val started = Shadows.shadowOf(app).nextStartedService
        if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
            assertTrue("foss flavor should allow keep-alive FGS start", startResult)
            assertNotNull(started)
            assertTrue(started!!.component!!.className.endsWith("HyloTeammateKeepAliveService"))
        } else {
            assertFalse("play flavor must block keep-alive FGS start", startResult)
            assertNull("play flavor must not start HyloTeammateKeepAliveService", started)
        }

        Shadows.shadowOf(app).clearStartedServices()
        HyloTeammateKeepAliveService.reconcile(context, enabled = true)
        val reconciled = Shadows.shadowOf(app).nextStartedService
        if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
            assertNotNull("foss flavor reconcile(true) should start service", reconciled)
            assertTrue(reconciled!!.component!!.className.endsWith("HyloTeammateKeepAliveService"))
        } else {
            assertNull("play flavor reconcile(true) must never start service", reconciled)
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun mergedManifest_matchesPlayVsFossRemoteMessagingInvariants() {
        val pm = context.packageManager
        val packageInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES,
        )
        val permissions = packageInfo.requestedPermissions?.toSet().orEmpty()
        val keepAliveComponent = ComponentName(context, HyloTeammateKeepAliveService::class.java)
        val serviceEntry = packageInfo.services?.firstOrNull {
            it.name == keepAliveComponent.className
        }

        if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
            assertTrue(
                "foss manifest must declare FOREGROUND_SERVICE_REMOTE_MESSAGING",
                "android.permission.FOREGROUND_SERVICE_REMOTE_MESSAGING" in permissions,
            )
            assertNotNull(
                "foss manifest must register HyloTeammateKeepAliveService",
                serviceEntry,
            )
            assertEquals(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING,
                serviceEntry!!.foregroundServiceType,
            )
        } else {
            assertFalse(
                "play manifest must NOT declare FOREGROUND_SERVICE_REMOTE_MESSAGING",
                "android.permission.FOREGROUND_SERVICE_REMOTE_MESSAGING" in permissions,
            )
            assertNull(
                "play manifest must NOT register HyloTeammateKeepAliveService",
                serviceEntry,
            )
        }
    }

    @Test
    fun sourceManifests_isolateRemoteMessagingStrictlyToFoss() {
        val appDir = locateAppModuleDir()
        val mainManifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        val fossManifest = File(appDir, "src/foss/AndroidManifest.xml").readText()
        val playManifest = File(appDir, "src/play/AndroidManifest.xml").readText()

        assertFalse(
            "main AndroidManifest.xml must not contain FOREGROUND_SERVICE_REMOTE_MESSAGING",
            mainManifest.contains("FOREGROUND_SERVICE_REMOTE_MESSAGING"),
        )
        assertFalse(
            "main AndroidManifest.xml must not contain remoteMessaging",
            mainManifest.contains("remoteMessaging"),
        )
        assertFalse(
            "main AndroidManifest.xml must not declare HyloTeammateKeepAliveService",
            mainManifest.contains("HyloTeammateKeepAliveService"),
        )

        assertFalse(
            "play AndroidManifest.xml must not contain FOREGROUND_SERVICE_REMOTE_MESSAGING",
            playManifest.contains("FOREGROUND_SERVICE_REMOTE_MESSAGING"),
        )
        assertFalse(
            "play AndroidManifest.xml must not contain remoteMessaging",
            playManifest.contains("remoteMessaging"),
        )
        assertFalse(
            "play AndroidManifest.xml must not declare HyloTeammateKeepAliveService",
            playManifest.contains("HyloTeammateKeepAliveService"),
        )

        assertTrue(
            "foss AndroidManifest.xml must declare FOREGROUND_SERVICE_REMOTE_MESSAGING",
            fossManifest.contains("FOREGROUND_SERVICE_REMOTE_MESSAGING"),
        )
        assertTrue(
            "foss AndroidManifest.xml must declare HyloTeammateKeepAliveService with remoteMessaging",
            fossManifest.contains("HyloTeammateKeepAliveService") && fossManifest.contains("remoteMessaging"),
        )
    }

    private fun locateAppModuleDir(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/AndroidManifest.xml")
            if (candidate.isFile) return File(dir, "app")
            if (File(dir, "src/main/AndroidManifest.xml").isFile && dir.name == "app") return dir
            dir = dir.parentFile
        }
        error("Could not locate :app module directory from user.dir=${System.getProperty("user.dir")}")
    }
}
