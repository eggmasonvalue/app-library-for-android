package dev.eggmasonvalue.applibrary.library

import dev.eggmasonvalue.applibrary.apps.AppProfile
import java.util.Locale
import kotlin.math.sqrt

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
    private const val UNCERTAIN_FIT = 0.50
    private const val LEAF_FLOOR = 0.15
    private const val ORPHAN_MIN_SCORE = 0.25
    private const val SIBLING_MIN_SCORE = 0.10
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
        val outOfOntology: Boolean,
        val notes: MutableList<String>,
    ) {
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
                topLeaves = candidates.take(3).map { it.option },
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
        val splitParents = mutableSetOf<String>()

        for (domain in domains) {
            val parent = Target(domain.id)
            val leaves = domain.enabledLeaves()
            if (leaves.size <= 1) {
                val leaf = leaves.singleOrNull()
                val target = Target(domain.id, leaf?.id)
                folders[target] = Folder(leaf?.name ?: domain.name, domain.pinned || leaf?.pinned == true)
                destinations[target] = target
                destinations[parent] = target
                continue
            }
            val split = leaves.count { !it.pinned && wins.getOrDefault(Target(domain.id, it.id), 0) >= ontology.minSplitSize } >= 2
            if (split) {
                splitParents += domain.id
                for (leaf in leaves) {
                    val target = Target(domain.id, leaf.id)
                    folders[target] = Folder(leaf.name, leaf.pinned)
                    destinations[target] = target
                }
            } else {
                folders[parent] = Folder(domain.name, domain.pinned)
                destinations[parent] = parent
                for (leaf in leaves) {
                    val target = Target(domain.id, leaf.id)
                    folders[target] = Folder(leaf.name, leaf.pinned)
                    destinations[target] = if (leaf.pinned) target else parent
                }
            }
        }

        val fallback = Target(null).also { folders[it] = Folder(OTHER, pinned = true) }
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
        val survivorSet =
            folders.keys
                .filter { target ->
                    val apps = initial[target].orEmpty()
                    val folder = folders.getValue(target)
                    val coherentSplitPair = target.domainId in splitParents && target.leafId != null && apps.size >= 2
                    apps.isNotEmpty() && (
                        folder.pinned || folder.name == OTHER || coherentSplitPair || apps.size >= ontology.minFolderSize
                    )
                }.toSet()

        val placed = mutableMapOf<Target, MutableSet<String>>()
        val traces = linkedMapOf<String, SortTrace>()

        fun place(
            ranking: Ranking,
            source: Target,
            target: Target,
        ) {
            val key = ranking.app.profile.key
            val category = folders.getValue(target).name
            val winner = ranking.winner
            if (winner != null && winner != source && winner != target &&
                folders.getValue(winner).name != folders.getValue(source).name
            ) {
                ranking.notes += "Collapsed ${folders.getValue(winner).name} into ${folders.getValue(source).name}"
            }
            if (source != target) ranking.notes += "Absorbed ${folders.getValue(source).name} into $category"
            placed.getOrPut(target) { linkedSetOf() }.add(key)
            traces[key] = ranking.trace(category)
        }

        for ((source, apps) in initial) {
            for (ranking in apps) {
                val target =
                    if (source in survivorSet) {
                        source
                    } else {
                        bestSurvivingTarget(ranking, destinations, survivorSet)
                            ?: bestSurvivingSibling(ranking, source, splitParents, destinations, survivorSet)
                            ?: source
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
            .mapNotNull { candidate -> destinations[candidate.target] }
            .firstOrNull { it in survivors }

    private fun bestSurvivingSibling(
        ranking: Ranking,
        source: Target,
        splitParents: Set<String>,
        destinations: Map<Target, Target>,
        survivors: Set<Target>,
    ): Target? {
        val domainId = source.domainId ?: return null
        if (domainId !in splitParents) return null
        return ranking.candidates
            .asSequence()
            .filter { it.target.domainId == domainId && it.option.score >= SIBLING_MIN_SCORE }
            .mapNotNull { destinations[it.target] }
            .firstOrNull { it in survivors }
    }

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
        val candidates = mutableListOf<Candidate>()
        var outOfOntology = app.stage1.fits < CLEAR_NO
        if (outOfOntology) {
            notes += "Out of ontology (fits=${rounded(app.stage1.fits)})"
            return Ranking(app, topDomains, emptyList(), outOfOntology = true, notes = notes)
        }

        val evaluatedLeafFits = mutableListOf<Double>()
        for (domain in domains) {
            val p = app.stage1.probabilities[domain.id] ?: continue
            if (p <= 0.0) continue
            val leaves = domain.enabledLeaves()
            if (leaves.size <= 1) {
                val leaf = leaves.singleOrNull()
                val target = Target(domain.id, leaf?.id)
                val option = ScoredOption(leaf?.id ?: domain.id, leaf?.name ?: domain.name, p * app.stage1.fits)
                candidates += Candidate(target, option)
            } else {
                val stage2 = app.stage2ByDomain[domain.id] ?: continue
                val leafFits = stage2.fits
                evaluatedLeafFits += leafFits
                for (leaf in leaves) {
                    val conditional = stage2.probabilities[leaf.id] ?: continue
                    // Geometric mean keeps multi-leaf paths comparable with 1-leaf domains, weighted by leaf fit.
                    val score = sqrt((p * conditional).coerceAtLeast(0.0)) * leafFits
                    val target = Target(domain.id, leaf.id)
                    candidates += Candidate(target, ScoredOption(leaf.id, leaf.name, score, leafFits))
                }
            }
        }
        candidates.sortByDescending { it.option.score }
        val best = candidates.firstOrNull()?.option?.score ?: 0.0
        if (best < LEAF_FLOOR && app.stage1.fits < UNCERTAIN_FIT &&
            evaluatedLeafFits.isNotEmpty() && evaluatedLeafFits.all { it < CLEAR_NO }
        ) {
            outOfOntology = true
            notes += "No matching subcategory (best leaf fit=${rounded(evaluatedLeafFits.max())})"
        }
        return Ranking(app, topDomains, candidates, outOfOntology, notes)
    }

    private fun rounded(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
}
