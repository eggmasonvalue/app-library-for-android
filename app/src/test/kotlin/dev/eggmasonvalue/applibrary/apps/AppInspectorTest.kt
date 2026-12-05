package dev.eggmasonvalue.applibrary.apps

import android.content.res.XmlResourceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.lang.reflect.Proxy
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants

class AppInspectorTest {
    @Test
    fun readsBaseAndFeatureManifestsWithoutLettingConfigSplitReplaceThem() {
        val paths = mutableListOf<String>()
        val manifest =
            readApkManifests("base.apk", arrayOf("split_pay.apk", "split_config.xxhdpi.apk")) { apk ->
                paths += apk.name
                when (apk.name) {
                    "base.apk" -> parse("""<application><activity android:name=".MainActivity"/></application>""")
                    "split_pay.apk" -> parse("""<application><activity android:name=".PayActivity"/></application>""")
                    else -> parse("""<application android:hasCode="false"/>""")
                }
            }
        assertEquals(listOf("base.apk", "split_pay.apk", "split_config.xxhdpi.apk"), paths)
        assertEquals(listOf("example.MainActivity", "example.PayActivity"), manifest.components.map { it.name })
        assertTrue(manifest.complete)
    }

    @Test
    fun unreadableSplitDoesNotDiscardBaseSignalsOrMarkThemCacheable() {
        val manifest =
            readApkManifests("base.apk", arrayOf("split_pay.apk")) { apk ->
                if (apk.name == "base.apk") parse("""<application><service android:name="SyncService"/></application>""") else null
            }
        assertEquals("example.SyncService", manifest.components.single().name)
        assertFalse(manifest.complete)
    }

    @Test
    fun combinesNamespacedDataTagsAndResolvesResourceBackedFilterValues() {
        val manifest =
            parse(
                """
                <queries><activity android:name=".NotAnApplicationActivity"/></queries>
                <application>
                    <activity android:name="org.example.PayActivity">
                        <intent-filter>
                            <action android:name="android.intent.action.VIEW"/>
                            <data android:scheme="@1" scheme="https"/>
                            <data android:host="@2"/>
                        </intent-filter>
                    </activity>
                    <activity-alias android:name=".CheckoutAlias" android:targetActivity="MainActivity">
                        <intent-filter>
                            <action android:name="android.intent.action.VIEW"/>
                            <data android:scheme="@3"/>
                            <data android:mimeType="@4"/>
                            <data android:host="@5"/>
                        </intent-filter>
                        <intent-filter><data android:scheme="upi"/></intent-filter>
                    </activity-alias>
                </application>
                """.trimIndent(),
                strings = mapOf(1 to "https", 2 to "brand.example.com", 3 to "upi", 4 to "image/png"),
            )
        val (web, alias) = manifest.components
        assertEquals(2, manifest.components.size)
        assertEquals("org.example.PayActivity", web.name)
        assertEquals(setOf("https"), web.filters.single().schemes)
        assertEquals(setOf("brand.example.com"), web.filters.single().hosts)
        assertEquals("example.CheckoutAlias", alias.name)
        assertEquals("example.MainActivity", alias.aliasTarget)
        assertTrue(alias.filters.first().handlesUpi())
        assertEquals(listOf("ACTION_VIEW:upi", "ACTION_VIEW:image/*"), alias.filters.first().capabilities())
        assertTrue(
            alias.filters
                .first()
                .hosts
                .isEmpty(),
        )
        assertFalse(alias.filters.last().handlesUpi())
    }

    @Test
    fun keepsParsingAfterUnreadableShortcutResource() {
        val manifest =
            parse(
                """
                <application>
                    <activity android:name=".MainActivity">
                        <meta-data android:name="android.app.shortcuts" android:resource="@1"/>
                    </activity>
                    <activity android:name="com.amazon.mShop.payment.upi.UPIIntentHandler">
                        <intent-filter>
                            <action android:name="android.intent.action.VIEW"/>
                            <data android:scheme="upi"/>
                        </intent-filter>
                        <meta-data android:name="android.app.shortcuts" android:resource="@2"/>
                    </activity>
                </application>
                """.trimIndent(),
                loadShortcuts = { if (it == 2) listOf("Pay") else null },
            )
        assertFalse(manifest.complete)
        assertTrue(
            manifest.components
                .first()
                .shortcuts
                .isEmpty(),
        )
        val handler = manifest.components.last()
        assertEquals(listOf("Pay"), handler.shortcuts)
        val packageHandlesUpi = handler.filters.single().handlesUpi()
        val handlers = mapOf(handler.name to handler.aliasTarget)
        assertTrue(scopeUpiIntent(packageHandlesUpi, true, handlers, "com.amazon.mShop.amazonpay.AmazonPayHomeActivityAlias", "Amazon"))
        assertFalse(scopeUpiIntent(packageHandlesUpi, true, handlers, "com.amazon.mShop.home.HomeActivity", "Amazon Shopping"))
    }

    @Test
    fun normalizesHostsAndKeepsWebApkHostsFirst() {
        assertEquals(
            listOf("web.example.com", "scope.example.com", "district.in", "web.quartr.com"),
            filterDomains(
                listOf(
                    "Web.Example.COM",
                    "scope.example.com",
                    "*.WEB.example.com.",
                    "DISTRICT.IN",
                    "*.web.quartr.com",
                    "bit.ly",
                    "brand.onelink.me",
                    "brand.app.link",
                    "",
                    "https://example.com/file",
                ),
            ),
        )
    }

    @Test
    fun retainsGenericDomainsWhenTheyAreTheOnlyHosts() {
        assertEquals(
            listOf("brand.onelink.me", "bit.ly", "app.link", "page.link", "goo.gl", "t.co"),
            filterDomains(listOf("*.brand.ONELINK.me", "bit.ly", "BIT.LY", "app.link", "page.link", "goo.gl", "t.co", "surl.li")),
        )
        assertEquals(listOf("notbit.ly", "brand.app.link.example"), filterDomains(listOf("notbit.ly", "brand.app.link.example", "surl.li")))
    }

    @Test
    fun capsDomainsAfterNormalizationAndBoilerplateRemoval() {
        val branded = (1..8).map { "brand$it.example.com" }
        assertEquals(branded.take(6), filterDomains(listOf("bit.ly", "*.BRAND1.example.com") + branded))
        assertEquals(emptyList<String>(), filterDomains(listOf("*", "", "example.com:443", "a b.com")))
    }

    @Test
    fun parsesOnlyWebUrlHostsForWebApks() {
        assertEquals("forum.valuepickr.com", webApkHost(" https://Forum.ValuePickr.com:443/t/topic?arg=x#section "))
        assertEquals("cursor.com", webApkHost("HTTP://CURSOR.COM./"))
        listOf(null, "", "not a URL", "//cursor.com/", "https:cursor.com", "file:///cursor.com", "ftp://cursor.com/").forEach {
            assertNull(it, webApkHost(it))
        }
    }

    @Test
    fun removesGenericAndSdkComponentsAndDeduplicatesSimpleNames() {
        val names =
            listOf(
                "example.MainActivity",
                "example.SplashActivity",
                "example.LauncherActivity",
                "example.JobService",
                "example.WorkManagerRetryService",
                "androidx.navigation.NavActivity",
                "com.google.android.gms.PushService",
                "com.google.firebase.PushService",
                "com.facebook.LoginActivity",
                "com.android.billingclient.BillingActivity",
                "leakcanary.InternalService",
                "org.chromium.webapk.shell_apk.IdentityService",
                "example.reader.BookActivity",
                "example.library.BookActivity",
                "example.reader.PlaybackService",
            )
        assertEquals(listOf("BookActivity", "PlaybackService"), filterComponentHints(names))
        assertEquals(listOf("BookActivity", "PlaybackService"), filterComponentHints(names, "example.reader.BookActivity"))
    }

    @Test
    fun givesMultiLauncherComponentFirstPlaceEvenIfItIsGenericOrLate() {
        val hints = (1..12).map { "Feature${it}Activity" }
        assertEquals(hints.take(10), filterComponentHints(hints))
        assertEquals(listOf("MainActivity") + hints.take(9), filterComponentHints(hints, "example.MainActivity"))
        assertEquals(listOf(hints.last()) + hints.take(9), filterComponentHints(hints, "example.${hints.last()}"))
        assertEquals(listOf("ShellLauncher"), filterComponentHints(emptyList(), "org.chromium.webapk.shell_apk.ShellLauncher"))
    }

    @Test
    fun extractsPlatformPermissionShortNamesIncludingHealthPermissions() {
        assertEquals(
            listOf("CAMERA", "READ_STEPS", "RECORD_AUDIO", "BIND_VPN_SERVICE", "WRITE_SLEEP"),
            filterSemanticPermissions(
                listOf(
                    "android.permission.INTERNET",
                    "com.example.permission.CAMERA",
                    "CAMERA",
                    "android.permission.CAMERA",
                    "android.permission.health.READ_STEPS",
                    "android.permission.CAMERA",
                    "android.permission.RECORD_AUDIO",
                    "android.permission.BIND_VPN_SERVICE",
                    "android.permission.health.WRITE_SLEEP",
                    "android.permission.health.",
                    "android.permission.healthcare.READ_PATIENTS",
                ),
            ),
        )
    }

    @Test
    fun capsPermissionsAfterFilteringAndDeduplication() {
        val health = (1..12).map { "READ_TEST_$it" }
        val requested = health.map { "android.permission.health.$it" }
        assertEquals(health.take(10), filterSemanticPermissions(listOf("android.permission.INTERNET", requested.first()) + requested))
    }

    @Test
    fun singleLauncherUsesPackageUpiSupport() {
        assertTrue(scopeUpiIntent(true, false, emptyMap(), "example.MainActivity", "Example"))
        assertFalse(scopeUpiIntent(false, false, emptyMap(), "example.PayActivity", "Example Pay"))
    }

    @Test
    fun multiLauncherDoesNotInheritAnotherLaunchersUpiSupport() {
        val upiActivities = mapOf("example.CheckoutActivity" to null)
        assertFalse(scopeUpiIntent(true, true, upiActivities, "example.ShoppingActivity", "Amazon Shopping"))
        assertFalse(scopeUpiIntent(true, true, upiActivities, "example.payments.ShoppingActivity", "Amazon Shopping"))
        assertFalse(scopeUpiIntent(true, true, upiActivities, "example.PayloadActivity", "Wallpaper"))
        assertTrue(scopeUpiIntent(true, true, upiActivities, "example.CheckoutActivity", "Checkout"))
    }

    @Test
    fun upiAliasCountsForItselfAndItsTargetButNotAnUnrelatedLauncher() {
        val upiActivities = mapOf("example.CheckoutAlias" to "example.CheckoutActivity")
        assertTrue(scopeUpiIntent(true, true, upiActivities, "example.CheckoutAlias", "Checkout"))
        assertTrue(scopeUpiIntent(true, true, upiActivities, "example.CheckoutActivity", "Checkout"))
        assertFalse(scopeUpiIntent(true, true, upiActivities, "example.ShoppingAlias", "Shopping"))
    }

    @Test
    fun paymentHintsIdentifyTheRelevantLauncherOnlyWhenPackageSupportsUpi() {
        assertTrue(scopeUpiIntent(true, true, emptyMap(), "example.AmazonPayActivity", "Amazon"))
        assertTrue(scopeUpiIntent(true, true, emptyMap(), "example.UPIActivity", "Example"))
        assertTrue(scopeUpiIntent(true, true, emptyMap(), "example.MainActivity", "Example Wallet"))
        assertTrue(scopeUpiIntent(true, true, emptyMap(), "example.my_payment_launcher", "Example"))
        assertFalse(scopeUpiIntent(false, true, emptyMap(), "example.AmazonPayActivity", "Amazon Pay"))
    }

    // Back the pull parser with real XML nesting and simulate compiled references with numeric IDs.
    private fun parse(
        body: String,
        strings: Map<Int, String> = emptyMap(),
        loadShortcuts: (Int) -> List<String>? = { error("Unexpected shortcut resource $it") },
    ): ManifestSignals {
        val document = """<manifest xmlns:android="http://schemas.android.com/apk/res/android">$body</manifest>"""
        val reader = XMLInputFactory.newFactory().createXMLStreamReader(StringReader(document))
        var depth = 0
        var event = XmlPullParser.START_DOCUMENT
        val parser =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(XmlResourceParser::class.java)) { _, method, args ->
                when (method.name) {
                    "next" -> {
                        if (event == XmlPullParser.END_TAG) depth--
                        do {
                            event =
                                when (reader.next()) {
                                    XMLStreamConstants.START_ELEMENT -> XmlPullParser.START_TAG.also { depth++ }
                                    XMLStreamConstants.END_ELEMENT -> XmlPullParser.END_TAG
                                    XMLStreamConstants.END_DOCUMENT -> XmlPullParser.END_DOCUMENT
                                    else -> XmlPullParser.TEXT
                                }
                        } while (event == XmlPullParser.TEXT)
                        event
                    }

                    "getEventType" -> {
                        event
                    }

                    "getDepth" -> {
                        depth
                    }

                    "getName" -> {
                        reader.localName
                    }

                    "getAttributeValue" -> {
                        reader.getAttributeValue(args[0] as String, args[1] as String)
                    }

                    "getAttributeResourceValue" -> {
                        reader.getAttributeValue(args[0] as String, args[1] as String)?.removePrefix("@")?.toIntOrNull() ?: args[2]
                    }

                    else -> {
                        error("Unexpected parser method: ${method.name}")
                    }
                }
            } as XmlResourceParser
        return try {
            parseManifest(parser, "example", strings::get, loadShortcuts)
        } finally {
            reader.close()
        }
    }
}
