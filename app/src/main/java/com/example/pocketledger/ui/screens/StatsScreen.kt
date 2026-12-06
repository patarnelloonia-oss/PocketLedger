package com.example.pocketledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.pocketledger.data.model.TransactionType
import com.example.pocketledger.ui.components.CategoryBadge
import com.example.pocketledger.ui.components.CategoryDonutChart
import com.example.pocketledger.ui.components.DailyTrendBarChart
import com.example.pocketledger.ui.components.MonthSelector
import com.example.pocketledger.ui.theme.ExpenseRed
import com.example.pocketledger.ui.theme.IncomeGreen
import com.example.pocketledger.ui.viewmodel.CategoryStat
import com.example.pocketledger.ui.viewmodel.LedgerUiState
import com.example.pocketledger.util.FormatUtils
import kotlin.math.roundToInt

@Composable
fun StatsScreen(
    uiState: LedgerUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onStatsTypeChange: (TransactionType) -> Unit,
    modifier: Modifier = Modifier
) {
    val isExpense = uiState.statsType == TransactionType.EXPENSE
    val totalCents = if (isExpense) uiState.monthExpenseCents else uiState.monthIncomeCents

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            MonthSelector(
                yearMonth = uiState.selectedMonth,
                onPrevious = onPreviousMonth,
                onNext = onNextMonth
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilterChip(
                    selected = isExpense,
                    onClick = { onStatsTypeChange(TransactionType.EXPENSE) },
                    label = { Text("支出分析") },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = !isExpense,
                    onClick = { onStatsTypeChange(TransactionType.INCOME) },
                    label = { Text("收入分析") },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 环形占比图
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isExpense) "分类支出占比" else "分类收入占比",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.align(Alignment.Start)
                    )
                    CategoryDonutChart(
                        stats = uiState.categoryStats,
                        totalCents = totalCents,
                        centerLabel = if (isExpense) "总支出" else "总收入"
                    )
                }
            }
        }

        // 每日趋势柱状图
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val activeDays = uiState.dailyTrend.count { it.amountCents > 0L }
                    val avgCents = if (activeDays > 0) totalCents / activeDays else 0L
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isExpense) "每日支出趋势" else "每日收入趋势",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "日均 ${FormatUtils.formatCents(avgCents)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DailyTrendBarChart(
                        dailyTrend = uiState.dailyTrend,
                        barColor = if (isExpense) ExpenseRed.copy(alpha = 0.85f) else IncomeGreen.copy(alpha = 0.85f)
                    )
                }
            }
        }

        // 分类排行榜
        item {
            Text(
                text = "分类明细排行",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }

        if (uiState.categoryStats.isEmpty()) {
            item {
                Text(
                    text = "本月暂无${if (isExpense) "支出" else "收入"}统计数据",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        } else {
            items(uiState.categoryStats, key = { it.category.id }) { stat ->
                CategoryStatRow(
                    stat = stat,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun CategoryStatRow(
    stat: CategoryStat,
    modifier: Modifier = Modifier
) {
    val percentText = "${(stat.percentage * 1000f).roundToInt() / 10.0}%"
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryBadge(
                iconKey = stat.category.iconKey,
                colorHex = stat.category.colorHex,
                size = 40.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stat.category.name} (${stat.count}笔)",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = FormatUtils.formatCents(stat.totalCents),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { stat.percentage.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = Color(stat.category.colorHex),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Text(
                        text = percentText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
