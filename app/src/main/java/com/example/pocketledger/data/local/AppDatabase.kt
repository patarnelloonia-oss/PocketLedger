package com.example.pocketledger.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.pocketledger.data.model.Budget
import com.example.pocketledger.data.model.Category
import com.example.pocketledger.data.model.Transaction
import com.example.pocketledger.data.model.TransactionType

@Database(
    entities = [Category::class, Transaction::class, Budget::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun budgetDao(): BudgetDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "pocket_ledger.db"
                ).build().also { INSTANCE = it }
            }
        }

        fun defaultCategories(): List<Category> = listOf(
            // 支出分类
            Category(name = "餐饮", type = TransactionType.EXPENSE, iconKey = "food", colorHex = 0xFFEF6C00, sortOrder = 1),
            Category(name = "交通", type = TransactionType.EXPENSE, iconKey = "transport", colorHex = 0xFF0288D1, sortOrder = 2),
            Category(name = "购物", type = TransactionType.EXPENSE, iconKey = "shopping", colorHex = 0xFFD81B60, sortOrder = 3),
            Category(name = "居住", type = TransactionType.EXPENSE, iconKey = "home", colorHex = 0xFF5E35B1, sortOrder = 4),
            Category(name = "日用", type = TransactionType.EXPENSE, iconKey = "daily", colorHex = 0xFF00897B, sortOrder = 5),
            Category(name = "娱乐", type = TransactionType.EXPENSE, iconKey = "entertainment", colorHex = 0xFF8E24AA, sortOrder = 6),
            Category(name = "医疗", type = TransactionType.EXPENSE, iconKey = "medical", colorHex = 0xFFE53935, sortOrder = 7),
            Category(name = "学习", type = TransactionType.EXPENSE, iconKey = "study", colorHex = 0xFF3949AB, sortOrder = 8),
            Category(name = "数码", type = TransactionType.EXPENSE, iconKey = "digital", colorHex = 0xFF455A64, sortOrder = 9),
            Category(name = "旅行", type = TransactionType.EXPENSE, iconKey = "travel", colorHex = 0xFF00ACC1, sortOrder = 10),
            Category(name = "人情", type = TransactionType.EXPENSE, iconKey = "gift", colorHex = 0xFFF4511E, sortOrder = 11),
            Category(name = "其他", type = TransactionType.EXPENSE, iconKey = "more", colorHex = 0xFF78909C, sortOrder = 12),

            // 收入分类
            Category(name = "工资", type = TransactionType.INCOME, iconKey = "salary", colorHex = 0xFF0F766E, sortOrder = 1),
            Category(name = "奖金", type = TransactionType.INCOME, iconKey = "bonus", colorHex = 0xFF2E7D32, sortOrder = 2),
            Category(name = "理财", type = TransactionType.INCOME, iconKey = "invest", colorHex = 0xFF1565C0, sortOrder = 3),
            Category(name = "兼职", type = TransactionType.INCOME, iconKey = "parttime", colorHex = 0xFF6A1B9A, sortOrder = 4),
            Category(name = "礼金", type = TransactionType.INCOME, iconKey = "gift", colorHex = 0xFFAD1457, sortOrder = 5),
            Category(name = "其他", type = TransactionType.INCOME, iconKey = "more", colorHex = 0xFF546E7A, sortOrder = 6)
        )
    }
}
