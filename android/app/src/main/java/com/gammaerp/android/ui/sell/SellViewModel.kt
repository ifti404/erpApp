package com.gammaerp.android.ui.sell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gammaerp.android.data.Customer
import com.gammaerp.android.data.NewParty
import com.gammaerp.android.data.Product
import com.gammaerp.android.data.ProductVariant
import com.gammaerp.android.data.WalletData
import com.gammaerp.android.data.local.DeliveryMethod
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.MoneyFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CartLine(
    val productId: Int,
    val name: String,
    val priceCents: Long,
    val qty: Int,
    val stock: Int,
    val variantId: Int? = null,
    val variantLabel: String = "",
)

data class SellUiState(
    val products: List<Product> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val query: String = "",
    val cart: List<CartLine> = emptyList(),
    val sheetOpen: Boolean = false,
    val busy: Boolean = false,
    val formError: String? = null,
    val notice: String? = null,
    val phoneQuery: String = "",
    val phoneMatch: Customer? = null,
    val searchingPhone: Boolean = false,
    val selectedCustomer: Customer? = null,
    val wallets: WalletData = WalletData(),
    /** Every saved method, courier or not, with its group so the picker can label it. */
    val deliveryMethods: List<DeliveryMethod> = emptyList(),
    val accountId: Int? = null,
    val channelId: Int? = null,
) {
    val visibleProducts: List<Product>
        get() {
            val term = query.trim()
            if (term.isEmpty()) return products
            return products.filter {
                it.name.contains(term, ignoreCase = true) ||
                    it.sku.contains(term, ignoreCase = true) ||
                    it.category.contains(term, ignoreCase = true)
            }
        }

    val subtotalCents: Long get() = cart.sumOf { it.priceCents * it.qty }
    val units: Int get() = cart.sumOf { it.qty }
}

@HiltViewModel
class SellViewModel @Inject constructor(
    private val api: LocalStore,
) : ViewModel() {

    private val _state = MutableStateFlow(SellUiState())
    val state: StateFlow<SellUiState> = _state.asStateFlow()

    private var phoneJob: Job? = null

    init {
        loadProducts()
        loadExtras()
    }

    fun loadProducts() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val products = api.products()
                _state.update { state ->
                    val refreshed = state.cart.mapNotNull { line ->
                        products.firstOrNull { it.id == line.productId }?.let { product ->
                            val variant = line.variantId?.let { id -> product.variants.firstOrNull { it.id == id } }
                            line.copy(stock = variant?.stock ?: product.stock, priceCents = product.priceCents)
                        }
                    }
                    state.copy(products = products, cart = refreshed, loading = false)
                }
            } catch (caught: Exception) {
                _state.update { it.copy(loading = false, error = caught.message ?: "Could not load products.") }
            }
        }
    }

    /** Accounts, channels and the delivery list the owner maintains in Settings. */
    fun loadExtras() {
        viewModelScope.launch {
            try {
                coroutineScope {
                    val wallets = async { api.wallets() }
                    val methods = async { api.deliveryMethods() }
                    val walletData = wallets.await()
                    val methodList = methods.await()
                    _state.update { state ->
                        state.copy(
                            wallets = walletData,
                            deliveryMethods = methodList,
                            accountId = state.accountId ?: walletData.accounts.firstOrNull()?.id,
                        )
                    }
                }
            } catch (_: Exception) {
                // A missing wallet list must not block a sale.
            }
        }
    }

    fun onQueryChange(value: String) = _state.update { it.copy(query = value) }

    fun add(product: Product, variant: ProductVariant? = null) {
        val available = variant?.stock ?: product.stock
        if (available <= 0) {
            _state.update { it.copy(notice = "${product.name} is out of stock.") }
            return
        }
        val existing = _state.value.cart.firstOrNull { it.productId == product.id && it.variantId == variant?.id }
        if (existing != null && existing.qty >= available) {
            _state.update { it.copy(notice = "${product.name}: only $available in stock.") }
            return
        }
        _state.update { state ->
            // Keyed by product *and* variant: two variants of one product are two cart lines.
            val cart = if (existing != null) {
                state.cart.map {
                    if (it.productId == product.id && it.variantId == variant?.id) it.copy(qty = it.qty + 1, stock = available) else it
                }
            } else {
                state.cart + CartLine(product.id, product.name, product.priceCents, 1, available, variant?.id, variant?.label.orEmpty())
            }
            state.copy(cart = cart)
        }
    }

    fun setQty(productId: Int, variantId: Int?, qty: Int) {
        _state.update { state ->
            val cart = when {
                qty <= 0 -> state.cart.filterNot { it.productId == productId && it.variantId == variantId }
                else -> state.cart.map {
                    if (it.productId == productId && it.variantId == variantId) it.copy(qty = qty.coerceAtMost(it.stock)) else it
                }
            }
            state.copy(cart = cart)
        }
    }

    fun clearCart() = _state.update { it.copy(cart = emptyList(), sheetOpen = false) }

    fun openSheet() = _state.update { it.copy(sheetOpen = true, formError = null) }

    fun closeSheet() = _state.update { it.copy(sheetOpen = false, formError = null) }

    /** Customers are looked up by phone number, not by name. */
    fun onPhoneQuery(value: String) {
        val digits = value.filter { it.isDigit() }.take(15)
        _state.update { it.copy(phoneQuery = digits, selectedCustomer = null) }
        phoneJob?.cancel()
        if (digits.length < 4) {
            _state.update { it.copy(phoneMatch = null, searchingPhone = false) }
            return
        }
        _state.update { it.copy(searchingPhone = true) }
        phoneJob = viewModelScope.launch {
            delay(250)
            try {
                val match = api.customerByPhone(digits)
                // Offer the match instead of silently attaching it: the owner confirms.
                _state.update { it.copy(phoneMatch = match, searchingPhone = false) }
            } catch (_: Exception) {
                _state.update { it.copy(phoneMatch = null, searchingPhone = false) }
            }
        }
    }

    fun usePhoneMatch() {
        val match = _state.value.phoneMatch ?: return
        _state.update { it.copy(selectedCustomer = match, phoneMatch = null, phoneQuery = "") }
    }

    fun dismissPhoneMatch() = _state.update { it.copy(phoneMatch = null, phoneQuery = "") }

    fun clearCustomer() = _state.update { it.copy(selectedCustomer = null) }

    fun setAccount(accountId: Int?) =
        _state.update { it.copy(accountId = accountId, channelId = null) }

    fun setChannel(channelId: Int?) = _state.update { it.copy(channelId = channelId) }

    fun recordOrder(
        deliveryMethod: String,
        discountCents: Long,
        deliveryChargeCents: Long,
        advanceCents: Long,
        codCents: Long,
        note: String,
        newCustomer: NewParty,
        createdAt: String,
    ) {
        val current = _state.value
        if (current.cart.isEmpty()) {
            _state.update { it.copy(formError = "Add at least one product.") }
            return
        }
        val method = current.deliveryMethods.firstOrNull {
            it.name.equals(deliveryMethod.trim(), ignoreCase = true)
        }
        val courier = method?.isCourier ?: true
        // A courier order's cash arrives with the payout, not at the counter. A
        // pickup or home delivery paid right now must say which account it hit.
        val total = current.subtotalCents - discountCents + deliveryChargeCents
        val collectedNow = advanceCents > 0 || advanceCents + codCents >= total
        val needsAccount = if (courier) advanceCents > 0 else collectedNow
        val account = current.wallets.account(current.accountId).takeIf { needsAccount }
        if (needsAccount && current.wallets.accounts.isNotEmpty() && account == null) {
            _state.update { it.copy(formError = "Choose the account the money goes into.") }
            return
        }
        val channel = current.wallets.channelsFor(current.accountId)
            .firstOrNull { it.id == current.channelId }
            .takeIf { needsAccount }
        if (needsAccount && current.wallets.channelsFor(current.accountId).isNotEmpty() && channel == null) {
            _state.update { it.copy(formError = "Choose the channel used for this payment.") }
            return
        }
        // Confirming the phone match is optional: recording straight away still links it.
        val matchedCustomer = current.selectedCustomer ?: current.phoneMatch?.takeIf { match ->
            match.phone.filter { it.isDigit() } == newCustomer.phone.filter { it.isDigit() }
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, formError = null) }
            try {
                val sale = api.createSale(
                    items = current.cart.map { it.productId to it.qty },
                    variantIds = current.cart.map { it.variantId },
                    deliveryMethod = deliveryMethod,
                    discountCents = discountCents,
                    advanceCents = advanceCents,
                    codCents = codCents,
                    note = note,
                    customerId = matchedCustomer?.id,
                    newCustomer = newCustomer,
                    deliveryChargeCents = deliveryChargeCents,
                    createdAt = createdAt,
                    flow = MoneyFlow(
                        accountId = account?.id,
                        accountName = account?.name.orEmpty(),
                        channelId = channel?.id,
                        channelName = channel?.name.orEmpty(),
                    ),
                )
                _state.update {
                    it.copy(
                        cart = emptyList(),
                        sheetOpen = false,
                        busy = false,
                        notice = "Order ${sale.orderLabel} recorded",
                        selectedCustomer = null,
                        phoneQuery = "",
                        phoneMatch = null,
                    )
                }
                loadProducts()
                loadExtras()
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, formError = caught.message ?: "Could not record the order.") }
            }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}
