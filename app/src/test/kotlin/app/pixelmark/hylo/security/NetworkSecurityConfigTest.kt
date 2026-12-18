package app.pixelmark.hylo.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import app.pixelmark.hylo.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetworkSecurityConfigTest {

    @Test
    fun networkSecurityConfig_enablesBaseCleartextForRuntimePrivateIpPolicy() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parser = context.resources.getXml(R.xml.network_security_config)

        var baseCleartextAttr: String? = null
        var sawSystemCertificates = false
        val domainCleartextOverrides = mutableListOf<String>()

        parser.use { xml ->
            var eventType = xml.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    when (xml.name) {
                        "base-config" -> {
                            baseCleartextAttr = xml.getAttributeValue(null, "cleartextTrafficPermitted")
                        }
                        "certificates" -> {
                            if (xml.getAttributeValue(null, "src") == "system") {
                                sawSystemCertificates = true
                            }
                        }
                        "domain-config" -> {
                            domainCleartextOverrides.add(
                                xml.getAttributeValue(null, "cleartextTrafficPermitted").orEmpty(),
                            )
                        }
                    }
                }
                eventType = xml.next()
            }
        }

        assertNotNull("Expected <base-config> in network_security_config.xml", baseCleartextAttr)
        assertEquals(
            "Android NSC lacks CIDR ranges; base-config must permit cleartext so runtime " +
                "CleartextEnforcingDns + EndpointSecurityValidator can allow opted-in RFC1918, " +
                "Tailscale CGNAT (100.64.0.0/10), and IPv6 ULA literals on device (D11)",
            "true",
            baseCleartextAttr,
        )
        assertTrue("Expected system CA trust-anchors in base-config", sawSystemCertificates)
        assertFalse(
            "Must not contain domain-config disabling cleartext",
            domainCleartextOverrides.any { it.equals("false", ignoreCase = true) },
        )
    }
}
