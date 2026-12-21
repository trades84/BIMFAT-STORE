package com.bimfat.store.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: String,
    val customerName: String,
    val type: String,
    val amount: Long,
    val note: String,
    val createdAt: Long,
    val customerPhone: String = "",
    val dueAt: Long = 0L
)
