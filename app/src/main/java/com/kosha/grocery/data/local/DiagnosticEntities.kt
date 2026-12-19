package com.kosha.grocery.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "diagnostic_events")
data class DiagnosticEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val source: String,
    val eventType: String,
    val summary: String,
    val metadata: String = ""
)

@Dao
interface DiagnosticDao {
    @Query("SELECT * FROM diagnostic_events ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 120): Flow<List<DiagnosticEventEntity>>

    @Query("SELECT * FROM diagnostic_events ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 300): List<DiagnosticEventEntity>

    @Insert
    suspend fun insert(event: DiagnosticEventEntity)

    @Query("DELETE FROM diagnostic_events")
    suspend fun clearAll()

    @Query(
        """
        DELETE FROM diagnostic_events
        WHERE id NOT IN (
            SELECT id FROM diagnostic_events
            ORDER BY timestampMs DESC, id DESC
            LIMIT :keepCount
        )
        """
    )
    suspend fun trimOld(keepCount: Int = 300)
}
