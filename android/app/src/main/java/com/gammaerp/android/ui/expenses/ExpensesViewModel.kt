package com.gammaerp.android.ui.expenses

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.MoneyFlow
import com.gammaerp.android.data.Expense
import com.gammaerp.android.data.ExpensePage
import com.gammaerp.android.data.WalletData
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExpensesUiState(
    val page: ExpensePage = ExpensePage(),
    val wallets: WalletData = WalletData(),
    val loading: Boolean = true,
    val error: String? = null,
    val createOpen: Boolean = false,
    /** Set when an existing expense is being corrected. */
    val editing: Expense? = null,
    /** Set when an expense is opened to read its details. */
    val detail: Expense? = null,
    val categories: List<String> = emptyList(),
    val busy: Boolean = false,
    val formError: String? = null,
    val notice: String? = null,
) {
    val sheetOpen: Boolean get() = createOpen || editing != null
}

@HiltViewModel
class ExpensesViewModel @Inject constructor(
    private val api: LocalStore,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val _state = MutableStateFlow(
        ExpensesUiState(createOpen = savedState.get<Boolean>("create") == true),
    )
    val state: StateFlow<ExpensesUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val page = api.expenses(150)
                val wallets = runCatching { api.wallets() }.getOrDefault(WalletData())
                val categories = runCatching { api.expenseCategories() }.getOrDefault(emptyList())
                _state.update { it.copy(page = page, wallets = wallets, categories = categories, loading = false) }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load expenses.") }
            }
        }
    }

    /** Adds a category from inside the expense form and selects it at once. */
    fun addCategory(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            try {
                api.addExpenseCategory(clean)
                val categories = runCatching { api.expenseCategories() }.getOrDefault(emptyList())
                _state.update { it.copy(categories = categories, notice = "$clean added") }
            } catch (caught: Exception) {
                _state.update { it.copy(formError = caught.message ?: "Could not add that category.") }
            }
        }
    }

    fun openCreate() = _state.update { it.copy(createOpen = true, editing = null, formError = null) }

    fun closeCreate() = _state.update { it.copy(createOpen = false, editing = null, formError = null) }

    fun openDetail(expense: Expense) = _state.update { it.copy(detail = expense) }

    fun closeDetail() = _state.update { it.copy(detail = null) }

    fun openEdit(expense: Expense) =
        _state.update { it.copy(editing = expense, detail = null, createOpen = false, formError = null) }

    fun create(
        category: String,
        amountCents: Long,
        note: String,
        discountCents: Long,
        chargeCents: Long,
        accountId: Int?,
        channelId: Int?,
        createdAt: String,
        proofPath: String,
    ) {
        if (category.isBlank()) {
            _state.update { it.copy(formError = "Choose a category.") }
            return
        }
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
                api.createExpense(
                    category = category,
                    amountCents = amountCents,
                    note = note,
                    discountCents = discountCents,
                    chargeCents = chargeCents,
                    proofPath = proofPath,
                    flow = MoneyFlow(
                        accountId = account?.id,
                        accountName = account?.name.orEmpty(),
                        channelId = channel?.id,
                        channelName = channel?.name.orEmpty(),
                    ),
                    createdAt = createdAt,
                )
                _state.update { it.copy(busy = false, createOpen = false, notice = "Expense recorded") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the expense.") }
            }
        }
    }

    fun update(
        category: String,
        amountCents: Long,
        note: String,
        discountCents: Long,
        chargeCents: Long,
        accountId: Int?,
        channelId: Int?,
        createdAt: String,
        proofPath: String,
    ) {
        val editing = _state.value.editing ?: return
        if (category.isBlank()) {
            _state.update { it.copy(formError = "Choose a category.") }
            return
        }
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
                api.updateExpense(
                    id = editing.id,
                    category = category,
                    amountCents = amountCents,
                    note = note,
                    discountCents = discountCents,
                    chargeCents = chargeCents,
                    proofPath = proofPath,
                    flow = MoneyFlow(
                        accountId = account?.id,
                        accountName = account?.name.orEmpty(),
                        channelId = channel?.id,
                        channelName = channel?.name.orEmpty(),
                    ),
                    createdAt = createdAt,
                )
                _state.update { it.copy(busy = false, editing = null, notice = "Expense updated") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the expense.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}
