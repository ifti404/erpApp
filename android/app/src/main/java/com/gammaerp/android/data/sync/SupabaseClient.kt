package com.gammaerp.android.data.sync

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/** A problem the owner can act on: wrong password, missing shop, no connection. */
class SyncException(message: String, val status: Int = 0) : Exception(message)

data class SyncSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val userId: String,
    val email: String,
)

/** One row on its way up. `data` is the whole row; a delete carries only the id. */
data class PushRow(
    val table: String,
    val rowId: String,
    val data: JSONObject?,
    val deleted: Boolean,
    val changedAt: String,
)

data class RemoteRow(
    val table: String,
    val rowId: String,
    val data: JSONObject?,
    val deleted: Boolean,
    val updatedAt: String,
)

/**
 * Talks to a Supabase project (Postgres + email/password auth) over plain HTTPS.
 *
 * Only the public anon key is used; row level security on the server decides what
 * the signed-in account may read and write. No SDK is bundled, so the app keeps
 * building and running exactly as before when it has no connection.
 */
class SupabaseClient(
    private val baseUrl: String,
    private val anonKey: String,
) {

    private companion object {
        /** The one bucket the setup SQL creates for product photos and payment proofs. */
        const val BUCKET = "shop-files"
    }

    /* ------------------------------------------------------------------ auth */

    fun signUp(email: String, password: String): SyncSession =
        session(JSONObject().put("email", email).put("password", password), "signup")

    fun signIn(email: String, password: String): SyncSession =
        session(JSONObject().put("email", email).put("password", password), "token?grant_type=password")

    fun refresh(refreshToken: String): SyncSession =
        session(JSONObject().put("refresh_token", refreshToken), "token?grant_type=refresh_token")

    private fun session(body: JSONObject, path: String): SyncSession {
        val text = send("POST", "auth/v1/$path", body.toString(), bearer = null)
        val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
        val access = json.optString("access_token")
        if (access.isBlank()) {
            // With "Confirm email" on, Supabase creates the account but returns no
            // session until the link is opened.
            throw SyncException(
                "The account was created. Open the confirmation email, then sign in here.",
                json.optInt("code", 0),
            )
        }
        val user = json.optJSONObject("user")
        return SyncSession(
            accessToken = access,
            refreshToken = json.optString("refresh_token"),
            expiresAtMs = System.currentTimeMillis() + json.optLong("expires_in", 3600L) * 1000L,
            userId = user?.optString("id").orEmpty(),
            email = user?.optString("email").orEmpty().ifBlank { json.optString("email") },
        )
    }

    /* ------------------------------------------------------------------ shop */

    fun createShop(session: SyncSession, shopId: String, name: String) {
        send(
            "POST",
            "rest/v1/shops",
            JSONArray().put(
                JSONObject()
                    .put("id", shopId)
                    .put("name", name)
                    .put("owner_id", session.userId),
            ).toString(),
            bearer = session.accessToken,
            prefer = "return=minimal",
        )
        addMember(session, shopId)
    }

    fun joinShop(session: SyncSession, shopId: String) = addMember(session, shopId)

    private fun addMember(session: SyncSession, shopId: String) {
        send(
            "POST",
            "rest/v1/shop_members",
            JSONArray().put(
                JSONObject()
                    .put("shop_id", shopId)
                    .put("user_id", session.userId)
                    .put("email", session.email),
            ).toString(),
            bearer = session.accessToken,
            prefer = "resolution=merge-duplicates,return=minimal",
        )
    }

    /** Asks the server which number this phone is, so its new ids never clash. */
    fun claimDevice(session: SyncSession, shopId: String, deviceId: String): Int {
        val text = send(
            "POST",
            "rest/v1/rpc/claim_device",
            JSONObject().put("p_shop", shopId).put("p_device", deviceId).toString(),
            bearer = session.accessToken,
        )
        val index = text.trim().toIntOrNull()
            ?: throw SyncException("The server did not return a device number.")
        if (index < 0 || index > 90) throw SyncException("This shop already has too many phones.")
        return index
    }

    /* ------------------------------------------------------------------- rows */

    fun push(session: SyncSession, shopId: String, rows: List<PushRow>) {
        if (rows.isEmpty()) return
        val body = JSONArray()
        rows.forEach { row ->
            body.put(
                JSONObject()
                    .put("shop_id", shopId)
                    .put("table_name", row.table)
                    .put("row_id", row.rowId)
                    .put("data", row.data ?: JSONObject.NULL)
                    .put("deleted", row.deleted)
                    .put("updated_at", row.changedAt)
                    .put("updated_by", session.userId),
            )
        }
        send(
            "POST",
            "rest/v1/sync_rows?on_conflict=shop_id,table_name,row_id",
            body.toString(),
            bearer = session.accessToken,
            prefer = "resolution=merge-duplicates,return=minimal",
        )
    }

    fun pull(session: SyncSession, shopId: String, cursor: String, limit: Int = 300): List<RemoteRow> {
        val since = if (cursor.isBlank()) "1970-01-01T00:00:00Z" else cursor
        val query = buildString {
            append("rest/v1/sync_rows?select=table_name,row_id,data,deleted,updated_at")
            append("&shop_id=eq.").append(encode(shopId))
            append("&updated_at=gte.").append(encode(since))
            append("&order=updated_at.asc,table_name.asc,row_id.asc")
            append("&limit=").append(limit)
        }
        val text = send("GET", query, null, bearer = session.accessToken)
        val array = runCatching { JSONArray(text) }.getOrElse { JSONArray() }
        val rows = ArrayList<RemoteRow>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val data = obj.opt("data")
            rows += RemoteRow(
                table = obj.optString("table_name"),
                rowId = obj.optString("row_id"),
                data = (data as? JSONObject)?.takeIf { it !== JSONObject.NULL },
                deleted = obj.optBoolean("deleted"),
                updatedAt = obj.optString("updated_at"),
            )
        }
        return rows
    }

    /* ----------------------------------------------------------------- files */

    /**
     * Photos and payment proofs share one private bucket. Objects are stored under
     * the shop id, and the setup SQL limits each account to its own shop's folder.
     */
    fun uploadFile(session: SyncSession, shopId: String, name: String, bytes: ByteArray) {
        sendRaw(
            method = "POST",
            path = "storage/v1/object/$BUCKET/${encode(shopId)}/${encode(name)}",
            body = bytes,
            bearer = session.accessToken,
            headers = mapOf("x-upsert" to "true", "Content-Type" to guessType(name)),
        )
    }

    /** Null when the other phone has never uploaded that file. */
    fun downloadFile(session: SyncSession, shopId: String, name: String): ByteArray? = try {
        sendRaw(
            method = "GET",
            path = "storage/v1/object/$BUCKET/${encode(shopId)}/${encode(name)}",
            body = null,
            bearer = session.accessToken,
        )
    } catch (missing: SyncException) {
        // Storage answers 400 with "Object not found" on older projects, 404 on newer.
        if (missing.status == 400 || missing.status == 404) null else throw missing
    }

    private fun guessType(name: String): String = when {
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) -> "image/jpeg"
        name.endsWith(".webp", true) -> "image/webp"
        name.endsWith(".pdf", true) -> "application/pdf"
        else -> "application/octet-stream"
    }

    /* ---------------------------------------------------------------- plumbing */

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun send(
        method: String,
        path: String,
        body: String?,
        bearer: String?,
        prefer: String? = null,
    ): String {
        if (baseUrl.isBlank() || anonKey.isBlank()) {
            throw SyncException("Add the server address and public key first.")
        }
        val connection = runCatching { URL("$baseUrl/$path").openConnection() as HttpURLConnection }
            .getOrElse { throw SyncException("That server address is not valid.") }
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("apikey", anonKey)
            connection.setRequestProperty("Authorization", "Bearer ${bearer ?: anonKey}")
            connection.setRequestProperty("Accept", "application/json")
            if (prefer != null) connection.setRequestProperty("Prefer", prefer)
            if (body != null) {
                connection.setRequestProperty("Content-Type", "application/json")
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw SyncException(explain(status, text, "$method ${path.substringBefore('?')}"), status)
            }
            return text
        } catch (sync: SyncException) {
            throw sync
        } catch (caught: Exception) {
            throw SyncException(reason(caught))
        } finally {
            connection.disconnect()
        }
    }

    /** Binary request used by uploads and downloads; no JSON in sight. */
    private fun sendRaw(
        method: String,
        path: String,
        body: ByteArray?,
        bearer: String?,
        headers: Map<String, String> = emptyMap(),
    ): ByteArray {
        if (baseUrl.isBlank() || anonKey.isBlank()) {
            throw SyncException("Add the server address and public key first.")
        }
        val connection = runCatching { URL("$baseUrl/$path").openConnection() as HttpURLConnection }
            .getOrElse { throw SyncException("That server address is not valid.") }
        try {
            connection.requestMethod = method
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("apikey", anonKey)
            connection.setRequestProperty("Authorization", "Bearer ${bearer ?: anonKey}")
            headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            if (status in 200..299) {
                return connection.inputStream?.use { it.readBytes() } ?: ByteArray(0)
            }
            val text = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw SyncException(explain(status, text, "$method ${path.substringBefore('?')}"), status)
        } catch (sync: SyncException) {
            throw sync
        } catch (caught: Exception) {
            throw SyncException(reason(caught))
        } finally {
            connection.disconnect()
        }
    }

    /** Names the real networking failure instead of one vague message for all of them. */
    private fun reason(caught: Exception): String = when (caught) {
        is java.net.UnknownHostException ->
            "That server address was not found. Copy the Project URL exactly " +
                "(https://your-project.supabase.co) and check the phone has internet."
        is javax.net.ssl.SSLException ->
            "The secure connection failed. Check the phone's date and time, then try again."
        is java.net.SocketTimeoutException ->
            "The server did not answer in time. Try again on a better connection."
        is java.net.ConnectException ->
            "The server refused the connection. Check the Project URL, and that the " +
                "Supabase project is not paused."
        else -> {
            val why = (caught.message ?: caught.javaClass.simpleName).take(120)
            "Could not reach the server ($why). Check the connection."
        }
    }

    private fun explain(status: Int, body: String, where: String = ""): String {
        val json = runCatching { JSONObject(body) }.getOrNull()
        val detail = json?.optString("error_description").orEmpty()
            .ifBlank { json?.optString("message").orEmpty() }
            .ifBlank { json?.optString("msg").orEmpty() }
            .ifBlank { json?.optString("hint").orEmpty() }
            .ifBlank { body.take(160) }
        // The failing request and the server's own words, so a refusal can be traced
        // instead of guessed at. It is the owner's own project, so nothing sensitive.
        val trace = listOfNotNull(
            where.ifBlank { null },
            "HTTP $status",
            detail.ifBlank { null },
        ).joinToString(" · ")
        return when {
            detail.contains("Invalid login credentials", ignoreCase = true) -> "Wrong email or password."
            detail.contains("already registered", ignoreCase = true) -> "That email already has an account. Sign in instead."
            detail.contains("Password should be", ignoreCase = true) -> "Use at least 6 characters for the password."
            detail.contains("invalid_grant", ignoreCase = true) -> "Wrong email or password."
            detail.contains("foreign key", ignoreCase = true) ->
                "That shop code was not found on the server."
            detail.contains("relation", ignoreCase = true) && detail.contains("does not exist", ignoreCase = true) ->
                "The server is missing its tables. Run the setup SQL once in Supabase."
            detail.contains("row-level security", ignoreCase = true) ->
                "The server refused that for this account. Check the setup SQL was run in full. ($trace)"
            status == 401 -> "The session expired. Sign in again."
            status == 403 || status == 404 ->
                "That shop code was not found, or it is not shared with this account. ($trace)"
            status >= 500 -> "The server had a problem. Try again in a moment."
            else -> detail.ifBlank { "The server refused that." } + " ($trace)"
        }
    }
}
