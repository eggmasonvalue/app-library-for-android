package dev.eggmasonvalue.applibrary.library

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class Ontology(
    val version: Int = 1,
    val minSplitSize: Int = 4,
    val minFolderSize: Int = 3,
    val domains: List<DomainSpec>,
) {
    fun enabledDomains(): List<DomainSpec> = domains.filter { it.enabled }

    fun descriptionForCategoryName(name: String): String? {
        for (domain in domains) {
            if (domain.name.equals(name, ignoreCase = true)) {
                return criteriaText(domain.what, domain.notFor, domain.examples)
            }
            val leaf = domain.leaves.find { it.name.equals(name, ignoreCase = true) }
            if (leaf != null) return criteriaText(leaf.what, leaf.notFor, leaf.examples)
        }
        return null
    }

    fun validate(): List<String> =
        buildList {
            if (enabledDomains().isEmpty()) add("At least one domain must be enabled")
            if (version < 1) add("Version must be positive")
            if (minSplitSize < 1) add("Minimum split size must be positive")
            if (minFolderSize < 1) add("Minimum folder size must be positive")
            val ids = mutableSetOf<String>()

            fun checkEntry(
                id: String,
                name: String,
            ) {
                if (!slugPattern.matches(id)) add("Invalid ID: '$id'")
                if (!ids.add(id)) add("Duplicate ID: '$id'")
                if (name.isBlank()) add("Name must not be blank: '$id'")
            }
            domains.forEach { domain ->
                checkEntry(domain.id, domain.name)
                domain.leaves.forEach { checkEntry(it.id, it.name) }
            }
        }

    fun toJson(): String =
        JSONObject()
            .put("version", version)
            .put("minSplitSize", minSplitSize)
            .put("minFolderSize", minFolderSize)
            .put("domains", JSONArray(domains.map { it.toJson() }))
            .toString(2)

    companion object {
        fun fromJson(json: String): Ontology {
            val o = JSONObject(json)
            return Ontology(
                version = if (o.has("version")) o.getInt("version") else 1,
                minSplitSize = if (o.has("minSplitSize")) o.getInt("minSplitSize") else 4,
                minFolderSize = if (o.has("minFolderSize")) o.getInt("minFolderSize") else 3,
                domains =
                    o.getJSONArray("domains").decode { domain ->
                        val spec = LeafSpec.fromJson(domain)
                        DomainSpec(
                            spec.id,
                            spec.name,
                            spec.what,
                            spec.notFor,
                            spec.examples,
                            spec.pinned,
                            spec.enabled,
                            domain.getJSONArray("leaves").decode(LeafSpec::fromJson),
                        )
                    },
            )
        }
    }
}

data class DomainSpec(
    val id: String,
    val name: String,
    val what: String,
    val notFor: String,
    val examples: List<String>,
    val pinned: Boolean = false,
    val enabled: Boolean = true,
    val leaves: List<LeafSpec>,
) {
    internal fun toJson(): JSONObject =
        LeafSpec(id, name, what, notFor, examples, pinned, enabled)
            .toJson()
            .put("leaves", JSONArray(leaves.map { it.toJson() }))
}

data class LeafSpec(
    val id: String,
    val name: String,
    val what: String,
    val notFor: String,
    val examples: List<String>,
    val pinned: Boolean = false,
    val enabled: Boolean = true,
) {
    internal fun toJson(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("name", name)
            .put("what", what)
            .put("notFor", notFor)
            .put("examples", JSONArray(examples))
            .put("pinned", pinned)
            .put("enabled", enabled)

    companion object {
        internal fun fromJson(o: JSONObject): LeafSpec =
            LeafSpec(
                id = o.getString("id"),
                name = o.getString("name"),
                what = o.getString("what"),
                notFor = o.getString("notFor"),
                examples = o.getJSONArray("examples").strings(),
                pinned = if (o.has("pinned")) o.getBoolean("pinned") else false,
                enabled = if (o.has("enabled")) o.getBoolean("enabled") else true,
            )
    }
}

fun DomainSpec.enabledLeaves(): List<LeafSpec> = leaves.filter { it.enabled }

private val slugPattern = Regex("[a-z0-9_]+")
private val slugSeparators = Regex("[^a-z0-9]+")

fun uniqueSlug(
    name: String,
    existing: Set<String>,
): String {
    val base =
        name
            .lowercase(Locale.ROOT)
            .replace(slugSeparators, "_")
            .trim('_')
            .ifEmpty { "category" }
    if (base !in existing) return base
    return generateSequence(2) { it + 1 }.map { "${base}_$it" }.first { it !in existing }
}

fun criteriaText(
    what: String,
    notFor: String,
    examples: List<String>,
): String =
    buildList {
        fun clause(
            label: String,
            value: String,
        ) {
            val body = value.trim()
            if (body.isNotEmpty()) add("$label: $body" + if (body.last() in ".!?") "" else ".")
        }
        clause("Covers", what)
        clause("Not for", notFor)
        clause("Examples", examples.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", "))
    }.joinToString(" ")

internal fun JSONArray.strings(): List<String> = List(length(), ::getString)

internal fun <T> JSONArray.decode(parse: (JSONObject) -> T): List<T> = List(length()) { parse(getJSONObject(it)) }
