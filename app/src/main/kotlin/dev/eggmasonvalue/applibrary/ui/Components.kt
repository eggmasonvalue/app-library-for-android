@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.eggmasonvalue.applibrary.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.Icons
import dev.eggmasonvalue.applibrary.apps.usageAccessSettings
import dev.eggmasonvalue.applibrary.widget.Look
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The three widget looks as one connected button group. */
@Composable
fun LookPicker(
    selected: Look,
    onSelect: (Look) -> Unit,
    modifier: Modifier = Modifier,
) {
    val looks = Look.entries
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        looks.forEachIndexed { i, look ->
            ToggleButton(
                checked = look == selected,
                onCheckedChange = { onSelect(look) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp),
                shapes =
                    when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        looks.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
            ) { Text(look.label, maxLines = 1) }
        }
    }
}

/** An app icon from the shared cache, with a placeholder until it loads. */
@Composable
fun AppIcon(
    app: App,
    size: Dp,
) {
    val context = LocalContext.current
    val px = (size.value * context.resources.displayMetrics.density).roundToInt()
    val bitmap: Bitmap? by produceState<Bitmap?>(null, app, px) {
        value = withContext(Dispatchers.IO) { Icons.get(context, app, px) }
    }
    val b = bitmap
    if (b != null) {
        Image(b.asImageBitmap(), app.label, Modifier.size(size))
    } else {
        Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape))
    }
}

@Composable
fun UsageAccessCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Put your most-used apps first", style = MaterialTheme.typography.titleMedium)
            Text(
                "Widgets order each category by how much you use its apps. That needs Usage access; " +
                    "until then they go A to Z.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = { context.startActivity(context.usageAccessSettings()) }) {
                Text("Allow Usage access")
            }
        }
    }
}
