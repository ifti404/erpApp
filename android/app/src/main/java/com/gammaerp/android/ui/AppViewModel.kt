package com.gammaerp.android.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.Prefs
import com.gammaerp.android.data.ThemeMode
import com.gammaerp.android.data.ColorPalette
import com.gammaerp.android.data.local.AutoBackup
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.ShopProfile
import com.gammaerp.android.ui.auth.SetupDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppUiState(
    val loading: Boolean = true,
    val setupNeeded: Boolean = false,
    val shopName: String = "",
    val ownerName: String = "",
    val profilePhoto: String = "",
    val lockEnabled: Boolean = false,
    val vibrationEnabled: Boolean = true,
    val dataWarning: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorPalette: ColorPalette = ColorPalette.TEAL,
    val busy: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class AppViewModel @Inject constructor(
    private val store: LocalStore,
    private val prefs: Prefs,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val profile = MutableStateFlow<ShopProfile?>(null)
    private val loading = MutableStateFlow(true)
    private val busy = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)
    private val photo = MutableStateFlow("")
    private val lockEnabled = MutableStateFlow(false)
    private val vibrationEnabled = MutableStateFlow(true)
    private val dataWarning = MutableStateFlow<String?>(null)
    private val setupNeeded = MutableStateFlow(false)

    val state: StateFlow<AppUiState> = combine(
        profile,
        prefs.themeMode,
        prefs.colorPalette,
        loading,
        busy,
        error,
        photo,
        lockEnabled,
        vibrationEnabled,
        dataWarning,
        setupNeeded,
    ) { values ->
        val shop = values[0] as ShopProfile?
        val theme = values[1] as ThemeMode
        val palette = values[2] as ColorPalette
        val isLoading = values[3] as Boolean
        val isBusy = values[4] as Boolean
        val message = values[5] as String?
        AppUiState(
            loading = isLoading,
            setupNeeded = values[10] as Boolean,
            shopName = shop?.shopName.orEmpty(),
            ownerName = shop?.ownerName.orEmpty(),
            profilePhoto = values[6] as String,
            lockEnabled = values[7] as Boolean,
            vibrationEnabled = values[8] as Boolean,
            dataWarning = values[9] as String?,
            themeMode = theme,
            colorPalette = palette,
            busy = isBusy,
            error = message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppUiState(),
    )

    init {
        viewModelScope.launch {
            profile.value = store.profile()
            setupNeeded.value = runCatching { store.needsSetup() }.getOrDefault(false)
            photo.value = runCatching { store.profileInfo()?.photoPath.orEmpty() }.getOrDefault("")
            lockEnabled.value = runCatching { store.flag("app_lock") == "1" }.getOrDefault(false)
            vibrationEnabled.value = runCatching { prefs.vibrationEnabled.first() }.getOrDefault(true)
            loading.value = false
            // A weekly integrity check is cheap here: the file is a few MB at most.
            val sound = runCatching { store.integrityOk() }.getOrDefault(true)
            if (!sound) {
                dataWarning.value = "The shop file did not pass its check. Export a backup now."
            }
            runCatching { autoBackupIfDue() }
        }
        viewModelScope.launch {
            store.shopChanges.drop(1).collect {
                profile.value = store.profile()
                setupNeeded.value = runCatching { store.needsSetup() }.getOrDefault(false)
                photo.value = runCatching { store.profileInfo()?.photoPath.orEmpty() }.getOrDefault(photo.value)
            }
        }
    }

    /**
     * Runs at most once a day, when the app is opened. Writing into Downloads
     * means the copy survives the phone even if this app is uninstalled.
     */
    private suspend fun autoBackupIfDue() {
        if (!store.autoBackupDue()) return
        val document = store.backup()
        val written = withContext(Dispatchers.IO) { AutoBackup.write(context, document.raw) }
        if (written != null) store.markAutoBackup()
    }

    fun createShop(shopName: String, ownerName: String) {
        if (shopName.isBlank()) {
            error.value = "Give the shop a name."
            return
        }
        viewModelScope.launch {
            busy.value = true
            error.value = null
            try {
                store.createShop(shopName, ownerName)
                profile.value = store.profile()
                setupNeeded.value = store.needsSetup()
            } catch (caught: Exception) {
                error.value = caught.message ?: "Could not set up the shop."
            } finally {
                busy.value = false
            }
        }
    }

    /** The wizard's single submit: one transaction, then the app opens. */
    fun completeSetup(draft: SetupDraft) {
        if (draft.shopName.isBlank()) {
            error.value = "Give the shop a name."
            return
        }
        viewModelScope.launch {
            busy.value = true
            error.value = null
            try {
                store.completeSetup(
                    shopName = draft.shopName,
                    ownerName = draft.ownerName,
                    accountName = draft.accountName,
                    openingCents = draft.openingCents,
                    deliveryPartners = draft.deliveryPartners,
                    expenseCategories = draft.expenseCategories,
                    lockEnabled = draft.lockEnabled,
                    orderPrefix = draft.orderPrefix,
                    selfPickupName = draft.selfPickupName,
                )
                profile.value = store.profile()
                lockEnabled.value = draft.lockEnabled
                setupNeeded.value = store.needsSetup()
            } catch (caught: Exception) {
                error.value = caught.message ?: "Could not set up the shop."
            } finally {
                busy.value = false
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        vibrationEnabled.value = enabled
        viewModelScope.launch { prefs.setVibrationEnabled(enabled) }
    }

    fun setColorPalette(palette: ColorPalette) {
        viewModelScope.launch { prefs.setColorPalette(palette) }
    }

    fun dismissError() {
        error.value = null
    }
}
