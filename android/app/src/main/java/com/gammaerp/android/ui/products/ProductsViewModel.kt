package com.gammaerp.android.ui.products

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.Movement
import com.gammaerp.android.data.Product
import com.gammaerp.android.data.ProductInput
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProductsUiState(
    val products: List<Product> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val query: String = "",
    /** ACTIVE, INACTIVE or ALL, so the list can show one status at a time. */
    val statusFilter: String = "ACTIVE",
    val showLowOnly: Boolean = false,
    val editorOpen: Boolean = false,
    val editing: Product? = null,
    val busy: Boolean = false,
    val formError: String? = null,
    val detail: Product? = null,
    val movements: List<Movement> = emptyList(),
    val movementsLoading: Boolean = false,
    val stockOpen: Boolean = false,
    val stockTarget: Product? = null,
    val notice: String? = null,
) {
    val visible: List<Product>
        get() {
            val term = query.trim()
            return products.filter { product ->
                when (statusFilter) {
                    "INACTIVE" -> !product.active
                    "ALL" -> true
                    else -> product.active
                } &&
                    (!showLowOnly || product.isLow) &&
                    (term.isBlank() ||
                        product.name.contains(term, true) ||
                        product.sku.contains(term, true) ||
                        product.category.contains(term, true))
            }
        }

    val lowStockCount: Int get() = products.count { it.active && it.isLow }
}

@HiltViewModel
class ProductsViewModel @Inject constructor(
    private val api: LocalStore,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val _state = MutableStateFlow(
        ProductsUiState(editorOpen = savedState.get<Boolean>("create") == true),
    )
    val state: StateFlow<ProductsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val products = api.products(includeInactive = true)
                _state.update { state ->
                    state.copy(
                        products = products,
                        loading = false,
                        detail = state.detail?.let { open -> products.firstOrNull { it.id == open.id } },
                    )
                }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load products.") }
            }
        }
    }

    fun onQueryChange(value: String) = _state.update { it.copy(query = value) }

    fun setStatusFilter(value: String) = _state.update { it.copy(statusFilter = value) }

    fun toggleLowOnly() = _state.update { it.copy(showLowOnly = !it.showLowOnly) }

    fun openCreate() = _state.update { it.copy(editorOpen = true, editing = null, formError = null) }

    fun openEdit(product: Product) =
        _state.update { it.copy(editorOpen = true, editing = product, detail = null, formError = null) }

    fun closeEditor() = _state.update { it.copy(editorOpen = false, editing = null, formError = null) }

    fun save(input: ProductInput) {
        if (input.name.isBlank()) {
            _state.update { it.copy(formError = "A product name is required.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                val editing = _state.value.editing
                val product = if (editing == null) {
                    api.createProduct(input)
                } else {
                    api.updateProduct(editing.id, input)
                }
                _state.update {
                    it.copy(
                        busy = false,
                        editorOpen = false,
                        editing = null,
                        notice = "${product.name} saved",
                    )
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the product.") }
            }
        }
    }

    fun openDetail(product: Product) {
        _state.update { it.copy(detail = product, movements = emptyList(), movementsLoading = true) }
        viewModelScope.launch {
            try {
                val movements = api.movements(product.id)
                _state.update { it.copy(movements = movements, movementsLoading = false) }
            } catch (_: Exception) {
                _state.update { it.copy(movementsLoading = false) }
            }
        }
    }

    fun closeDetail() = _state.update { it.copy(detail = null) }

    fun openStock() = _state.update {
        it.copy(stockOpen = true, stockTarget = it.detail, detail = null, formError = null)
    }

    fun closeStock() = _state.update { it.copy(stockOpen = false, stockTarget = null, formError = null) }

    fun adjustStock(delta: Int, unitCostCents: Long?, supplier: String, note: String) {
        val product = _state.value.stockTarget ?: return
        if (delta == 0) {
            _state.update { it.copy(formError = "Enter how many units to add or remove.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                val updated = api.addStock(product.id, delta, unitCostCents, supplier, note)
                _state.update {
                    it.copy(
                        busy = false,
                        stockOpen = false,
                        stockTarget = null,
                        detail = updated,
                        notice = "${updated.name} stock is now ${updated.stock}",
                    )
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not adjust stock.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}
