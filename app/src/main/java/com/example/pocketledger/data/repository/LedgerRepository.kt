package com.example.pocketledger.data.repository

import com.example.pocketledger.data.local.AppDatabase
import com.example.pocketledger.data.model.Budget
import com.example.pocketledger.data.model.Category
import com.example.pocketledger.data.model.Transaction
import com.example.pocketledger.data.model.TransactionType
import com.example.pocketledger.data.model.TransactionWithCategory
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth

class LedgerRepository(private val db: AppDatabase) {
    private val categoryDao = db.categoryDao()
    private val transactionDao = db.transactionDao()
    private val budgetDao = db.budgetDao()

    fun observeCategories(): Flow<List<Category>> = categoryDao.observeAll()

    fun observeTransactionsForMonth(yearMonth: YearMonth): Flow<List<TransactionWithCategory>> {
        val start = yearMonth.atDay(1).toEpochDay()
        val end = yearMonth.atEndOfMonth().toEpochDay()
        return transactionDao.observeByDateRange(start, end)
    }

    fun observeBudgetsForMonth(yearMonth: YearMonth): Flow<List<Budget>> =
        budgetDao.observeByMonth(yearMonth.toString())

    suspend fun ensureDefaultCategories() {
        if (categoryDao.count() == 0) {
            categoryDao.insertAll(AppDatabase.defaultCategories())
        }
    }

    suspend fun addTransaction(transaction: Transaction) {
        transactionDao.insert(transaction)
    }

    suspend fun updateTransaction(transaction: Transaction) {
        transactionDao.update(transaction)
    }

    suspend fun deleteTransaction(transaction: Transaction) {
        transactionDao.delete(transaction)
    }

    suspend fun addCategory(
        name: String,
        type: TransactionType,
        iconKey: String,
        colorHex: Long
    ): Long {
        val existing = categoryDao.getAllOnce().filter { it.type == type }
        val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: 0) + 1
        return categoryDao.insert(
            Category(
                name = name.trim(),
                type = type,
                iconKey = iconKey,
                colorHex = colorHex,
                sortOrder = nextOrder
            )
        )
    }

    /** 若该分类下已有账单记录，返回 false 阻止删除以保证数据完整 */
    suspend fun deleteCategoryIfUnused(category: Category): Boolean {
        val usedCount = transactionDao.countByCategory(category.id)
        if (usedCount > 0) return false
        categoryDao.delete(category)
        return true
    }

    suspend fun saveBudget(yearMonth: YearMonth, categoryId: Long, limitCents: Long) {
        val ym = yearMonth.toString()
        if (limitCents <= 0L) {
            budgetDao.deleteByMonthAndCategory(ym, categoryId)
        } else {
            budgetDao.upsert(
                Budget(
                    yearMonth = ym,
                    categoryId = categoryId,
                    limitCents = limitCents
                )
            )
        }
    }

    suspend fun getAllTransactionsOnce(): List<TransactionWithCategory> =
        transactionDao.getAllOnce()

    suspend fun clearAllTransactionsAndBudgets() {
        transactionDao.deleteAll()
        budgetDao.deleteAll()
    }

    suspend fun seedSampleData(yearMonth: YearMonth) {
        ensureDefaultCategories()
        val categories = categoryDao.getAllOnce()
        val byName = categories.associateBy { "${it.type.name}:${it.name}" }
        fun catId(type: TransactionType, name: String): Long =
            byName["${type.name}:$name"]?.id
                ?: categories.first { it.type == type }.id

        val today = LocalDate.now()
        val maxDay = if (YearMonth.from(today) == yearMonth) today.dayOfMonth else yearMonth.lengthOfMonth()
        fun day(d: Int): Long = yearMonth.atDay(d.coerceIn(1, maxDay)).toEpochDay()

        val samples = listOf(
            Transaction(amountCents = 1250000, type = TransactionType.INCOME, categoryId = catId(TransactionType.INCOME, "工资"), note = "月度薪资到账", dateEpochDay = day(1)),
            Transaction(amountCents = 240000, type = TransactionType.EXPENSE, categoryId = catId(TransactionType.EXPENSE, "居住"), note = "本月房租与物业", dateEpochDay = day(2)),
            Transaction(amountCents = 3850, type = TransactionType.EXPENSE, categoryId = catId(TransactionType.EXPENSE, "餐饮"), note = "工作日午餐", dateEpochDay = day(3)),
            Transaction(amountCents = 1200, type = TransactionType.EXPENSE, categoryId = catId(TransactionType.EXPENSE, "交通"), note = "地铁通勤充值", dateEpochDay = day(3)),
            Transaction(amountCents = 29900, type = TransactionType.EXPENSE, categoryId = catId(TransactionType.EXPENSE, "购物"), note = "日用品与秋装", dateEpochDay = day(4)),
            Transaction(amountCents = 8600, type = TransactionType.EXPENSE, categoryId = catId(TransactionType.EXPENSE, "餐饮"), note = "朋友聚餐火锅", dateEpochDay = day(5)),
            Transaction(amountCents = 15800, type = TransactionType.EXPENSE, categoryId = catId(TransactionType.EXPENSE, "娱乐"), note = "电影票与咖啡", dateEpochDay = day(5)),
            Transaction(amountCents = 65000, type = TransactionType.INCOME, categoryId = catId(TransactionType.INCOME, "理财"), note = "基金分红收益", dateEpochDay = day(6)),
            Transaction(amountCents = 4200, type = TransactionType.EXPENSE, categoryId = catId(TransactionType.EXPENSE, "餐饮"), note = "咖啡与简餐", dateEpochDay = day(6)),
            Transaction(amountCents = 12800, type = TransactionType.EXPENSE, categoryId = catId(TransactionType.EXPENSE, "日用"), note = "超市生鲜采购", dateEpochDay = day(6))
        )
        transactionDao.insertAll(samples)
        saveBudget(yearMonth, 0L, 450000L) // 默认月度总预算 ¥4,500
    }
}
