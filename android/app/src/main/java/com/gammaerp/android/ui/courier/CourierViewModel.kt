package com.gammaerp.android.ui.courier

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.CourierData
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

data class CourierUiState(
    val data: CourierData? = null,
    val wallets: WalletData = WalletData(),
    val loading: Boolean = true,
    val error: String? = null,
    val method: String? = null,
    val busy: Boolean = false,
    val notice: String? = null,
)

@HiltViewModel
class CourierViewModel @Inject constructor(
    private val api: LocalStore,
) : ViewModel() {

    private val _state = MutableStateFlow(CourierUiState())
    val state: StateFlow<CourierUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val data = api.courier()
                val wallets = runCatching { api.wallets() }.getOrDefault(WalletData())
                _state.update { it.copy(data = data, wallets = wallets, loading = false) }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load courier payouts.") }
            }
        }
    }

    fun openPayout(method: String) = _state.update { it.copy(method = method) }

    fun closePayout() = _state.update { it.copy(method = null) }

    fun savePayout(
        orderIds: List<String>,
        amountCents: Long,
        serviceFeeMode: String,
        serviceFeeCents: Long,
        serviceFeeRateBps: Int,
        note: String,
        payoutRef: String,
        accountId: Int?,
        channelId: Int?,
        createdAt: String,
    ) {
        val method = _state.value.method ?: return
        if (orderIds.isEmpty()) {
            _state.update { it.copy(error = "Select at least one order in this payout.") }
            return
        }
        if (amountCents <= 0) {
            _state.update { it.copy(error = "Enter the amount the courier sent you.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val wallets = _state.value.wallets
                val account = wallets.account(accountId)
                val channel = wallets.channelsFor(accountId).firstOrNull { it.id == channelId }
                api.createPayout(
                    method = method,
                    orderIds = orderIds,
                    amountCents = amountCents,
                    chargeCents = 0,
                    note = note,
                    payoutRef = payoutRef,
                    discountCents = 0,
                    serviceFeeCents = serviceFeeCents,
                    serviceFeeMode = serviceFeeMode,
                    serviceFeeRateBps = serviceFeeRateBps,
                    createdAt = createdAt,
                    flow = MoneyFlow(
                        accountId = account?.id,
                        accountName = account?.name.orEmpty(),
                        channelId = channel?.id,
                        channelName = channel?.name.orEmpty(),
                    ),
                )
                _state.update {
                    it.copy(
                        busy = false,
                        method = null,
                        notice = "$method payout recorded",
                    )
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not record the payout.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }

    fun dismissError() = _state.update { it.copy(error = null) }
}
