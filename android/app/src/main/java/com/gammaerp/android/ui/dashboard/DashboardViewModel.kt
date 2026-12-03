package com.gammaerp.android.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.DashboardData
import com.gammaerp.android.data.Prefs
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.sync.SyncEngine
import com.gammaerp.android.data.SalesRange
import com.gammaerp.android.data.WalletData
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SharedShopState(
    val configured: Boolean = false,
    val joined: Boolean = false,
    val pending: Int = 0,
    val lastSyncAt: String = "",
)

data class DashboardUiState(
    val range: SalesRange = SalesRange.TODAY,
    val data: DashboardData? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val wallets: WalletData = WalletData(),
    val sharedShop: SharedShopState = SharedShopState(),
    val syncing: Boolean = false,
    val syncMessage: String? = null,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val api: LocalStore,
    private val prefs: Prefs,
    private val sync: SyncEngine,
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
                // One tap from the home screen is the point: sharing stays findable.
                val syncSettings = prefs.syncSnapshot()
                val pending = runCatching { sync.pendingCount() }.getOrDefault(0)
                _state.update {
                    it.copy(
                        data = data,
                        wallets = wallets,
                        sharedShop = SharedShopState(
                            configured = syncSettings.configured,
                            joined = syncSettings.joined,
                            pending = pending,
                            lastSyncAt = syncSettings.lastSyncAt,
                        ),
                        loading = false,
                    )
                }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load the dashboard.") }
            }
        }
    }

    /** The card's one-tap sync, so sharing is not buried in Settings. */
    fun syncNow() {
        if (_state.value.syncing || !_state.value.sharedShop.joined) return
        viewModelScope.launch {
            _state.update { it.copy(syncing = true, syncMessage = null) }
            val result = runCatching { sync.syncNow() }
            val message = result.fold(
                onSuccess = { outcome ->
                    val sent = if (outcome.pushed == 1) "1 change sent" else "${outcome.pushed} changes sent"
                    val got = if (outcome.pulled == 0) "nothing new" else "${outcome.pulled} rows received"
                    "$sent, $got"
                },
                onFailure = { it.message ?: "Could not reach the server." },
            )
            val settings = prefs.syncSnapshot()
            val pending = runCatching { sync.pendingCount() }.getOrDefault(0)
            _state.update {
                it.copy(
                    syncing = false,
                    syncMessage = message,
                    sharedShop = SharedShopState(settings.configured, settings.joined, pending, settings.lastSyncAt),
                )
            }
        }
    }

    fun clearSyncMessage() = _state.update { it.copy(syncMessage = null) }
}
