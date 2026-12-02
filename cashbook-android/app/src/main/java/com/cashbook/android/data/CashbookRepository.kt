package com.cashbook.android.data

import android.content.Context
import com.cashbook.android.domain.Entry
import com.cashbook.android.domain.Pot
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class StoredState(
    val version: Int = 3,
    val pots: List<Pot>? = null,
    val entries: List<Entry>? = null,
    val categories: List<String>? = null,
    val labels: List<String>? = null,
)

class CashbookRepository(private val context: Context) {
    private val gson = Gson()
    private val file = File(context.filesDir, "cashbook.json")
    private val backupFile = File(context.filesDir, "cashbook.bak")
    private val tmpFile = File(context.filesDir, "cashbook.json.tmp")
    private val snapshotDir = File(context.filesDir, "snapshots")

    private val _pots = MutableStateFlow<List<Pot>>(emptyList())
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    private val _categories = MutableStateFlow<List<String>>(emptyList())
    private val _labels = MutableStateFlow<List<String>>(emptyList())
    private val _error = MutableStateFlow<String?>(null)
    private val _snapshotAt = MutableStateFlow<Long?>(null)

    val pots: Flow<List<Pot>> = _pots.asStateFlow()
    val entries: Flow<List<Entry>> = _entries.asStateFlow()
    val categories: Flow<List<String>> = _categories.asStateFlow()
    val labels: Flow<List<String>> = _labels.asStateFlow()
    val error: Flow<String?> = _error.asStateFlow()
    val snapshotAt: Flow<Long?> = _snapshotAt.asStateFlow()

    init {
        load()
        refreshSnapshotState()
    }

    private fun readState(from: File): StoredState? = try {
        if (!from.exists()) {
            null
        } else {
            val type = object : TypeToken<StoredState>() {}.type
            gson.fromJson<StoredState>(from.readText(), type)
        }
    } catch (_: Exception) {
        null
    }

    private fun load() {
        val state = readState(file) ?: readState(backupFile) ?: return
        _pots.value = state.pots ?: emptyList()
        // Older files have no category/label fields; Gson leaves those null.
        @Suppress("USELESS_ELVIS")
        _entries.value = (state.entries ?: emptyList()).map {
            it.copy(category = it.category ?: "", label = it.label ?: "")
        }
        @Suppress("USELESS_ELVIS")
        _categories.value = state.categories ?: emptyList()
        @Suppress("USELESS_ELVIS")
        _labels.value = state.labels ?: emptyList()
    }

    private fun stateJson(): String = gson.toJson(
        StoredState(
            pots = _pots.value,
            entries = _entries.value,
            categories = _categories.value,
            labels = _labels.value,
        ),
    )

    /** Write to a temp file, keep the old one as .bak, then swap. */
    fun persist() {
        try {
            val json = stateJson()
            tmpFile.writeText(json)
            if (file.exists()) file.copyTo(backupFile, overwrite = true)
            if (!tmpFile.renameTo(file)) {
                file.writeText(json)
                tmpFile.delete()
            }
            _error.value = null
        } catch (_: Exception) {
            _error.value = "Couldn't save. Check storage space."
        }
    }

    fun upsertPot(pot: Pot) {
        val list = _pots.value.toMutableList()
        val index = list.indexOfFirst { it.id == pot.id }
        if (index >= 0) list[index] = pot else list.add(pot)
        _pots.value = list
        persist()
    }

    fun deletePot(pot: Pot): String? {
        val used = _entries.value.count { it.fromPotId == pot.id || it.toPotId == pot.id }
        if (used > 0) return "Used by $used ${if (used == 1) "entry" else "entries"}."
        _pots.value = _pots.value.filter { it.id != pot.id }
        persist()
        return null
    }

    fun saveEntry(entry: Entry) {
        val list = _entries.value.toMutableList()
        val index = list.indexOfFirst { it.id == entry.id }
        if (index >= 0) list[index] = entry else list.add(0, entry)
        _entries.value = list
        persist()
    }

    fun deleteEntry(id: String) {
        _entries.value = _entries.value.filter { it.id != id }
        persist()
    }

    fun addCategory(name: String): String? {
        val result = nameOrNull(name, _categories.value)
        if (result.first != null) return result.first
        _categories.value = _categories.value + result.second!!
        persist()
        return null
    }

    fun removeCategory(name: String) {
        _categories.value = _categories.value.filterNot { it == name }
        persist()
    }

    fun addLabel(name: String): String? {
        val result = nameOrNull(name, _labels.value)
        if (result.first != null) return result.first
        _labels.value = _labels.value + result.second!!
        persist()
        return null
    }

    fun removeLabel(name: String) {
        _labels.value = _labels.value.filterNot { it == name }
        persist()
    }

    /** Returns (error, cleanName). */
    private fun nameOrNull(name: String, existing: List<String>): Pair<String?, String?> {
        val clean = name.trim()
        if (clean.isEmpty()) return null to null
        if (existing.any { it.equals(clean, ignoreCase = true) }) return "Already added." to null
        return null to clean
    }

    fun eraseAll() {
        snapshotBeforeDestructive()
        _pots.value = emptyList()
        _entries.value = emptyList()
        _categories.value = emptyList()
        _labels.value = emptyList()
        persist()
    }

    fun exportJson(): String = stateJson()

    fun importJson(text: String): String? {
        val state = parseState(text) ?: return "That file isn't a Cashbook backup."
        val pots = state.pots ?: return "That file isn't a Cashbook backup."
        if (pots.isEmpty()) return "That backup is empty."
        snapshotBeforeDestructive()
        applyState(state)
        persist()
        return null
    }

    private fun parseState(text: String): StoredState? = try {
        val type = object : TypeToken<StoredState>() {}.type
        gson.fromJson<StoredState>(text, type)
    } catch (_: Exception) {
        null
    }

    private fun applyState(state: StoredState): Boolean {
        val pots = state.pots ?: return false
        _pots.value = pots
        // Older files have no category/label fields; Gson leaves those null.
        @Suppress("USELESS_ELVIS")
        _entries.value = (state.entries ?: emptyList()).map {
            it.copy(category = it.category ?: "", label = it.label ?: "")
        }
        @Suppress("USELESS_ELVIS")
        _categories.value = state.categories ?: emptyList()
        @Suppress("USELESS_ELVIS")
        _labels.value = state.labels ?: emptyList()
        return true
    }

    private fun snapshotFiles(): List<File> =
        snapshotDir.listFiles()
            ?.filter { it.name.endsWith(".json") }
            ?.sortedByDescending { it.name }
            .orEmpty()

    private fun latestSnapshot(): File? = snapshotFiles().firstOrNull()

    private fun refreshSnapshotState() {
        _snapshotAt.value = latestSnapshot()?.name?.removeSuffix(".json")?.toLongOrNull()
    }

    /**
     * Keeps the current state aside before an erase or a restore, so the next
     * destructive change can be undone. Keeps the three newest snapshots.
     */
    private fun snapshotBeforeDestructive() {
        try {
            if (_pots.value.isEmpty() && _entries.value.isEmpty()) return
            snapshotDir.mkdirs()
            File(snapshotDir, "${System.currentTimeMillis()}.json").writeText(stateJson())
            snapshotFiles().drop(3).forEach { it.delete() }
            refreshSnapshotState()
        } catch (_: Exception) {
            // A missing snapshot must never block the change the user asked for.
        }
    }

    /** Puts back the newest snapshot and consumes it. */
    fun undoDestructive(): String? {
        val snapshot = latestSnapshot() ?: return "Nothing to undo."
        val text = runCatching { snapshot.readText() }.getOrNull() ?: return "Couldn't read the snapshot."
        val state = parseState(text) ?: return "That snapshot is damaged."
        if (!applyState(state)) return "That snapshot is damaged."
        snapshot.delete()
        refreshSnapshotState()
        persist()
        return null
    }
}
