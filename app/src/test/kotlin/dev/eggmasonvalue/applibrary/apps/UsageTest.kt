package dev.eggmasonvalue.applibrary.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageTest {
    private val now = 1_795_945_080_000L
    private val hour = 3_600_000L
    private val day = 24 * hour

    @Test
    fun `multi-launcher shopping usage does not leak onto secondary payment alias`() {
        val amazon =
            UsageApp(
                key = "in.amazon.mShop.android.shopping/com.amazon.mShop.home.HomeActivity",
                packageName = "in.amazon.mShop.android.shopping",
                className = "com.amazon.mShop.home.HomeActivity",
                label = "Amazon",
            )
        val amazonPay =
            UsageApp(
                key = "in.amazon.mShop.android.shopping/com.amazon.mShop.amazonpay.AmazonPayHomeActivityAlias",
                packageName = "in.amazon.mShop.android.shopping",
                className = "com.amazon.mShop.amazonpay.AmazonPayHomeActivityAlias",
                label = "Amazon Pay",
            )
        val navi = UsageApp("com.naviapp/.Home", "com.naviapp", "com.naviapp.Home", "Navi")
        val pluxee = UsageApp("in.zeta.android/.Splash", "in.zeta.android", "in.zeta.android.Splash", "Pluxee India")

        val events =
            listOf(
                LaunchEvent(amazon.packageName, amazon.className, now - hour),
                LaunchEvent(amazon.packageName, amazon.className, now - 2 * hour),
                LaunchEvent(navi.packageName, navi.className, now - 3 * hour),
                LaunchEvent(pluxee.packageName, pluxee.className, now - 4 * hour),
                LaunchEvent(pluxee.packageName, pluxee.className, now - day),
            )
        val visibleMs =
            mapOf(
                amazon.packageName to 45 * 60_000L,
                navi.packageName to 30_000L,
                pluxee.packageName to 40_000L,
            )

        val scores = computeUsageScores(listOf(amazon, amazonPay, navi, pluxee), events, visibleMs, emptyMap(), now)
        assertTrue(scores.getValue(amazon.key) > 0.0)
        assertNull(scores[amazonPay.key])
        assertTrue(scores.getValue(pluxee.key) > scores.getValue(navi.key))
        assertTrue(scores.getValue(navi.key) > (scores[amazonPay.key] ?: 0.0))
    }

    @Test
    fun `explicit launches and matching activity classes still credit multi-launcher alias`() {
        val amazon =
            UsageApp(
                "in.amazon.mShop.android.shopping/com.amazon.mShop.home.HomeActivity",
                "in.amazon.mShop.android.shopping",
                "com.amazon.mShop.home.HomeActivity",
                "Amazon",
            )
        val amazonPay =
            UsageApp(
                "in.amazon.mShop.android.shopping/com.amazon.mShop.amazonpay.AmazonPayHomeActivityAlias",
                "in.amazon.mShop.android.shopping",
                "com.amazon.mShop.amazonpay.AmazonPayHomeActivityAlias",
                "Amazon Pay",
            )
        val events = listOf(LaunchEvent(amazonPay.packageName, "com.amazon.mShop.amazonpay.PayActivity", now - hour))
        val recorded = mapOf(amazonPay.key to listOf(now - 2 * hour))

        val scores = computeUsageScores(listOf(amazon, amazonPay), events, emptyMap(), recorded, now)
        assertTrue(scores.getValue(amazonPay.key) > 1.8)
        assertNull(scores[amazon.key])
    }

    @Test
    fun `frequent recent quick launches outrank a single stale long session and deduplicate within 30s`() {
        val quick = UsageApp("com.quick/.Main", "com.quick", "com.quick.Main", "Quick")
        val stale = UsageApp("com.stale/.Main", "com.stale", "com.stale.Main", "Stale")

        val events =
            listOf(
                // 3 rapid activity transitions inside 10s count as 1 session
                LaunchEvent(quick.packageName, quick.className, now - 10_000L),
                LaunchEvent(quick.packageName, quick.className, now - 5_000L),
                LaunchEvent(quick.packageName, quick.className, now - 1_000L),
                // plus 2 earlier sessions today
                LaunchEvent(quick.packageName, quick.className, now - 2 * hour),
                LaunchEvent(quick.packageName, quick.className, now - 5 * hour),
                // stale app opened once 6 days ago
                LaunchEvent(stale.packageName, stale.className, now - 6 * day),
            )
        val visibleMs =
            mapOf(
                quick.packageName to 45_000L,
                stale.packageName to 30 * 60_000L,
            )

        val scores = computeUsageScores(listOf(quick, stale), events, visibleMs, emptyMap(), now)
        assertTrue(scores.getValue(quick.key) > scores.getValue(stale.key))
        // 3 deduplicated sessions today (~2.95) + tiny visible bonus (~0.14) < 3.5 (not inflated by the 10s burst)
        assertEquals(3.1, scores.getValue(quick.key), 0.25)
    }
}
