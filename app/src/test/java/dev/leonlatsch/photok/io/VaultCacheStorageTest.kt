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

package dev.leonlatsch.photok.io

import android.app.Application
import dev.leonlatsch.photok.encryption.domain.SessionRepository
import dev.leonlatsch.photok.encryption.domain.crypto.CbcCryptoEngine
import dev.leonlatsch.photok.encryption.domain.crypto.KeyGen
import dev.leonlatsch.photok.encryption.domain.models.VaultSession
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class VaultCacheStorageTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val session = VaultSession(KeyGen().generateVaultMasterKey())
    private val sessionRepository = mockk<SessionRepository> { every { get() } returns session }
    private val cryptoEngine = CbcCryptoEngine()
    private val storage = VaultCacheStorage(sessionRepository, cryptoEngine, app)

    @After
    fun tearDown() {
        File(app.cacheDir, "dir").deleteRecursively()
        File(app.noBackupFilesDir, "photok-thumbnail-cache").deleteRecursively()
    }

    @Test
    fun `cache files are encrypted and read back from persistent storage`() {
        val content = "content".toByteArray()
        storage.openEncryptedOutput("dir/a")!!.use { it.write(content) }
        val stored = File(app.noBackupFilesDir, "photok-thumbnail-cache/dir/a")
        assertTrue(stored.isFile)
        assertFalse(stored.readBytes().contentEquals(content))
        assertArrayEquals(content, storage.openEncryptedInput("dir/a")!!.use { it.readBytes() })
    }

    @Test
    fun `legacy cache files migrate without decrypting or changing their bytes`() {
        val content = "legacy".toByteArray()
        val legacyFile = File(app.cacheDir, "dir/legacy")
        legacyFile.parentFile?.mkdirs()
        cryptoEngine.createEncryptStream(legacyFile.outputStream(), session)!!.use { it.write(content) }
        assertArrayEquals(content, storage.openEncryptedInput("dir/legacy")!!.use { it.readBytes() })
        assertFalse(legacyFile.exists())
        val migratedFile = File(app.noBackupFilesDir, "photok-thumbnail-cache/dir/legacy")
        assertTrue(migratedFile.isFile)
        assertFalse(File(migratedFile.parentFile, "${migratedFile.name}.migrating").exists())
    }

    @Test
    fun `cache files are not stored in the vault files`() {
        storage.openEncryptedOutput("dir/a")!!.use { it.write(byteArrayOf(1)) }
        assertTrue(storage.encryptedFileExists("dir/a"))
        assertFalse(app.getFileStreamPath("a").exists())
    }

    @Test
    fun `renamed cache file replaces the temporary one`() {
        storage.openEncryptedOutput("dir/a.tmp")!!.use { it.write(byteArrayOf(1)) }
        assertTrue(storage.renameEncryptedFile("dir/a.tmp", "dir/a"))
        assertEquals(listOf("a"), storage.listFiles("dir").map { it.name })
    }

    @Test
    fun `cache trimming evicts the least recently used thumbnail first`() {
        storage.openEncryptedOutput("thumbnails/v1/old.jpg")!!.use { it.write(ByteArray(32)) }
        storage.openEncryptedOutput("thumbnails/v1/new.jpg")!!.use { it.write(ByteArray(32)) }
        val root = File(app.noBackupFilesDir, "photok-thumbnail-cache/thumbnails/v1")
        val old = File(root, "old.jpg")
        val newer = File(root, "new.jpg")
        old.setLastModified(System.currentTimeMillis() - 60_000L)
        newer.setLastModified(System.currentTimeMillis())
        storage.trimCache(maxBytes = old.length() + newer.length() - 1L)
        assertFalse(old.exists())
        assertTrue(newer.exists())
    }

    @Test
    fun `deleting a cache dir deletes persistent and legacy files`() {
        storage.openEncryptedOutput("dir/sub/a")!!.use { it.write(byteArrayOf(1)) }
        assertTrue(storage.deleteDir("dir"))
        assertFalse(storage.encryptedFileExists("dir/sub/a"))
        assertEquals(emptyList<File>(), storage.listFiles("dir"))
    }
}
