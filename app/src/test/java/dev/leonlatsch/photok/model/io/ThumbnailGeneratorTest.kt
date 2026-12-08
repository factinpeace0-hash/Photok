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

package dev.leonlatsch.photok.model.io

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import coil.ImageLoader
import coil.decode.DataSource
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import dev.leonlatsch.photok.encryption.domain.crypto.CbcCryptoEngine
import dev.leonlatsch.photok.encryption.domain.crypto.KeyGen
import dev.leonlatsch.photok.encryption.domain.models.VaultSession
import dev.leonlatsch.photok.io.VaultCacheStorage
import dev.leonlatsch.photok.transcoding.data.EncryptedImageLoadCoordinator
import dev.leonlatsch.photok.model.database.entity.PhotoType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ThumbnailGeneratorTest {

    private val app: Application = RuntimeEnvironment.getApplication()

    private val vaultCacheStorage = VaultCacheStorage(
        sessionRepository = mockk { every { get() } returns VaultSession(KeyGen().generateVaultMasterKey()) },
        cryptoEngine = CbcCryptoEngine(),
        app = app,
    )

    private val encryptedImageLoader = mockk<ImageLoader> {
        coEvery { execute(any()) } coAnswers {
            delay(100)
            SuccessResult(
                drawable = BitmapDrawable(app.resources, Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)),
                request = firstArg<ImageRequest>(),
                dataSource = DataSource.MEMORY,
            )
        }
    }

    private val generator = ThumbnailGenerator(
        context = app,
        encryptedImageLoader = { encryptedImageLoader },
        imageLoader = mockk(),
        vaultCacheStorage = vaultCacheStorage,
        loadCoordinator = EncryptedImageLoadCoordinator(app),
    )

    @After
    fun tearDown() {
        // Thumbnails now live under noBackupFilesDir, not cacheDir. Remove both locations
        // through the storage abstraction so each Robolectric test starts with an empty cache.
        vaultCacheStorage.deleteDir(ThumbnailFiles.DIR)
    }

    @Test
    fun `imported and regenerated thumbnails preserve the original aspect ratio`() = runTest {
        val requestedScales = mutableListOf<Scale>()
        val loader = mockk<ImageLoader> {
            coEvery { execute(any()) } coAnswers {
                val request = firstArg<ImageRequest>()
                requestedScales += request.scale
                SuccessResult(
                    drawable = BitmapDrawable(
                        app.resources,
                        Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888),
                    ),
                    request = request,
                    dataSource = DataSource.MEMORY,
                )
            }
        }
        val aspectRatioGenerator = ThumbnailGenerator(
            context = app,
            encryptedImageLoader = { loader },
            imageLoader = loader,
            vaultCacheStorage = vaultCacheStorage,
            loadCoordinator = EncryptedImageLoadCoordinator(app),
        )

        aspectRatioGenerator.createFromImport(
            uuid = "fit-import",
            data = byteArrayOf(1),
            isVideo = false,
        ).getOrThrow()
        val regenerated = aspectRatioGenerator.createFromVault(
            uuid = "fit-vault",
            type = PhotoType.JPEG,
        ).getOrThrow()
        (regenerated as? CreatedThumbnail.New)?.bitmap?.recycle()

        assertEquals(listOf(Scale.FIT, Scale.FIT), requestedScales)
    }

    @Test
    fun `concurrent requests for the same photo create its thumbnail once`() = runTest {
        val results = List(3) {
            async { generator.createFromVault("uuid", PhotoType.JPEG).getOrThrow() }
        }.awaitAll()

        coVerify(exactly = 1) { encryptedImageLoader.execute(any()) }
        assertEquals(1, results.count { it is CreatedThumbnail.New })
        assertEquals(2, results.count { it == CreatedThumbnail.Existing })
        assertTrue(vaultCacheStorage.encryptedFileExists(ThumbnailFiles.path("uuid")))
    }

    @Test
    fun `an existing thumbnail is not created again`() = runTest {
        vaultCacheStorage.openEncryptedOutput(ThumbnailFiles.path("uuid"))!!.use { it.write(byteArrayOf(1)) }

        val result = generator.createFromVault("uuid", PhotoType.JPEG).getOrThrow()

        assertEquals(CreatedThumbnail.Existing, result)
        coVerify(exactly = 0) { encryptedImageLoader.execute(any()) }
    }

    @Test
    fun `bitmap is recycled when encrypted thumbnail cache write fails`() = runTest {
        val bitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        val loader = mockk<ImageLoader> {
            coEvery { execute(any()) } coAnswers {
                SuccessResult(
                    drawable = BitmapDrawable(app.resources, bitmap),
                    request = firstArg<ImageRequest>(),
                    dataSource = DataSource.MEMORY,
                )
            }
        }
        val storageWithoutSession = VaultCacheStorage(
            sessionRepository = mockk { every { get() } returns null },
            cryptoEngine = CbcCryptoEngine(),
            app = app,
        )
        val generatorWithoutSession = ThumbnailGenerator(
            context = app,
            encryptedImageLoader = { loader },
            imageLoader = mockk(),
            vaultCacheStorage = storageWithoutSession,
            loadCoordinator = EncryptedImageLoadCoordinator(app),
        )

        val result = generatorWithoutSession.createFromVault("write-failure", PhotoType.JPEG)

        assertTrue(result.isFailure)
        assertTrue(bitmap.isRecycled)
    }

    @Test
    fun `import bitmap is recycled when encrypted cache write fails`() = runTest {
        val bitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        val loader = mockk<ImageLoader> {
            coEvery { execute(any()) } coAnswers {
                SuccessResult(
                    drawable = BitmapDrawable(app.resources, bitmap),
                    request = firstArg<ImageRequest>(),
                    dataSource = DataSource.MEMORY,
                )
            }
        }
        val storageWithoutSession = VaultCacheStorage(
            sessionRepository = mockk { every { get() } returns null },
            cryptoEngine = CbcCryptoEngine(),
            app = app,
        )
        val generatorWithoutSession = ThumbnailGenerator(
            context = app,
            encryptedImageLoader = { mockk() },
            imageLoader = loader,
            vaultCacheStorage = storageWithoutSession,
            loadCoordinator = EncryptedImageLoadCoordinator(app),
        )

        val result = generatorWithoutSession.createFromImport(
            uuid = "import-write-failure",
            data = byteArrayOf(1),
            isVideo = false,
        )

        assertTrue(result.isFailure)
        assertTrue(bitmap.isRecycled)
    }

    @Test
    fun `a failed thumbnail is not tried again until failures are forgotten`() = runTest {
        coEvery { encryptedImageLoader.execute(any()) } coAnswers {
            ErrorResult(drawable = null, request = firstArg(), throwable = IllegalStateException())
        }

        generator.createFromVault("uuid", PhotoType.JPEG)
        val second = generator.createFromVault("uuid", PhotoType.JPEG)

        assertTrue(second.isFailure)
        coVerify(exactly = 1) { encryptedImageLoader.execute(any()) }

        generator.forgetFailures()
        generator.createFromVault("uuid", PhotoType.JPEG)

        coVerify(exactly = 2) { encryptedImageLoader.execute(any()) }
    }
}
