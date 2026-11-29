package dev.eggmasonvalue.applibrary.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A model-made category. [apps] holds app keys ([dev.eggmasonvalue.applibrary.apps.App.key]). */
data class Category(
    val name: String,
    val apps: Set<String>,
)

/** The persisted categorisation. Order of [categories] is the model's. */
data class Library(
    val categories: List<Category>,
    val sortedAt: Long,
) {
    val placed: Set<String> by lazy { categories.flatMapTo(HashSet()) { it.apps } }

    operator fun get(name: String): Category? = categories.find { it.name == name }

    /** Adds each app key to its category; categories that end up empty are dropped. */
    fun plus(placement: Map<String, String>): Library =
        copy(
            categories =
                categories
                    .map { c -> c.copy(apps = c.apps + placement.filterValues { it == c.name }.keys) }
                    .filter { it.apps.isNotEmpty() },
        )

    /** Drops apps that are no longer installed; categories that end up empty go too. */
    fun retain(keys: Set<String>): Library =
        copy(categories = categories.map { it.copy(apps = it.apps intersect keys) }.filter { it.apps.isNotEmpty() })

    fun toJson(): String =
        JSONObject()
            .put("sortedAt", sortedAt)
            .put(
                "categories",
                JSONArray(categories.map { JSONObject().put("name", it.name).put("apps", JSONArray(it.apps.sorted())) }),
            ).toString(2)

    companion object {
        fun of(
            names: List<String>,
            placement: Map<String, String>,
        ) = Library(names.map { Category(it, emptySet()) }, System.currentTimeMillis()).plus(placement)

        fun fromJson(json: String): Library {
            val o = JSONObject(json)
            val cs = o.getJSONArray("categories")
            return Library(
                (0 until cs.length()).map { i ->
                    val c = cs.getJSONObject(i)
                    val apps = c.getJSONArray("apps")
                    Category(c.getString("name"), (0 until apps.length()).mapTo(LinkedHashSet()) { apps.getString(it) })
                },
                o.getLong("sortedAt"),
            )
        }
    }
}

/** [Library] in `files/library.json`, observable; null until the first sort. */
class LibraryStore(
    context: Context,
) {
    private val file = File(context.filesDir, "library.json")
    private val mutable = MutableStateFlow(if (file.exists()) Library.fromJson(file.readText()) else null)
    val state: StateFlow<Library?> = mutable.asStateFlow()

    @Synchronized
    fun save(library: Library) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(library.toJson())
        tmp.renameTo(file)
        mutable.value = library
    }
}
