package com.bimfat.store.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: TransactionEntity)

    @Query("SELECT COALESCE(SUM(CASE WHEN type = 'GIVEN' THEN amount ELSE -amount END), 0) FROM transactions")
    fun observeNetBalance(): Flow<Long>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun count(): Int
}
