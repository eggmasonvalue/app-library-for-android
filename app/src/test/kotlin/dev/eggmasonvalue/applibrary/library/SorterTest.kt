package dev.eggmasonvalue.applibrary.library

import dev.eggmasonvalue.applibrary.apps.AppProfile
import dev.eggmasonvalue.applibrary.apps.OsFacts
import dev.eggmasonvalue.applibrary.decision.Answer
import dev.eggmasonvalue.applibrary.decision.DecisionClient
import dev.eggmasonvalue.applibrary.decision.DecisionResult
import dev.eggmasonvalue.applibrary.decision.Question
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

class SorterTest {
    private val ontology = Ontology(minFolderSize = 1, domains = listOf(domain("alpha"), domain("beta"), domain("gamma")))

    @Test
    fun `routes confident uncertain and out of ontology apps then synthesizes a library and trace`() =
        runBlocking {
            val keys = listOf("confident", "uncertain", "outside", "low_confidence", "runner_up", "weak_third")
            val existing =
                Library(
                    listOf(Category("Stale automatic", setOf("removed"))),
                    0,
                    listOf(
                        UserCategory("Saved", setOf("confident", "removed"), "My saved apps"),
                        UserCategory("Manual", setOf("uncertain")),
                        UserCategory("Removed", setOf("removed")),
                        UserCategory("Empty saved", setOf("removed"), "A future match"),
                    ),
                )
            val progress = mutableListOf<String?>()
            val client = FakeDecisionClient(maxQuestionsPerRequest = 4, answer = ::fullSortAnswer)
            val result =
                runFullSort(
                    keys.map(::profile),
                    ontology,
                    client,
                    onProgress = { _, _, _, detail -> progress.add(detail) },
                    existingLibrary = { existing },
                )

            val parentCalls = client.calls.filter { it.state.has("domains") }
            assertEquals(3, parentCalls.size)
            assertTrue(parentCalls.all { it.apps.size == 2 && it.questions.size == 4 })
            val leafCalls = client.calls.filter { it.state.has("leaves") }
            val evaluated =
                leafCalls
                    .flatMap { call ->
                        call.apps.map {
                            it to call.state.getJSONObject("domain").getString("id")
                        }
                    }.groupBy({ it.first }, { it.second })
                    .mapValues { it.value.toSet() }
            assertEquals(
                mapOf(
                    "confident" to setOf("alpha"),
                    "uncertain" to setOf("alpha", "beta", "gamma"),
                    "low_confidence" to setOf("alpha", "beta"),
                    "runner_up" to setOf("alpha", "beta"),
                    "weak_third" to setOf("alpha", "beta"),
                ),
                evaluated,
            )
            for (call in parentCalls) {
                val domains = call.state.getJSONObject("domains")
                assertEquals(3, domains.length())
                for (domain in ontology.domains) {
                    val entry = domains.getJSONObject(domain.id)
                    assertDefinition(entry, domain.name, domain.what, domain.notFor, domain.examples)
                    assertEquals(
                        domain.enabledLeaves().map { "${it.name}: ${it.what}" },
                        entry.getJSONArray("subcategories").strings(),
                    )
                }
                assertCompanions(call, "domains", "domain", "fits", ontology.domains.associate { it.id to it.name })
            }
            for (call in leafCalls) {
                val context = call.state.getJSONObject("domain")
                val domain = ontology.domains.single { it.id == context.getString("id") }
                assertEquals(domain.name, context.getString("name"))
                assertEquals(domain.what, context.getString("what"))
                val leaves = call.state.getJSONObject("leaves")
                assertEquals(2, leaves.length())
                for (leaf in domain.enabledLeaves()) {
                    assertDefinition(leaves.getJSONObject(leaf.id), leaf.name, leaf.what, leaf.notFor, leaf.examples)
                }
                assertCompanions(call, "leaves", "leaf", "leaf_fits", domain.enabledLeaves().associate { it.id to it.name })
            }
            assertTrue("Waiting for rate limit (18s)…" in progress)
            assertEquals(keys.toSet(), result.library.placed)
            assertEquals(keys.size, result.library.categories.sumOf { it.apps.size })
            assertEquals(existing.retain(keys.toSet()).userCategories, result.library.userCategories)
            assertEquals(result.library.sortedAt, result.trace.sortedAt)
            assertEquals("fake-model", result.trace.model)
            assertEquals(client.calls.size * 23, result.trace.totalInputTokens)
            assertTrue(result.trace.durationMs >= 0)
            assertEquals(keys.toSet(), result.trace.entries.keys)
            assertEquals(
                "Other",
                result.trace.entries
                    .getValue("outside")
                    .finalCategory,
            )
            assertTrue(
                result.trace.entries
                    .getValue("outside")
                    .outOfOntology,
            )
            assertTrue(
                result.trace.entries
                    .getValue("uncertain")
                    .topLeaves
                    .isNotEmpty(),
            )
            result.trace.entries.forEach { (key, trace) -> assertTrue(key in result.library[trace.finalCategory]!!.apps) }
        }

    @Test
    fun `single enabled parent skips choice but still asks fit and can route to leaves`() =
        runBlocking {
            val client = FakeDecisionClient(answer = ::fullSortAnswer)
            val single = ontology.copy(domains = listOf(ontology.domains.first(), ontology.domains[1].copy(enabled = false)))
            val result = runFullSort(listOf(profile("confident")), single, client)
            assertEquals(
                setOf("a0_fits"),
                client.calls
                    .single { it.state.has("domains") }
                    .questions.keys,
            )
            assertEquals(
                setOf("a0_leaf", "a0_leaf_fits"),
                client.calls
                    .single { it.state.has("leaves") }
                    .questions.keys,
            )
            assertEquals(
                1.0,
                result.trace.entries
                    .getValue("confident")
                    .topDomains
                    .single()
                    .score,
                0.0,
            )
        }

    @Test
    fun `incremental placement uses best automatic category and adds only matching queried folders`() =
        runBlocking {
            val library =
                Library(
                    listOf(Category("Alpha", setOf("old")), Category("Custom", setOf("existing"))),
                    123,
                    listOf(
                        UserCategory("Yes", setOf("old"), "A query that matches"),
                        UserCategory("No", setOf("existing"), "A query that misses"),
                        UserCategory("Manual", setOf("existing")),
                        UserCategory("Blank", setOf("old"), " "),
                        UserCategory("Also yes", emptySet(), "Another match"),
                    ),
                )
            val client =
                FakeDecisionClient(maxQuestionsPerRequest = 4) { key, id, question ->
                    when {
                        id.endsWith("_category") -> {
                            val name = if (key == "new_one") "Alpha" else "Custom"
                            Answer.ChoiceAnswer(name, mapOf(name to 1.0), 1.0)
                        }

                        id.endsWith("_fits") -> {
                            Answer.NoulAnswer(0.2, 1.0)
                        }

                        "'Yes'" in question.instructions -> {
                            Answer.NoulAnswer(if (key == "new_one") 0.70 else 0.69, 1.0)
                        }

                        "'No'" in question.instructions -> {
                            Answer.NoulAnswer(0.69, 1.0)
                        }

                        "'Also yes'" in question.instructions -> {
                            Answer.NoulAnswer(0.9, 1.0)
                        }

                        else -> {
                            error("Unexpected question: $question")
                        }
                    }
                }
            val lowFit = mutableListOf<String>()
            val result =
                runPlaceNew(listOf(profile("new_one"), profile("new_two")), ontology, client, library, onLowFit = {
                    key,
                    _,
                    ->
                    lowFit += key
                })
            assertEquals(listOf("new_one", "new_two"), lowFit)
            assertEquals(setOf("old", "new_one"), result["Alpha"]!!.apps)
            assertEquals(setOf("existing", "new_two"), result["Custom"]!!.apps)
            assertEquals(setOf("old", "new_one"), result["Yes"]!!.apps)
            assertEquals(setOf("existing"), result["No"]!!.apps)
            assertEquals(setOf("existing"), result["Manual"]!!.apps)
            assertEquals(setOf("old"), result["Blank"]!!.apps)
            assertEquals(setOf("new_one", "new_two"), result["Also yes"]!!.apps)
            assertEquals(library.sortedAt, result.sortedAt)
            val call = client.calls.single { it.state.has("categories") }
            val categories = call.state.getJSONObject("categories")
            val alpha = ontology.domains.first()
            assertDefinition(categories.getJSONObject("Alpha"), alpha.name, alpha.what, alpha.notFor, alpha.examples)
            assertDefinition(categories.getJSONObject("Custom"), "Custom", "Custom", "", emptyList())
            assertCompanions(call, "categories", "category", "fits", mapOf("Alpha" to "Alpha", "Custom" to "Custom"))
            val queryCalls = client.calls.filterNot { it.state.has("categories") }
            assertEquals(listOf(2, 4), queryCalls.map { it.questions.size }.sorted())
        }

    @Test
    fun `single automatic category places directly without model calls`() =
        runBlocking {
            val library = Library(listOf(Category("Alpha", setOf("old"))), 123)
            val client = FakeDecisionClient { _, _, _ -> error("Unexpected decision call") }
            val result = runPlaceNew(listOf(profile("new")), ontology, client, library)
            assertEquals(setOf("old", "new"), result["Alpha"]!!.apps)
            assertTrue(client.calls.isEmpty())
        }

    private fun assertDefinition(
        definition: JSONObject,
        name: String,
        what: String,
        notFor: String,
        examples: List<String>,
    ) {
        assertEquals(name, definition.getString("name"))
        assertEquals(what, definition.getString("what"))
        assertEquals(notFor, definition.getString("not_for"))
        assertEquals(examples, definition.getJSONArray("examples").strings())
    }

    private fun assertCompanions(
        call: Call,
        key: String,
        choiceSuffix: String,
        fitSuffix: String,
        names: Map<String, String>,
    ) {
        for (i in call.apps.indices) {
            val choice = call.questions.getValue("a${i}_$choiceSuffix") as Question.Choice
            val fit = call.questions.getValue("a${i}_$fitSuffix") as Question.Noul
            assertTrue("`$key`" in choice.instructions)
            assertTrue("`$key`" in fit.instructions)
            assertTrue("`$key`" in checkNotNull(fit.trueCriteria))
            assertTrue("`$key`" in checkNotNull(fit.falseCriteria))
            assertEquals(names, choice.criteria)
        }
    }

    private fun fullSortAnswer(
        key: String,
        id: String,
        question: Question,
    ): Answer =
        when (question) {
            is Question.Choice -> {
                if (id.endsWith("_leaf")) {
                    val options = question.criteria.keys.toList()
                    Answer.ChoiceAnswer(options[0], mapOf(options[0] to 0.9, options[1] to 0.1), 0.95)
                } else {
                    val (alpha, beta, gamma) =
                        when (key) {
                            "uncertain" -> listOf(0.65, 0.20, 0.15)
                            "runner_up" -> listOf(0.65, 0.25, 0.10)
                            "weak_third" -> listOf(0.69, 0.20, 0.11)
                            else -> listOf(0.8, 0.15, 0.05)
                        }
                    Answer.ChoiceAnswer(
                        "alpha",
                        mapOf("alpha" to alpha, "beta" to beta, "gamma" to gamma),
                        if (key ==
                            "low_confidence"
                        ) {
                            0.74
                        } else {
                            0.95
                        },
                    )
                }
            }

            is Question.Noul -> {
                val fits =
                    when {
                        id.endsWith("_leaf_fits") -> 0.9
                        key == "outside" -> 0.29
                        key == "uncertain" -> 0.30
                        key == "weak_third" -> 0.69
                        else -> 0.90
                    }
                Answer.NoulAnswer(fits, 0.95)
            }

            is Question.Score -> {
                error("Unexpected score question")
            }
        }

    private fun domain(id: String): DomainSpec =
        DomainSpec(
            id,
            id.replaceFirstChar { it.uppercase() },
            "Covers $id apps",
            "Excludes alternatives",
            listOf("$id example"),
            leaves =
                listOf("first", "second", "disabled").map { suffix ->
                    LeafSpec(
                        "${id}_$suffix",
                        "$id $suffix",
                        "$suffix apps",
                        "Other apps",
                        listOf("$suffix example"),
                        enabled =
                            suffix != "disabled",
                    )
                },
        )

    private fun profile(key: String): AppProfile =
        AppProfile(
            key = key,
            packageName = "dev.test.$key",
            label = key,
            appLabel = null,
            androidCategory = null,
            domains = emptyList(),
            intentCapabilities = emptyList(),
            semanticPermissions = emptyList(),
            staticShortcuts = emptyList(),
            componentHints = emptyList(),
            installSource = "play",
            isWebApk = false,
            isMultiLauncher = false,
            osFacts = OsFacts(),
        )

    private data class Call(
        val state: JSONObject,
        val apps: List<String>,
        val questions: Map<String, Question>,
    )

    private class FakeDecisionClient(
        override val maxQuestionsPerRequest: Int = 64,
        private val answer: (String, String, Question) -> Answer,
    ) : DecisionClient {
        override val maxOptionsPerChoice = 255
        val calls: MutableList<Call> = Collections.synchronizedList(mutableListOf())

        override suspend fun decide(
            state: JSONObject,
            questions: Map<String, Question>,
            onStatus: ((String) -> Unit)?,
        ): DecisionResult {
            val apps = state.getJSONArray("apps").decode { it.optString("key").ifEmpty { it.getString("label") } }
            calls += Call(state, apps, questions)
            assertTrue(questions.size <= maxQuestionsPerRequest)
            onStatus?.invoke("Waiting for rate limit (18s)…")
            val answers =
                questions.mapValues { (id, question) ->
                    val index = id.substringBefore('_').removePrefix("a").toInt()
                    assertTrue("`apps[$index]`" in question.instructions)
                    answer(apps[index], id, question)
                }
            return DecisionResult(answers, inputTokens = 23, model = "fake-model", latencyMs = 1)
        }
    }
}
