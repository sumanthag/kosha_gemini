package com.kosha.grocery.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.kosha.grocery.data.model.GroceryCategory

@Database(
    entities = [GroceryItemEntity::class, ItemSuggestionEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(KoshaTypeConverters::class)
abstract class KoshaDatabase : RoomDatabase() {
    abstract fun groceryDao(): GroceryDao

    companion object {
        val defaultSuggestions: List<ItemSuggestionEntity> = listOf(
            ItemSuggestionEntity("milk", "Milk", GroceryCategory.DAIRY, "1 L", usageCount = 12),
            ItemSuggestionEntity("eggs", "Eggs", GroceryCategory.DAIRY, "12 pcs", usageCount = 11),
            ItemSuggestionEntity("curd", "Curd", GroceryCategory.DAIRY, "500 g", usageCount = 10),
            ItemSuggestionEntity("onions", "Onions", GroceryCategory.PRODUCE, "1 kg", usageCount = 9),
            ItemSuggestionEntity("tomatoes", "Tomatoes", GroceryCategory.PRODUCE, "1 kg", usageCount = 9),
            ItemSuggestionEntity("coriander", "Coriander", GroceryCategory.PRODUCE, "1 bunch", usageCount = 8),
            ItemSuggestionEntity("bread", "Bread", GroceryCategory.SNACKS, "1 loaf", usageCount = 8),
            ItemSuggestionEntity("paneer", "Paneer", GroceryCategory.DAIRY, "200 g", usageCount = 7),
            ItemSuggestionEntity("bananas", "Bananas", GroceryCategory.PRODUCE, "6 pcs", usageCount = 7),
            ItemSuggestionEntity("atta", "Atta", GroceryCategory.PANTRY, "5 kg", usageCount = 6),
            ItemSuggestionEntity("coffee", "Coffee", GroceryCategory.PANTRY, "200 g", usageCount = 6),
            ItemSuggestionEntity("dish soap", "Dish Soap", GroceryCategory.HOUSEHOLD, "1 bottle", usageCount = 5)
        )

        fun build(context: Context): KoshaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                KoshaDatabase::class.java,
                "kosha_pantry.db"
            ).build()
    }
}
