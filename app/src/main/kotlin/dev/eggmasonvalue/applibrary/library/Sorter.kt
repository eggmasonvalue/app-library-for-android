package dev.eggmasonvalue.applibrary.library

import android.content.Context
import android.util.Log
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerationConfig
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ModelConfig
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.byLabel
import dev.eggmasonvalue.applibrary.apps.installedApps
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Apps per placement prompt; measured to stay accurate with thinking on. */
private const val BATCH = 40

/**
 * Gemini Nano runs: a full two-phase sort, and placing apps no category holds yet. The Prompt API
 * only works while our app is in the foreground, so callers start runs from an open activity.
 */
class Sorter(
    private val context: Context,
    private val store: LibraryStore,
) {
    sealed interface State {
        data object Idle : State

        /** [full] is a whole sort; otherwise new apps are being placed. [done] of [total] steps. */
        data class Running(
            val full: Boolean,
            val step: String,
            val done: Int,
            val total: Int,
        ) : State

        data class Failed(
            val message: String,
        ) : State
    }

    private val mutable = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = mutable.asStateFlow()

    /** Proposes categories from every app's name, then places every app. About four minutes. */
    fun sortAll() =
        run(full = true) { model ->
            val apps = context.installedApps().sortedWith(byLabel)
            val batches = apps.chunked(BATCH)
            val total = batches.size + 1
            mutable.value = State.Running(true, "Choosing categories", 0, total)
            val names = model.categories(apps)
            val placement =
                batches
                    .mapIndexed { i, batch ->
                        mutable.value = State.Running(true, "Placing apps", i + 1, total)
                        model.place(batch, names)
                    }.fold(emptyMap<String, String>()) { a, b -> a + b }
            store.save(Library.of(names, placement))
        }

    /**
     * Forgets uninstalled apps, then places installed apps that no category holds (new installs,
     * or misses from the last sort).
     */
    fun placeNew() {
        if (state.value is State.Running) return
        val stored = store.state.value ?: return
        val installed = context.installedApps()
        val library = stored.retain(installed.mapTo(HashSet()) { it.key })
        if (library != stored) store.save(library)
        val apps = installed.filter { it.key !in library.placed }.sortedWith(byLabel)
        if (apps.isEmpty()) return
        run(full = false) { model ->
            val names = library.categories.map { it.name }
            val batches = apps.chunked(BATCH)
            val placement =
                batches
                    .mapIndexed { i, batch ->
                        mutable.value =
                            State.Running(
                                false,
                                if (apps.size ==
                                    1
                                ) {
                                    "Placing 1 new app"
                                } else {
                                    "Placing ${apps.size} new apps"
                                },
                                i,
                                batches.size,
                            )
                        model.place(batch, names)
                    }.fold(emptyMap<String, String>()) { a, b -> a + b }
            store.save(store.state.value!!.plus(placement))
        }
    }

    fun dismissFailure() {
        if (state.value is State.Failed) mutable.value = State.Idle
    }

    private fun run(
        full: Boolean,
        block: suspend (GenerativeModel) -> Unit,
    ) {
        if (state.value is State.Running) return
        mutable.value = State.Running(full, "Starting Gemini Nano", 0, 1)
        MainScope().launch {
            val model =
                Generation.getClient(
                    GenerationConfig
                        .Builder()
                        .apply {
                            modelConfig = ModelConfig.Builder().apply { preference = ModelPreference.FULL }.build()
                        }.build(),
                )
            mutable.value =
                try {
                    val status = model.checkStatus()
                    check(status == FeatureStatus.AVAILABLE) { "Gemini Nano isn't ready on this phone (status $status)." }
                    block(model)
                    State.Idle
                } catch (e: Exception) {
                    Log.e("AppLibrary", "model run failed", e)
                    State.Failed(e.message ?: e.toString())
                } finally {
                    model.close()
                }
        }
    }
}

private suspend fun GenerativeModel.answer(prompt: String): String =
    generateContent(
        generateContentRequest(TextPart(prompt)) {
            temperature = 0.2f
            enableThinking = true
        },
    ).candidates
        .firstOrNull()
        ?.text
        .orEmpty()

private suspend fun GenerativeModel.categories(apps: List<App>): List<String> =
    answer(
        "These are the apps on my phone:\n" + apps.joinToString(", ") { it.label } +
            "\n\nPropose 10 to 14 categories that together cover all of them, the way a thoughtful person " +
            "would organise their own phone. Each name is one or two plain words, no ampersands. " +
            "Reply with only the category names, one per line.",
    ).lines()
        .map { it.replace(Regex("""^\s*(?:[-*•]|\d+[.)])?\s*"""), "").trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .ifEmpty { error("Gemini Nano proposed no categories.") }

/** App key → category name for each app in [batch] the model placed into one of [names]. */
private suspend fun GenerativeModel.place(
    batch: List<App>,
    names: List<String>,
): Map<String, String> {
    val answer =
        answer(
            "Categories:\n" + names.mapIndexed { i, c -> "${i + 1}. $c" }.joinToString("\n") +
                "\n\nApps (id|name|package):\n" +
                batch.mapIndexed { i, a -> "${i + 1}|${a.label}|${a.packageName}" }.joinToString("\n") +
                "\n\nFor every app, choose the single best category number. " +
                "Reply with only lines of the form `appId|categoryNumber`, one per app, in order.",
        )
    return Regex("""^\s*(\d+)\s*\|\s*(\d+)""", RegexOption.MULTILINE)
        .findAll(answer)
        .mapNotNull { m ->
            val app = batch.getOrNull(m.groupValues[1].toInt() - 1)
            val name = names.getOrNull(m.groupValues[2].toInt() - 1)
            if (app != null && name != null) app.key to name else null
        }.toMap()
}
