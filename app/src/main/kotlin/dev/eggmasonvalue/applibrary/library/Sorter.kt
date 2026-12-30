package dev.eggmasonvalue.applibrary.library

import android.content.Context
import android.util.Log
import dev.eggmasonvalue.applibrary.apps.AppInspector
import dev.eggmasonvalue.applibrary.apps.AppProfile
import dev.eggmasonvalue.applibrary.apps.byLabel
import dev.eggmasonvalue.applibrary.apps.installedApps
import dev.eggmasonvalue.applibrary.decision.Answer
import dev.eggmasonvalue.applibrary.decision.DecisionClient
import dev.eggmasonvalue.applibrary.decision.DecisionException
import dev.eggmasonvalue.applibrary.decision.DecisionResult
import dev.eggmasonvalue.applibrary.decision.GEMINI_DECISION_MODEL
import dev.eggmasonvalue.applibrary.decision.Question
import dev.eggmasonvalue.applibrary.settings.Settings
import dev.eggmasonvalue.applibrary.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "AppLibrary"
private const val CLEAR_NO = 0.30
private const val CLEAR_YES = 0.70

/** Process-wide sort coordinator. Entry points are called on the main thread. */
class Sorter(
    private val context: Context,
    private val store: LibraryStore,
    private val settingsStore: SettingsStore,
    private val ontologyStore: OntologyStore,
    private val traceStore: SortTraceStore,
    private val inspector: AppInspector,
    private val clientFactory: (Settings) -> DecisionClient = DecisionClient.Companion::forSettings,
) {
    sealed interface State {
        data object Idle : State

        data class Running(
            val full: Boolean,
            val step: String,
            val done: Int,
            val total: Int,
            val detail: String? = null,
        ) : State

        data class Failed(
            val message: String,
            val needsSettings: Boolean = false,
        ) : State
    }

    private val mutable = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = mutable.asStateFlow()
    private val scope = MainScope()
    private var pendingSettings: Settings? = null
    private var active: Job? = null

    fun sortAll() {
        if (state.value is State.Running) return
        val settings = settingsStore.state.value
        if (!settings.isConfigured()) {
            mutable.value = State.Failed("Add your Gemini API key in Settings first.", needsSettings = true)
            return
        }
        pendingSettings = settings
        mutable.value = State.Running(true, "Starting sort", 0, 0)
        if (!SortService.startFullSort(context)) launchFullSortFallback()
    }

    internal fun launchFullSortFallback() {
        scope.launch { executeFullSort() }
    }

    internal suspend fun executeFullSort() {
        val settings = pendingSettings ?: return
        pendingSettings = null
        runManaged(full = true) { progress ->
            val started = System.nanoTime()
            val ontology = ontologyStore.state.value
            val apps = context.installedApps().sortedWith(byLabel)
            progress("Inspecting apps", 0, apps.size, null)
            val profiles = inspector.inspectAll(apps)
            val result =
                runFullSort(
                    profiles,
                    ontology,
                    clientFactory(settings),
                    onProgress = progress,
                    existingLibrary = { store.state.value },
                    fallbackModel = GEMINI_DECISION_MODEL,
                    started = started,
                )
            currentCoroutineContext().ensureActive()
            traceStore.save(result.trace)
            store.save(result.library)
        }
    }

    fun placeNew() {
        if (state.value is State.Running) return
        val stored = store.state.value ?: return
        val installed = context.installedApps()
        val library = stored.retain(installed.mapTo(HashSet()) { it.key })
        if (library != stored) store.save(library)
        val apps = installed.filter { it.key !in library.placed }.sortedWith(byLabel)
        val settings = settingsStore.state.value
        if (apps.isEmpty() || !settings.isConfigured()) return

        mutable.value = State.Running(false, "Inspecting new apps", 0, apps.size)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            runManaged(full = false) { progress ->
                val result =
                    runPlaceNew(
                        inspector.inspectAll(apps),
                        ontologyStore.state.value,
                        clientFactory(settings),
                        library,
                        progress,
                        onLowFit = { key, fit -> Log.i(TAG, "Low category fit for $key ($fit); using best match") },
                    )
                currentCoroutineContext().ensureActive()
                if (result != library) store.save(result)
            }
        }
    }

    fun dismissFailure() {
        if (state.value is State.Failed) mutable.value = State.Idle
    }

    fun cancel() {
        if (pendingSettings != null) {
            pendingSettings = null
            mutable.value = State.Idle
        }
        active?.cancel()
    }

    private suspend fun runManaged(
        full: Boolean,
        block: suspend (SortProgress) -> Unit,
    ) = coroutineScope {
        active = currentCoroutineContext().job
        var terminal: State = State.Idle
        try {
            withContext(Dispatchers.IO) {
                block { step, done, total, detail -> mutable.value = State.Running(full, step, done, total, detail) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Sort failed", e)
            terminal = State.Failed(e.message ?: "Could not sort apps.", (e as? DecisionException)?.httpCode in setOf(401, 403))
        } finally {
            active = null
            mutable.value = terminal
        }
    }
}

internal typealias SortProgress = (step: String, done: Int, total: Int, detail: String?) -> Unit

internal data class FullSortResult(
    val library: Library,
    val trace: SortTraceFile,
)

internal suspend fun runFullSort(
    profiles: List<AppProfile>,
    ontology: Ontology,
    client: DecisionClient,
    onProgress: SortProgress = { _, _, _, _ -> },
    existingLibrary: () -> Library? = { null },
    fallbackModel: String = "",
    started: Long = System.nanoTime(),
): FullSortResult {
    val domains = ontology.enabledDomains()
    require(domains.isNotEmpty()) { "Enable at least one domain in the ontology." }
    val domainDefinitions =
        domains.associate { domain ->
            val leaves = domain.enabledLeaves()
            val subcategories = if (leaves.size > 1) leaves.map { "${it.name}: ${it.what}" } else emptyList()
            domain.id to definition(domain.name, domain.what, domain.notFor, domain.examples, subcategories)
        }
    val stage1Requests =
        profiles.chunked(client.batchSize).map { batch ->
            companionBatch(batch, "domains", domainDefinitions, "domain", "fits", includeChoice = domains.size > 1)
        }
    val stage1 = runBatches(client, "Routing apps", stage1Requests, onProgress)
    val parentScores =
        stage1
            .flatMap { (batch, result) ->
                batch.apps.mapIndexed { i, app ->
                    val choice = if (batch.includeChoice) result.choice("a${i}_domain") else null
                    app.key to
                        Stage1Result(
                            choice?.probabilities ?: mapOf(domains.single().id to 1.0),
                            choice?.confidence ?: 1.0,
                            result.noul("a${i}_fits"),
                        )
                }
            }.toMap()

    val selected =
        profiles
            .flatMap { app -> selectedDomains(parentScores.getValue(app.key), domainDefinitions.keys).map { it to app } }
            .groupBy({ it.first }, { it.second })
    val stage2Requests =
        domains.flatMap { domain ->
            val leaves = domain.enabledLeaves()
            if (leaves.size < 2) return@flatMap emptyList()
            val definitions = leaves.associate { it.id to definition(it.name, it.what, it.notFor, it.examples) }
            selected[domain.id].orEmpty().chunked(client.batchSize).map { batch ->
                companionBatch(batch, "leaves", definitions, "leaf", "leaf_fits", domain = domain)
            }
        }
    val stage2 = runBatches(client, "Choosing subcategories", stage2Requests, onProgress)
    val leafScores = mutableMapOf<String, MutableMap<String, Stage2Result>>()
    for ((batch, result) in stage2) {
        batch.apps.forEachIndexed { i, app ->
            val choice = result.choice("a${i}_leaf")
            leafScores.getOrPut(app.key) { mutableMapOf() }[checkNotNull(batch.domainId)] =
                Stage2Result(choice.probabilities, choice.confidence, result.noul("a${i}_leaf_fits"))
        }
    }

    onProgress("Building folders", 0, 1, null)
    val output =
        Synthesizer.synthesize(
            ontology,
            profiles.map { AppScores(it, parentScores.getValue(it.key), leafScores[it.key].orEmpty()) },
        )
    val now = System.currentTimeMillis()
    val results = (stage1 + stage2).map { it.second }
    val preserved = existingLibrary()?.retain(profiles.mapTo(HashSet()) { it.key })?.userCategories.orEmpty()
    return FullSortResult(
        Library(output.categories, now, preserved),
        SortTraceFile(
            now,
            results.lastOrNull()?.model ?: fallbackModel,
            results.sumOf { it.inputTokens },
            elapsedMs(started),
            output.traces,
        ),
    )
}

private fun selectedDomains(
    result: Stage1Result,
    domainIds: Set<String>,
): List<String> {
    if (result.fits < CLEAR_NO) return emptyList()
    val ranked = domainIds.sortedByDescending { result.probabilities[it] ?: 0.0 }
    val uncertain = result.fits < CLEAR_YES
    return buildList {
        add(ranked.first())
        ranked.getOrNull(1)?.let {
            if (uncertain || result.confidence < 0.75 || (result.probabilities[it] ?: 0.0) >= 0.20) add(it)
        }
        ranked.getOrNull(2)?.let {
            if ((uncertain || result.confidence < 0.60) && (result.probabilities[it] ?: 0.0) >= 0.12) add(it)
        }
    }
}

internal suspend fun runPlaceNew(
    profiles: List<AppProfile>,
    ontology: Ontology,
    client: DecisionClient,
    library: Library,
    onProgress: SortProgress = { _, _, _, _ -> },
    onLowFit: (String, Double) -> Unit = { _, _ -> },
): Library {
    if (profiles.isEmpty()) return library
    val categories = library.categories.ifEmpty { listOf(Category("Other", emptySet())) }
    val placements =
        if (categories.size == 1) {
            profiles.associate { it.key to categories.single().name }
        } else {
            val definitions = categories.associate { it.name to ontology.categoryDefinition(it.name) }
            val batches =
                profiles.chunked(client.batchSize).map { batch ->
                    companionBatch(batch, "categories", definitions, "category", "fits")
                }
            runBatches(client, "Placing new apps", batches, onProgress)
                .flatMap { (batch, result) ->
                    batch.apps.mapIndexed { i, app ->
                        val fit = result.noul("a${i}_fits")
                        if (fit < CLEAR_YES) onLowFit(app.key, fit)
                        val name = result.choice("a${i}_category").choice
                        if (name !in definitions) throw DecisionException("Decision returned an unknown category")
                        app.key to name
                    }
                }.toMap()
        }

    val queried = library.userCategories.withIndex().filter { !it.value.query.isNullOrBlank() }
    val requests =
        if (queried.isEmpty()) {
            emptyList()
        } else {
            profiles.chunked(client.batchSize).flatMap { batch ->
                val questions =
                    batch.flatMapIndexed { i, _ ->
                        queried.map { (index, folder) ->
                            "a${i}_user_$index" to
                                Question.Noul("Does `apps[$i]` match the user folder '${folder.name}' described as: ${folder.query}?")
                        }
                    }
                questions.chunked(client.maxQuestionsPerRequest).map { chunk ->
                    DecisionBatch(batch, questions = chunk.toMap())
                }
            }
        }
    val matches = mutableMapOf<Int, MutableSet<String>>()
    for ((batch, result) in runBatches(client, "Matching your folders", requests, onProgress)) {
        batch.apps.forEachIndexed { i, app ->
            queried.forEach { (index, _) ->
                val id = "a${i}_user_$index"
                if (id in batch.questions && result.noul(id) >= CLEAR_YES) matches.getOrPut(index) { mutableSetOf() }.add(app.key)
            }
        }
    }
    return library
        .copy(
            categories = categories,
            userCategories = library.userCategories.mapIndexed { i, folder -> folder.copy(apps = folder.apps + matches[i].orEmpty()) },
        ).plus(placements)
}

private val DecisionClient.batchSize: Int
    get() =
        minOf(recommendedBatchSize, maxQuestionsPerRequest / 2).also {
            require(it > 0) { "Decision client must support two questions per app" }
        }

private fun definition(
    name: String,
    what: String,
    notFor: String,
    examples: List<String>,
    subcategories: List<String> = emptyList(),
): JSONObject =
    JSONObject()
        .put("name", name)
        .put("what", what)
        .put("not_for", notFor)
        .put("examples", JSONArray(examples))
        .apply { if (subcategories.isNotEmpty()) put("subcategories", JSONArray(subcategories)) }

private fun Ontology.categoryDefinition(name: String): JSONObject {
    for (domain in domains) {
        if (domain.name.equals(name, ignoreCase = true)) return definition(name, domain.what, domain.notFor, domain.examples)
        val leaf = domain.leaves.find { it.name.equals(name, ignoreCase = true) }
        if (leaf != null) return definition(name, leaf.what, leaf.notFor, leaf.examples)
    }
    return definition(name, name, "", emptyList())
}

private class DecisionBatch(
    val apps: List<AppProfile>,
    val questions: Map<String, Question>,
    val includeChoice: Boolean = false,
    val domainId: String? = null,
    val sharedState: JSONObject = JSONObject(),
) {
    fun state(): JSONObject = sharedState.put("apps", JSONArray(apps.map(AppProfile::toPromptJson)))
}

private fun companionBatch(
    apps: List<AppProfile>,
    optionsKey: String,
    definitions: Map<String, JSONObject>,
    choiceSuffix: String,
    fitSuffix: String,
    includeChoice: Boolean = true,
    domain: DomainSpec? = null,
): DecisionBatch {
    val state = JSONObject().put(optionsKey, JSONObject(definitions))
    if (domain != null) {
        state.put("domain", JSONObject().put("id", domain.id).put("name", domain.name).put("what", domain.what))
    }
    val criteria = definitions.mapValues { (_, entry) -> entry.getString("name") }
    val scopeNote = if (optionsKey == "domains") " (including its `subcategories`)" else ""
    val itemNoun =
        when (choiceSuffix) {
            "leaf" -> "subcategory"
            else -> choiceSuffix
        }
    val questions =
        buildMap {
            for (i in apps.indices) {
                val app = "`apps[$i]`"
                if (includeChoice) {
                    put(
                        "a${i}_$choiceSuffix",
                        Question.Choice("Which $itemNoun defined in `$optionsKey`$scopeNote best fits $app?", criteria),
                    )
                }
                put(
                    "a${i}_$fitSuffix",
                    Question.Noul(
                        "Does $app fit any $itemNoun defined in `$optionsKey`$scopeNote?",
                        "The app's primary purpose matches an option defined in `$optionsKey`.",
                        "None of the options in `$optionsKey` covers what this app does.",
                    ),
                )
            }
        }
    return DecisionBatch(apps, questions, includeChoice, domain?.id, state)
}

private suspend fun runBatches(
    client: DecisionClient,
    step: String,
    batches: List<DecisionBatch>,
    onProgress: SortProgress,
): List<Pair<DecisionBatch, DecisionResult>> =
    coroutineScope {
        if (batches.isEmpty()) return@coroutineScope emptyList()
        val limit = Semaphore(3)
        val lock = Any()
        val details = mutableMapOf<Int, String>()
        val total = batches.size
        var done = 0
        onProgress(step, done, total, null)
        batches
            .mapIndexed { i, batch ->
                async(Dispatchers.IO) {
                    limit.withPermit {
                        val result =
                            client.decide(batch.state(), batch.questions) { detail ->
                                synchronized(lock) {
                                    details[i] = detail
                                    onProgress(step, done, total, detail)
                                }
                            }
                        synchronized(lock) {
                            details.remove(i)
                            onProgress(step, ++done, total, details.values.lastOrNull())
                        }
                        batch to result
                    }
                }
            }.awaitAll()
    }

private fun DecisionResult.choice(id: String): Answer.ChoiceAnswer =
    answers[id] as? Answer.ChoiceAnswer ?: throw DecisionException("Missing choice answer: $id")

private fun DecisionResult.noul(id: String): Double =
    (answers[id] as? Answer.NoulAnswer)?.probability ?: throw DecisionException("Missing fit answer: $id")

private fun elapsedMs(started: Long): Long = (System.nanoTime() - started) / 1_000_000
