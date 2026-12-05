package dev.eggmasonvalue.applibrary.apps

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.URI

class AppInspector(
    private val context: Context,
) {
    fun inspectAll(apps: List<App>): List<AppProfile> =
        synchronized(cacheLock) {
            val counts = apps.groupingBy { it.packageName }.eachCount()
            val cacheFile = File(context.cacheDir, "app_profiles.json")
            val cache = readCache(cacheFile)
            val packages = mutableMapOf<String, PackageInfo?>()
            val manifests = mutableMapOf<String, ManifestSignals?>()
            val pm = context.packageManager
            var dirty = false

            val profiles =
                apps.map { app ->
                    val multiLauncher = counts.getValue(app.packageName) > 1
                    val base = emptyProfile(app, multiLauncher)
                    recover("inspecting ${app.key}") {
                        val pkg = app.packageName
                        val info =
                            packages.getOrPut(pkg) {
                                recover("reading package info for $pkg") {
                                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PACKAGE_FLAGS.toLong()))
                                }
                            } ?: return@recover base
                        val stamp = PackageStamp(info.longVersionCode, info.lastUpdateTime)
                        val cached = cache[app.key]
                        if (cached?.stamp == stamp && cached.profile.isMultiLauncher == multiLauncher &&
                            cached.profile.label == app.label
                        ) {
                            return@recover cached.profile
                        }

                        val manifest =
                            manifests.getOrPut(pkg) {
                                info.applicationInfo?.let { appInfo ->
                                    recover("reading manifests for $pkg") { readInstalledManifests(pm, appInfo) }
                                }
                            }
                        val profile = inspectPackage(pm, app, base, info, manifest)
                        // Retry incomplete APK reads next time rather than persisting a degraded profile.
                        if (manifest?.complete == true) {
                            cache[app.key] = CachedProfile(stamp, profile)
                            dirty = true
                        }
                        profile
                    } ?: base
                }

            if (dirty) recover("writing app profile cache") { writeCache(cacheFile, cache.values) }
            profiles
        }

    @Suppress("DEPRECATION") // FLAG_IS_GAME is still useful for apps without an explicit category.
    private fun inspectPackage(
        pm: PackageManager,
        app: App,
        base: AppProfile,
        info: PackageInfo,
        manifest: ManifestSignals?,
    ): AppProfile {
        val appInfo = info.applicationInfo
        val appLabel =
            recover("reading application label for ${app.packageName}") {
                appInfo?.loadLabel(pm)?.toString()?.takeUnless { it.isBlank() || it.equals(app.label, ignoreCase = true) }
            }
        val category = appInfo?.let { androidCategory(it.category) }
        val webHosts =
            if (base.isWebApk) {
                listOfNotNull(
                    webApkHost(appInfo?.metaData?.getString("${WEBAPK_METADATA}startUrl")),
                    webApkHost(appInfo?.metaData?.getString("${WEBAPK_METADATA}scope")),
                )
            } else {
                emptyList()
            }
        val components = manifest?.components.orEmpty()
        val filters = components.flatMap { it.filters }
        val services =
            buildSet {
                info.services.orEmpty().forEach { addAll(serviceCapabilities(it.name, it.permission, emptyList())) }
                components.filter { it.kind == "service" }.forEach { service ->
                    addAll(serviceCapabilities(service.name, service.permission, service.filters.flatMap { it.actions }))
                }
            }
        val launcher = app.component.className
        val upiActivities =
            components
                .filter { it.kind != "service" && it.filters.any(ManifestFilter::handlesUpi) }
                .associate { it.name to it.aliasTarget }
        val capabilities =
            buildSet {
                addAll(services)
                filters.forEach { addAll(it.capabilities()) }
            }
        val linkHosts = filters.filter { ACTION_VIEW in it.actions && it.schemes.any(webSchemes::contains) }.flatMap { it.hosts }
        val shortcuts =
            components
                .sortedBy { it.name != launcher }
                .asSequence()
                .flatMap { it.shortcuts }
                .distinct()
                .take(6)
                .toList()
        val componentNames = info.activities.orEmpty().map { it.name } + info.services.orEmpty().map { it.name }
        return base.copy(
            appLabel = appLabel,
            androidCategory = category,
            domains = filterDomains(webHosts + linkHosts),
            intentCapabilities = capabilities.take(10),
            semanticPermissions = filterSemanticPermissions(info.requestedPermissions.orEmpty().asIterable()),
            staticShortcuts = shortcuts,
            componentHints = filterComponentHints(componentNames, launcher.takeIf { base.isMultiLauncher }),
            installSource = installSource(pm, app.packageName, appInfo?.flags ?: 0),
            osFacts =
                OsFacts(
                    isAndroidGame = category == "GAME" || (appInfo?.flags ?: 0) and ApplicationInfo.FLAG_IS_GAME != 0,
                    hasUpiIntent =
                        scopeUpiIntent(
                            filters.any(ManifestFilter::handlesUpi),
                            base.isMultiLauncher,
                            upiActivities,
                            launcher,
                            app.label,
                        ),
                    hasHostApduService = "HostApduService" in services,
                    hasVpnService = "VpnService" in services,
                    hasMediaBrowserService = "MediaBrowserService" in services,
                    hasAutofillOrCredentialService = "AutofillService" in services || "CredentialProviderService" in services,
                    isLauncherOrIconPack = filters.any { CATEGORY_HOME in it.categories || it.actions.any(iconPackActions::contains) },
                    isWearOrWatchface = isWearOrWatchface(app.packageName, info, manifest),
                ),
        )
    }

    private fun installSource(
        pm: PackageManager,
        pkg: String,
        flags: Int,
    ): String =
        when {
            pkg.startsWith(WEBAPK_PACKAGE) -> "webapk"
            flags and ApplicationInfo.FLAG_SYSTEM != 0 && flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0 -> "system"
            recover("reading install source for $pkg") { pm.getInstallSourceInfo(pkg).installingPackageName } == PLAY_STORE -> "play"
            flags and ApplicationInfo.FLAG_SYSTEM != 0 -> "system"
            else -> "sideload"
        }
}

private const val TAG = "AppLibrary"
private const val CACHE_VERSION = 2
private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
private const val WEBAPK_PACKAGE = "org.chromium.webapk."
private const val WEBAPK_METADATA = "org.chromium.webapk.shell_apk."
private const val PLAY_STORE = "com.android.vending"
private const val ACTION_VIEW = "android.intent.action.VIEW"
private const val CATEGORY_HOME = "android.intent.category.HOME"
private val cacheLock = Any()
private const val PACKAGE_FLAGS =
    PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_PERMISSIONS or PackageManager.GET_META_DATA

private inline fun <T> recover(
    operation: String,
    block: () -> T,
): T? = runCatching(block).onFailure { Log.w(TAG, "Failed $operation", it) }.getOrNull()

private fun emptyProfile(
    app: App,
    multiLauncher: Boolean,
): AppProfile {
    val webApk = app.packageName.startsWith(WEBAPK_PACKAGE)
    return AppProfile(
        key = app.key,
        packageName = app.packageName,
        label = app.label,
        appLabel = null,
        androidCategory = null,
        domains = emptyList(),
        intentCapabilities = emptyList(),
        semanticPermissions = emptyList(),
        staticShortcuts = emptyList(),
        componentHints = filterComponentHints(emptyList(), app.component.className.takeIf { multiLauncher }),
        installSource = if (webApk) "webapk" else "sideload",
        isWebApk = webApk,
        isMultiLauncher = multiLauncher,
        osFacts = OsFacts(),
    )
}

private fun androidCategory(category: Int): String? =
    when (category) {
        ApplicationInfo.CATEGORY_GAME -> "GAME"
        ApplicationInfo.CATEGORY_AUDIO -> "AUDIO"
        ApplicationInfo.CATEGORY_VIDEO -> "VIDEO"
        ApplicationInfo.CATEGORY_IMAGE -> "IMAGE"
        ApplicationInfo.CATEGORY_SOCIAL -> "SOCIAL"
        ApplicationInfo.CATEGORY_NEWS -> "NEWS"
        ApplicationInfo.CATEGORY_MAPS -> "MAPS"
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> "ACCESSIBILITY"
        else -> null
    }

private data class PackageStamp(
    val versionCode: Long,
    val lastUpdateTime: Long,
)

private data class CachedProfile(
    val stamp: PackageStamp,
    val profile: AppProfile,
)

private fun readCache(file: File): MutableMap<String, CachedProfile> =
    recover("reading app profile cache") {
        if (!file.exists()) return@recover mutableMapOf()
        val root = JSONObject(file.readText())
        if (root.optInt("version") != CACHE_VERSION) return@recover mutableMapOf()
        val entries = root.getJSONArray("profiles")
        mutableMapOf<String, CachedProfile>().apply {
            repeat(entries.length()) { index ->
                val entry = entries.getJSONObject(index)
                val profile = AppProfile.fromCacheJson(entry.getJSONObject("profile"))
                val stamp = PackageStamp(entry.getLong("longVersionCode"), entry.getLong("lastUpdateTime"))
                put(profile.key, CachedProfile(stamp, profile))
            }
        }
    } ?: mutableMapOf()

private fun writeCache(
    file: File,
    profiles: Collection<CachedProfile>,
) {
    val entries = JSONArray()
    profiles.forEach { (stamp, profile) ->
        entries.put(
            JSONObject()
                .put("longVersionCode", stamp.versionCode)
                .put("lastUpdateTime", stamp.lastUpdateTime)
                .put("profile", profile.toCacheJson()),
        )
    }
    val tmp = File(file.parentFile, "${file.name}.tmp")
    try {
        tmp.writeText(JSONObject().put("version", CACHE_VERSION).put("profiles", entries).toString())
        check(tmp.renameTo(file)) { "Could not replace ${file.name}" }
    } finally {
        tmp.delete()
    }
}

internal data class ManifestSignals(
    val components: List<ManifestComponent>,
    val metadata: Set<String>,
    val complete: Boolean,
)

internal data class ManifestComponent(
    val kind: String,
    val name: String,
    val permission: String?,
    val aliasTarget: String?,
    val filters: MutableList<ManifestFilter> = mutableListOf(),
    val shortcuts: MutableList<String> = mutableListOf(),
)

internal class ManifestFilter {
    val actions = linkedSetOf<String>()
    val categories = linkedSetOf<String>()
    val schemes = linkedSetOf<String>()
    val hosts = linkedSetOf<String>()
    val mimeTypes = linkedSetOf<String>()

    fun handlesUpi(): Boolean = ACTION_VIEW in actions && "upi" in schemes

    fun capabilities(): List<String> =
        buildList {
            categories.filter { it.startsWith("android.intent.category.APP_") }.forEach { add(it.substringAfterLast('.')) }
            actions.mapNotNullTo(this, capabilityActions::get)
            if (ACTION_VIEW in actions) {
                schemes.filter(viewSchemes::contains).forEach { add("ACTION_VIEW:$it") }
                mimeTypes.mapNotNull(::viewMime).forEach { add("ACTION_VIEW:$it") }
            }
        }
}

private fun readInstalledManifests(
    pm: PackageManager,
    appInfo: ApplicationInfo,
): ManifestSignals {
    val pkg = appInfo.packageName
    val resources = pm.getResourcesForApplication(appInfo)
    val shortcutLabels = mutableMapOf<Int, List<String>?>()
    return readApkManifests(appInfo.sourceDir, appInfo.splitSourceDirs) { apk ->
        recover("reading manifest for $pkg from ${apk.name}") {
            // A name-only AssetManager lookup can open a configuration split's stub manifest.
            pm.parseAndroidManifest(apk) { xml ->
                parseManifest(
                    xml,
                    pkg,
                    resolveString = { id ->
                        recover("resolving manifest string 0x${id.toString(16)} for $pkg") { resources.getString(id) }
                    },
                    loadShortcuts = { id ->
                        if (id !in shortcutLabels) {
                            shortcutLabels[id] = recover("reading shortcuts for $pkg") { readShortcuts(resources, id) }
                        }
                        shortcutLabels[id]
                    },
                )
            }
        }
    }
}

internal fun readApkManifests(
    sourceDir: String,
    splitSourceDirs: Array<String>?,
    read: (File) -> ManifestSignals?,
): ManifestSignals {
    val paths = listOf(sourceDir) + splitSourceDirs.orEmpty()
    val manifests = paths.mapNotNull { read(File(it)) }
    return ManifestSignals(
        components = manifests.flatMap { it.components },
        metadata = manifests.flatMap { it.metadata }.toSet(),
        complete = manifests.size == paths.size && manifests.all { it.complete },
    )
}

internal fun parseManifest(
    xml: XmlResourceParser,
    pkg: String,
    resolveString: (Int) -> String?,
    loadShortcuts: (Int) -> List<String>?,
): ManifestSignals {
    val components = mutableListOf<ManifestComponent>()
    val metadata = mutableSetOf<String>()
    var shortcutsComplete = true
    var inApplication = false
    var component: ManifestComponent? = null
    var filter: ManifestFilter? = null

    while (xml.next() != XmlPullParser.END_DOCUMENT) {
        if (xml.eventType == XmlPullParser.END_TAG) {
            if (xml.depth == 2) inApplication = false
            if (xml.depth == 3) component = null
            if (xml.depth == 4) filter = null
        }
        if (xml.eventType != XmlPullParser.START_TAG) continue
        when (xml.depth) {
            1 -> {
                check(xml.name == "manifest") { "Expected a manifest root" }
            }

            2 -> {
                inApplication = xml.name == "application"
            }

            3 -> {
                if (!inApplication) continue
                if (xml.name in componentTags) {
                    val name = xml.android("name") ?: continue
                    component =
                        ManifestComponent(
                            xml.name,
                            resolveClassName(pkg, name),
                            xml.android("permission"),
                            if (xml.name ==
                                "activity-alias"
                            ) {
                                xml.android("targetActivity")?.let { resolveClassName(pkg, it) }
                            } else {
                                null
                            },
                        ).also(components::add)
                } else if (xml.name == "meta-data") {
                    xml.android("name")?.let(metadata::add)
                }
            }

            4 -> {
                val owner = component ?: continue
                when (xml.name) {
                    "intent-filter" -> {
                        filter = ManifestFilter().also(owner.filters::add)
                    }

                    "meta-data" -> {
                        val name = xml.android("name") ?: continue
                        metadata.add(name)
                        if (name == "android.app.shortcuts" && owner.kind != "service") {
                            val id = xml.getAttributeResourceValue(ANDROID_NS, "resource", 0)
                            if (id != 0) {
                                val labels = loadShortcuts(id)
                                if (labels == null) shortcutsComplete = false
                                owner.shortcuts.addAll(labels.orEmpty())
                            }
                        }
                    }
                }
            }

            5 -> {
                filter?.let { readFilterTag(xml, it, resolveString) }
            }
        }
    }
    return ManifestSignals(components, metadata, shortcutsComplete)
}

private fun readFilterTag(
    xml: XmlResourceParser,
    filter: ManifestFilter,
    resolveString: (Int) -> String?,
) {
    when (xml.name) {
        "action" -> {
            xml.android("name")?.let(filter.actions::add)
        }

        "category" -> {
            xml.android("name")?.let(filter.categories::add)
        }

        "data" -> {
            xml.androidString("scheme", resolveString)?.let(filter.schemes::add)
            xml.androidString("host", resolveString)?.let(filter.hosts::add)
            xml.androidString("mimeType", resolveString)?.let(filter.mimeTypes::add)
        }
    }
}

private fun XmlResourceParser.android(name: String): String? = getAttributeValue(ANDROID_NS, name)

private fun XmlResourceParser.androidString(
    name: String,
    resolveString: (Int) -> String?,
): String? {
    val id = getAttributeResourceValue(ANDROID_NS, name, 0)
    return if (id == 0) android(name) else resolveString(id)
}

private fun resolveClassName(
    pkg: String,
    name: String,
): String =
    when {
        name.startsWith('.') -> pkg + name
        '.' !in name -> "$pkg.$name"
        else -> name
    }

private fun readShortcuts(
    resources: Resources,
    id: Int,
): List<String> =
    resources.getXml(id).use { xml ->
        buildList {
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG || xml.name != "shortcut") continue
                for (attr in listOf("shortcutShortLabel", "shortcutLongLabel")) {
                    val labelId = xml.getAttributeResourceValue(ANDROID_NS, attr, 0)
                    val label =
                        if (labelId == 0) {
                            xml.android(attr)?.takeUnless { it.startsWith('@') || it.startsWith('?') }
                        } else {
                            recover("resolving shortcut label 0x${labelId.toString(16)}") { resources.getText(labelId).toString() }
                        }
                    label?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
                }
            }
        }
    }

private val componentTags = setOf("activity", "activity-alias", "service")
private val webSchemes = setOf("http", "https")
private val viewSchemes = setOf("geo", "mailto", "tel", "sms", "smsto", "upi")
private val viewMimeFamilies = setOf("image", "video", "audio")
private val viewMimeTypes = setOf("application/pdf", "application/epub+zip", "text/html")
private val capabilityActions =
    mapOf(
        "android.intent.action.SEND" to "ACTION_SEND",
        "android.media.action.IMAGE_CAPTURE" to "ACTION_IMAGE_CAPTURE",
        "android.media.action.VIDEO_CAPTURE" to "ACTION_VIDEO_CAPTURE",
        "android.intent.action.DIAL" to "ACTION_DIAL",
        "android.intent.action.WEB_SEARCH" to "ACTION_WEB_SEARCH",
    )
private val iconPackActions = setOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme")

private fun viewMime(mimeType: String): String? =
    when {
        mimeType in viewMimeTypes -> mimeType
        '/' in mimeType && mimeType.substringBefore('/') in viewMimeFamilies -> "${mimeType.substringBefore('/')}/*"
        else -> null
    }

private val serviceSignals =
    mapOf(
        "android.media.browse.MediaBrowserService" to "MediaBrowserService",
        "android.net.VpnService" to "VpnService",
        "android.permission.BIND_VPN_SERVICE" to "VpnService",
        "android.service.autofill.AutofillService" to "AutofillService",
        "android.permission.BIND_AUTOFILL_SERVICE" to "AutofillService",
        "android.service.credentials.CredentialProviderService" to "CredentialProviderService",
        "android.permission.BIND_CREDENTIAL_PROVIDER_SERVICE" to "CredentialProviderService",
        "android.nfc.cardemulation.action.HOST_APDU_SERVICE" to "HostApduService",
        "android.permission.BIND_NFC_SERVICE" to "HostApduService",
        "android.view.InputMethod" to "InputMethodService",
        "android.permission.BIND_INPUT_METHOD" to "InputMethodService",
        "android.service.quicksettings.action.QS_TILE" to "TileService",
        "android.permission.BIND_QUICK_SETTINGS_TILE" to "TileService",
        "android.service.notification.NotificationListenerService" to "NotificationListenerService",
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" to "NotificationListenerService",
        "android.accessibilityservice.AccessibilityService" to "AccessibilityService",
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to "AccessibilityService",
    )
private val serviceKinds = serviceSignals.values.toSet()

private fun serviceCapabilities(
    className: String,
    permission: String?,
    actions: List<String>,
): Set<String> =
    buildSet {
        // BIND_NFC_SERVICE is also used for off-host services; it isn't enough by itself.
        if (permission != "android.permission.BIND_NFC_SERVICE") serviceSignals[permission]?.let(::add)
        actions.mapNotNullTo(this, serviceSignals::get)
        val simpleName = className.substringAfterLast('.')
        if (thirdPartyPrefixes.none(className::startsWith)) serviceKinds.filterTo(this) { simpleName.endsWith(it) }
    }

private fun isWearOrWatchface(
    pkg: String,
    info: PackageInfo,
    manifest: ManifestSignals?,
): Boolean {
    val wearable = "com.google.android.wearable"
    if (pkg == wearable || pkg.startsWith("$wearable.")) return true
    val appMetadata = info.applicationInfo?.metaData
    if (appMetadata?.getBoolean("$wearable.standalone") == true) return true
    val metadata = manifest?.metadata.orEmpty() + appMetadata?.keySet().orEmpty()
    if (metadata.any { it.startsWith("$wearable.watchface.") }) return true
    val declaredServices = manifest?.components.orEmpty().filter { it.kind == "service" }
    if (declaredServices.any { service -> service.filters.any { WATCH_FACE_CATEGORY in it.categories } }) return true
    val services = info.services.orEmpty().map { it.name } + declaredServices.map { it.name }
    return services.any { name ->
        thirdPartyPrefixes.none(name::startsWith) &&
            (name.endsWith("WatchFaceService", ignoreCase = true) || name.endsWith("WearableListenerService"))
    }
}

private const val WATCH_FACE_CATEGORY = "com.google.android.wearable.watchface.category.WATCH_FACE"

private val genericLinkDomains = setOf("bit.ly", "onelink.me", "app.link", "page.link", "goo.gl", "t.co", "surl.li")

internal fun filterDomains(hosts: Iterable<String>): List<String> {
    val normalized = hosts.mapNotNull(::normalizeHost).distinct()
    val branded = normalized.filterNot { host -> genericLinkDomains.any { host == it || host.endsWith(".$it") } }
    return branded.ifEmpty { normalized }.take(6)
}

private fun normalizeHost(host: String): String? {
    val normalized =
        host
            .trim()
            .lowercase()
            .removePrefix("*.")
            .removeSuffix(".")
    return normalized.takeIf { runCatching { URI("https://$normalized").host == normalized }.getOrDefault(false) }
}

internal fun webApkHost(url: String?): String? {
    val uri = url?.let { runCatching { URI(it.trim()) }.getOrNull() } ?: return null
    if (uri.scheme?.lowercase() !in webSchemes) return null
    return uri.host?.let(::normalizeHost)
}

private val thirdPartyPrefixes =
    listOf(
        "androidx.",
        "com.google.android.gms.",
        "com.google.firebase.",
        "com.facebook.",
        "com.android.billingclient.",
        "leakcanary.",
        WEBAPK_METADATA,
    )
private val genericComponentNames =
    setOf("MainActivity", "SplashActivity", "LauncherActivity", "StartActivity", "BaseActivity", "JobService", "SystemJobService")

internal fun filterComponentHints(
    classNames: Iterable<String>,
    launcherClassName: String? = null,
): List<String> =
    sequence {
        launcherClassName?.let { yield(it.substringAfterLast('.')) }
        classNames.forEach { name ->
            if (thirdPartyPrefixes.any(name::startsWith)) return@forEach
            val simpleName = name.substringAfterLast('.')
            if (simpleName !in genericComponentNames && !simpleName.startsWith("WorkManager")) yield(simpleName)
        }
    }.filter { it.isNotBlank() }.distinct().take(10).toList()

private const val PERMISSION_PREFIX = "android.permission."
private val semanticPermissionNames =
    setOf(
        "CAMERA",
        "RECORD_AUDIO",
        "ACCESS_FINE_LOCATION",
        "ACCESS_COARSE_LOCATION",
        "NFC",
        "USE_BIOMETRIC",
        "READ_CONTACTS",
        "READ_CALENDAR",
        "BODY_SENSORS",
        "ACTIVITY_RECOGNITION",
        "BLUETOOTH_CONNECT",
        "READ_SMS",
        "CALL_PHONE",
        "MANAGE_EXTERNAL_STORAGE",
        "BIND_VPN_SERVICE",
    )

internal fun filterSemanticPermissions(permissions: Iterable<String>): List<String> =
    permissions
        .asSequence()
        .mapNotNull { permission ->
            if (!permission.startsWith(PERMISSION_PREFIX)) return@mapNotNull null
            val shortName = permission.removePrefix(PERMISSION_PREFIX)
            when {
                shortName in semanticPermissionNames -> shortName
                shortName.startsWith("health.") && shortName.length > "health.".length -> shortName.substringAfterLast('.')
                else -> null
            }
        }.distinct()
        .take(10)
        .toList()

private val paymentWord = Regex("\\b(?:payments?|pay|upi|wallets?)\\b", RegexOption.IGNORE_CASE)
private val identifierBoundary = Regex("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])|_")

internal fun scopeUpiIntent(
    packageHandlesUpi: Boolean,
    isMultiLauncher: Boolean,
    upiActivities: Map<String, String?>,
    launcherClassName: String,
    launcherLabel: String,
): Boolean {
    if (!packageHandlesUpi) return false
    if (!isMultiLauncher) return true
    // Alias filters belong to the alias and can identify its target, not sibling aliases sharing that target.
    if (launcherClassName in upiActivities || launcherClassName in upiActivities.values) return true
    return listOf(launcherClassName.substringAfterLast('.'), launcherLabel).any { name ->
        paymentWord.containsMatchIn(name.replace(identifierBoundary, " "))
    }
}
