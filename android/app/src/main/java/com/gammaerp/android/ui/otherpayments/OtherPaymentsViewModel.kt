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
    val direction: String = "IN",
    val busy: Boolean = false,
    val formError: String? = null,
    val notice: String? = null,
)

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
        _state.update { it.copy(createOpen = true, direction = direction, formError = null) }

    fun closeCreate() = _state.update { it.copy(createOpen = false, formError = null) }

    fun create(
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
                api.addOtherPayment(
                    direction = direction,
                    amountCents = amountCents,
                    chargeCents = chargeCents,
                    flow = MoneyFlow(
                        accountId = account?.id,
                        accountName = account?.name.orEmpty(),
                        channelId = channel?.id,
                        channelName = channel?.name.orEmpty(),
                    ),
                    note = note,
                    createdAt = createdAt,
                )
                _state.update { it.copy(busy = false, createOpen = false, notice = "Payment recorded") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the payment.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}