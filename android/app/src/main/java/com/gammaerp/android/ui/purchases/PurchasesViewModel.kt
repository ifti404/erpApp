package com.gammaerp.android.ui.purchases

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.MoneyFlow
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.data.Product
import com.gammaerp.android.data.Purchase
import com.gammaerp.android.data.PurchaseLineInput
import com.gammaerp.android.data.PurchasesPage
import com.gammaerp.android.data.Supplier
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.ui.parties.PaymentInput
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DraftLine(
    val productId: Int,
    val name: String,
    val qty: Int,
    val unitCostCents: Long,
)

data class PurchasesUiState(
    val page: PurchasesPage = PurchasesPage(),
    val suppliers: List<Supplier> = emptyList(),
    val products: List<Product> = emptyList(),
    val wallets: WalletData = WalletData(),
    val loading: Boolean = true,
    val error: String? = null,
    val createOpen: Boolean = false,
    /** Set when a saved purchase is opened to read its details. */
    val detail: Purchase? = null,
    /** Set when the paid amount, note or date of a saved purchase is corrected. */
    val editing: Purchase? = null,
    val initialLines: List<DraftLine> = emptyList(),
    val supplierOpen: Boolean = false,
    val payTarget: Supplier? = null,
    val busy: Boolean = false,
    val formError: String? = null,
    val notice: String? = null,
    val draftApplied: Boolean = false,
)

@HiltViewModel
class PurchasesViewModel @Inject constructor(
    private val api: LocalStore,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val lowStockDraft = savedState.get<String>("draft") == "low"

    private val _state = MutableStateFlow(PurchasesUiState())
    val state: StateFlow<PurchasesUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                coroutineScope {
                    val page = async { api.purchases(100) }
                    val suppliers = async { api.suppliers() }
                    val products = async { api.products() }
                    val wallets = async { runCatching { api.wallets() }.getOrDefault(WalletData()) }
                    val purchasePage = page.await()
                    val supplierList = suppliers.await()
                    val productList = products.await()
                    val walletData = wallets.await()
                    _state.update { state ->
                        var next = state.copy(
                            page = purchasePage,
                            suppliers = supplierList,
                            products = productList,
                            wallets = walletData,
                            loading = false,
                        )
                        if (lowStockDraft && !state.draftApplied && productList.isNotEmpty()) {
                            val lines = productList
                                .filter { it.stock <= it.lowStock }
                                .map {
                                    DraftLine(
                                        productId = it.id,
                                        name = it.name,
                                        qty = (it.lowStock - it.stock).coerceAtLeast(1),
                                        unitCostCents = it.costCents,
                                    )
                                }
                            next = next.copy(
                                draftApplied = true,
                                initialLines = lines,
                                createOpen = lines.isNotEmpty(),
                            )
                        }
                        next
                    }
                }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load purchases.") }
            }
        }
    }

    fun openCreate() = _state.update { it.copy(createOpen = true, initialLines = emptyList(), formError = null) }

    fun closeCreate() = _state.update { it.copy(createOpen = false, initialLines = emptyList(), formError = null) }

    fun openDetail(purchase: Purchase) = _state.update { it.copy(detail = purchase) }

    fun closeDetail() = _state.update { it.copy(detail = null) }

    fun openEdit(purchase: Purchase) =
        _state.update { it.copy(editing = purchase, detail = null, formError = null) }

    fun closeEdit() = _state.update { it.copy(editing = null, formError = null) }

    fun update(
        paidCents: Long,
        note: String,
        discountCents: Long,
        chargeCents: Long,
        accountId: Int?,
        channelId: Int?,
        createdAt: String,
        proofPath: String,
    ) {
        val editing = _state.value.editing ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                val wallets = _state.value.wallets
                val account = wallets.account(accountId)
                val channel = wallets.channelsFor(accountId).firstOrNull { it.id == channelId }
                api.updatePurchase(
                    id = editing.id,
                    paidCents = paidCents,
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
                _state.update { it.copy(busy = false, editing = null, notice = "Purchase updated") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the purchase.") }
            }
        }
    }

    fun openSupplierForm() = _state.update { it.copy(supplierOpen = true, formError = null) }

    fun closeSupplierForm() = _state.update { it.copy(supplierOpen = false, formError = null) }

    fun createSupplier(party: NewParty) {
        if (party.name.isBlank()) {
            _state.update { it.copy(formError = "A supplier name is required.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                api.createSupplier(party)
                _state.update { it.copy(busy = false, supplierOpen = false, notice = "Supplier added") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the supplier.") }
            }
        }
    }

    fun createPurchase(
        items: List<PurchaseLineInput>,
        paidCents: Long,
        note: String,
        supplierId: Int?,
        newSupplier: NewParty?,
        discountCents: Long,
        chargeCents: Long,
        accountId: Int?,
        channelId: Int?,
        createdAt: String,
        proofPath: String,
    ) {
        if (items.isEmpty()) {
            _state.update { it.copy(formError = "Add at least one product to the purchase.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                val wallets = _state.value.wallets
                val account = wallets.account(accountId)
                val channel = wallets.channelsFor(accountId).firstOrNull { it.id == channelId }
                val purchase = api.createPurchase(
                    items = items,
                    paidCents = paidCents,
                    note = note,
                    supplierId = supplierId,
                    newSupplier = newSupplier,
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
                _state.update {
                    it.copy(
                        busy = false,
                        createOpen = false,
                        initialLines = emptyList(),
                        notice = "Purchase recorded",
                    )
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not record the purchase.") }
            }
        }
    }

    fun selectPayTarget(supplier: Supplier) = _state.update { it.copy(payTarget = supplier, formError = null) }

    fun closePay() = _state.update { it.copy(payTarget = null, formError = null) }

    fun pay(input: PaymentInput) {
        val supplier = _state.value.payTarget ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                api.addSupplierPayment(
                    id = supplier.id,
                    amountCents = input.amountCents,
                    method = input.method,
                    note = input.note,
                    chargeCents = input.chargeCents,
                    flow = MoneyFlow(
                        accountId = input.accountId,
                        accountName = input.accountName,
                        channelId = input.channelId,
                        channelName = input.channelName,
                    ),
                )
                _state.update {
                    it.copy(busy = false, payTarget = null, notice = "Paid ${supplier.name}")
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not save the payment.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}
