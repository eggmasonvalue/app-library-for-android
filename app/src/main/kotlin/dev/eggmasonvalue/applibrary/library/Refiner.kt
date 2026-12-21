package dev.eggmasonvalue.applibrary.library

import android.content.Context
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerationConfig
import com.google.mlkit.genai.prompt.ModelConfig
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import dev.eggmasonvalue.applibrary.apps.AppInspector
import dev.eggmasonvalue.applibrary.apps.AppProfile
import dev.eggmasonvalue.applibrary.apps.installedApps
import dev.eggmasonvalue.applibrary.decision.Answer
import dev.eggmasonvalue.applibrary.decision.DecisionClient
import dev.eggmasonvalue.applibrary.decision.Question
import dev.eggmasonvalue.applibrary.settings.Settings
import dev.eggmasonvalue.applibrary.settings.SettingsStore
import dev.eggmasonvalue.applibrary.widget.Widgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

sealed interface RefineOp {
    data class MoveApps(
        val appMentions: List<String>,
        val targetCategory: String,
        val createIfMissing: Boolean = false,
    ) : RefineOp

    data class RenameCategory(
        val from: String,
        val to: String,
    ) : RefineOp

    data class MergeCategories(
        val sources: List<String>,
        val targetName: String,
    ) : RefineOp

    data class DeleteCategory(
        val name: String,
        val redistribute: Boolean = true,
    ) : RefineOp

    data class SelectByCriteria(
        val query: String,
        val targetCategory: String,
        val createIfMissing: Boolean = true,
        val exclusiveMove: Boolean = true,
    ) : RefineOp

    data class SplitCategory(
        val sourceCategory: String,
        val newBuckets: List<BucketSpec>,
    ) : RefineOp
}

data class BucketSpec(
    val name: String,
    val criteria: String,
)

data class CandidateApp(
    val appKey: String,
    val label: String,
    val fromCategory: String?,
    val toCategory: String,
    val score: Double? = null,
    val selectedByDefault: Boolean = true,
)

enum class RefineMode { REFINE, CREATE_CATEGORY }

data class RefineProgress(
    val step: String,
    val done: Int = 0,
    val total: Int = 0,
    val doneBatches: Int = 0,
    val totalBatches: Int = 0,
    val detail: String? = null,
)

data class RefinePreview(
    val prompt: String,
    val mode: RefineMode,
    val ops: List<RefineOp>,
    val summary: String,
    val usedCloud: Boolean,
    val addedCategories: List<String>,
    val removedCategories: List<String>,
    val renamedCategories: List<Pair<String, String>>,
    val moves: List<CandidateApp>,
    val proposedLibrary: Library,
    val createdUserCategoryQuery: Pair<String, String>? = null,
    internal val diff: LibraryDiff? = null,
)

/** Ordered edits let toggles replay from the original snapshot, including chained moves and renames. */
class LibraryDiff internal constructor(
    internal val base: Library,
    private val edits: List<(Library, (CandidateApp) -> Boolean) -> Library>,
) {
    internal fun apply(
        current: Library,
        selected: (CandidateApp) -> Boolean,
    ): Library {
        require(current == base) { "The library changed; generate a new preview." }
        return edits.fold(current) { library, edit -> edit(library, selected) }
    }
}

/** A target present in the map replaces that target's defaults; omitted targets keep their defaults. */
fun applyPreview(
    current: Library,
    preview: RefinePreview,
    selectedKeysByTarget: Map<String, Set<String>>? = null,
): Library =
    if (selectedKeysByTarget == null) {
        preview.proposedLibrary
    } else {
        checkNotNull(preview.diff).apply(current) { move ->
            selectedKeysByTarget[move.toCategory]?.contains(move.appKey) ?: move.selectedByDefault
        }
    }

fun interface IntentParser {
    suspend fun parse(
        prompt: String,
        mode: RefineMode,
        existingCategories: List<String>,
        existingUserCategories: List<String>,
    ): List<RefineOp>
}

class NanoIntentParser : IntentParser {
    override suspend fun parse(
        prompt: String,
        mode: RefineMode,
        existingCategories: List<String>,
        existingUserCategories: List<String>,
    ): List<RefineOp> {
        val input =
            JSONObject()
                .put("prompt", prompt)
                .put("categories", JSONArray(existingCategories))
                .put("userCategories", JSONArray(existingUserCategories))
        val task =
            if (mode == RefineMode.CREATE_CATEGORY) {
                "Return one SelectByCriteria with a clean 1–3 word folder name, a clear selection query, " +
                    "createIfMissing true and exclusiveMove false."
            } else {
                "Use MoveApps for named apps and SelectByCriteria for a description of matching apps. " +
                    "Keep SelectByCriteria exclusive unless an overlapping personal folder is requested."
            }
        val raw =
            try {
                val model = nanoPromptClient()
                try {
                    model
                        .generateContent(
                            generateContentRequest(TextPart("$intentInstructions\n$task\nInput: $input")) {
                                temperature = 0.0f
                                enableThinking = false
                            },
                        ).candidates
                        .firstOrNull()
                        ?.text
                        .orEmpty()
                } finally {
                    model.close()
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (mode != RefineMode.CREATE_CATEGORY) throw exception
                ""
            }
        return parseOpsJson(raw, mode, prompt)
    }
}

internal fun nanoPromptClient() =
    Generation.getClient(
        GenerationConfig
            .Builder()
            .apply {
                modelConfig = ModelConfig.Builder().apply { preference = ModelPreference.FULL }.build()
            }.build(),
    )

private val intentInstructions =
    """
    Translate the library request into strict JSON {"ops":[...]}, with no prose or Markdown.
    Each op has a "type" and only the fields corresponding to that type:
    MoveApps: appMentions (strings), targetCategory (string), createIfMissing (boolean, default false)
    RenameCategory: from (string), to (string)
    MergeCategories: sources (at least two category names), targetName (string)
    DeleteCategory: name (string), redistribute (boolean, default true)
    SelectByCriteria: query (string), targetCategory (string), createIfMissing (boolean, default true),
    exclusiveMove (boolean, default true)
    SplitCategory: sourceCategory (string), newBuckets (at least two objects with name and criteria strings)
    Put operations in execution order. If the request cannot be interpreted, return {"ops":[]}.
    """.trimIndent()

internal fun parseOpsJson(
    raw: String,
    mode: RefineMode,
    fallbackPrompt: String,
): List<RefineOp> {
    // Start at the object, allowing a Markdown fence or short preamble around it.
    val ops =
        runCatching {
            val objectStart = raw.indexOf('{')
            val root = JSONTokener(raw.substring(objectStart)).nextValue() as JSONObject
            root.getJSONArray("ops").decode(::readRefineOp)
        }.getOrDefault(emptyList())
    if (mode == RefineMode.REFINE) return ops
    val selection = ops.singleOrNull() as? RefineOp.SelectByCriteria
    return listOf(
        if (selection == null) {
            RefineOp.SelectByCriteria(fallbackPrompt.trim(), fallbackTitle(fallbackPrompt), exclusiveMove = false)
        } else {
            selection.copy(
                targetCategory =
                    selection.targetCategory
                        .split(Regex("\\s+"))
                        .take(3)
                        .joinToString(" "),
                createIfMissing = true,
                exclusiveMove = false,
            )
        },
    )
}

private fun readRefineOp(o: JSONObject): RefineOp {
    fun text(name: String) = nonBlank(o.get(name))

    fun strings(name: String): List<String> = o.getJSONArray(name).let { array -> List(array.length()) { nonBlank(array.get(it)) } }

    fun flag(
        name: String,
        default: Boolean,
    ) = if (o.has(name)) o.get(name) as Boolean else default

    return when (if (o.has("type")) text("type") else text("op")) {
        "MoveApps" -> {
            RefineOp.MoveApps(
                strings("appMentions").also { require(it.isNotEmpty()) },
                text("targetCategory"),
                flag("createIfMissing", false),
            )
        }

        "RenameCategory" -> {
            RefineOp.RenameCategory(text("from"), text("to"))
        }

        "MergeCategories" -> {
            RefineOp.MergeCategories(strings("sources").also { require(it.size >= 2) }, text("targetName"))
        }

        "DeleteCategory" -> {
            RefineOp.DeleteCategory(text("name"), flag("redistribute", true))
        }

        "SelectByCriteria" -> {
            RefineOp.SelectByCriteria(text("query"), text("targetCategory"), flag("createIfMissing", true), flag("exclusiveMove", true))
        }

        "SplitCategory" -> {
            RefineOp.SplitCategory(
                text("sourceCategory"),
                o
                    .getJSONArray("newBuckets")
                    .decode { BucketSpec(nonBlank(it.get("name")), nonBlank(it.get("criteria"))) }
                    .also { require(it.size >= 2) },
            )
        }

        else -> {
            error("Unknown refine operation")
        }
    }
}

private fun nonBlank(value: Any): String = (value as String).trim().also { require(it.isNotEmpty()) }

private fun fallbackTitle(prompt: String): String {
    val subject =
        prompt
            .trim()
            .replace(Regex("^(?:please\\s+)?(?:create|make|build|group|show)\\b\\s*", RegexOption.IGNORE_CASE), "")
            .replace(
                Regex(
                    "^(?:(?:a|an|my|new|the|all)\\s+)*(?:(?:folder|category|apps)\\b\\s*)?(?:(?:called|named|for|with|of)\\s+)?",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            ).replace(Regex("\\s+apps\\s*[.!?]*$", RegexOption.IGNORE_CASE), "")
    return Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}'-]*")
        .findAll(subject)
        .take(3)
        .joinToString(" ") { it.value.replaceFirstChar(Char::titlecase) }
        .ifEmpty { "My Category" }
}

class Refiner(
    private val context: Context,
    private val store: LibraryStore,
    private val settingsStore: SettingsStore,
    private val ontologyStore: OntologyStore,
    private val inspector: AppInspector,
    private val parser: IntentParser = NanoIntentParser(),
    private val clientFactory: (Settings) -> DecisionClient = DecisionClient.Companion::forSettings,
) {
    suspend fun preview(
        prompt: String,
        mode: RefineMode,
        onStatus: ((RefineProgress) -> Unit)? = null,
    ): RefinePreview {
        require(prompt.isNotBlank()) { "Enter a library instruction." }
        val library = currentLibrary()
        onStatus?.invoke(RefineProgress("Interpreting your request…"))
        val ops = parser.parse(prompt, mode, library.categories.map { it.name }, library.userCategories.map { it.name })
        require(ops.isNotEmpty()) { "Couldn't interpret that library edit." }
        return previewOps(prompt, mode, ops, library, onStatus)
    }

    suspend fun previewCreateUserCategory(
        name: String,
        query: String,
        onStatus: ((RefineProgress) -> Unit)? = null,
    ): RefinePreview {
        val trimmedName = name.trim()
        val trimmedQuery = query.trim()
        require(trimmedName.isNotEmpty()) { "Enter a folder name." }
        require(trimmedQuery.isNotEmpty()) { "Describe what belongs in this folder." }
        val library = currentLibrary()
        require(!library.hasCategoryNameIgnoreCase(trimmedName)) { "A folder named '$trimmedName' already exists." }
        val op = RefineOp.SelectByCriteria(trimmedQuery, trimmedName, createIfMissing = true, exclusiveMove = false)
        return previewOps(trimmedQuery, RefineMode.CREATE_CATEGORY, listOf(op), library, onStatus)
    }

    suspend fun previewEditUserCategoryQuery(
        categoryName: String,
        newQuery: String,
        onStatus: ((RefineProgress) -> Unit)? = null,
    ): RefinePreview {
        val trimmedQuery = newQuery.trim()
        require(trimmedQuery.isNotEmpty()) { "Describe what belongs in this folder." }
        val library = currentLibrary()
        val category = requireNotNull(library.userCategory(categoryName)) { "No folder named '$categoryName'." }
        val op = RefineOp.SelectByCriteria(trimmedQuery, category.name, createIfMissing = false, exclusiveMove = false)
        return previewOps(trimmedQuery, RefineMode.CREATE_CATEGORY, listOf(op), library, onStatus)
    }

    suspend fun previewRefreshUserCategory(
        categoryName: String,
        onStatus: ((RefineProgress) -> Unit)? = null,
    ): RefinePreview {
        val library = currentLibrary()
        val category = requireNotNull(library.userCategory(categoryName)) { "No folder named '$categoryName'." }
        val query = requireNotNull(category.query?.takeIf { it.isNotBlank() }) { "This folder has no saved selection query." }
        return previewEditUserCategoryQuery(category.name, query, onStatus)
    }

    fun commit(
        preview: RefinePreview,
        selectedMoves: Set<CandidateApp>? = null,
    ): Library =
        synchronized(store) {
            val current = currentLibrary()
            val diff = checkNotNull(preview.diff)
            require(current == diff.base) { "The library changed; generate a new preview." }
            val updated = if (selectedMoves == null) preview.proposedLibrary else diff.apply(current) { it in selectedMoves }
            preview.renamedCategories.forEach { (from, to) -> Widgets.rebindCategory(context, from, to) }
            updated.also(store::save)
        }

    private fun currentLibrary(): Library = store.state.value ?: Library(emptyList(), 0L)

    private suspend fun previewOps(
        prompt: String,
        mode: RefineMode,
        ops: List<RefineOp>,
        library: Library,
        onStatus: ((RefineProgress) -> Unit)?,
    ): RefinePreview {
        val settings = settingsStore.state.value
        val ontology = ontologyStore.state.value
        val needsProfiles =
            ops.any {
                it is RefineOp.MoveApps || it is RefineOp.SelectByCriteria || it is RefineOp.SplitCategory ||
                    (it is RefineOp.DeleteCategory && it.redistribute)
            }
        val profiles =
            if (needsProfiles) {
                onStatus?.invoke(RefineProgress("Inspecting installed apps…"))
                withContext(Dispatchers.IO) { inspector.inspectAll(context.installedApps()) }
            } else {
                emptyList()
            }
        return executeOps(prompt, mode, ops, library, profiles, ontology, {
            check(settings.isConfigured()) { "Configure a decision provider in Settings to match apps by description." }
            clientFactory(settings)
        }, onStatus)
    }
}

internal suspend fun executeOps(
    prompt: String,
    mode: RefineMode,
    ops: List<RefineOp>,
    library: Library,
    profiles: List<AppProfile>,
    ontology: Ontology,
    clientProvider: () -> DecisionClient,
    onStatus: ((RefineProgress) -> Unit)? = null,
): RefinePreview {
    val execution = RefineExecution(library, profiles, ontology, clientProvider, onStatus)
    ops.forEach { execution.execute(it) }
    return execution.preview(prompt, mode, ops)
}

private typealias RefineEdit = (Library, (CandidateApp) -> Boolean) -> Library

private class RefineExecution(
    private val base: Library,
    private val profiles: List<AppProfile>,
    private val ontology: Ontology,
    clientProvider: () -> DecisionClient,
    private val onStatus: ((RefineProgress) -> Unit)?,
) {
    private var library = base
    private val profilesByKey = profiles.associateBy { it.key }
    private val edits = mutableListOf<RefineEdit>()
    private val moves = mutableListOf<CandidateApp>()
    private val renames = linkedMapOf<String, String>()

    // Unchecking a split or redistribution can keep its otherwise removed source alive.
    private val restorableNames = mutableListOf<String>()
    private val occupiedNames get() = library.allCategories.map { it.name } + restorableNames
    private val client = lazy(clientProvider)
    private val permits = Semaphore(3)
    private var savedQuery: Pair<String, String>? = null

    suspend fun execute(op: RefineOp) {
        when (op) {
            is RefineOp.RenameCategory -> rename(op)
            is RefineOp.MergeCategories -> merge(op)
            is RefineOp.MoveApps -> move(op)
            is RefineOp.DeleteCategory -> delete(op)
            is RefineOp.SelectByCriteria -> select(op)
            is RefineOp.SplitCategory -> split(op)
        }
    }

    fun preview(
        prompt: String,
        mode: RefineMode,
        ops: List<RefineOp>,
    ): RefinePreview {
        val before = base.allCategories.map { it.name }
        val after = library.allCategories.map { it.name }
        val renamed = renames.filter { (from, to) -> from != to && from in before && to in after }.toList()
        val added = after.filter { it !in before && renamed.none { (_, to) -> to == it } }
        val removed = before.filter { it !in after && renamed.none { (from, _) -> from == it } }
        val query = savedQuery?.takeIf { (target, _) -> library.userCategory(target) != null }
        val selectedCount = moves.count(CandidateApp::selectedByDefault)
        val summary =
            when {
                query != null -> {
                    val folder = checkNotNull(library.userCategory(query.first))
                    val verb = if (folder.name in added) "Create" else "Update"
                    "$verb folder '${folder.name}' with ${appCount(folder.apps.size)}"
                }

                added.size == 1 -> {
                    "Create folder '${added.single()}' with ${appCount(checkNotNull(library[added.single()]).apps.size)}"
                }

                renamed.size == 1 && removed.isEmpty() && selectedCount == 0 -> {
                    val (from, to) = renamed.single()
                    "Rename '$from' to '$to'"
                }

                removed.size == 1 && selectedCount == 0 -> {
                    "Remove folder '${removed.single()}'"
                }

                selectedCount > 0 -> {
                    "Move ${appCount(selectedCount)}"
                }

                added.isNotEmpty() || removed.isNotEmpty() || renamed.isNotEmpty() -> {
                    "Update library folders"
                }

                moves.isNotEmpty() -> {
                    "Review ${appCount(moves.size)}"
                }

                else -> {
                    "No changes"
                }
            }
        return RefinePreview(
            prompt,
            mode,
            ops,
            summary,
            client.isInitialized(),
            added,
            removed,
            renamed,
            moves.toList(),
            library,
            query,
            LibraryDiff(base, edits.toList()),
        )
    }

    private fun record(edit: RefineEdit) {
        edits += edit
        library = edit(library, CandidateApp::selectedByDefault)
    }

    private fun rename(op: RefineOp.RenameCategory) {
        val from = requireNotNull(library.allCategories.find { it.name.sameName(op.from) }) { "No folder named '${op.from}'." }.name
        val to = nonBlank(op.to)
        require(occupiedNames.none { it != from && it.sameName(to) }) { "A folder named '$to' already exists." }
        val original = renames.entries.find { it.value == from }?.key ?: from
        renames[original] = to
        savedQuery = savedQuery?.let { (name, query) -> (if (name == from) to else name) to query }
        record { lib, _ ->
            lib.copy(
                categories = lib.categories.map { if (it.name == from) it.copy(name = to) else it },
                userCategories = lib.userCategories.map { if (it.name == from) it.copy(name = to) else it },
            )
        }
    }

    private fun merge(op: RefineOp.MergeCategories) {
        val sources = op.sources.map { library.requireAutomatic(it).name }.toSet()
        require(sources.size >= 2) { "Choose at least two different automatic folders to merge." }
        val requested = nonBlank(op.targetName)
        val existing = library.automatic(requested)
        require(existing == null || existing.name in sources) { "A folder named '$requested' already exists outside the merge." }
        val target = existing?.name ?: uniqueCategoryName(requested, occupiedNames)
        record { lib, _ ->
            val apps = lib.categories.filter { it.name in sources }.flatMapTo(linkedSetOf()) { it.apps }
            lib.replaceAutomatic(sources, listOf(Category(target, apps)))
        }
    }

    private suspend fun move(op: RefineOp.MoveApps) {
        val target = targetName(op.targetCategory, overlapping = false, op.createIfMissing)
        val candidates = linkedMapOf<String, CandidateApp>()
        for (mention in op.appMentions) {
            val local = localMatches(nonBlank(mention))
            if (local.isNotEmpty()) {
                local.forEach { candidates[it.key] = candidate(it.key, target) }
            } else {
                decide(profiles.map { it.key }, 1) { i -> listOf(Question.Noul("Does `apps[$i]` match this app mention: $mention?")) }
                    .forEach { (key, answers) ->
                        val probability = (answers.single() as Answer.NoulAnswer).probability
                        if (probability >= 0.40) candidates.putIfAbsent(key, candidate(key, target, probability, probability >= 0.70))
                    }
            }
        }
        recordSelection(target, candidates.values.filter { it.fromCategory != target })
    }

    private fun localMatches(mention: String): List<AppProfile> {
        val fields = profiles.associateWith { listOfNotNull(it.label, it.appLabel, it.packageName) + it.domains }
        val exact = profiles.filter { profile -> fields.getValue(profile).any { it.sameName(mention) } }
        if (exact.isNotEmpty()) return exact
        val prefix = profiles.filter { profile -> fields.getValue(profile).any { it.startsWith(mention, ignoreCase = true) } }
        if (prefix.isNotEmpty()) return prefix
        return profiles.filter { profile -> fields.getValue(profile).any { it.contains(mention, ignoreCase = true) } }
    }

    private suspend fun select(op: RefineOp.SelectByCriteria) {
        val overlapping = !op.exclusiveMove
        val target = targetName(op.targetCategory, overlapping, op.createIfMissing)
        val candidates =
            decide(profiles.map { it.key }, 2) { i ->
                listOf(
                    Question.Score("How closely does `apps[$i]` match: ${op.query}?", relevanceRubric),
                    Question.Noul("Does `apps[$i]` match: ${op.query}?"),
                )
            }.mapNotNull { (key, answers) ->
                val score = (answers[0] as Answer.ScoreAnswer).score
                val probability = (answers[1] as Answer.NoulAnswer).probability
                val confident = probability >= 0.70 && score >= 1.6
                val borderline = (probability >= 0.40 && probability < 0.70) || (probability >= 0.70 && score in 1.1..1.6)
                if (!confident && !borderline) return@mapNotNull null
                candidate(key, target, probability, confident, overlapping).takeUnless { !overlapping && it.fromCategory == target }
            }
        if (overlapping) savedQuery = target to op.query
        recordSelection(target, candidates, query = op.query.takeIf { overlapping })
    }

    private fun recordSelection(
        target: String,
        candidates: List<CandidateApp>,
        query: String? = null,
    ) {
        moves += candidates
        record { lib, selected ->
            val keys = candidates.filter(selected).mapTo(linkedSetOf()) { it.appKey }
            if (query != null) {
                val folder = UserCategory(target, keys, query)
                val folders = lib.userCategories
                lib.copy(
                    userCategories =
                        if (folders.any { it.name == target }) {
                            folders.map {
                                if (it.name ==
                                    target
                                ) {
                                    folder
                                } else {
                                    it
                                }
                            }
                        } else {
                            folders + folder
                        },
                )
            } else {
                val categories = if (lib.automatic(target) == null) lib.categories + Category(target, emptySet()) else lib.categories
                lib.copy(categories = categories.map { it.copy(apps = if (it.name == target) it.apps + keys else it.apps - keys) })
            }
        }
    }

    private fun targetName(
        name: String,
        overlapping: Boolean,
        create: Boolean,
    ): String {
        val requested = nonBlank(name)
        val existing = if (overlapping) library.userCategory(requested)?.name else library.automatic(requested)?.name
        if (existing != null) return existing
        require(create) { "No ${if (overlapping) "user" else "automatic"} folder named '$requested'." }
        return uniqueCategoryName(requested, occupiedNames)
    }

    private suspend fun split(op: RefineOp.SplitCategory) {
        val source = library.requireAutomatic(op.sourceCategory)
        require(op.newBuckets.size >= 2) { "Choose at least two buckets to split into." }
        val used = occupiedNames.toMutableList()
        val criteria =
            op.newBuckets.associate { bucket ->
                val name = uniqueCategoryName(nonBlank(bucket.name), used)
                used += name
                name to bucket.criteria
            }
        val assignments = classify(source, criteria, checkFit = true)
        restorableNames += source.name
        moves += assignments
        record { lib, selected ->
            val original = lib.automatic(source.name)
            if (original == null) {
                lib
            } else {
                val byBucket = assignments.filter { it.appKey in original.apps && selected(it) }.groupBy { it.toCategory }
                val buckets =
                    criteria.keys.mapNotNull { name ->
                        byBucket[name]?.let { Category(name, it.mapTo(linkedSetOf()) { move -> move.appKey }) }
                    }
                val remaining = original.apps - buckets.flatMap { it.apps }.toSet()
                lib.replaceAutomatic(
                    setOf(source.name),
                    buckets + listOfNotNull(original.copy(apps = remaining).takeIf { remaining.isNotEmpty() }),
                )
            }
        }
    }

    private suspend fun delete(op: RefineOp.DeleteCategory) {
        val user = library.userCategory(op.name)
        if (user != null) {
            record { lib, _ -> lib.copy(userCategories = lib.userCategories.filterNot { it.name == user.name }) }
            return
        }
        val source = library.requireAutomatic(op.name)
        val destinations = library.categories.filterNot { it.name == source.name }
        if (!op.redistribute || source.apps.isEmpty()) {
            record { lib, _ -> lib.copy(categories = lib.categories.filterNot { it.name == source.name }) }
            return
        }
        require(destinations.isNotEmpty()) { "There are no other automatic folders to redistribute apps into." }
        val criteria = destinations.associate { it.name to (ontology.descriptionForCategoryName(it.name) ?: it.name) }
        val assignments = classify(source, criteria, checkFit = false)
        restorableNames += source.name
        moves += assignments
        record { lib, selected ->
            val original = lib.automatic(source.name)
            if (original == null) {
                lib
            } else {
                // A prior split bucket may not exist after its own moves are unchecked.
                val chosen = assignments.filter { it.appKey in original.apps && lib.automatic(it.toCategory) != null && selected(it) }
                val remaining = original.apps - chosen.mapTo(hashSetOf()) { it.appKey }
                val byTarget = chosen.groupBy { it.toCategory }
                lib.copy(
                    categories =
                        lib.categories.mapNotNull { category ->
                            if (category.name == source.name) {
                                category.copy(apps = remaining).takeIf { remaining.isNotEmpty() }
                            } else {
                                category.copy(apps = category.apps + byTarget[category.name].orEmpty().map { it.appKey })
                            }
                        },
                )
            }
        }
    }

    private suspend fun classify(
        source: Category,
        criteria: Map<String, String>,
        checkFit: Boolean,
    ): List<CandidateApp> =
        decide(source.apps.toList(), if (checkFit) 2 else 1) { i ->
            val choice = Question.Choice("Choose the best destination folder for `apps[$i]`.", criteria)
            if (checkFit) {
                listOf(choice, Question.Noul("Does `apps[$i]` fit at least one of these folders? $criteria"))
            } else {
                listOf(choice)
            }
        }.map { (key, answers) ->
            val choice = answers.first() as Answer.ChoiceAnswer
            require(choice.choice in criteria) { "Decision provider returned an unknown folder." }
            val fit = (answers.getOrNull(1) as? Answer.NoulAnswer)?.probability
            val probability = choice.probabilities[choice.choice] ?: choice.confidence
            candidate(key, choice.choice, if (fit == null) probability else minOf(fit, probability))
        }

    private fun candidate(
        key: String,
        target: String,
        probability: Double? = null,
        selected: Boolean = true,
        overlapping: Boolean = false,
    ): CandidateApp =
        CandidateApp(
            key,
            profilesByKey[key]?.label ?: key,
            if (overlapping) null else library.categories.find { key in it.apps }?.name,
            target,
            probability,
            selected,
        )

    private suspend fun decide(
        keys: List<String>,
        questionsPerApp: Int,
        questions: (Int) -> List<Question>,
    ): List<Pair<String, List<Answer>>> {
        if (keys.isEmpty()) return emptyList()
        val provider = client.value
        val batchSize = minOf(provider.recommendedBatchSize, provider.maxQuestionsPerRequest / questionsPerApp).coerceAtLeast(1)
        val batches = keys.chunked(batchSize)
        val totalApps = keys.size
        val totalBatches = batches.size
        val lock = Any()
        val details = mutableMapOf<Int, String>()
        var doneApps = 0
        var doneBatches = 0

        fun emit() {
            onStatus?.invoke(
                RefineProgress(
                    step = "Matching ${appCount(totalApps)}",
                    done = doneApps,
                    total = totalApps,
                    doneBatches = doneBatches,
                    totalBatches = totalBatches,
                    detail = details.values.lastOrNull(),
                ),
            )
        }

        emit()
        return coroutineScope {
            batches
                .mapIndexed { batchIndex, batch ->
                    async(Dispatchers.IO) {
                        permits.withPermit {
                            val state = JSONObject().put("apps", JSONArray(batch.map(::profileJson)))
                            val items = batch.indices.flatMap { i -> questions(i).mapIndexed { j, question -> "q_${i}_$j" to question } }
                            val answers =
                                items
                                    .chunked(provider.maxQuestionsPerRequest)
                                    .flatMap { request ->
                                        provider
                                            .decide(state, request.toMap()) { detail ->
                                                synchronized(lock) {
                                                    details[batchIndex] = detail
                                                    emit()
                                                }
                                            }.answers
                                            .entries
                                    }.associate { it.toPair() }
                            synchronized(lock) {
                                details.remove(batchIndex)
                                doneApps += batch.size
                                doneBatches++
                                emit()
                            }
                            batch.mapIndexed { i, key -> key to List(questionsPerApp) { j -> answers.getValue("q_${i}_$j") } }
                        }
                    }
                }.awaitAll()
                .flatten()
        }
    }

    private fun profileJson(key: String): JSONObject =
        profilesByKey[key]?.toPromptJson() ?: JSONObject().put("key", key).put("packageName", key.substringBefore('/'))
}

private val relevanceRubric = listOf("Unrelated", "Tangential", "Strong match", "Core match")

private fun appCount(count: Int) = if (count == 1) "1 app" else "$count apps"

private fun String.sameName(other: String): Boolean = equals(other, ignoreCase = true)

private fun Library.automatic(name: String): Category? = categories.find { it.name.sameName(name) }

private fun Library.userCategory(name: String): UserCategory? = userCategories.find { it.name.sameName(name) }

private fun Library.requireAutomatic(name: String): Category = requireNotNull(automatic(name)) { "No automatic folder named '$name'." }

private fun uniqueCategoryName(
    name: String,
    used: List<String>,
): String =
    generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name ($it)" }.first { candidate -> used.none { it.sameName(candidate) } }

private fun Library.replaceAutomatic(
    sources: Set<String>,
    replacements: List<Category>,
): Library {
    val index = categories.indexOfFirst { it.name in sources }
    if (index < 0) return this
    return copy(categories = categories.take(index) + replacements + categories.drop(index).filterNot { it.name in sources })
}
