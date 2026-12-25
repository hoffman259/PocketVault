package com.pocketvault.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketvault.app.domain.analytics.MonthlyCashFlow
import com.pocketvault.app.domain.analytics.NetWorthPoint
import com.pocketvault.app.ui.theme.CoralAlert
import com.pocketvault.app.ui.theme.EmeraldPrimary
import com.pocketvault.app.ui.theme.PositiveGreen
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object MoneyFormat {
    private val usd = NumberFormat.getCurrencyInstance(Locale.US)
    private val usdWhole = NumberFormat.getCurrencyInstance(Locale.US).apply {
        maximumFractionDigits = 0
    }

    fun format(cents: Long, wholeDollars: Boolean = false): String {
        val value = cents / 100.0
        return if (wholeDollars) usdWhole.format(value) else usd.format(value)
    }

    fun formatSigned(cents: Long, wholeDollars: Boolean = false): String {
        val absStr = format(abs(cents), wholeDollars)
        return when {
            cents > 0 -> "+$absStr"
            cents < 0 -> "-$absStr"
            else -> absStr
        }
    }
}

data class DonutSlice(
    val label: String,
    val value: Float,
    val color: Color,
)

@Composable
fun DonutChart(
    slices: List<DonutSlice>,
    centerLabel: String,
    centerValue: String,
    modifier: Modifier = Modifier,
) {
    val total = slices.sumOf { it.value.toDouble() }.toFloat().coerceAtLeast(1f)
    Box(
        modifier = modifier.size(180.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(172.dp)) {
            val strokeWidth = 28.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            var startAngle = -90f
            if (slices.isEmpty()) {
                drawArc(
                    color = Color.LightGray.copy(alpha = 0.35f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                )
            } else {
                for (slice in slices) {
                    val sweep = (slice.value / total) * 360f
                    if (sweep > 0.5f) {
                        drawArc(
                            color = slice.color,
                            startAngle = startAngle,
                            sweepAngle = (sweep - 1.5f).coerceAtLeast(0.5f),
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                        )
                    }
                    startAngle += sweep
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = centerValue,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun NetWorthLineChart(
    points: List<NetWorthPoint>,
    modifier: Modifier = Modifier,
) {
    if (points.isEmpty()) {
        Text(
            text = "Sync or import accounts to see your wealth over time.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 16.dp),
        )
        return
    }
    val lineColor = MaterialTheme.colorScheme.primary
    val fillColor = lineColor.copy(alpha = 0.24f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val firstDate = points.first().date
    val lastDate = points.last().date
    val spanDays = java.time.temporal.ChronoUnit.DAYS.between(firstDate, lastDate).coerceAtLeast(0L)
    val dateFmt = remember(spanDays) {
        if (spanDays > 300L) DateTimeFormatter.ofPattern("M/d/yyyy") else DateTimeFormatter.ofPattern("MMM d")
    }
    val fullDateFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }
    var selectedIdx by remember(points) { mutableStateOf<Int?>(null) }

    fun nearestIndexForX(x: Float, width: Float): Int {
        if (points.size <= 1 || width <= 0f) return 0
        if (spanDays <= 0L) {
            val step = width / (points.size - 1).coerceAtLeast(1)
            return (x / step).toInt().coerceIn(0, points.lastIndex)
        }
        val frac = (x / width).coerceIn(0f, 1f)
        val targetDays = (frac * spanDays).toLong()
        var bestIdx = 0
        var bestDiff = Long.MAX_VALUE
        for (i in points.indices) {
            val d = java.time.temporal.ChronoUnit.DAYS.between(firstDate, points[i].date)
            val diff = abs(d - targetDays)
            if (diff < bestDiff) {
                bestDiff = diff
                bestIdx = i
            }
        }
        return bestIdx
    }

    val rawMin = points.minOf { it.netWorthCents }
    val rawMax = points.maxOf { it.netWorthCents }
    val rawSpan = (rawMax - rawMin).coerceAtLeast(10_000L)
    // Choose a nice round Y-axis step so the 5 ticks read cleanly ($100K, $200K, $300K, ...)
    val niceStepCents = remember(rawSpan) {
        val target = rawSpan / 4.0
        val candidates = listOf(
            10_000L,      // $100
            50_000L,      // $500
            100_000L,     // $1K
            250_000L,     // $2.5K
            500_000L,     // $5K
            1_000_000L,   // $10K
            2_500_000L,   // $25K
            5_000_000L,   // $50K
            10_000_000L,  // $100K
            25_000_000L,  // $250K
            50_000_000L,  // $500K
        )
        candidates.firstOrNull { it >= target } ?: 100_000_000L
    }
    val axisMinLong = kotlin.math.floor(rawMin.toDouble() / niceStepCents).toLong() * niceStepCents
    val axisMaxLong = (kotlin.math.ceil(rawMax.toDouble() / niceStepCents).toLong() * niceStepCents)
        .coerceAtLeast(axisMinLong + niceStepCents * 4L)
    val axisTicks = remember(axisMinLong, axisMaxLong) {
        val step = (axisMaxLong - axisMinLong) / 4L
        listOf(
            axisMaxLong,
            axisMaxLong - step,
            axisMaxLong - step * 2L,
            axisMaxLong - step * 3L,
            axisMinLong,
        )
    }

    fun formatCompactAxis(cents: Long): String {
        val dollars = cents / 100.0
        val absD = kotlin.math.abs(dollars)
        val sign = if (dollars < 0) "-" else ""
        return when {
            absD >= 1_000_000.0 -> "$sign$${"%.1f".format(absD / 1_000_000.0)}M"
            absD >= 10_000.0 -> "$sign$${"%.0f".format(absD / 1_000.0)}K"
            absD >= 1_000.0 -> "$sign$${"%.1f".format(absD / 1_000.0)}K"
            else -> MoneyFormat.format(cents, wholeDollars = true)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        val inspected = selectedIdx?.let { points.getOrNull(it) }
        if (inspected != null) {
            Text(
                text = "${inspected.date.format(fullDateFmt)}: ${MoneyFormat.format(inspected.netWorthCents, wholeDollars = true)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = lineColor,
            )
            if (inspected.cashDebtCents != null && inspected.investmentsCents != null) {
                Text(
                    text = "Cash & Debt: ${MoneyFormat.format(inspected.cashDebtCents, wholeDollars = true)} • Investments: ${MoneyFormat.format(inspected.investmentsCents, wholeDollars = true)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            } else {
                Spacer(Modifier.height(4.dp))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(56.dp)
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                axisTicks.forEach { tick ->
                    Text(
                        text = formatCompactAxis(tick),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 2.dp, vertical = 8.dp)
                    .pointerInput(points) {
                        detectTapGestures { offset ->
                            selectedIdx = nearestIndexForX(offset.x, size.width.toFloat())
                        }
                    }
                    .pointerInput(points) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            selectedIdx = nearestIndexForX(change.position.x, size.width.toFloat())
                        }
                    },
            ) {
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                // 5 dashed horizontal reference gridlines aligned with the 5 Y-axis ticks
                listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { frac ->
                    val gy = size.height * frac
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, gy),
                        end = Offset(size.width, gy),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashEffect,
                    )
                }

                val minVal = axisMinLong.toFloat()
                val maxVal = axisMaxLong.toFloat()
                val range = (maxVal - minVal).coerceAtLeast(1f)

                val coords = if (points.size == 1) {
                    listOf(Offset(size.width / 2f, size.height / 2f))
                } else {
                    points.mapIndexed { idx, pt ->
                        val x = if (spanDays > 0L) {
                            val d = java.time.temporal.ChronoUnit.DAYS.between(firstDate, pt.date)
                            (d.toFloat() / spanDays.toFloat()) * size.width
                        } else {
                            idx * (size.width / (points.size - 1).coerceAtLeast(1))
                        }
                        val normY = ((pt.netWorthCents - minVal) / range).coerceIn(0f, 1f)
                        val y = size.height - (normY * size.height)
                        Offset(x, y)
                    }
                }

                if (coords.size >= 2) {
                    val linePath = Path().apply {
                        moveTo(coords.first().x, coords.first().y)
                        coords.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    val areaPath = Path().apply {
                        addPath(linePath)
                        lineTo(coords.last().x, size.height)
                        lineTo(coords.first().x, size.height)
                        close()
                    }
                    drawPath(areaPath, color = fillColor)
                    drawPath(linePath, color = lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                }

                val showAllDots = coords.size <= 12
                coords.forEachIndexed { idx, pt ->
                    val isSelected = selectedIdx == idx
                    if (isSelected) {
                        drawLine(
                            color = lineColor.copy(alpha = 0.5f),
                            start = Offset(pt.x, 0f),
                            end = Offset(pt.x, size.height),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                        drawCircle(color = lineColor, radius = 5.5.dp.toPx(), center = pt)
                    } else if (showAllDots) {
                        drawCircle(color = lineColor, radius = 3.dp.toPx(), center = pt)
                    }
                }
            }
        }
        // Sample at most 4 evenly spaced X-axis labels aligned under the chart area
        val labelIndices = when {
            points.size <= 4 -> points.indices.toList()
            else -> listOf(0, points.lastIndex / 3, (points.lastIndex * 2) / 3, points.lastIndex).distinct()
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 62.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            labelIndices.forEach { idx ->
                Text(
                    text = points[idx].date.format(dateFmt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun CashFlowBarChart(
    months: List<MonthlyCashFlow>,
    modifier: Modifier = Modifier,
) {
    if (months.isEmpty()) return
    val rawMaxCents = months.maxOf { maxOf(it.incomeCents, it.expenseCents) }.coerceAtLeast(1L)
    val stepCents = 200_000L // $2,000 increments
    val axisMaxCents = (((rawMaxCents + stepCents - 1L) / stepCents) * stepCents).coerceAtLeast(stepCents)
    val maxVal = axisMaxCents.toFloat()
    val gridSteps = (axisMaxCents / stepCents).toInt().coerceAtLeast(1)
    // Show a label every $2K when <= 10 intervals (up to $20K), or every $4K if a huge month exceeds $20K
    val labelEveryNSteps = if (gridSteps <= 10) 1 else 2
    val labelTicks = remember(axisMaxCents, labelEveryNSteps) {
        buildList {
            var v = axisMaxCents
            while (v >= 0L) {
                add(v)
                v -= stepCents * labelEveryNSteps
            }
            if (lastOrNull() != 0L) add(0L)
        }
    }
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val monthFmt = if (months.size > 7) {
        DateTimeFormatter.ofPattern("MMMMM") // Compact single-letter month for 12-month view (J, F, M...)
    } else {
        DateTimeFormatter.ofPattern("MMM")
    }

    fun formatCashFlowAxis(cents: Long): String {
        val dollars = cents / 100L
        return when {
            dollars == 0L -> "$0"
            dollars % 1_000L == 0L -> "$${dollars / 1_000L}K"
            else -> MoneyFormat.format(cents, wholeDollars = true)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            LegendDot("Income", PositiveGreen)
            LegendDot("Spending", CoralAlert)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(185.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(40.dp)
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                labelTicks.forEach { tick ->
                    Text(
                        text = formatCashFlowAxis(tick),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(vertical = 6.dp),
            ) {
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                // Draw horizontal dashed reference lines at every $2,000
                for (step in 0..gridSteps) {
                    val frac = step.toFloat() / gridSteps.toFloat()
                    val gy = size.height * (1f - frac)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, gy),
                        end = Offset(size.width, gy),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = if (step == 0) null else dashEffect,
                    )
                }

                val groupWidth = size.width / months.size
                val barWidth = (groupWidth * 0.32f).coerceAtMost(18.dp.toPx())
                val gap = (if (months.size > 7) 2.dp else 4.dp).toPx()

                months.forEachIndexed { idx, m ->
                    val centerX = idx * groupWidth + groupWidth / 2f
                    val incH = ((m.incomeCents / maxVal) * size.height).coerceIn(0f, size.height)
                    val expH = ((m.expenseCents / maxVal) * size.height).coerceIn(0f, size.height)

                    if (incH > 0f) {
                        drawRoundRect(
                            color = PositiveGreen,
                            topLeft = Offset(centerX - barWidth - gap / 2f, size.height - incH),
                            size = Size(barWidth, incH),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        )
                    }
                    if (expH > 0f) {
                        drawRoundRect(
                            color = CoralAlert.copy(alpha = 0.85f),
                            topLeft = Offset(centerX + gap / 2f, size.height - expH),
                            size = Size(barWidth, expH),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 46.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            months.forEach { m ->
                Text(
                    text = m.month.format(monthFmt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
