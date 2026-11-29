package dev.eggmasonvalue.applibrary.widget

import android.content.Context
import androidx.core.content.edit

/** How a widget draws its apps. */
enum class Look(
    val label: String,
) {
    /** Bare icons exactly on Pixel's home grid. */
    ICONS("Icons"),

    /** [ICONS] with the category name floating above the first row. */
    NAMED("With name"),

    /** A free-form card with the name and its own grid. */
    CARD("Card"),
}

/** One widget's setup. [category] is null for Recently Added. */
data class WidgetSpec(
    val look: Look,
    val category: String?,
)

/** Widget setups, keyed by app widget id. */
object WidgetSpecs {
    private fun Context.prefs() = getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun get(
        context: Context,
        id: Int,
    ): WidgetSpec? {
        val prefs = context.prefs()
        val look = prefs.getString("$id.look", null) ?: return null
        return WidgetSpec(Look.valueOf(look), prefs.getString("$id.category", null))
    }

    fun put(
        context: Context,
        id: Int,
        spec: WidgetSpec,
    ) = context.prefs().edit {
        putString("$id.look", spec.look.name)
        putString("$id.category", spec.category)
    }

    fun remove(
        context: Context,
        ids: IntArray,
    ) = context.prefs().edit { ids.forEach { remove("$it.look").remove("$it.category") } }
}
