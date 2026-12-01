package com.ethiopiyano.research.data.remote

import com.ethiopiyano.research.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

@Serializable
data class SupabaseAuthUser(
    val id: String,
    val email: String? = null,
    @SerialName("user_metadata") val userMetadata: JsonObject? = null
)

@Serializable
data class SupabaseAuthSession(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val user: SupabaseAuthUser? = null
)

@Serializable
data class SupabaseFolderDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("research_section") val researchSection: String,
    @SerialName("parent_id") val parentId: String? = null,
    val name: String,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("created_at_ms") val createdAtMs: Long,
    @SerialName("updated_at_ms") val updatedAtMs: Long,
    @SerialName("deleted_at_ms") val deletedAtMs: Long? = null
)

@Serializable
data class SupabaseDocumentDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("folder_id") val folderId: String? = null,
    @SerialName("research_section") val researchSection: String,
    val title: String,
    @SerialName("content_json") val contentJson: String,
    @SerialName("plain_text") val plainText: String,
    @SerialName("is_favorite") val isFavorite: Boolean = false,
    @SerialName("created_at_ms") val createdAtMs: Long,
    @SerialName("updated_at_ms") val updatedAtMs: Long,
    @SerialName("deleted_at_ms") val deletedAtMs: Long? = null
)

@Serializable
data class SupabaseTagDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    val name: String,
    @SerialName("created_at_ms") val createdAtMs: Long,
    @SerialName("updated_at_ms") val updatedAtMs: Long,
    @SerialName("deleted_at_ms") val deletedAtMs: Long? = null
)

@Serializable
data class SupabaseDocumentTagDto(
    @SerialName("document_id") val documentId: String,
    @SerialName("tag_id") val tagId: String,
    @SerialName("user_id") val userId: String,
    @SerialName("created_at_ms") val createdAtMs: Long = 0L
)

@Serializable
data class SupabaseAttachmentDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("document_id") val documentId: String? = null,
    @SerialName("file_name") val fileName: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("file_size") val fileSize: Long,
    @SerialName("remote_path") val remotePath: String? = null,
    @SerialName("is_inline_image") val isInlineImage: Boolean = false,
    val caption: String? = null,
    @SerialName("created_at_ms") val createdAtMs: Long,
    @SerialName("updated_at_ms") val updatedAtMs: Long,
    @SerialName("deleted_at_ms") val deletedAtMs: Long? = null
)

class SupabaseClient {
    private val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    // --- Auth ---

    suspend fun signUp(name: String, email: String, password: String): Result<SupabaseAuthSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = """{"email":${json.encodeToString(email)},"password":${json.encodeToString(password)},"data":{"name":${json.encodeToString(name)}}}"""
                val req = Request.Builder()
                    .url("$baseUrl/auth/v1/signup")
                    .header("apikey", anonKey)
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error(parseSupabaseError(resp.code, raw))
                    val session = json.decodeFromString<SupabaseAuthSession>(raw)
                    if (session.accessToken != null && session.user != null) {
                        upsertProfile(session.accessToken, session.user.id, name, email)
                    }
                    session
                }
            }
        }

    suspend fun signIn(email: String, password: String): Result<SupabaseAuthSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = """{"email":${json.encodeToString(email)},"password":${json.encodeToString(password)}}"""
                val req = Request.Builder()
                    .url("$baseUrl/auth/v1/token?grant_type=password")
                    .header("apikey", anonKey)
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error(parseSupabaseError(resp.code, raw))
                    json.decodeFromString<SupabaseAuthSession>(raw)
                }
            }
        }

    suspend fun refreshSession(refreshToken: String): Result<SupabaseAuthSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = """{"refresh_token":${json.encodeToString(refreshToken)}}"""
                val req = Request.Builder()
                    .url("$baseUrl/auth/v1/token?grant_type=refresh_token")
                    .header("apikey", anonKey)
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error(parseSupabaseError(resp.code, raw))
                    json.decodeFromString<SupabaseAuthSession>(raw)
                }
            }
        }

    suspend fun recoverPassword(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = """{"email":${json.encodeToString(email)}}"""
            val req = Request.Builder()
                .url("$baseUrl/auth/v1/recover")
                .header("apikey", anonKey)
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error(parseSupabaseError(resp.code, resp.body?.string().orEmpty()))
                }
            }
        }
    }

    suspend fun signOut(accessToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/auth/v1/logout")
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $accessToken")
                .post("".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().close()
        }
    }

    private fun upsertProfile(accessToken: String, userId: String, name: String, email: String) {
        runCatching {
            val body = """{"id":${json.encodeToString(userId)},"name":${json.encodeToString(name)},"email":${json.encodeToString(email)}}"""
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/profiles")
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $accessToken")
                .header("Prefer", "resolution=merge-duplicates")
                .post(body.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().close()
        }
    }

    // --- PostgREST Sync ---

    suspend fun pullFolders(accessToken: String, sinceMs: Long): List<SupabaseFolderDto> =
        getRest(accessToken, "folders?updated_at_ms=gt.$sinceMs&select=*")

    suspend fun upsertFolders(accessToken: String, rows: List<SupabaseFolderDto>) {
        if (rows.isEmpty()) return
        postRest(accessToken, "folders", json.encodeToString(rows))
    }

    suspend fun pullDocuments(accessToken: String, sinceMs: Long): List<SupabaseDocumentDto> =
        getRest(accessToken, "documents?updated_at_ms=gt.$sinceMs&select=*")

    suspend fun upsertDocuments(accessToken: String, rows: List<SupabaseDocumentDto>) {
        if (rows.isEmpty()) return
        postRest(accessToken, "documents", json.encodeToString(rows))
    }

    suspend fun pullTags(accessToken: String, sinceMs: Long): List<SupabaseTagDto> =
        getRest(accessToken, "tags?updated_at_ms=gt.$sinceMs&select=*")

    suspend fun upsertTags(accessToken: String, rows: List<SupabaseTagDto>) {
        if (rows.isEmpty()) return
        postRest(accessToken, "tags", json.encodeToString(rows))
    }

    suspend fun pullDocumentTags(accessToken: String): List<SupabaseDocumentTagDto> =
        getRest(accessToken, "document_tags?select=*")

    suspend fun replaceDocumentTags(
        accessToken: String,
        userId: String,
        documentId: String,
        tagIds: List<String>
    ) = withContext(Dispatchers.IO) {
        val delReq = Request.Builder()
            .url("$baseUrl/rest/v1/document_tags?document_id=eq.$documentId")
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        client.newCall(delReq).execute().close()

        if (tagIds.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val dtos = tagIds.map { tid ->
                SupabaseDocumentTagDto(documentId = documentId, tagId = tid, userId = userId, createdAtMs = now)
            }
            postRest(accessToken, "document_tags", json.encodeToString(dtos))
        }
    }

    suspend fun pullAttachments(accessToken: String, sinceMs: Long): List<SupabaseAttachmentDto> =
        getRest(accessToken, "attachments?updated_at_ms=gt.$sinceMs&select=*")

    suspend fun upsertAttachments(accessToken: String, rows: List<SupabaseAttachmentDto>) {
        if (rows.isEmpty()) return
        postRest(accessToken, "attachments", json.encodeToString(rows))
    }

    // --- Supabase Storage ---

    suspend fun uploadStorageFile(
        accessToken: String,
        userId: String,
        attachmentId: String,
        file: File,
        mimeType: String
    ): String = withContext(Dispatchers.IO) {
        val safeName = file.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val objectPath = "$userId/${attachmentId}_$safeName"
        val req = Request.Builder()
            .url("$baseUrl/storage/v1/object/research-attachments/$objectPath")
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $accessToken")
            .header("x-upsert", "true")
            .post(file.asRequestBody(mimeType.toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Storage upload failed (${resp.code}): $raw")
        }
        objectPath
    }

    suspend fun downloadStorageFile(
        accessToken: String,
        remotePath: String,
        onStream: (InputStream) -> Unit
    ) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/storage/v1/object/research-attachments/$remotePath")
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Storage download failed (${resp.code})")
            val stream = resp.body?.byteStream() ?: error("Empty download body")
            stream.use { onStream(it) }
        }
    }

    private suspend inline fun <reified T> getRest(accessToken: String, pathAndQuery: String): List<T> =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/$pathAndQuery")
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseSupabaseError(resp.code, raw))
                json.decodeFromString<List<T>>(raw)
            }
        }

    private suspend fun postRest(accessToken: String, table: String, body: String) =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/$table")
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $accessToken")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates")
                .post(body.toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseSupabaseError(resp.code, raw))
            }
        }

    private fun parseSupabaseError(code: Int, raw: String): String {
        val parsed = runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["msg"]?.jsonPrimitive?.content
                ?: obj["error_description"]?.jsonPrimitive?.content
                ?: obj["message"]?.jsonPrimitive?.content
        }.getOrNull()
        return parsed ?: "HTTP $code: $raw"
    }
}

