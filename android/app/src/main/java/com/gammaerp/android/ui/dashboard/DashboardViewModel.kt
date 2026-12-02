package com.gammaerp.android.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.DashboardData
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.SalesRange
import com.gammaerp.android.data.WalletData
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DashboardUiState(
    val range: SalesRange = SalesRange.TODAY,
    val data: DashboardData? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val wallets: WalletData = WalletData(),
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val api: LocalStore,
) : ViewModel() {

    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun setRange(range: SalesRange) {
        if (_state.value.range == range) return
        _state.update { it.copy(range = range) }
        load()
    }

    fun load() {
        val range = _state.value.range
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val data = api.dashboard(range)
                val wallets = api.wallets()
                _state.update { it.copy(data = data, wallets = wallets, loading = false) }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load the dashboard.") }
            }
        }
    }
}
