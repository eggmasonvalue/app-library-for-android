package dev.eggmasonvalue.applibrary.library

import dev.eggmasonvalue.applibrary.apps.AppProfile
import dev.eggmasonvalue.applibrary.apps.OsFacts
import dev.eggmasonvalue.applibrary.decision.Answer
import dev.eggmasonvalue.applibrary.decision.DecisionClient
import dev.eggmasonvalue.applibrary.decision.DecisionResult
import dev.eggmasonvalue.applibrary.decision.Question
import dev.eggmasonvalue.applibrary.decision.validateQuestions
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue

class RefinerTest {
    @Test
    fun `parses all six operation schemas from fenced JSON`() {
        val raw =
            """
            ```json
            {"ops":[
                {"type":"MoveApps","appMentions":["Navi","Zeta"],"targetCategory":"Banking"},
                {"type":"RenameCategory","from":"Money","to":"Finance"},
                {"type":"MergeCategories","sources":["Music","Video"],"targetName":"Media"},
                {"type":"DeleteCategory","name":"News","redistribute":false},
                {"type":"SelectByCriteria","query":"UPI apps","targetCategory":"Payments"},
                {"type":"SplitCategory","sourceCategory":"Media","newBuckets":[
                    {"name":"Video","criteria":"watch"},{"name":"Music","criteria":"listen"}
                ]}
            ]}
            ```
            """.trimIndent()
        assertEquals(
            listOf(
                RefineOp.MoveApps(listOf("Navi", "Zeta"), "Banking"),
                RefineOp.RenameCategory("Money", "Finance"),
                RefineOp.MergeCategories(listOf("Music", "Video"), "Media"),
                RefineOp.DeleteCategory("News", redistribute = false),
                RefineOp.SelectByCriteria("UPI apps", "Payments"),
                RefineOp.SplitCategory("Media", listOf(BucketSpec("Video", "watch"), BucketSpec("Music", "listen"))),
            ),
            parseOpsJson(raw, RefineMode.REFINE, "unused"),
        )
    }

    @Test
    fun `rejects invalid fields and falls back to a short overlapping category`() {
        val raw = """{"ops":[{"type":"MoveApps","appMentions":[],"targetCategory":" "}]}"""
        val prompt = "Create a folder for Indian UPI apps!"
        assertEquals(emptyList<RefineOp>(), parseOpsJson(raw, RefineMode.REFINE, prompt))
        assertEquals(
            listOf(RefineOp.SelectByCriteria(prompt, "Indian UPI", exclusiveMove = false)),
            parseOpsJson(raw, RefineMode.CREATE_CATEGORY, prompt),
        )
        val selection = """{"ops":[{"type":"SelectByCriteria","query":"UPI","targetCategory":"UPI","createIfMissing":false}]}"""
        assertEquals(
            listOf(RefineOp.SelectByCriteria("UPI", "UPI", exclusiveMove = false)),
            parseOpsJson(selection, RefineMode.CREATE_CATEGORY, prompt),
        )
    }

    @Test
    fun `rename merge and fuzzy move execute without creating a client`() =
        runBlocking {
            val current =
                Library(
                    listOf(
                        Category("Other", setOf(navi.key, zeta.key, video.key)),
                        Category("Money", emptySet()),
                        Category("Banking", emptySet()),
                    ),
                    42,
                    listOf(UserCategory("Mine", setOf(navi.key), "my apps")),
                )
            val preview =
                execute(
                    current,
                    RefineOp.RenameCategory("mine", "Personal"),
                    RefineOp.RenameCategory("money", "Finance"),
                    RefineOp.MergeCategories(listOf("finance", "banking"), "Payments"),
                    RefineOp.MoveApps(listOf("NAVI", "zeta"), "payments"),
                )
            assertFalse(preview.usedCloud)
            assertEquals(listOf("Mine" to "Personal"), preview.renamedCategories)
            assertEquals(listOf("Payments"), preview.addedCategories)
            assertEquals(listOf("Money", "Banking"), preview.removedCategories)
            assertEquals(setOf(navi.key, zeta.key), preview.proposedLibrary["Payments"]?.apps)
            assertEquals(setOf(video.key), preview.proposedLibrary["Other"]?.apps)
            assertEquals(UserCategory("Personal", setOf(navi.key), "my apps"), preview.proposedLibrary.userCategories.single())
            assertTrue(preview.moves.all { it.score == null && it.selectedByDefault })
            val toggled = applyPreview(current, preview, mapOf("Payments" to setOf(zeta.key)))
            assertEquals(setOf(navi.key, video.key), toggled["Other"]?.apps)
        }

    @Test
    fun `exclusive selection previews confident and both types of borderline app`() =
        runBlocking {
            val preview = execute(base, RefineOp.SelectByCriteria("UPI", "Payments"), client = selectionClient())
            assertTrue(preview.usedCloud)
            assertEquals(setOf(navi.key), preview.proposedLibrary["Payments"]?.apps)
            assertEquals(
                mapOf(navi.key to true, zeta.key to false, video.key to false),
                preview.moves.associate {
                    it.appKey to
                        it.selectedByDefault
                },
            )
            assertEquals(0.7, preview.moves.first { it.appKey == navi.key }.score)
            assertEquals(preview.proposedLibrary, applyPreview(base, preview))
            assertEquals(preview.proposedLibrary, applyPreview(base, preview, emptyMap()))
            val toggled = applyPreview(base, preview, mapOf("Payments" to setOf(zeta.key, video.key)))
            assertEquals(setOf(zeta.key, video.key), toggled["Payments"]?.apps)
            assertEquals(setOf(navi.key, music.key), toggled["Misc"]?.apps)
        }

    @Test
    fun `overlapping selection refreshes the saved query without moving automatic apps`() =
        runBlocking {
            val current = base.copy(userCategories = listOf(UserCategory("Favorites", setOf(music.key), "old")))
            val preview =
                execute(
                    current,
                    RefineOp.SelectByCriteria("UPI", "favorites", createIfMissing = false, exclusiveMove = false),
                    mode = RefineMode.CREATE_CATEGORY,
                    client = selectionClient(),
                )
            assertEquals("Favorites" to "UPI", preview.createdUserCategoryQuery)
            assertEquals(UserCategory("Favorites", setOf(navi.key), "UPI"), preview.proposedLibrary.userCategories.single())
            assertEquals(current.categories, preview.proposedLibrary.categories)
            assertTrue(preview.moves.all { it.fromCategory == null })
            assertFalse(preview.moves.first { it.appKey == zeta.key }.selectedByDefault)
            val toggled = applyPreview(current, preview, mapOf("Favorites" to setOf(zeta.key)))
            assertEquals(UserCategory("Favorites", setOf(zeta.key), "UPI"), toggled.userCategories.single())
            assertEquals(current.categories, toggled.categories)
        }

    @Test
    fun `toggle replay follows a subsequent rename`() =
        runBlocking {
            val preview =
                execute(
                    base,
                    RefineOp.SelectByCriteria("UPI", "Payments"),
                    RefineOp.RenameCategory("Payments", "UPI"),
                    client = selectionClient(),
                )
            val toggled = applyPreview(base, preview, mapOf("Payments" to setOf(zeta.key)))
            assertEquals(listOf("UPI"), preview.addedCategories)
            assertEquals(setOf(zeta.key), toggled["UPI"]?.apps)
            assertTrue(navi.key in toggled["Misc"]!!.apps)
        }

    @Test
    fun `split only sends source apps and keeps unchecked apps in their source`() =
        runBlocking {
            val client =
                FakeClient { key, question ->
                    when (question) {
                        is Question.Choice -> {
                            assertEquals(mapOf("Video" to "Watch", "Audio" to "Listen", "Books" to "Read"), question.criteria)
                            choice(if (key == video.key) "Video" else "Audio")
                        }

                        is Question.Noul -> {
                            Answer.NoulAnswer(0.8, 0.8)
                        }

                        else -> {
                            error("Unexpected question: $question")
                        }
                    }
                }
            val current = Library(listOf(Category("Media", setOf(video.key, music.key)), Category("Banking", setOf(navi.key))), 42)
            val preview =
                execute(
                    current,
                    RefineOp.SplitCategory(
                        "media",
                        listOf(BucketSpec("Video", "Watch"), BucketSpec("Audio", "Listen"), BucketSpec("Books", "Read")),
                    ),
                    client = client,
                )
            assertEquals(setOf(video.key, music.key), client.seen.toSet())
            assertEquals(listOf("Video", "Audio", "Banking"), preview.proposedLibrary.categories.map { it.name })
            assertTrue(preview.moves.all { it.score == 0.8 })
            val toggled = applyPreview(current, preview, mapOf("Video" to emptySet()))
            assertEquals(setOf(video.key), toggled["Media"]?.apps)
            assertEquals(null, toggled["Video"])
        }

    @Test
    fun `delete redistributes every source app using ontology criteria`() =
        runBlocking {
            val ontology =
                Ontology(domains = listOf(DomainSpec("banking", "Banking", "Bank accounts", "Games", emptyList(), leaves = emptyList())))
            val current =
                Library(
                    listOf(
                        Category("Old", setOf(navi.key, video.key)),
                        Category("Banking", setOf(zeta.key)),
                        Category("Media", setOf(music.key)),
                    ),
                    42,
                )
            val client =
                FakeClient { key, question ->
                    val criteria = (question as Question.Choice).criteria
                    assertEquals(ontology.descriptionForCategoryName("Banking"), criteria["Banking"])
                    assertEquals(setOf("Banking", "Media"), criteria.keys)
                    choice(if (key == navi.key) "Banking" else "Media")
                }
            val preview = execute(current, RefineOp.DeleteCategory("old"), client = client, ontology = ontology)
            assertEquals(setOf(navi.key, video.key), client.seen.toSet())
            assertEquals(listOf("Old"), preview.removedCategories)
            assertEquals(setOf(navi.key, zeta.key), preview.proposedLibrary["Banking"]?.apps)
            assertEquals(setOf(video.key, music.key), preview.proposedLibrary["Media"]?.apps)
            assertEquals(current.placed, preview.proposedLibrary.placed)
        }

    @Test
    fun `unchecking a split bucket does not lose apps from a later redistribution`() =
        runBlocking {
            val current = Library(listOf(Category("Media", setOf(video.key)), Category("Old", setOf(navi.key))), 42)
            val client =
                FakeClient { _, question ->
                    when (question) {
                        is Question.Choice -> choice("Video")
                        is Question.Noul -> Answer.NoulAnswer(0.9, 0.9)
                        else -> error("Unexpected question: $question")
                    }
                }
            val preview =
                execute(
                    current,
                    RefineOp.SplitCategory("Media", listOf(BucketSpec("Video", "Watch"), BucketSpec("Audio", "Listen"))),
                    RefineOp.DeleteCategory("Old"),
                    client = client,
                )
            assertEquals(current.placed, preview.proposedLibrary["Video"]?.apps)
            val toggled = applyPreview(current, preview, mapOf("Video" to setOf(navi.key)))
            assertEquals(current, toggled)
        }

    @Test
    fun `cross-kind names are disambiguated for creation and rejected for rename`() =
        runBlocking {
            val current = base.copy(userCategories = listOf(UserCategory("Personal", setOf(zeta.key))))
            val preview =
                execute(
                    current,
                    RefineOp.MoveApps(listOf("Navi"), "personal", createIfMissing = true),
                    RefineOp.SelectByCriteria("UPI", "Misc", exclusiveMove = false),
                    client = selectionClient(),
                )
            assertEquals(listOf("personal (2)", "Misc (2)"), preview.addedCategories)
            assertEquals(setOf(navi.key), preview.proposedLibrary["personal (2)"]?.apps)
            assertEquals(setOf(zeta.key), preview.proposedLibrary["Personal"]?.apps)
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { execute(current, RefineOp.RenameCategory("Misc", "personal")) }
            }
            val removed = execute(current, RefineOp.DeleteCategory("personal"), RefineOp.DeleteCategory("misc", redistribute = false))
            assertFalse(removed.usedCloud)
            assertTrue(removed.proposedLibrary.allCategories.isEmpty())
        }

    @Test
    fun `unresolved app mention uses Noul and a local match does not`() =
        runBlocking {
            val client =
                FakeClient { key, question ->
                    assertTrue(question is Question.Noul)
                    assertTrue(question.instructions.contains("the video player"))
                    Answer.NoulAnswer(if (key == video.key) 0.91 else 0.1, 0.9)
                }
            val preview = execute(base, RefineOp.MoveApps(listOf("Navi", "the video player"), "New", true), client = client)
            assertEquals(setOf(navi.key, video.key), preview.proposedLibrary["New"]?.apps)
            assertEquals(listOf(null, 0.91), preview.moves.map { it.score })
        }

    private suspend fun execute(
        library: Library,
        vararg ops: RefineOp,
        mode: RefineMode = RefineMode.REFINE,
        client: DecisionClient? = null,
        ontology: Ontology = Ontology(domains = emptyList()),
    ): RefinePreview =
        executeOps("Test prompt", mode, ops.toList(), library, profiles, ontology, {
            client
                ?: error("Unexpected client creation")
        })

    private fun selectionClient(): FakeClient =
        FakeClient { key, question ->
            val (score, probability) =
                when (key) {
                    navi.key -> 1.6 to 0.70
                    zeta.key -> 2.5 to 0.40
                    video.key -> 1.1 to 0.85
                    else -> 2.5 to 0.39
                }
            when (question) {
                is Question.Score -> {
                    assertEquals(4, question.criteria.size)
                    Answer.ScoreAnswer(score, emptyList(), 0.9)
                }

                is Question.Noul -> {
                    Answer.NoulAnswer(probability, 0.9)
                }

                else -> {
                    error("Unexpected question: $question")
                }
            }
        }

    private class FakeClient(
        private val answer: (String, Question) -> Answer,
    ) : DecisionClient {
        override val maxQuestionsPerRequest = 2
        override val maxOptionsPerChoice = 8
        val seen = ConcurrentLinkedQueue<String>()

        override suspend fun decide(
            state: JSONObject,
            questions: Map<String, Question>,
            onStatus: ((String) -> Unit)?,
        ): DecisionResult {
            validateQuestions(questions)
            val apps = state.getJSONArray("apps")
            val answers =
                questions.mapValues { (_, question) ->
                    val index = Regex("apps\\[(\\d+)]").find(question.instructions)!!.groupValues[1].toInt()
                    val appJson = apps.getJSONObject(index)
                    val key = appJson.optString("key").ifEmpty { "${appJson.getString("packageName")}/.Main" }
                    seen += key
                    answer(key, question)
                }
            return DecisionResult(answers, 0, "fake", 0)
        }
    }

    private companion object {
        val navi = profile("com.naviapp", "Loans", appLabel = "Navi Finance")
        val zeta = profile("in.zeta.android", "Wallet")
        val video = profile("test.video", "Video")
        val music = profile("test.music", "Music")
        val profiles = listOf(navi, zeta, video, music)
        val base = Library(listOf(Category("Misc", profiles.map { it.key }.toSet())), 42)

        fun choice(name: String): Answer.ChoiceAnswer = Answer.ChoiceAnswer(name, mapOf(name to 0.9), 0.9)

        fun profile(
            packageName: String,
            label: String,
            appLabel: String? = null,
        ): AppProfile =
            AppProfile(
                key = "$packageName/.Main",
                packageName = packageName,
                label = label,
                appLabel = appLabel,
                androidCategory = null,
                domains = emptyList(),
                intentCapabilities = emptyList(),
                semanticPermissions = emptyList(),
                staticShortcuts = emptyList(),
                componentHints = emptyList(),
                installSource = "test",
                isWebApk = false,
                isMultiLauncher = false,
                osFacts = OsFacts(),
            )
    }
}
