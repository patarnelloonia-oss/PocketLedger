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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pocketledger.data.model.TransactionType
import com.example.pocketledger.data.model.TransactionWithCategory
import com.example.pocketledger.ui.components.CategoryBadge
import com.example.pocketledger.ui.components.MonthSelector
import com.example.pocketledger.ui.theme.ExpenseRed
import com.example.pocketledger.ui.theme.IncomeGreen
import com.example.pocketledger.ui.viewmodel.DayTransactionGroup
import com.example.pocketledger.ui.viewmodel.LedgerUiState
import com.example.pocketledger.util.FormatUtils

@Composable
fun HomeScreen(
    uiState: LedgerUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onTypeFilterChange: (TransactionType?) -> Unit,
    onEditTransaction: (TransactionWithCategory) -> Unit,
    onOpenProSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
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

        item {
            MonthSummaryCard(
                expenseCents = uiState.monthExpenseCents,
                incomeCents = uiState.monthIncomeCents,
                balanceCents = uiState.monthBalanceCents,
                totalBudgetCents = uiState.totalBudgetCents,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        if (!uiState.isPro) {
            item {
                FreeQuotaBanner(
                    usedCount = uiState.effectiveMonthUsedCount,
                    limit = uiState.freeMonthlyLimit,
                    onClick = onOpenProSheet,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        item {
            SearchAndFilterSection(
                query = uiState.searchQuery,
                selectedType = uiState.typeFilter,
                onQueryChange = onSearchQueryChange,
                onTypeChange = onTypeFilterChange,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        if (uiState.filteredDayGroups.isEmpty()) {
            item {
                EmptyLedgerPlaceholder(
                    hasAnyRecordsInMonth = uiState.totalMonthRecordCount > 0,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
                )
            }
        } else {
            items(uiState.filteredDayGroups, key = { it.date.toEpochDay() }) { group ->
                DayTransactionCard(
                    group = group,
                    onItemClick = onEditTransaction,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun MonthSummaryCard(
    expenseCents: Long,
    incomeCents: Long,
    balanceCents: Long,
    totalBudgetCents: Long?,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "本月支出",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                )
                Text(
                    text = FormatUtils.formatCents(expenseCents),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "本月收入",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                    )
                    Text(
                        text = FormatUtils.formatCents(incomeCents),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "本月结余",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                    )
                    Text(
                        text = FormatUtils.formatCents(balanceCents),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }

            if (totalBudgetCents != null && totalBudgetCents > 0L) {
                val ratio = (expenseCents.toFloat() / totalBudgetCents.toFloat()).coerceIn(0f, 1f)
                val remaining = totalBudgetCents - expenseCents
                val progressColor = when {
                    expenseCents > totalBudgetCents -> Color(0xFFFCA5A5)
                    expenseCents >= totalBudgetCents * 0.8 -> Color(0xFFFDE68A)
                    else -> Color(0xFF99F6E4)
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "月度预算 ${FormatUtils.formatCents(totalBudgetCents)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                        )
                        Text(
                            text = if (remaining >= 0) {
                                "剩余 ${FormatUtils.formatCents(remaining)}"
                            } else {
                                "已超支 ${FormatUtils.formatCents(-remaining)}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = progressColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = progressColor,
                        trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchAndFilterSection(
    query: String,
    selectedType: TransactionType?,
    onQueryChange: (String) -> Unit,
    onTypeChange: (TransactionType?) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("搜索分类或备注...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清除搜索")
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selectedType == null,
                onClick = { onTypeChange(null) },
                label = { Text("全部") }
            )
            FilterChip(
                selected = selectedType == TransactionType.EXPENSE,
                onClick = { onTypeChange(TransactionType.EXPENSE) },
                label = { Text("仅支出") }
            )
            FilterChip(
                selected = selectedType == TransactionType.INCOME,
                onClick = { onTypeChange(TransactionType.INCOME) },
                label = { Text("仅收入") }
            )
        }
    }
}

@Composable
private fun DayTransactionCard(
    group: DayTransactionGroup,
    onItemClick: (TransactionWithCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = FormatUtils.formatDayHeader(group.date),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (group.dayIncomeCents > 0L) {
                        Text(
                            text = "收 ${FormatUtils.formatCents(group.dayIncomeCents, false)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = IncomeGreen
                        )
                    }
                    if (group.dayExpenseCents > 0L) {
                        Text(
                            text = "支 ${FormatUtils.formatCents(group.dayExpenseCents, false)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            group.items.forEachIndexed { index, item ->
                TransactionRow(
                    item = item,
                    onClick = { onItemClick(item) }
                )
                if (index < group.items.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 68.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TransactionRow(
    item: TransactionWithCategory,
    onClick: () -> Unit
) {
    val isExpense = item.transaction.type == TransactionType.EXPENSE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryBadge(
            iconKey = item.category.iconKey,
            colorHex = item.category.colorHex,
            size = 40.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.category.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.transaction.note.isNotBlank()) {
                Text(
                    text = item.transaction.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = (if (isExpense) "-" else "+") + FormatUtils.formatCents(item.transaction.amountCents),
            style = MaterialTheme.typography.titleMedium,
            color = if (isExpense) ExpenseRed else IncomeGreen
        )
    }
}

@Composable
private fun FreeQuotaBanner(
    usedCount: Int,
    limit: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reachedLimit = usedCount >= limit
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (reachedLimit) {
            MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WorkspacePremium,
                    contentDescription = null,
                    tint = if (reachedLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (reachedLimit) {
                        "本月免费记账已达 $limit 笔上限"
                    } else {
                        "本月免费记账：已用 $usedCount / $limit 笔"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (reachedLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                text = "升级无限",
                style = MaterialTheme.typography.labelMedium,
                color = if (reachedLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun EmptyLedgerPlaceholder(
    hasAnyRecordsInMonth: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.ReceiptLong,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.height(48.dp)
        )
        Text(
            text = if (hasAnyRecordsInMonth) "没有符合筛选条件的记录" else "本月还没有账单记录",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = if (hasAnyRecordsInMonth) "尝试调整搜索关键词或收支筛选" else "点击右下角「+」快速记一笔",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}
