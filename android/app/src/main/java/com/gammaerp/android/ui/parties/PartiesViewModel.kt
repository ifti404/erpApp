package com.gammaerp.android.ui.parties

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.Customer
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.data.Supplier
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PartyFilter(val label: String) {
    ALL("All"),
    CUSTOMERS("Customers"),
    SUPPLIERS("Suppliers"),
}

enum class PartyKind(val label: String) {
    CUSTOMER("Customer"),
    SUPPLIER("Supplier"),
}

data class PartyRow(
    val id: Int,
    val name: String,
    val phone: String,
    val kind: PartyKind,
    val balanceCents: Long,
    val overdueCents: Long,
    val detail: String,
)

data class PartiesUiState(
    val customers: List<Customer> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val query: String = "",
    val filter: PartyFilter = PartyFilter.ALL,
    val createOpen: Boolean = false,
    val createKind: PartyKind = PartyKind.CUSTOMER,
    val busy: Boolean = false,
    val formError: String? = null,
    val notice: String? = null,
) {
    val rows: List<PartyRow>
        get() {
            val term = query.trim()
            val customerRows = customers
                .filter { filter != PartyFilter.SUPPLIERS }
                .filter { term.isBlank() || it.name.contains(term, true) || it.phone.contains(term) }
                .map {
                    PartyRow(
                        id = it.id,
                        name = it.name,
                        phone = it.phone,
                        kind = PartyKind.CUSTOMER,
                        balanceCents = it.balanceCents,
                        overdueCents = it.overdueCents,
                        detail = when {
                            it.overdueCents > 0 -> "Overdue balance"
                            it.balanceCents > 0 -> "Owes you"
                            else -> "No balance"
                        },
                    )
                }
            val supplierRows = suppliers
                .filter { filter != PartyFilter.CUSTOMERS }
                .filter { term.isBlank() || it.name.contains(term, true) || it.phone.contains(term) }
                .map {
                    PartyRow(
                        id = it.id,
                        name = it.name,
                        phone = it.phone,
                        kind = PartyKind.SUPPLIER,
                        balanceCents = it.owedCents,
                        overdueCents = 0,
                        detail = "${it.purchaseCount} purchase" + if (it.purchaseCount == 1) "" else "s",
                    )
                }
            return (customerRows + supplierRows).sortedBy { it.name.lowercase() }
        }

    val totalReceivableCents: Long get() = customers.sumOf { it.balanceCents.coerceAtLeast(0) }
    val totalPayableCents: Long get() = suppliers.sumOf { it.owedCents }
}

@HiltViewModel
class PartiesViewModel @Inject constructor(
    private val api: LocalStore,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val _state = MutableStateFlow(
        PartiesUiState(createOpen = savedState.get<Boolean>("create") == true),
    )
    val state: StateFlow<PartiesUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                coroutineScope {
                    val customers = async { api.customers() }
                    val suppliers = async { api.suppliers() }
                    val customerList = customers.await()
                    val supplierList = suppliers.await()
                    _state.update {
                        it.copy(customers = customerList, suppliers = supplierList, loading = false)
                    }
                }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load parties.") }
            }
        }
    }

    fun onQueryChange(value: String) = _state.update { it.copy(query = value) }

    fun setFilter(filter: PartyFilter) = _state.update { it.copy(filter = filter) }

    fun openCreate(kind: PartyKind = PartyKind.CUSTOMER) =
        _state.update { it.copy(createOpen = true, createKind = kind, formError = null) }

    fun closeCreate() = _state.update { it.copy(createOpen = false, formError = null) }

    fun setCreateKind(kind: PartyKind) = _state.update { it.copy(createKind = kind) }

    fun create(party: NewParty) {
        if (party.name.isBlank()) {
            _state.update { it.copy(formError = "A name is required.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                if (_state.value.createKind == PartyKind.SUPPLIER) {
                    api.createSupplier(party)
                    _state.update { it.copy(busy = false, createOpen = false, notice = "Supplier added") }
                } else {
                    api.createCustomer(party)
                    _state.update { it.copy(busy = false, createOpen = false, notice = "Customer added") }
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the party.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}
