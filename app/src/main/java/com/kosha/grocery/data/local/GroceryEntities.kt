package com.kosha.grocery.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.kosha.grocery.data.model.GroceryCategory
import com.kosha.grocery.data.model.OrderStatus
import java.util.UUID

@Entity(tableName = "grocery_items")
data class GroceryItemEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val householdId: String = "local",
    val name: String,
    val quantityLabel: String? = null,
    val category: GroceryCategory = GroceryCategory.OTHER,
    val isChecked: Boolean = false,
    val addedByName: String = "You",
    val checkedByName: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val orderStatus: OrderStatus = OrderStatus.NONE
)

@Entity(tableName = "item_suggestions")
data class ItemSuggestionEntity(
    @PrimaryKey
    val normalizedName: String,
    val displayName: String,
    val defaultCategory: GroceryCategory,
    val defaultQuantity: String? = null,
    val usageCount: Int = 1,
    val lastUsedAt: Long = System.currentTimeMillis()
)
