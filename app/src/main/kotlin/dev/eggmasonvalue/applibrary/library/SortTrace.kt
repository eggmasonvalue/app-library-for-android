package dev.eggmasonvalue.applibrary.library

import android.content.Context
import dev.eggmasonvalue.applibrary.apps.OsFacts
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ScoredOption(
    val id: String,
    val name: String,
    val score: Double,
    val leafFits: Double? = null,
) {
    internal fun toJson(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("name", name)
            .put("score", score)
            .put("leafFits", leafFits)

    companion object {
        internal fun fromJson(o: JSONObject): ScoredOption =
            ScoredOption(
                o.getString("id"),
                o.getString("name"),
                o.getDouble("score"),
                if (o.isNull("leafFits")) null else o.getDouble("leafFits"),
            )
    }
}

data class SortTrace(
    val appKey: String,
    val label: String,
    val packageName: String,
    val domains: List<String>,
    val intentCapabilities: List<String>,
    val componentHints: List<String>,
    val staticShortcuts: List<String>,
    val androidCategory: String?,
    val osFacts: OsFacts,
    val domainFits: Double,
    val outOfOntology: Boolean,
    val topDomains: List<ScoredOption>,
    val topLeaves: List<ScoredOption>,
    val guardrails: List<String>,
    val finalCategory: String,
) {
    fun toJson(): String = toJsonObject().toString(2)

    internal fun toJsonObject(): JSONObject =
        JSONObject()
            .put("appKey", appKey)
            .put("label", label)
            .put("packageName", packageName)
            .put("domains", JSONArray(domains))
            .put("intentCapabilities", JSONArray(intentCapabilities))
            .put("componentHints", JSONArray(componentHints))
            .put("staticShortcuts", JSONArray(staticShortcuts))
            .put("androidCategory", androidCategory ?: JSONObject.NULL)
            .put("osFacts", osFacts.toJson(compact = false))
            .put("domainFits", domainFits)
            .put("outOfOntology", outOfOntology)
            .put("topDomains", JSONArray(topDomains.map { it.toJson() }))
            .put("topLeaves", JSONArray(topLeaves.map { it.toJson() }))
            .put("guardrails", JSONArray(guardrails))
            .put("finalCategory", finalCategory)

    companion object {
        fun fromJson(json: String): SortTrace = fromJsonObject(JSONObject(json))

        internal fun fromJsonObject(o: JSONObject): SortTrace =
            SortTrace(
                appKey = o.getString("appKey"),
                label = o.getString("label"),
                packageName = o.getString("packageName"),
                domains = o.getJSONArray("domains").strings(),
                intentCapabilities = o.getJSONArray("intentCapabilities").strings(),
                componentHints = o.getJSONArray("componentHints").strings(),
                staticShortcuts = o.getJSONArray("staticShortcuts").strings(),
                androidCategory = if (o.isNull("androidCategory")) null else o.getString("androidCategory"),
                osFacts = OsFacts.fromJson(o.getJSONObject("osFacts")),
                domainFits = o.getDouble("domainFits"),
                outOfOntology = o.getBoolean("outOfOntology"),
                topDomains = o.getJSONArray("topDomains").decode(ScoredOption::fromJson),
                topLeaves = o.getJSONArray("topLeaves").decode(ScoredOption::fromJson),
                guardrails = o.getJSONArray("guardrails").strings(),
                finalCategory = o.getString("finalCategory"),
            )
    }
}

data class SortTraceFile(
    val sortedAt: Long,
    val model: String,
    val totalInputTokens: Int,
    val durationMs: Long,
    val entries: Map<String, SortTrace>,
) {
    fun toJson(): String =
        JSONObject()
            .put("sortedAt", sortedAt)
            .put("model", model)
            .put("totalInputTokens", totalInputTokens)
            .put("durationMs", durationMs)
            .put("entries", JSONObject().apply { entries.forEach { (key, trace) -> put(key, trace.toJsonObject()) } })
            .toString(2)

    companion object {
        fun fromJson(json: String): SortTraceFile {
            val o = JSONObject(json)
            val entries = o.getJSONObject("entries")
            return SortTraceFile(
                sortedAt = o.getLong("sortedAt"),
                model = o.getString("model"),
                totalInputTokens = o.getInt("totalInputTokens"),
                durationMs = o.getLong("durationMs"),
                entries = entries.keys().asSequence().associateWith { SortTrace.fromJsonObject(entries.getJSONObject(it)) },
            )
        }
    }
}

class SortTraceStore(
    context: Context,
) {
    private val file = File(context.filesDir, "sort_trace.json")

    fun load(): SortTraceFile? = runCatching { SortTraceFile.fromJson(file.readText()) }.getOrNull()

    @Synchronized
    fun save(trace: SortTraceFile) = file.replaceWithJson(trace.toJson())
}
