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

package dev.leonlatsch.photok.backup.domain

import android.net.Uri
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import dev.leonlatsch.photok.backup.data.BackupMetaData
import dev.leonlatsch.photok.backup.data.PhotoBackup
import dev.leonlatsch.photok.encryption.domain.crypto.CbcCryptoEngine
import dev.leonlatsch.photok.encryption.domain.models.Algorithm
import dev.leonlatsch.photok.encryption.domain.models.Kdf
import dev.leonlatsch.photok.encryption.domain.models.VaultProtectionParams
import dev.leonlatsch.photok.encryption.domain.models.VaultSession
import dev.leonlatsch.photok.io.IO
import dev.leonlatsch.photok.model.database.entity.PhotoType
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
class ReadCloudBackupManifestUseCaseTest {
    private val gson: Gson = GsonBuilder().create()
    private val crypto = CbcCryptoEngine()
    private val uri = Uri.parse("content://test/cloud-backup.zip")
    private val session = VaultSession(SecretKeySpec(ByteArray(32) { it.toByte() }, "AES"))
    private val params = VaultProtectionParams(
        salt = null,
        iv = "header-iv",
        kdf = Kdf.PBKDF2WithHmacSHA256,
        kdfIterations = 100_000,
        algorithm = Algorithm.AesCbcPkcs7Padding,
        keySize = 256,
    )

    @Test
    fun `decrypts the private V6 manifest after V7 unlock`() = runTest {
        val manifest = manifest()
        val result = read(manifest, header(manifest))

        assertTrue(result.isSuccess)
        val restored = result.getOrThrow()
        assertEquals("private-photo-name.jpg", restored.photos.single().fileName)
        assertEquals("photo-uuid", restored.photos.single().uuid)
        assertEquals("Private album", restored.albums.single().name)
    }

    @Test
    fun `rejects a V7 header whose counts do not match the encrypted manifest`() = runTest {
        val manifest = manifest()
        val wrongHeader = header(manifest).copy(photoCount = 2)

        val result = read(manifest, wrongHeader)

        assertTrue(result.isFailure)
    }

    @Test
    fun `rejects a cloud manifest with a modified authentication code`() = runTest {
        val manifest = manifest()

        val result = read(manifest, header(manifest), tamperMac = true)

        assertTrue(result.isFailure)
        assertFalse(result.isSuccess)
    }

    @Test
    fun `rejects a cloud manifest encrypted for a different vault key`() = runTest {
        val manifest = manifest()
        val otherSession = VaultSession(SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES"))

        val result = read(manifest, header(manifest), readSession = otherSession)

        assertTrue(result.isFailure)
    }

    @Test
    fun `rejects modified encrypted manifest bytes`() = runTest {
        val manifest = manifest()

        val result = read(manifest, header(manifest), tamperManifest = true)

        assertTrue(result.isFailure)
    }

    private fun manifest() = BackupMetaData.V6(
        photos = listOf(
            PhotoBackup(
                fileName = "private-photo-name.jpg",
                importedAt = 1_700_000_000_000,
                lastModified = null,
                type = PhotoType.JPEG,
                size = 1234L,
                uuid = "photo-uuid",
            ),
        ),
        albums = listOf(
            dev.leonlatsch.photok.backup.data.AlbumBackup(
                uuid = "album-uuid",
                name = "Private album",
                modifiedAt = null,
            ),
        ),
        albumPhotoRefs = emptyList(),
        backupVersion = BackupMetaData.CURRENT_BACKUP_VERSION,
        wrappedVMK = "wrapped-vmk",
        params = params,
    )

    private fun header(manifest: BackupMetaData.V6) = BackupMetaData.V7(
        backupVersion = BackupMetaData.CLOUD_BACKUP_VERSION,
        wrappedVMK = manifest.wrappedVMK,
        params = manifest.params,
        photoCount = 1,
        videoCount = 0,
        albumCount = 1,
        requiredBytes = 1234L,
    )

    private suspend fun read(
        manifest: BackupMetaData.V6,
        header: BackupMetaData.V7,
        tamperMac: Boolean = false,
        tamperManifest: Boolean = false,
        readSession: VaultSession = session,
    ): Result<BackupMetaData.V6> {
        val encryptedBytes = ByteArrayOutputStream().also { output ->
            val encrypted = requireNotNull(crypto.createEncryptStream(output, session))
            encrypted.use { it.write(gson.toJson(manifest).toByteArray(Charsets.UTF_8)) }
        }.toByteArray()

        val headerBytes = gson.toJson(header).toByteArray(Charsets.UTF_8)
        val manifestMac = CloudBackupManifestIntegrity.create(session.vmk, headerBytes).apply {
            update(encryptedBytes)
        }.doFinal()
        if (tamperMac) manifestMac[0] = (manifestMac[0].toInt() xor 0x01).toByte()
        if (tamperManifest) encryptedBytes[encryptedBytes.lastIndex] =
            (encryptedBytes.last().toInt() xor 0x01).toByte()

        val archive = ByteArrayOutputStream()
        ZipOutputStream(archive).use { zip ->
            zip.putNextEntry(ZipEntry(BackupMetaData.FILE_NAME))
            zip.write(headerBytes)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(ReadCloudBackupManifestUseCase.MANIFEST_FILE_NAME))
            zip.write(encryptedBytes)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(ReadCloudBackupManifestUseCase.MANIFEST_MAC_FILE_NAME))
            zip.write(manifestMac)
            zip.closeEntry()
        }

        val io = mockk<IO>()
        val zip = mockk<IO.Zip>()
        every { io.zip } returns zip
        every { zip.openZipInput(uri) } answers {
            ZipInputStream(ByteArrayInputStream(archive.toByteArray()))
        }

        return ReadCloudBackupManifestUseCase(io, crypto, gson)(uri, header, readSession)
    }
}
