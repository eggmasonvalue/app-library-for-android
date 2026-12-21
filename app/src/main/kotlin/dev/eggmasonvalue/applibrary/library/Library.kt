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

/** A user-created folder whose membership can overlap other folders. */
data class UserCategory(
    val name: String,
    val apps: Set<String>,
    val query: String? = null,
) {
    internal fun asCategory(): Category = Category(name, apps)
}

/** The persisted categorisation. Order of [categories] is the model's. */
data class Library(
    val categories: List<Category>,
    val sortedAt: Long,
    val userCategories: List<UserCategory> = emptyList(),
) {
    val placed: Set<String> by lazy { categories.flatMapTo(HashSet()) { it.apps } }
    val allCategories: List<Category> by lazy { categories + userCategories.map { it.asCategory() } }

    operator fun get(name: String): Category? = allCategories.find { it.name == name }

    fun hasCategoryNameIgnoreCase(name: String): Boolean = allCategories.any { it.name.equals(name, ignoreCase = true) }

    /** Adds each app key to its category; categories that end up empty are dropped. */
    fun plus(placement: Map<String, String>): Library =
        copy(
            categories =
                categories
                    .map { c -> c.copy(apps = c.apps + placement.filterValues { it == c.name }.keys) }
                    .filter { it.apps.isNotEmpty() },
        )

    /** Drops uninstalled apps and empty folders, except user folders with a saved query. */
    fun retain(keys: Set<String>): Library =
        copy(
            categories = categories.map { it.copy(apps = it.apps intersect keys) }.filter { it.apps.isNotEmpty() },
            userCategories =
                userCategories
                    .map { it.copy(apps = it.apps intersect keys) }
                    .filter { it.apps.isNotEmpty() || it.query != null },
        )

    /** Renames an existing user folder, rejecting blank or colliding names. */
    fun renameUserCategory(
        from: String,
        to: String,
    ): Library {
        val existing = requireNotNull(userCategories.find { it.name == from }) { "No folder named '$from'." }
        val trimmed = to.trim()
        require(trimmed.isNotEmpty()) { "Enter a folder name." }
        require(allCategories.none { it.name != existing.name && it.name.equals(trimmed, ignoreCase = true) }) {
            "A folder named '$trimmed' already exists."
        }
        return copy(userCategories = userCategories.map { if (it.name == existing.name) it.copy(name = trimmed) else it })
    }

    /** Removes a user folder without changing automatic categories. */
    fun deleteUserCategory(name: String): Library {
        require(userCategories.any { it.name == name }) { "No folder named '$name'." }
        return copy(userCategories = userCategories.filterNot { it.name == name })
    }

    fun toJson(): String =
        JSONObject()
            .put("sortedAt", sortedAt)
            .put("categories", JSONArray(categories.map { categoryJson(it.name, it.apps) }))
            .apply {
                if (userCategories.isNotEmpty()) {
                    put("userCategories", JSONArray(userCategories.map { categoryJson(it.name, it.apps).put("query", it.query) }))
                }
            }.toString(2)

    companion object {
        fun of(
            names: List<String>,
            placement: Map<String, String>,
        ) = Library(names.map { Category(it, emptySet()) }, System.currentTimeMillis()).plus(placement)

        fun fromJson(json: String): Library {
            val o = JSONObject(json)
            val cs = o.getJSONArray("categories")
            val user = o.optJSONArray("userCategories")
            return Library(
                categories = (0 until cs.length()).map { cs.getJSONObject(it).let { c -> Category(c.getString("name"), c.readApps()) } },
                sortedAt = o.getLong("sortedAt"),
                userCategories =
                    if (user == null) {
                        emptyList()
                    } else {
                        (0 until user.length()).map { i ->
                            val c = user.getJSONObject(i)
                            UserCategory(c.getString("name"), c.readApps(), if (c.isNull("query")) null else c.getString("query"))
                        }
                    },
            )
        }

        private fun JSONObject.readApps(): Set<String> {
            val apps = getJSONArray("apps")
            return (0 until apps.length()).mapTo(LinkedHashSet()) { apps.getString(it) }
        }

        private fun categoryJson(
            name: String,
            apps: Set<String>,
        ): JSONObject = JSONObject().put("name", name).put("apps", JSONArray(apps.sorted()))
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
