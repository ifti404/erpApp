package com.gammaerp.android.ui.settings

import android.app.KeyguardManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.Prefs
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.data.local.DeliveryMethod
import com.gammaerp.android.data.local.LocalStore
import kotlinx.coroutines.flow.update
import com.gammaerp.android.domain.parseAmount
import com.gammaerp.android.domain.plainAmount
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountDraft(val id: Int = 0, val name: String = "", val opening: String = "")

data class ChannelDraft(
    val id: Int = 0,
    val accountId: Int = 0,
    val accountName: String = "",
    val name: String = "",
)

data class MethodDraft(
    val id: Int = 0,
    val name: String = "",
    val group: String = "Courier",
)

data class SettingsUiState(
    val wallets: WalletData = WalletData(),
    val deliveryMethods: List<DeliveryMethod> = emptyList(),
    val categories: List<String> = emptyList(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val accountDraft: AccountDraft? = null,
    val channelDraft: ChannelDraft? = null,
    val methodDraft: MethodDraft? = null,
    val clearOpen: Boolean = false,
    val clearing: Boolean = false,
    val lockEnabled: Boolean = false,
    /** True on a phone that joined another phone's shop: it may not wipe or restore. */
    val sharedMember: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val store: LocalStore,
    private val prefs: Prefs,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                coroutineScope {
                    val wallets = async { store.wallets() }
                    val methods = async { store.deliveryMethods() }
                    val categories = async { store.expenseCategories() }
                    val lock = async { store.flag("app_lock") == "1" }
                    val sync = async { prefs.syncSnapshot() }
                    val shared = sync.await()
                    _state.update {
                        it.copy(
                            wallets = wallets.await(),
                            deliveryMethods = methods.await(),
                            categories = categories.await(),
                            lockEnabled = lock.await(),
                            sharedMember = shared.joined && !shared.isOwner,
                            loading = false,
                        )
                    }
                }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load settings.") }
            }
        }
    }

    /** The app lock leans on the phone's own screen lock, so no PIN is stored here. */
    fun setLock(enabled: Boolean) {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (enabled && keyguard?.isDeviceSecure != true) {
            _state.update { it.copy(error = "Set a PIN, pattern or fingerprint on this phone first.") }
            return
        }
        viewModelScope.launch {
            runCatching { store.setFlag("app_lock", if (enabled) "1" else "0") }
                .onSuccess {
                    _state.update {
                        it.copy(
                            lockEnabled = enabled,
                            notice = if (enabled) "App lock is on" else "App lock is off",
                        )
                    }
                }
                .onFailure { caught -> _state.update { it.copy(error = caught.message) } }
        }
    }

    fun saveShop(name: String, owner: String) {
        if (name.isBlank()) {
            _state.update { it.copy(error = "Shop name is required.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, notice = null) }
            try {
                store.renameShop(name)
                store.renameOwner(owner)
                _state.update { it.copy(busy = false, notice = "Shop details saved") }
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not save the shop.") }
            }
        }
    }

    /* -------------------------------------------------------------- accounts */

    fun openAccount(id: Int? = null) {
        val account = _state.value.wallets.accounts.firstOrNull { it.id == id }
        _state.update {
            it.copy(
                accountDraft = AccountDraft(
                    id = account?.id ?: 0,
                    name = account?.name.orEmpty(),
                    opening = account?.let { saved ->
                        if (saved.openingCents > 0) plainAmount(saved.openingCents) else ""
                    }.orEmpty(),
                ),
                error = null,
            )
        }
    }

    fun closeAccount() = _state.update { it.copy(accountDraft = null) }

    fun saveAccount(name: String, opening: String) {
        if (name.isBlank()) {
            _state.update { it.copy(error = "Give the account a name.") }
            return
        }
        val draft = _state.value.accountDraft ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val openingCents = parseAmount(opening) ?: 0L
                if (draft.id == 0) {
                    store.createAccount(name, openingCents)
                } else {
                    store.updateAccount(draft.id, name, openingCents)
                }
                _state.update { it.copy(busy = false, accountDraft = null, notice = "Account saved") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not save the account.") }
            }
        }
    }

    fun deleteAccount(id: Int) {
        viewModelScope.launch {
            try {
                store.deleteAccount(id)
                _state.update { it.copy(notice = "Account deleted") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(error = caught.message ?: "Could not delete the account.") }
            }
        }
    }

    fun openChannel(accountId: Int, id: Int? = null) {
        val account = _state.value.wallets.accounts.firstOrNull { it.id == accountId }
        val channel = _state.value.wallets.channels.firstOrNull { it.id == id }
        _state.update {
            it.copy(
                channelDraft = ChannelDraft(
                    id = channel?.id ?: 0,
                    accountId = accountId,
                    accountName = account?.name.orEmpty(),
                    name = channel?.name.orEmpty(),
                ),
                error = null,
            )
        }
    }

    fun closeChannel() = _state.update { it.copy(channelDraft = null) }

    fun saveChannel(name: String) {
        if (name.isBlank()) {
            _state.update { it.copy(error = "Give the channel a name.") }
            return
        }
        val draft = _state.value.channelDraft ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                if (draft.id == 0) {
                    store.createChannel(draft.accountId, name)
                } else {
                    store.updateChannel(draft.id, name)
                }
                _state.update { it.copy(busy = false, channelDraft = null, notice = "Channel saved") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not save the channel.") }
            }
        }
    }

    fun deleteChannel(id: Int) {
        viewModelScope.launch {
            try {
                store.deleteChannel(id)
                _state.update { it.copy(notice = "Channel deleted") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(error = caught.message ?: "Could not delete the channel.") }
            }
        }
    }

    /* ----------------------------------------------------- delivery methods */

    fun openMethod(id: Int? = null) {
        val method = _state.value.deliveryMethods.firstOrNull { it.id == id }
        _state.update {
            it.copy(
                methodDraft = MethodDraft(
                    id = method?.id ?: 0,
                    name = method?.name.orEmpty(),
                    group = method?.group ?: "Courier",
                ),
                error = null,
            )
        }
    }

    fun closeMethod() = _state.update { it.copy(methodDraft = null) }

    fun saveMethod(name: String, group: String) {
        if (name.isBlank()) {
            _state.update { it.copy(error = "Give the delivery method a name.") }
            return
        }
        val draft = _state.value.methodDraft ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                if (draft.id == 0) {
                    store.addDeliveryMethod(name, group)
                } else {
                    store.updateDeliveryMethod(draft.id, name, group)
                }
                _state.update { it.copy(busy = false, methodDraft = null, notice = "Delivery method saved") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not save the method.") }
            }
        }
    }

    fun deleteMethod(id: Int) {
        viewModelScope.launch {
            try {
                store.deleteDeliveryMethod(id)
                _state.update { it.copy(notice = "Delivery method removed") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(error = caught.message ?: "Could not remove the method.") }
            }
        }
    }

    /* ------------------------------------------------------ expense categories */

    fun addCategory(name: String) {
        if (name.isBlank()) {
            _state.update { it.copy(error = "Give the category a name.") }
            return
        }
        viewModelScope.launch {
            try {
                store.addExpenseCategory(name.trim())
                _state.update { it.copy(notice = "Category saved") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(error = caught.message ?: "Could not save the category.") }
            }
        }
    }

    fun deleteCategory(name: String) {
        viewModelScope.launch {
            try {
                store.deleteExpenseCategory(name)
                _state.update { it.copy(notice = "$name removed") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(error = caught.message ?: "Could not remove the category.") }
            }
        }
    }

    /* ---------------------------------------------------------------- reset */

    fun askClear() = _state.update { it.copy(clearOpen = true, error = null) }

    fun cancelClear() = _state.update { it.copy(clearOpen = false) }

    fun clearEverything() {
        viewModelScope.launch {
            _state.update { it.copy(clearing = true, clearOpen = false) }
            try {
                store.clearEverything()
                _state.update { it.copy(clearing = false, notice = "Everything cleared") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(clearing = false, error = caught.message ?: "Could not clear the data.") }
            }
        }
    }

    fun clearMessages() = _state.update { it.copy(error = null, notice = null) }
}
