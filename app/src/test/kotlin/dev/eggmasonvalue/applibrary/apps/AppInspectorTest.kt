package dev.eggmasonvalue.applibrary.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectorTest {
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
}
