package dev.eggmasonvalue.applibrary.widget

import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.byLabel
import dev.eggmasonvalue.applibrary.apps.byUsage
import dev.eggmasonvalue.applibrary.library.Library
import kotlin.time.Duration.Companion.days

/** How long an install counts as recent. */
val RECENT_WINDOW = 30.days

/** The apps one widget shows: [tiles] in widget order, [panel] in folder-panel order. */
sealed class Section(
    val title: String,
    val apps: List<App>,
) {
    abstract fun tiles(usage: Map<String, Double>): List<App>

    abstract val panel: List<App>

    class Category(
        title: String,
        apps: List<App>,
    ) : Section(title, apps) {
        override fun tiles(usage: Map<String, Double>) = apps.byUsage(usage)

        override val panel get() = apps.sortedWith(byLabel)
    }

    class Recent(
        apps: List<App>,
    ) : Section("Recently added", apps) {
        override fun tiles(usage: Map<String, Double>) = panel

        override val panel get() = apps.sortedByDescending { it.installedAt }
    }

    companion object {
        /** The section for [spec], or null when its category no longer exists. */
        fun of(
            spec: WidgetSpec,
            installed: List<App>,
            library: Library?,
        ): Section? {
            val name = spec.category ?: return recent(installed)
            val keys = library?.get(name)?.apps ?: return null
            return Category(name, installed.filter { it.key in keys })
        }

        fun recent(installed: List<App>): Recent {
            val since = System.currentTimeMillis() - RECENT_WINDOW.inWholeMilliseconds
            return Recent(installed.filter { it.installedAt >= since })
        }
    }
}
