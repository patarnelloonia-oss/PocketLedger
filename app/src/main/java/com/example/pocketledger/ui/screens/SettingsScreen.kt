package com.example.pocketledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.pocketledger.data.model.Category
import com.example.pocketledger.data.model.TransactionType
import com.example.pocketledger.ui.components.CategoryBadge
import com.example.pocketledger.ui.components.CategoryIcons
import com.example.pocketledger.ui.viewmodel.LedgerUiState

@Composable
fun SettingsScreen(
    uiState: LedgerUiState,
    onExportMonthCsv: () -> Unit,
    onExportAllCsv: () -> Unit,
    onAddCategory: (name: String, type: TransactionType, iconKey: String, colorHex: Long) -> Unit,
    onDeleteCategory: (Category) -> Unit,
    onOpenProSheet: () -> Unit,
    onClearAllData: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var manageType by remember { mutableStateOf(TransactionType.EXPENSE) }

    val visibleCategories = remember(uiState.categories, manageType) {
        uiState.categories.filter { it.type == manageType }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenProSheet),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WorkspacePremium,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.isPro) "轻记账 Pro 已激活" else "轻记账 Pro 会员",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = if (uiState.isPro) {
                                "无限记账已解锁 · ${uiState.proState.planName ?: "永久会员"}"
                            } else {
                                "当前免费版（本月已用 ${uiState.effectiveMonthUsedCount}/${uiState.freeMonthlyLimit} 笔），点此输入激活码"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                        if (uiState.deviceId.isNotBlank()) {
                            Text(
                                text = "设备号：${uiState.deviceId}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.65f)
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(text = "数据导出", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.size(8.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp
            ) {
                Column {
                    SettingsActionRow(
                        icon = Icons.Rounded.FileDownload,
                        title = "导出当前月份账单 (CSV)",
                        subtitle = "UTF-8 编码，支持 Excel / WPS 直接打开",
                        onClick = onExportMonthCsv
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    SettingsActionRow(
                        icon = Icons.Rounded.FileDownload,
                        title = "导出全部历史账单 (CSV)",
                        subtitle = "备份所有收支记录到本地文件",
                        onClick = onExportAllCsv
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "分类管理", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { showAddCategoryDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("新增分类")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = manageType == TransactionType.EXPENSE,
                    onClick = { manageType = TransactionType.EXPENSE },
                    label = { Text("支出分类") }
                )
                FilterChip(
                    selected = manageType == TransactionType.INCOME,
                    onClick = { manageType = TransactionType.INCOME },
                    label = { Text("收入分类") }
                )
            }
            Spacer(modifier = Modifier.size(8.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp
            ) {
                Column {
                    visibleCategories.forEachIndexed { idx, cat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CategoryBadge(
                                iconKey = cat.iconKey,
                                colorHex = cat.colorHex,
                                size = 34.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = cat.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onDeleteCategory(cat) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除分类",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (idx < visibleCategories.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 60.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(text = "数据工具", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.size(8.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp
            ) {
                Column {
                    SettingsActionRow(
                        icon = Icons.Rounded.DeleteOutline,
                        title = "清空所有账单与预算",
                        subtitle = "保留收支分类，清除所有流水与预算设置",
                        tint = MaterialTheme.colorScheme.error,
                        onClick = { showClearConfirmDialog = true }
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.size(64.dp))
        }
    }

    if (showAddCategoryDialog) {
        AddCategoryDialog(
            initialType = manageType,
            onDismiss = { showAddCategoryDialog = false },
            onConfirm = { name, type, iconKey, colorHex ->
                onAddCategory(name, type, iconKey, colorHex)
                showAddCategoryDialog = false
            }
        )
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text("确认清空所有数据？") },
            text = { Text("此操作会永久删除本地保存的全部账单流水与预算配置，无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    onClearAllData()
                    showClearConfirmDialog = false
                }) {
                    Text("确认清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AddCategoryDialog(
    initialType: TransactionType,
    onDismiss: () -> Unit,
    onConfirm: (name: String, type: TransactionType, iconKey: String, colorHex: Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(initialType) }
    var selectedIconKey by remember { mutableStateOf("food") }
    var selectedColor by remember { mutableStateOf(CategoryIcons.presetColors.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增自定义分类") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == TransactionType.EXPENSE,
                        onClick = { type = TransactionType.EXPENSE },
                        label = { Text("支出") }
                    )
                    FilterChip(
                        selected = type == TransactionType.INCOME,
                        onClick = { type = TransactionType.INCOME },
                        label = { Text("收入") }
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 10) name = it },
                    label = { Text("分类名称") },
                    placeholder = { Text("例如：宠物、健身、奶茶") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("选择颜色", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CategoryIcons.presetColors) { hex ->
                        val isSelected = hex == selectedColor
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (isSelected) 3.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }

                Text("选择图标", style = MaterialTheme.typography.labelMedium)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(CategoryIcons.allIconKeys) { (key, _) ->
                        val isSelected = key == selectedIconKey
                        Box(
                            modifier = Modifier.clickable { selectedIconKey = key },
                            contentAlignment = Alignment.Center
                        ) {
                            CategoryBadge(
                                iconKey = key,
                                colorHex = selectedColor,
                                size = 36.dp,
                                selected = isSelected
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim(), type, selectedIconKey, selectedColor) }
            ) {
                Text("添加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
