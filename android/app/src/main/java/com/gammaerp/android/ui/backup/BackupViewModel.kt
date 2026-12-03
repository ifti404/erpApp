package com.gammaerp.android.ui.backup

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.gammaerp.android.data.BackupDocument
import com.gammaerp.android.data.Prefs
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.domain.SHOP_ZONE
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import kotlin.math.roundToLong
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

data class ExportFile(val name: String, val content: String)

data class BackupUiState(
    val busy: String? = null,
    val error: String? = null,
    val notice: String? = null,
    val export: ExportFile? = null,
    val pendingRestore: BackupDocument? = null,
    val restoring: Boolean = false,
)

private val CSV_TABLES = listOf(
    "products" to "Products",
    "product_variants" to "Product variants",
    "customers" to "Customers",
    "suppliers" to "Suppliers",
    "sales" to "Sales",
    "sale_items" to "Sale items",
    "purchases" to "Purchases",
    "purchase_items" to "Purchase items",
    "payments" to "Payments In",
    "supplier_payments" to "Payments Out",
    "expenses" to "Expenses",
    "transfers" to "Transfers",
    "courier_payouts" to "Courier payouts",
    "stock_movements" to "Stock movements",
    "accounts" to "Money accounts",
    "channels" to "Account channels",
    "delivery_methods" to "Delivery methods",
)

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val api: LocalStore,
    private val prefs: Prefs,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    private var cached: BackupDocument? = null

    val csvTables: List<Pair<String, String>> get() = CSV_TABLES

    fun exportJson() {
        viewModelScope.launch {
            _state.update { it.copy(busy = "json", error = null, notice = null) }
            try {
                val backup = api.backup()
                cached = backup
                _state.update {
                    it.copy(
                        busy = null,
                        export = ExportFile("gammaerp-backup-${LocalDate.now(SHOP_ZONE)}.json", backup.raw),
                    )
                }
            } catch (caught: Exception) {
                _state.update { it.copy(busy = null, error = caught.message ?: "Could not build the backup.") }
            }
        }
    }

    fun exportCsv(key: String, label: String) {
        viewModelScope.launch {
            _state.update { it.copy(busy = key, error = null, notice = null) }
            try {
                val backup = cached ?: api.backup().also { cached = it }
                val rows = JSONObject(backup.raw).optJSONObject("data")?.optJSONArray(key)
                if (rows == null || rows.length() == 0) {
                    _state.update { it.copy(busy = null, error = "No ${label.lowercase()} to export yet.") }
                    return@launch
                }
                val objects = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
                _state.update {
                    it.copy(
                        busy = null,
                        export = ExportFile("$key-${LocalDate.now(SHOP_ZONE)}.csv", toCsv(objects)),
                    )
                }
            } catch (caught: Exception) {
                _state.update { it.copy(busy = null, error = caught.message ?: "Could not export that table.") }
            }
        }
    }

    fun consumeExport() = _state.update { it.copy(export = null) }

    fun importCsv(table: String, raw: String) {
        viewModelScope.launch {
            _state.update { it.copy(busy = "csv-import", error = null, notice = null) }
            try {
                val rows = parseCsv(raw)
                require(rows.size >= 2) { "The CSV needs a header and at least one row." }
                val sourceHeaders = rows.first().map { it.trim().removePrefix("\uFEFF").lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') }
                var headers = sourceHeaders
                // Keep the original row so blank lines in the file cannot shift the columns.
                val bodyRows = rows.drop(1).withIndex().filter { it.value.any(String::isNotBlank) }
                val body = bodyRows.map { it.value.toMutableList() }
                if (table == "products") {
                    headers = headers.map { when (it) {
                        "product", "product_name" -> "name"
                        "code" -> "sku"
                        "type" -> "category"
                        "selling_price", "price" -> "price_cents"
                        "cost", "cost_price", "purchase_price" -> "cost_cents"
                        "quantity", "qty" -> "stock"
                        "reorder_level" -> "low_stock"
                        else -> it
                    } }
                    body.forEachIndexed { i, row ->
                        for (column in listOf("price_cents", "cost_cents")) {
                            val index = headers.indexOf(column)
                            val original = bodyRows[i].value.getOrNull(index).orEmpty().replace(",", "").toDoubleOrNull()
                            // A short row must not index past its own cells, and
                            // 12.29 * 100 is 1228.99… so truncating loses a paisa.
                            if (original != null &&
                                index in row.indices &&
                                sourceHeaders[index] !in setOf("price_cents", "cost_cents")
                            ) {
                                row[index] = (original * 100).roundToLong().toString()
                            }
                        }
                    }
                }
                val imported = api.importCsvRows(table, headers, body)
                cached = null
                _state.update { it.copy(busy = null, notice = "Imported $imported ${CSV_TABLES.first { it.first == table }.second.lowercase()}.") }
            } catch (caught: Exception) {
                _state.update { it.copy(busy = null, error = caught.message ?: "Could not import this CSV.") }
            }
        }
    }

    private fun parseCsv(raw: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        val source = raw.removePrefix("\uFEFF")
        var i = 0
        while (i < source.length) {
            val ch = source[i]
            when {
                ch == '"' && quoted && i + 1 < source.length && source[i + 1] == '"' -> { cell.append('"'); i++ }
                ch == '"' -> quoted = !quoted
                ch == ',' && !quoted -> { row.add(cell.toString()); cell.setLength(0) }
                (ch == '\n' || ch == '\r') && !quoted -> {
                    if (ch == '\r' && i + 1 < source.length && source[i + 1] == '\n') i++
                    row.add(cell.toString()); cell.setLength(0); rows.add(row); row = mutableListOf()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows
    }

    fun pickRestore(raw: String) {
        val parsed = parseBackup(raw)
        if (parsed == null) {
            _state.update { it.copy(error = "That file is not a GammaERP backup.", pendingRestore = null) }
            return
        }
        cached = null
        _state.update { it.copy(pendingRestore = parsed, error = null, notice = null) }
    }

    fun cancelRestore() = _state.update { it.copy(pendingRestore = null) }

    fun restore() {
        val pending = _state.value.pendingRestore ?: return
        viewModelScope.launch {
            _state.update { it.copy(restoring = true, error = null) }
            try {
                // Restoring here would push a whole replaced shop to the other phone.
                val sync = prefs.syncSnapshot()
                if (sync.joined && !sync.isOwner) {
                    _state.update {
                        it.copy(
                            restoring = false,
                            pendingRestore = null,
                            error = "This phone joined another phone's shop. Restore on the phone that created it.",
                        )
                    }
                    return@launch
                }
                // Keep what is on the phone right now, so an import onto a used
                // shop can be undone by restoring this file.
                val safety = runCatching { api.backup().raw }.getOrNull()
                if (safety != null) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            File(context.filesDir, "pre-restore-${System.currentTimeMillis()}.json")
                                .writeText(safety)
                        }
                    }
                }
                val rows = api.restoreBackup(pending.raw)
                cached = null
                _state.update {
                    it.copy(
                        restoring = false,
                        pendingRestore = null,
                        notice = "Restored $rows rows",
                    )
                }
            } catch (caught: Exception) {
                _state.update {
                    it.copy(restoring = false, error = caught.message ?: "Could not restore the backup.")
                }
            }
        }
    }

    fun clearMessages() = _state.update { it.copy(error = null, notice = null) }

    private fun parseBackup(raw: String): BackupDocument? {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val data = json.optJSONObject("data") ?: return null
        val tables = data.keys().asSequence().associateWith { key -> data.optJSONArray(key)?.length() ?: 0 }
        return BackupDocument(
            raw = raw,
            createdAt = json.optString("createdAt"),
            shopName = json.optJSONObject("shop")?.optString("name").orEmpty(),
            rowCount = tables.values.sum(),
            tables = tables,
        )
    }

    private fun toCsv(rows: List<JSONObject>): String {
        val columns = rows.flatMap { row -> row.keys().asSequence().toList() }.distinct()
        fun cell(value: Any?): String {
            val text = when (value) {
                null, JSONObject.NULL -> ""
                else -> value.toString()
            }
            return if (text.contains(',') || text.contains('"') || text.contains('\n')) {
                "\"" + text.replace("\"", "\"\"") + "\""
            } else {
                text
            }
        }
        return buildString {
            appendLine(columns.joinToString(","))
            rows.forEach { row ->
                appendLine(columns.joinToString(",") { column -> cell(if (row.has(column)) row.get(column) else null) })
            }
        }
    }
}
