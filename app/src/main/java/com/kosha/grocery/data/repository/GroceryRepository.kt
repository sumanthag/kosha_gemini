package com.kosha.grocery.data.repository

import com.kosha.grocery.data.local.GroceryDao
import com.kosha.grocery.data.local.GroceryItemEntity
import com.kosha.grocery.data.local.ItemSuggestionEntity
import com.kosha.grocery.data.local.KoshaDatabase
import com.kosha.grocery.data.model.GroceryCategory
import kotlinx.coroutines.flow.Flow

interface GroceryRepository {
    val visibleItems: Flow<List<GroceryItemEntity>>
    val uncheckedCount: Flow<Int>
    val topSuggestions: Flow<List<ItemSuggestionEntity>>

    suspend fun ensureSeeded()
    suspend fun getUncheckedItems(): List<GroceryItemEntity>
    suspend fun addItem(name: String, quantityLabel: String?, category: GroceryCategory): GroceryItemEntity
    suspend fun updateItem(id: String, name: String, quantityLabel: String?, category: GroceryCategory)
    suspend fun toggleChecked(id: String, checked: Boolean)
    suspend fun deleteItem(id: String)
    suspend fun restoreItem(id: String)
    suspend fun clearChecked()
}

class LocalGroceryRepository(
    private val dao: GroceryDao
) : GroceryRepository {

    override val visibleItems: Flow<List<GroceryItemEntity>> = dao.observeAllVisible()

    override val uncheckedCount: Flow<Int> = dao.observeUncheckedCount()

    override val topSuggestions: Flow<List<ItemSuggestionEntity>> = dao.observeTopSuggestions(24)

    override suspend fun ensureSeeded() {
        dao.insertSuggestionsIfMissing(KoshaDatabase.defaultSuggestions)
    }

    override suspend fun getUncheckedItems(): List<GroceryItemEntity> = dao.getUncheckedItems()

    override suspend fun addItem(
        name: String,
        quantityLabel: String?,
        category: GroceryCategory
    ): GroceryItemEntity {
        val cleanName = name.trim()
        val cleanQty = quantityLabel?.trim()?.takeIf { it.isNotEmpty() }
        val now = System.currentTimeMillis()
        val item = GroceryItemEntity(
            name = cleanName,
            quantityLabel = cleanQty,
            category = category,
            createdAt = now,
            updatedAt = now
        )
        dao.upsert(item)

        val normalized = cleanName.lowercase()
        val existingSuggestion = dao.getSuggestion(normalized)
        dao.upsertSuggestion(
            ItemSuggestionEntity(
                normalizedName = normalized,
                displayName = cleanName,
                defaultCategory = category,
                defaultQuantity = cleanQty ?: existingSuggestion?.defaultQuantity,
                usageCount = (existingSuggestion?.usageCount ?: 0) + 1,
                lastUsedAt = now
            )
        )
        return item
    }

    override suspend fun updateItem(
        id: String,
        name: String,
        quantityLabel: String?,
        category: GroceryCategory
    ) {
        val existing = dao.getById(id) ?: return
        val now = System.currentTimeMillis()
        dao.upsert(
            existing.copy(
                name = name.trim(),
                quantityLabel = quantityLabel?.trim()?.takeIf { it.isNotEmpty() },
                category = category,
                updatedAt = now
            )
        )
    }

    override suspend fun toggleChecked(id: String, checked: Boolean) {
        dao.setChecked(
            id = id,
            checked = checked,
            checkedBy = if (checked) "You" else null,
            updatedAt = System.currentTimeMillis()
        )
    }

    override suspend fun deleteItem(id: String) {
        dao.softDelete(id, System.currentTimeMillis())
    }

    override suspend fun restoreItem(id: String) {
        dao.restore(id, System.currentTimeMillis())
    }

    override suspend fun clearChecked() {
        dao.clearChecked(System.currentTimeMillis())
    }
}
