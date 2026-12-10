/*
 * Copyright 2020–2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

package dev.leonlatsch.photok.main.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.leonlatsch.photok.encryption.domain.SessionRepository
import dev.leonlatsch.photok.encryption.domain.VaultService
import dev.leonlatsch.photok.encryption.domain.models.VaultProtectionType
import dev.leonlatsch.photok.gallery.ui.importing.ImportViewModel
import dev.leonlatsch.photok.gallery.ui.importing.SharedUrisStore
import dev.leonlatsch.photok.model.repositories.ImportSource
import dev.leonlatsch.photok.unlock.ui.UnlockNavigationEvent
import dev.leonlatsch.photok.unlock.ui.UnlockViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Transparent share target. It intentionally has no app UI: only Android's native
 * BiometricPrompt is shown. After authentication, the import continues while this task
 * stays in the background so the sharing app remains in the foreground.
 */
@AndroidEntryPoint
class IncomingShareActivity : FragmentActivity() {

    @Inject lateinit var sessionRepository: SessionRepository
    @Inject lateinit var sharedUrisStore: SharedUrisStore
    @Inject lateinit var vaultService: VaultService

    private val importViewModel: ImportViewModel by viewModels()
    private val unlockViewModel: UnlockViewModel by viewModels()

    private var sharedUris: List<Uri> = emptyList()
    private var sessionWasLockedOnLaunch = false
    private var temporaryShareSession = false
    private var authenticationStarted = false
    private var importStarted = false
    private var completionShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sharedUris = extractSharedUris(intent)
        sharedUrisStore.reset()
        sessionWasLockedOnLaunch = savedInstanceState
            ?.getBoolean(STATE_TEMPORARY_SESSION)
            ?: (sessionRepository.get() == null)
        temporaryShareSession = savedInstanceState?.getBoolean(STATE_TEMPORARY_SESSION) ?: false

        if (sharedUris.isEmpty()) {
            finish()
            return
        }

        configureTransparentWindow()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = cancelShareOrImport()
        })

        // Keep these observers alive while the transparent Activity is stopped behind
        // the source app. Import completion and biometric outcomes must still be reported.
        lifecycleScope.launch {
            unlockViewModel.navigationEvents.collect(::handleUnlockEvent)
        }
        lifecycleScope.launch {
            importViewModel.importProgress.collect { progress ->
                if (
                    importStarted &&
                    !completionShown &&
                    (progress.isCompleted || progress.isAborted)
                ) {
                    completionShown = true
                    showImportSummary(progress.importedCount, progress.failuresCount)
                }
            }
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        if (!authenticationStarted && sharedUris.isNotEmpty()) {
            authenticationStarted = true
            lifecycleScope.launch {
                startShareAuthentication()
            }
        }
    }

    private suspend fun startShareAuthentication() {
        val deviceCanAuthenticate = BiometricManager.from(this)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

        val vaultHasBiometricProtection = runCatching {
            vaultService.isSetup(VaultProtectionType.Biometric) ||
                vaultService.canMigrate(VaultProtectionType.Biometric)
        }.getOrDefault(false)

        if (!deviceCanAuthenticate || !vaultHasBiometricProtection) {
            showShareMessage(MESSAGE_BIOMETRIC_UNAVAILABLE)
            finishShareActivity()
            return
        }

        unlockViewModel.unlockForIncomingShareWithBiometric(this)
    }

    private fun handleUnlockEvent(event: UnlockNavigationEvent) {
        when (event) {
            UnlockNavigationEvent.ShareUnlocked -> beginQueuedImport()
            UnlockNavigationEvent.ShareAuthenticationFailed -> showShareMessage(MESSAGE_FAILED)
            UnlockNavigationEvent.ShareBiometricUnavailable -> {
                showShareMessage(MESSAGE_BIOMETRIC_UNAVAILABLE)
                finishShareActivity()
            }
            UnlockNavigationEvent.ShareBiometricCancelled -> {
                finishShareActivity()
            }
            else -> Unit
        }
    }

    private fun beginQueuedImport() {
        if (isFinishing || importStarted || sessionRepository.get() == null) return

        if (sharedUris.isEmpty()) {
            finishShareActivity()
            return
        }

        temporaryShareSession = sessionWasLockedOnLaunch
        importStarted = true
        importViewModel.startImport(
            uris = sharedUris,
            albumUUID = null,
            importSource = ImportSource.Share,
        )

        // Keep this Activity alive so its ViewModel-owned import is not cancelled, but
        // immediately return the foreground to the app that shared the media.
        // Finishing here would clear the Activity ViewModel and interrupt the import.
        moveTaskToBack(true)
    }

    private fun showImportSummary(importedCount: Int, failedCount: Int) {
        showShareMessage("$importedCount completed - $failedCount failed")
        resetTemporaryShareSession()
        finishAndRemoveTask()
    }

    private fun showShareMessage(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
    }

    private fun resetTemporaryShareSession() {
        // The Activity may finish after auth succeeds but before the import-start callback
        // is delivered. Reset based on the original lock state, not only importStarted.
        if (sessionWasLockedOnLaunch && sessionRepository.get() != null) {
            sessionRepository.reset()
        }
        temporaryShareSession = false
    }

    private fun finishShareActivity() {
        resetTemporaryShareSession()
        unlockViewModel.cancelIncomingShareUnlock()
        finishAndRemoveTask()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(
            STATE_TEMPORARY_SESSION,
            temporaryShareSession || sessionWasLockedOnLaunch,
        )
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (isFinishing) resetTemporaryShareSession()
        super.onDestroy()
    }

    private fun cancelShareOrImport() {
        if (importStarted && importViewModel.importProgress.value.isRunning) {
            importViewModel.cancel()
        } else {
            finishShareActivity()
        }
    }

    private fun configureTransparentWindow() {
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun extractSharedUris(source: Intent): List<Uri> {
        val result = LinkedHashSet<Uri>()
        @Suppress("DEPRECATION")
        when (source.action) {
            Intent.ACTION_SEND ->
                source.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let(result::add)
            Intent.ACTION_SEND_MULTIPLE ->
                source.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let(result::addAll)
        }
        source.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index).uri?.let(result::add)
            }
        }
        source.data?.let(result::add)
        return result.toList()
    }

    private companion object {
        const val STATE_TEMPORARY_SESSION = "temporary_share_session"
        const val MESSAGE_FAILED = "failed"
        const val MESSAGE_BIOMETRIC_UNAVAILABLE = "Biometric unavailable"
    }
}
