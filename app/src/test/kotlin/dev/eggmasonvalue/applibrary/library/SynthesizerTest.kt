package dev.eggmasonvalue.applibrary.library

import dev.eggmasonvalue.applibrary.apps.AppProfile
import dev.eggmasonvalue.applibrary.apps.OsFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SynthesizerTest {
    private val cluster = domain("cluster", leaf("alpha"), leaf("beta"), leaf("gamma"))
    private val outside = domain("outside")

    @Test
    fun `two dense siblings split in ontology order while one dense sibling collapses`() {
        val ontology = Ontology(domains = listOf(cluster))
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
        val ontology = Ontology(domains = listOf(pinned, outside.copy(pinned = true)))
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
    fun `singleton sibling fallback prefers score over size but does not break up pairs`() {
        val ontology = Ontology(domains = listOf(cluster))
        val dense = batch("alpha", 8) + batch("beta", 6)
        val sparse = app("sparse", mapOf("cluster" to 1.0), mapOf("cluster" to stage2("gamma" to 0.79, "beta" to 0.2, "alpha" to 0.01)))
        assertEquals("beta", run(ontology, dense + sparse).folder("sparse"))
        val paired = sparse.copy(profile = sparse.profile.copy(key = "paired"))
        assertEquals(setOf("sparse", "paired"), run(ontology, dense + sparse + paired).categories.single { it.name == "gamma" }.apps)
    }

    @Test
    fun `split media keeps Games and Sports as separate three-app folders`() {
        val keys =
            mapOf(
                "video_tv" to keys("video", 6),
                "music_audio" to keys("music", 6),
                "news_reading" to keys("news", 13),
                "games" to listOf("Matiks", "Mekorama", "LIMBO"),
                "sports" to listOf("Formula E", "Sofascore", "FPL"),
            )
        val output = auditSort("media_news", keys, "news_reading" to 0.003)
        assertEquals(keys.getValue("games").toSet(), output.categories.single { it.name == "Games" }.apps)
        assertEquals(keys.getValue("sports").toSet(), output.categories.single { it.name == "Sports" }.apps)
        assertEquals(keys.getValue("news_reading").toSet(), output.categories.single { it.name == "News & Reading" }.apps)
    }

    @Test
    fun `split shopping does not absorb events into groceries`() {
        val events = listOf("District", "Urban Company")
        val groceries = keys("groceries", 10)
        val output =
            auditSort(
                "shopping_food",
                mapOf("food_groceries" to groceries, "shopping" to keys("shopping", 4), "events_services" to events),
                "food_groceries" to 0.002,
            )
        assertEquals(events.toSet(), output.categories.single { it.name == "Events & Services" }.apps)
        assertEquals(groceries.toSet(), output.categories.single { it.name == "Food & Groceries" }.apps)
    }

    @Test
    fun `split security does not absorb VPNs into authentication`() {
        val vpns = listOf("Proton VPN", "NetGuard")
        val passwords = keys("passwords", 7)
        val output =
            auditSort(
                "security_id",
                mapOf("passwords_auth" to passwords, "gov_id_safety" to keys("gov_id", 4), "vpn_privacy" to vpns),
                "passwords_auth" to 0.01,
            )
        assertEquals(vpns.toSet(), output.categories.single { it.name == "Privacy & VPN" }.apps)
        assertEquals(passwords.toSet(), output.categories.single { it.name == "Passwords & Auth" }.apps)
    }

    @Test
    fun `split parent combines tiny leaves in a shared remainder`() {
        val ontology = Ontology(domains = listOf(cluster.copy(leaves = cluster.leaves + leaf("delta"))))
        val dense = batch("alpha", 4) + batch("beta", 4)
        for (count in 1..2) {
            val tiny = batch("gamma", count) + batch("delta", 1)
            val output = run(ontology, dense + tiny)
            assertEquals(tiny.map { it.profile.key }.toSet(), output.categories.single { it.name == "cluster" }.apps)
        }
    }

    @Test
    fun `orphan can reach collapsed or split survivors and stays when no folder survives`() {
        val ontology = Ontology(domains = listOf(cluster, outside))
        val orphan = app("orphan", mapOf("outside" to 0.75, "cluster" to 0.25), mapOf("cluster" to stage2("beta" to 1.0)))
        assertEquals("cluster", run(ontology, batch("alpha", 3) + orphan).folder("orphan"))
        assertEquals("beta", run(ontology, batch("alpha", 4) + batch("beta", 4) + orphan).folder("orphan"))
        assertEquals("outside", run(ontology, listOf(orphan)).folder("orphan"))
        val low = orphan.copy(stage1 = Stage1Result(mapOf("outside" to 0.751, "cluster" to 0.249), 1.0, 1.0))
        assertEquals("outside", run(ontology, batch("alpha", 3) + low).folder("orphan"))
    }

    @Test
    fun `clear Stage 1 no stays in utility leaf or Other and Other sorts last`() {
        val utility = leaf("utilities_system", name = "Utilities & System")
        val device = domain("device", utility, leaf("browsers_search"))
        val no = app("unknown", mapOf("outside" to 1.0), fits = 0.29)
        val boundary = no.copy(profile = no.profile.copy(key = "edge"), stage1 = no.stage1.copy(fits = 0.30))
        val known = (0..2).map { app("outside$it", mapOf("outside" to 1.0)) }
        val withUtility = run(Ontology(domains = listOf(device, outside)), known + no + boundary)
        assertEquals("Utilities & System", withUtility.folder("unknown"))
        assertTrue(withUtility.traces.getValue("unknown").outOfOntology)
        assertTrue("Out of ontology (fits=0.29)" in withUtility.traces.getValue("unknown").guardrails)
        assertFalse(withUtility.traces.getValue("edge").outOfOntology)
        assertEquals("outside", withUtility.folder("edge"))
        val disabled = device.copy(leaves = listOf(utility.copy(enabled = false)))
        val withoutUtility = run(Ontology(domains = listOf(disabled, outside)), listOf(no) + known)
        assertEquals(listOf("outside", "Other"), withoutUtility.categories.map { it.name })
        val utilityDomain = domain("utilities_system").copy(name = "Utilities & System")
        assertEquals("Utilities & System", run(Ontology(domains = listOf(utilityDomain)), listOf(no)).folder("unknown"))
    }

    @Test
    fun `clear Stage 2 no creates a parent candidate but strong runner up can win`() {
        val runner = domain("outside", leaf("runner_leaf", pinned = true), leaf("other_leaf"))
        val ontology = Ontology(minFolderSize = 1, domains = listOf(cluster, runner))

        fun lowFit(
            id: String,
            p: Double,
            q: Double,
        ) = app(
            id,
            mapOf("cluster" to p, "outside" to q),
            mapOf(
                "cluster" to stage2("alpha" to 0.9, "beta" to 0.1, fits = 0.2),
                "outside" to stage2("runner_leaf" to 0.9, "other_leaf" to 0.1),
            ),
        )
        val output = run(ontology, batch("alpha", 4) + batch("beta", 4) + lowFit("general", 0.9, 0.1) + lowFit("runner", 0.55, 0.45))
        assertEquals(listOf("cluster", "alpha", "beta", "runner_leaf"), output.categories.map { it.name })
        assertEquals("cluster", output.folder("general"))
        assertEquals("runner_leaf", output.folder("runner"))
        val trace = output.traces.getValue("general")
        assertTrue(trace.guardrails.any { "Low leaf fit" in it })
        assertEquals(0.9 * 0.9 * 0.2, trace.topLeaves.first().score, 1e-9)
        assertEquals(0.2, trace.topLeaves.first().leafFits!!, 1e-9)
    }

    @Test
    fun `smooth leaf fit and one enabled leaf use their intended scoring`() {
        val solo = domain("solo", leaf("enabled", pinned = true), leaf("disabled").copy(enabled = false))
        val ontology = Ontology(minFolderSize = 1, domains = listOf(cluster, solo, outside))
        val app =
            app(
                "one",
                mapOf("cluster" to 0.5, "solo" to 0.4, "outside" to 0.1),
                mapOf("cluster" to stage2("alpha" to 1.0, fits = 0.30)),
            )
        val output = run(ontology, listOf(app))
        assertEquals("enabled", output.folder("one"))
        assertEquals(
            listOf("cluster", "solo", "outside"),
            output.traces
                .getValue("one")
                .topDomains
                .map { it.id },
        )
        assertEquals(
            0.4,
            output.traces
                .getValue("one")
                .topLeaves
                .first()
                .score,
            1e-9,
        )
        assertEquals(
            0.325,
            output.traces
                .getValue("one")
                .topLeaves
                .last()
                .score,
            1e-9,
        )
    }

    @Test
    fun `all multiplicative OS guardrails can change the winner and report the reason`() {
        val cases =
            listOf(
                Triple("games", OsFacts(isAndroidGame = true), 1.35),
                Triple("banking_payments", OsFacts(hasUpiIntent = true), 1.25),
                Triple("banking_payments", OsFacts(hasHostApduService = true), 1.25),
                Triple("vpn_privacy", OsFacts(hasVpnService = true), 1.25),
                Triple("music_audio", OsFacts(hasMediaBrowserService = true), 1.20),
                Triple("passwords_auth", OsFacts(hasAutofillOrCredentialService = true), 1.25),
                Triple("launchers_theming", OsFacts(isLauncherOrIconPack = true), 1.35),
                Triple("wearables_hardware", OsFacts(isWearOrWatchface = true), 1.30),
            )
        for ((id, facts, factor) in cases) {
            val trace = guardrail(id, "unrelated", facts, 0.46, 0.54)
            assertEquals(id, trace.finalCategory)
            assertEquals(0.46 * factor, trace.topLeaves.first().score, 1e-9)
            assertTrue(trace.guardrails.any { "boosted $id" in it })
        }
    }

    @Test
    fun `game floor requires an enabled leaf GAME category and no strong contradiction`() {
        val fact = OsFacts(isAndroidGame = true)
        val floor = guardrail("games", "unrelated", fact, 0.1, 0.5, androidCategory = "GAME")
        assertEquals("games", floor.finalCategory)
        assertEquals(0.60, floor.topLeaves.first().score, 1e-9)
        assertTrue(floor.guardrails.any { "raised games" in it })
        for (trace in listOf(
            guardrail("games", "unrelated", fact, 0.1, 0.9, androidCategory = "GAME"),
            guardrail("games", "unrelated", fact, 0.1, 0.5),
            guardrail("games", "unrelated", fact, 0.1, 0.5, androidCategory = "GAME", enabled = false),
        )) {
            assertEquals("unrelated", trace.finalCategory)
            assertTrue(trace.guardrails.isEmpty())
        }
    }

    @Test
    fun `exceptions protect Tailscale video and Shopping launchers without suppressing weaker signals`() {
        val tailscale = guardrail("vpn_privacy", "dev_networking", OsFacts(hasVpnService = true), 0.21, 0.79)
        val video = guardrail("music_audio", "video_tv", OsFacts(hasMediaBrowserService = true), 0.4, 0.6)
        val shopping = guardrail("banking_payments", "shopping", OsFacts(hasUpiIntent = true), 0.2, 0.8, multi = true)
        assertEquals(listOf("dev_networking", "video_tv", "shopping"), listOf(tailscale, video, shopping).map { it.finalCategory })
        assertTrue(listOf(tailscale, video, shopping).all { it.guardrails.isEmpty() })
        assertEquals(
            "banking_payments",
            guardrail("banking_payments", "shopping", OsFacts(hasUpiIntent = true), 0.46, 0.54, multi = true).finalCategory,
        )
        assertTrue(guardrail("passwords_auth", "unrelated", OsFacts(hasAutofillOrCredentialService = true), 0.1, 0.9).guardrails.isEmpty())
    }

    @Test
    fun `trace file round trips facts profile signals scores and final placements`() {
        val scored = batch("alpha", 1).single()
        val detailed =
            scored.copy(
                profile =
                    scored.profile.copy(
                        domains = listOf("example.com"),
                        intentCapabilities = listOf("VpnService"),
                        staticShortcuts = listOf("Connect"),
                        componentHints = listOf("NetworkActivity"),
                        osFacts = OsFacts(hasVpnService = true),
                        androidCategory = "PRODUCTIVITY",
                    ),
            )
        val output = run(Ontology(domains = listOf(cluster, outside)), listOf(detailed, app("o", mapOf("outside" to 1.0))))
        val trace = output.traces.getValue("alpha0")
        val file = SortTraceFile(123L, "test-model", 456, 789L, output.traces)
        assertEquals(file, SortTraceFile.fromJson(file.toJson()))
        assertEquals(trace, SortTrace.fromJson(trace.toJson()))
        assertEquals(detailed.profile.domains, trace.domains)
        assertEquals(detailed.profile.osFacts, trace.osFacts)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `duplicate input keys are rejected because one component can only be placed once`() {
        val app = batch("alpha", 1).single()
        Synthesizer.synthesize(Ontology(domains = listOf(cluster)), listOf(app, app))
    }

    @Test
    fun `empty and unevaluated inputs have well defined output`() {
        val ontology = Ontology(domains = listOf(cluster))
        assertTrue(run(ontology, emptyList()).categories.isEmpty())
        val output = run(ontology, listOf(app("unevaluated", mapOf("cluster" to 1.0))))
        assertEquals("Other", output.folder("unevaluated"))
        assertFalse(output.traces.getValue("unevaluated").outOfOntology)
    }

    private fun auditSort(
        domainId: String,
        appsByLeaf: Map<String, List<String>>,
        weakAlternative: Pair<String, Double>,
    ): SynthesisOutput {
        val ontology = DefaultOntology.create()
        val scores =
            appsByLeaf.flatMap { (leaf, keys) ->
                keys.map { key -> app(key, mapOf(domainId to 1.0), mapOf(domainId to stage2(weakAlternative, leaf to 0.93))) }
            }
        return run(ontology, scores)
    }

    private fun keys(
        prefix: String,
        count: Int,
    ): List<String> = List(count) { "$prefix$it" }

    private fun guardrail(
        target: String,
        rival: String,
        facts: OsFacts,
        p: Double,
        q: Double,
        androidCategory: String? = null,
        multi: Boolean = false,
        enabled: Boolean = true,
    ): SortTrace {
        val domains =
            listOf(domain("target", leaf(target, pinned = true).copy(enabled = enabled)), domain("rival", leaf(rival, pinned = true)))
        val app = app("candidate", mapOf("target" to p, "rival" to q))
        val profile = app.profile.copy(osFacts = facts, androidCategory = androidCategory, isMultiLauncher = multi)
        return run(Ontology(domains = domains), listOf(app.copy(profile = profile))).traces.getValue("candidate")
    }

    private fun run(
        ontology: Ontology,
        scores: List<AppScores>,
    ): SynthesisOutput {
        val output = Synthesizer.synthesize(ontology, scores)
        val expectedKeys = scores.map { it.profile.key }.toSet()
        assertEquals(scores.size, output.categories.sumOf { it.apps.size })
        assertEquals(expectedKeys, output.categories.flatMap { it.apps }.toSet())
        assertEquals(expectedKeys, output.traces.keys)
        output.categories.forEach { category -> category.apps.forEach { assertEquals(category.name, output.folder(it)) } }
        return output
    }

    private fun SynthesisOutput.folder(key: String): String = traces.getValue(key).finalCategory

    private fun batch(
        id: String,
        count: Int,
    ): List<AppScores> = List(count) { app("$id$it", mapOf("cluster" to 1.0), mapOf("cluster" to stage2(id to 1.0))) }

    private fun leaf(
        id: String,
        pinned: Boolean = false,
        name: String = id,
    ) = LeafSpec(id, name, "", "", emptyList(), pinned = pinned)

    private fun domain(
        id: String,
        vararg leaves: LeafSpec,
    ) = DomainSpec(id, id, "", "", emptyList(), leaves = leaves.toList())

    private fun stage2(
        vararg probabilities: Pair<String, Double>,
        fits: Double = 1.0,
    ) = Stage2Result(mapOf(*probabilities), 1.0, fits)

    private fun app(
        key: String,
        parents: Map<String, Double>,
        leaves: Map<String, Stage2Result> = emptyMap(),
        fits: Double = 1.0,
    ): AppScores =
        AppScores(
            AppProfile(
                key = key,
                packageName = "test.$key",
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
            ),
            Stage1Result(parents, 1.0, fits),
            leaves,
        )
}
