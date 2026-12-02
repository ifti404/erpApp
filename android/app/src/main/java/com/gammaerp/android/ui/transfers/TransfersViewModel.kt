package com.gammaerp.android.ui.transfers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.data.local.LocalStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TransfersUiState(
    val wallets: WalletData = WalletData(),
    val loading: Boolean = true,
    val error: String? = null,
    val sheetOpen: Boolean = false,
    val busy: Boolean = false,
    val formError: String? = null,
    val notice: String? = null,
)

@HiltViewModel
class TransfersViewModel @Inject constructor(
    private val store: LocalStore,
) : ViewModel() {

    private val _state = MutableStateFlow(TransfersUiState())
    val state: StateFlow<TransfersUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val wallets = store.wallets()
                _state.update { it.copy(wallets = wallets, loading = false) }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load accounts.") }
            }
        }
    }

    fun openSheet() = _state.update { it.copy(sheetOpen = true, formError = null) }

    fun closeSheet() = _state.update { it.copy(sheetOpen = false, formError = null) }

    fun save(
        fromAccountId: Int?,
        toAccountId: Int?,
        channelId: Int?,
        channelName: String,
        amountCents: Long,
        discountCents: Long,
        chargeCents: Long,
        note: String,
        createdAt: String,
    ) {
        if (fromAccountId == null || toAccountId == null) {
            _state.update { it.copy(formError = "Choose the account money left and the account it reached.") }
            return
        }
        if (fromAccountId == toAccountId) {
            _state.update { it.copy(formError = "Pick two different accounts.") }
            return
        }
        if (amountCents <= 0) {
            _state.update { it.copy(formError = "Enter an amount greater than zero.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                store.createTransfer(
                    fromAccountId = fromAccountId,
                    toAccountId = toAccountId,
                    channelId = channelId,
                    channelName = channelName,
                    amountCents = amountCents,
                    discountCents = discountCents,
                    chargeCents = chargeCents,
                    note = note,
                    createdAt = createdAt,
                )
                _state.update { it.copy(busy = false, sheetOpen = false, notice = "Transfer recorded") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the transfer.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}
