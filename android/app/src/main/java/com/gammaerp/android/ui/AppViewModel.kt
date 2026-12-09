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
import com.gammaerp.android.data.sync.SyncEngine
import com.gammaerp.android.data.sync.summary
import com.gammaerp.android.ui.auth.SetupDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    /** When this phone last wrote a copy on its own; 0 when it never has. */
    val lastBackupAt: Long = 0L,
    /** False until the one-time navigation hint has been dismissed. */
    val hintSeen: Boolean = true,
    /** Bumped after any local write or sync, so open screens reload themselves. */
    val dataRevision: Int = 0,
    /** What the top-bar sync button shows. */
    val syncJoined: Boolean = false,
    val syncPending: Int = 0,
    val syncBusy: Boolean = false,
    val syncMessage: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorPalette: ColorPalette = ColorPalette.TEAL,
    /** Destination keys shown in the bottom bar; empty means the default list. */
    val bottomBarKeys: List<String> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class AppViewModel @Inject constructor(
    private val store: LocalStore,
    private val prefs: Prefs,
    private val syncEngine: SyncEngine,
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
    private val lastBackupAt = MutableStateFlow(0L)
    private val syncJoined = MutableStateFlow(false)
    private val syncPending = MutableStateFlow(0)
    private val syncBusy = MutableStateFlow(false)
    private val syncMessage = MutableStateFlow<String?>(null)
    /** Auto-sync runs at most every 90 s, so opening sheets does not hammer the server. */
    private var lastAutoSyncAt = 0L
    /** The revision the last sync left behind; anything newer is a local edit. */
    private var syncedRevision = 0L
    /** True while a sync writes: its own rows must not queue another sync. */
    private var suppressChangeSync = false
    private var syncAfterWrite: Job? = null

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
        store.dataChanges,
        syncJoined,
        syncPending,
        syncBusy,
        syncMessage,
        prefs.navHintSeen,
        lastBackupAt,
        prefs.bottomBar,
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
            dataRevision = (values[11] as Long).toInt(),
            syncJoined = values[12] as Boolean,
            syncPending = values[13] as Int,
            syncBusy = values[14] as Boolean,
            syncMessage = values[15] as String?,
            hintSeen = values[16] as Boolean,
            lastBackupAt = values[17] as Long,
            bottomBarKeys = values[18] as List<String>,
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
            prefs.sync.collect { settings ->
                syncJoined.value = settings.joined
                if (settings.joined) refreshPending()
            }
        }
        viewModelScope.launch {
            lastBackupAt.value = runCatching { store.lastAutoBackupAt() }.getOrDefault(0L)
        }
        // A sale rung here should reach the other phone without anyone pressing
        // a button. Debounced, and skipped while a sync is already running. The
        // revision already on disk came from an earlier session: the resume sync
        // deals with it, so only edits made from now on queue a pass.
        viewModelScope.launch {
            syncedRevision = store.dataChanges.value
            store.dataChanges.collect { revision ->
                if (!suppressChangeSync && revision != syncedRevision) scheduleSyncAfterWrite()
            }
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
        if (written != null) {
            store.markAutoBackup()
            lastBackupAt.value = System.currentTimeMillis()
        }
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
                // Link the shared shop first: if the server refuses, nothing local is
                // written and the wizard can be corrected instead of half-set-up.
                if (draft.online) linkOnline(draft)
                store.completeSetup(
                    shopName = draft.shopName,
                    ownerName = draft.ownerName,
                    accountName = draft.accountName,
                    openingCents = draft.openingCents,
                    deliveryPartners = draft.deliveryPartners,
                    pickupNames = draft.pickupNames,
                    expenseCategories = draft.expenseCategories,
                    lockEnabled = draft.lockEnabled,
                    orderPrefix = draft.orderPrefix,
                )
                profile.value = store.profile()
                lockEnabled.value = draft.lockEnabled
                setupNeeded.value = store.needsSetup()
                if (draft.online) {
                    // Quiet: a shop with nothing in it still needs its first upload.
                    runCatching { syncEngine.syncNow() }
                }
            } catch (caught: Exception) {
                error.value = caught.message ?: "Could not set up the shop."
            } finally {
                busy.value = false
            }
        }
    }

    /**
     * Signs in during setup, creating the account when it does not exist yet,
     * then creates or joins the shared shop. Throws with a message the owner can act on.
     */
    private suspend fun linkOnline(draft: SetupDraft) {
        syncEngine.connect(draft.serverUrl, draft.anonKey)
        val existing = runCatching {
            syncEngine.signIn(draft.email, draft.password, createAccount = false)
        }
        if (existing.isFailure) syncEngine.signIn(draft.email, draft.password, createAccount = true)
        if (draft.createOnlineShop) {
            syncEngine.createShop(draft.shopName)
        } else {
            syncEngine.joinShop(draft.shopCode)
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

    fun setBottomBar(keys: List<String>) {
        viewModelScope.launch { prefs.setBottomBar(keys) }
    }

    fun dismissError() {
        error.value = null
    }

    /* ------------------------------------------------------------------ sync */

    private suspend fun refreshPending() {
        syncPending.value = runCatching { syncEngine.pendingCount() }.getOrDefault(0)
    }

    /** The header button: one tap sends and receives, then says what happened. */
    fun syncNow() {
        if (syncBusy.value) return
        viewModelScope.launch {
            if (!prefs.syncSnapshot().joined) {
                syncMessage.value = "Set up the shared shop first."
                return@launch
            }
            runSync(announce = true)
        }
    }

    /**
     * Quiet sync when the app comes back to the front: the other phone's work
     * shows up without anyone pressing a button. Failures stay silent — the
     * header button is there when the user wants to know why.
     */
    fun maybeAutoSync() {
        viewModelScope.launch {
            val settings = prefs.syncSnapshot()
            syncJoined.value = settings.joined
            if (!settings.joined || syncBusy.value) return@launch
            val now = System.currentTimeMillis()
            if (now - lastAutoSyncAt < AUTO_SYNC_INTERVAL_MS) return@launch
            lastAutoSyncAt = now
            runSync(announce = false)
        }
    }

    fun clearSyncMessage() {
        syncMessage.value = null
    }

    /** Two and a half seconds after the last change, when the shop is linked. */
    private fun scheduleSyncAfterWrite() {
        syncAfterWrite?.cancel()
        syncAfterWrite = viewModelScope.launch {
            delay(AUTO_SYNC_DEBOUNCE_MS)
            if (!prefs.syncSnapshot().joined) return@launch
            // A save made during a running sync still gets its own pass, but a
            // stuck one must not hold this job forever.
            var waited = 0
            while (syncBusy.value && waited < AUTO_SYNC_MAX_WAIT_TICKS) {
                delay(AUTO_SYNC_WAIT_TICK_MS)
                waited++
            }
            if (syncBusy.value) return@launch
            runSync(announce = false)
        }
    }

    /**
     * The one place a sync runs: busy flag, self-write suppression, pending dot
     * and revision bookkeeping. [announce] is true only for the header button;
     * the quiet passes keep failures to themselves.
     */
    private suspend fun runSync(announce: Boolean) {
        val before = store.dataChanges.value
        syncBusy.value = true
        suppressChangeSync = true
        try {
            val outcome = syncEngine.syncNow()
            lastAutoSyncAt = System.currentTimeMillis()
            if (announce) syncMessage.value = outcome.summary()
        } catch (caught: Exception) {
            // Offline is the normal case; the change stays queued for the next try.
            if (announce) syncMessage.value = caught.message ?: "Could not reach the server."
        } finally {
            // A write made during the pass was not part of it: leave the revision
            // unsynced so the next edit or resume sends it, rather than claiming
            // it already went out.
            if (store.dataChanges.value == before) syncedRevision = before
            suppressChangeSync = false
            syncBusy.value = false
            refreshPending()
        }
    }

    fun dismissNavigationHint() {
        viewModelScope.launch { prefs.setNavHintSeen(true) }
    }

    private companion object {
        const val AUTO_SYNC_INTERVAL_MS = 90_000L
        const val AUTO_SYNC_DEBOUNCE_MS = 2_500L
        const val AUTO_SYNC_WAIT_TICK_MS = 500L
        const val AUTO_SYNC_MAX_WAIT_TICKS = 20
    }
}
