package com.gammaerp.android.data

/* ------------------------------------------------------------------ prefs */

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    BLACK("AMOLED");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.name == key } ?: SYSTEM
    }
}

enum class ColorPalette(val label: String, val lightPrimary: Long, val lightContainer: Long, val darkPrimary: Long, val darkContainer: Long) {
    INDIGO("Violet", 0xFF6C4CE0, 0xFFE7DEFF, 0xFFCBBEFF, 0xFF4C3583),
    TEAL("Mint", 0xFF0E9F83, 0xFFB8F2E4, 0xFF7FE0CB, 0xFF005143),
    OCEAN("Ocean", 0xFF2B6CD4, 0xFFD6E3FF, 0xFFA9C7FF, 0xFF0A3E8C),
    TERRACOTTA("Coral", 0xFFE2543F, 0xFFFFDAD2, 0xFFFFB4A3, 0xFF7A2317),
    FOREST("Lime", 0xFF4C7A16, 0xFFE3F4C4, 0xFFC4E894, 0xFF2C4A05),
    ROSE("Rose", 0xFFC2185B, 0xFFFFD9E2, 0xFFFFB1C8, 0xFF6E0032);

    companion object {
        fun fromKey(key: String?): ColorPalette = entries.firstOrNull { it.name == key } ?: INDIGO
    }
}

enum class KpiMode { COUNT, AMOUNT }

/** Expense category used when a return costs the shop the courier charge. */
const val RETURN_COURIER_CATEGORY = "Courier return charge"

enum class SalesRange(val wire: String, val label: String) {
    ALL("all", "All time"),
    TODAY("today", "Today"),
    LAST_7("7d", "7 days"),
    LAST_30("30d", "30 days");

    companion object {
        fun fromWire(value: String?): SalesRange = entries.firstOrNull { it.wire == value } ?: ALL
    }
}

/* ------------------------------------------------------------------ wallets */

data class WalletAccount(
    val id: Int = 0,
    val name: String = "",
    val openingCents: Long = 0,
    val balanceCents: Long = 0,
    val createdAt: String = "",
)

data class WalletChannel(
    val id: Int = 0,
    val accountId: Int = 0,
    val accountName: String = "",
    val name: String = "",
    val createdAt: String = "",
)

data class WalletData(
    val accounts: List<WalletAccount> = emptyList(),
    val channels: List<WalletChannel> = emptyList(),
    val transfers: List<Transfer> = emptyList(),
) {
    fun channelsFor(accountId: Int?): List<WalletChannel> =
        if (accountId == null) emptyList() else channels.filter { it.accountId == accountId }

    fun account(id: Int?): WalletAccount? = accounts.firstOrNull { it.id == id }

    val totalBalanceCents: Long get() = accounts.sumOf { it.balanceCents }
}

data class Transfer(
    val id: String = "",
    val createdAt: String = "",
    val fromAccountId: Int? = null,
    val fromAccountName: String = "",
    val toAccountId: Int? = null,
    val toAccountName: String = "",
    val channelName: String = "",
    val amountCents: Long = 0,
    val discountCents: Long = 0,
    val chargeCents: Long = 0,
    val note: String = "",
) {
    /** What actually lands in the destination account. */
    val receivedCents: Long get() = amountCents - chargeCents + discountCents
}

/* ------------------------------------------------------------------ session */

data class User(
    val id: Int = 0,
    val email: String = "",
    val name: String = "",
)

data class SessionInfo(
    val needsSetup: Boolean = false,
    val user: User? = null,
    val shopName: String = "My Shop",
)

data class NewParty(
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val note: String = "",
)

/* ----------------------------------------------------------------- products */

data class Product(
    val id: Int = 0,
    val name: String = "",
    val sku: String = "",
    val category: String = "",
    val priceCents: Long = 0,
    val costCents: Long = 0,
    val stock: Int = 0,
    val lowStock: Int = 5,
    val active: Boolean = true,
    val createdAt: String = "",
    val imageUri: String = "",
    val variants: List<ProductVariant> = emptyList(),
) {
    val isOutOfStock: Boolean get() = stock <= 0
    val isLow: Boolean get() = stock <= lowStock
}

data class ProductInput(
    val name: String,
    val sku: String = "",
    val category: String = "",
    val priceCents: Long = 0,
    val costCents: Long = 0,
    val lowStock: Int = 5,
    val active: Boolean = true,
    val openingStock: Int = 0,
    val imageUri: String = "",
    val variants: List<ProductVariantInput> = emptyList(),
)

data class ProductVariant(val id: Int = 0, val label: String = "", val sku: String = "", val stock: Int = 0, val attributes: String = "")
data class ProductVariantInput(val label: String, val sku: String = "", val stock: Int = 0, val attributes: String = "", val id: Int? = null)

/**
 * One status per order. Paid sits here too, so an order never shows a delivery
 * state and a payment state that can disagree with each other.
 */
enum class DeliveryStatus(val label: String) {
    PENDING("Pending"), PAID("Paid"), IN_TRANSIT("In transit"), DELIVERED("Delivered"), HOLD("Hold"), RETURNED("Returned"), CANCELLED("Cancelled");
    companion object { fun fromKey(key: String?): DeliveryStatus = entries.firstOrNull { it.name == key } ?: PENDING }
}

data class Movement(
    val id: Long = 0,
    val qtyDelta: Int = 0,
    val reason: String = "",
    val unitCostCents: Long? = null,
    val supplier: String = "",
    val note: String = "",
    val createdAt: String = "",
)

/* ---------------------------------------------------------------- customers */

data class Customer(
    val id: Int = 0,
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val note: String = "",
    val createdAt: String = "",
    val creditTotalCents: Long = 0,
    val paidCents: Long = 0,
    val balanceCents: Long = 0,
    val advanceBalanceCents: Long = 0,
    val overdueCents: Long = 0,
    val oldestDays: Int? = null,
)

/* ---------------------------------------------------------------- suppliers */

data class Supplier(
    val id: Int = 0,
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val note: String = "",
    val createdAt: String = "",
    val purchasedCents: Long = 0,
    val paidCents: Long = 0,
    val owedCents: Long = 0,
    val advanceBalanceCents: Long = 0,
    val purchaseCount: Int = 0,
)

/* -------------------------------------------------------------------- sales */

data class SaleItem(
    val productId: Int? = null,
    val variantId: Int? = null,
    val variantLabel: String = "",
    val name: String = "",
    val qty: Int = 0,
    val unitPriceCents: Long = 0,
    val unitCostCents: Long = 0,
    val lineTotalCents: Long = 0,
)
data class SaleEditLine(val productId: Int, val qty: Int, val variantId: Int? = null, val unitPriceCents: Long? = null, val unitCostCents: Long? = null)

data class Sale(
    val id: String = "",
    val orderNo: Int? = null,
    val orderLabel: String = "ORD",
    val createdAt: String = "",
    val customerId: Int? = null,
    val customerName: String? = null,
    val customerPhone: String = "",
    val customerAddress: String = "",
    val deliveryMethod: String = "",
    val paymentMethod: String = "cash",
    val accountId: Int? = null,
    val accountName: String = "",
    val channelName: String = "",
    val subtotalCents: Long = 0,
    val discountCents: Long = 0,
    val deliveryChargeCents: Long = 0,
    val chargeCents: Long = 0,
    val totalCents: Long = 0,
    val advanceCents: Long = 0,
    val codCents: Long = 0,
    val dueCents: Long = 0,
    val costCents: Long = 0,
    val note: String = "",
    val payoutId: String? = null,
    val reversedAt: String? = null,
    val reversalKind: String = "",
    val reversalNote: String = "",
    val items: List<SaleItem> = emptyList(),
    val outstandingCents: Long = 0,
    val deliveryStatus: DeliveryStatus = DeliveryStatus.PENDING,
    /** A separate line the owner adds on top of delivery; part of the total and of COD. */
    val extraChargeCents: Long = 0,
    /** The courier payout reference copied onto every order that payout settled. */
    val payoutRef: String = "",
    /** The courier's own tracking number for this parcel; blank until the courier gives one. */
    val trackingId: String = "",
    /** Saved name that means "the customer collects it", so it is never a courier order. */
    val selfPickupPartner: String = "Self Pickup",
    /**
     * The delivery method's group at the time of the sale (Courier, Pickup, Home
     * delivery, …). Stored on the row so a renamed or deleted method cannot turn a
     * pickup into a courier order later.
     */
    val deliveryGroup: String = "",
) {
    val isReversed: Boolean get() = reversedAt != null
    val profitCents: Long get() = totalCents - costCents
    val isCourierDelivery: Boolean
        get() = when {
            deliveryMethod.isBlank() -> false
            deliveryGroup.isNotBlank() -> deliveryGroup.equals(COURIER_GROUP, ignoreCase = true)
            // Rows from before groups existed: the saved pickup name was the only signal.
            else -> !deliveryMethod.equals(selfPickupPartner, ignoreCase = true)
        }
    val isInTransit: Boolean get() = !isReversed && deliveryStatus == DeliveryStatus.IN_TRANSIT
    val isOnHold: Boolean get() = !isReversed && deliveryStatus == DeliveryStatus.HOLD
    val displayName: String get() = customerName?.takeIf { it.isNotBlank() } ?: "Walk-in"

    /**
     * The statuses the owner may pick next. Paid can be chosen by hand only for a
     * self pickup order; a courier order becomes paid when its payout is recorded,
     * because that is the moment the courier cash actually reaches the shop.
     */
    val nextStatuses: List<DeliveryStatus>
        get() {
            if (isReversed || payoutId != null) return emptyList()
            val flow = if (isCourierDelivery) {
                when (deliveryStatus) {
                    DeliveryStatus.PENDING -> listOf(DeliveryStatus.IN_TRANSIT, DeliveryStatus.DELIVERED)
                    DeliveryStatus.IN_TRANSIT -> listOf(DeliveryStatus.DELIVERED)
                    DeliveryStatus.DELIVERED -> emptyList()
                    DeliveryStatus.HOLD ->
                        listOf(DeliveryStatus.PENDING, DeliveryStatus.IN_TRANSIT, DeliveryStatus.DELIVERED)
                    // A courier order with nothing to collect is already paid, but it still travels.
                    DeliveryStatus.PAID ->
                        if (codCents == 0L) listOf(DeliveryStatus.IN_TRANSIT, DeliveryStatus.DELIVERED) else emptyList()
                    else -> emptyList()
                }
            } else {
                emptyList()
            }
            val hold = if (deliveryStatus in setOf(DeliveryStatus.PENDING, DeliveryStatus.IN_TRANSIT, DeliveryStatus.DELIVERED)) {
                listOf(DeliveryStatus.HOLD)
            } else {
                emptyList()
            }
            val paid = if (!isCourierDelivery && deliveryStatus != DeliveryStatus.PAID) {
                listOf(DeliveryStatus.PAID)
            } else {
                emptyList()
            }
            return (flow + hold + paid).distinct()
        }
}

/** One row from the global search: an order, customer, supplier or product. */
/**
 * The only group that waits for a courier payout. A delivery method's group is
 * the single source of truth: there is no separate courier flag to disagree with.
 */
const val COURIER_GROUP = "Courier"

val DELIVERY_GROUPS = listOf(COURIER_GROUP, "Pickup", "Home delivery", "Other")

/** One row from the global search: an order, customer, supplier or product. */
data class SearchHit(
    val kind: String,
    val id: String,
    val title: String,
    val subtitle: String = "",
    val customerId: Int? = null,
    val supplierId: Int? = null,
)

data class ActivityEntry(
    val id: Long = 0,
    val createdAt: String = "",
    val action: String = "",
    val entity: String = "",
    val entityId: String = "",
    val detail: String = "",
)

data class ProfileInfo(
    val shopName: String = "",
    val ownerName: String = "",
    val photoPath: String = "",
)

data class CashflowEntry(
    val id: String,
    val createdAt: String,
    val kind: String,
    val direction: String,
    val amountCents: Long,
    val accountName: String = "",
    val partyName: String = "",
    val reference: String = "",
    val description: String = "",
) { val isInflow: Boolean get() = direction == "IN" }

data class SalesSummary(
    val count: Int = 0,
    val reversedCount: Int = 0,
    val totalCents: Long = 0,
    val codCents: Long = 0,
    val dueCents: Long = 0,
)

data class SalesPage(
    val sales: List<Sale> = emptyList(),
    val summary: SalesSummary = SalesSummary(),
)

data class Payment(
    val id: String = "",
    /** The order whose due this payment cleared; blank for a general customer payment. */
    val saleId: String = "",
    val amountCents: Long = 0,
    val method: String = "cash",
    val note: String = "",
    val createdAt: String = "",
    val chargeCents: Long = 0,
    val accountName: String = "",
    val channelName: String = "",
)

data class OtherPayment(
    val id: String = "",
    val direction: String = "IN",
    val amountCents: Long = 0,
    val chargeCents: Long = 0,
    val accountName: String = "",
    val channelName: String = "",
    val note: String = "",
    val createdAt: String = "",
) {
    val netCents: Long get() = if (direction == "IN") amountCents - chargeCents else amountCents + chargeCents
}

data class CustomerDetail(
    val customer: Customer = Customer(),
    val creditTotalCents: Long = 0,
    val paidCents: Long = 0,
    val balanceCents: Long = 0,
    val advanceBalanceCents: Long = 0,
    val overdueCents: Long = 0,
    val sales: List<Sale> = emptyList(),
    val payments: List<Payment> = emptyList(),
)

/* ---------------------------------------------------------------- purchases */

data class PurchaseItem(
    val productId: Int? = null,
    val name: String = "",
    val qty: Int = 0,
    val unitCostCents: Long = 0,
    val lineTotalCents: Long = 0,
)

data class Purchase(
    val id: String = "",
    val createdAt: String = "",
    val supplierId: Int? = null,
    val supplierName: String = "",
    val totalCents: Long = 0,
    val paidCents: Long = 0,
    val dueCents: Long = 0,
    val discountCents: Long = 0,
    val chargeCents: Long = 0,
    val accountName: String = "",
    val channelName: String = "",
    val note: String = "",
    /** File name of the payment proof kept in the app's private proofs folder. */
    val proofPath: String = "",
    val items: List<PurchaseItem> = emptyList(),
)

data class PurchaseLineInput(
    val productId: Int,
    val qty: Int,
    val unitCostCents: Long,
)

data class PurchasesPage(
    val purchases: List<Purchase> = emptyList(),
    val totalCents: Long = 0,
    val dueCents: Long = 0,
    val count: Int = 0,
)

/* ----------------------------------------------------------------- expenses */

data class Expense(
    val id: String = "",
    val createdAt: String = "",
    val category: String = "",
    val amountCents: Long = 0,
    val discountCents: Long = 0,
    val chargeCents: Long = 0,
    val accountName: String = "",
    val channelName: String = "",
    val note: String = "",
    /** File name of the payment proof kept in the app's private proofs folder. */
    val proofPath: String = "",
) {
    val netCents: Long get() = amountCents - discountCents + chargeCents
}

data class ExpensePage(
    val expenses: List<Expense> = emptyList(),
    val totalCents: Long = 0,
    val count: Int = 0,
)

/* ------------------------------------------------------------------ courier */

data class CourierMethod(
    val method: String = "",
    val orders: Int = 0,
    val codCents: Long = 0,
)

data class CourierPayout(
    val id: String = "",
    /** Optional courier reference, asked for but never required. */
    val payoutRef: String = "",
    val createdAt: String = "",
    val method: String = "",
    val amountCents: Long = 0,
    /** COD in the settled orders, so the breakdown always adds up. */
    val codCents: Long = 0,
    val chargeCents: Long = 0,
    val expectedCents: Long = 0,
    val varianceCents: Long = 0,
    val orderCount: Int = 0,
    val discountCents: Long = 0,
    val deliveryChargeCents: Long = 0,
    val serviceFeeCents: Long = 0,
    val serviceFeeMode: String = "FIXED",
    val serviceFeeRateBps: Int = 0,
    val accountName: String = "",
    val channelName: String = "",
    val note: String = "",
    /** The orders this payout settled, so their tracking numbers stay visible. */
    val orders: List<Sale> = emptyList(),
)

data class CourierDayLine(
    val method: String = "",
    val orders: Int = 0,
    val codCents: Long = 0,
    val paidCents: Long = 0,
) {
    val differenceCents: Long get() = paidCents - codCents
}

data class DaySummary(
    val dayKey: String = "",
    val salesCount: Int = 0,
    val salesTotalCents: Long = 0,
    val cashInCents: Long = 0,
    val cashOutCents: Long = 0,
    val courier: List<CourierDayLine> = emptyList(),
) {
    val courierCodCents: Long get() = courier.sumOf { it.codCents }
    val courierPaidCents: Long get() = courier.sumOf { it.paidCents }
}

data class CourierData(
    val awaiting: List<Sale> = emptyList(),
    val methods: List<CourierMethod> = emptyList(),
    val payouts: List<CourierPayout> = emptyList(),
    /** Return charges the shop paid its couriers, also kept as expenses. */
    val returnChargesCents: Long = 0,
)

/* ---------------------------------------------------------------- dashboard */

data class DashboardTotals(
    val revenueCents: Long = 0,
    val costCents: Long = 0,
    val profitCents: Long = 0,
    val salesCount: Int = 0,
    val advanceCents: Long = 0,
    val codCents: Long = 0,
    val dueCents: Long = 0,
    val discountCents: Long = 0,
    val chargeCents: Long = 0,
    val expensesCents: Long = 0,
    val courierChargeCents: Long = 0,
    val netProfitCents: Long = 0,
)

data class SeriesPoint(
    val day: String = "",
    val revenueCents: Long = 0,
    val count: Int = 0,
)

data class TopProduct(
    val name: String = "",
    val qty: Int = 0,
    val revenueCents: Long = 0,
    val profitCents: Long = 0,
)

data class Debtor(
    val id: Int = 0,
    val name: String = "",
    val phone: String = "",
    val balanceCents: Long = 0,
    val overdueCents: Long = 0,
    val oldestDays: Int? = null,
)

data class Receivables(
    val owedCents: Long = 0,
    val overdueCents: Long = 0,
    val debtorCount: Int = 0,
    val debtors: List<Debtor> = emptyList(),
)

data class DashboardData(
    val range: String = "today",
    val days: Int = 1,
    val totals: DashboardTotals = DashboardTotals(),
    val series: List<SeriesPoint> = emptyList(),
    val topProducts: List<TopProduct> = emptyList(),
    val lowStock: List<Product> = emptyList(),
    val receivables: Receivables = Receivables(),
)

/* ------------------------------------------------------------------- backup */

data class BackupDocument(
    val raw: String = "",
    val createdAt: String = "",
    val shopName: String = "",
    val rowCount: Int = 0,
    val tables: Map<String, Int> = emptyMap(),
)
