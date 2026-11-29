package dev.eggmasonvalue.applibrary.widget

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import dev.eggmasonvalue.applibrary.ui.SystemFonts
import kotlin.math.max
import kotlin.math.min

private const val ICON = 52f
private const val MIN_GAP = 12f
private const val PILL_PAD = 8f
private const val PILL_SPACING = 8f
const val TITLE_SP = 15f
const val COUNT_SP = 12f

/**
 * The card's own grid, in dp: home-sized icons, as many slots as fit, spare space spread across
 * the gaps. The title wins over the count pill and wraps only when that costs no row.
 */
data class CardLayout(
    val pad: Float,
    val bottomPad: Float,
    val titleLines: Int,
    val showCount: Boolean,
    val cols: Int,
    val rows: Int,
    val icon: Float,
    val headerGap: Float,
    val rowGap: Float,
) {
    val slots get() = cols * rows
}

fun cardLayout(
    context: Context,
    widthDp: Float,
    heightDp: Float,
    title: String,
    count: String,
): CardLayout {
    val tight = heightDp < 120f
    val pad = if (tight) 10f else 16f
    val minHeaderGap = if (tight) 4f else 12f
    val line = TITLE_SP * 4 / 3
    val inner = widthDp - 2 * pad
    val titleW = context.textWidthDp(title, TITLE_SP)
    val cols = max(1, ((inner + MIN_GAP) / (ICON + MIN_GAP)).toInt())

    fun gridHeight(lines: Int) = heightDp - 2 * pad - lines * line - minHeaderGap

    fun rowsFor(lines: Int) = ((gridHeight(lines) + MIN_GAP) / (ICON + MIN_GAP)).toInt()
    val lines = if (titleW > inner && rowsFor(2) >= 1 && rowsFor(2) == rowsFor(1)) 2 else 1
    val rows = max(1, rowsFor(lines))
    val gridH = gridHeight(lines)
    val icon = min(ICON, gridH).coerceAtLeast(40f)
    val share = max(0f, gridH - rows * icon - (rows - 1) * MIN_GAP) / (rows + 1)
    return CardLayout(
        pad = pad,
        bottomPad = pad + share,
        titleLines = lines,
        showCount = titleW + PILL_SPACING + context.textWidthDp(count, COUNT_SP) + 2 * PILL_PAD <= inner,
        cols = cols,
        rows = rows,
        icon = icon,
        headerGap = minHeaderGap + share,
        rowGap = MIN_GAP + share,
    )
}

private fun Context.textWidthDp(
    text: String,
    sp: Float,
): Float {
    val metrics = resources.displayMetrics
    val paint =
        Paint().apply {
            typeface = Typeface.create(Typeface.create(SystemFonts.headlineMedium, Typeface.NORMAL), 600, false)
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
        }
    return paint.measureText(text) / metrics.density
}
