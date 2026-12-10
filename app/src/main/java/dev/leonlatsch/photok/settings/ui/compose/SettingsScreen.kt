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

package dev.leonlatsch.photok.settings.ui.compose

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.os.Build
import android.provider.Settings
import android.provider.MediaStore
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import dev.leonlatsch.photok.BuildConfig
import dev.leonlatsch.photok.databinding.BindingConverters
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.core.R as CoreR
import dev.leonlatsch.photok.backup.ui.ConfirmPasswordDialog
import dev.leonlatsch.photok.backup.drive.CloudBackupSheet
import dev.leonlatsch.photok.backup.drive.CloudBackupSheetMode
import dev.leonlatsch.photok.backup.drive.LocalBackupExportDialog
import dev.leonlatsch.photok.main.ui.navigation.AppRoute
import dev.leonlatsch.photok.main.ui.navigation.LocalMainMenuPadding
import dev.leonlatsch.photok.main.ui.navigation.ScrollToTopEffect
import dev.leonlatsch.photok.main.ui.navigation.FirstLaunchStaggeredItem
import dev.leonlatsch.photok.main.ui.navigation.photokTopBarGlass
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.other.extensions.show
import dev.leonlatsch.photok.other.extensions.startActivityAndIgnoreTimer
import dev.leonlatsch.photok.other.openUrl
import dev.leonlatsch.photok.other.sendEmail
import dev.leonlatsch.photok.other.setAppDesign
import dev.leonlatsch.photok.pro.intruderwarnings.rememberIntruderWarningCount
import dev.leonlatsch.photok.pro.navigation.ProRoute
import dev.leonlatsch.photok.pro.passwordattempts.BruteforceProtectionSheet
import dev.leonlatsch.photok.pro.paywall.PaywallSource
import dev.leonlatsch.photok.pro.paywall.ui.components.ProSettingsBanner
import dev.leonlatsch.photok.recovery.ui.RecoveryPhraseSheet
import dev.leonlatsch.photok.settings.data.Config
import dev.leonlatsch.photok.settings.domain.Preference
import dev.leonlatsch.photok.settings.domain.PreferenceSection
import dev.leonlatsch.photok.settings.domain.PrefsScreenConfig
import dev.leonlatsch.photok.settings.domain.models.SettingsEnum
import dev.leonlatsch.photok.settings.domain.models.SystemDesignEnum
import dev.leonlatsch.photok.settings.ui.SettingsActionKeys
import dev.leonlatsch.photok.settings.ui.MomentAboutDialog
import dev.leonlatsch.photok.settings.ui.changepassword.ChangePasswordSheet
import dev.leonlatsch.photok.settings.ui.hideapp.SecretLaunchCodeDialog
import dev.leonlatsch.photok.settings.ui.hideapp.ToggleAppVisibilityDialog
import dev.leonlatsch.photok.telemetry.ui.TelemetryExplanationSheet
import dev.leonlatsch.photok.ui.theme.AppTheme
import dev.leonlatsch.photok.ui.PhotokHaptic
import dev.leonlatsch.photok.ui.performPhotokHaptic
import dev.leonlatsch.photok.ui.components.GlassPopupActionButton
import dev.leonlatsch.photok.ui.components.GlassPopupDialog
import dev.leonlatsch.photok.ui.theme.Dimens
import dev.leonlatsch.photok.ui.uicomponents.ShimmerProBadge

val LocalPreferencesValues: ProvidableCompositionLocal<Map<String, *>> =
    compositionLocalOf { emptyMap<String, String>() }

fun createBackupFilename(): String =
    "moment_backup_${BindingConverters.millisToFormattedDateConverter(System.currentTimeMillis())}.zip"


@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun SettingsCallbacks(
    viewModel: SettingsViewModel,
    onOpenBackupOptions: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? AppCompatActivity
    val navigator = LocalNavigator.current

    val deleteMediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MediaStore.canManageMedia(context)) {
            viewModel.setDeleteImportedFilesEnabled(true)
        }
    }

    var showSecretLaunchCodeDialog by remember { mutableStateOf(false) }
    var showUsageDataSheet by rememberSaveable { mutableStateOf(false) }
    var showAboutDialog by rememberSaveable { mutableStateOf(false) }
    var showRecoveryPhraseSheet by rememberSaveable { mutableStateOf(false) }
    var showChangePasswordSheet by rememberSaveable { mutableStateOf(false) }
    var keepRecoveryPhraseSheetMounted by remember { mutableStateOf(false) }
    var keepChangePasswordSheetMounted by remember { mutableStateOf(false) }
    var showConfirmPasswordDialogForReset by rememberSaveable { mutableStateOf(false) }
    var showBruteforceProtectionSheet by rememberSaveable {mutableStateOf(false) }

    LaunchedEffect(showRecoveryPhraseSheet) {
        if (showRecoveryPhraseSheet) {
            keepRecoveryPhraseSheetMounted = true
        } else if (keepRecoveryPhraseSheetMounted) {
            delay(250L)
            keepRecoveryPhraseSheetMounted = false
        }
    }

    LaunchedEffect(showChangePasswordSheet) {
        if (showChangePasswordSheet) {
            keepChangePasswordSheetMounted = true
        } else if (keepChangePasswordSheetMounted) {
            delay(250L)
            keepChangePasswordSheetMounted = false
        }
    }

    LaunchedEffect(Unit) {
        activity ?: return@LaunchedEffect

        viewModel.registerPreferenceCallback(Config.ADVANCED_DELETE_IMPORTED_FILES) { value ->
            if (
                value == true &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !MediaStore.canManageMedia(context)
            ) {
                deleteMediaPermissionLauncher.launch(
                    Intent(
                        Settings.ACTION_REQUEST_MANAGE_MEDIA,
                        "package:${context.packageName}".toUri(),
                    )
                )
                false
            } else {
                true
            }
        }

        viewModel.registerPreferenceCallback(Config.SYSTEM_DESIGN) {
            it as SystemDesignEnum
            setAppDesign(it)
            true
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_CHANGE_PASSWORD) {
            showChangePasswordSheet = true
            false
        }

        viewModel.registerPreferenceCallback(Config.SECURITY_DIAL_LAUNCH_CODE) {
            showSecretLaunchCodeDialog = true
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_RECOVERY_PHRASE) {
            showRecoveryPhraseSheet = true
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_BRUTEFORCE_PROTECTION) {
            showBruteforceProtectionSheet = true
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_INTRUDER_WARNINGS) {
            navigator.navigate(ProRoute.IntruderWarnings)
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_LANGUAGE) {
            if (Build.VERSION.SDK_INT > Build.VERSION_CODES.TIRAMISU) {
                val intent = Intent(
                    Settings.ACTION_APP_LOCALE_SETTINGS,
                    "package:${context.packageName}".toUri()
                )
                context.startActivityAndIgnoreTimer(intent, activity)
            }
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_HIDE_APP) {
            ToggleAppVisibilityDialog().show(activity.supportFragmentManager)
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_RESET) {
            showConfirmPasswordDialogForReset = true
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_BACKUP) {
            onOpenBackupOptions()
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_FEEDBACK) {
            val email = context.getString(R.string.settings_other_feedback_mail_emailaddress)
            val subject =
                "${context.getString(R.string.settings_other_feedback_mail_subject)} (App ${BuildConfig.VERSION_NAME} / Android ${Build.VERSION.RELEASE})"
            val text = context.getString(R.string.settings_other_feedback_mail_body)

            context.sendEmail(
                email = email,
                subject = subject,
                text = text,
                chooserTitle = context.getString(R.string.settings_other_feedback_title)
            )
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_SOURCECODE) {
            context.openUrl(context.getString(R.string.settings_other_sourcecode_url))
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_CREDITS) {
            navigator.navigate(AppRoute.Credits)
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_TELEMETRY) {
            showUsageDataSheet = true
            false
        }

        viewModel.registerPreferenceCallback(SettingsActionKeys.KEY_ACTION_ABOUT) {
            showAboutDialog = true
            false
        }

    }

    SecretLaunchCodeDialog(
        show = showSecretLaunchCodeDialog,
        onDismissRequest = { showSecretLaunchCodeDialog = false },
    )

    TelemetryExplanationSheet(
        visible = showUsageDataSheet,
        onDismissRequest = { showUsageDataSheet = false },
    )

    MomentAboutDialog(
        visible = showAboutDialog,
        onDismissRequest = { showAboutDialog = false },
    )

    ConfirmPasswordDialog(
        visible = showConfirmPasswordDialogForReset,
        subtitle = stringResource(R.string.settings_advanced_reset_confirmation),
        nativeStyle = false,
        onSuccess = {
            viewModel.resetApp()

            showConfirmPasswordDialogForReset = false
        },
        onDismissRequest = {
            showConfirmPasswordDialogForReset = false
        }
    )

    if (keepRecoveryPhraseSheetMounted) {
        RecoveryPhraseSheet(
            visible = showRecoveryPhraseSheet,
            onDismissRequest = { showRecoveryPhraseSheet = false },
        )
    }

    if (keepChangePasswordSheetMounted) {
        ChangePasswordSheet(
            visible = showChangePasswordSheet,
            onDismissRequest = { showChangePasswordSheet = false },
        )
    }

    if (showBruteforceProtectionSheet) {
        BruteforceProtectionSheet(
            onDismissRequest = { showBruteforceProtectionSheet = false },
        )
    }
}

@Composable
fun SettingsScreen() {
    val viewModel = hiltViewModel<SettingsViewModel>()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val intruderWarningCount = rememberIntruderWarningCount()

    var showRestoreChoices by rememberSaveable { mutableStateOf(false) }
    var showCreateChoices by rememberSaveable { mutableStateOf(false) }
    var showLocalBackupExport by rememberSaveable { mutableStateOf(false) }
    var showCloudBackupDialog by rememberSaveable { mutableStateOf(false) }
    var keepLocalBackupExportMounted by remember { mutableStateOf(false) }
    var keepCloudBackupDialogMounted by remember { mutableStateOf(false) }
    var cloudBackupMode by rememberSaveable { mutableStateOf(CloudBackupSheetMode.Create) }

    LaunchedEffect(showCloudBackupDialog) {
        if (showCloudBackupDialog) {
            keepCloudBackupDialogMounted = true
        } else if (keepCloudBackupDialogMounted) {
            delay(190L)
            keepCloudBackupDialogMounted = false
        }
    }

    LaunchedEffect(showLocalBackupExport) {
        if (showLocalBackupExport) {
            keepLocalBackupExportMounted = true
        } else if (keepLocalBackupExportMounted) {
            delay(190L)
            keepLocalBackupExportMounted = false
        }
    }

    val localRestorePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            navigator.navigate(AppRoute.RestoreBackup(uri.toString()))
        }
    }

    CompositionLocalProvider(LocalPreferencesValues provides uiState.preferencesValues) {
        SettingsContent(
            uiState = uiState,
            intruderWarningCount = intruderWarningCount,
            handleUiEvent = viewModel::handleUiEvent,
            onOpenDevSettings = { navigator.navigate(AppRoute.DevSettings) },
            onRestoreBackupClicked = { showRestoreChoices = true },
            onCreateBackupClicked = { showCreateChoices = true },
            onOpenControlBiometricsClicked = { navigator.navigate(AppRoute.ControlBiometrics) },
            animateInitialItems = true,
        )
        SettingsCallbacks(
            viewModel = viewModel,
            onOpenBackupOptions = { showCreateChoices = true },
        )
    }

    SettingsBackupChoiceDialog(
        visible = showRestoreChoices,
        title = "Restore backup",
        description = "Choose where your encrypted Moment backup is stored.",
        firstLabel = "Restore locally",
        secondLabel = "Restore from Google",
        firstIcon = R.drawable.ic_folder,
        secondIcon = R.drawable.ic_database,
        firstAccent = Color(0xFF29A8FF),
        secondAccent = Color(0xFF9B70FF),
        onFirst = {
            showRestoreChoices = false
            localRestorePicker.launch(
                arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"),
            )
        },
        onSecond = {
            showRestoreChoices = false
            cloudBackupMode = CloudBackupSheetMode.Restore
            showCloudBackupDialog = true
        },
        onDismiss = { showRestoreChoices = false },
    )

    SettingsBackupChoiceDialog(
        visible = showCreateChoices,
        title = "Create backup",
        description = "Create a private encrypted copy of your Moment library.",
        firstLabel = "Create Google Online Backup",
        secondLabel = "Save encrypted backup in phone",
        firstIcon = R.drawable.ic_database,
        secondIcon = R.drawable.ic_folder,
        firstAccent = Color(0xFF16CFA3),
        secondAccent = Color(0xFFFF9B45),
        onFirst = {
            showCreateChoices = false
            cloudBackupMode = CloudBackupSheetMode.Create
            showCloudBackupDialog = true
        },
        onSecond = {
            showCreateChoices = false
            showLocalBackupExport = true
        },
        onDismiss = { showCreateChoices = false },
    )

    if (keepCloudBackupDialogMounted) {
        CloudBackupSheet(
            visible = showCloudBackupDialog,
            mode = cloudBackupMode,
            onDismissRequest = { showCloudBackupDialog = false },
        )
    }
    if (keepLocalBackupExportMounted) {
        LocalBackupExportDialog(
            visible = showLocalBackupExport,
            onDismissRequest = { showLocalBackupExport = false },
        )
    }
}

@Composable
private fun SettingsBackupChoiceDialog(
    visible: Boolean,
    title: String,
    description: String,
    firstLabel: String,
    secondLabel: String,
    firstIcon: Int,
    secondIcon: Int,
    firstAccent: Color,
    secondAccent: Color,
    onFirst: () -> Unit,
    onSecond: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassPopupDialog(visible = visible, onDismissRequest = onDismiss, nativeStyle = false) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingsBackupChoiceAction(firstLabel, firstIcon, firstAccent, onFirst)
            SettingsBackupChoiceAction(secondLabel, secondIcon, secondAccent, onSecond)
            GlassPopupActionButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun SettingsBackupChoiceAction(
    label: String,
    icon: Int,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = accent.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.34f)),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(modifier = Modifier.size(40.dp), shape = RoundedCornerShape(13.dp), color = accent) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painter = painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                }
            }
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Icon(painter = painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    intruderWarningCount: Int,
    handleUiEvent: (SettingsUiEvent) -> Unit,
    onOpenDevSettings: () -> Unit,
    onRestoreBackupClicked: () -> Unit = {},
    onCreateBackupClicked: () -> Unit = {},
    onOpenControlBiometricsClicked: () -> Unit = {},
    animateInitialItems: Boolean = false,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()

    ScrollToTopEffect(scrollBehavior.state) {
        listState.animateScrollToItem(0)
    }

    Scaffold(
        topBar = {
            FirstLaunchStaggeredItem(index = 0, enabled = animateInitialItems) {
                MediumTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                modifier = Modifier.photokTopBarGlass(),
                colors = TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
                windowInsets = WindowInsets.statusBars,
                actions = {
                    if (BuildConfig.DEBUG) {
                        IconButton(onClick = onOpenDevSettings) {
                            Icon(
                                painter = painterResource(R.drawable.ic_code),
                                contentDescription = "Dev Settings",
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { contentPadding ->
        SettingsPreferenceSections(
            sections = uiState.screenConfig.sections,
            proFeaturesActive = uiState.proFeaturesActive,
            intruderWarningCount = intruderWarningCount,
            handleUiEvent = handleUiEvent,
            scrollBehavior = scrollBehavior,
            listState = listState,
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding(),
                bottom = LocalMainMenuPadding.current.calculateBottomPadding(),
            ),
            onRestoreBackupClicked = onRestoreBackupClicked,
            onCreateBackupClicked = onCreateBackupClicked,
            onOpenControlBiometricsClicked = onOpenControlBiometricsClicked,
            animateInitialItems = animateInitialItems,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsPreferenceSections(
    sections: List<PreferenceSection>,
    proFeaturesActive: Boolean,
    intruderWarningCount: Int,
    handleUiEvent: (SettingsUiEvent) -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onRestoreBackupClicked: () -> Unit,
    onCreateBackupClicked: () -> Unit,
    onOpenControlBiometricsClicked: () -> Unit,
    animateInitialItems: Boolean,
) {
    val visiblePreferenceCounts = remember(sections) {
        sections.map { section ->
            section.preferences.count { it.key != SettingsActionKeys.KEY_ACTION_BACKUP }
        }
    }
    val sectionStartIndexes = remember(sections, proFeaturesActive, visiblePreferenceCounts) {
        var nextIndex = if (proFeaturesActive) 4 else 5
        visiblePreferenceCounts.map { count ->
            nextIndex.also { nextIndex += count + 1 }
        }
    }
    val footerAnimationIndex = sectionStartIndexes.lastOrNull()?.let { lastIndex ->
        lastIndex + visiblePreferenceCounts.last() + 1
    } ?: if (proFeaturesActive) 3 else 4

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = contentPadding,
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        item(key = "restore_backup_action") {
            FirstLaunchStaggeredItem(index = 1, enabled = animateInitialItems) {
                SettingsBackupActionCard(
                    title = "Restore backup",
                    summary = "Restore an encrypted ZIP or recover from Google Drive",
                    icon = R.drawable.ic_folder,
                    accent = Color(0xFF29A8FF),
                    onClick = onRestoreBackupClicked,
                    modifier = Modifier.padding(horizontal = Dimens.spacingMedium),
                )
            }
        }
        item(key = "create_backup_action") {
            FirstLaunchStaggeredItem(index = 2, enabled = animateInitialItems) {
                SettingsBackupActionCard(
                    title = "Create backup",
                    summary = "Save an encrypted copy locally or online",
                    icon = R.drawable.ic_database,
                    accent = Color(0xFF16CFA3),
                    onClick = onCreateBackupClicked,
                    modifier = Modifier.padding(horizontal = Dimens.spacingMedium),
                )
            }
        }
        item(key = "control_biometrics_action") {
            FirstLaunchStaggeredItem(index = 3, enabled = animateInitialItems) {
                SettingsBackupActionCard(
                    title = "Control Biometrics",
                    summary = "Choose when Moment requires fingerprint authentication",
                    icon = CoreR.drawable.ic_fingerprint,
                    accent = Color(0xFF9B70FF),
                    onClick = onOpenControlBiometricsClicked,
                    modifier = Modifier.padding(horizontal = Dimens.spacingMedium),
                )
            }
        }
        if (!proFeaturesActive) {
            item(key = "pro_settings_banner") {
                FirstLaunchStaggeredItem(index = 4, enabled = animateInitialItems) {
                    ProSettingsBanner(
                        modifier = Modifier.padding(horizontal = Dimens.spacingMedium),
                    )
                }
            }
        }

        itemsIndexed(
            items = sections,
            key = { _, section -> section.title },
        ) { sectionIndex, section ->
            val sectionAnimationIndex = sectionStartIndexes[sectionIndex]
            FirstLaunchStaggeredItem(
                index = sectionAnimationIndex,
                enabled = animateInitialItems,
            ) {
                PreferenceSectionView(section = section) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.48f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                        tonalElevation = 0.dp,
                    ) {
                        Column {
                            section.preferences.filterNot { it.key == SettingsActionKeys.KEY_ACTION_BACKUP }.forEachIndexed { index, preference ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 56.dp, end = 14.dp),
                                        thickness = 0.55.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.18f),
                                    )
                                }

                                FirstLaunchStaggeredItem(
                                    index = sectionAnimationIndex + index + 1,
                                    enabled = animateInitialItems,
                                ) {
                                    when (preference) {
                                        is Preference.Simple -> {
                                            PreferenceView(
                                                icon = painterResource(preference.icon),
                                                title = stringResource(preference.title),
                                                summary = stringResource(preference.summary),
                                                paywallSource = preference.paywallSource,
                                                showProBadge = preference.showProBadge,
                                                badgeCount = if (preference.key == SettingsActionKeys.KEY_ACTION_INTRUDER_WARNINGS) {
                                                    intruderWarningCount
                                                } else {
                                                    0
                                                },
                                                onClick = {
                                                    handleUiEvent(SettingsUiEvent.OnPreferenceClick(preference, null))
                                                },
                                                proFeaturesActive = proFeaturesActive,
                                            )
                                        }

                                        is Preference.Switch -> {
                                            PreferenceSwitchView(
                                                preference = preference,
                                                onSwitchChange = { value ->
                                                    handleUiEvent(SettingsUiEvent.OnPreferenceClick(preference, value))
                                                },
                                                proFeaturesActive = proFeaturesActive,
                                            )
                                        }

                                        is Preference.Enum<*> -> {
                                            PreferenceEnumView(
                                                preference = preference,
                                                onItemSelected = { value ->
                                                    handleUiEvent(SettingsUiEvent.OnPreferenceClick(preference, value))
                                                },
                                                proFeaturesActive = proFeaturesActive,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "settings_footer") {
            FirstLaunchStaggeredItem(
                index = footerAnimationIndex,
                enabled = animateInitialItems,
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.spacingMedium),
                ) {
                    Text(
                        text = "Haseeb Gondal",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsBackupActionCard(
    title: String,
    summary: String,
    icon: Int,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(modifier = Modifier.size(44.dp), shape = RoundedCornerShape(14.dp), color = accent) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painter = painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(23.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(painter = painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun PreferenceSectionView(
    section: PreferenceSection,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier,
    ) {
        Text(
            text = stringResource(section.title),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            ),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        if (section.summary != null) {
            Text(
                text = stringResource(section.summary!!),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier
                    .padding(
                        horizontal = 20.dp
                    )
            )
        }

        Spacer(modifier = Modifier.height(7.dp))

        Column(
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            content()
        }

    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T : SettingsEnum> PreferenceEnumView(
    preference: Preference.Enum<T>,
    onItemSelected: (T) -> Unit,
    proFeaturesActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val preferencesValues = LocalPreferencesValues.current

    var showDialog by remember { mutableStateOf(false) }

    val rawValue = preferencesValues[preference.key] as? String ?: preference.default.value
    val value = preference.possibleValues.find { it.value == rawValue } ?: preference.default

    PreferenceView(
        icon = painterResource(preference.icon),
        title = stringResource(preference.title),
        summary = if (!proFeaturesActive) { // has pro
            preference.explanation?.let { stringResource(it) } ?: stringResource(value.label)
        } else {
            stringResource(value.label)
        },
        paywallSource = preference.paywallSource,
        showProBadge = preference.showProBadge,
        onClick = { showDialog = true },
        proFeaturesActive = proFeaturesActive,
        modifier = modifier,
    )

    val hapticView = LocalView.current
    val selectValue: (T) -> Unit = { selected ->
        hapticView.performPhotokHaptic(PhotokHaptic.CONFIRM)
        showDialog = false
        onItemSelected(selected)
    }

    GlassPopupDialog(
        visible = showDialog,
        onDismissRequest = { showDialog = false },
        nativeStyle = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(preference.title),
                style = MaterialTheme.typography.titleLarge,
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (v in preference.possibleValues) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .clickable { selectValue(v) }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        RadioButton(
                            selected = value == v,
                            onClick = { selectValue(v) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = Color(0xFF29A8FF),
                                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )

                        Text(
                            text = stringResource(v.label),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                GlassPopupActionButton(
                    onClick = {
                        hapticView.performPhotokHaptic(PhotokHaptic.REJECT)
                        showDialog = false
                    },
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        }
    }
}

@Composable
fun PreferenceSwitchView(
    preference: Preference.Switch,
    onSwitchChange: (Boolean) -> Unit,
    proFeaturesActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val preferencesValues = LocalPreferencesValues.current
    val hapticView = LocalView.current

    val summary = stringResource(preference.summary)
    val value = preferencesValues[preference.key] as? Boolean ?: preference.default
    val updateSwitch: (Boolean) -> Unit = { newValue ->
        hapticView.performPhotokHaptic(
            if (newValue) PhotokHaptic.TOGGLE_ON else PhotokHaptic.TOGGLE_OFF,
        )
        onSwitchChange(newValue)
    }

    PreferenceView(
        icon = painterResource(preference.icon),
        title = stringResource(preference.title),
        summary = summary,
        paywallSource = preference.paywallSource,
        showProBadge = preference.showProBadge,
        proFeaturesActive = proFeaturesActive,
        trailing = {
            Switch(
                checked = value,
                onCheckedChange = updateSwitch,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Color(0xFF16CFA3),
                    checkedBorderColor = Color(0xFF16CFA3),
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
            )
        },
        onClick = {
            updateSwitch(!value)
        },
        modifier = modifier
    )
}

@Composable
fun PreferenceView(
    icon: Painter,
    title: String,
    summary: String,
    paywallSource: PaywallSource?,
    showProBadge: Boolean,
    proFeaturesActive: Boolean,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val navigator = LocalNavigator.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .clickable(enabled = onClick != null) {
                if (paywallSource != null && !proFeaturesActive) {
                    navigator.navigate(ProRoute.Paywall(paywallSource))
                } else {
                    onClick?.invoke()
                }
            }
            .fillMaxWidth()
            .padding(
                horizontal = Dimens.spacingMedium,
                vertical = 9.dp,
            )
    ) {
        val iconAccents = listOf(
            Color(0xFF3D86FF), Color(0xFF16CFA3), Color(0xFF9D6BFF),
            Color(0xFFFF963D), Color(0xFFFF568A), Color(0xFF2BB8FF),
            Color(0xFFC1D934), Color(0xFFFFC247),
        )
        val iconAccent = iconAccents[(title.hashCode() and Int.MAX_VALUE) % iconAccents.size]
        Surface(
            modifier = Modifier.size(32.dp),
            shape = RoundedCornerShape(9.dp),
            color = iconAccent,
        ) {
            Box(
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.padding(7.dp),
                    tint = Color.White,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                ),
            )

            Text(
                text = summary,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.outline,
            )
        }

        if (badgeCount > 0) {
            Badge(modifier = modifier) {
                Text(
                    text = badgeCount.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }

        } else if (showProBadge && !proFeaturesActive) {
            ShimmerProBadge()

        } else if (trailing != null) {
            trailing()
        } else if (onClick != null) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Preview(heightDp = 1000)
@Composable
private fun Preview() {
    val context = LocalContext.current
    CompositionLocalProvider(LocalConfig provides Config(context)) {
        AppTheme {
            SettingsContent(
                uiState = SettingsUiState(
                    screenConfig = PrefsScreenConfig,
                ),
                intruderWarningCount = 0,
                handleUiEvent = {},
                onOpenDevSettings = {},
            )
        }
    }
}

@Preview(heightDp = 1000, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PreviewDark() {
    val context = LocalContext.current
    CompositionLocalProvider(LocalConfig provides Config(context)) {
        AppTheme {
            SettingsContent(
                uiState = SettingsUiState(
                    screenConfig = PrefsScreenConfig,
                ),
                intruderWarningCount = 0,
                handleUiEvent = {},
                onOpenDevSettings = {},
            )
        }
    }
}
