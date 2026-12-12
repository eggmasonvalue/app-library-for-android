package dev.eggmasonvalue.applibrary.apps

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.Settings
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.ln
import kotlin.math.pow
import kotlin.time.Duration.Companion.days

private const val TAG = "AppLibrary"
private const val USAGE_CACHE_FILE = "usage_cache.json"

/** How far back aggregated visible time counts as a secondary tie-breaker. */
private val USAGE_WINDOW = 14.days

/** How far back individual launch events are queried and kept in local launch history. */
private val EVENTS_WINDOW = 7.days

/** Ignore repeated activity resumptions for the same launcher within one short session. */
private const val LAUNCH_DEDUP_MS = 30_000L

/** Half-life for launch recency weighting (in days). */
private const val RECENCY_HALF_LIFE_DAYS = 3.0
private const val MILLIS_PER_DAY = 86_400_000.0
private const val MILLIS_PER_MINUTE = 60_000.0
private val usageCacheLock = Any()

internal data class UsageApp(
    val key: String,
    val packageName: String,
    val className: String,
    val label: String,
)

internal data class LaunchEvent(
    val packageName: String,
    val className: String?,
    val timestampMs: Long,
)

fun Context.hasUsageAccess(): Boolean =
    getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) ==
        AppOpsManager.MODE_ALLOWED

fun Context.usageAccessSettings(): Intent {
    val scoped = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", packageName, null))
    return if (scoped.resolveActivity(packageManager) != null) scoped else Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
}

/** Records a launch initiated from App Library (used to attribute multi-launcher aliases accurately). */
fun Context.recordAppLaunch(
    appKey: String,
    nowMs: Long = System.currentTimeMillis(),
) {
    synchronized(usageCacheLock) {
        val file = File(filesDir, USAGE_CACHE_FILE)
        val cache = readUsageCache(file)
        val cutoff = nowMs - EVENTS_WINDOW.inWholeMilliseconds
        val updated = cache.launches.toMutableMap()
        val recent = updated[appKey].orEmpty().filter { it >= cutoff } + nowMs
        updated[appKey] = recent.takeLast(64)
        writeUsageCache(file, cache.copy(launches = updated))
    }
}

/**
 * Per-launcher-activity usage scores keyed by [App.key].
 *
 * Uses recency-weighted launch frequency from [UsageEvents] plus a gentle logarithmic screen-time
 * tie-breaker from [UsageStatsManager.queryAndAggregateUsageStats], while isolating secondary
 * multi-launcher aliases (e.g. Amazon Pay vs Amazon Shopping) from package-wide screen time.
 * Falls back to the last non-empty snapshot when Android returns empty while locked.
 */
fun Context.usageScores(installed: List<App>): Map<String, Double> {
    if (!hasUsageAccess()) return emptyMap()
    val now = System.currentTimeMillis()
    val manager = getSystemService(UsageStatsManager::class.java)
    val events =
        runCatching { queryLaunchEvents(manager, now - EVENTS_WINDOW.inWholeMilliseconds, now) }
            .onFailure { Log.w(TAG, "Failed querying usage events", it) }
            .getOrDefault(emptyList())
    val visibleMs =
        runCatching {
            manager
                .queryAndAggregateUsageStats(now - USAGE_WINDOW.inWholeMilliseconds, now)
                .mapValues { it.value.totalTimeVisible }
        }.onFailure { Log.w(TAG, "Failed querying aggregated usage stats", it) }
            .getOrDefault(emptyMap())

    val cacheFile = File(filesDir, USAGE_CACHE_FILE)
    val apps = installed.map { UsageApp(it.key, it.packageName, it.component.className, it.label) }
    return synchronized(usageCacheLock) {
        val cache = readUsageCache(cacheFile)
        val cutoff = now - EVENTS_WINDOW.inWholeMilliseconds
        val prunedLaunches =
            cache.launches
                .mapValues { (_, times) -> times.filter { it >= cutoff } }
                .filterValues { it.isNotEmpty() }
        // Android 11+ returns empty UsageStats/UsageEvents while the device is locked; keep cached scores.
        if (events.isEmpty() && visibleMs.isEmpty() && cache.scores.isNotEmpty()) {
            return@synchronized cache.scores
        }
        val scores = computeUsageScores(apps, events, visibleMs, prunedLaunches, now)
        if (scores.isNotEmpty() || prunedLaunches != cache.launches) {
            writeUsageCache(cacheFile, UsageCache(scores.ifEmpty { cache.scores }, prunedLaunches))
        }
        scores.ifEmpty { cache.scores }
    }
}

/** Most used first; ties (including unused apps) A–Z. */
fun List<App>.byUsage(usage: Map<String, Double>): List<App> = sortedWith(compareByDescending<App> { usage[it.key] ?: 0.0 }.then(byLabel))

private fun queryLaunchEvents(
    manager: UsageStatsManager,
    beginTime: Long,
    endTime: Long,
): List<LaunchEvent> {
    val result = manager.queryEvents(beginTime, endTime) ?: return emptyList()
    val event = UsageEvents.Event()
    return buildList {
        while (result.hasNextEvent()) {
            result.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && !event.packageName.isNullOrBlank()) {
                add(LaunchEvent(event.packageName, event.className, event.timeStamp))
            }
        }
    }
}

internal fun computeUsageScores(
    installed: List<UsageApp>,
    events: List<LaunchEvent>,
    visibleMsByPackage: Map<String, Long>,
    recordedLaunches: Map<String, List<Long>>,
    nowMs: Long,
): Map<String, Double> {
    val byPackage = installed.groupBy { it.packageName }
    val primaryByPackage = byPackage.mapValues { (_, group) -> primaryLauncher(group) }
    val launchTimes = mutableMapOf<String, MutableList<Long>>()

    for ((key, times) in recordedLaunches) {
        launchTimes.getOrPut(key) { mutableListOf() }.addAll(times)
    }

    for (event in events) {
        val group = byPackage[event.packageName] ?: continue
        val target = attributeEvent(event, group, primaryByPackage.getValue(event.packageName)) ?: continue
        launchTimes.getOrPut(target.key) { mutableListOf() }.add(event.timestampMs)
    }

    val scores = linkedMapOf<String, Double>()
    for (app in installed) {
        val group = byPackage.getValue(app.packageName)
        val isPrimary = group.size == 1 || primaryByPackage[app.packageName]?.key == app.key
        val launchScore = recencyWeightedLaunches(launchTimes[app.key].orEmpty(), nowMs)
        val visibleMs = if (isPrimary) visibleMsByPackage[app.packageName] ?: 0L else 0L
        val timeBonus =
            if (visibleMs > 0L) {
                ln(1.0 + visibleMs / MILLIS_PER_MINUTE) * 0.25
            } else {
                0.0
            }
        val total = launchScore + timeBonus
        if (total > 0.0) scores[app.key] = total
    }
    return scores
}

private fun attributeEvent(
    event: LaunchEvent,
    group: List<UsageApp>,
    primary: UsageApp,
): UsageApp? {
    if (group.size == 1) return group.single()
    val className = event.className
    if (!className.isNullOrBlank()) {
        group.firstOrNull { it.className == className }?.let { return it }
        val lowerClass = className.lowercase()
        val matchedAliases =
            group.filter { app ->
                app.key != primary.key && aliasKeywords(app).any { keyword -> keyword in lowerClass }
            }
        if (matchedAliases.size == 1) return matchedAliases.single()
    }
    return primary
}

private fun primaryLauncher(group: List<UsageApp>): UsageApp {
    if (group.size == 1) return group.single()
    return group.minWith(
        compareBy<UsageApp>(
            { "alias" in it.className.substringAfterLast('.').lowercase() },
            { !isDefaultLauncherName(it.className) },
            { it.label.length },
            { it.key },
        ),
    )
}

private fun isDefaultLauncherName(className: String): Boolean {
    val simple = className.substringAfterLast('.').lowercase()
    return simple == "homeactivity" || simple == "mainactivity" || simple == "launcheractivity" || simple == "splashactivity"
}

private val wordBoundary = Regex("[^a-z0-9]+")
private val genericAliasWords = setOf("app", "activity", "alias", "home", "main", "launcher", "default", "icon")

private fun aliasKeywords(app: UsageApp): List<String> {
    val labelTokens =
        app.label
            .lowercase()
            .split(wordBoundary)
            .filter { it.length >= 3 && it !in genericAliasWords }
    val compactLabel = labelTokens.joinToString("")
    return buildList {
        if (compactLabel.length >= 5) add(compactLabel)
        val classTokens =
            app.className
                .substringAfterLast('.')
                .replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")
                .lowercase()
                .split(wordBoundary)
                .filter { it.length >= 4 && it !in genericAliasWords }
        addAll(classTokens)
    }.distinct()
}

private fun recencyWeightedLaunches(
    timestamps: List<Long>,
    nowMs: Long,
): Double {
    if (timestamps.isEmpty()) return 0.0
    val sorted = timestamps.sorted()
    var score = 0.0
    var lastAccepted = Long.MIN_VALUE
    for (ts in sorted) {
        if (ts > nowMs + 60_000L) continue
        if (lastAccepted != Long.MIN_VALUE && ts - lastAccepted < LAUNCH_DEDUP_MS) continue
        lastAccepted = ts
        val ageDays = ((nowMs - ts).coerceAtLeast(0L)) / MILLIS_PER_DAY
        score += 0.5.pow(ageDays / RECENCY_HALF_LIFE_DAYS)
    }
    return score
}

private data class UsageCache(
    val scores: Map<String, Double> = emptyMap(),
    val launches: Map<String, List<Long>> = emptyMap(),
)

private fun readUsageCache(file: File): UsageCache =
    runCatching {
        if (!file.exists()) return@runCatching UsageCache()
        val root = JSONObject(file.readText())
        val scoresObj = root.optJSONObject("scores")
        val scores =
            if (scoresObj == null) {
                emptyMap()
            } else {
                scoresObj.keys().asSequence().associateWith { scoresObj.getDouble(it) }
            }
        val launchesObj = root.optJSONObject("launches")
        val launches =
            if (launchesObj == null) {
                emptyMap()
            } else {
                launchesObj.keys().asSequence().associateWith { key ->
                    val arr = launchesObj.getJSONArray(key)
                    List(arr.length()) { arr.getLong(it) }
                }
            }
        UsageCache(scores, launches)
    }.getOrDefault(UsageCache())

private fun writeUsageCache(
    file: File,
    cache: UsageCache,
) {
    runCatching {
        val scoresObj = JSONObject().apply { cache.scores.forEach { (k, v) -> put(k, v) } }
        val launchesObj = JSONObject().apply { cache.launches.forEach { (k, v) -> put(k, JSONArray(v)) } }
        val payload = JSONObject().put("scores", scoresObj).put("launches", launchesObj).toString()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(payload)
        if (!tmp.renameTo(file)) tmp.delete()
    }.onFailure { Log.w(TAG, "Failed writing usage cache", it) }
}
