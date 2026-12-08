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

package dev.leonlatsch.photok.gallery.ui.importing

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SharedUrisStore(context: Context) {

    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    private val sharedUris = MutableStateFlow(readStoredUris())

    fun safeAddUri(uri: Uri) = safeAddUris(listOf(uri))

    fun safeAddUris(uris: Collection<Uri>) {
        if (uris.isEmpty()) return
        sharedUris.update { current ->
            (current + uris).distinct().also(::persist)
        }
    }

    fun removeUris(uris: Collection<Uri>) {
        if (uris.isEmpty()) return
        val toRemove = uris.toSet()
        sharedUris.update { current ->
            current.filterNot { it in toRemove }.also(::persist)
        }
    }

    fun observeSharedUris() = sharedUris.asStateFlow()

    fun reset() {
        sharedUris.value = emptyList()
        preferences.edit().remove(KEY_URIS).apply()
    }

    private fun readStoredUris(): List<Uri> = runCatching {
        val json = preferences.getString(KEY_URIS, null) ?: return@runCatching emptyList()
        val array = JSONArray(json)
        buildList {
            for (index in 0 until array.length()) {
                array.optString(index).takeIf(String::isNotBlank)?.let { value ->
                    add(Uri.parse(value))
                }
            }
        }.distinct()
    }.getOrDefault(emptyList())

    private fun persist(uris: List<Uri>) {
        val json = JSONArray().apply {
            uris.forEach { put(it.toString()) }
        }.toString()
        preferences.edit().putString(KEY_URIS, json).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "moment_pending_shared_uris"
        const val KEY_URIS = "pending_uris"
    }
}
