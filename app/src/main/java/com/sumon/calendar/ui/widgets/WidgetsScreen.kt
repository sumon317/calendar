package com.sumon.calendar.ui.widgets

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sumon.calendar.R
import com.sumon.calendar.widget.CalendarWidgetRegistry
import com.sumon.calendar.widget.WidgetConfig
import com.sumon.calendar.widget.WidgetConfigActivity
import com.sumon.calendar.widget.WidgetKind
import com.sumon.calendar.widget.WidgetPreview
import com.sumon.calendar.widget.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A widget the user has already placed, with its stored settings. */
private data class PlacedWidget(val appWidgetId: Int, val kind: WidgetKind, val config: WidgetConfig)

private suspend fun loadPlaced(context: Context): List<PlacedWidget> = withContext(Dispatchers.IO) {
    val manager = GlanceAppWidgetManager(context)
    CalendarWidgetRegistry.entries.flatMap { entry ->
        CalendarWidgetRegistry.placedWidgetIds(context, entry).map { id ->
            val config = runCatching {
                val glanceId = manager.getGlanceIdBy(id)
                WidgetConfig.fromPrefs(getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId))
            }.getOrDefault(WidgetConfig())
            PlacedWidget(id, entry.kind, config)
        }
    }
}

/**
 * Settings → Widgets & tiles: every widget with a live preview, a way to add
 * it to the home screen, and the widgets already placed with their settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var placed by remember { mutableStateOf<List<PlacedWidget>>(emptyList()) }
    val canPin = remember { CalendarWidgetRegistry.canRequestPin(context) }
    val unsupported = stringResource(R.string.widget_add_unsupported)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) scope.launch { placed = loadPlaced(context) }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.widgets_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "intro") {
                Text(
                    text = stringResource(R.string.widgets_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            items(CalendarWidgetRegistry.entries, key = { it.kind.key }) { entry ->
                val title = stringResource(entry.titleRes)
                val mine = placed.filter { it.kind == entry.kind }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = stringResource(entry.descriptionRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.widget_size_format, entry.columns, entry.rows),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        val previewHeight = (entry.rows * 52).dp.coerceAtMost(220.dp)
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            WidgetPreview(
                                kind = entry.kind,
                                config = WidgetConfig(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(previewHeight),
                                size = DpSize(maxWidth, previewHeight),
                            )
                        }

                        if (canPin) {
                            Button(
                                onClick = {
                                    if (!CalendarWidgetRegistry.requestPin(context, entry)) {
                                        scope.launch { snackbarHostState.showSnackbar(unsupported) }
                                    }
                                },
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.widget_add_to_home))
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.widget_add_unsupported),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (mine.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.widget_placed),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            mine.forEachIndexed { index, widget ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.widget_instance, index + 1),
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                        Text(
                                            text = configSummary(widget.config),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    TextButton(onClick = { context.startActivity(WidgetConfigActivity.intent(context, widget.appWidgetId)) }) {
                                        Icon(Icons.Default.Tune, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.widget_edit))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "tile") { TileCard(snackbarHostState) }
        }
    }
}

@Composable
private fun configSummary(config: WidgetConfig): String = listOf(
    config.background.label(),
    config.theme.label(),
    config.textSize.label(),
).joinToString(" · ")

/** The "New event" Quick Settings tile, with a one-tap way to add it on Android 13+. */
@Composable
private fun TileCard(snackbarHostState: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.quick_settings_tile),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.tile_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Button(onClick = { requestQuickTile(context) { added -> scope.launch { snackbarHostState.showSnackbar(context.getString(if (added) R.string.tile_added else R.string.tile_not_added)) } } }) {
                    Text(stringResource(R.string.tile_add))
                }
            } else {
                Text(
                    text = stringResource(R.string.tile_add_manually),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Asks the system to offer the Quick Settings tile (Android 13+); the user still confirms. */
private fun requestQuickTile(context: Context, onResult: (Boolean) -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val manager = context.getSystemService(StatusBarManager::class.java) ?: return
    runCatching {
        manager.requestAddTileService(
            ComponentName(context, com.sumon.calendar.widget.QuickAddTileService::class.java),
            context.getString(R.string.quick_settings_tile),
            Icon.createWithResource(context, R.drawable.ic_widget_add),
            context.mainExecutor,
        ) { result -> onResult(result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) }
    }.onFailure { onResult(false) }
}

