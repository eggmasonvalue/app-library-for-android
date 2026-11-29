package dev.eggmasonvalue.applibrary.widget

import android.appwidget.AppWidgetManager
import android.os.Bundle
import android.util.SizeF
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One Pixel Launcher density, in px on the owner's Pixel 10 (420 dpi), read from
 * `dumpsys activity com.google.android.apps.nexuslauncher/.NexusLauncherActivity` → `WorkspaceProfile`.
 */
data class HomeGrid(
    val name: String,
    val cellW: Int,
    val cellH: Int,
    val gapX: Int,
    val gapY: Int,
    val icon: Int,
)

val HOME_GRIDS =
    listOf(
        HomeGrid("small", cellW = 165, cellH = 252, gapX = 39, gapY = 29, icon = 150),
        HomeGrid("medium", cellW = 216, cellH = 249, gapX = 39, gapY = 28, icon = 173),
        HomeGrid("large", cellW = 294, cellH = 415, gapX = 42, gapY = 42, icon = 236),
        HomeGrid("xl", cellW = 461, cellH = 551, gapX = 42, gapY = 42, icon = 415),
    )

/** Visible icon shape ÷ launcher icon bounds, measured on screen (136 px shape in 150 px bounds). */
const val ICON_SHAPE_SCALE = 136f / 150f

/** Folder preview bounds ÷ icon bounds (`folderIconSizePx` 138 ÷ `iconSizePx` 150). */
const val FOLDER_SCALE = 138f / 150f

/** A widget's place on the home grid, in px. [grid] is null when no density matched. */
data class Placement(
    val grid: HomeGrid?,
    val cols: Int,
    val rows: Int,
    val cellW: Float,
    val cellH: Float,
    val gapX: Float,
    val gapY: Float,
    val iconPx: Float,
)

/** Portrait size of the widget in px: the first entry of the host's size list. */
fun Bundle.portraitSizePx(density: Float): SizeF {
    val s =
        getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)?.firstOrNull()
            ?: SizeF(
                getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat(),
                getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat(),
            )
    return SizeF(s.width * density, s.height * density)
}

/**
 * Finds the density and span whose geometry reproduces [size] exactly; falls back to an even
 * split at the small grid's proportions when nothing matches (e.g. after a launcher update).
 */
fun place(size: SizeF): Placement {
    fun span(
        total: Float,
        cell: Int,
        gap: Int,
    ): Int? {
        val n = ((total + gap) / (cell + gap)).roundToInt()
        return n.takeIf { it >= 1 && abs(n * cell + (n - 1) * gap - total) < 1.5f }
    }
    for (g in HOME_GRIDS) {
        val cols = span(size.width, g.cellW, g.gapX) ?: continue
        val rows = span(size.height, g.cellH, g.gapY) ?: continue
        return Placement(g, cols, rows, g.cellW.toFloat(), g.cellH.toFloat(), g.gapX.toFloat(), g.gapY.toFloat(), g.icon.toFloat())
    }
    val s = HOME_GRIDS.first()
    val cols = ((size.width + s.gapX) / (s.cellW + s.gapX)).roundToInt().coerceAtLeast(1)
    val rows = ((size.height + s.gapY) / (s.cellH + s.gapY)).roundToInt().coerceAtLeast(1)
    val cellW = (size.width - (cols - 1) * s.gapX) / cols
    val cellH = (size.height - (rows - 1) * s.gapY) / rows
    return Placement(
        null,
        cols,
        rows,
        cellW,
        cellH,
        s.gapX.toFloat(),
        s.gapY.toFloat(),
        minOf(cellW * s.icon / s.cellW, cellH * s.icon / s.cellH),
    )
}
