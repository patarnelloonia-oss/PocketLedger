package com.example.pocketledger.data.repository

import com.example.pocketledger.data.local.AppDatabase
import com.example.pocketledger.data.model.Budget
import com.example.pocketledger.data.model.Category
import com.example.pocketledger.data.model.Transaction
import com.example.pocketledger.data.model.TransactionType
import com.example.pocketledger.data.model.TransactionWithCategory
import kotlinx.coroutines.flow.Flow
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

    suspend fun countTransactionsInMonth(yearMonth: YearMonth): Int {
        val start = yearMonth.atDay(1).toEpochDay()
        val end = yearMonth.atEndOfMonth().toEpochDay()
        return transactionDao.countByDateRange(start, end)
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
}
