package com.kosha.grocery.data.model

enum class GroceryCategory(
    val displayName: String,
    val sortOrder: Int
) {
    PRODUCE("Produce", 0),
    DAIRY("Dairy & Eggs", 1),
    PANTRY("Pantry & Staples", 2),
    SNACKS("Bakery & Snacks", 3),
    HOUSEHOLD("Household", 4),
    OTHER("Other", 5);

    companion object {
        fun fromNameOrDefault(value: String?): GroceryCategory =
            entries.firstOrNull { it.name == value } ?: OTHER
    }
}

enum class OrderStatus {
    NONE,
    ORDERED_SWIGGY,
    DELIVERED;

    companion object {
        fun fromNameOrDefault(value: String?): OrderStatus =
            entries.firstOrNull { it.name == value } ?: NONE
    }
}
