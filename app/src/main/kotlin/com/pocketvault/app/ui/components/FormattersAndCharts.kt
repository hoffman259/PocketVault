package com.pocketvault.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
    if (points.size < 2) {
        Text(
            text = "Sync or import over time to see your net worth curve.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 16.dp),
        )
        return
    }
    val lineColor = MaterialTheme.colorScheme.primary
    val fillColor = lineColor.copy(alpha = 0.14f)
    val dateFmt = DateTimeFormatter.ofPattern("MMM")

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .padding(horizontal = 4.dp, vertical = 8.dp),
        ) {
            val minVal = points.minOf { it.netWorthCents }.toFloat()
            val maxVal = points.maxOf { it.netWorthCents }.toFloat()
            val range = (maxVal - minVal).coerceAtLeast(1f)
            val stepX = size.width / (points.size - 1).coerceAtLeast(1)

            val coords = points.mapIndexed { idx, pt ->
                val x = idx * stepX
                val normY = (pt.netWorthCents - minVal) / range
                val y = size.height - (normY * (size.height - 20f)) - 10f
                Offset(x, y)
            }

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
            drawPath(linePath, color = lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            coords.forEach { pt ->
                drawCircle(color = lineColor, radius = 4.dp.toPx(), center = pt)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            points.forEach { pt ->
                Text(
                    text = pt.date.format(dateFmt),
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
    val maxVal = months.maxOf { maxOf(it.incomeCents, it.expenseCents) }.coerceAtLeast(1L).toFloat()
    val monthFmt = if (months.size > 7) {
        DateTimeFormatter.ofPattern("MMMMM") // Compact single-letter month for 12-month view (J, F, M...)
    } else {
        DateTimeFormatter.ofPattern("MMM")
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
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .padding(horizontal = 4.dp),
        ) {
            val groupWidth = size.width / months.size
            val barWidth = (groupWidth * 0.32f).coerceAtMost(18.dp.toPx())
            val gap = (if (months.size > 7) 2.dp else 4.dp).toPx()

            months.forEachIndexed { idx, m ->
                val centerX = idx * groupWidth + groupWidth / 2f
                val incH = (m.incomeCents / maxVal) * (size.height - 8f)
                val expH = (m.expenseCents / maxVal) * (size.height - 8f)

                drawRoundRect(
                    color = PositiveGreen,
                    topLeft = Offset(centerX - barWidth - gap / 2f, size.height - incH),
                    size = Size(barWidth, incH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
                drawRoundRect(
                    color = CoralAlert.copy(alpha = 0.85f),
                    topLeft = Offset(centerX + gap / 2f, size.height - expH),
                    size = Size(barWidth, expH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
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
