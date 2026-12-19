package com.kosha.grocery.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GroceryDao {

    @Query(
        """
        SELECT * FROM grocery_items
        WHERE isDeleted = 0
        ORDER BY isChecked ASC, updatedAt DESC
        """
    )
    fun observeAllVisible(): Flow<List<GroceryItemEntity>>

    @Query(
        """
        SELECT * FROM grocery_items
        WHERE isDeleted = 0 AND isChecked = 0
        ORDER BY createdAt DESC
        """
    )
    suspend fun getUncheckedItems(): List<GroceryItemEntity>

    @Query(
        """
        SELECT COUNT(*) FROM grocery_items
        WHERE isDeleted = 0 AND isChecked = 0
        """
    )
    fun observeUncheckedCount(): Flow<Int>

    @Query("SELECT * FROM grocery_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): GroceryItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: GroceryItemEntity)

    @Query(
        """
        UPDATE grocery_items
        SET isChecked = :checked,
            checkedByName = :checkedBy,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun setChecked(id: String, checked: Boolean, checkedBy: String?, updatedAt: Long)

    @Query(
        """
        UPDATE grocery_items
        SET isDeleted = 1,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun softDelete(id: String, updatedAt: Long)

    @Query(
        """
        UPDATE grocery_items
        SET isDeleted = 0,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun restore(id: String, updatedAt: Long)

    @Query(
        """
        UPDATE grocery_items
        SET isDeleted = 1,
            updatedAt = :updatedAt
        WHERE isDeleted = 0 AND isChecked = 1
        """
    )
    suspend fun clearChecked(updatedAt: Long)

    @Query(
        """
        SELECT * FROM item_suggestions
        ORDER BY usageCount DESC, lastUsedAt DESC
        LIMIT :limit
        """
    )
    fun observeTopSuggestions(limit: Int = 20): Flow<List<ItemSuggestionEntity>>

    @Query("SELECT * FROM item_suggestions WHERE normalizedName = :normalizedName LIMIT 1")
    suspend fun getSuggestion(normalizedName: String): ItemSuggestionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSuggestion(suggestion: ItemSuggestionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSuggestionsIfMissing(suggestions: List<ItemSuggestionEntity>)
}
