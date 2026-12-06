package com.example.pocketledger.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "budgets",
    indices = [Index(value = ["yearMonth", "categoryId"], unique = true)]
)
data class Budget(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val yearMonth: String,
    /** 0L 表示当月总预算；大于 0 表示对应分类 ID 的预算 */
    val categoryId: Long = 0L,
    val limitCents: Long
)
