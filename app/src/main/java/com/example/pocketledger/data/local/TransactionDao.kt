package com.example.pocketledger.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.pocketledger.data.model.Transaction as LedgerTransaction
import com.example.pocketledger.data.model.TransactionWithCategory
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Transaction
    @Query(
        """
        SELECT * FROM transactions
        WHERE dateEpochDay BETWEEN :startEpochDay AND :endEpochDay
        ORDER BY dateEpochDay DESC, createdAtMillis DESC
        """
    )
    fun observeByDateRange(
        startEpochDay: Long,
        endEpochDay: Long
    ): Flow<List<TransactionWithCategory>>

    @Transaction
    @Query("SELECT * FROM transactions ORDER BY dateEpochDay DESC, createdAtMillis DESC")
    suspend fun getAllOnce(): List<TransactionWithCategory>

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :categoryId")
    suspend fun countByCategory(categoryId: Long): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE dateEpochDay BETWEEN :startEpochDay AND :endEpochDay")
    suspend fun countByDateRange(startEpochDay: Long, endEpochDay: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transaction: LedgerTransaction): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(transactions: List<LedgerTransaction>)

    @Update
    suspend fun update(transaction: LedgerTransaction)

    @Delete
    suspend fun delete(transaction: LedgerTransaction)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}
