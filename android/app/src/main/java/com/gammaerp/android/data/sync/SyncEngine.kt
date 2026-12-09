package com.gammaerp.android.data.sync

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.provider.Settings
import com.gammaerp.android.data.Prefs
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.data.local.ProofFiles
import com.gammaerp.android.data.local.ShopDatabase
import com.gammaerp.android.data.local.ShopFiles
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What one sync did, shown on the sync screen. */
data class SyncOutcome(
    val pushed: Int = 0,
    val pulled: Int = 0,
    val skipped: Int = 0,
)

/**
 * A row both phones changed. Nothing is decided by the app: the owner picks which
 * version to keep, and the other phone receives that decision on the next sync.
 */
data class SyncConflict(
    val id: Long,
    val table: String,
    val rowId: String,
    val localAt: String,
    val remoteAt: String,
    val remoteDeleted: Boolean,
)

/** "3 changes sent, 2 rows received" — shared by the header toast and the sync screen. */
fun SyncOutcome.summary(): String {
    val sent = if (pushed == 1) "1 change sent" else "$pushed changes sent"
    val got = if (pulled == 0) "nothing new" else "$pulled rows received"
    val review = if (skipped == 0) "" else ", $skipped to review"
    return "$sent, $got$review"
}

/**
 * Pushes this phone's changes to the shared shop and pulls everyone else's.
 *
 * The local database stays the only thing the screens read, so the app works
 * exactly as before with no connection. Rows leave through `sync_outbox`, which
 * triggers fill, and come back as whole JSON rows.
 *
 * Two rules keep the numbers honest when both phones are offline:
 *  - a row both phones changed is kept as a conflict until the owner picks a
 *    version, so no edit disappears;
 *  - inventory is never overwritten: a product keeps this phone's stock and each
 *    stock movement is added to it exactly once.
 */
@Singleton
class SyncEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: LocalStore,
    private val prefs: Prefs,
) {

    private val primaryKeys: Map<String, String> = ShopDatabase.SYNC_TABLES.toMap()

    /* ------------------------------------------------------------------- api */

    suspend fun connect(url: String, anonKey: String) {
        if (!url.trim().startsWith("https://")) {
            throw SyncException("The address must start with https://")
        }
        if (anonKey.trim().length < 20) throw SyncException("That public key looks too short.")
        prefs.setSyncConnection(url, anonKey)
    }

    // HTTPS runs on the IO dispatcher: on the main thread Android refuses the
    // connection and the failure used to surface as "Could not reach the server".
    suspend fun signIn(email: String, password: String, createAccount: Boolean) = withContext(Dispatchers.IO) {
        val settings = prefs.syncSnapshot()
        requireConfigured(settings)
        if (!email.contains("@")) throw SyncException("Enter the email address for this account.")
        if (password.length < 6) throw SyncException("Use at least 6 characters for the password.")
        val client = SupabaseClient(settings.url, settings.anonKey)
        val session = if (createAccount) client.signUp(email, password) else client.signIn(email, password)
        prefs.setSyncSession(
            access = session.accessToken,
            refresh = session.refreshToken,
            expiresAtMs = session.expiresAtMs,
            userId = session.userId,
            email = session.email.ifBlank { email },
        )
        if (settings.shopId.isNotBlank()) {
            // Already linked: claim this phone's number again in case it was reset.
            val index = client.claimDevice(session, settings.shopId, deviceId())
            store.transaction { db -> raiseIdFloor(db, index) }
            prefs.setSyncShop(settings.shopId, index, settings.isOwner)
        }
    }

    suspend fun createShop(name: String): String = withContext(Dispatchers.IO) {
        val settings = prefs.syncSnapshot()
        val session = validSession(settings)
        val client = SupabaseClient(settings.url, settings.anonKey)
        val shopId = UUID.randomUUID().toString()
        client.createShop(session, shopId, name.trim().ifBlank { "My Shop" })
        val index = client.claimDevice(session, shopId, deviceId())
        prefs.setSyncShop(shopId, index, owner = true)
        prefs.setSyncCursor("", "")
        store.transaction { db -> raiseIdFloor(db, index) }
        rememberDevice(index)
        shopId
    }

    suspend fun joinShop(code: String) = withContext(Dispatchers.IO) {
        val clean = code.trim()
        if (!clean.matches(Regex("[0-9a-fA-F-]{36}"))) {
            throw SyncException("That shop code does not look right. Copy the whole code.")
        }
        val settings = prefs.syncSnapshot()
        val session = validSession(settings)
        val client = SupabaseClient(settings.url, settings.anonKey)
        client.joinShop(session, clean)
        val index = client.claimDevice(session, clean, deviceId())
        prefs.setSyncShop(clean, index, owner = false)
        prefs.setSyncCursor("", "")
        store.transaction { db -> raiseIdFloor(db, index) }
        rememberDevice(index)
    }

    suspend fun signOut() {
        prefs.clearSyncSession()
    }

    suspend fun pendingCount(): Int = store.query { db -> count(db, "sync_outbox") }

    suspend fun syncNow(): SyncOutcome = withContext(Dispatchers.IO) {
        val settings = prefs.syncSnapshot()
        if (!settings.joined) throw SyncException("Sign in and link this phone to a shop first.")
        val session = validSession(settings)
        val client = SupabaseClient(settings.url, settings.anonKey)

        // Re-assert this phone's id block on every sync: a prefix added after the
        // phone was linked (outside payments, for one) must never stay shared with
        // the other phone, or both would mint the same OIN-01 and overwrite it.
        if (settings.deviceIndex > 0) store.transaction { db -> raiseIdFloor(db, settings.deviceIndex) }
        rememberDevice(settings.deviceIndex)

        // The phone that made the shop uploads everything it already had, once.
        if (settings.isOwner && settings.cursor.isBlank()) seedOutbox()

        var pushed = 0
        while (true) {
            val batch = store.query { db -> outboxBatch(db, PUSH_CHUNK) }
            if (batch.isEmpty()) break
            val rows = store.query { db -> batch.mapNotNull { entry -> pushRowFor(db, entry) } }
            if (rows.isNotEmpty()) client.push(session, settings.shopId, rows)
            store.transaction { db -> ackBatch(db, batch) }
            pushed += rows.size
            if (batch.size < PUSH_CHUNK) break
        }

        var pulled = 0
        var skipped = 0
        var cursor = settings.cursor
        while (true) {
            val remote = client.pull(session, settings.shopId, cursor, PULL_CHUNK)
            if (remote.isEmpty()) break
            skipped += store.transaction { db -> applyBatch(db, remote) }
            pulled += remote.size
            val next = remote.last().updatedAt.ifBlank { cursor }
            // A page made only of rows already applied must not park the cursor.
            if (next == cursor) break
            cursor = next
            if (remote.size < PULL_CHUNK) break
        }

        val at = nowIso()
        prefs.setSyncCursor(cursor, at)
        // Photos and proofs are the one thing rows cannot carry: send this phone's
        // files, then fetch the ones the other phone has and this one is missing.
        runCatching { syncFiles(client, session, settings.shopId) }
        SyncOutcome(pushed = pushed, pulled = pulled, skipped = skipped)
    }

    /* --------------------------------------------------------------- files */

    private data class FileRef(val name: String, val proof: Boolean)

    /**
     * Files are copied under the shop id in the bucket, and this phone remembers
     * what it sent so a second sync does not upload the same picture again.
     */
    private suspend fun syncFiles(client: SupabaseClient, session: SyncSession, shopId: String) {
        val refs = store.query { db -> fileRefs(db) }
        if (refs.isEmpty()) return
        val uploaded = store.query { db ->
            db.rawQuery("SELECT name FROM sync_files", null).use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
        }
        val sent = refs.filter { it.name !in uploaded }.take(FILES_PER_SYNC).mapNotNull { ref ->
            val bytes = ref.bytes()?.takeIf { it.size <= MAX_FILE_BYTES } ?: return@mapNotNull null
            client.uploadFile(session, shopId, ref.name, bytes)
            ref.name
        }
        if (sent.isNotEmpty()) {
            // One write per pass: writing per file would queue a sync for each one.
            store.transaction { db ->
                val at = nowIso()
                sent.forEach { name ->
                    db.execSQL(
                        "INSERT OR REPLACE INTO sync_files (name, uploaded_at) VALUES (?, ?)",
                        arrayOf(name, at),
                    )
                }
            }
        }

        refs.filter { !it.exists() }.take(FILES_PER_SYNC).forEach { ref ->
            val bytes = runCatching { client.downloadFile(session, shopId, ref.name) }.getOrNull()
                ?: return@forEach
            if (bytes.isEmpty() || bytes.size > MAX_FILE_BYTES) return@forEach
            ref.write(bytes)
        }
    }

    private fun FileRef.exists(): Boolean =
        if (proof) ProofFiles.exists(context, name) else ShopFiles.exists(context, name)

    private fun FileRef.bytes(): ByteArray? =
        if (proof) ProofFiles.bytes(context, name) else ShopFiles.readBytes(context, name)

    private fun FileRef.write(bytes: ByteArray) {
        if (proof) ProofFiles.writeBytes(context, name, bytes) else ShopFiles.writeBytes(context, name, bytes)
    }

    private fun fileRefs(db: SQLiteDatabase): List<FileRef> {
        val refs = linkedSetOf<FileRef>()
        db.rawQuery("SELECT image_uri FROM products", null).use { cursor ->
            while (cursor.moveToNext()) {
                ShopFiles.managedNames(cursor.getString(0).orEmpty()).forEach { refs += FileRef(it, false) }
            }
        }
        listOf("purchases", "expenses").forEach { table ->
            db.rawQuery("SELECT proof_path FROM $table WHERE proof_path <> ''", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0).orEmpty().trim()
                    if (name.isNotBlank()) refs += FileRef(name, true)
                }
            }
        }
        return refs.toList()
    }

    private suspend fun rememberDevice(index: Int) {
        if (index <= 0) return
        val current = store.query { db ->
            db.rawQuery(
                "SELECT value FROM settings WHERE key = ?",
                arrayOf(ShopDatabase.DEVICE_INDEX_KEY),
            ).use { if (it.moveToFirst()) it.getString(0) else null }
        }
        if (current?.toIntOrNull() == index) return
        store.transaction { db ->
            db.execSQL(
                "INSERT OR REPLACE INTO settings (key, value) VALUES (?, ?)",
                arrayOf(ShopDatabase.DEVICE_INDEX_KEY, index.toString()),
            )
        }
    }

    /* ---------------------------------------------------------------- session */

    private fun requireConfigured(settings: com.gammaerp.android.data.SyncSettings) {
        if (!settings.configured) throw SyncException("Add your server address and public key first.")
    }

    private suspend fun validSession(settings: com.gammaerp.android.data.SyncSettings): SyncSession {
        requireConfigured(settings)
        if (!settings.signedIn) throw SyncException("Sign in first.")
        if (settings.expiresAtMs > System.currentTimeMillis() + 60_000 && settings.accessToken.isNotBlank()) {
            return SyncSession(settings.accessToken, settings.refreshToken, settings.expiresAtMs, settings.userId, settings.email)
        }
        if (settings.refreshToken.isBlank()) throw SyncException("The session expired. Sign in again.")
        val client = SupabaseClient(settings.url, settings.anonKey)
        val refreshed = client.refresh(settings.refreshToken)
        prefs.setSyncSession(
            access = refreshed.accessToken,
            refresh = refreshed.refreshToken,
            expiresAtMs = refreshed.expiresAtMs,
            userId = refreshed.userId.ifBlank { settings.userId },
            email = refreshed.email.ifBlank { settings.email },
        )
        return refreshed.copy(userId = refreshed.userId.ifBlank { settings.userId })
    }

    private fun deviceId(): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() }
            ?: "gammaerp-unknown"

    /* ------------------------------------------------------------------ push */

    private data class OutboxRow(val table: String, val rowId: String, val op: String, val changedAt: String)

    private fun outboxBatch(db: SQLiteDatabase, limit: Int): List<OutboxRow> =
        db.rawQuery(
            "SELECT table_name, row_id, op, changed_at FROM sync_outbox ORDER BY changed_at ASC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            val list = ArrayList<OutboxRow>(cursor.count.coerceAtLeast(0))
            while (cursor.moveToNext()) {
                list += OutboxRow(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3))
            }
            list
        }

    private fun pushRowFor(db: SQLiteDatabase, entry: OutboxRow): PushRow? {
        val pk = primaryKeys[entry.table] ?: return null
        if (entry.op == "DELETE") return PushRow(entry.table, entry.rowId, null, true, entry.changedAt)
        val data = rowJson(db, entry.table, pk, entry.rowId)
            // The row is gone locally even though the delete trigger never ran.
            ?: return PushRow(entry.table, entry.rowId, null, true, entry.changedAt)
        return PushRow(entry.table, entry.rowId, data, false, entry.changedAt)
    }

    private fun ackBatch(db: SQLiteDatabase, batch: List<OutboxRow>) {
        batch.forEach { entry ->
            db.execSQL(
                "DELETE FROM sync_outbox WHERE table_name = ? AND row_id = ? AND changed_at = ?",
                arrayOf(entry.table, entry.rowId, entry.changedAt),
            )
            db.execSQL(
                "INSERT OR REPLACE INTO sync_versions (table_name, row_id, updated_at) VALUES (?, ?, ?)",
                arrayOf(entry.table, entry.rowId, entry.changedAt),
            )
        }
    }

    private fun rowJson(db: SQLiteDatabase, table: String, pk: String, rowId: String): JSONObject? =
        db.rawQuery("SELECT * FROM $table WHERE $pk = ?", arrayOf(rowId)).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val json = JSONObject()
            for (index in 0 until cursor.columnCount) {
                val name = cursor.getColumnName(index)
                when (cursor.getType(index)) {
                    Cursor.FIELD_TYPE_NULL -> json.put(name, JSONObject.NULL)
                    Cursor.FIELD_TYPE_INTEGER -> json.put(name, cursor.getLong(index))
                    Cursor.FIELD_TYPE_FLOAT -> json.put(name, cursor.getDouble(index))
                    else -> json.put(name, cursor.getString(index) ?: "")
                }
            }
            json
        }

    /** Uploads what this shop already held before it was linked. */
    private suspend fun seedOutbox() {
        store.transaction { db ->
            if (count(db, "sync_outbox") > 0) return@transaction
            val at = nowIso()
            ShopDatabase.SYNC_TABLES.forEach { (table, pk) ->
                val filter = if (table == "settings") {
                    " WHERE key IN (" + ShopDatabase.SYNCED_SETTINGS.joinToString(", ") { "'$it'" } + ")"
                } else {
                    ""
                }
                db.execSQL(
                    "INSERT OR REPLACE INTO sync_outbox (table_name, row_id, op, changed_at) " +
                        "SELECT '$table', $pk, 'UPSERT', ? FROM $table$filter",
                    arrayOf(at),
                )
            }
        }
    }

    /* ------------------------------------------------------------------ pull */

    private fun applyBatch(db: SQLiteDatabase, rows: List<RemoteRow>): Int {
        var skipped = 0
        db.execSQL("INSERT OR REPLACE INTO sync_suppress (id) VALUES (1)")
        try {
            rows.forEach { row ->
                val pk = primaryKeys[row.table] ?: return@forEach
                val pending = pendingChange(db, row.table, row.rowId)
                if (pending != null && pending > row.updatedAt) {
                    noteConflict(db, row, pending)
                    skipped += 1
                    return@forEach
                }
                val applied = if (row.deleted) {
                    db.delete(row.table, "$pk = ?", arrayOf(row.rowId)) > 0
                } else {
                    val data = row.data ?: return@forEach
                    writeRow(db, row.table, pk, row.rowId, data)
                }
                if (!applied) return@forEach
                db.execSQL(
                    "INSERT OR REPLACE INTO sync_versions (table_name, row_id, updated_at) VALUES (?, ?, ?)",
                    arrayOf(row.table, row.rowId, row.updatedAt),
                )
                if (pending != null) {
                    db.execSQL(
                        "DELETE FROM sync_outbox WHERE table_name = ? AND row_id = ?",
                        arrayOf(row.table, row.rowId),
                    )
                }
            }
        } finally {
            db.execSQL("DELETE FROM sync_suppress")
        }
        return skipped
    }

    private fun writeRow(db: SQLiteDatabase, table: String, pk: String, rowId: String, data: JSONObject): Boolean {
        if (table == "stock_movements" && appliedBefore(db, table, rowId)) return false
        if (table == "settings") {
            val key = rowId
            if (key == "order_seq") {
                val remote = data.optLong("value", 0)
                val local = db.rawQuery("SELECT value FROM settings WHERE key = 'order_seq'", null)
                    .use { if (it.moveToFirst()) it.getString(0).toLongOrNull() ?: 0L else 0L }
                // The order counter only ever moves forward, whichever phone used it.
                if (remote <= local) return false
            }
        }

        val values = valuesOf(db, table, data)
        if (table == "products") {
            // Inventory is counted per phone; a remote row must not reset it.
            val stock = db.rawQuery("SELECT stock FROM products WHERE id = ?", arrayOf(rowId))
                .use { if (it.moveToFirst()) it.getInt(0) else null }
            if (stock != null) values.put("stock", stock)
        }
        if (values.size() == 0) return false

        if (table == "stock_movements") {
            val qtyDelta = data.optInt("qty_delta", 0)
            val productId = if (data.isNull("product_id")) null else data.optInt("product_id")
            db.insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            if (productId != null && qtyDelta != 0) {
                db.execSQL("UPDATE products SET stock = stock + ? WHERE id = ?", arrayOf(qtyDelta, productId))
            }
            return true
        }

        db.insertWithOnConflict(table, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        return true
    }

    /** Columns the local table actually has, so an older install ignores new ones. */
    private fun valuesOf(db: SQLiteDatabase, table: String, data: JSONObject): ContentValues {
        val columns = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val names = HashSet<String>()
            while (cursor.moveToNext()) names += cursor.getString(1)
            names
        }
        val values = ContentValues()
        data.keys().forEach { key ->
            if (key !in columns) return@forEach
            when (val value = data.get(key)) {
                null, JSONObject.NULL -> values.putNull(key)
                is Boolean -> values.put(key, if (value) 1 else 0)
                is Int -> values.put(key, value.toLong())
                is Long -> values.put(key, value)
                is Double -> values.put(key, value)
                is Number -> values.put(key, value.toLong())
                else -> values.put(key, value.toString())
            }
        }
        return values
    }

    private fun appliedBefore(db: SQLiteDatabase, table: String, rowId: String): Boolean =
        db.rawQuery(
            "SELECT 1 FROM sync_versions WHERE table_name = ? AND row_id = ?",
            arrayOf(table, rowId),
        ).use { it.moveToFirst() }

    private fun pendingChange(db: SQLiteDatabase, table: String, rowId: String): String? =
        db.rawQuery(
            "SELECT changed_at FROM sync_outbox WHERE table_name = ? AND row_id = ?",
            arrayOf(table, rowId),
        ).use { if (it.moveToFirst()) it.getString(0) else null }

    /** Keeps both versions so the owner decides, instead of one silently winning. */
    private fun noteConflict(db: SQLiteDatabase, row: RemoteRow, pendingAt: String) {
        db.execSQL(
            "DELETE FROM sync_conflicts WHERE table_name = ? AND row_id = ?",
            arrayOf(row.table, row.rowId),
        )
        db.execSQL(
            "INSERT INTO sync_conflicts " +
                "(table_name, row_id, local_at, remote_at, remote_deleted, remote_data, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)",
            arrayOf(
                row.table,
                row.rowId,
                pendingAt,
                row.updatedAt,
                if (row.deleted) 1 else 0,
                row.data?.toString().orEmpty(),
                nowIso(),
            ),
        )
    }

    /* ------------------------------------------------------------ conflicts */

    suspend fun conflicts(limit: Int = 50): List<SyncConflict> = store.query { db ->
        db.rawQuery(
            "SELECT id, table_name, row_id, local_at, remote_at, remote_deleted " +
                "FROM sync_conflicts ORDER BY created_at DESC, id DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            val list = ArrayList<SyncConflict>(cursor.count.coerceAtLeast(0))
            while (cursor.moveToNext()) {
                list += SyncConflict(
                    id = cursor.getLong(0),
                    table = cursor.getString(1),
                    rowId = cursor.getString(2),
                    localAt = cursor.getString(3).orEmpty(),
                    remoteAt = cursor.getString(4).orEmpty(),
                    remoteDeleted = cursor.getInt(5) != 0,
                )
            }
            list
        }
    }

    /**
     * Applies the owner's choice for one row and forgets the conflict. Choosing the
     * server side overwrites this phone now; choosing this phone re-queues its edit
     * so the next sync overwrites the server.
     */
    suspend fun resolveConflict(id: Long, useServer: Boolean) = withContext(Dispatchers.IO) {
        store.transaction { db ->
            val conflict = db.rawQuery(
                "SELECT table_name, row_id, remote_at, remote_deleted, remote_data FROM sync_conflicts WHERE id = ?",
                arrayOf(id.toString()),
            ).use { cursor ->
                if (!cursor.moveToFirst()) null else ConflictRow(
                    table = cursor.getString(0),
                    rowId = cursor.getString(1),
                    remoteAt = cursor.getString(2).orEmpty(),
                    deleted = cursor.getInt(3) != 0,
                    remoteData = cursor.getString(4).orEmpty(),
                )
            } ?: throw SyncException("That conflict is already resolved.")
            val pk = primaryKeys[conflict.table]
            if (pk != null) {
                if (useServer) {
                    val applied = if (conflict.deleted) {
                        db.delete(conflict.table, "$pk = ?", arrayOf(conflict.rowId)) > 0
                    } else {
                        val data = runCatching { JSONObject(conflict.remoteData) }.getOrNull()
                        data != null && writeRow(db, conflict.table, pk, conflict.rowId, data)
                    }
                    if (applied) {
                        db.execSQL(
                            "INSERT OR REPLACE INTO sync_versions (table_name, row_id, updated_at) VALUES (?, ?, ?)",
                            arrayOf(conflict.table, conflict.rowId, conflict.remoteAt),
                        )
                    }
                    db.execSQL(
                        "DELETE FROM sync_outbox WHERE table_name = ? AND row_id = ?",
                        arrayOf(conflict.table, conflict.rowId),
                    )
                } else {
                    val stillThere = rowJson(db, conflict.table, pk, conflict.rowId) != null
                    db.execSQL(
                        "INSERT OR REPLACE INTO sync_outbox (table_name, row_id, op, changed_at) VALUES (?, ?, ?, ?)",
                        arrayOf(conflict.table, conflict.rowId, if (stillThere) "UPSERT" else "DELETE", nowIso()),
                    )
                }
            }
            db.delete("sync_conflicts", "id = ?", arrayOf(id.toString()))
        }
    }

    private data class ConflictRow(
        val table: String,
        val rowId: String,
        val remoteAt: String,
        val deleted: Boolean,
        val remoteData: String,
    )

    /* ------------------------------------------------------------ device ids */

    private fun count(db: SQLiteDatabase, table: String): Int =
        db.rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) }

    /**
     * Both phones create rows offline, so ids must not collide. Each phone owns a
     * block of a million: phone 0 keeps 1..999,999, phone 1 starts at 1,000,000.
     */
    private fun raiseIdFloor(db: SQLiteDatabase, index: Int) {
        if (index <= 0) return
        val floor = index.toLong() * 1_000_000L
        AUTOINCREMENT_TABLES.forEach { table ->
            val current = db.rawQuery("SELECT seq FROM sqlite_sequence WHERE name = ?", arrayOf(table))
                .use { if (it.moveToFirst()) it.getLong(0) else -1L }
            when {
                current < 0 -> runCatching {
                    db.execSQL("INSERT INTO sqlite_sequence (name, seq) VALUES (?, ?)", arrayOf(table, floor))
                }
                current < floor -> db.execSQL(
                    "UPDATE sqlite_sequence SET seq = ? WHERE name = ?",
                    arrayOf(floor, table),
                )
            }
        }
        // Human-readable ids carry the same block so two phones never mint one id.
        TEXT_ID_PREFIXES.forEach { prefix ->
            val key = "id_seq_$prefix"
            val current = db.rawQuery("SELECT value FROM settings WHERE key = ?", arrayOf(key))
                .use { if (it.moveToFirst()) it.getString(0).toLongOrNull() ?: 0L else 0L }
            if (current < floor) {
                db.execSQL(
                    "INSERT OR REPLACE INTO settings (key, value) VALUES (?, ?)",
                    arrayOf(key, floor.toString()),
                )
            }
        }
        // order_seq deliberately stays out of the block: the order number is one
        // shop-wide sequence, so a second phone must not jump it to 1000001.
    }

    /* --------------------------------------------------------------- testing */

    /** Replays a pull with no network, so the merge rules are unit tested. */
    internal fun applyRemote(db: SQLiteDatabase, rows: List<RemoteRow>): Int = applyBatch(db, rows)

    internal fun rowForTest(db: SQLiteDatabase, table: String, rowId: String): JSONObject? {
        val pk = primaryKeys[table] ?: return null
        return rowJson(db, table, pk, rowId)
    }

    internal suspend fun seedForTest() = seedOutbox()

    internal fun raiseFloorForTest(db: SQLiteDatabase, index: Int) = raiseIdFloor(db, index)

    private fun nowIso(): String =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(java.time.ZoneOffset.UTC)
            .format(Instant.now())

    companion object {
        private const val PUSH_CHUNK = 200
        private const val PULL_CHUNK = 300
        /** Files are moved in small batches so one sync never feels stuck. */
        private const val FILES_PER_SYNC = 12
        private const val MAX_FILE_BYTES = 8 * 1024 * 1024

        /** Only tables that are shared: activity_log never leaves this phone. */
        private val AUTOINCREMENT_TABLES = listOf(
            "products", "product_variants", "sale_items", "stock_movements",
            "purchase_items", "accounts", "channels", "delivery_methods",
            "expense_categories",
        )

        /**
         * Every prefix that mints a text id. A prefix missing here is shared by
         * both phones, and the second phone's row silently replaces the first's.
         */
        private val TEXT_ID_PREFIXES = listOf("ORD", "PUR", "EXP", "PIN", "POU", "TRN", "PAY", "OIN", "OOU")
    }
}
