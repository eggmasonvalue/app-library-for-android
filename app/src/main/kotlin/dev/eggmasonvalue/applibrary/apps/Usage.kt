package dev.eggmasonvalue.applibrary.apps

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.Settings
import kotlin.time.Duration.Companion.days

/** How far back usage counts when ordering a category. */
private val USAGE_WINDOW = 14.days

fun Context.hasUsageAccess(): Boolean =
    getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) ==
        AppOpsManager.MODE_ALLOWED

fun Context.usageAccessSettings(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", packageName, null))

/** Time on screen per package over [USAGE_WINDOW]; empty without Usage access. */
fun Context.usageByPackage(): Map<String, Long> {
    if (!hasUsageAccess()) return emptyMap()
    val now = System.currentTimeMillis()
    return getSystemService(UsageStatsManager::class.java)
        .queryAndAggregateUsageStats(now - USAGE_WINDOW.inWholeMilliseconds, now)
        .mapValues { it.value.totalTimeVisible }
}

/** Most used first; ties (including unused apps) A–Z. */
fun List<App>.byUsage(usage: Map<String, Long>): List<App> =
    sortedWith(compareByDescending<App> { usage[it.packageName] ?: 0L }.then(byLabel))
