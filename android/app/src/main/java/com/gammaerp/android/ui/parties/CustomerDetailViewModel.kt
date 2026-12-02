package com.gammaerp.android.ui.parties

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.CustomerDetail
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.MoneyFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CustomerDetailUiState(
    val detail: CustomerDetail? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val payOpen: Boolean = false,
    val editOpen: Boolean = false,
    val deleted: Boolean = false,
    val wallets: WalletData = WalletData(),
    val busy: Boolean = false,
    val formError: String? = null,
    val notice: String? = null,
)

@HiltViewModel
class CustomerDetailViewModel @Inject constructor(
    private val api: LocalStore,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val customerId: Int = savedState.get<Int>("id") ?: 0

    private val _state = MutableStateFlow(CustomerDetailUiState())
    val state: StateFlow<CustomerDetailUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val detail = api.customerDetail(customerId)
                val wallets = runCatching { api.wallets() }.getOrDefault(WalletData())
                _state.update { it.copy(detail = detail, wallets = wallets, loading = false) }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load this customer.") }
            }
        }
    }

    fun openEdit() = _state.update { it.copy(editOpen = true, formError = null) }

    fun closeEdit() = _state.update { it.copy(editOpen = false, formError = null) }

    fun saveEdit(party: NewParty) {
        if (party.name.isBlank()) {
            _state.update { it.copy(formError = "A name is required.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                api.updateCustomer(customerId, party)
                _state.update { it.copy(busy = false, editOpen = false, notice = "Customer updated") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the customer.") }
            }
        }
    }

    fun delete() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                api.deleteCustomer(customerId)
                _state.update { it.copy(busy = false, deleted = true, notice = "Customer deleted") }
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not delete the customer.") }
            }
        }
    }

    fun openPay() = _state.update { it.copy(payOpen = true, formError = null) }

    fun closePay() = _state.update { it.copy(payOpen = false, formError = null) }

    fun pay(input: PaymentInput) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                api.addCustomerPayment(
                    id = customerId,
                    amountCents = input.amountCents,
                    method = input.method,
                    note = input.note,
                    chargeCents = input.chargeCents,
                    flow = MoneyFlow(
                        accountId = input.accountId,
                        accountName = input.accountName,
                        channelId = input.channelId,
                        channelName = input.channelName,
                    ),
                    createdAt = input.createdAt,
                )
                _state.update { it.copy(busy = false, payOpen = false, notice = "Payment recorded") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the payment.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}
