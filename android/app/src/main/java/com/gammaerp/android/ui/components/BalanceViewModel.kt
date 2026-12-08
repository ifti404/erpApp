package com.gammaerp.android.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.data.local.LocalStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class BalanceViewModel @Inject constructor(
    private val store: LocalStore,
) : ViewModel() {
    private val _wallets = MutableStateFlow(WalletData())
    val wallets: StateFlow<WalletData> = _wallets.asStateFlow()

    init {
        refresh()
        // Every sale, payment or sync changes this number while the bar stays put.
        viewModelScope.launch {
            store.dataChanges.collect { refresh() }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            runCatching { store.wallets() }.onSuccess { _wallets.value = it }
        }
    }
}