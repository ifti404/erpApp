package com.cashbook.android.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cashbook.android.data.CashbookRepository
import com.cashbook.android.domain.Entry
import com.cashbook.android.domain.Ledger
import com.cashbook.android.domain.Pot
import com.cashbook.android.domain.TxnType
import com.cashbook.android.domain.shiftMonth
import com.cashbook.android.domain.todayIso
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class SheetSeed(
    val type: TxnType = TxnType.OUT,
    val fromPotId: String? = null,
    val toPotId: String? = null,
    val editing: Entry? = null,
)

/** A fresh [id] per deletion so the snackbar re-shows for each one. */
data class UndoPrompt(val id: Long, val message: String)

data class UiState(
    val pots: List<Pot> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val categories: List<String> = emptyList(),
    val labels: List<String> = emptyList(),
    val loading: Boolean = true,
    val month: String = todayIso().take(7),
    val ledger: Ledger? = null,
    val sheet: SheetSeed? = null,
    val undo: UndoPrompt? = null,
    val snapshotAt: Long? = null,
    val message: String? = null,
)

@HiltViewModel
class CashbookViewModel @Inject constructor(
    private val repo: CashbookRepository,
) : ViewModel() {

    private data class Core(
        val pots: List<Pot>,
        val entries: List<Entry>,
        val categories: List<String>,
        val labels: List<String>,
        val snapshotAt: Long?,
    )

    private val monthFlow = MutableStateFlow(todayIso().take(7))
    private val ledgerFlow = MutableStateFlow<Ledger?>(null)
    private val sheetFlow = MutableStateFlow<SheetSeed?>(null)
    private val undoFlow = MutableStateFlow<UndoPrompt?>(null)
    private var undoAction: (() -> Unit)? = null
    private var undoSeq = 0L

    private val coreFlow = combine(
        repo.pots,
        repo.entries,
        repo.categories,
        repo.labels,
        repo.snapshotAt,
    ) { pots, entries, categories, labels, snapshotAt ->
        Core(pots, entries, categories, labels, snapshotAt)
    }

    private val viewFlow = combine(monthFlow, ledgerFlow) { month, ledger -> month to ledger }
    private val auxFlow = combine(sheetFlow, undoFlow) { sheet, undo -> sheet to undo }

    val state: StateFlow<UiState> = combine(
        coreFlow,
        viewFlow,
        auxFlow,
        repo.error,
    ) { core, view, aux, error ->
        UiState(
            pots = core.pots,
            entries = core.entries,
            categories = core.categories,
            labels = core.labels,
            loading = false,
            month = view.first,
            ledger = view.second,
            sheet = aux.first,
            undo = aux.second,
            snapshotAt = core.snapshotAt,
            message = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UiState(),
    )

    fun setMonth(month: String) {
        monthFlow.value = month
    }

    fun goMonth(delta: Int) {
        monthFlow.value = shiftMonth(monthFlow.value, delta)
    }

    fun setLedger(ledger: Ledger?) {
        ledgerFlow.value = ledger
    }

    fun openEntry(type: TxnType = TxnType.OUT, from: String? = null, to: String? = null) {
        sheetFlow.value = SheetSeed(type = type, fromPotId = from, toPotId = to)
    }

    fun openEdit(entry: Entry) {
        sheetFlow.value = SheetSeed(editing = entry, type = entry.type)
    }

    fun closeSheet() {
        sheetFlow.value = null
    }

    fun saveEntry(entry: Entry) {
        repo.saveEntry(entry)
        sheetFlow.value = null
    }

    fun deleteEntry(entry: Entry) {
        repo.deleteEntry(entry.id)
        sheetFlow.value = null
        offerUndo("Entry deleted") { repo.saveEntry(entry) }
    }

    private fun offerUndo(message: String, action: () -> Unit) {
        undoAction = action
        undoSeq += 1
        undoFlow.value = UndoPrompt(undoSeq, message)
    }

    fun undoLast() {
        val action = undoAction
        undoAction = null
        undoFlow.value = null
        action?.invoke()
    }

    fun dismissUndo() {
        undoAction = null
        undoFlow.value = null
    }

    fun savePot(pot: Pot) {
        repo.upsertPot(pot)
    }

    fun deletePot(pot: Pot): String? {
        val error = repo.deletePot(pot)
        if (error == null) offerUndo("${pot.name} deleted") { repo.upsertPot(pot) }
        return error
    }

    fun addCategory(name: String): String? = repo.addCategory(name)

    fun removeCategory(name: String) = repo.removeCategory(name)

    fun addLabel(name: String): String? = repo.addLabel(name)

    fun removeLabel(name: String) = repo.removeLabel(name)

    fun eraseAll() {
        repo.eraseAll()
        offerUndo("Everything erased") { repo.undoDestructive() }
    }

    fun exportJson(): String = repo.exportJson()

    fun importJson(text: String): String? = repo.importJson(text)

    fun undoDestructive(): String? = repo.undoDestructive()
}
