package dev.eggmasonvalue.applibrary.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.widget.RemoteViews
import androidx.compose.remote.core.RcProfiles
import androidx.compose.remote.creation.RemoteComposeWriterAndroid
import androidx.compose.remote.creation.compose.action.PendingIntentAction
import androidx.compose.remote.creation.compose.capture.captureSingleRemoteDocument
import androidx.compose.remote.creation.platform.AndroidxRcPlatformServices
import androidx.compose.remote.creation.profile.Profile
import dev.eggmasonvalue.applibrary.appLibrary
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.Icons
import dev.eggmasonvalue.applibrary.apps.hasUsageAccess
import dev.eggmasonvalue.applibrary.apps.installedApps
import dev.eggmasonvalue.applibrary.apps.usageScores
import dev.eggmasonvalue.applibrary.library.Library
import dev.eggmasonvalue.applibrary.ui.ConfigureActivity
import dev.eggmasonvalue.applibrary.ui.FolderActivity
import dev.eggmasonvalue.applibrary.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val TAG = "AppLibrary"

/** Redraws on the host's update tick (every 30 min, see the widget XML in `res/xml`), on resize, and on removal. */
abstract class TileWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) = Widgets.draw(context, ids, goAsync())

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        newOptions: Bundle,
    ) = Widgets.draw(context, intArrayOf(id), goAsync())

    override fun onDeleted(
        context: Context,
        ids: IntArray,
    ) = WidgetSpecs.remove(context, ids)
}

class CategoryWidget : TileWidget()

class RecentWidget : TileWidget()

/** Receives the id of a widget pinned from our app and stores the setup chosen there. */
class PinReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        WidgetSpecs.put(context, id, WidgetSpec(Look.valueOf(intent.getStringExtra(EXTRA_LOOK)!!), intent.getStringExtra(EXTRA_CATEGORY)))
        Widgets.draw(context, intArrayOf(id), goAsync())
    }

    companion object {
        const val EXTRA_LOOK = "look"
        const val EXTRA_CATEGORY = "category"
    }
}

/** A removed app must leave every widget at once; its icon would launch nothing. */
class PackageRemovedReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) = Widgets.draw(context, Widgets.ids(context), goAsync())
}

object Widgets {
    private val scope = MainScope()

    fun ids(context: Context): IntArray {
        val manager = AppWidgetManager.getInstance(context)
        return listOf(CategoryWidget::class.java, RecentWidget::class.java)
            .flatMap { manager.getAppWidgetIds(ComponentName(context, it)).toList() }
            .toIntArray()
    }

    /** Redraws [ids] off the caller's frame; a receiver passes its [pending] result to stay alive meanwhile. */
    fun draw(
        context: Context,
        ids: IntArray = ids(context),
        pending: BroadcastReceiver.PendingResult? = null,
    ) {
        scope.launch {
            try {
                drawNow(context, ids)
            } finally {
                pending?.finish()
            }
        }
    }

    /** Asks the launcher to add a widget with [spec]; [PinReceiver] stores it once placed. */
    fun pin(
        context: Context,
        spec: WidgetSpec,
    ): Boolean {
        val provider = ComponentName(context, if (spec.category == null) RecentWidget::class.java else CategoryWidget::class.java)
        val callback =
            PendingIntent.getBroadcast(
                context,
                spec.hashCode(),
                Intent(context, PinReceiver::class.java)
                    .putExtra(PinReceiver.EXTRA_LOOK, spec.look.name)
                    .putExtra(PinReceiver.EXTRA_CATEGORY, spec.category),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        return AppWidgetManager.getInstance(context).requestPinAppWidget(provider, null, callback)
    }

    /** The setup of widget [id]; Recently Added works without one. */
    fun spec(
        context: Context,
        id: Int,
    ): WidgetSpec? =
        WidgetSpecs.get(context, id)
            ?: WidgetSpec(Look.CARD, null).takeIf { isRecent(context, id) }

    fun isRecent(
        context: Context,
        id: Int,
    ) = AppWidgetManager
        .getInstance(context)
        .getAppWidgetInfo(id)
        ?.provider
        ?.className == RecentWidget::class.java.name

    /** Repoints any pinned widgets referencing [from] to [to] (used on folder rename). */
    fun rebindCategory(
        context: Context,
        from: String,
        to: String,
    ) {
        if (from == to) return
        ids(context).forEach { id ->
            val spec = WidgetSpecs.get(context, id) ?: return@forEach
            if (spec.category == from) WidgetSpecs.put(context, id, spec.copy(category = to))
        }
    }

    /** Number of pinned home-screen widgets currently bound to [category]. */
    fun widgetCount(
        context: Context,
        category: String,
    ): Int = ids(context).count { WidgetSpecs.get(context, it)?.category == category }

    /**
     * After a sort from scratch, points each widget whose automatic category vanished at the new
     * category sharing most of its apps, then redraws everything.
     */
    fun onLibraryChanged(
        context: Context,
        old: Library?,
        new: Library?,
    ) {
        if (old != null && new != null) {
            ids(context).forEach { id ->
                val spec = WidgetSpecs.get(context, id) ?: return@forEach
                val name = spec.category ?: return@forEach
                if (new[name] != null) return@forEach
                val before = old.categories.find { it.name == name }?.apps ?: return@forEach
                new.allCategories
                    .maxByOrNull { (it.apps intersect before).size }
                    ?.takeIf { (it.apps intersect before).isNotEmpty() }
                    ?.let { WidgetSpecs.put(context, id, spec.copy(category = it.name)) }
            }
        }
        draw(context)
    }

    /** What one widget draws: a note, or apps in one of the looks. */
    private sealed interface Body {
        val plan: Plan? get() = null

        class Note(
            val text: String,
            val action: PendingIntent,
        ) : Body

        class Card(
            val layout: CardLayout,
            val title: String,
            val total: Int,
            override val plan: Plan,
        ) : Body

        class Grid(
            val placement: Placement,
            val title: String?,
            override val plan: Plan,
        ) : Body
    }

    private class World(
        val installed: List<App>,
        val usage: Map<String, Double>,
        val library: Library?,
    )

    private suspend fun drawNow(
        context: Context,
        ids: IntArray,
    ) {
        if (ids.isEmpty()) return
        val world =
            withContext(Dispatchers.IO) {
                val installed = context.installedApps()
                val usage = context.usageScores(installed)
                Log.i(TAG, "widgets draw: ${ids.size} ids, usageAccess=${context.hasUsageAccess()}, scored=${usage.size}")
                World(installed, usage, context.appLibrary.store.state.value)
            }
        ids.forEach { id ->
            runCatching { drawOne(context, world, id) }.onFailure { Log.e(TAG, "widget $id draw failed", it) }
        }
    }

    private suspend fun drawOne(
        context: Context,
        world: World,
        id: Int,
    ) {
        val t = SystemClock.elapsedRealtime()
        val manager = AppWidgetManager.getInstance(context)
        val density = context.resources.displayMetrics.density
        val size = manager.getAppWidgetOptions(id).portraitSizePx(density)
        val spec = spec(context, id)
        val section = spec?.let { Section.of(it, world.installed, world.library) }
        val body =
            when {
                spec == null -> {
                    Body.Note("Tap to choose a category", configureIntent(context, id))
                }

                section == null && world.library == null -> {
                    Body.Note("Open App Library to sort your apps", openAppIntent(context))
                }

                section == null -> {
                    Body.Note("This category is gone. Tap to choose another.", configureIntent(context, id))
                }

                section.apps.isEmpty() -> {
                    Body.Note(
                        if (section is Section.Recent) "Nothing installed in the last 30 days" else "No apps left here",
                        openAppIntent(context),
                    )
                }

                spec.look == Look.CARD -> {
                    val c = cardLayout(context, size.width / density, size.height / density, section.title, "${section.apps.size}")
                    val px = c.icon * density
                    Body.Card(c, section.title, section.apps.size, Plan.of(section.tiles(world.usage), c.slots, px.roundToInt(), px))
                }

                else -> {
                    val g = place(size)
                    val plan =
                        Plan.of(
                            section.tiles(world.usage),
                            g.cols * g.rows,
                            (g.iconPx * ICON_SHAPE_SCALE).roundToInt(),
                            g.iconPx * FOLDER_SCALE,
                        )
                    Body.Grid(g, section.title.takeIf { spec.look == Look.NAMED }, plan)
                }
            }
        val plan = body.plan
        plan?.let { p -> withContext(Dispatchers.IO) { p.icons.forEach { (app, px) -> Icons.get(context, app, px) } } }
        val tile = Tile(context, density) { folderIntent(context, id) }
        val doc =
            captureSingleRemoteDocument(context = context, profile = profile()) {
                when (body) {
                    is Body.Note -> tile.Message(body.text, body.action)
                    is Body.Card -> tile.Card(body.layout, body.title, body.total, body.plan)
                    is Body.Grid -> tile.Grid(body.placement, body.title, body.plan)
                }
            }
        val views = RemoteViews(RemoteViews.DrawInstructions.Builder(listOf(doc.bytes)).build())
        doc.pendingIntents.forEach { index, pi -> views.setOnClickPendingIntent(PendingIntentAction.FIRST_ACTION_ID + index, pi) }
        manager.updateAppWidget(id, views)
        Log.i(
            TAG,
            "widget $id ${spec?.look} '${section?.title}': ${size.width.roundToInt()}x${size.height.roundToInt()}px, " +
                "${plan?.shown?.size} apps + folder(${plan?.folder?.size}), ${doc.bytes.size} B, ${SystemClock.elapsedRealtime() - t} ms",
        )
    }

    /** Version 7 widget profile with a writer that supports PendingIntent actions (see DECISIONS). */
    private fun profile() =
        Profile(7, RcProfiles.PROFILE_WIDGETS, AndroidxRcPlatformServices()) { info, profile, callback ->
            RemoteComposeWriterAndroid(info, null, profile, callback)
        }
}

fun launchIntent(
    context: Context,
    app: App,
): PendingIntent =
    PendingIntent.getActivity(
        context,
        0,
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

private fun folderIntent(
    context: Context,
    id: Int,
): PendingIntent =
    PendingIntent.getActivity(
        context,
        id,
        Intent(context, FolderActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

private fun configureIntent(
    context: Context,
    id: Int,
): PendingIntent =
    PendingIntent.getActivity(
        context,
        id,
        Intent(context, ConfigureActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

private fun openAppIntent(context: Context): PendingIntent =
    PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )
