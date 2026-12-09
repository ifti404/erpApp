package com.gammaerp.android.ui.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.Prefs
import com.gammaerp.android.data.SyncSettings
import com.gammaerp.android.data.sync.SyncConflict
import com.gammaerp.android.data.sync.SyncEngine
import com.gammaerp.android.data.sync.summary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SyncUiState(
    val settings: SyncSettings = SyncSettings(),
    val pending: Int = 0,
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    /** Rows both phones changed, waiting for the owner to pick one. */
    val conflicts: List<SyncConflict> = emptyList(),
)

@HiltViewModel
class SyncViewModel @Inject constructor(
    private val engine: SyncEngine,
    private val prefs: Prefs,
) : ViewModel() {

    private val _state = MutableStateFlow(SyncUiState())
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.sync.collect { settings -> _state.update { it.copy(settings = settings) } }
        }
        viewModelScope.launch {
            while (true) {
                runCatching { engine.pendingCount() }
                    .onSuccess { count -> _state.update { it.copy(pending = count) } }
                kotlinx.coroutines.delay(4_000)
            }
        }
        refreshConflicts()
    }

    private fun refreshConflicts() {
        viewModelScope.launch {
            val rows = runCatching { engine.conflicts(50) }.getOrDefault(emptyList())
            _state.update { it.copy(conflicts = rows) }
        }
    }

    /** Applies the owner's choice, then keeps the list honest. */
    fun resolveConflict(id: Long, useServer: Boolean) {
        // Keeping this phone's version re-queues it, which schedules a sync by itself.
        run(if (useServer) "The other phone's version was applied" else "This phone's version will be sent") {
            engine.resolveConflict(id, useServer)
            refreshConflicts()
        }
    }

    fun saveConnection(url: String, anonKey: String) {
        run("Server saved") { engine.connect(url, anonKey) }
    }

    fun signIn(email: String, password: String, createAccount: Boolean) {
        run(if (createAccount) "Account created" else "Signed in") {
            engine.signIn(email.trim(), password, createAccount)
        }
    }

    fun createShop(name: String) {
        run("This phone now owns the shared shop") { engine.createShop(name) }
    }

    fun joinShop(code: String) {
        run("Shop linked") { engine.joinShop(code) }
    }

    fun syncNow() {
        run(null) {
            val outcome = engine.syncNow()
            _state.update { it.copy(notice = outcome.summary()) }
            refreshConflicts()
        }
    }

    fun signOut() {
        run("Signed out. Everything stays on this phone.") { engine.signOut() }
    }

    fun clearMessages() = _state.update { it.copy(error = null, notice = null) }

    private fun run(notice: String?, block: suspend () -> Unit) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, notice = null) }
            try {
                block()
                _state.update { it.copy(busy = false, notice = notice ?: it.notice) }
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "That did not work.") }
            }
        }
    }
}
