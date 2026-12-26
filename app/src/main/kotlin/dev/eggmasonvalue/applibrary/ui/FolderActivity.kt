package dev.eggmasonvalue.applibrary.ui

import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.isCrossWindowBlurEnabled
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.appLibrary
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.Icons
import dev.eggmasonvalue.applibrary.apps.installedApps
import dev.eggmasonvalue.applibrary.apps.launch
import dev.eggmasonvalue.applibrary.apps.recordAppLaunch
import dev.eggmasonvalue.applibrary.widget.Section
import dev.eggmasonvalue.applibrary.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

private const val COLUMNS = 4

/** Panel icon size; also what [MainActivity] warms the icon cache with. */
const val PANEL_ICON_DP = 52
private const val ROW_DP = 88
private const val HEADER_DP = 68
private const val BOTTOM_DP = 16

/** Four and a half rows: the half row shows there is more to scroll. */
private const val MAX_ROWS = 4.5f
private const val MARGIN_DP = 16
private const val CORNER_DP = 36

/** Frosted glass: blur only what is under the panel, as Pixel's long-press menu does. */
private const val BLUR_PX = 120
private const val FALLBACK_SOLID_TINT = 0.94f
private const val EXIT_ANIMATION_MS = 140L

private const val PANEL_RIM_AGSL = """
    uniform float2 resolution;
    layout(color) uniform half4 topColor;
    layout(color) uniform half4 bottomColor;
    half4 main(float2 coord) {
        float2 uv = coord / max(resolution, float2(1.0));
        float diag = clamp(uv.x * 0.35 + uv.y * 0.65, 0.0, 1.0);
        return mix(topColor, bottomColor, half(diag));
    }
"""

/** The folder panel: every app of one widget's section in a floating frosted window. */
class FolderActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val t0 = SystemClock.elapsedRealtime()
        super.onCreate(savedInstanceState)
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val section =
            Widgets.spec(this, id)?.let { Section.of(it, installedApps(), appLibrary.store.state.value) }
                ?: return finish()
        val apps = section.panel
        val d = resources.displayMetrics.density
        val rows = ceil(apps.size / COLUMNS.toFloat())
        val heightDp = HEADER_DP + min(MAX_ROWS, rows) * ROW_DP + BOTTOM_DP
        setContent {
            AppTheme {
                val blurEnabled = LocalWindowInfo.current.isCrossWindowBlurEnabled
                val tintColor =
                    MaterialTheme.colorScheme.surfaceContainer.copy(
                        alpha = if (blurEnabled) GLASS_TINT else FALLBACK_SOLID_TINT,
                    )
                LaunchedEffect(blurEnabled, tintColor) {
                    applyPanelWindowGlass(blurEnabled, tintColor.toArgb(), d)
                }

                var visible by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { visible = true }

                fun dismissWithSpring() {
                    visible = false
                    window.decorView.postDelayed({ finish() }, EXIT_ANIMATION_MS)
                }

                BackHandler(onBack = ::dismissWithSpring)

                CapturedAnimatedVisibility(
                    visible = visible,
                    enter =
                        fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                            scaleIn(
                                initialScale = 0.92f,
                                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            ),
                    exit =
                        fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                            scaleOut(
                                targetScale = 0.94f,
                                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            ),
                ) {
                    Folder(section.title, apps, t0) { app ->
                        recordAppLaunch(app.key)
                        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) Widgets.draw(this, intArrayOf(id))
                        launch(app)
                        finish()
                    }
                }
            }
        }
        // A floating window resets its size, and blur needs the decor view: configure after setContent.
        window.apply {
            setLayout(resources.displayMetrics.widthPixels - (2 * MARGIN_DP * d).roundToInt(), (heightDp * d).roundToInt())
            setGravity(Gravity.CENTER)
        }
    }

    private fun applyPanelWindowGlass(
        blurEnabled: Boolean,
        tintArgb: Int,
        density: Float,
    ) {
        window.apply {
            setBackgroundBlurRadius(if (blurEnabled) BLUR_PX else 0)
            setBackgroundDrawable(
                GradientDrawable().apply {
                    cornerRadius = CORNER_DP * density
                    setColor(tintArgb)
                },
            )
        }
    }
}

@Composable
private fun Folder(
    title: String,
    apps: List<App>,
    t0: Long,
    onLaunch: (App) -> Unit,
) {
    val context = LocalContext.current
    val px = (PANEL_ICON_DP * context.resources.displayMetrics.density).roundToInt()
    val icons: Map<App, Bitmap> by produceState(emptyMap()) {
        value = withContext(Dispatchers.IO) { apps.associateWith { Icons.get(context, it, px) } }
        Log.i("AppLibrary", "panel '$title': ${apps.size} icons ready ${SystemClock.elapsedRealtime() - t0} ms after onCreate")
    }
    val panelShape = remember { RoundedCornerShape(CORNER_DP.dp) }
    val rimTop = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val rimBottom = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val rimBrush =
        remember(rimTop, rimBottom) {
            object : ShaderBrush() {
                override fun createShader(size: Size): Shader =
                    RuntimeShader(PANEL_RIM_AGSL).apply {
                        setFloatUniform("resolution", size.width, size.height)
                        setColorUniform("topColor", rimTop.toArgb())
                        setColorUniform("bottomColor", rimBottom.toArgb())
                    }
            }
        }
    val gridState = rememberLazyGridState()
    val tileShape = MaterialTheme.shapes.large
    Column(
        Modifier
            .fillMaxSize()
            .border(1.dp, rimBrush, panelShape)
            .padding(top = 22.dp, bottom = BOTTOM_DP.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 24.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(14.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            state = gridState,
            modifier =
                Modifier
                    .padding(horizontal = 8.dp)
                    .blur {
                        val topBlur = if (gridState.canScrollBackward) 10.dp else 0.dp
                        val bottomBlur = if (gridState.canScrollForward) 10.dp else 0.dp
                        blurRadiusSpec =
                            if (topBlur > 0.dp || bottomBlur > 0.dp) {
                                BlurRadiusSpec.verticalGradient(
                                    stops =
                                        listOf(
                                            BlurStop(0.00f, topBlur),
                                            BlurStop(0.09f, 0.dp),
                                            BlurStop(0.91f, 0.dp),
                                            BlurStop(1.00f, bottomBlur),
                                        ),
                                )
                            } else {
                                BlurRadiusSpec.uniform(0.dp)
                            }
                        edgeTreatment = BlurredEdgeTreatment.Unbounded
                    },
        ) {
            items(apps, key = { it.key }) { app ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier =
                        Modifier
                            .size(width = 80.dp, height = ROW_DP.dp)
                            .clip(tileShape)
                            .clickable { onLaunch(app) }
                            .padding(top = 6.dp),
                ) {
                    val bitmap = icons[app]
                    if (bitmap != null) {
                        Image(bitmap.asImageBitmap(), app.label, Modifier.size(PANEL_ICON_DP.dp))
                    } else {
                        Box(Modifier.size(PANEL_ICON_DP.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape))
                    }
                    Text(
                        app.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp),
                    )
                }
            }
        }
    }
}
