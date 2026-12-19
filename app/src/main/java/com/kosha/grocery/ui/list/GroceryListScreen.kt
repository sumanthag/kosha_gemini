package com.kosha.grocery.ui.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kosha.grocery.data.local.GroceryItemEntity
import com.kosha.grocery.data.local.ItemSuggestionEntity
import com.kosha.grocery.data.model.GroceryCategory
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroceryListScreen(
    uiState: GroceryListUiState,
    onOpenQuickAdd: () -> Unit,
    onOpenEdit: (GroceryItemEntity) -> Unit,
    onCloseSheet: () -> Unit,
    onAddItem: (name: String, quantity: String?, category: GroceryCategory) -> Unit,
    onUpdateItem: (id: String, name: String, quantity: String?, category: GroceryCategory) -> Unit,
    onAddSuggestion: (ItemSuggestionEntity) -> Unit,
    onToggleChecked: (GroceryItemEntity) -> Unit,
    onDeleteItem: (GroceryItemEntity) -> Unit,
    onRestoreItem: (String) -> Unit,
    onClearChecked: () -> Unit,
    onSelectCategory: (GroceryCategory?) -> Unit,
    onNavigateToRadar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val expandedFab by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var checkedSectionExpanded by remember { mutableStateOf(true) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Kosha Pantry",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when (uiState.pendingCount) {
                                0 -> "Everything stocked up"
                                1 -> "1 item to pick up"
                                else -> "${uiState.pendingCount} items to pick up"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    HomeRadarStatusPill(
                        hasHome = uiState.homeConfig.isConfiguredForActiveMode && uiState.homeConfig.isEnabled,
                        isAway = uiState.reminderSession.isAwayFromHome,
                        reminderActive = uiState.reminderSession.isNotificationActive,
                        onClick = onNavigateToRadar,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onOpenQuickAdd,
                expanded = expandedFab,
                icon = { Icon(Icons.Rounded.Add, contentDescription = "Add grocery item") },
                text = { Text("Add item") },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(22.dp)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 104.dp)
        ) {
            if (uiState.pendingCount > 0) {
                item(key = "category_filters") {
                    CategoryFilterCarousel(
                        selectedCategory = uiState.selectedCategory,
                        categoryCounts = uiState.categoryCounts,
                        totalPending = uiState.pendingCount,
                        onSelectCategory = onSelectCategory
                    )
                }
            }

            if (uiState.activeByCategory.isEmpty()) {
                item(key = "empty_pantry") {
                    EmptyPantryCard(
                        hasFilter = uiState.selectedCategory != null,
                        suggestions = uiState.quickSuggestions,
                        onClearFilter = { onSelectCategory(null) },
                        onAddSuggestion = onAddSuggestion,
                        onOpenQuickAdd = onOpenQuickAdd,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            } else {
                uiState.activeByCategory.forEach { (category, itemsInCategory) ->
                    item(key = "header_${category.name}") {
                        CategorySectionHeader(
                            category = category,
                            count = itemsInCategory.size,
                            modifier = Modifier.padding(
                                start = 20.dp,
                                end = 20.dp,
                                top = 16.dp,
                                bottom = 8.dp
                            )
                        )
                    }

                    itemsIndexed(
                        items = itemsInCategory,
                        key = { _, item -> item.id }
                    ) { index, item ->
                        val shape = segmentedItemShape(index = index, total = itemsInCategory.size)
                        SwipeableGroceryRow(
                            item = item,
                            shape = shape,
                            onToggleChecked = { onToggleChecked(item) },
                            onEdit = { onOpenEdit(item) },
                            onDelete = {
                                onDeleteItem(item)
                                scope.launch {
                                    val result = snackbarHostState.showSnackbar(
                                        message = "Removed ${item.name}",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        onRestoreItem(item.id)
                                    }
                                }
                            },
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 1.5.dp)
                                .animateItem()
                        )
                    }
                }
            }

            if (uiState.checkedItems.isNotEmpty()) {
                item(key = "checked_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = 24.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { checkedSectionExpanded = !checkedSectionExpanded }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "In basket (${uiState.checkedItems.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                imageVector = if (checkedSectionExpanded) {
                                    Icons.Rounded.ExpandLess
                                } else {
                                    Icons.Rounded.ExpandMore
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        TextButton(onClick = onClearChecked) {
                            Text("Clear checked")
                        }
                    }
                }

                if (checkedSectionExpanded) {
                    itemsIndexed(
                        items = uiState.checkedItems,
                        key = { _, item -> "checked_${item.id}" }
                    ) { index, item ->
                        val shape = segmentedItemShape(index = index, total = uiState.checkedItems.size)
                        GroceryItemCard(
                            item = item,
                            shape = shape,
                            onToggleChecked = { onToggleChecked(item) },
                            onClick = { onToggleChecked(item) },
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 1.5.dp)
                                .animateItem()
                        )
                    }
                }
            }
        }
    }

    if (uiState.isSheetOpen) {
        QuickAddGrocerySheet(
            editingItem = uiState.editingItem,
            suggestions = uiState.quickSuggestions,
            onDismiss = onCloseSheet,
            onSaveNew = onAddItem,
            onSaveEdit = onUpdateItem,
            onQuickAddSuggestion = onAddSuggestion
        )
    }
}

private fun segmentedItemShape(index: Int, total: Int): RoundedCornerShape {
    val outer = 22.dp
    val inner = 6.dp
    return when {
        total <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == total - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

@Composable
private fun HomeRadarStatusPill(
    hasHome: Boolean,
    isAway: Boolean,
    reminderActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (label, icon, containerColor, contentColor) = when {
        !hasHome -> Quad(
            "Set Home",
            Icons.Rounded.LocationOff,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        reminderActive -> Quad(
            "Out · Active",
            Icons.Rounded.NotificationsActive,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        isAway -> Quad(
            "Out",
            Icons.Rounded.NotificationsActive,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        else -> Quad(
            "At Home",
            Icons.Rounded.Home,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
    }

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun CategoryFilterCarousel(
    selectedCategory: GroceryCategory?,
    categoryCounts: Map<GroceryCategory, Int>,
    totalPending: Int,
    onSelectCategory: (GroceryCategory?) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "all") {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { onSelectCategory(null) },
                label = { Text("All ($totalPending)") },
                shape = RoundedCornerShape(18.dp)
            )
        }
        items(GroceryCategory.entries.filter { (categoryCounts[it] ?: 0) > 0 }) { category ->
            val count = categoryCounts[category] ?: 0
            FilterChip(
                selected = selectedCategory == category,
                onClick = { onSelectCategory(category) },
                leadingIcon = {
                    Icon(
                        imageVector = category.icon(),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("${category.displayName} ($count)") },
                shape = RoundedCornerShape(18.dp)
            )
        }
    }
}

@Composable
private fun CategorySectionHeader(
    category: GroceryCategory,
    count: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = category.icon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = category.displayName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableGroceryRow(
    item: GroceryItemEntity,
    shape: RoundedCornerShape,
    onToggleChecked: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleChecked()
                    false
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDelete()
                    true
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        backgroundContent = {
            val isCheckSwipe = dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
            val bgColor by animateColorAsState(
                targetValue = when (dismissState.targetValue) {
                    SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primaryContainer
                    SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer
                    SwipeToDismissBoxValue.Settled -> MaterialTheme.colorScheme.surfaceContainer
                },
                label = "swipe_bg"
            )
            val alignment = if (isCheckSwipe) Alignment.CenterStart else Alignment.CenterEnd
            val icon = if (isCheckSwipe) Icons.Rounded.Check else Icons.Rounded.DeleteOutline
            val tint = if (isCheckSwipe) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onErrorContainer
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(bgColor)
                    .padding(horizontal = 22.dp),
                contentAlignment = alignment
            ) {
                Icon(icon, contentDescription = null, tint = tint)
            }
        }
    ) {
        GroceryItemCard(
            item = item,
            shape = shape,
            onToggleChecked = onToggleChecked,
            onClick = onEdit
        )
    }
}

@Composable
private fun GroceryItemCard(
    item: GroceryItemEntity,
    shape: RoundedCornerShape,
    onToggleChecked: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val containerColor by animateColorAsState(
        targetValue = if (item.isChecked) {
            MaterialTheme.colorScheme.surfaceContainerLowest
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "item_container"
    )
    val checkScale by animateFloatAsState(
        targetValue = if (item.isChecked) 1f else 0.92f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "check_scale"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = containerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleChecked()
                },
                modifier = Modifier
                    .size(26.dp)
                    .scale(checkScale),
                shape = CircleShape,
                color = if (item.isChecked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                },
                border = if (item.isChecked) {
                    null
                } else {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = item.isChecked,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Checked",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (item.isChecked) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (item.isChecked) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!item.quantityLabel.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (item.isChecked) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                ) {
                    Text(
                        text = item.quantityLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (item.isChecked) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyPantryCard(
    hasFilter: Boolean,
    suggestions: List<ItemSuggestionEntity>,
    onClearFilter: () -> Unit,
    onAddSuggestion: (ItemSuggestionEntity) -> Unit,
    onOpenQuickAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ShoppingBasket,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }

            Text(
                text = if (hasFilter) "Nothing in this aisle" else "Your pantry is stocked",
                style = MaterialTheme.typography.titleLarge
            )

            Text(
                text = if (hasFilter) {
                    "Clear the aisle filter or add a new item."
                } else {
                    "Log items as they run low. Kosha will quietly remind you the next time you head out."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (hasFilter) {
                TextButton(onClick = onClearFilter) {
                    Text("Show all aisles")
                }
            } else if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Tap to log common staples",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    suggestions.take(6).forEach { suggestion ->
                        AssistChip(
                            onClick = { onAddSuggestion(suggestion) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(suggestion.displayName) },
                            shape = RoundedCornerShape(16.dp),
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            )
                        )
                    }
                }
            } else {
                TextButton(onClick = onOpenQuickAdd) {
                    Text("Add your first item")
                }
            }
        }
    }
}
