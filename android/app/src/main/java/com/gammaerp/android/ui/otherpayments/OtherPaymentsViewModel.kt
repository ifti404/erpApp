package com.gammaerp.android.ui.otherpayments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.OtherPayment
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

data class OtherPaymentsUiState(
    val payments: List<OtherPayment> = emptyList(),
    val wallets: WalletData = WalletData(),
    val loading: Boolean = true,
    val error: String? = null,
    val createOpen: Boolean = false,
    /** Set when an existing payment is being corrected. */
    val editing: OtherPayment? = null,
    val direction: String = "IN",
    val busy: Boolean = false,
    val formError: String? = null,
    val notice: String? = null,
) {
    val sheetOpen: Boolean get() = createOpen || editing != null
}

@HiltViewModel
class OtherPaymentsViewModel @Inject constructor(
    private val api: LocalStore,
) : ViewModel() {

    private val _state = MutableStateFlow(OtherPaymentsUiState())
    val state: StateFlow<OtherPaymentsUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val payments = api.otherPayments(200)
                val wallets = runCatching { api.wallets() }.getOrDefault(WalletData())
                _state.update { it.copy(payments = payments, wallets = wallets, loading = false) }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load payments.") }
            }
        }
    }

    fun openCreate(direction: String = "IN") =
        _state.update { it.copy(createOpen = true, editing = null, direction = direction, formError = null) }

    fun openEdit(payment: OtherPayment) =
        _state.update { it.copy(createOpen = false, editing = payment, formError = null) }

    fun closeSheet() = _state.update { it.copy(createOpen = false, editing = null, formError = null) }

    fun save(
        direction: String,
        amountCents: Long,
        chargeCents: Long,
        accountId: Int?,
        channelId: Int?,
        note: String,
        createdAt: String,
    ) {
        if (amountCents <= 0) {
            _state.update { it.copy(formError = "Enter an amount greater than zero.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                val wallets = _state.value.wallets
                val account = wallets.account(accountId)
                val channel = wallets.channelsFor(accountId).firstOrNull { it.id == channelId }
                val flow = MoneyFlow(
                    accountId = account?.id,
                    accountName = account?.name.orEmpty(),
                    channelId = channel?.id,
                    channelName = channel?.name.orEmpty(),
                )
                val editing = _state.value.editing
                if (editing == null) {
                    api.addOtherPayment(
                        direction = direction,
                        amountCents = amountCents,
                        chargeCents = chargeCents,
                        flow = flow,
                        note = note,
                        createdAt = createdAt,
                    )
                } else {
                    api.updateOtherPayment(
                        id = editing.id,
                        direction = direction,
                        amountCents = amountCents,
                        chargeCents = chargeCents,
                        flow = flow,
                        note = note,
                        createdAt = createdAt,
                    )
                }
                _state.update {
                    it.copy(
                        busy = false,
                        createOpen = false,
                        editing = null,
                        notice = if (editing == null) "Payment recorded" else "Payment updated",
                    )
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the payment.") }
            }
        }
    }

    fun delete(payment: OtherPayment) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                api.deleteOtherPayment(payment.id)
                _state.update {
                    it.copy(busy = false, editing = null, notice = "${payment.id} deleted")
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not delete the payment.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}
