package com.example.pocketledger.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pocketledger.data.model.Category
import com.example.pocketledger.data.model.Transaction
import com.example.pocketledger.data.model.TransactionType
import com.example.pocketledger.data.model.TransactionWithCategory
import com.example.pocketledger.util.FormatUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditorSheet(
    categories: List<Category>,
    editingItem: TransactionWithCategory?,
    onDismiss: () -> Unit,
    onSave: (
        editingTransaction: Transaction?,
        amountCents: Long,
        type: TransactionType,
        categoryId: Long,
        note: String,
        date: LocalDate
    ) -> Unit,
    onDelete: ((Transaction) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedType by remember(editingItem) {
        mutableStateOf(editingItem?.transaction?.type ?: TransactionType.EXPENSE)
    }
    var amountText by remember(editingItem) {
        mutableStateOf(
            editingItem?.let { FormatUtils.formatPlainYuan(it.transaction.amountCents) } ?: ""
        )
    }
    var noteText by remember(editingItem) {
        mutableStateOf(editingItem?.transaction?.note ?: "")
    }
    var selectedDate by remember(editingItem) {
        mutableStateOf(
            editingItem?.let { LocalDate.ofEpochDay(it.transaction.dateEpochDay) } ?: LocalDate.now()
        )
    }
    val typeCategories = remember(categories, selectedType) {
        categories.filter { it.type == selectedType }
    }
    var selectedCategoryId by remember(editingItem, selectedType) {
        mutableStateOf(
            editingItem?.takeIf { it.transaction.type == selectedType }?.category?.id
                ?: typeCategories.firstOrNull()?.id
                ?: 0L
        )
    }
    LaunchedEffect(typeCategories) {
        if (typeCategories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = typeCategories.firstOrNull()?.id ?: 0L
        }
    }

    var amountError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingItem == null) "记一笔" else "编辑账单",
                    style = MaterialTheme.typography.titleLarge
                )
                if (editingItem != null && onDelete != null) {
                    IconButton(onClick = {
                        onDelete(editingItem.transaction)
                        onDismiss()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "删除账单",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // 支出 / 收入切换
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilterChip(
                    selected = selectedType == TransactionType.EXPENSE,
                    onClick = { selectedType = TransactionType.EXPENSE },
                    label = { Text("支出") },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = selectedType == TransactionType.INCOME,
                    onClick = { selectedType = TransactionType.INCOME },
                    label = { Text("收入") },
                    modifier = Modifier.weight(1f)
                )
            }

            // 金额与日期
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(Regex("^\\d{0,9}(\\.\\d{0,2})?$"))) {
                            amountText = input
                            amountError = null
                        }
                    },
                    label = { Text("金额 (元)") },
                    prefix = { Text("¥ ", fontWeight = FontWeight.Bold) },
                    isError = amountError != null,
                    supportingText = amountError?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1.3f)
                )

                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 8.dp)
                        .height(54.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarToday,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = FormatUtils.formatFullDate(selectedDate).substring(5),
                        maxLines = 1
                    )
                }
            }

            // 分类网格
            Text(
                text = "选择分类",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(typeCategories, key = { it.id }) { category ->
                    val isSelected = category.id == selectedCategoryId
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (isSelected) 1.5.dp else 0.dp,
                                color = if (isSelected) Color(category.colorHex) else Color.Transparent,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedCategoryId = category.id }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CategoryBadge(
                            iconKey = category.iconKey,
                            colorHex = category.colorHex,
                            size = 40.dp,
                            selected = isSelected
                        )
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 备注
            OutlinedTextField(
                value = noteText,
                onValueChange = { if (it.length <= 60) noteText = it },
                label = { Text("备注（可选）") },
                placeholder = { Text("例如：午饭、地铁、超市购物...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    val cents = FormatUtils.parseYuanToCents(amountText)
                    if (cents == null) {
                        amountError = "请输入大于 0 的有效金额"
                        return@Button
                    }
                    if (selectedCategoryId <= 0L) return@Button
                    onSave(
                        editingItem?.transaction,
                        cents,
                        selectedType,
                        selectedCategoryId,
                        noteText,
                        selectedDate
                    )
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(if (editingItem == null) "保存账单" else "保存修改")
            }
        }
    }

    if (showDatePicker) {
        val initialMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        selectedDate = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                    }
                    showDatePicker = false
                }) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("取消")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
