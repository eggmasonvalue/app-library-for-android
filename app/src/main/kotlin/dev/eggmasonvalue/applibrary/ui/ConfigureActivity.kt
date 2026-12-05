@file:OptIn(ExperimentalMaterial3Api::class)

package dev.eggmasonvalue.applibrary.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.appLibrary
import dev.eggmasonvalue.applibrary.widget.Look
import dev.eggmasonvalue.applibrary.widget.WidgetSpec
import dev.eggmasonvalue.applibrary.widget.WidgetSpecs
import dev.eggmasonvalue.applibrary.widget.Widgets

/** Chooses a widget's category and look, when it is added from the picker and from its settings. */
class ConfigureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(Activity.RESULT_CANCELED, result)
        val recent = Widgets.isRecent(this, id)
        setContent {
            AppTheme {
                Configure(recent, Widgets.spec(this, id)) { spec ->
                    WidgetSpecs.put(this, id, spec)
                    Widgets.draw(this, intArrayOf(id))
                    setResult(Activity.RESULT_OK, result)
                    finish()
                }
            }
        }
    }
}

@Composable
private fun Configure(
    recent: Boolean,
    current: WidgetSpec?,
    onDone: (WidgetSpec) -> Unit,
) {
    val context = LocalContext.current
    val library by context.appLibrary.store.state
        .collectAsState()
    var look by remember { mutableStateOf(current?.look ?: if (recent) Look.CARD else Look.ICONS) }
    var category by remember { mutableStateOf(current?.category?.takeIf { library?.get(it) != null }) }
    Scaffold(
        topBar = { TopAppBar(title = { Text(if (recent) "Recently added" else "Category widget") }) },
        bottomBar = {
            Button(
                onClick = { onDone(WidgetSpec(look, if (recent) null else category)) },
                enabled = recent || category != null,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            ) { Text("Done") }
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(16.dp, padding.calculateTopPadding(), 16.dp, padding.calculateBottomPadding())) {
            item { Heading("Look") }
            item { LookPicker(look, { look = it }, Modifier.fillMaxWidth()) }
            if (!recent) {
                val categories = library?.categories.orEmpty()
                val userCategories = library?.userCategories.orEmpty()
                item { Heading("Categories") }
                if (categories.isEmpty() && userCategories.isEmpty()) {
                    item { Text("Open App Library and sort your apps first.", style = MaterialTheme.typography.bodyLarge) }
                }
                items(categories, key = { "automatic:${it.name}" }) { c ->
                    CategoryOption(c.name, c.apps.size, category == c.name) { category = c.name }
                }
                if (userCategories.isNotEmpty()) {
                    item { Heading("Your folders") }
                    items(userCategories, key = { "user:${it.name}" }) { c ->
                        CategoryOption(c.name, c.apps.size, category == c.name) { category = c.name }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryOption(
    name: String,
    size: Int,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text("$size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Heading(text: String) {
    Column(Modifier.padding(top = 24.dp, bottom = 12.dp)) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}
