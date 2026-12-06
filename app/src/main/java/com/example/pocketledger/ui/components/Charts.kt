package com.example.pocketledger.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.pocketledger.ui.viewmodel.CategoryStat
import com.example.pocketledger.ui.viewmodel.DailyAmount
import com.example.pocketledger.util.FormatUtils

@Composable
fun CategoryDonutChart(
    stats: List<CategoryStat>,
    totalCents: Long,
    centerLabel: String,
    modifier: Modifier = Modifier
) {
    val emptyTrack = MaterialTheme.colorScheme.surfaceVariant
    val animProgress by animateFloatAsState(
        targetValue = if (stats.isEmpty()) 0f else 1f,
        animationSpec = tween(durationMillis = 550),
        label = "donut_progress"
    )

    Box(
        modifier = modifier.size(210.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            val strokeWidth = 26.dp.toPx()
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

            if (stats.isEmpty() || totalCents <= 0L) {
                drawArc(
                    color = emptyTrack,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth)
                )
            } else {
                var startAngle = -90f
                val gapDegrees = if (stats.size > 1) 2f else 0f
                stats.forEach { stat ->
                    val sweep = (stat.percentage * 360f * animProgress - gapDegrees).coerceAtLeast(1f)
                    drawArc(
                        color = Color(stat.category.colorHex),
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                    startAngle += stat.percentage * 360f * animProgress
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = FormatUtils.formatCents(totalCents),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun DailyTrendBarChart(
    dailyTrend: List<DailyAmount>,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val maxAmount = dailyTrend.maxOfOrNull { it.amountCents }?.coerceAtLeast(1L) ?: 1L
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .padding(horizontal = 4.dp, vertical = 8.dp)
        ) {
            val count = dailyTrend.size.coerceAtLeast(1)
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.62f).coerceAtLeast(3.dp.toPx())
            val radius = CornerRadius(barWidth / 2f, barWidth / 2f)

            dailyTrend.forEachIndexed { index, item ->
                val x = index * slotWidth + (slotWidth - barWidth) / 2f
                val ratio = item.amountCents.toFloat() / maxAmount.toFloat()
                val barHeight = if (item.amountCents > 0L) {
                    (size.height * ratio).coerceAtLeast(6.dp.toPx())
                } else {
                    3.dp.toPx()
                }
                val topY = size.height - barHeight
                drawRoundRect(
                    color = if (item.amountCents > 0L) barColor else trackColor,
                    topLeft = Offset(x, topY),
                    size = Size(barWidth, barHeight),
                    cornerRadius = radius
                )
            }
        }

        val lastDay = dailyTrend.lastOrNull()?.dayOfMonth ?: 30
        val midDay = lastDay / 2
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("1日", style = MaterialTheme.typography.labelMedium, color = labelColor)
            Text("${midDay}日", style = MaterialTheme.typography.labelMedium, color = labelColor)
            Text("${lastDay}日", style = MaterialTheme.typography.labelMedium, color = labelColor)
        }
    }
}
