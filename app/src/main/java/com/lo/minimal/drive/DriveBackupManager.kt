package com.lo.minimal.drive

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Optional Google Drive backup.
 *
 * - Authorization uses Google Play services AuthorizationClient with the
 *   least-privilege `drive.file` scope: the app can only see files it created.
 * - Files live in a visible "Minimal" folder in the user's Drive:
 *   minimal-backup.json (full backup) and Expenses_All_Records.csv.
 * - Drive REST API v3 is called directly with OkHttp (no heavy API client).
 * - Nothing leaves the device until the user connects and taps Upload.
 *
 * Requires a Google Cloud OAuth Android client for this app's package name
 * and signing SHA-1. See README "Google Drive backup setup".
 */
class DriveBackupManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("minimal_drive", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    val isConnected: Boolean get() = prefs.getBoolean(KEY_CONNECTED, false)
    val lastBackupAt: Long get() = prefs.getLong(KEY_LAST_BACKUP, 0L)

    sealed interface AuthOutcome {
        data class Authorized(val accessToken: String) : AuthOutcome
        /** UI must launch this PendingIntent, then call [resultFromIntent]. */
        data class NeedsResolution(val pendingIntent: PendingIntent) : AuthOutcome
    }

    suspend fun authorize(activity: Activity): AuthOutcome {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()
        val result = suspendCancellableCoroutine<AuthorizationResult> { cont ->
            Identity.getAuthorizationClient(activity).authorize(request)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        return outcomeOf(result)
    }

    fun resultFromIntent(activity: Activity, data: android.content.Intent?): AuthOutcome {
        val result = Identity.getAuthorizationClient(activity)
            .getAuthorizationResultFromIntent(data)
        return outcomeOf(result)
    }

    private fun outcomeOf(result: AuthorizationResult): AuthOutcome {
        val pending = result.pendingIntent
        return if (result.hasResolution() && pending != null) {
            AuthOutcome.NeedsResolution(pending)
        } else {
            val token = result.accessToken
                ?: throw IOException("Google authorization did not return an access token.")
            prefs.edit().putBoolean(KEY_CONNECTED, true).apply()
            AuthOutcome.Authorized(token)
        }
    }

    fun disconnect() {
        prefs.edit().clear().apply()
    }

    /** Upload (create or update) JSON + CSV backups. Returns backup timestamp. */
    suspend fun uploadBackup(accessToken: String, json: String, csv: String): Long =
        withContext(Dispatchers.IO) {
            val folderId = findOrCreateFolder(accessToken)
            upsertFile(accessToken, folderId, BACKUP_JSON_NAME, "application/json", json, KEY_JSON_ID)
            upsertFile(accessToken, folderId, BACKUP_CSV_NAME, "text/csv", csv, KEY_CSV_ID)
            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_BACKUP, now).putBoolean(KEY_CONNECTED, true).apply()
            now
        }

    /** Download the JSON backup text, or null when no backup exists yet. */
    suspend fun downloadBackup(accessToken: String): String? = withContext(Dispatchers.IO) {
        val folderId = findFolder(accessToken) ?: return@withContext null
        val fileId = findFile(accessToken, folderId, BACKUP_JSON_NAME) ?: return@withContext null
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $accessToken")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw driveError(response.code)
            response.body?.string()
        }
    }

    private fun findFolder(token: String): String? {
        val query = "name='Minimal' and mimeType='application/vnd.google-apps.folder' and trashed=false"
        return searchFirstId(token, query)
    }

    private fun findOrCreateFolder(token: String): String {
        findFolder(token)?.let { return it }
        val metadata = JSONObject()
            .put("name", "Minimal")
            .put("mimeType", "application/vnd.google-apps.folder")
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $token")
            .post(metadata.toString().toRequestBody(JSON_MEDIA))
            .build()
        return executeForId(request)
    }

    private fun findFile(token: String, folderId: String, name: String): String? {
        val query = "name='$name' and '$folderId' in parents and trashed=false"
        return searchFirstId(token, query)
    }

    private fun searchFirstId(token: String, query: String): String? {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$encoded&fields=files(id,name)&pageSize=1")
            .header("Authorization", "Bearer $token")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw driveError(response.code)
            val files = JSONObject(response.body?.string() ?: "{}").optJSONArray("files")
            return if (files != null && files.length() > 0) files.getJSONObject(0).optString("id") else null
        }
    }

    private fun upsertFile(
        token: String,
        folderId: String,
        name: String,
        mimeType: String,
        content: String,
        prefsKey: String,
    ) {
        val existingId = prefs.getString(prefsKey, null) ?: findFile(token, folderId, name)
        val metadata = JSONObject().put("name", name).put("mimeType", mimeType)
        if (existingId == null) metadata.put("parents", org.json.JSONArray().put(folderId))
        val body = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadata.toString().toRequestBody(JSON_MEDIA))
            .addPart(content.toRequestBody(mimeType.toMediaType()))
            .build()
        val url = if (existingId == null) {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files/$existingId?uploadType=multipart&fields=id"
        }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .apply { if (existingId == null) post(body) else patch(body) }
            .build()
        val id = executeForId(request)
        prefs.edit().putString(prefsKey, id).apply()
    }

    private fun executeForId(request: Request): String {
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw driveError(response.code)
            return JSONObject(response.body?.string() ?: "{}").optString("id")
                .ifBlank { throw IOException("Google Drive returned an unexpected response.") }
        }
    }

    private fun driveError(code: Int): IOException = when (code) {
        401 -> IOException("Google sign-in expired. Please connect again.")
        403 -> IOException("Google Drive permission was denied. Please reconnect and allow access.")
        404 -> IOException("Backup file was not found in Google Drive.")
        429 -> IOException("Google Drive is busy. Please try again later.")
        else -> IOException("Google Drive request failed (HTTP $code). Check your connection and try again.")
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val BACKUP_JSON_NAME = "minimal-backup.json"
        const val BACKUP_CSV_NAME = "Expenses_All_Records.csv"
        private val JSON_MEDIA = "application/json; charset=UTF-8".toMediaType()
        private const val KEY_CONNECTED = "connected"
        private const val KEY_LAST_BACKUP = "last_backup_at"
        private const val KEY_JSON_ID = "json_file_id"
        private const val KEY_CSV_ID = "csv_file_id"

        /** Friendly message for auth/network failures shown in the UI. */
        fun friendlyError(error: Throwable): String = when {
            error is IntentSender.SendIntentException -> "Google sign-in could not be opened."
            error.message?.contains("canceled", ignoreCase = true) == true ||
                error.message?.contains("cancelled", ignoreCase = true) == true ->
                "Google sign-in was cancelled."
            error is IOException && error.message != null -> error.message!!
            else -> "Something went wrong with Google Drive. Check your connection and try again."
        }
    }
}
