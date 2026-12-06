package com.example.pocketledger.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pocketledger.data.model.Budget
import com.example.pocketledger.data.model.Category
import com.example.pocketledger.data.model.Transaction
import com.example.pocketledger.data.model.TransactionType
import com.example.pocketledger.data.model.TransactionWithCategory
import com.example.pocketledger.data.pro.ActivationResult
import com.example.pocketledger.data.pro.DeviceCheckState
import com.example.pocketledger.data.pro.PaymentOrderPollResult
import com.example.pocketledger.data.pro.ProConfig
import com.example.pocketledger.data.pro.ProEntitlementManager
import com.example.pocketledger.data.pro.ProState
import com.example.pocketledger.data.pro.QuotaConsumeResult
import com.example.pocketledger.data.pro.WechatPaymentInfo
import com.example.pocketledger.data.repository.LedgerRepository
import com.example.pocketledger.util.CsvExporter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class DayTransactionGroup(
    val date: LocalDate,
    val items: List<TransactionWithCategory>,
    val dayExpenseCents: Long,
    val dayIncomeCents: Long
)

data class CategoryStat(
    val category: Category,
    val totalCents: Long,
    val percentage: Float,
    val count: Int
)

data class DailyAmount(
    val dayOfMonth: Int,
    val amountCents: Long
)

data class LedgerUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val categories: List<Category> = emptyList(),
    val filteredDayGroups: List<DayTransactionGroup> = emptyList(),
    val monthExpenseCents: Long = 0L,
    val monthIncomeCents: Long = 0L,
    val monthBalanceCents: Long = 0L,
    val totalBudgetCents: Long? = null,
    val categoryBudgets: Map<Long, Long> = emptyMap(),
    val expenseByCategory: Map<Long, Long> = emptyMap(),
    val categoryStats: List<CategoryStat> = emptyList(),
    val dailyTrend: List<DailyAmount> = emptyList(),
    val searchQuery: String = "",
    val typeFilter: TransactionType? = null,
    val statsType: TransactionType = TransactionType.EXPENSE,
    val totalMonthRecordCount: Int = 0,
    val cloudMonthUsedCount: Int = 0,
    val deviceId: String = "",
    val proState: ProState = ProState()
) {
    val isPro: Boolean get() = proState.isPro
    val freeMonthlyLimit: Int get() = ProConfig.FREE_MONTHLY_TRANSACTION_LIMIT
    val effectiveMonthUsedCount: Int get() = maxOf(totalMonthRecordCount, cloudMonthUsedCount)
    val remainingFreeQuota: Int get() = (freeMonthlyLimit - effectiveMonthUsedCount).coerceAtLeast(0)
}

private data class FilterParams(
    val month: YearMonth,
    val searchQuery: String,
    val typeFilter: TransactionType?,
    val statsType: TransactionType
)

@OptIn(ExperimentalCoroutinesApi::class)
class LedgerViewModel(
    private val repository: LedgerRepository,
    private val proEntitlementManager: ProEntitlementManager
) : ViewModel() {

    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val searchQuery = MutableStateFlow("")
    private val typeFilter = MutableStateFlow<TransactionType?>(null)
    private val statsType = MutableStateFlow(TransactionType.EXPENSE)

    private val monthTransactions = selectedMonth.flatMapLatest { month ->
        repository.observeTransactionsForMonth(month)
    }

    private val monthBudgets = selectedMonth.flatMapLatest { month ->
        repository.observeBudgetsForMonth(month)
    }

    private val filterParams = combine(
        selectedMonth,
        searchQuery,
        typeFilter,
        statsType
    ) { month, query, filter, sType ->
        FilterParams(month, query, filter, sType)
    }

    private val proStatusAndUsage = combine(
        proEntitlementManager.proState,
        proEntitlementManager.cloudUsageByMonth
    ) { proState, usageMap -> proState to usageMap }

    val deviceCheckState: StateFlow<DeviceCheckState> = proEntitlementManager.deviceCheckState

    val uiState: StateFlow<LedgerUiState> = combine(
        filterParams,
        repository.observeCategories(),
        monthTransactions,
        monthBudgets,
        proStatusAndUsage
    ) { params, categories, transactions, budgets, (proState, usageMap) ->
        buildUiState(params, categories, transactions, budgets, proState, usageMap)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LedgerUiState(deviceId = proEntitlementManager.getDeviceId())
    )

    init {
        viewModelScope.launch {
            repository.ensureDefaultCategories()
        }
        verifyDeviceOnStartup()
    }

    fun verifyDeviceOnStartup() {
        viewModelScope.launch {
            proEntitlementManager.checkDeviceOnline(selectedMonth.value, updateGateState = true)
        }
    }

    private fun buildUiState(
        params: FilterParams,
        categories: List<Category>,
        transactions: List<TransactionWithCategory>,
        budgets: List<Budget>,
        proState: ProState,
        usageMap: Map<String, Int>
    ): LedgerUiState {
        val monthExpense = transactions
            .filter { it.transaction.type == TransactionType.EXPENSE }
            .sumOf { it.transaction.amountCents }
        val monthIncome = transactions
            .filter { it.transaction.type == TransactionType.INCOME }
            .sumOf { it.transaction.amountCents }

        val query = params.searchQuery.trim()
        val filtered = transactions.filter { item ->
            val matchesType = params.typeFilter == null || item.transaction.type == params.typeFilter
            val matchesQuery = query.isEmpty() ||
                item.category.name.contains(query, ignoreCase = true) ||
                item.transaction.note.contains(query, ignoreCase = true)
            matchesType && matchesQuery
        }

        val dayGroups = filtered
            .groupBy { LocalDate.ofEpochDay(it.transaction.dateEpochDay) }
            .entries
            .sortedByDescending { it.key }
            .map { (date, list) ->
                DayTransactionGroup(
                    date = date,
                    items = list,
                    dayExpenseCents = list.filter { it.transaction.type == TransactionType.EXPENSE }
                        .sumOf { it.transaction.amountCents },
                    dayIncomeCents = list.filter { it.transaction.type == TransactionType.INCOME }
                        .sumOf { it.transaction.amountCents }
                )
            }

        val expenseByCategory = transactions
            .filter { it.transaction.type == TransactionType.EXPENSE }
            .groupBy { it.category.id }
            .mapValues { (_, list) -> list.sumOf { it.transaction.amountCents } }

        val statsTransactions = transactions.filter { it.transaction.type == params.statsType }
        val statsTotal = statsTransactions.sumOf { it.transaction.amountCents }
        val categoryStats = statsTransactions
            .groupBy { it.category }
            .map { (cat, list) ->
                val sum = list.sumOf { it.transaction.amountCents }
                CategoryStat(
                    category = cat,
                    totalCents = sum,
                    percentage = if (statsTotal > 0L) sum.toFloat() / statsTotal.toFloat() else 0f,
                    count = list.size
                )
            }
            .sortedByDescending { it.totalCents }

        val dailyMap = statsTransactions
            .groupBy { LocalDate.ofEpochDay(it.transaction.dateEpochDay).dayOfMonth }
            .mapValues { (_, list) -> list.sumOf { it.transaction.amountCents } }

        val dailyTrend = (1..params.month.lengthOfMonth()).map { day ->
            DailyAmount(dayOfMonth = day, amountCents = dailyMap[day] ?: 0L)
        }

        val totalBudget = budgets.firstOrNull { it.categoryId == 0L }?.limitCents
        val categoryBudgets = budgets
            .filter { it.categoryId > 0L }
            .associate { it.categoryId to it.limitCents }

        return LedgerUiState(
            selectedMonth = params.month,
            categories = categories,
            filteredDayGroups = dayGroups,
            monthExpenseCents = monthExpense,
            monthIncomeCents = monthIncome,
            monthBalanceCents = monthIncome - monthExpense,
            totalBudgetCents = totalBudget,
            categoryBudgets = categoryBudgets,
            expenseByCategory = expenseByCategory,
            categoryStats = categoryStats,
            dailyTrend = dailyTrend,
            searchQuery = params.searchQuery,
            typeFilter = params.typeFilter,
            statsType = params.statsType,
            totalMonthRecordCount = transactions.size,
            cloudMonthUsedCount = usageMap[params.month.toString()] ?: 0,
            deviceId = proEntitlementManager.getDeviceId(),
            proState = proState
        )
    }

    fun previousMonth() {
        val next = selectedMonth.value.minusMonths(1)
        selectedMonth.value = next
        viewModelScope.launch {
            proEntitlementManager.checkDeviceOnline(next, updateGateState = false)
        }
    }

    fun nextMonth() {
        val next = selectedMonth.value.plusMonths(1)
        selectedMonth.value = next
        viewModelScope.launch {
            proEntitlementManager.checkDeviceOnline(next, updateGateState = false)
        }
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun updateTypeFilter(filter: TransactionType?) {
        typeFilter.value = filter
    }

    fun updateStatsType(type: TransactionType) {
        statsType.value = type
    }

    fun saveTransaction(
        editingTransaction: Transaction?,
        amountCents: Long,
        type: TransactionType,
        categoryId: Long,
        note: String,
        date: LocalDate,
        onQuotaExceeded: (String) -> Unit = {},
        onNetworkError: (String) -> Unit = {},
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val targetMonth = YearMonth.from(date)
            val isPro = proEntitlementManager.proState.value.isPro
            if (!isPro) {
                val isMovingToAnotherMonth = editingTransaction != null &&
                    YearMonth.from(LocalDate.ofEpochDay(editingTransaction.dateEpochDay)) != targetMonth
                if (editingTransaction == null || isMovingToAnotherMonth) {
                    when (val result = proEntitlementManager.consumeCloudQuota(targetMonth)) {
                        is QuotaConsumeResult.Allowed -> Unit
                        is QuotaConsumeResult.QuotaExceeded -> {
                            onQuotaExceeded(result.message)
                            return@launch
                        }
                        is QuotaConsumeResult.NetworkError -> {
                            onNetworkError(result.message)
                            return@launch
                        }
                    }
                }
            }

            if (editingTransaction == null) {
                repository.addTransaction(
                    Transaction(
                        amountCents = amountCents,
                        type = type,
                        categoryId = categoryId,
                        note = note.trim(),
                        dateEpochDay = date.toEpochDay()
                    )
                )
            } else {
                repository.updateTransaction(
                    editingTransaction.copy(
                        amountCents = amountCents,
                        type = type,
                        categoryId = categoryId,
                        note = note.trim(),
                        dateEpochDay = date.toEpochDay()
                    )
                )
            }
            onSaved()
        }
    }

    fun activateProCode(code: String, onResult: (ActivationResult) -> Unit) {
        viewModelScope.launch {
            val result = proEntitlementManager.activateCode(code)
            onResult(result)
        }
    }

    suspend fun fetchWechatPaymentInfo(): WechatPaymentInfo =
        proEntitlementManager.fetchWechatPaymentInfo()

    suspend fun pollPaymentOrder(orderId: String): PaymentOrderPollResult =
        proEntitlementManager.pollPaymentOrder(orderId)

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            repository.deleteTransaction(transaction)
        }
    }

    fun saveBudget(categoryId: Long, limitCents: Long) {
        viewModelScope.launch {
            repository.saveBudget(selectedMonth.value, categoryId, limitCents)
        }
    }

    fun addCategory(
        name: String,
        type: TransactionType,
        iconKey: String,
        colorHex: Long
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.addCategory(name, type, iconKey, colorHex)
        }
    }

    fun deleteCategory(category: Category, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val deleted = repository.deleteCategoryIfUnused(category)
            onResult(deleted)
        }
    }

    fun generateCsv(onlyCurrentMonth: Boolean, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val records = if (onlyCurrentMonth) {
                val month = selectedMonth.value
                val start = month.atDay(1).toEpochDay()
                val end = month.atEndOfMonth().toEpochDay()
                repository.getAllTransactionsOnce().filter {
                    it.transaction.dateEpochDay in start..end
                }
            } else {
                repository.getAllTransactionsOnce()
            }
            onReady(CsvExporter.toCsv(records))
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            repository.clearAllTransactionsAndBudgets()
        }
    }

    class Factory(
        private val repository: LedgerRepository,
        private val proEntitlementManager: ProEntitlementManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LedgerViewModel(repository, proEntitlementManager) as T
        }
    }
}
