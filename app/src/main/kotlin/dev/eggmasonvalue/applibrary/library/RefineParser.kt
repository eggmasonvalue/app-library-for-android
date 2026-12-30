package dev.eggmasonvalue.applibrary.library

import dev.eggmasonvalue.applibrary.apps.AppProfile
import dev.eggmasonvalue.applibrary.decision.Answer
import dev.eggmasonvalue.applibrary.decision.DecisionClient
import dev.eggmasonvalue.applibrary.decision.Question
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_CLAUSES = 5
private const val MAX_NAME_CANDIDATES = 28
private const val MAX_MATCHED_APPS = 20
private const val OPTION_OTHER = "other"
private const val THRESHOLD = 0.50
private const val OVERLAP_THRESHOLD = 0.70

private const val OP_MOVE = "move_apps"
private const val OP_SELECT = "select_by_criteria"
private const val OP_RENAME = "rename_folder"
private const val OP_MERGE = "merge_folders"
private const val OP_SPLIT = "split_folder"
private const val OP_DELETE = "delete_folder"

internal data class FolderRef(
    val id: String,
    val name: String,
    val isUser: Boolean,
)

internal data class ScopeCandidates(
    val id: String,
    val text: String,
    val candidateNames: List<String>,
    val matchedApps: List<AppProfile>,
)

internal data class BuiltRefineRequest(
    val state: JSONObject,
    val questions: Map<String, Question>,
    val folders: List<FolderRef>,
    val whole: ScopeCandidates,
    val clauses: List<ScopeCandidates>,
)

class DecisionIntentParser : IntentParser {
    override suspend fun parse(
        prompt: String,
        library: Library,
        profiles: List<AppProfile>,
        client: DecisionClient,
        onStatus: ((String) -> Unit)?,
    ): List<RefineOp> {
        val built = buildRefineDecisionRequest(prompt, library, profiles, client.maxQuestionsPerRequest)
        val result = client.decide(built.state, built.questions, onStatus)
        return assembleRefineOps(built, result.answers)
    }
}

private val whitespacePattern = Regex("\\s+")
private val hardClauseSplit = Regex("(?:\\r?\\n|;|(?<!\\w)\\.\\s+|(?<=\\w{2})\\.\\s+)")
private val softClauseSplit =
    Regex(
        "(?:,?\\s+(?:and\\s+)?then\\s+|,?\\s+also\\s+|(?:,\\s*(?:and\\s+)?|\\s+and\\s+)(?=(?:move|put|place|shift|send|rename|call|relabel|merge|combine|join|group|split|break|divide|separate|delete|remove|drop|create|make|add)\\b))",
        RegexOption.IGNORE_CASE,
    )

internal fun splitCandidateClauses(prompt: String): List<String> {
    val normalized = prompt.trim().replace(whitespacePattern, " ")
    if (normalized.isEmpty()) return emptyList()
    val parts =
        normalized
            .split(hardClauseSplit)
            .flatMap { it.split(softClauseSplit) }
            .map { it.trim().trimEnd(',', '.', ';') }
            .filter { it.isNotBlank() }
    if (parts.size <= 1) return listOf(normalized)
    return parts.take(MAX_CLAUSES)
}

private val quotedSpanPattern = Regex("[\"'“]([^\"'”]{1,40})[\"'”]")
private val postPrepPattern = Regex("(?:\\b(?:to|into|as|called|named)\\b|->|→)\\s+(.+)", RegexOption.IGNORE_CASE)
private val leadingFillerPattern =
    Regex("^(?:(?:a|an|the|my|new|personal|custom|overlapping|separate|existing)\\s+)+", RegexOption.IGNORE_CASE)
private val trailingFillerPattern =
    Regex("\\s+(?:folder|folders|category|categories|group|groups|bucket|buckets)$", RegexOption.IGNORE_CASE)
private val listSplitKeepAmp = Regex("(?:\\s*,\\s*(?:and\\s+|or\\s+)?|\\s+and\\s+|\\s+or\\s+|\\s*/\\s*)", RegexOption.IGNORE_CASE)
private val listSplitAll = Regex("(?:\\s*,\\s*(?:and\\s+|or\\s+)?|\\s+and\\s+|\\s+or\\s+|\\s*/\\s*|\\s*&\\s*)", RegexOption.IGNORE_CASE)
private val tokenPattern = Regex("[\\p{L}\\p{N}&+][\\p{L}\\p{N}'&+-]*")

private val stopWords =
    setOf(
        "a",
        "all",
        "also",
        "an",
        "and",
        "any",
        "app",
        "apps",
        "as",
        "at",
        "be",
        "break",
        "bucket",
        "buckets",
        "by",
        "call",
        "called",
        "categories",
        "category",
        "combine",
        "create",
        "custom",
        "delete",
        "divide",
        "do",
        "drop",
        "existing",
        "folder",
        "folders",
        "for",
        "from",
        "group",
        "groups",
        "in",
        "into",
        "is",
        "it",
        "join",
        "keep",
        "make",
        "merge",
        "move",
        "my",
        "named",
        "new",
        "no",
        "not",
        "of",
        "on",
        "or",
        "out",
        "overlapping",
        "personal",
        "place",
        "please",
        "put",
        "redistribute",
        "redistributing",
        "relabel",
        "remove",
        "rename",
        "separate",
        "shift",
        "split",
        "that",
        "the",
        "them",
        "then",
        "these",
        "this",
        "those",
        "to",
        "with",
        "without",
    )

internal fun extractCandidateNames(clause: String): List<String> {
    val seen = linkedSetOf<String>()
    val out = mutableListOf<String>()

    fun addCandidate(raw: String) {
        val cleaned =
            raw
                .trim()
                .trim('"', '\'', '“', '”', ',', '.', ';', ':', '!', '?', '(', ')')
                .replace(whitespacePattern, " ")
        if (cleaned.length !in 1..48) return
        if (cleaned.lowercase() in stopWords) return
        if (seen.add(cleaned.lowercase())) out += cleaned
    }

    fun addStrippedVariants(raw: String) {
        val stripped =
            raw
                .trim()
                .replace(leadingFillerPattern, "")
                .replace(trailingFillerPattern, "")
                .trim()
        addCandidate(stripped)
        if (stripped != raw.trim()) addCandidate(raw)
    }

    // 1. Quoted spans first (highest precision).
    quotedSpanPattern.findAll(clause).forEach { match -> addCandidate(match.groupValues[1]) }

    // 2. Post-preposition phrases and comma/and/slash/ampersand list items.
    postPrepPattern.findAll(clause).forEach { match ->
        val tail = match.groupValues[1].trim().trimEnd('.', '!', '?')
        addStrippedVariants(tail)
        tail.split(listSplitKeepAmp).forEach(::addStrippedVariants)
        tail.split(listSplitAll).forEach(::addStrippedVariants)
    }

    // 3. High-recall 1..3 word contiguous windows so informal phrasings without prepositions still hit.
    val tokens = tokenPattern.findAll(clause).map { it.value }.toList()
    for (size in 3 downTo 1) {
        for (start in 0..(tokens.size - size)) {
            val slice = tokens.subList(start, start + size)
            if (slice.first().lowercase() in stopWords || slice.last().lowercase() in stopWords) continue
            if (slice.all { it.lowercase() in stopWords }) continue
            val phrase = slice.joinToString(" ")
            addCandidate(phrase)
        }
    }

    return out.take(MAX_NAME_CANDIDATES)
}

private val genericAppTokens =
    setOf("app", "apps", "android", "mobile", "pro", "lite", "plus", "beta", "free", "google", "client", "manager")

internal fun findMatchedApps(
    clause: String,
    profiles: List<AppProfile>,
): List<AppProfile> {
    if (profiles.isEmpty() || clause.isBlank()) return emptyList()
    val lowered = clause.lowercase()
    val clauseWords =
        tokenPattern
            .findAll(lowered)
            .map { it.value }
            .filter { it.length >= 2 && it !in stopWords }
            .toSet()
    if (clauseWords.isEmpty()) return emptyList()

    fun containsWholePhrase(phrase: String): Boolean {
        val needle = phrase.trim().lowercase()
        if (needle.length < 2 || needle in stopWords) return false
        return Regex("(?<![\\p{L}\\p{N}])${Regex.escape(needle)}(?![\\p{L}\\p{N}])").containsMatchIn(lowered)
    }

    fun score(profile: AppProfile): Int {
        if (containsWholePhrase(profile.label)) return 4
        if (profile.appLabel != null && containsWholePhrase(profile.appLabel)) return 3
        val labelWords =
            tokenPattern
                .findAll(listOfNotNull(profile.label, profile.appLabel).joinToString(" ").lowercase())
                .map { it.value }
                .filter { it.length >= 3 && it !in genericAppTokens && it !in stopWords }
                .toSet()
        if (labelWords.any { it in clauseWords }) return 2
        val pkgTokens =
            profile.packageName
                .lowercase()
                .split('.', '_', '-')
                .filter { it.length >= 4 && it !in genericAppTokens && it !in stopWords }
        val domainTokens =
            profile.domains
                .flatMap { it.lowercase().split('.', '-') }
                .filter { it.length >= 4 && it !in genericAppTokens && it !in stopWords }
        if (pkgTokens.any { it in clauseWords } || domainTokens.any { it in clauseWords }) return 1
        return 0
    }

    return profiles
        .mapNotNull { profile -> score(profile).takeIf { it > 0 }?.let { it to profile } }
        .sortedWith(compareByDescending<Pair<Int, AppProfile>> { it.first }.thenBy { it.second.label.lowercase() })
        .take(MAX_MATCHED_APPS)
        .map { it.second }
}

internal fun buildRefineDecisionRequest(
    prompt: String,
    library: Library,
    profiles: List<AppProfile>,
    maxQuestions: Int = 1_000,
): BuiltRefineRequest {
    val folders =
        buildList {
            library.categories.forEach { add(FolderRef("f$size", it.name, isUser = false)) }
            library.userCategories.forEach { add(FolderRef("f$size", it.name, isUser = true)) }
        }
    val folderByAppKey =
        buildMap {
            library.categories.forEach { cat -> cat.apps.forEach { put(it, cat.name) } }
        }

    val normalized = prompt.trim().replace(whitespacePattern, " ")
    val rawClauses = splitCandidateClauses(normalized)
    val whole = ScopeCandidates("w", normalized, extractCandidateNames(normalized), findMatchedApps(normalized, profiles))
    val clauses =
        if (rawClauses.size >= 2) {
            rawClauses.mapIndexed { i, text ->
                ScopeCandidates("c$i", text, extractCandidateNames(text), findMatchedApps(text, profiles))
            }
        } else {
            emptyList()
        }

    val state =
        JSONObject()
            .put("request", normalized)
            .put(
                "folders",
                JSONArray(
                    folders.map { f ->
                        JSONObject()
                            .put("id", f.id)
                            .put("name", f.name)
                            .put("kind", if (f.isUser) "user" else "automatic")
                    },
                ),
            ).put(
                "scopes",
                JSONObject().apply {
                    (listOf(whole) + clauses).forEach { scope ->
                        put(
                            scope.id,
                            JSONObject()
                                .put("text", scope.text)
                                .put(
                                    "candidate_names",
                                    JSONArray(
                                        scope.candidateNames.mapIndexed { i, name ->
                                            JSONObject().put("id", "n$i").put("text", name)
                                        },
                                    ),
                                ).put(
                                    "matched_apps",
                                    JSONArray(
                                        scope.matchedApps.mapIndexed { i, app ->
                                            JSONObject()
                                                .put("id", "a$i")
                                                .put("label", app.label)
                                                .put("packageName", app.packageName)
                                                .apply { folderByAppKey[app.key]?.let { put("currentFolder", it) } }
                                        },
                                    ),
                                ),
                        )
                    }
                },
            )

    val questions = linkedMapOf<String, Question>()
    if (clauses.size >= 2) {
        questions["is_multi_op"] =
            Question.Noul(
                instructions =
                    "Does `request` ask to perform two or more separate folder operations in sequence, rather than a single operation?",
                trueCriteria =
                    "Two or more distinct actions (e.g. 'Rename X to Y and delete Z', 'Merge A and B into C, then move App to C').",
                falseCriteria =
                    "One single action, even with multiple apps, merge sources, or split buckets (e.g. 'Move A and B to C', 'Split Media into Video, Music, Reading').",
            )
    }

    val wholeQuestions = buildScopeQuestions(whole, folders)
    questions.putAll(wholeQuestions)

    val includedClauses = mutableListOf<ScopeCandidates>()
    for (clause in clauses) {
        val clauseQuestions = buildScopeQuestions(clause, folders)
        if (questions.size + clauseQuestions.size <= maxQuestions) {
            questions.putAll(clauseQuestions)
            includedClauses += clause
        }
    }
    if (includedClauses.size < 2) {
        questions.remove("is_multi_op")
        includedClauses.clear()
    }

    return BuiltRefineRequest(state, questions, folders, whole, includedClauses)
}

private fun buildScopeQuestions(
    scope: ScopeCandidates,
    folders: List<FolderRef>,
): Map<String, Question> {
    val p = scope.id
    val ref = "scopes.$p.text"
    val out = linkedMapOf<String, Question>()
    val automaticFolders = folders.filterNot { it.isUser }

    // 1. Companion Noul scope gate.
    out["${p}_valid"] =
        Question.Noul(
            instructions =
                "Is `$ref` a valid instruction to edit app folders (move apps, select apps by description, rename, merge, split, or delete a folder)?",
            trueCriteria = "A clear request to reorganize apps or folders in the library.",
            falseCriteria = "Gibberish, a question, unrelated chat, or an unsupported request.",
        )

    // 2. Operation choice.
    out["${p}_op"] =
        Question.Choice(
            instructions = "Which single folder operation does `$ref` request?",
            criteria =
                linkedMapOf(
                    OP_MOVE to "Move one or more specifically named apps (by app name or brand) into a folder.",
                    OP_SELECT to
                        "Move or group apps matching a general description, purpose, or category (not just individually named apps) into a folder.",
                    OP_RENAME to "Rename an existing folder to a different name.",
                    OP_MERGE to "Combine or merge two or more existing folders into one folder.",
                    OP_SPLIT to "Split or divide one existing folder into two or more new folders.",
                    OP_DELETE to "Delete or remove an existing folder.",
                ),
        )

    // 3. Existing folder references (closed sets).
    val folderCriteria = folders.associate { it.id to "${it.name} (${if (it.isUser) "user" else "automatic"} folder)" }
    if (folders.isNotEmpty()) {
        out["${p}_has_src"] =
            Question.Noul(
                instructions =
                    "Does `$ref` name an existing folder from `folders` to rename, split, or delete?",
                trueCriteria = "An existing folder in `folders` is the source folder being renamed, split, or deleted.",
                falseCriteria = "No existing folder is being renamed, split, or deleted.",
            )
        if (folders.size >= 2) {
            out["${p}_src"] =
                Question.Choice(
                    instructions = "If `$ref` renames, splits, or deletes an existing folder, which folder in `folders` is it?",
                    criteria = folderCriteria,
                )
        } else {
            val only = folders.single()
            out["${p}_src_only"] =
                Question.Noul(
                    instructions = "Does `$ref` rename, split, or delete `${only.name}` (`${only.id}`)?",
                )
        }

        out["${p}_tgt_exists"] =
            Question.Noul(
                instructions =
                    "Does `$ref` literally name a folder that is ALREADY listed in `folders` as the destination/target folder (rather than naming a brand-new folder or one created/renamed by an earlier step)?",
                trueCriteria = "The exact destination folder already exists in `folders` right now.",
                falseCriteria =
                    "The destination folder is brand-new, created/renamed by an earlier clause (not yet in `folders`), or unstated.",
            )
        if (folders.size >= 2) {
            out["${p}_tgt"] =
                Question.Choice(
                    instructions = "If `$ref` puts or merges apps into an existing folder, which folder in `folders` is the destination?",
                    criteria = folderCriteria,
                )
        } else {
            val only = folders.single()
            out["${p}_tgt_only"] =
                Question.Noul(
                    instructions = "Is `${only.name}` (`${only.id}`) the destination folder in `$ref`?",
                )
        }
    }

    // Multi-select merge sources (one Noul per automatic folder).
    if (automaticFolders.size >= 2) {
        for (folder in automaticFolders) {
            out["${p}_m_${folder.id}"] =
                Question.Noul(
                    instructions =
                        "If `$ref` merges folders together, is `${folder.name}` (`${folder.id}`) one of the source folders being merged?",
                    trueCriteria = "`${folder.name}` is explicitly one of the folders to combine/merge.",
                    falseCriteria = "`${folder.name}` is not being merged (or is only a newly invented target name).",
                )
        }
    }

    // 4. Pre-parsed new name spans (Choice + companion Noul + per-bucket Nouls for splits).
    out["${p}_new_stated"] =
        Question.Noul(
            instructions =
                "Does `$ref` explicitly state a new target folder name (for rename, merge target, or moving/grouping into a new folder)?",
            trueCriteria = "The request explicitly names the new folder to create or rename to.",
            falseCriteria = "The request only targets an existing folder, deletes a folder, or leaves the new name unstated.",
        )
    if (scope.candidateNames.isNotEmpty()) {
        val nameCriteria =
            linkedMapOf<String, String>().apply {
                scope.candidateNames.forEachIndexed { i, text -> put("n$i", text) }
                put(OPTION_OTHER, "None of these candidate spans is the requested new target folder name.")
            }
        out["${p}_new"] =
            Question.Choice(
                instructions =
                    "Which span in `scopes.$p.candidate_names` is the exact new single target folder name requested in `$ref`?",
                criteria = nameCriteria,
            )
        scope.candidateNames.forEachIndexed { i, text ->
            out["${p}_b_$i"] =
                Question.Noul(
                    instructions =
                        "If `$ref` splits a folder into multiple new folders, is `$text` (`scopes.$p.candidate_names[$i]`) one of the exact requested new folder names?",
                    trueCriteria = "`$text` is one of the exact individual destination folder names in the split.",
                    falseCriteria =
                        "`$text` is the source folder, a combined list of multiple folders, extra filler words, or unrelated text.",
                )
        }
    }

    // 5. Pre-matched installed apps (one Noul per matched app + Companion Noul for unmatched nicknames/typos).
    scope.matchedApps.forEachIndexed { i, app ->
        out["${p}_a_$i"] =
            Question.Noul(
                instructions =
                    "Does `$ref` specifically ask to move the app `${app.label}` (`${app.packageName}`, `scopes.$p.matched_apps[$i]`)?",
                trueCriteria = "The user specifically names or refers to `${app.label}` as an app to move.",
                falseCriteria = "The match is incidental or the user meant a different app or general category.",
            )
    }
    if (scope.matchedApps.isNotEmpty()) {
        out["${p}_unmatched_app"] =
            Question.Noul(
                instructions =
                    "Does `$ref` specifically ask to move any named app that is NOT already listed in `scopes.$p.matched_apps`?",
                trueCriteria =
                    "The request names at least one specific app (possibly by nickname, brand, or alternate spelling like 'Google Pay' when GPay is missing) that is absent from `scopes.$p.matched_apps`.",
                falseCriteria =
                    "Every specific app named in `$ref` is already present in `scopes.$p.matched_apps`, or `$ref` does not move individually named apps.",
            )
    }

    // 6. Boolean flags (positively phrased).
    out["${p}_overlap"] =
        Question.Noul(
            instructions =
                "Does `$ref` explicitly say to keep the apps in their current folders too (an overlapping folder where apps stay in both places)?",
            trueCriteria =
                "The user explicitly asks for an overlapping folder or explicitly says apps should stay/remain in their existing folders as well.",
            falseCriteria =
                "The user asks to move, put, or group apps into a folder (even a brand-new folder) without explicitly saying to keep them in their old folders too.",
        )
    out["${p}_no_redist"] =
        Question.Noul(
            instructions =
                "Does `$ref` explicitly say NOT to redistribute a deleted folder's apps into other folders?",
            trueCriteria = "User explicitly asks to drop/leave apps unassigned or skip redistribution.",
            falseCriteria = "User does not ask to skip redistribution (default is to redistribute).",
        )

    return out
}

internal fun assembleRefineOps(
    built: BuiltRefineRequest,
    answers: Map<String, Answer>,
): List<RefineOp> {
    if (built.clauses.size >= 2) {
        val multi = (answers["is_multi_op"] as? Answer.NoulAnswer)?.probability ?: 0.0
        if (multi >= THRESHOLD) {
            val virtualRenames = linkedMapOf<String, String>()
            val virtualFolders = linkedSetOf<String>()
            val clauseOps =
                built.clauses.mapNotNull { clause ->
                    val op = assembleScopeOp(clause, built.folders, answers, virtualRenames, virtualFolders)
                    when (op) {
                        is RefineOp.RenameCategory -> {
                            virtualRenames[op.from.lowercase()] = op.to
                            virtualFolders += op.to
                        }

                        is RefineOp.MergeCategories -> {
                            op.sources.forEach { virtualRenames[it.lowercase()] = op.targetName }
                            virtualFolders += op.targetName
                        }

                        is RefineOp.SplitCategory -> {
                            op.newBuckets.forEach { virtualFolders += it.name }
                        }

                        is RefineOp.MoveApps -> {
                            if (op.createIfMissing) virtualFolders += op.targetCategory
                        }

                        is RefineOp.SelectByCriteria -> {
                            if (op.createIfMissing && op.exclusiveMove) virtualFolders += op.targetCategory
                        }

                        is RefineOp.DeleteCategory, null -> {}
                    }
                    op
                }
            if (clauseOps.size >= 2) return clauseOps
        }
    }
    return listOfNotNull(assembleScopeOp(built.whole, built.folders, answers, emptyMap(), emptySet()))
}

private fun assembleScopeOp(
    scope: ScopeCandidates,
    folders: List<FolderRef>,
    answers: Map<String, Answer>,
    virtualRenames: Map<String, String>,
    virtualFolders: Set<String>,
): RefineOp? {
    val p = scope.id
    val valid = noul(answers, "${p}_valid")
    if (valid < THRESHOLD) return null
    val op = (answers["${p}_op"] as? Answer.ChoiceAnswer)?.choice ?: return null

    val folderById = folders.associateBy { it.id }

    fun pickFolder(
        choiceKey: String,
        onlyKey: String,
    ): FolderRef? =
        when {
            folders.isEmpty() -> null
            folders.size == 1 -> folders.single().takeIf { noul(answers, onlyKey) >= THRESHOLD }
            else -> (answers[choiceKey] as? Answer.ChoiceAnswer)?.choice?.let(folderById::get)
        }

    fun pickNewName(): String? {
        if (scope.candidateNames.isEmpty()) return null
        val stated = noul(answers, "${p}_new_stated")
        if (stated < THRESHOLD) return null
        val choice = (answers["${p}_new"] as? Answer.ChoiceAnswer)?.choice ?: return null
        if (choice == OPTION_OTHER) return null
        val index = choice.removePrefix("n").toIntOrNull() ?: return null
        return scope.candidateNames.getOrNull(index)?.let(::normalizeFolderName)
    }

    val targetExists = noul(answers, "${p}_tgt_exists") >= THRESHOLD
    val existingTarget = pickFolder("${p}_tgt", "${p}_tgt_only")
    val sourceFolder =
        if (noul(answers, "${p}_has_src") >= THRESHOLD) pickFolder("${p}_src", "${p}_src_only") else null

    return when (op) {
        OP_RENAME -> {
            val from = sourceFolder?.name?.let { virtualRenames[it.lowercase()] ?: it } ?: return null
            val to = pickNewName() ?: return null
            RefineOp.RenameCategory(from, to)
        }

        OP_DELETE -> {
            val name = sourceFolder?.name?.let { virtualRenames[it.lowercase()] ?: it } ?: return null
            val skipRedist = noul(answers, "${p}_no_redist") >= THRESHOLD
            RefineOp.DeleteCategory(name, redistribute = !skipRedist)
        }

        OP_MERGE -> {
            val autoFolders = folders.filterNot { it.isUser }
            val sources =
                autoFolders
                    .filter { noul(answers, "${p}_m_${it.id}") >= THRESHOLD }
                    .map { virtualRenames[it.name.lowercase()] ?: it.name }
                    .distinct()
            if (sources.size < 2) return null
            val targetName =
                pickNewName()
                    ?: existingTarget?.takeIf { !it.isUser && it.name in sources }?.name
                    ?: sources.first()
            RefineOp.MergeCategories(sources, targetName)
        }

        OP_SPLIT -> {
            val source =
                sourceFolder
                    ?.takeIf { !it.isUser }
                    ?.name
                    ?.let { virtualRenames[it.lowercase()] ?: it }
                    ?: return null
            val rawBuckets =
                scope.candidateNames
                    .mapIndexedNotNull { i, text ->
                        val prob = noul(answers, "${p}_b_$i")
                        if (prob >= THRESHOLD) text to prob else null
                    }
            val buckets = deduplicateBuckets(rawBuckets, source)
            if (buckets.size < 2) return null
            RefineOp.SplitCategory(
                sourceCategory = source,
                newBuckets =
                    buckets.map { name ->
                        BucketSpec(name, "Apps from $source that belong in $name (requested: ${scope.text})")
                    },
            )
        }

        OP_MOVE -> {
            val overlapping = noul(answers, "${p}_overlap") >= OVERLAP_THRESHOLD
            val (target, createIfMissing) =
                resolveTarget(
                    targetExists,
                    existingTarget,
                    pickNewName(),
                    scope.text,
                    overlapping,
                    virtualRenames = virtualRenames,
                    virtualFolders = virtualFolders,
                ) ?: return null
            val matched =
                scope.matchedApps
                    .mapIndexedNotNull { i, app ->
                        val prob = noul(answers, "${p}_a_$i")
                        if (prob >= THRESHOLD) app to prob else null
                    }.sortedByDescending { it.second }
                    .map { it.first }
            val hasUnmatched =
                if (scope.matchedApps.isEmpty()) {
                    true
                } else {
                    noul(answers, "${p}_unmatched_app") >= THRESHOLD
                }
            if (!overlapping) {
                RefineOp.MoveApps(
                    appMentions = matched.map { it.label },
                    targetCategory = target,
                    createIfMissing = createIfMissing,
                    appKeys = matched.map { it.key },
                    unresolvedPrompt = scope.text.takeIf { hasUnmatched || matched.isEmpty() },
                )
            } else {
                RefineOp.SelectByCriteria(
                    query = scope.text,
                    targetCategory = target,
                    createIfMissing = createIfMissing,
                    exclusiveMove = false,
                )
            }
        }

        OP_SELECT -> {
            val overlapping = noul(answers, "${p}_overlap") >= OVERLAP_THRESHOLD
            val (target, createIfMissing) =
                resolveTarget(
                    targetExists,
                    existingTarget,
                    pickNewName(),
                    scope.text,
                    overlapping,
                    allowFallbackTitle = true,
                    virtualRenames = virtualRenames,
                    virtualFolders = virtualFolders,
                ) ?: return null
            RefineOp.SelectByCriteria(
                query = scope.text,
                targetCategory = target,
                createIfMissing = createIfMissing,
                exclusiveMove = !overlapping,
            )
        }

        else -> {
            null
        }
    }
}

private fun resolveTarget(
    targetExists: Boolean,
    existingTarget: FolderRef?,
    newName: String?,
    fallbackPrompt: String,
    overlapping: Boolean,
    allowFallbackTitle: Boolean = false,
    virtualRenames: Map<String, String> = emptyMap(),
    virtualFolders: Set<String> = emptySet(),
): Pair<String, Boolean>? {
    // If an earlier clause created/renamed a folder whose name appears in this clause, target it directly.
    if (!overlapping && virtualFolders.isNotEmpty()) {
        val virtualHit =
            newName?.let { n -> virtualFolders.find { it.equals(n, ignoreCase = true) } }
                ?: virtualFolders.find { folder ->
                    Regex("(?<![\\p{L}\\p{N}])${Regex.escape(folder)}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
                        .containsMatchIn(fallbackPrompt)
                }
        if (virtualHit != null) return virtualHit to true
    }
    if (targetExists && existingTarget != null && existingTarget.isUser == overlapping) {
        val mapped = virtualRenames[existingTarget.name.lowercase()] ?: existingTarget.name
        return mapped to (mapped != existingTarget.name)
    }
    if (newName != null) return newName to true
    if (existingTarget != null && existingTarget.isUser == overlapping) {
        val mapped = virtualRenames[existingTarget.name.lowercase()] ?: existingTarget.name
        return mapped to (mapped != existingTarget.name)
    }
    if (allowFallbackTitle) return fallbackTitle(fallbackPrompt) to true
    return null
}

private fun deduplicateBuckets(
    selected: List<Pair<String, Double>>,
    sourceName: String,
): List<String> {
    val distinct =
        selected
            .filterNot { (name, _) -> name.equals(sourceName, ignoreCase = true) }
            .distinctBy { (name, _) -> name.lowercase() }
    val loweredNames = distinct.map { it.first.lowercase() }
    // Drop compound spans that simply contain 2+ other selected bucket names (e.g. "Video, Music, and Reading").
    return distinct
        .filter { (candidate, _) ->
            val lower = candidate.lowercase()
            val containedCount = loweredNames.count { other -> other != lower && lower.contains(other) }
            containedCount < 2
        }.map { normalizeFolderName(it.first) }
        .distinctBy { it.lowercase() }
}

private val minorTitleWords = setOf("a", "an", "and", "as", "at", "by", "for", "in", "of", "on", "or", "the", "to", "with")

internal fun normalizeFolderName(name: String): String {
    val trimmed = name.trim().replace(whitespacePattern, " ")
    if (trimmed.any { it.isUpperCase() }) return trimmed
    return trimmed
        .split(' ')
        .mapIndexed { index, word ->
            if (index > 0 && word.lowercase() in minorTitleWords) {
                word.lowercase()
            } else {
                word.replaceFirstChar { it.titlecase() }
            }
        }.joinToString(" ")
}

private fun noul(
    answers: Map<String, Answer>,
    key: String,
): Double = (answers[key] as? Answer.NoulAnswer)?.probability ?: 0.0
