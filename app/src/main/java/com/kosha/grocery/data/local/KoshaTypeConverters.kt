package com.kosha.grocery.data.local

import androidx.room.TypeConverter
import com.kosha.grocery.data.model.GroceryCategory
import com.kosha.grocery.data.model.OrderStatus

class KoshaTypeConverters {
    @TypeConverter
    fun fromCategory(value: GroceryCategory): String = value.name

    @TypeConverter
    fun toCategory(value: String): GroceryCategory = GroceryCategory.fromNameOrDefault(value)

    @TypeConverter
    fun fromOrderStatus(value: OrderStatus): String = value.name

    @TypeConverter
    fun toOrderStatus(value: String): OrderStatus = OrderStatus.fromNameOrDefault(value)
}
