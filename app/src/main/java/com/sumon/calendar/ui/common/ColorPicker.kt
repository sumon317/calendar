package com.sumon.calendar.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumon.calendar.R

private fun argb(hex: Long): Int = hex.toInt()

/** The preset swatches offered for events and calendars. */
val PresetColors: List<Color> = listOf(
    0xFFE57373, 0xFFBA68C8, 0xFF9575CD, 0xFF7986CB, 0xFF64B5F6, 0xFF4FC3F7, 0xFF4DB6AC,
    0xFF81C784, 0xFFAED581, 0xFFFFD54F, 0xFFFFB74D, 0xFFFF8A65, 0xFFA1887F, 0xFF90A4AE,
    0xFF546E7A, 0xFFEF5350, 0xFFEC407A, 0xFFAB47BC, 0xFF5C6BC0, 0xFF29B6F6, 0xFF26A69A,
    0xFF66BB6A, 0xFF9CCC65, 0xFFEFB43A, 0xFFFF7043, 0xFF8D6E63, 0xFF78909C,
).map { Color(argb(it)) }

/**
 * Colour chooser: presets, the user's recent colours, and a custom HSV panel.
 * [current] is an ARGB int; a non-null [noneLabel] adds a "no colour" option.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(
    title: String,
    current: Int?,
    recent: List<Int>,
    noneLabel: String? = null,
    onPickNone: () -> Unit = {},
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var customMode by rememberSaveable { mutableStateOf(false) }
    val screenHeight = LocalConfiguration.current.screenHeightDp
    val gridHeight = (screenHeight * 0.28f).dp.coerceIn(130.dp, 210.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            if (customMode) {
                CustomColorPicker(
                    initial = current ?: PresetColors.first().toArgb(),
                    onCancel = { customMode = false },
                    onPick = onPick,
                )
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (noneLabel != null) {
                        FilterChip(
                            selected = current == null,
                            onClick = onPickNone,
                            label = { Text(noneLabel) },
                            leadingIcon = if (current == null) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else {
                                null
                            },
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(44.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(gridHeight),
                    ) {
                        items(PresetColors) { color ->
                            Swatch(
                                color = color,
                                selected = current == color.toArgb(),
                                onClick = { onPick(color.toArgb()) },
                            )
                        }
                    }

                    val recentColors = recent.distinct().filter { it != 0 }.take(8)
                    if (recentColors.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.recent_colors),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            recentColors.forEach { colorInt ->
                                Swatch(
                                    color = Color(colorInt),
                                    selected = current == colorInt,
                                    onClick = { onPick(colorInt) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (customMode) customMode = false else onDismiss() }) {
                Text(if (customMode) stringResource(R.string.back) else stringResource(R.string.cancel))
            }
        },
        dismissButton = {
            if (!customMode) {
                TextButton(onClick = { customMode = true }) { Text(stringResource(R.string.custom_color)) }
            }
        },
    )
}

@Composable
private fun Swatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                },
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun CustomColorPicker(
    initial: Int,
    onCancel: () -> Unit,
    onPick: (Int) -> Unit,
) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var hue by rememberSaveable { mutableFloatStateOf(hsv[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(hsv[1]) }
    var value by rememberSaveable { mutableFloatStateOf(hsv[2]) }

    fun colorOf(h: Float, s: Float, v: Float): Color =
        Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colorOf(hue, saturation, value))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(stringResource(R.string.custom_color), fontWeight = FontWeight.SemiBold)
                Text(
                    text = "#%06X".format(colorOf(hue, saturation, value).toArgb() and 0xFFFFFF),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Saturation (x) × value (y) panel
        fun updatePanel(offset: Offset, width: Float, height: Float) {
            saturation = (offset.x / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            value = (1f - offset.y / height.coerceAtLeast(1f)).coerceIn(0f, 1f)
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset -> updatePanel(offset, size.width.toFloat(), size.height.toFloat()) }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset -> updatePanel(offset, size.width.toFloat(), size.height.toFloat()) },
                        onDrag = { change, _ ->
                            change.consume()
                            updatePanel(change.position, size.width.toFloat(), size.height.toFloat())
                        },
                    )
                },
        ) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, colorOf(hue, 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val cursor = Offset(saturation * size.width, (1f - value) * size.height)
            drawCircle(Color.White, radius = 9f, center = cursor, style = Stroke(width = 4f))
            drawCircle(Color.Black, radius = 4f, center = cursor)
        }

        GradientSlider(
            value = hue,
            range = 0f..360f,
            colors = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red),
            onValueChange = { hue = it },
        )
        GradientSlider(
            value = saturation,
            range = 0f..1f,
            colors = listOf(colorOf(hue, 0f, 1f), colorOf(hue, 1f, 1f)),
            onValueChange = { saturation = it },
        )
        GradientSlider(
            value = value,
            range = 0f..1f,
            colors = listOf(Color.Black, colorOf(hue, saturation, 1f)),
            onValueChange = { value = it },
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            TextButton(onClick = { onPick(colorOf(hue, saturation, value).toArgb()) }) {
                Text(stringResource(R.string.apply))
            }
        }
    }
}

private val ThumbSize = 28.dp

/** A slider whose track is a colour gradient; tap or drag anywhere on it to change the value. */
@Composable
fun GradientSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    colors: List<Color>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        val trackWidth = (maxWidth - ThumbSize).coerceAtLeast(1.dp)
        val span = range.endInclusive - range.start
        val fraction = if (span == 0f) 0f else ((value - range.start) / span).coerceIn(0f, 1f)

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .pointerInput(range) {
                    detectTapGestures { offset ->
                        val usable = (size.width - ThumbSize.toPx()).coerceAtLeast(1f)
                        onValueChange(valueAt(offset.x - ThumbSize.toPx() / 2f, usable, range))
                    }
                }
                .pointerInput(range) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val usable = (size.width - ThumbSize.toPx()).coerceAtLeast(1f)
                        onValueChange(valueAt(change.position.x - ThumbSize.toPx() / 2f, usable, range))
                    }
                },
        ) {
            drawRect(Brush.horizontalGradient(colors))
        }

        Box(
            modifier = Modifier
                .offset(x = trackWidth * fraction)
                .size(ThumbSize)
                .background(Color.White, CircleShape)
                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
        )
    }
}

private fun valueAt(x: Float, trackPx: Float, range: ClosedFloatingPointRange<Float>): Float {
    val span = range.endInclusive - range.start
    if (span == 0f) return range.start
    return (range.start + x / trackPx.coerceAtLeast(1f) * span).coerceIn(range.start, range.endInclusive)
}
