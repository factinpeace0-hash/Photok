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

package dev.leonlatsch.photok.main.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import coil.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import dev.leonlatsch.photok.BuildConfig
import dev.leonlatsch.photok.gallery.albums.data.EmptyAlbumCleanupWorker
import dev.leonlatsch.photok.gallery.ui.navigation.GetStartTab
import dev.leonlatsch.photok.main.ui.navigation.AppNavHost
import dev.leonlatsch.photok.other.CrashReporter
import dev.leonlatsch.photok.other.CrashReporter.CrashReport
import dev.leonlatsch.photok.other.extensions.getBaseApplication
import dev.leonlatsch.photok.other.extensions.launchLifecycleAwareJob
import dev.leonlatsch.photok.settings.data.Config
import dev.leonlatsch.photok.settings.domain.ScreenshotOverride
import dev.leonlatsch.photok.settings.ui.compose.LocalConfig
import dev.leonlatsch.photok.transcoding.compose.LocalEncryptedImageLoader
import dev.leonlatsch.photok.transcoding.di.EncryptedImageLoader
import dev.leonlatsch.photok.ui.systembars.ProvideSystemBarsController
import dev.leonlatsch.photok.ui.theme.AppTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Date
import javax.inject.Inject

/**
 * The main Activity.
 * Hosts the Compose navigation.
 *
 * @since 1.0.0
 * @author Leon Latsch
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val appNavViewModel: AppNavViewModel by viewModels()

    @Inject
    lateinit var config: Config

    @Inject
    lateinit var getStartTab: GetStartTab

    @Inject
    lateinit var screenshotOverride: ScreenshotOverride

    @EncryptedImageLoader
    @Inject
    lateinit var encryptedImageLoader: ImageLoader

    var onOrientationChanged: (Int) -> Unit = {} // Init empty

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().apply {
            setKeepOnScreenCondition { appNavViewModel.startRoute.value == null }
        }
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        val hasSession = getBaseApplication()?.sessionRepository?.get() != null
        super.onCreate(savedInstanceState.takeIf { hasSession })
        EmptyAlbumCleanupWorker.schedule(applicationContext)

        launchLifecycleAwareJob {
            combine(
                config.valuesFlow.map { config.securityAllowScreenshots },
                screenshotOverride.allowed,
            ) { allowedInSettings, allowedByOverride ->
                allowedInSettings || allowedByOverride || BuildConfig.DEBUG
            }
                .distinctUntilChanged()
                .collect { allowScreenshots ->
                    if (allowScreenshots) {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
        }

        setContent {
            AppTheme {
                ProvideSystemBarsController(window) {
                    CompositionLocalProvider(
                        LocalConfig provides config,
                        LocalEncryptedImageLoader provides encryptedImageLoader,
                    ) {
                        AppNavHost(
                            startTab = getStartTab::invoke,
                            viewModel = appNavViewModel,
                        )
                    }
                }
            }
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        dispatchIntent()
        showPendingCrashReports()
    }

    private fun showPendingCrashReports() {
        val savedReports = CrashReporter.reports(this)
        if (savedReports.isEmpty()) return
        showCrashReport(savedReports, 0)
    }

    private fun showCrashReport(reports: List<CrashReport>, selectedIndex: Int) {
        val report = reports.getOrNull(selectedIndex) ?: return

        val reportText = TextView(this).apply {
            text = report.content
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(12.dp(), 8.dp(), 12.dp(), 8.dp())
        }

        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(
                reportText,
                ScrollView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val height = minOf(
                (resources.displayMetrics.heightPixels * 0.48f).toInt(),
                520.dp(),
            )
            addView(
                scrollView,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    height,
                ),
            )

            if (reports.size > 1) {
                addView(
                    Button(this@MainActivity).apply {
                        text = "View crash history (" + reports.size + ")"
                        setOnClickListener { showCrashHistory(reports) }
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }

            addView(
                Button(this@MainActivity).apply {
                    text = "Delete this report"
                    setOnClickListener { confirmDeleteCrashReport(report.id) }
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Moment diagnostics: " + report.title)
            .setView(content)
            .setPositiveButton("Copy full report") { _, _ ->
                getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                    ClipData.newPlainText("Moment crash report", report.content),
                )
                Toast.makeText(this, "Crash report copied", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Share report") { _, _ ->
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, report.content)
                }
                startActivity(Intent.createChooser(send, "Share Moment diagnostics"))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showCrashHistory(reports: List<CrashReport>) {
        val labels = reports.mapIndexed { index, report ->
            (index + 1).toString() + ". " + report.title + "  •  " + Date(report.timestamp)
        }.toTypedArray()

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Saved crash reports")
            .setItems(labels) { _, selectedIndex ->
                showCrashReport(reports, selectedIndex)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun confirmDeleteCrashReport(reportId: String) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Delete crash report?")
            .setMessage("This permanently removes the selected diagnostics file from this device.")
            .setPositiveButton("Delete") { _, _ ->
                CrashReporter.delete(this, reportId)
                val remainingReports = CrashReporter.reports(this)
                if (remainingReports.isNotEmpty()) {
                    showCrashReport(remainingReports, 0)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    private fun dispatchIntent() {
        when (intent.action) {
            Intent.ACTION_SEND -> intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { uri ->
                viewModel.addUriToSharedUriStore(uri)
            }

            Intent.ACTION_SEND_MULTIPLE ->
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.forEach { uri ->
                    viewModel.addUriToSharedUriStore(uri)
                }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        onOrientationChanged(newConfig.orientation)
    }

    companion object {
        private const val SPLASH_FADE_OUT_DURATION = 200L
    }
}
