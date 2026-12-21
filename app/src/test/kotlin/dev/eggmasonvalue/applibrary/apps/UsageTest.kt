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
    fun `frequent recent quick launches outrank a single stale long session and deduplicate within 10m`() {
        val quick = UsageApp("com.quick/.Main", "com.quick", "com.quick.Main", "Quick")
        val stale = UsageApp("com.stale/.Main", "com.stale", "com.stale.Main", "Stale")
        val minute = 60_000L

        val events =
            listOf(
                // 4 rapid task-switches inside 8 minutes count as 1 session
                LaunchEvent(quick.packageName, quick.className, now - 8 * minute),
                LaunchEvent(quick.packageName, quick.className, now - 6 * minute),
                LaunchEvent(quick.packageName, quick.className, now - 3 * minute),
                LaunchEvent(quick.packageName, quick.className, now - 1 * minute),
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
        // 3 deduplicated sessions today (~2.96) + tiny visible bonus (~0.14) < 3.5 (not inflated by the 8m burst)
        assertEquals(3.1, scores.getValue(quick.key), 0.25)
    }

    @Test
    fun `transient sub-2-second flashes are ignored while active or longer sessions count`() {
        val flash = UsageApp("com.flash/.Main", "com.flash", "com.flash.Main", "Flash")
        val real = UsageApp("com.real/.Main", "com.real", "com.real.Main", "Real")
        val open = UsageApp("com.open/.Main", "com.open", "com.open.Main", "Open")

        val events =
            listOf(
                LaunchEvent(flash.packageName, flash.className, now - hour, dwellMs = 800L),
                LaunchEvent(real.packageName, real.className, now - hour, dwellMs = 5_000L),
                LaunchEvent(open.packageName, open.className, now - hour, dwellMs = null),
            )

        val scores = computeUsageScores(listOf(flash, real, open), events, emptyMap(), emptyMap(), now)
        assertNull(scores[flash.key])
        assertTrue(scores.getValue(real.key) > 0.9)
        assertTrue(scores.getValue(open.key) > 0.9)
    }

    @Test
    fun `rolling 30-day history preserves habitual weekly apps and prunes older events`() {
        val weekly = UsageApp("com.weekly/.Main", "com.weekly", "com.weekly.Main", "Weekly")
        val burst = UsageApp("com.burst/.Main", "com.burst", "com.burst.Main", "Burst")

        val history =
            mapOf(
                // Used consistently every 4 days across the last 28 days, plus an expired 35-day-old launch
                weekly.key to
                    listOf(now - 35 * day, now - 24 * day, now - 20 * day, now - 16 * day, now - 12 * day, now - 8 * day, now - 4 * day),
                // Opened 3 times in a single 5-minute burst yesterday (1 session)
                burst.key to listOf(now - day, now - day + 60_000L, now - day + 120_000L),
            )

        val scores = computeUsageScores(listOf(weekly, burst), emptyList(), emptyMap(), history, now)
        assertTrue(scores.getValue(weekly.key) > scores.getValue(burst.key))
    }

    @Test
    fun `mergeEventHistory combines cached history and fresh events without double-counting`() {
        val app = UsageApp("com.test/.Main", "com.test", "com.test.Main", "Test")
        val cutoff = now - 30 * day
        val cached = mapOf(app.key to listOf(now - 35 * day, now - 10 * day, now - hour))
        val events =
            listOf(
                // Duplicate of cached (now - hour) within 1s
                LaunchEvent(app.packageName, app.className, now - hour + 200L, dwellMs = 10_000L),
                // Transient flash should be skipped
                LaunchEvent(app.packageName, app.className, now - 30 * 60_000L, dwellMs = 500L),
                // New valid launch
                LaunchEvent(app.packageName, app.className, now - 15 * 60_000L, dwellMs = 20_000L),
            )

        val merged = mergeEventHistory(listOf(app), events, cached, cutoff)
        assertEquals(listOf(now - 10 * day, now - hour, now - 15 * 60_000L), merged.getValue(app.key))
    }
}
