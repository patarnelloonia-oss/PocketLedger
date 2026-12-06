package com.example.pocketledger.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketledger.data.model.TransactionWithCategory
import com.example.pocketledger.data.pro.ActivationResult
import com.example.pocketledger.data.pro.DeviceCheckState
import com.example.pocketledger.ui.components.ProActivationSheet
import com.example.pocketledger.ui.components.TransactionEditorSheet
import com.example.pocketledger.ui.screens.BudgetScreen
import com.example.pocketledger.ui.screens.HomeScreen
import com.example.pocketledger.ui.screens.SettingsScreen
import com.example.pocketledger.ui.screens.StatsScreen
import com.example.pocketledger.ui.viewmodel.LedgerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class LedgerTab(val label: String, val icon: ImageVector) {
    HOME("明细", Icons.Rounded.ReceiptLong),
    STATS("统计", Icons.Rounded.PieChart),
    BUDGET("预算", Icons.Rounded.AccountBalanceWallet),
    SETTINGS("设置", Icons.Rounded.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PocketLedgerRoot(viewModel: LedgerViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val deviceCheckState by viewModel.deviceCheckState.collectAsStateWithLifecycle()

    when (val check = deviceCheckState) {
        is DeviceCheckState.Checking -> {
            DeviceVerificationLoadingScreen()
            return
        }
        is DeviceCheckState.Failed -> {
            DeviceVerificationFailedScreen(
                errorMessage = check.message,
                deviceId = uiState.deviceId,
                onRetry = viewModel::verifyDeviceOnStartup
            )
            return
        }
        is DeviceCheckState.Verified -> Unit
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(LedgerTab.HOME) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<TransactionWithCategory?>(null) }
    var showProSheet by remember { mutableStateOf(false) }
    var proWarningMessage by remember { mutableStateOf<String?>(null) }
    var pendingCsvContent by remember { mutableStateOf<String?>(null) }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val content = pendingCsvContent
        pendingCsvContent = null
        if (uri != null && content != null) {
            scope.launch {
                val success = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(content.toByteArray(Charsets.UTF_8))
                        } ?: error("无法打开输出流")
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(
                    if (success) "CSV 账单导出成功" else "导出失败，请重试"
                )
            }
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = when (currentTab) {
                            LedgerTab.HOME -> "轻记账"
                            LedgerTab.STATS -> "收支统计"
                            LedgerTab.BUDGET -> "预算管理"
                            LedgerTab.SETTINGS -> "更多设置"
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            if (currentTab != LedgerTab.SETTINGS) {
                FloatingActionButton(
                    onClick = {
                        editingItem = null
                        showEditorSheet = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "记一笔")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                LedgerTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (currentTab) {
                LedgerTab.HOME -> HomeScreen(
                    uiState = uiState,
                    onPreviousMonth = viewModel::previousMonth,
                    onNextMonth = viewModel::nextMonth,
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onTypeFilterChange = viewModel::updateTypeFilter,
                    onEditTransaction = { item ->
                        editingItem = item
                        showEditorSheet = true
                    },
                    onOpenProSheet = {
                        proWarningMessage = null
                        showProSheet = true
                    }
                )

                LedgerTab.STATS -> StatsScreen(
                    uiState = uiState,
                    onPreviousMonth = viewModel::previousMonth,
                    onNextMonth = viewModel::nextMonth,
                    onStatsTypeChange = viewModel::updateStatsType
                )

                LedgerTab.BUDGET -> BudgetScreen(
                    uiState = uiState,
                    onPreviousMonth = viewModel::previousMonth,
                    onNextMonth = viewModel::nextMonth,
                    onSaveBudget = { categoryId, limitCents ->
                        viewModel.saveBudget(categoryId, limitCents)
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                if (limitCents > 0L) "预算已更新" else "预算已取消"
                            )
                        }
                    }
                )

                LedgerTab.SETTINGS -> SettingsScreen(
                    uiState = uiState,
                    onExportMonthCsv = {
                        viewModel.generateCsv(onlyCurrentMonth = true) { csv ->
                            pendingCsvContent = csv
                            createCsvLauncher.launch("pocket_ledger_${uiState.selectedMonth}.csv")
                        }
                    },
                    onExportAllCsv = {
                        viewModel.generateCsv(onlyCurrentMonth = false) { csv ->
                            pendingCsvContent = csv
                            createCsvLauncher.launch("pocket_ledger_all.csv")
                        }
                    },
                    onAddCategory = { name, type, iconKey, colorHex ->
                        viewModel.addCategory(name, type, iconKey, colorHex)
                        scope.launch { snackbarHostState.showSnackbar("已添加分类「$name」") }
                    },
                    onDeleteCategory = { cat ->
                        viewModel.deleteCategory(cat) { deleted ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (deleted) "已删除分类「${cat.name}」"
                                    else "分类「${cat.name}」下仍有账单记录，无法删除"
                                )
                            }
                        }
                    },
                    onOpenProSheet = {
                        proWarningMessage = null
                        showProSheet = true
                    },
                    onClearAllData = {
                        viewModel.clearAllData()
                        scope.launch { snackbarHostState.showSnackbar("已清空所有账单与预算") }
                    }
                )
            }
        }
    }

    if (showEditorSheet) {
        TransactionEditorSheet(
            categories = uiState.categories,
            editingItem = editingItem,
            onDismiss = {
                showEditorSheet = false
                editingItem = null
            },
            onSave = { editingTx, amountCents, type, categoryId, note, date ->
                viewModel.saveTransaction(
                    editingTransaction = editingTx,
                    amountCents = amountCents,
                    type = type,
                    categoryId = categoryId,
                    note = note,
                    date = date,
                    onQuotaExceeded = { msg ->
                        showEditorSheet = false
                        editingItem = null
                        proWarningMessage = msg
                        showProSheet = true
                    },
                    onNetworkError = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    },
                    onSaved = {
                        showEditorSheet = false
                        editingItem = null
                    }
                )
            },
            onDelete = { tx ->
                viewModel.deleteTransaction(tx)
                scope.launch { snackbarHostState.showSnackbar("账单已删除") }
            }
        )
    }

    if (showProSheet) {
        ProActivationSheet(
            proState = uiState.proState,
            quotaWarningMessage = proWarningMessage,
            onDismiss = {
                showProSheet = false
                proWarningMessage = null
            },
            onFetchWechatPayment = viewModel::fetchWechatPaymentInfo,
            onPollPaymentOrder = viewModel::pollPaymentOrder,
            onAutoUnlocked = { issuedCode ->
                scope.launch {
                    snackbarHostState.showSnackbar("付款已到账！自动发卡成功（$issuedCode），已解锁 Pro 无限记账")
                }
            },
            onActivateCode = { code, onResult ->
                viewModel.activateProCode(code) { result ->
                    if (result is ActivationResult.Success) {
                        scope.launch { snackbarHostState.showSnackbar(result.message) }
                    }
                    onResult(result)
                }
            }
        )
    }
}

@Composable
private fun DeviceVerificationLoadingScreen() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(modifier = Modifier.size(40.dp))
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "正在联网校验设备信息...",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "轻记账需要校验设备序列号与会员状态",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun DeviceVerificationFailedScreen(
    errorMessage: String,
    deviceId: String,
    onRetry: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "需要联网校验设备",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (deviceId.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "设备号：$deviceId",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("重新联网校验")
            }
        }
    }
}
