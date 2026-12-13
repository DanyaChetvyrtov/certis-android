package ru.digitalhustle.certis.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.digitalhustle.certis.R
import java.math.BigDecimal
import kotlin.math.roundToInt

internal data class ChartSeries(
    val label: String,
    val color: Color,
    val values: List<BigDecimal?>,
    val dashed: Boolean = false,
)

@Composable
internal fun FinancialPlot(
    labels: List<String>,
    series: List<ChartSeries>,
    stacked: Boolean,
    formatMoney: (BigDecimal) -> String,
    formatAxis: (BigDecimal) -> String,
) {
    if (labels.isEmpty()) return
    var selection by rememberSaveable(labels, series) { mutableIntStateOf(-1) }
    val chosen = selection.takeIf { it in labels.indices } ?: -1
    val peak = plotPeak(labels.size, series, stacked)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val marker = MaterialTheme.colorScheme.onSurfaceVariant

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                Modifier.height(164.dp).width(56.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(formatAxis(peak), style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatAxis(peak.divide(BigDecimal.valueOf(2))), style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("0", style = MaterialTheme.typography.labelSmall)
            }
            Column(Modifier.weight(1f)) {
                Canvas(
                    Modifier.fillMaxWidth().height(164.dp).pointerInput(labels.size, stacked) {
                        detectTapGestures { point ->
                            val fraction = (point.x / size.width).coerceIn(0f, 1f)
                            selection = if (stacked) (fraction * labels.size).toInt().coerceIn(labels.indices)
                            else (fraction * labels.lastIndex).roundToInt().coerceIn(labels.indices)
                        }
                    },
                ) {
                    val chart = PlotGeometry(size, labels.size, peak.toDouble())
                    for (step in 0..4) {
                        val y = size.height * step / 4f
                        drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                    }
                    if (chosen >= 0) {
                        val x = chart.x(chosen, stacked)
                        drawLine(marker.copy(alpha = 0.4f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                    }
                    if (stacked) drawBars(chart, series, chosen)
                    else series.forEach { drawSeries(chart, it, chosen) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(labels.first(), style = MaterialTheme.typography.labelSmall)
                    if (labels.size > 2) Text(labels[labels.size / 2], style = MaterialTheme.typography.labelSmall)
                    if (labels.size > 1) Text(labels.last(), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            series.filterNot(ChartSeries::dashed).forEach { line -> ChartKey(line.color, line.label) }
            if (series.any(ChartSeries::dashed)) {
                ChartKey(marker, stringResource(R.string.analytics_compare), dashed = true)
            }
        }
        if (chosen == -1) {
            TextButton(onClick = { selection = labels.lastIndex }) {
                Text(stringResource(R.string.analytics_plot_values))
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selection = chosen - 1 }, enabled = chosen > 0) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.analytics_previous_point))
                }
                Text(labels[chosen], style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = { selection = chosen + 1 }, enabled = chosen < labels.lastIndex) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, stringResource(R.string.analytics_next_point))
                }
            }
            series.forEach { line ->
                line.values.getOrNull(chosen)?.let { amount ->
                    ChartLegendRow(line.color, line.label, formatMoney(amount), dashed = line.dashed)
                }
            }
        }
    }
}

@Composable
private fun ChartKey(color: Color, label: String, dashed: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        ChartSwatch(color, dashed)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun ChartLegendRow(color: Color, label: String, value: String, dashed: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChartSwatch(color, dashed)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ChartSwatch(color: Color, dashed: Boolean) {
    if (dashed) {
        Canvas(Modifier.size(12.dp)) {
            drawLine(
                color, Offset(0f, center.y), Offset(size.width, center.y),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())),
            )
        }
    } else {
        Box(Modifier.size(9.dp).background(color, CircleShape))
    }
}

internal fun plotPeak(count: Int, series: List<ChartSeries>, stacked: Boolean): BigDecimal {
    val maximum = if (stacked) {
        (0 until count).maxOfOrNull { index ->
            series.fold(BigDecimal.ZERO) { total, line -> total + (line.values.getOrNull(index) ?: BigDecimal.ZERO) }
        }
    } else {
        series.flatMap { it.values }.filterNotNull().maxOrNull()
    }
    return maximum?.takeIf { it.signum() > 0 } ?: BigDecimal.ONE
}

private class PlotGeometry(val size: Size, val count: Int, private val peak: Double) {
    fun x(index: Int, bars: Boolean = false): Float = when {
        bars -> size.width * (index + 0.5f) / count
        count == 1 -> size.width / 2
        else -> size.width * index / (count - 1)
    }

    fun y(amount: BigDecimal): Float = size.height * (1f - (amount.toDouble() / peak).toFloat().coerceIn(0f, 1f))
}

private fun DrawScope.drawBars(chart: PlotGeometry, series: List<ChartSeries>, chosen: Int) {
    val width = (size.width / chart.count * 0.64f).coerceAtMost(42.dp.toPx())
    repeat(chart.count) { index ->
        var total = BigDecimal.ZERO
        series.forEach { segment ->
            val amount = segment.values.getOrNull(index) ?: BigDecimal.ZERO
            if (amount.signum() > 0) {
                val bottom = chart.y(total)
                total += amount
                val top = chart.y(total)
                drawRect(
                    color = segment.color,
                    topLeft = Offset(chart.x(index, bars = true) - width / 2, top),
                    size = Size(width, bottom - top),
                    alpha = if (chosen < 0 || index == chosen) 1f else 0.72f,
                )
            }
        }
    }
}

private fun DrawScope.drawSeries(chart: PlotGeometry, series: ChartSeries, chosen: Int) {
    val points = series.values.take(chart.count).mapIndexed { index, amount ->
        amount?.let { Offset(chart.x(index), chart.y(it)) }
    }
    val dash = if (series.dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
    val segments = mutableListOf<MutableList<Offset>>()
    var segment: MutableList<Offset>? = null
    points.forEach { point ->
        if (point == null) {
            segment = null
        } else {
            val current = segment ?: mutableListOf<Offset>().also {
                segments += it
                segment = it
            }
            current += point
        }
    }

    segments.forEach { line ->
        if (line.size == 1) {
            drawCircle(series.color, 3.dp.toPx(), line.first())
        } else {
            val path = Path().apply {
                moveTo(line.first().x, line.first().y)
                line.drop(1).forEach { lineTo(it.x, it.y) }
            }
            if (!series.dashed) {
                val area = Path().apply {
                    moveTo(line.first().x, size.height)
                    line.forEach { lineTo(it.x, it.y) }
                    lineTo(line.last().x, size.height)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(series.color.copy(alpha = 0.24f), Color.Transparent)))
            }
            drawPath(
                path,
                series.color,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash),
            )
        }
    }
    series.values.getOrNull(chosen)?.let {
        drawCircle(series.color, 3.5.dp.toPx(), Offset(chart.x(chosen), chart.y(it)))
    }
}

@Composable
internal fun SpendingRing(
    slices: List<SpendingSlice>,
    colors: List<Color>,
    selected: Int?,
    centerText: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val total = slices.fold(BigDecimal.ZERO) { sum, slice -> sum + slice.amount }.toDouble()
            val strokeWidth = 20.dp.toPx()
            val inset = strokeWidth / 2
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            var start = -90f
            slices.forEachIndexed { index, slice ->
                val sweep = (slice.amount.toDouble() / total * 360f).toFloat()
                val gap = if (slices.size > 1) minOf(3f, sweep * 0.3f) else 0f
                drawArc(
                    color = colors[index],
                    startAngle = start + gap / 2,
                    sweepAngle = sweep - gap,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    alpha = if (selected == null || selected == index) 1f else 0.32f,
                    style = Stroke(strokeWidth),
                )
                start += sweep
            }
        }
        Text(centerText, Modifier.fillMaxWidth(0.65f), style = MaterialTheme.typography.titleMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
