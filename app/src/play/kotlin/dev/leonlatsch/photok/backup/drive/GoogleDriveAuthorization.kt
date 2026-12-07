/*
 *   Copyright 2020–2026 Leon Latsch
 *
 *   Licensed under the Apache License, Version 2.0 (the "License");
 *   you may not use this file except in compliance with the License.
 *   You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *   Unless required by applicable law or agreed to in writing, software
 *   distributed under the License is distributed on an "AS IS" BASIS,
 *   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *   See the License for the specific language governing permissions and
 *   limitations under the License.
 */

package dev.leonlatsch.photok.backup.drive

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Requests Drive access only after the user explicitly starts a backup.
 *
 * The returned result may contain a PendingIntent when Google needs the user to choose
 * an account or grant Drive access. The UI must launch that resolution and pass its result
 * back to [resultFromIntent].
 */
class GoogleDriveAuthorization @Inject constructor() {

    /**
     * Obtains a fresh token without UI for a previously-authorized account.
     * If Google requires account selection or renewed consent, background work must stop
     * and let the user resume from the app; no token is persisted.
     */
    suspend fun authorizeInBackground(context: Context): String {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(DRIVE_FILE_SCOPE),
                    Scope(EMAIL_SCOPE),
                ),
            )
            .build()
        val result = suspendCancellableCoroutine<AuthorizationResult> { continuation ->
            Identity.getAuthorizationClient(context).authorize(request)
                .addOnSuccessListener { value ->
                    if (continuation.isActive) continuation.resume(value)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }
        if (result.hasResolution()) throw AuthorizationNeedsUserActionException()
        return result.accessToken?.takeIf { it.isNotBlank() }
            ?: throw IOException("Google authorization expired. Open Photok to reconnect Google Drive.")
    }

    fun authorize(activity: Activity): Task<AuthorizationResult> {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(DRIVE_FILE_SCOPE),
                    Scope(EMAIL_SCOPE),
                ),
            )
            .build()
        return Identity.getAuthorizationClient(activity).authorize(request)
    }

    @Throws(ApiException::class)
    fun resultFromIntent(context: Context, intent: Intent?): AuthorizationResult {
        requireNotNull(intent) { "Google authorization was canceled." }
        return Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(intent)
    }

    suspend fun getAccountEmail(accessToken: String): String = withContext(Dispatchers.IO) {
        val connection = URL(USER_INFO_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("Could not identify the selected Google account.")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            JSONObject(body).optString("email").takeIf { it.isNotBlank() }
                ?: throw IOException("Google did not return an account email.")
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val EMAIL_SCOPE = "https://www.googleapis.com/auth/userinfo.email"
        private const val USER_INFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo"
    }
}


class AuthorizationNeedsUserActionException : IOException(
    "Google Drive needs your attention. Open Photok and resume the backup."
)
