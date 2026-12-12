package dev.eggmasonvalue.applibrary.apps

import org.json.JSONArray
import org.json.JSONObject

data class OsFacts(
    val isAndroidGame: Boolean = false,
    val hasUpiIntent: Boolean = false,
    val hasHostApduService: Boolean = false,
    val hasVpnService: Boolean = false,
    val hasMediaBrowserService: Boolean = false,
    val hasAutofillOrCredentialService: Boolean = false,
    val isLauncherOrIconPack: Boolean = false,
    val isWearOrWatchface: Boolean = false,
) {
    internal fun toJson(compact: Boolean): JSONObject =
        JSONObject().apply {
            putFlag("isAndroidGame", isAndroidGame, compact)
            putFlag("hasUpiIntent", hasUpiIntent, compact)
            putFlag("hasHostApduService", hasHostApduService, compact)
            putFlag("hasVpnService", hasVpnService, compact)
            putFlag("hasMediaBrowserService", hasMediaBrowserService, compact)
            putFlag("hasAutofillOrCredentialService", hasAutofillOrCredentialService, compact)
            putFlag("isLauncherOrIconPack", isLauncherOrIconPack, compact)
            putFlag("isWearOrWatchface", isWearOrWatchface, compact)
        }

    companion object {
        internal fun fromJson(o: JSONObject): OsFacts =
            OsFacts(
                isAndroidGame = o.optBoolean("isAndroidGame"),
                hasUpiIntent = o.optBoolean("hasUpiIntent"),
                hasHostApduService = o.optBoolean("hasHostApduService"),
                hasVpnService = o.optBoolean("hasVpnService"),
                hasMediaBrowserService = o.optBoolean("hasMediaBrowserService"),
                hasAutofillOrCredentialService = o.optBoolean("hasAutofillOrCredentialService"),
                isLauncherOrIconPack = o.optBoolean("isLauncherOrIconPack"),
                isWearOrWatchface = o.optBoolean("isWearOrWatchface"),
            )
    }
}

data class AppProfile(
    val key: String,
    val packageName: String,
    val label: String,
    val appLabel: String?,
    val androidCategory: String?,
    val domains: List<String>,
    val intentCapabilities: List<String>,
    val semanticPermissions: List<String>,
    val staticShortcuts: List<String>,
    val componentHints: List<String>,
    val installSource: String,
    val isWebApk: Boolean,
    val isMultiLauncher: Boolean,
    val osFacts: OsFacts,
) {
    /** Omits empty signals, redundant fields, and false flags to keep model input focused and small. */
    fun toPromptJson(): JSONObject = toJson(compact = true)

    fun toCacheJson(): JSONObject = toJson(compact = false)

    private fun toJson(compact: Boolean): JSONObject =
        JSONObject().apply {
            if (!compact) put("key", key)
            put("packageName", packageName)
            put("label", label)
            if (!compact || appLabel != null) put("appLabel", appLabel)
            if (!compact || androidCategory != null) put("androidCategory", androidCategory)
            putStrings("domains", if (compact) domains.take(4) else domains, compact)
            val intents =
                if (compact) {
                    intentCapabilities.filterNot { it == "ACTION_VIEW:http/https" }.take(6)
                } else {
                    intentCapabilities
                }
            putStrings("intentCapabilities", intents, compact)
            putStrings("semanticPermissions", if (compact) semanticPermissions.take(6) else semanticPermissions, compact)
            putStrings("staticShortcuts", if (compact) staticShortcuts.take(4) else staticShortcuts, compact)
            putStrings("componentHints", if (compact) componentHints.take(6) else componentHints, compact)
            put("installSource", installSource)
            putFlag("isWebApk", isWebApk, compact)
            putFlag("isMultiLauncher", isMultiLauncher, compact)
            val facts = osFacts.toJson(compact)
            if (!compact || facts.length() > 0) put("osFacts", facts)
        }

    companion object {
        fun fromCacheJson(o: JSONObject): AppProfile =
            AppProfile(
                key = o.getString("key"),
                packageName = o.getString("packageName"),
                label = o.getString("label"),
                appLabel = o.nullableString("appLabel"),
                androidCategory = o.nullableString("androidCategory"),
                domains = o.readStrings("domains"),
                intentCapabilities = o.readStrings("intentCapabilities"),
                semanticPermissions = o.readStrings("semanticPermissions"),
                staticShortcuts = o.readStrings("staticShortcuts"),
                componentHints = o.readStrings("componentHints"),
                installSource = o.getString("installSource"),
                isWebApk = o.optBoolean("isWebApk"),
                isMultiLauncher = o.optBoolean("isMultiLauncher"),
                osFacts = o.optJSONObject("osFacts")?.let { OsFacts.fromJson(it) } ?: OsFacts(),
            )
    }
}

private fun JSONObject.putFlag(
    name: String,
    value: Boolean,
    compact: Boolean,
) {
    if (!compact || value) put(name, value)
}

private fun JSONObject.putStrings(
    name: String,
    values: List<String>,
    compact: Boolean,
) {
    if (!compact || values.isNotEmpty()) put(name, JSONArray(values))
}

private fun JSONObject.nullableString(name: String): String? = if (isNull(name)) null else getString(name)

private fun JSONObject.readStrings(name: String): List<String> {
    val values = optJSONArray(name) ?: return emptyList()
    return List(values.length()) { values.getString(it) }
}
