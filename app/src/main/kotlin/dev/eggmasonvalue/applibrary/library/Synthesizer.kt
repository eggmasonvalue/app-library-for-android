package dev.eggmasonvalue.applibrary.library

import dev.eggmasonvalue.applibrary.apps.AppProfile
import java.util.Locale

data class Stage1Result(
    val probabilities: Map<String, Double>,
    val confidence: Double,
    val fits: Double,
)

data class Stage2Result(
    val probabilities: Map<String, Double>,
    val confidence: Double,
    val fits: Double,
)

data class AppScores(
    val profile: AppProfile,
    val stage1: Stage1Result,
    val stage2ByDomain: Map<String, Stage2Result>,
)

data class SynthesisOutput(
    val categories: List<Category>,
    val traces: Map<String, SortTrace>,
)

object Synthesizer {
    private const val CLEAR_NO = 0.30
    private const val ORPHAN_MIN_SCORE = 0.25
    private const val UTILITIES = "utilities_system"
    private const val OTHER = "Other"

    private data class Target(
        val domainId: String?,
        val leafId: String? = null,
    )

    private data class Candidate(
        val target: Target,
        val option: ScoredOption,
    )

    private data class Ranking(
        val app: AppScores,
        val topDomains: List<ScoredOption>,
        val candidates: List<Candidate>,
        val notes: MutableList<String>,
    ) {
        val outOfOntology: Boolean get() = app.stage1.fits < CLEAR_NO
        val winner: Target? get() = if (outOfOntology) null else candidates.firstOrNull()?.target

        fun trace(finalCategory: String): SortTrace {
            val profile = app.profile
            return SortTrace(
                appKey = profile.key,
                label = profile.label,
                packageName = profile.packageName,
                domains = profile.domains,
                intentCapabilities = profile.intentCapabilities,
                componentHints = profile.componentHints,
                staticShortcuts = profile.staticShortcuts,
                androidCategory = profile.androidCategory,
                osFacts = profile.osFacts,
                domainFits = app.stage1.fits,
                outOfOntology = outOfOntology,
                topDomains = topDomains,
                topLeaves =
                    candidates
                        .asSequence()
                        .filter { it.target.leafId != null }
                        .take(3)
                        .map { it.option }
                        .toList(),
                guardrails = notes.toList(),
                finalCategory = finalCategory,
            )
        }
    }

    private data class Folder(
        val name: String,
        val pinned: Boolean,
    )

    fun synthesize(
        ontology: Ontology,
        scores: List<AppScores>,
    ): SynthesisOutput {
        require(scores.map { it.profile.key }.toSet().size == scores.size) { "App keys must be unique" }
        val domains = ontology.enabledDomains()
        val rankings = scores.map { rank(it, domains) }
        val wins = rankings.mapNotNull { it.winner }.groupingBy { it }.eachCount()
        val folders = linkedMapOf<Target, Folder>()
        val destinations = mutableMapOf<Target, Target>()
        val splitParents = mutableSetOf<Target>()
        var utilities: Target? = null
        for (domain in domains) {
            val parent = Target(domain.id)
            val leaves = domain.enabledLeaves()
            val split = leaves.count { !it.pinned && wins.getOrDefault(Target(domain.id, it.id), 0) >= ontology.minSplitSize } >= 2
            if (split) splitParents += parent
            folders[parent] = Folder(domain.name, domain.pinned)
            destinations[parent] = parent
            if (domain.id == UTILITIES) utilities = parent
            for (leaf in leaves) {
                val target = Target(domain.id, leaf.id)
                folders[target] = Folder(leaf.name, leaf.pinned)
                val canStandAlone = split && wins.getOrDefault(target, 0) >= ontology.minFolderSize
                destinations[target] = if (leaf.pinned || canStandAlone) target else parent
                if (leaf.id == UTILITIES) utilities = target
            }
        }
        val fallback = utilities ?: Target(null).also { folders[it] = Folder(OTHER, pinned = true) }
        val initial =
            rankings.groupBy { ranking ->
                val winner = ranking.winner
                if (winner == null) {
                    if (!ranking.outOfOntology) ranking.notes += "No evaluated category; using fallback"
                    fallback
                } else {
                    destinations.getValue(winner)
                }
            }

        // Freeze survivors from initial counts so absorption cannot depend on app processing order.
        val survivors =
            folders.keys.filter { target ->
                val apps = initial[target].orEmpty()
                val folder = folders.getValue(target)
                apps.isNotEmpty() && (
                    folder.pinned || folder.name == OTHER || apps.any { it.winner == null } ||
                        apps.size >= ontology.minFolderSize
                )
            }
        val survivorSet = survivors.toSet()
        val placed = mutableMapOf<Target, MutableSet<String>>()
        val traces = linkedMapOf<String, SortTrace>()
        val unresolved = mutableMapOf<Target, MutableList<Ranking>>()

        fun place(
            ranking: Ranking,
            source: Target,
            target: Target,
        ) {
            val key = ranking.app.profile.key
            val category = folders.getValue(target).name
            val winner = ranking.winner
            if (winner != null && winner != source && winner != target && folders.getValue(winner).name != folders.getValue(source).name) {
                ranking.notes += "Collapsed ${folders.getValue(winner).name} into ${folders.getValue(source).name}"
            }
            if (source != target) ranking.notes += "Absorbed ${folders.getValue(source).name} into $category"
            placed.getOrPut(target) { linkedSetOf() }.add(key)
            traces[key] = ranking.trace(category)
        }

        for ((source, apps) in initial) {
            val parent = Target(source.domainId)
            for (ranking in apps) {
                val target =
                    source.takeIf { it in survivorSet }
                        ?: bestSurvivingTarget(ranking, destinations, survivorSet)
                        ?: parent.takeIf { it in survivorSet }
                if (target != null) {
                    place(ranking, source, target)
                } else {
                    unresolved.getOrPut(parent) { mutableListOf() }.add(ranking)
                }
            }
        }

        for ((parent, apps) in unresolved) {
            // Recover tiny leaf folders only when the parent remainder could not survive on its own.
            val byLeaf = apps.groupBy { if (parent in splitParents) checkNotNull(it.winner) else parent }
            for ((target, members) in byLeaf) {
                if (members.size >= 2) members.forEach { place(it, destinations.getValue(checkNotNull(it.winner)), target) }
            }
            val singles = byLeaf.values.filter { it.size == 1 }.flatten()
            for (ranking in singles) {
                val source = destinations.getValue(checkNotNull(ranking.winner))
                val target =
                    if (singles.size >= 2 || byLeaf[parent].orEmpty().size >= 2) {
                        parent
                    } else {
                        ranking.candidates
                            .firstOrNull {
                                it.target.domainId == parent.domainId && it.target.leafId != null && it.target in survivorSet
                            }?.target ?: source
                    }
                place(ranking, source, target)
            }
        }

        // A custom ontology can use the same display name in multiple places. Library addresses folders by name.
        val categories = linkedMapOf<String, MutableSet<String>>()
        for ((target, folder) in folders) {
            val apps = placed[target] ?: continue
            categories.getOrPut(folder.name) { linkedSetOf() }.addAll(apps)
        }
        return SynthesisOutput(
            categories = categories.entries.sortedBy { it.key == OTHER }.map { (name, apps) -> Category(name, apps) },
            traces = traces,
        )
    }

    private fun bestSurvivingTarget(
        ranking: Ranking,
        destinations: Map<Target, Target>,
        survivors: Set<Target>,
    ): Target? =
        ranking.candidates
            .asSequence()
            .takeWhile { it.option.score >= ORPHAN_MIN_SCORE }
            .map { candidate ->
                // The actual utility leaf can survive as a fallback folder even when normal apps collapse.
                candidate.target.takeIf { it in survivors } ?: destinations.getValue(candidate.target)
            }.firstOrNull { it in survivors }

    private fun rank(
        app: AppScores,
        domains: List<DomainSpec>,
    ): Ranking {
        val notes = mutableListOf<String>()
        val topDomains =
            domains
                .mapNotNull { domain ->
                    app.stage1.probabilities[domain.id]?.let { ScoredOption(domain.id, domain.name, it) }
                }.sortedByDescending { it.score }
                .take(3)
        val candidates = linkedMapOf<Target, Candidate>()
        val outOfOntology = app.stage1.fits < CLEAR_NO
        if (outOfOntology) notes += "Out of ontology (fits=${rounded(app.stage1.fits)})"
        for (domain in domains) {
            val p = app.stage1.probabilities[domain.id] ?: continue
            val leaves = domain.enabledLeaves()

            fun add(
                leaf: LeafSpec?,
                score: Double,
                fits: Double? = null,
            ) {
                val target = Target(domain.id, leaf?.id)
                candidates[target] = Candidate(target, ScoredOption(leaf?.id ?: domain.id, leaf?.name ?: domain.name, score, fits))
            }
            if (leaves.size <= 1) {
                add(leaves.singleOrNull(), p)
            } else {
                val stage2 = app.stage2ByDomain[domain.id] ?: continue
                val fits = stage2.fits
                val weight = if (fits < CLEAR_NO) fits else 0.5 + 0.5 * fits
                if (fits < CLEAR_NO) {
                    add(null, p * (1.0 - fits) * 0.85)
                    notes += "Low leaf fit for ${domain.name} (${rounded(fits)}); considered parent folder"
                }
                for (leaf in leaves) {
                    val conditional = stage2.probabilities[leaf.id] ?: continue
                    add(leaf, p * conditional * weight, fits)
                }
            }
        }
        if (!outOfOntology) applyGuardrails(app.profile, domains, candidates, notes)
        return Ranking(app, topDomains, candidates.values.sortedByDescending { it.option.score }, notes)
    }

    private fun applyGuardrails(
        profile: AppProfile,
        domains: List<DomainSpec>,
        candidates: MutableMap<Target, Candidate>,
        notes: MutableList<String>,
    ) {
        // Compare against the unmodified scores so independent facts cannot suppress one another.
        val originalOptions = candidates.values.map { it.option }
        val byLeaf = candidates.values.filter { it.target.leafId != null }.associateBy { it.option.id }

        fun score(id: String) = byLeaf[id]?.option?.score ?: 0.0

        fun boost(
            id: String,
            factor: Double,
            why: String,
            threshold: Double = 0.10,
        ) {
            val candidate = byLeaf[id] ?: return
            if (candidate.option.score <= threshold) return
            candidates[candidate.target] = candidate.copy(option = candidate.option.copy(score = candidate.option.score * factor))
            notes += "$why: boosted ${candidate.option.name}"
        }
        val facts = profile.osFacts
        if (facts.isAndroidGame) {
            if (score("games") > 0.15) {
                boost("games", 1.35, "Android game", threshold = 0.15)
            } else if (profile.androidCategory == "GAME" && byLeaf.values.none { it.option.id != "games" && it.option.score > 0.85 }) {
                for (domain in domains) {
                    val leaf = domain.enabledLeaves().find { it.id == "games" } ?: continue
                    val target = Target(domain.id, leaf.id)
                    val option = byLeaf[leaf.id]?.option ?: ScoredOption(leaf.id, leaf.name, 0.0)
                    candidates[target] = Candidate(target, option.copy(score = 0.60))
                    notes += "Android GAME category: raised ${leaf.name} to 0.60"
                    break
                }
            }
        }
        val strongNonBanking = originalOptions.any { it.id != "banking_payments" && it.score > 0.75 }
        if ((facts.hasUpiIntent || facts.hasHostApduService) && !(profile.isMultiLauncher && strongNonBanking)) {
            boost("banking_payments", 1.25, "UPI or tap-to-pay service")
        }
        if (facts.hasVpnService && score("dev_networking") <= 0.75) boost("vpn_privacy", 1.25, "VPN service")
        val videoLeads = score("video_tv") > 0.55 && originalOptions.none { it.score > score("video_tv") }
        if (facts.hasMediaBrowserService && !videoLeads) boost("music_audio", 1.20, "Media browser service")
        if (facts.hasAutofillOrCredentialService) boost("passwords_auth", 1.25, "Autofill or credential service")
        if (facts.isLauncherOrIconPack) boost("launchers_theming", 1.35, "Launcher or icon pack")
        if (facts.isWearOrWatchface) boost("wearables_hardware", 1.30, "Wear OS or watch face")
    }

    private fun rounded(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
}
