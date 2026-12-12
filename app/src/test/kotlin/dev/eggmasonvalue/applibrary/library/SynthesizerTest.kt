package dev.eggmasonvalue.applibrary.library

import dev.eggmasonvalue.applibrary.apps.AppProfile
import dev.eggmasonvalue.applibrary.apps.OsFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class SynthesizerTest {
    private val cluster = domain("cluster", leaf("alpha"), leaf("beta"), leaf("gamma"))
    private val outside = domain("outside")

    @Test
    fun `two dense siblings split in ontology order while one dense sibling collapses`() {
        val ontology = Ontology(minSplitSize = 4, minFolderSize = 3, domains = listOf(cluster))
        val alpha = batch("alpha", 4)
        val beta = batch("beta", 4)
        assertEquals(listOf("alpha", "beta"), run(ontology, beta + alpha).categories.map { it.name })
        val collapsed = run(ontology, alpha + beta.take(3))
        assertEquals(listOf("cluster"), collapsed.categories.map { it.name })
        assertTrue(
            collapsed.traces
                .getValue("alpha0")
                .guardrails
                .any { "Collapsed" in it },
        )
    }

    @Test
    fun `pinned leaves are preserved but do not count toward split and pinned parents survive`() {
        val pinned = cluster.copy(leaves = cluster.leaves.map { if (it.id == "beta") it.copy(pinned = true) else it })
        val ontology = Ontology(minSplitSize = 4, minFolderSize = 3, domains = listOf(pinned, outside.copy(pinned = true)))
        assertEquals(
            listOf("cluster", "beta", "outside"),
            run(
                ontology,
                batch("alpha", 4) + batch("beta", 1) + app("o", mapOf("outside" to 1.0)),
            ).categories.map { it.name },
        )
        assertEquals(listOf("cluster", "beta"), run(ontology, batch("alpha", 4) + batch("beta", 4)).categories.map { it.name })
    }

    @Test
    fun `split parent never spawns a duplicate parent folder alongside its leaves`() {
        val ontology =
            Ontology(minSplitSize = 4, minFolderSize = 3, domains = listOf(cluster.copy(leaves = cluster.leaves + leaf("delta"))))
        val dense = batch("alpha", 6) + batch("beta", 5)
        val pair = batch("gamma", 2)
        val single = app("single", mapOf("cluster" to 1.0), mapOf("cluster" to stage2("delta" to 0.75, "beta" to 0.24, "alpha" to 0.01)))
        val output = run(ontology, dense + pair + single)
        assertFalse("cluster" in output.categories.map { it.name })
        assertEquals(setOf("gamma0", "gamma1"), output.categories.single { it.name == "gamma" }.apps)
        assertEquals("beta", output.folder("single"))
    }

    @Test
    fun `stage 2 rejection lets a well-fitting runner-up domain win instead of sticking to the wrong parent`() {
        val social = domain("social", leaf("social_forums"), leaf("jobs_careers"))
        val shopping = domain("shopping_food", leaf("food_groceries"), leaf("shopping"))
        val ontology = Ontology(minSplitSize = 4, minFolderSize = 1, domains = listOf(social, shopping))
        val olx =
            app(
                "olx",
                mapOf("social" to 0.51, "shopping_food" to 0.41),
                mapOf(
                    "social" to stage2("social_forums" to 0.73, "jobs_careers" to 0.27, fits = 0.06),
                    "shopping_food" to stage2("shopping" to 0.99, "food_groceries" to 0.01, fits = 0.97),
                ),
                fits = 0.63,
            )
        val output = run(ontology, listOf(olx) + batchIn(shopping, "shopping", 4) + batchIn(shopping, "food_groceries", 4))
        assertEquals("shopping", output.folder("olx"))
        val topLeaf =
            output.traces
                .getValue("olx")
                .topLeaves
                .first()
        assertEquals("shopping", topLeaf.id)
        assertEquals(sqrt(0.41 * 0.99) * 0.97, topLeaf.score, 1e-9)
    }

    @Test
    fun `geometric mean keeps multi-leaf runner-ups competitive against single-leaf domains`() {
        val camera = domain("camera", leaf("camera_photos"))
        val device = domain("device_setup", leaf("wearables_hardware"), leaf("utilities_system"))
        val ontology = Ontology(minSplitSize = 4, minFolderSize = 1, domains = listOf(camera, device))
        val spectacles =
            app(
                "spectacles",
                mapOf("camera" to 0.55, "device_setup" to 0.25),
                mapOf("device_setup" to stage2("wearables_hardware" to 0.997, "utilities_system" to 0.003, fits = 0.964)),
                fits = 0.611,
            )
        val output =
            run(
                ontology,
                listOf(spectacles) + batchIn(device, "wearables_hardware", 4) + batchIn(device, "utilities_system", 4),
            )
        assertEquals("wearables_hardware", output.folder("spectacles"))
    }

    @Test
    fun `out of ontology apps always route to Other sorted last rather than Utilities`() {
        val utility = leaf("utilities_system", name = "Utilities & System")
        val device = domain("device", utility, leaf("browsers_search"))
        val no = app("unknown", mapOf("outside" to 1.0), fits = 0.29)
        val boundary = no.copy(profile = no.profile.copy(key = "edge"), stage1 = no.stage1.copy(fits = 0.30))
        val known = (0..2).map { app("outside$it", mapOf("outside" to 1.0)) }
        val output = run(Ontology(domains = listOf(device, outside)), known + no + boundary)
        assertEquals("Other", output.folder("unknown"))
        assertEquals(listOf("outside", "Other"), output.categories.map { it.name })
        assertTrue(output.traces.getValue("unknown").outOfOntology)
        assertTrue("Out of ontology (fits=0.29)" in output.traces.getValue("unknown").guardrails)
        assertFalse(output.traces.getValue("edge").outOfOntology)
        assertEquals("outside", output.folder("edge"))
    }

    @Test
    fun `all evaluated stage 2 rejections with weak stage 1 fit fall back to Other`() {
        val ontology = Ontology(minFolderSize = 1, domains = listOf(cluster))
        val weird =
            app(
                "weird",
                mapOf("cluster" to 0.35),
                mapOf("cluster" to stage2("alpha" to 0.5, "beta" to 0.5, fits = 0.10)),
                fits = 0.35,
            )
        val output = run(ontology, listOf(weird))
        assertEquals("Other", output.folder("weird"))
        assertTrue(output.traces.getValue("weird").outOfOntology)
    }

    @Test
    fun `orphan can reach collapsed or split survivors and stays when no folder survives`() {
        val ontology = Ontology(minSplitSize = 4, minFolderSize = 3, domains = listOf(cluster, outside))
        val orphan = app("orphan", mapOf("outside" to 0.75, "cluster" to 0.25), mapOf("cluster" to stage2("beta" to 1.0)))
        assertEquals("cluster", run(ontology, batch("alpha", 3) + orphan).folder("orphan"))
        assertEquals("beta", run(ontology, batch("alpha", 4) + batch("beta", 4) + orphan).folder("orphan"))
        assertEquals("outside", run(ontology, listOf(orphan)).folder("orphan"))
        val low =
            app(
                "low",
                mapOf("outside" to 0.94, "cluster" to 0.06),
                mapOf("cluster" to stage2("beta" to 1.0)),
            )
        assertEquals("outside", run(ontology, batch("alpha", 3) + low).folder("low"))
    }

    @Test
    fun `os facts are preserved in trace without overriding model scores`() {
        val security = domain("security_id", leaf("vpn_privacy"), leaf("passwords_auth"))
        val device = domain("device_setup", leaf("browsers_search"), leaf("utilities_system"))
        val ontology = Ontology(minSplitSize = 4, minFolderSize = 1, domains = listOf(security, device))
        val quetta =
            app(
                "quetta",
                mapOf("device_setup" to 0.65, "security_id" to 0.30),
                mapOf(
                    "device_setup" to stage2("browsers_search" to 0.95, "utilities_system" to 0.05, fits = 0.95),
                    "security_id" to stage2("vpn_privacy" to 0.90, "passwords_auth" to 0.10, fits = 0.20),
                ),
                osFacts = OsFacts(hasVpnService = true),
            )
        val output = run(ontology, listOf(quetta) + batchIn(device, "browsers_search", 4) + batchIn(device, "utilities_system", 4))
        assertEquals("browsers_search", output.folder("quetta"))
        assertTrue(
            output.traces
                .getValue("quetta")
                .osFacts.hasVpnService,
        )
        assertTrue(
            output.traces
                .getValue("quetta")
                .guardrails
                .isEmpty(),
        )
    }

    @Test
    fun `trace file round trips facts profile signals scores and final placements`() {
        val scored = batch("alpha", 1).single()
        val output = run(Ontology(domains = listOf(cluster)), listOf(scored))
        val file = SortTraceFile(1234L, "gemini-decision-1", 4567, 890L, output.traces)
        assertEquals(file, SortTraceFile.fromJson(file.toJson()))
    }

    private fun run(
        ontology: Ontology,
        scores: List<AppScores>,
    ): SynthesisOutput = Synthesizer.synthesize(ontology, scores)

    private fun SynthesisOutput.folder(key: String): String = traces.getValue(key).finalCategory

    private fun batch(
        leafId: String,
        count: Int,
    ): List<AppScores> = batchIn(cluster, leafId, count)

    private fun batchIn(
        domain: DomainSpec,
        leafId: String,
        count: Int,
    ): List<AppScores> =
        List(count) { i ->
            app("$leafId$i", mapOf(domain.id to 1.0), mapOf(domain.id to stage2(leafId to 1.0)))
        }

    private fun app(
        key: String,
        domains: Map<String, Double>,
        leaves: Map<String, Stage2Result> = emptyMap(),
        fits: Double = 0.95,
        osFacts: OsFacts = OsFacts(),
        androidCategory: String? = null,
    ): AppScores =
        AppScores(
            profile =
                AppProfile(
                    key = key,
                    packageName = "dev.test.$key",
                    label = key,
                    appLabel = null,
                    androidCategory = androidCategory,
                    domains = emptyList(),
                    intentCapabilities = emptyList(),
                    semanticPermissions = emptyList(),
                    staticShortcuts = emptyList(),
                    componentHints = emptyList(),
                    installSource = "play",
                    isWebApk = false,
                    isMultiLauncher = false,
                    osFacts = osFacts,
                ),
            stage1 = Stage1Result(domains, domains.values.maxOrNull() ?: 0.0, fits),
            stage2ByDomain = leaves,
        )

    private fun stage2(
        vararg entries: Pair<String, Double>,
        fits: Double = 0.95,
    ): Stage2Result {
        val probs = entries.toMap()
        return Stage2Result(probs, probs.values.maxOrNull() ?: 0.0, fits)
    }

    private fun domain(
        id: String,
        vararg leaves: LeafSpec,
    ): DomainSpec = DomainSpec(id, id, "Covers $id", "Excludes other", listOf(id), leaves = leaves.toList())

    private fun leaf(
        id: String,
        name: String = id,
        pinned: Boolean = false,
    ): LeafSpec = LeafSpec(id, name, "Covers $id", "Excludes other", listOf(id), pinned = pinned)
}
