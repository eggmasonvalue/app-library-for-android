@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.eggmasonvalue.applibrary.ui

import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.R
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.Icons
import dev.eggmasonvalue.applibrary.widget.Look
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import kotlin.math.roundToInt
import android.graphics.Outline as AndroidOutline

internal val PanelShape: Shape
    @Composable get() = MaterialTheme.shapes.extraLarge

internal val SheetShape: Shape
    @Composable get() = MaterialTheme.shapes.extraLarge.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize)

/** Progressive top/bottom edge blur for scrollable containers; stays completely sharp when content doesn't overflow. */
internal fun Modifier.progressiveScrollEdgeBlur(
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    maxBlur: Dp = 10.dp,
    edgeFraction: Float = 0.06f,
): Modifier =
    blur {
        val topBlur = if (canScrollBackward) maxBlur else 0.dp
        val bottomBlur = if (canScrollForward) maxBlur else 0.dp
        blurRadiusSpec =
            if (topBlur > 0.dp || bottomBlur > 0.dp) {
                BlurRadiusSpec.verticalGradient(
                    stops =
                        listOf(
                            BlurStop(0.00f, topBlur),
                            BlurStop(edgeFraction, 0.dp),
                            BlurStop(1f - edgeFraction, 0.dp),
                            BlurStop(1.00f, bottomBlur),
                        ),
                )
            } else {
                BlurRadiusSpec.uniform(0.dp)
            }
        edgeTreatment = BlurredEdgeTreatment.Unbounded
    }

/** Whether Android 17 QPR2 (SDK 37.2) in-window [RenderNode.setBackdropRenderEffect] is available. */
internal fun supportsBackdropBlur(): Boolean = Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2

/**
 * In-window frosted backdrop blur powered by Android 17 QPR2 (SDK 37.2)
 * [RenderNode.setBackdropRenderEffect], clipped to [shape]. No-op on Android 17.0/17.1.
 */
internal fun Modifier.frostedBackdrop(
    radius: Dp,
    shape: Shape,
): Modifier {
    if (!supportsBackdropBlur()) return this
    return composed {
        val node = remember { RenderNode("frosted_backdrop") }
        drawWithCache {
            val w = size.width.roundToInt().coerceAtLeast(1)
            val h = size.height.roundToInt().coerceAtLeast(1)
            val radiusPx = radius.toPx()
            node.setPosition(0, 0, w, h)
            val outline = AndroidOutline()
            when (val composeOutline = shape.createOutline(size, layoutDirection, this)) {
                is Outline.Rectangle -> {
                    outline.setRect(0, 0, w, h)
                }

                is Outline.Rounded -> {
                    val rr = composeOutline.roundRect
                    outline.setRoundRect(
                        rr.left.roundToInt(),
                        rr.top.roundToInt(),
                        rr.right.roundToInt(),
                        rr.bottom.roundToInt(),
                        rr.topLeftCornerRadius.x,
                    )
                }

                is Outline.Generic -> {
                    outline.setPath(composeOutline.path.asAndroidPath())
                }
            }
            node.setOutline(outline)
            node.clipToOutline = true
            if (Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2) {
                node.setBackdropRenderEffect(
                    if (radiusPx > 0f) {
                        RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
                    } else {
                        null
                    },
                )
            }
            node.beginRecording().also { node.endRecording() }
            onDrawBehind {
                val native = drawContext.canvas.nativeCanvas
                if (native.isHardwareAccelerated) {
                    native.drawRenderNode(node)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberFullSheetState(canDismiss: Boolean = true): SheetState {
    val dismiss by rememberUpdatedState(canDismiss)
    val confirm = remember { { value: SheetValue -> value != SheetValue.Hidden || dismiss } }
    return rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = confirm,
    )
}

@Composable
internal fun Symbol(
    @DrawableRes icon: Int,
    description: String? = null,
    modifier: Modifier = Modifier,
) = Icon(painterResource(icon), description, modifier)

@Composable
internal fun BackButton(
    onBack: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(onClick = onBack, enabled = enabled, shapes = IconButtonDefaults.shapes()) {
        Symbol(R.drawable.ic_arrow_back, "Back")
    }
}

/** The theme supplies expressive springs for both the small entrance and the crossfade. */
@Composable
internal fun <T> expressiveTransition(): AnimatedContentTransitionScope<T>.() -> ContentTransform {
    val motion = MaterialTheme.motionScheme
    val offset = with(LocalDensity.current) { 12.dp.roundToPx() }
    return {
        (fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.fastSpatialSpec()) { offset }) togetherWith
            fadeOut(motion.fastEffectsSpec())
    }
}

@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, modifier, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun SheetHeading(
    label: String,
    title: String,
    subtitle: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(label)
        Text(title, style = MaterialTheme.typography.headlineMediumEmphasized)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
internal fun StatusPill(
    text: String,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun NoticeCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    actions: (@Composable FlowRowScope.() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = PanelShape,
        color = if (error) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (error) colors.onErrorContainer else colors.onSecondaryContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(message, style = MaterialTheme.typography.bodyMedium)
            if (actions != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
            }
        }
    }
}

@Composable
internal fun SheetActionFooter(content: @Composable FlowRowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

internal fun appCount(count: Int) = if (count == 1) "1 app" else "$count apps"

internal fun percentage(value: Double): String = NumberFormat.getPercentInstance().format(value)

/** The three widget looks as one connected button group. */
@Composable
fun LookPicker(
    selected: Look,
    onSelect: (Look) -> Unit,
    modifier: Modifier = Modifier,
) {
    ConnectedChoiceRow(Look.entries, selected, onSelect, Look::label, modifier)
}

@Composable
internal fun <T> ConnectedChoiceRow(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val horizontalPadding = 4.dp
    ButtonGroup(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
        overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(it, enabled = enabled) },
    ) {
        options.forEachIndexed { index, option ->
            val checked = option == selected
            val optionLabel = label(option)
            val choiceSemantics =
                Modifier.semantics {
                    role = Role.RadioButton
                    this.selected = checked
                }
            customItem(
                buttonGroupContent = {
                    val interaction = remember { MutableInteractionSource() }
                    ToggleButton(
                        checked = checked,
                        onCheckedChange = { onSelect(option) },
                        modifier = choiceSemantics.weight(1f).animateWidth(interaction, compressionLimit = horizontalPadding),
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 8.dp),
                        interactionSource = interaction,
                        shapes =
                            when (index) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                    ) {
                        Text(
                            optionLabel,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                menuContent = { menu ->
                    DropdownMenuItem(
                        text = { Text(optionLabel) },
                        modifier = choiceSemantics,
                        enabled = enabled,
                        leadingIcon = { RadioButton(selected = checked, onClick = null, enabled = enabled) },
                        onClick = {
                            menu.dismiss()
                            onSelect(option)
                        },
                    )
                },
            )
        }
    }
}

/** An app icon from the shared cache, with a placeholder until it loads. */
@Composable
fun AppIcon(
    app: App,
    size: Dp,
    description: String? = app.label,
) {
    val context = LocalContext.current
    val px = (size.value * context.resources.displayMetrics.density).roundToInt()
    val bitmap: Bitmap? by produceState<Bitmap?>(null, app, px) {
        value = withContext(Dispatchers.IO) { Icons.get(context, app, px) }
    }
    val b = bitmap
    if (b != null) {
        Image(b.asImageBitmap(), description, Modifier.size(size))
    } else {
        Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape))
    }
}
