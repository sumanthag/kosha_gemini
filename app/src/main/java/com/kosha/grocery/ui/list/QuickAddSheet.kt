package com.kosha.grocery.ui.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BakeryDining
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Egg
import androidx.compose.material.icons.rounded.Kitchen
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.kosha.grocery.data.local.GroceryItemEntity
import com.kosha.grocery.data.local.ItemSuggestionEntity
import com.kosha.grocery.data.model.GroceryCategory

fun GroceryCategory.icon(): ImageVector = when (this) {
    GroceryCategory.PRODUCE -> Icons.Rounded.Eco
    GroceryCategory.DAIRY -> Icons.Rounded.Egg
    GroceryCategory.PANTRY -> Icons.Rounded.Kitchen
    GroceryCategory.SNACKS -> Icons.Rounded.BakeryDining
    GroceryCategory.HOUSEHOLD -> Icons.Rounded.CleaningServices
    GroceryCategory.OTHER -> Icons.Rounded.ShoppingBasket
}

fun inferGroceryCategory(rawName: String): GroceryCategory {
    val q = rawName.trim().lowercase()
    return when {
        listOf("milk", "curd", "yogurt", "egg", "paneer", "butter", "cheese", "ghee", "cream")
            .any { q.contains(it) } -> GroceryCategory.DAIRY

        listOf("onion", "tomato", "potato", "coriander", "spinach", "palak", "banana", "apple", "fruit", "veg", "chilli", "ginger", "garlic", "lemon", "carrot", "cucumber")
            .any { q.contains(it) } -> GroceryCategory.PRODUCE

        listOf("soap", "detergent", "tissue", "shampoo", "toothpaste", "cleaner", "mop", "foil", "garbage", "bag", "wipe", "dish")
            .any { q.contains(it) } -> GroceryCategory.HOUSEHOLD

        listOf("bread", "bun", "biscuit", "chips", "cookie", "cake", "snack", "chocolate", "namkeen")
            .any { q.contains(it) } -> GroceryCategory.SNACKS

        listOf("rice", "atta", "flour", "dal", "oil", "sugar", "salt", "coffee", "tea", "spice", "masala", "pasta", "oats", "lentil")
            .any { q.contains(it) } -> GroceryCategory.PANTRY

        else -> GroceryCategory.OTHER
    }
}

private val QuickQuantityOptions = listOf("1", "2", "250 g", "500 g", "1 kg", "1 L", "1 pack")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickAddGrocerySheet(
    editingItem: GroceryItemEntity?,
    suggestions: List<ItemSuggestionEntity>,
    onDismiss: () -> Unit,
    onSaveNew: (name: String, quantity: String?, category: GroceryCategory) -> Unit,
    onSaveEdit: (id: String, name: String, quantity: String?, category: GroceryCategory) -> Unit,
    onQuickAddSuggestion: (ItemSuggestionEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusRequester = remember { FocusRequester() }

    var name by remember(editingItem) { mutableStateOf(editingItem?.name.orEmpty()) }
    var quantity by remember(editingItem) { mutableStateOf(editingItem?.quantityLabel.orEmpty()) }
    var selectedCategory by remember(editingItem) {
        mutableStateOf(editingItem?.category ?: GroceryCategory.PRODUCE)
    }
    var userManuallyPickedCategory by remember(editingItem) { mutableStateOf(editingItem != null) }
    var addedCounter by remember { mutableStateOf(0) }

    LaunchedEffect(editingItem) {
        focusRequester.requestFocus()
    }

    fun submit(keepOpen: Boolean) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val qty = quantity.trim().takeIf { it.isNotEmpty() }
        if (editingItem != null) {
            onSaveEdit(editingItem.id, trimmed, qty, selectedCategory)
        } else {
            onSaveNew(trimmed, qty, selectedCategory)
            if (keepOpen) {
                addedCounter += 1
                name = ""
                quantity = ""
                userManuallyPickedCategory = false
            } else {
                onDismiss()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingItem != null) "Edit grocery item" else "What's running low?",
                    style = MaterialTheme.typography.headlineSmall
                )
                if (addedCounter > 0 && editingItem == null) {
                    Text(
                        text = "$addedCounter added",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { next ->
                    name = next
                    if (!userManuallyPickedCategory && next.isNotBlank()) {
                        selectedCategory = inferGroceryCategory(next)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                placeholder = { Text("Milk, Coriander, Dish soap...") },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { submit(keepOpen = editingItem == null) }
                )
            )

            if (editingItem == null && suggestions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Quick household staples",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(end = 4.dp)
                    ) {
                        items(suggestions.take(10), key = { it.normalizedName }) { suggestion ->
                            SuggestionChip(
                                onClick = {
                                    onQuickAddSuggestion(suggestion)
                                    addedCounter += 1
                                },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    val suffix = suggestion.defaultQuantity?.let { " · $it" }.orEmpty()
                                    Text("${suggestion.displayName}$suffix")
                                },
                                shape = RoundedCornerShape(16.dp)
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Quantity (optional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = { quantity = it },
                        modifier = Modifier.width(128.dp),
                        placeholder = { Text("e.g. 500 g") },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp)
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(QuickQuantityOptions) { option ->
                            FilterChip(
                                selected = quantity == option,
                                onClick = { quantity = if (quantity == option) "" else option },
                                label = { Text(option) },
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Aisle",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GroceryCategory.entries.forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = {
                                selectedCategory = category
                                userManuallyPickedCategory = true
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = category.icon(),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(category.displayName) },
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (editingItem == null) {
                    FilledTonalButton(
                        onClick = { submit(keepOpen = true) },
                        enabled = name.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(vertical = 14.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add & next")
                    }
                }

                Button(
                    onClick = { submit(keepOpen = false) },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(vertical = 14.dp)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (editingItem != null) "Save changes" else "Add & done")
                }
            }
        }
    }
}
