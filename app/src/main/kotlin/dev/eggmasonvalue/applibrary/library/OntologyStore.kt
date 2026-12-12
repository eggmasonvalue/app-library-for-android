package dev.eggmasonvalue.applibrary.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException

/** The editable ontology in `files/ontology.json`. */
class OntologyStore(
    context: Context,
) {
    private val file = File(context.filesDir, "ontology.json")
    private val mutable = MutableStateFlow(loadOrInitialize())
    val state: StateFlow<Ontology> = mutable.asStateFlow()

    @Synchronized
    fun save(ontology: Ontology) {
        val errors = ontology.validate()
        require(errors.isEmpty()) { errors.joinToString("; ") }
        file.replaceWithJson(ontology.toJson())
        mutable.value = ontology
    }

    fun resetToDefault() = save(DefaultOntology.create())

    private fun loadOrInitialize(): Ontology =
        runCatching { Ontology.fromJson(file.readText()) }
            .getOrNull()
            ?.takeIf { it.validate().isEmpty() && !DefaultOntology.isUnmodifiedV1(it) }
            ?: DefaultOntology.create().also { file.replaceWithJson(it.toJson()) }
}

internal fun File.replaceWithJson(json: String) {
    val tmp = File(path + ".tmp")
    try {
        tmp.writeText(json)
        if (!tmp.renameTo(this)) throw IOException("Could not replace $name")
    } finally {
        tmp.delete()
    }
}
