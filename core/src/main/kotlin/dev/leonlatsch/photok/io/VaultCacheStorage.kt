/*
 *   Copyright 2020-2026 Leon Latsch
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

package dev.leonlatsch.photok.io

import android.app.Application
import android.os.StatFs
import dev.leonlatsch.photok.encryption.domain.SessionRepository
import dev.leonlatsch.photok.encryption.domain.crypto.CryptoEngine
import timber.log.Timber
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistent encrypted storage for regenerable vault thumbnails.
 * The former cacheDir location is migrated lazily by copying ciphertext as-is.
 * Plaintext media is never written to this cache.
 */
@Singleton
class VaultCacheStorage @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val cryptoEngine: CryptoEngine,
    private val app: Application,
) : EncryptedStorage {

    companion object {
        private const val CACHE_ROOT = "photok-thumbnail-cache"
        private const val MAX_CACHE_BYTES = 384L * 1024L * 1024L
        private const val MIN_CACHE_BYTES = 8L * 1024L * 1024L
        private const val EVICTION_TARGET_PERCENT = 80L
    }

    override fun openEncryptedInput(fileName: String): CipherInputStream? = try {
        val file = persistentFile(fileName)
        if (!file.isFile && !migrateLegacyCiphertext(fileName, file)) return null
        val session = requireNotNull(sessionRepository.get())
        file.setLastModified(System.currentTimeMillis())
        val raw = FileInputStream(file)
        cryptoEngine.createDecryptStream(raw, session) ?: run {
            raw.close()
            null
        }
    } catch (e: Exception) {
        Timber.e(e, "Could not open encrypted thumbnail $fileName")
        null
    }

    override fun openEncryptedOutput(fileName: String): CipherOutputStream? = try {
        val session = requireNotNull(sessionRepository.get())
        val file = persistentFile(fileName)
        file.parentFile?.mkdirs()
        cryptoEngine.createEncryptStream(FileOutputStream(file), session)
    } catch (e: Exception) {
        Timber.e(e, "Could not write encrypted thumbnail $fileName")
        null
    }

    override fun deleteEncryptedFile(fileName: String): Boolean {
        val persistent = persistentFile(fileName)
        val legacy = legacyFile(fileName)
        val existed = persistent.exists() || legacy.exists()
        val persistentDeleted = !persistent.exists() || persistent.delete()
        val legacyDeleted = !legacy.exists() || legacy.delete()
        return existed && persistentDeleted && legacyDeleted
    }

    override fun encryptedFileExists(fileName: String): Boolean =
        persistentFile(fileName).isFile || legacyFile(fileName).isFile

    override fun renameEncryptedFile(currentFileName: String, newFileName: String): Boolean {
        val source = persistentFile(currentFileName)
        if (!source.isFile && !migrateLegacyCiphertext(currentFileName, source)) return false
        val target = persistentFile(newFileName)
        target.parentFile?.mkdirs()
        if (target.exists() && !target.delete()) return false
        val renamed = source.renameTo(target)
        if (renamed) trimCache()
        return renamed
    }

    fun listFiles(dir: String): List<File> {
        val persistent = persistentFile(dir).listFiles()?.toList().orEmpty()
        val legacy = legacyFile(dir).listFiles()?.toList().orEmpty()
        return (persistent + legacy).distinctBy { it.name }
    }

    fun deleteDir(dir: String): Boolean {
        val persistent = persistentFile(dir).let { !it.exists() || it.deleteRecursively() }
        val legacy = legacyFile(dir).let { !it.exists() || it.deleteRecursively() }
        return persistent && legacy
    }

    /** Evicts oldest encrypted JPEG thumbnails until the cache is below 80% of its byte budget. */
    @Synchronized
    fun trimCache(maxBytes: Long = cacheLimitBytes()) {
        val root = persistentFile("thumbnails")
        if (!root.exists()) return
        val files = root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".jpg") && !it.name.endsWith(".tmp") }
            .toList()
        var total = files.sumOf(File::length)
        if (total <= maxBytes) return
        val target = maxBytes * EVICTION_TARGET_PERCENT / 100L
        for (file in files.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })) {
            if (total <= target) break
            val length = file.length()
            if (file.delete()) total -= length
        }
    }

    private fun cacheLimitBytes(): Long {
        val root = persistentFile("thumbnails").apply { mkdirs() }
        val available = runCatching { StatFs(root.absolutePath).availableBytes }
            .getOrDefault(MAX_CACHE_BYTES)
        return minOf(MAX_CACHE_BYTES, maxOf(MIN_CACHE_BYTES, available / 10L))
    }

    /**
     * Migrate ciphertext through a sibling temporary file and publish it with a same-filesystem
     * rename. Readers must never observe a partially copied encrypted thumbnail.
     */
    @Synchronized
    private fun migrateLegacyCiphertext(fileName: String, target: File): Boolean {
        val legacy = legacyFile(fileName)
        if (!legacy.isFile) return false
        if (target.isFile) return true

        val temporary = File(target.parentFile, "${target.name}.migrating")
        return try {
            target.parentFile?.mkdirs()
            temporary.delete()
            FileInputStream(legacy).use { input ->
                FileOutputStream(temporary).use { output -> input.copyTo(output, 64 * 1024) }
            }
            if (temporary.length() != legacy.length()) {
                temporary.delete()
                return false
            }

            if (target.exists() || !temporary.renameTo(target)) {
                temporary.delete()
                return target.isFile
            }

            // The persistent copy is now complete and visible; legacy cleanup is best-effort.
            legacy.delete()
            true
        } catch (error: Exception) {
            temporary.delete()
            Timber.w(error, "Could not migrate legacy encrypted thumbnail $fileName")
            false
        }
    }

    private fun persistentFile(fileName: String): File =
        File(File(app.noBackupFilesDir, CACHE_ROOT), fileName)

    private fun legacyFile(fileName: String): File = File(app.cacheDir, fileName)
}
