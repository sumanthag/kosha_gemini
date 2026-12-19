package com.kosha.grocery.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kosha.grocery.data.local.GroceryItemEntity
import com.kosha.grocery.data.local.ItemSuggestionEntity
import com.kosha.grocery.data.model.GroceryCategory
import com.kosha.grocery.data.preferences.HomeGeofenceConfig
import com.kosha.grocery.data.preferences.HomePreferencesRepository
import com.kosha.grocery.data.preferences.ReminderSessionState
import com.kosha.grocery.data.repository.GroceryRepository
import com.kosha.grocery.geofence.GeofenceEventCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GroceryListUiState(
    val activeByCategory: Map<GroceryCategory, List<GroceryItemEntity>> = emptyMap(),
    val categoryCounts: Map<GroceryCategory, Int> = emptyMap(),
    val checkedItems: List<GroceryItemEntity> = emptyList(),
    val pendingCount: Int = 0,
    val selectedCategory: GroceryCategory? = null,
    val quickSuggestions: List<ItemSuggestionEntity> = emptyList(),
    val homeConfig: HomeGeofenceConfig = HomeGeofenceConfig(),
    val reminderSession: ReminderSessionState = ReminderSessionState(),
    val isSheetOpen: Boolean = false,
    val editingItem: GroceryItemEntity? = null
)

class GroceryListViewModel(
    private val repository: GroceryRepository,
    private val preferencesRepository: HomePreferencesRepository,
    private val geofenceCoordinator: GeofenceEventCoordinator
) : ViewModel() {

    private val selectedCategoryFlow = MutableStateFlow<GroceryCategory?>(null)
    private val sheetStateFlow = MutableStateFlow<Pair<Boolean, GroceryItemEntity?>>(false to null)

    val uiState: StateFlow<GroceryListUiState> = combine(
        repository.visibleItems,
        repository.topSuggestions,
        preferencesRepository.homeConfigFlow,
        preferencesRepository.reminderSessionFlow,
        selectedCategoryFlow,
        sheetStateFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val items = values[0] as List<GroceryItemEntity>
        @Suppress("UNCHECKED_CAST")
        val suggestions = values[1] as List<ItemSuggestionEntity>
        val homeConfig = values[2] as HomeGeofenceConfig
        val session = values[3] as ReminderSessionState
        val selectedCategory = values[4] as GroceryCategory?
        @Suppress("UNCHECKED_CAST")
        val sheetState = values[5] as Pair<Boolean, GroceryItemEntity?>

        val active = items.filter { !it.isChecked }
        val checked = items.filter { it.isChecked }
        val categoryCounts = active.groupingBy { it.category }.eachCount()

        val filteredActive = if (selectedCategory == null) {
            active
        } else {
            active.filter { it.category == selectedCategory }
        }

        val grouped = filteredActive
            .groupBy { it.category }
            .toSortedMap(compareBy { it.sortOrder })

        val activeNormalizedNames = active.map { it.name.trim().lowercase() }.toSet()
        val availableSuggestions = suggestions.filter { it.normalizedName !in activeNormalizedNames }

        GroceryListUiState(
            activeByCategory = grouped,
            categoryCounts = categoryCounts,
            checkedItems = checked,
            pendingCount = active.size,
            selectedCategory = selectedCategory,
            quickSuggestions = availableSuggestions,
            homeConfig = homeConfig,
            reminderSession = session,
            isSheetOpen = sheetState.first,
            editingItem = sheetState.second
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GroceryListUiState()
    )

    fun selectCategory(category: GroceryCategory?) {
        selectedCategoryFlow.value = if (selectedCategoryFlow.value == category) null else category
    }

    fun openQuickAdd() {
        sheetStateFlow.value = true to null
    }

    fun openEdit(item: GroceryItemEntity) {
        sheetStateFlow.value = true to item
    }

    fun closeSheet() {
        sheetStateFlow.value = false to null
    }

    fun addItem(name: String, quantityLabel: String?, category: GroceryCategory) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.addItem(name, quantityLabel, category)
            geofenceCoordinator.syncReminderWithCurrentList()
        }
    }

    fun addSuggestion(suggestion: ItemSuggestionEntity) {
        viewModelScope.launch {
            repository.addItem(
                name = suggestion.displayName,
                quantityLabel = suggestion.defaultQuantity,
                category = suggestion.defaultCategory
            )
            geofenceCoordinator.syncReminderWithCurrentList()
        }
    }

    fun updateItem(id: String, name: String, quantityLabel: String?, category: GroceryCategory) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateItem(id, name, quantityLabel, category)
            geofenceCoordinator.syncReminderWithCurrentList()
            closeSheet()
        }
    }

    fun toggleChecked(item: GroceryItemEntity) {
        viewModelScope.launch {
            repository.toggleChecked(item.id, !item.isChecked)
            geofenceCoordinator.syncReminderWithCurrentList()
        }
    }

    fun deleteItem(item: GroceryItemEntity) {
        viewModelScope.launch {
            repository.deleteItem(item.id)
            geofenceCoordinator.syncReminderWithCurrentList()
        }
    }

    fun restoreItem(id: String) {
        viewModelScope.launch {
            repository.restoreItem(id)
            geofenceCoordinator.syncReminderWithCurrentList()
        }
    }

    fun clearChecked() {
        viewModelScope.launch {
            repository.clearChecked()
            geofenceCoordinator.syncReminderWithCurrentList()
        }
    }

    companion object {
        fun factory(
            repository: GroceryRepository,
            preferencesRepository: HomePreferencesRepository,
            geofenceCoordinator: GeofenceEventCoordinator
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return GroceryListViewModel(repository, preferencesRepository, geofenceCoordinator) as T
            }
        }
    }
}
