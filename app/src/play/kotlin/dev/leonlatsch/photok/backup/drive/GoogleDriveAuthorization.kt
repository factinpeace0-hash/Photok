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

/**
 * Requests Drive access only after the user explicitly starts a backup.
 *
 * The returned result may contain a PendingIntent when Google needs the user to choose
 * an account or grant Drive access. The UI must launch that resolution and pass its result
 * back to [resultFromIntent].
 */
class GoogleDriveAuthorization {

    fun authorize(activity: Activity): Task<AuthorizationResult> {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()
        return Identity.getAuthorizationClient(activity).authorize(request)
    }

    @Throws(ApiException::class)
    fun resultFromIntent(context: Context, intent: Intent?): AuthorizationResult {
        requireNotNull(intent) { "Google authorization was canceled." }
        return Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(intent)
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
