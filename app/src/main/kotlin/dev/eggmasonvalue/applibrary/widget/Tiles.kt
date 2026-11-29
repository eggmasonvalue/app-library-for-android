package dev.eggmasonvalue.applibrary.widget

import android.app.PendingIntent
import android.content.Context
import androidx.compose.remote.creation.compose.action.PendingIntentAction
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteImage
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.layout.RemoteText
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.alpha
import androidx.compose.remote.creation.compose.modifier.background
import androidx.compose.remote.creation.compose.modifier.clickable
import androidx.compose.remote.creation.compose.modifier.clip
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.fillMaxWidth
import androidx.compose.remote.creation.compose.modifier.height
import androidx.compose.remote.creation.compose.modifier.padding
import androidx.compose.remote.creation.compose.modifier.size
import androidx.compose.remote.creation.compose.shapes.RemoteRoundedCornerShape
import androidx.compose.remote.creation.compose.state.RemoteColor
import androidx.compose.remote.creation.compose.state.RemoteImageBitmap
import androidx.compose.remote.creation.compose.state.createThemedRemoteColor
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rf
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.remote.creation.compose.state.rsp
import androidx.compose.remote.creation.compose.text.RemoteFontFamily
import androidx.compose.remote.creation.compose.text.RemoteFontWeight
import androidx.compose.remote.creation.compose.text.RemoteTextAlign
import androidx.compose.remote.creation.compose.text.RemoteTextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.Icons
import dev.eggmasonvalue.applibrary.ui.GLASS_TINT
import dev.eggmasonvalue.applibrary.ui.SystemFonts
import dev.eggmasonvalue.applibrary.ui.wallpaperWantsDarkText

/** Folder preview icons ÷ folder tile size. */
const val MINI_SCALE = 0.36f

/** What fills the slots: [shown] apps, then a folder of the rest. Bitmap sizes in px. */
class Plan(
    val shown: List<App>,
    val folder: List<App>,
    val iconPx: Int,
    val miniPx: Int,
) {
    /** Icons this plan draws, to load before composing. */
    val icons get() = shown.map { it to iconPx } + folder.take(4).map { it to miniPx }

    companion object {
        fun of(
            apps: List<App>,
            slots: Int,
            iconPx: Int,
            folderPx: Float,
        ): Plan {
            val fits = apps.size <= slots
            return Plan(
                if (fits) apps else apps.take(slots - 1),
                if (fits) emptyList() else apps.drop(slots - 1),
                iconPx,
                (folderPx * MINI_SCALE).toInt(),
            )
        }
    }
}

/** Remote Compose content for one widget. Icons must already be in [Icons]' memory cache. */
class Tile(
    private val context: Context,
    private val density: Float,
    private val openFolder: () -> PendingIntent,
) {
    private fun dp(px: Float) = px / density

    /** Icons exactly where Pixel puts home icons: same cells, gaps and visible size. */
    @Composable
    fun Grid(
        p: Placement,
        title: String?,
        plan: Plan,
    ) {
        RemoteBox(modifier = RemoteModifier.fillMaxSize()) {
            RemoteColumn(verticalArrangement = RemoteArrangement.spacedBy(dp(p.gapY).rdp)) {
                repeat(p.rows) { r ->
                    RemoteRow(horizontalArrangement = RemoteArrangement.spacedBy(dp(p.gapX).rdp)) {
                        repeat(p.cols) { c ->
                            RemoteBox(
                                modifier = RemoteModifier.size(dp(p.cellW).rdp, dp(p.cellH).rdp),
                                contentAlignment = RemoteAlignment.Center,
                            ) {
                                Slot(
                                    r * p.cols + c,
                                    plan,
                                    dp(p.iconPx),
                                    folderDp = dp(p.iconPx * FOLDER_SCALE),
                                    folderColor = themed(SURFACE_HIGH),
                                )
                            }
                        }
                    }
                }
            }
            if (title != null) FloatingName(title, slackDp = dp((p.cellH - p.iconPx) / 2))
        }
    }

    /** The category name centred in the gap above the first row, coloured for the wallpaper. */
    @Composable
    private fun FloatingName(
        title: String,
        slackDp: Float,
    ) {
        RemoteBox(
            modifier = RemoteModifier.fillMaxWidth().height(slackDp.rdp),
            contentAlignment = RemoteAlignment.Center,
        ) {
            val color = if (context.wallpaperWantsDarkText()) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            RemoteText(
                title.rs,
                color = RemoteColor(color),
                fontFamily = RemoteFontFamily.Named(SystemFonts.headlineMedium),
                fontSize = (slackDp * 0.62f).coerceIn(10f, 15f).rsp,
                fontWeight = RemoteFontWeight.SemiBold,
                maxLines = 1,
                overflow = RemoteTextOverflow.Ellipsis,
            )
        }
    }

    /** Free-form card: title and count pill above the card's own grid of [CardLayout]. */
    @Composable
    fun Card(
        c: CardLayout,
        title: String,
        total: Int,
        plan: Plan,
    ) {
        CardFrame(c.pad, c.bottomPad) {
            RemoteRow(modifier = RemoteModifier.fillMaxWidth(), verticalAlignment = RemoteAlignment.CenterVertically) {
                RemoteText(
                    title.rs,
                    modifier = RemoteModifier.weight(1f.rf),
                    color = themed(PRIMARY),
                    fontFamily = RemoteFontFamily.Named(SystemFonts.headlineMedium),
                    fontSize = TITLE_SP.rsp,
                    fontWeight = RemoteFontWeight.SemiBold,
                    maxLines = c.titleLines,
                    overflow = RemoteTextOverflow.Ellipsis,
                )
                if (c.showCount) {
                    RemoteBox(
                        modifier =
                            RemoteModifier
                                .clip(RemoteRoundedCornerShape(10.rdp))
                                .background(themed(SECONDARY_CONTAINER))
                                .padding(horizontal = 8.rdp, vertical = 2.rdp),
                    ) {
                        RemoteText(
                            "$total".rs,
                            color = themed(ON_SECONDARY_CONTAINER),
                            fontFamily = RemoteFontFamily.Named(SystemFonts.headlineMedium),
                            fontSize = COUNT_SP.rsp,
                            fontWeight = RemoteFontWeight.Bold,
                        )
                    }
                }
            }
            RemoteColumn(
                modifier = RemoteModifier.fillMaxWidth().padding(top = c.headerGap.rdp),
                verticalArrangement = RemoteArrangement.spacedBy(c.rowGap.rdp),
            ) {
                repeat(c.rows) { r ->
                    RemoteRow(
                        modifier = RemoteModifier.fillMaxWidth(),
                        horizontalArrangement = if (c.cols == 1) RemoteArrangement.Center else RemoteArrangement.SpaceBetween,
                    ) {
                        repeat(c.cols) { col ->
                            RemoteBox(modifier = RemoteModifier.size(c.icon.rdp), contentAlignment = RemoteAlignment.Center) {
                                Slot(r * c.cols + col, plan, c.icon, folderDp = c.icon, folderColor = themed(TERTIARY_CONTAINER))
                            }
                        }
                    }
                }
            }
        }
    }

    /** A card with one line of guidance; tapping it runs [action]. */
    @Composable
    fun Message(
        text: String,
        action: PendingIntent,
    ) {
        RemoteBox(
            modifier =
                RemoteModifier
                    .fillMaxSize()
                    .clip(RemoteRoundedCornerShape(cornerDp().rdp))
                    .clickable(PendingIntentAction({ action })),
        ) {
            Surface()
            RemoteBox(modifier = RemoteModifier.fillMaxSize().padding(16.rdp), contentAlignment = RemoteAlignment.Center) {
                RemoteText(
                    text.rs,
                    color = themed(ON_SURFACE_VARIANT),
                    fontFamily = RemoteFontFamily.Named(SystemFonts.body),
                    fontSize = 14.rsp,
                    textAlign = RemoteTextAlign.Center,
                )
            }
        }
    }

    @Composable
    private fun CardFrame(
        pad: Float,
        bottomPad: Float,
        content: @Composable () -> Unit,
    ) {
        RemoteBox(modifier = RemoteModifier.fillMaxSize().clip(RemoteRoundedCornerShape(cornerDp().rdp))) {
            Surface()
            RemoteColumn(
                modifier =
                    RemoteModifier
                        .fillMaxSize()
                        .padding(start = pad.rdp, top = pad.rdp, end = pad.rdp, bottom = bottomPad.rdp),
            ) { content() }
        }
    }

    /**
     * The card's see-through background, its own layer because alpha on a themed colour loses the
     * theme.
     */
    @Composable
    private fun Surface() = RemoteBox(modifier = RemoteModifier.fillMaxSize().alpha(GLASS_TINT.rf).background(themed(SURFACE)))

    private fun cornerDp() = dp(context.resources.getDimension(android.R.dimen.system_app_widget_background_radius))

    /** Slot [i]: an app, the folder, or nothing. Icons are [boundsDp] boxes. */
    @Composable
    private fun Slot(
        i: Int,
        plan: Plan,
        boundsDp: Float,
        folderDp: Float,
        folderColor: RemoteColor,
    ) {
        when {
            i < plan.shown.size -> {
                val app = plan.shown[i]
                RemoteBox(
                    modifier = RemoteModifier.size(boundsDp.rdp).clickable(PendingIntentAction({ launchIntent(context, app) })),
                    contentAlignment = RemoteAlignment.Center,
                ) { Icon(app, plan.iconPx) }
            }

            i == plan.shown.size && plan.folder.isNotEmpty() -> {
                RemoteColumn(
                    modifier =
                        RemoteModifier
                            .size(folderDp.rdp)
                            .clip(RemoteRoundedCornerShape((folderDp * 0.3f).rdp))
                            .background(folderColor)
                            .clickable(PendingIntentAction({ openFolder() })),
                    verticalArrangement = RemoteArrangement.SpaceEvenly,
                    horizontalAlignment = RemoteAlignment.CenterHorizontally,
                ) {
                    plan.folder.take(4).chunked(2).forEach { pair ->
                        RemoteRow(modifier = RemoteModifier.fillMaxWidth(), horizontalArrangement = RemoteArrangement.SpaceEvenly) {
                            pair.forEach { Icon(it, plan.miniPx) }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Icon(
        app: App,
        px: Int,
    ) = RemoteImage(
        bitmap = RemoteImageBitmap(Icons.get(context, app, px).asImageBitmap()),
        contentDescription = app.label.rs,
        modifier = RemoteModifier.size(dp(px.toFloat()).rdp),
    )
}

/** A light/dark pair of system palette colours, so the launcher recolours them with the wallpaper. */
private class Role(
    val light: Int,
    val dark: Int,
)

private val SURFACE = Role(android.R.color.system_surface_container_light, android.R.color.system_surface_container_dark)
private val SURFACE_HIGH = Role(android.R.color.system_surface_container_high_light, android.R.color.system_surface_container_high_dark)
private val ON_SURFACE_VARIANT = Role(android.R.color.system_on_surface_variant_light, android.R.color.system_on_surface_variant_dark)
private val PRIMARY = Role(android.R.color.system_primary_light, android.R.color.system_primary_dark)
private val SECONDARY_CONTAINER =
    Role(android.R.color.system_secondary_container_light, android.R.color.system_secondary_container_dark)
private val ON_SECONDARY_CONTAINER =
    Role(android.R.color.system_on_secondary_container_light, android.R.color.system_on_secondary_container_dark)
private val TERTIARY_CONTAINER =
    Role(android.R.color.system_tertiary_container_light, android.R.color.system_tertiary_container_dark)

/** Fallbacks are required by Remote Compose but only used by hosts without a system palette. */
private fun themed(role: Role): RemoteColor = RemoteColor.createThemedRemoteColor(role.light, role.dark, Color.LightGray, Color.DarkGray)
