package com.example.pocketledger.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.pocketledger.data.model.Category
import com.example.pocketledger.data.model.TransactionType
import com.example.pocketledger.ui.components.CategoryBadge
import com.example.pocketledger.ui.components.MonthSelector
import com.example.pocketledger.ui.theme.ExpenseRed
import com.example.pocketledger.ui.theme.IncomeGreen
import com.example.pocketledger.ui.theme.WarningAmber
import com.example.pocketledger.ui.viewmodel.LedgerUiState
import com.example.pocketledger.util.FormatUtils

private data class BudgetEditTarget(
    val categoryId: Long,
    val title: String,
    val currentLimitCents: Long?
)

@Composable
fun BudgetScreen(
    uiState: LedgerUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSaveBudget: (categoryId: Long, limitCents: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val expenseCategories = remember(uiState.categories) {
        uiState.categories.filter { it.type == TransactionType.EXPENSE }
    }
    var editTarget by remember { mutableStateOf<BudgetEditTarget?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MonthSelector(
                yearMonth = uiState.selectedMonth,
                onPrevious = onPreviousMonth,
                onNext = onNextMonth
            )
        }

        // 月度总预算卡片
        item {
            TotalBudgetCard(
                spentCents = uiState.monthExpenseCents,
                limitCents = uiState.totalBudgetCents,
                onEditClick = {
                    editTarget = BudgetEditTarget(
                        categoryId = 0L,
                        title = "本月总预算",
                        currentLimitCents = uiState.totalBudgetCents
                    )
                },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        item {
            Text(
                text = "分类预算（点击设置或修改）",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        items(expenseCategories, key = { it.id }) { category ->
            val spent = uiState.expenseByCategory[category.id] ?: 0L
            val limit = uiState.categoryBudgets[category.id]
            CategoryBudgetCard(
                category = category,
                spentCents = spent,
                limitCents = limit,
                onClick = {
                    editTarget = BudgetEditTarget(
                        categoryId = category.id,
                        title = "${category.name}月预算",
                        currentLimitCents = limit
                    )
                },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }

    editTarget?.let { target ->
        BudgetEditDialog(
            target = target,
            onDismiss = { editTarget = null },
            onConfirm = { newLimitCents ->
                onSaveBudget(target.categoryId, newLimitCents)
                editTarget = null
            }
        )
    }
}

@Composable
private fun TotalBudgetCard(
    spentCents: Long,
    limitCents: Long?,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "月度总预算", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = onEditClick, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (limitCents == null) "设置预算" else "调整预算")
                }
            }

            if (limitCents == null || limitCents <= 0L) {
                Text(
                    text = "暂未设置本月总预算，本月已支出 ${FormatUtils.formatCents(spentCents)}。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val ratio = (spentCents.toFloat() / limitCents.toFloat()).coerceIn(0f, 1f)
                val remaining = limitCents - spentCents
                val statusColor = when {
                    spentCents > limitCents -> ExpenseRed
                    spentCents >= limitCents * 0.8 -> WarningAmber
                    else -> IncomeGreen
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "预算总额",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = FormatUtils.formatCents(limitCents),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (remaining >= 0) "剩余可用" else "已超支",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = FormatUtils.formatCents(if (remaining >= 0) remaining else -remaining),
                            style = MaterialTheme.typography.titleLarge,
                            color = statusColor
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    color = statusColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )

                Text(
                    text = "已使用 ${FormatUtils.formatCents(spentCents)}（${(spentCents * 100 / limitCents)}%）",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CategoryBudgetCard(
    category: Category,
    spentCents: Long,
    limitCents: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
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
                iconKey = category.iconKey,
                colorHex = category.colorHex,
                size = 38.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = category.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (limitCents != null && limitCents > 0L) {
                            "${FormatUtils.formatCents(spentCents)} / ${FormatUtils.formatCents(limitCents)}"
                        } else {
                            "已支 ${FormatUtils.formatCents(spentCents)} · 未设预算"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (limitCents != null && spentCents > limitCents) {
                            ExpenseRed
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                if (limitCents != null && limitCents > 0L) {
                    val ratio = (spentCents.toFloat() / limitCents.toFloat()).coerceIn(0f, 1f)
                    val barColor = when {
                        spentCents > limitCents -> ExpenseRed
                        spentCents >= limitCents * 0.8 -> WarningAmber
                        else -> MaterialTheme.colorScheme.primary
                    }
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetEditDialog(
    target: BudgetEditTarget,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    var text by remember(target) {
        mutableStateOf(
            target.currentLimitCents?.let { FormatUtils.formatPlainYuan(it) } ?: ""
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置${target.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(Regex("^\\d{0,9}(\\.\\d{0,2})?$"))) {
                            text = input
                        }
                    },
                    label = { Text("预算金额 (元)") },
                    prefix = { Text("¥ ") },
                    placeholder = { Text("留空或填 0 表示取消预算") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cents = if (text.isBlank()) 0L else (FormatUtils.parseYuanToCents(text) ?: 0L)
                onConfirm(cents)
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
