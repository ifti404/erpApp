package com.gammaerp.android.ui.sales

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.KpiMode
import com.gammaerp.android.data.Prefs
import com.gammaerp.android.data.Sale
import com.gammaerp.android.data.SaleEditLine
import com.gammaerp.android.data.Product
import com.gammaerp.android.data.DeliveryStatus
import com.gammaerp.android.data.SalesRange
import com.gammaerp.android.data.SalesSummary
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.domain.KpiKey
import com.gammaerp.android.domain.SaleFilters
import com.gammaerp.android.domain.SaleStatusFilter
import com.gammaerp.android.domain.SalesKpi
import com.gammaerp.android.domain.filterSales
import com.gammaerp.android.domain.salesKpis
import com.gammaerp.android.domain.statusForKpi
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SalesUiState(
    val range: SalesRange = SalesRange.ALL,
    val query: String = "",
    val status: SaleStatusFilter = SaleStatusFilter.ALL,
    val delivery: String = "",
    val customer: String = "",
    val account: String = "",
    val channel: String = "",
    val wallets: WalletData = WalletData(),
    val deliveryMethods: List<String> = emptyList(),
    val kpiMode: KpiMode = KpiMode.COUNT,
    val orders: List<Sale> = emptyList(),
    val summary: SalesSummary = SalesSummary(),
    val loading: Boolean = true,
    val error: String? = null,
    val selected: Sale? = null,
    val editing: Sale? = null,
    val editProducts: List<Product> = emptyList(),
    val reverseTarget: Sale? = null,
    val filtersOpen: Boolean = false,
    val busy: Boolean = false,
    val notice: String? = null,
) {
    val filters: SaleFilters get() = SaleFilters(status, delivery, range, customer, account, channel)

    val visible: List<Sale> get() = filterSales(orders, filters)

    val kpis: List<SalesKpi> get() = salesKpis(orders)
}

@HiltViewModel
class SalesViewModel @Inject constructor(
    private val api: LocalStore,
    private val prefs: Prefs,
) : ViewModel() {

    private val _state = MutableStateFlow(SalesUiState())
    val state: StateFlow<SalesUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            prefs.kpiMode.collect { mode -> _state.update { it.copy(kpiMode = mode) } }
        }
        load()
        viewModelScope.launch {
            runCatching { api.wallets() }.getOrNull()?.let { data ->
                _state.update { it.copy(wallets = data) }
            }
            runCatching { api.deliveryMethods() }.getOrNull()?.let { methods ->
                _state.update { it.copy(deliveryMethods = methods.map { method -> method.name }) }
            }
        }
    }

    fun setKpiMode(mode: KpiMode) {
        viewModelScope.launch { prefs.setKpiMode(mode) }
    }

    /** Applies the filter encoded in the navigation route (used by KPI links). */
    fun setStatusFromNav(value: String) {
        val filter = runCatching { SaleStatusFilter.valueOf(value) }.getOrDefault(SaleStatusFilter.ALL)
        _state.update { if (it.status == filter) it else it.copy(status = filter) }
    }

    fun networkLabel(): String = _state.value.range.label

    fun onQueryChange(value: String) {
        _state.update { it.copy(query = value) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(300)
            load()
        }
    }

    fun onKpiClick(key: KpiKey) {
        _state.update { it.copy(status = statusForKpi(key)) }
    }

    fun openFilters() = _state.update { it.copy(filtersOpen = true) }

    fun closeFilters() = _state.update { it.copy(filtersOpen = false) }

    fun applyFilters(filters: SaleFilters) {
        val current = _state.value
        val needsReload = current.delivery != filters.delivery || current.range != filters.range
        _state.update {
            it.copy(
                status = filters.status,
                delivery = filters.delivery,
                range = filters.range,
                customer = filters.customer,
                account = filters.account,
                channel = filters.channel,
                filtersOpen = false,
            )
        }
        if (needsReload) load()
    }

    fun clearStatus() = _state.update { it.copy(status = SaleStatusFilter.ALL) }

    fun clearCustomer() = _state.update { it.copy(customer = "") }

    fun clearAccount() = _state.update { it.copy(account = "", channel = "") }

    fun clearChannel() = _state.update { it.copy(channel = "") }

    fun clearDelivery() {
        _state.update { it.copy(delivery = "") }
        load()
    }

    fun clearRange() {
        _state.update { it.copy(range = SalesRange.ALL) }
        load()
    }

    fun select(sale: Sale) = _state.update { it.copy(selected = sale) }

    fun closeDetail() = _state.update { it.copy(selected = null) }

    fun edit(sale: Sale) {
        if (sale.payoutId != null || sale.isReversed) return
        _state.update { it.copy(selected = null, editing = sale, editProducts = emptyList()) }
        viewModelScope.launch { _state.update { it.copy(editProducts = api.products(includeInactive = true)) } }
    }
    fun closeEdit() = _state.update { it.copy(editing = null, editProducts = emptyList()) }
    fun saveEdit(lines: List<SaleEditLine>, customerName: String, phone: String, address: String, deliveryMethod: String, discount: Long, delivery: Long, advance: Long, cod: Long, note: String, createdAt: String, trackingId: String) {
        val sale = _state.value.editing ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                api.updateSale(sale.id, lines, customerName, phone, address, deliveryMethod, discount, delivery, advance, cod, note, createdAt, trackingId)
                _state.update { it.copy(busy = false, editing = null, notice = "${sale.orderLabel} updated") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not update this order.") }
            }
        }
    }

    fun askReverse(sale: Sale) = _state.update { it.copy(reverseTarget = sale, selected = null) }

    fun cancelReverse() = _state.update { it.copy(reverseTarget = null) }

    fun setDeliveryStatus(sale: Sale, status: DeliveryStatus) {
        viewModelScope.launch {
            try {
                api.setSaleDeliveryStatus(sale.id, status)
                _state.update { it.copy(selected = null, notice = "${sale.orderLabel} · ${status.label}") }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(error = caught.message ?: "Could not update the delivery status.") }
            }
        }
    }

    fun undoStatusFilter() = clearStatus()

    fun load() {
        val current = _state.value
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val page = api.sales(
                    query = current.query.trim(),
                    delivery = current.delivery,
                    range = current.range,
                    limit = 300,
                    status = current.filters.status,
                    account = current.filters.account,
                    channel = current.filters.channel,
                )
                _state.update { it.copy(orders = page.sales, summary = page.summary, loading = false) }
            } catch (caught: Exception) {
                _state.update {
                    it.copy(loading = false, error = caught.message ?: "Could not load orders.")
                }
            }
        }
    }

    /** Collects part or all of an order's remaining due and clears it. */
    fun payDue(
        sale: Sale,
        amountCents: Long,
        method: String,
        chargeCents: Long,
        accountId: Int?,
        channelId: Int?,
        note: String,
        createdAt: String,
    ) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val wallets = _state.value.wallets
                val account = wallets.account(accountId)
                val channel = wallets.channelsFor(accountId).firstOrNull { it.id == channelId }
                api.recordSaleDue(
                    saleId = sale.id,
                    amountCents = amountCents,
                    method = method,
                    chargeCents = chargeCents,
                    note = note,
                    flow = com.gammaerp.android.data.local.MoneyFlow(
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
                        selected = null,
                        notice = "${sale.orderLabel} payment recorded",
                    )
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not record the payment.") }
            }
        }
    }

    fun reverse(kind: String, note: String, returnChargeCents: Long = 0, accountId: Int? = null, channelId: Int? = null) {
        val sale = _state.value.reverseTarget ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val wallets = _state.value.wallets
                val account = wallets.account(accountId)
                val channel = wallets.channelsFor(accountId).firstOrNull { it.id == channelId }
                api.reverseSale(
                    sale.id,
                    kind,
                    note,
                    returnChargeCents = returnChargeCents,
                    flow = com.gammaerp.android.data.local.MoneyFlow(
                        accountId = account?.id,
                        accountName = account?.name.orEmpty(),
                        channelId = channel?.id,
                        channelName = channel?.name.orEmpty(),
                    ),
                )
                val label = if (kind == "returned") "returned" else "voided"
                _state.update {
                    it.copy(
                        busy = false,
                        reverseTarget = null,
                        notice = "${sale.orderLabel} $label · stock returned",
                    )
                }
                load()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not reverse the order.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }

    fun dismissError() = _state.update { it.copy(error = null) }
}
