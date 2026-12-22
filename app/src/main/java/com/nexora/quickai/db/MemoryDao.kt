package com.nexora.quickai.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(memory: Memory)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(memories: List<Memory>)

    @Update
    suspend fun update(memory: Memory)

    @Query("SELECT * FROM memories ORDER BY confidence DESC, lastAccessed DESC")
    fun getAllMemories(): Flow<List<Memory>>

    @Query("SELECT * FROM memories ORDER BY confidence DESC, lastAccessed DESC")
    suspend fun getAllMemoriesOnce(): List<Memory>

    @Query("SELECT * FROM memories WHERE fact LIKE :query ORDER BY confidence DESC, lastAccessed DESC LIMIT :limit")
    suspend fun searchMemories(query: String, limit: Int): List<Memory>

    @Query("SELECT * FROM memories WHERE category = :category ORDER BY confidence DESC, lastAccessed DESC")
    suspend fun getMemoriesByCategory(category: String): List<Memory>

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteMemory(id: String)

    @Query("DELETE FROM memories")
    suspend fun clearAllMemories()

    @Query("UPDATE memories SET accessCount = accessCount + 1, lastAccessed = :now WHERE id = :id")
    suspend fun recordAccess(id: String, now: Long)

    @Query("SELECT COUNT(*) FROM memories")
    suspend fun getMemoryCount(): Int
}