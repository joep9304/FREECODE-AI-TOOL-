package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AndroidBuildFormat
import com.example.data.AndroidProjectGenerator
import com.example.data.ApkBuildPhase
import com.example.data.AppProject
import com.example.data.ExportPackageMode
import com.example.data.ProjectScaffold
import com.example.data.ZipExportEngine
import com.example.ui.FreecodeUiState
import com.example.ui.components.ApkBuildProgressCard
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.theme.Amber300
import com.example.ui.theme.Amber400
import com.example.ui.theme.Amber950
import com.example.ui.theme.Electric300
import com.example.ui.theme.Electric400
import com.example.ui.theme.Emerald300
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald950
import com.example.ui.theme.IndigoBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.Navy800
import com.example.ui.theme.Obsidian
import com.example.ui.theme.Rose300
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate50
import com.example.ui.theme.VioletGlow400
import com.example.ui.theme.VioletGlow600

@Composable
fun ExportsScreen(
    uiState: FreecodeUiState,
    activeProject: AppProject?,
    onExportZip: (Context, Uri, AppProject, ExportPackageMode) -> Unit,
    onBuildAndroidBinary: (Context, Uri, AppProject, AndroidBuildFormat) -> Unit,
    onPreviewApp: () -> Unit,
    onBuildAgain: () -> Unit,
    onOpenAiSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pendingMode by remember { mutableStateOf<ExportPackageMode?>(null) }
    var pendingBinaryFormat by remember { mutableStateOf<AndroidBuildFormat?>(null) }
    var showMissingRunnerNotice by remember { mutableStateOf(false) }

    val createZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val project = activeProject
        val mode = pendingMode
        if (uri != null && project != null && mode != null) {
            onExportZip(context, uri, project, mode)
        }
        pendingMode = null
    }

    val createApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(AndroidBuildFormat.APK.mimeType)
    ) { uri ->
        val project = activeProject
        if (uri != null && project != null && pendingBinaryFormat == AndroidBuildFormat.APK) {
            onBuildAndroidBinary(context, uri, project, AndroidBuildFormat.APK)
        }
        pendingBinaryFormat = null
    }

    val createAabLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(AndroidBuildFormat.AAB.mimeType)
    ) { uri ->
        val project = activeProject
        if (uri != null && project != null && pendingBinaryFormat == AndroidBuildFormat.AAB) {
            onBuildAndroidBinary(context, uri, project, AndroidBuildFormat.AAB)
        }
        pendingBinaryFormat = null
    }

    val triggerExport: (ExportPackageMode) -> Unit = { mode ->
        val project = activeProject
        if (project != null) {
            pendingMode = mode
            createZipLauncher.launch(ZipExportEngine.suggestedFileName(project, mode))
        }
    }

    val hasProject = activeProject != null && activeProject.indexHtml.isNotBlank()
    val androidRunnerReady = uiState.backendHealth.connected && uiState.backendHealth.androidSdkAvailable
    val dockerAabReady = androidRunnerReady && uiState.aiConfig.isDockerBuildConfigured()

    val triggerAndroidBuild: (AndroidBuildFormat) -> Unit = { format ->
        val project = activeProject
        if (project != null) {
            if (!androidRunnerReady) {
                // Never fake an APK: show transparent missing-toolchain explanation
                showMissingRunnerNotice = true
            } else {
                showMissingRunnerNotice = false
                pendingBinaryFormat = format
                val slug = ProjectScaffold.slugify(project.name)
                val fileName = "$slug-${if (format == AndroidBuildFormat.AAB) "release" else "debug"}.${format.extension}"
                if (format == AndroidBuildFormat.APK) {
                    createApkLauncher.launch(fileName)
                } else {
                    createAabLauncher.launch(fileName)
                }
            }
        }
    }

    val androidProjectPreview = remember(activeProject?.id, activeProject?.name) {
        activeProject?.let { AndroidProjectGenerator.generate(it) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Primary Post-Build Action Hub (exact requested UX)
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = VioletGlow400.copy(alpha = 0.42f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Build & Download Center",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Slate50
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (activeProject != null) {
                                    "${activeProject.name} • ${androidProjectPreview?.applicationId.orEmpty()}"
                                } else {
                                    "Build or open a project first to compile an APK or export source code."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (activeProject != null) Electric300 else Slate400
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusBadge(
                            text = if (androidRunnerReady) {
                                uiState.backendHealth.activeProviderLabel ?: "Cloud SDK Ready"
                            } else {
                                "Cloud Runner Needed"
                            },
                            bgColor = if (androidRunnerReady) Emerald950 else Amber950,
                            fgColor = if (androidRunnerReady) Emerald300 else Amber300,
                            borderColor = if (androidRunnerReady) Emerald400.copy(alpha = 0.45f) else Amber400.copy(alpha = 0.45f)
                        )
                        if (hasProject) {
                            StatusBadge(
                                text = "Gradle Project Ready",
                                bgColor = Emerald950,
                                fgColor = Emerald300,
                                borderColor = Emerald400.copy(alpha = 0.4f)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Prominent DOWNLOAD ANDROID APK CTA
                    GradientPrimaryButton(
                        text = if (uiState.apkBuildState.phase == ApkBuildPhase.BUILDING) {
                            "Compiling Debug APK..."
                        } else {
                            "DOWNLOAD ANDROID APK"
                        },
                        icon = Icons.Rounded.Android,
                        loading = uiState.apkBuildState.phase == ApkBuildPhase.BUILDING,
                        enabled = hasProject && !uiState.isExporting,
                        onClick = { triggerAndroidBuild(AndroidBuildFormat.APK) },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "export_apk_button"
                    )

                    Spacer(Modifier.height(10.dp))

                    // DOWNLOAD SOURCE CODE ZIP — additional option alongside APK
                    OutlinedButton(
                        onClick = { triggerExport(ExportPackageMode.ANDROID_STUDIO) },
                        enabled = hasProject && !uiState.isExporting,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Electric400.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("export_android_studio_zip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderZip,
                            contentDescription = null,
                            tint = Electric400,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "DOWNLOAD SOURCE CODE ZIP",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Electric300
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    // Secondary primary actions: PREVIEW APPLICATION + BUILD AGAIN
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPreviewApp,
                            enabled = hasProject,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, IndigoBorder),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                                .testTag("export_preview_app_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Electric400,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "PREVIEW APPLICATION",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Slate50,
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = onBuildAgain,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, IndigoBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_build_again_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                tint = VioletGlow400,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "BUILD AGAIN",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Slate50,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Live 5-stage APK Build Progress Card (Preparing -> Dependencies -> Compiling -> Signing -> Completed)
                ApkBuildProgressCard(
                    buildState = uiState.apkBuildState,
                    onRetry = { triggerAndroidBuild(uiState.apkBuildState.buildFormat) },
                    onConfigureRunner = onOpenAiSettings
                )

                // Honest missing toolchain explanation when user taps DOWNLOAD APK without a connected Gradle SDK runner
                if (showMissingRunnerNotice && !androidRunnerReady) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("missing_apk_runner_notice"),
                        shape = RoundedCornerShape(16.dp),
                        color = Amber950.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, Amber400.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Connect a Cloud Linux Build Runner to Compile Real APKs",
                                style = MaterialTheme.typography.titleSmall,
                                color = Amber300
                            )
                            Text(
                                text = "Android phones cannot run Gradle, JDK 17, and the Android SDK compiler directly inside an app sandbox. Freecode AI never renames ZIP files to fake an APK.\n\nChoose a real cloud build option in Settings:\n1. GitHub Actions Cloud CI (Free, no server needed): Enter your GitHub username, repo name, and token. Compiles a verified signed debug .APK on ubuntu-latest and cleans up temporary branches automatically.\n2. Docker Gradle Build Service: Deploy the included /apk-build-service container (JDK 17 + Android SDK 35 + Gradle 8.10.2) and paste its HTTPS URL.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate300
                            )
                            if (uiState.backendHealth.statusMessage.isNotBlank()) {
                                Text(
                                    text = "Current runner status: ${uiState.backendHealth.statusMessage}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Amber300
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenAiSettings,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Amber400.copy(alpha = 0.6f)),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = null,
                                    tint = Amber300,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Configure Cloud Build Runner", color = Amber300)
                            }
                        }
                    }
                }

                // 1. Real Android Debug APK & Play Store AAB Service Details
                ExportCard(
                    icon = Icons.Rounded.Android,
                    title = "Cloud Android Gradle Compiler",
                    description = "Compiles the generated Android Studio project (AndroidManifest.xml, build.gradle.kts, resources, MainActivity.kt, assets) into a verified signed binary via GitHub Actions CI or Docker.",
                    badgeText = if (androidRunnerReady) uiState.backendHealth.statusMessage else "Build Runner Not Connected",
                    badgePositive = androidRunnerReady
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { triggerAndroidBuild(AndroidBuildFormat.APK) },
                            enabled = androidRunnerReady && hasProject && !uiState.isExporting,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VioletGlow600,
                                contentColor = Slate50,
                                disabledContainerColor = Navy800,
                                disabledContentColor = Slate400
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("compile_debug_apk_button")
                        ) {
                            Text("Debug .APK")
                        }
                        Button(
                            onClick = { triggerAndroidBuild(AndroidBuildFormat.AAB) },
                            enabled = dockerAabReady && hasProject && !uiState.isExporting,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VioletGlow600,
                                contentColor = Slate50,
                                disabledContainerColor = Navy800,
                                disabledContentColor = Slate400
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_aab_button")
                        ) {
                            Text("Release .AAB")
                        }
                    }
                    if (androidRunnerReady && !dockerAabReady) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Note: GitHub Actions Cloud CI builds verified Debug .APK files. Release .AAB requires Docker Build Service.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate400
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenAiSettings,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, IndigoBorder),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = Electric400,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (androidRunnerReady) "Manage Cloud Build Runner" else "Connect Cloud Build Runner",
                            color = Electric400
                        )
                    }
                }

                // 2. Android Studio + Website + Full Source ZIP exports
                ExportCard(
                    icon = Icons.Rounded.FolderZip,
                    title = "Source Code Archives (.ZIP)",
                    description = "Android Studio-compatible Gradle project, ready-to-host website files, and full multi-platform source with GitHub Actions CI workflows.",
                    badgeText = "Ready On-Device",
                    badgePositive = true
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { triggerExport(ExportPackageMode.FULL) },
                            enabled = hasProject && !uiState.isExporting,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, IndigoBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("export_full_source_zip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = Electric400,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Save Full Source + Gradle + CI (.ZIP)", color = Slate50)
                        }
                        OutlinedButton(
                            onClick = { triggerExport(ExportPackageMode.WEBSITE) },
                            enabled = hasProject && !uiState.isExporting,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, IndigoBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("export_website_zip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = null,
                                tint = Electric400,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Save Website Package (.ZIP)", color = Slate50)
                        }
                    }
                }

                // 3. iPhone / iOS Pathway
                ExportCard(
                    icon = Icons.Rounded.PhoneIphone,
                    title = "iPhone (iOS) Source & CI Pathway",
                    description = "Exports Capacitor Xcode scaffold + free macOS GitHub Actions workflow. Direct .IPA compilation requires macOS and Xcode.",
                    badgeText = "Source Ready / macOS CI",
                    badgePositive = true
                ) {
                    OutlinedButton(
                        onClick = { triggerExport(ExportPackageMode.IOS) },
                        enabled = hasProject && !uiState.isExporting,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, IndigoBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("export_ios_zip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = Electric400,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Save iOS Project (.ZIP)", color = Slate50)
                    }
                }

                // Real Build & Compilation Log
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = Electric400,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Build & Export Log",
                                style = MaterialTheme.typography.titleSmall,
                                color = Slate50
                            )
                        }
                        Text(
                            text = uiState.buildStatusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                uiState.buildStatusLabel.contains("completed", ignoreCase = true) ||
                                    uiState.buildStatusLabel.contains("Complete", ignoreCase = true) -> Emerald300
                                uiState.buildStatusLabel.contains("Fail", ignoreCase = true) ||
                                    uiState.buildStatusLabel.contains("Required", ignoreCase = true) ||
                                    uiState.buildStatusLabel.contains("Unavailable", ignoreCase = true) -> Rose300
                                else -> Electric300
                            }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Obsidian, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = uiState.buildLog,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate300
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportCard(
    icon: ImageVector,
    title: String,
    description: String,
    badgeText: String,
    badgePositive: Boolean,
    actions: @Composable () -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Electric400,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Slate50
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate300
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        StatusBadge(
            text = badgeText,
            bgColor = if (badgePositive) Emerald950 else Amber950,
            fgColor = if (badgePositive) Emerald300 else Amber300,
            borderColor = if (badgePositive) Emerald400.copy(alpha = 0.4f) else Amber400.copy(alpha = 0.4f)
        )
        Spacer(Modifier.height(14.dp))
        actions()
    }
}

@Composable
private fun StatusBadge(
    text: String,
    bgColor: Color,
    fgColor: Color,
    borderColor: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fgColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
