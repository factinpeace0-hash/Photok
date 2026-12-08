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
import androidx.biometric.BiometricManager
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import dagger.hilt.android.AndroidEntryPoint
import dev.leonlatsch.photok.encryption.domain.VaultService
import dev.leonlatsch.photok.encryption.domain.models.VaultProtectionType
import dev.leonlatsch.photok.encryption.domain.SessionRepository
import dev.leonlatsch.photok.gallery.components.ImportProgressOverlay
import dev.leonlatsch.photok.gallery.ui.importing.ImportProgressUiState
import dev.leonlatsch.photok.gallery.ui.importing.ImportViewModel
import dev.leonlatsch.photok.gallery.ui.importing.SharedUrisStore
import dev.leonlatsch.photok.model.repositories.ImportSource
import dev.leonlatsch.photok.settings.data.Config
import dev.leonlatsch.photok.unlock.ui.UnlockNavigationEvent
import dev.leonlatsch.photok.unlock.ui.UnlockUiEvent
import dev.leonlatsch.photok.unlock.ui.UnlockViewModel
import kotlinx.coroutines.launch
import dev.leonlatsch.photok.ui.theme.AppTheme
import dev.leonlatsch.photok.uicomponnets.base.applyGlassBlurBehind
import javax.inject.Inject

@AndroidEntryPoint
class IncomingShareActivity : FragmentActivity() {

    @Inject lateinit var sessionRepository: SessionRepository
    @Inject lateinit var sharedUrisStore: SharedUrisStore
    @Inject lateinit var vaultService: VaultService
    @Inject lateinit var config: Config

    private val importViewModel: ImportViewModel by viewModels()
    private val unlockViewModel: UnlockViewModel by viewModels()
    private var sharedUris: List<Uri> = emptyList()
    private val waitingForUnlock = mutableStateOf(false)
    private val biometricAvailable = mutableStateOf(false)
    private var sessionWasLockedOnLaunch = false
    private var temporaryShareSession = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sharedUris = extractSharedUris(intent)
        sessionWasLockedOnLaunch = savedInstanceState?.getBoolean(STATE_TEMPORARY_SESSION) ?: (sessionRepository.get() == null)
        temporaryShareSession = savedInstanceState?.getBoolean(STATE_TEMPORARY_SESSION) ?: false
        if (sharedUris.isEmpty()) {
            finish()
            return
        }

        retainGrantedUriAccess(sharedUris)
        configureTranslucentWindow()

        if (sessionRepository.get() == null) {
            waitingForUnlock.value = true
            sharedUrisStore.safeAddUris(sharedUris)
            refreshBiometricAvailability()
        } else {
            importViewModel.startImport(
                uris = sharedUris,
                albumUUID = null,
                importSource = ImportSource.Share,
            )
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                cancelShareOrImport()
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                unlockViewModel.navigationEvents.collect { event ->
                    if (event == UnlockNavigationEvent.ShareUnlocked) beginQueuedImport()
                }
            }
        }

        setContent {
            val importProgress by importViewModel.importProgress.collectAsStateWithLifecycle()
            val unlockState by unlockViewModel.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(importProgress.isCompleted, importProgress.isAborted) {
                if (importProgress.isCompleted || importProgress.isAborted) {
                    resetTemporaryShareSession()
                }
            }
            val displayProgress = if (waitingForUnlock.value) {
                ImportProgressUiState(
                    currentUri = sharedUris.firstOrNull(),
                    totalCount = sharedUris.size,
                    isRunning = true,
                    isMinimized = importProgress.isMinimized,
                )
            } else {
                importProgress
            }

            AppTheme {
                ImportProgressOverlay(
                    state = displayProgress,
                    backdrop = null,
                    waitingForUnlock = waitingForUnlock.value,
                    password = unlockState.password,
                    biometricAvailable = biometricAvailable.value && unlockState.lockedUntil == null,
                    passwordError = unlockState.wrongPassword,
                    onPasswordChanged = { unlockViewModel.handleUiEvent(UnlockUiEvent.PasswordChanged(it)) },
                    onPasswordSubmit = { unlockViewModel.unlockForIncomingShare(unlockState.password) },
                    onBiometricUnlock = { unlockViewModel.unlockForIncomingShareWithBiometric(this) },
                    onMinimize = importViewModel::minimizeProgress,
                    onRestore = importViewModel::restoreProgress,
                    onCancel = ::cancelShareOrImport,
                    onDismiss = ::finishShareActivity,
                    modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!waitingForUnlock.value || sessionRepository.get() == null) return

        beginQueuedImport()
    }

    private fun beginQueuedImport() {
        if (!waitingForUnlock.value || sessionRepository.get() == null) return
        val queued = sharedUrisStore.observeSharedUris().value
        if (queued.isEmpty()) {
            finishShareActivity()
            return
        }

        if (!importViewModel.importProgress.value.isRunning) {
            temporaryShareSession = sessionWasLockedOnLaunch
            sharedUrisStore.removeUris(queued)
            importViewModel.startImport(
                uris = queued,
                albumUUID = null,
                importSource = ImportSource.Share,
            )
            waitingForUnlock.value = false
        }
    }

    private fun refreshBiometricAvailability() {
        lifecycleScope.launch {
            val deviceCanAuthenticate = BiometricManager.from(this@IncomingShareActivity)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
            val vaultBiometricConfigured = runCatching {
                config.biometricAuthenticationEnabled && vaultService.isSetup(VaultProtectionType.Biometric)
            }.getOrDefault(false)
            biometricAvailable.value = deviceCanAuthenticate && vaultBiometricConfigured
        }
    }

    private fun resetTemporaryShareSession() {
        val shareUnlockStillPending = sessionWasLockedOnLaunch &&
            waitingForUnlock.value &&
            sessionRepository.get() != null
        if (temporaryShareSession || shareUnlockStillPending) {
            sessionRepository.reset()
            temporaryShareSession = false
        }
    }

    private fun finishShareActivity() {
        resetTemporaryShareSession()
        unlockViewModel.cancelIncomingShareUnlock()
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_TEMPORARY_SESSION, temporaryShareSession || sessionWasLockedOnLaunch)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (isFinishing) resetTemporaryShareSession()
        super.onDestroy()
    }

    private fun cancelShareOrImport() {
        if (waitingForUnlock.value) {
            sharedUrisStore.removeUris(sharedUris)
            finishShareActivity()
        } else if (importViewModel.importProgress.value.isRunning) {
            importViewModel.cancel()
        } else {
            finishShareActivity()
        }
    }

    private fun configureTranslucentWindow() {
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.18f)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val blurRadiusPx = (26f * resources.displayMetrics.density).toInt()
        window.applyGlassBlurBehind(blurRadiusPx, 0.18f)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun retainGrantedUriAccess(uris: List<Uri>) {
        if (intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION == 0) return
        uris.forEach { uri ->
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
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
            for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let(result::add)
        }
        source.data?.let(result::add)
        return result.toList()
    }

    private companion object {
        const val STATE_TEMPORARY_SESSION = "temporary_share_session"
    }
}
