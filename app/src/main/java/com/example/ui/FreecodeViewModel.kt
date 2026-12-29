package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiEngineConfig
import com.example.data.AiEngineMode
import com.example.data.AiEnginePreferences
import com.example.data.AiGeneratorRepository
import com.example.data.AndroidBuildFormat
import com.example.data.ApkBuildPhase
import com.example.data.ApkBuildStage
import com.example.data.ApkBuildState
import com.example.data.AppProject
import com.example.data.BackendHealthStatus
import com.example.data.ChatEntry
import com.example.data.CloudBuildProvider
import com.example.data.ExportPackageMode
import com.example.data.GenerationProgress
import com.example.data.PreviewViewport
import com.example.data.ProjectRepository
import com.example.data.ProjectScaffold
import com.example.data.TargetPlatform
import com.example.data.UiState
import com.example.data.ZipExportEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    DASHBOARD("Build"),
    BUILDER("Preview"),
    PROJECTS("Projects"),
    EXPORTS("Export")
}

enum class BuilderPaneTab(val label: String) {
    PREVIEW("Live Preview"),
    CHAT("AI Chat"),
    CODE("Source Code")
}

data class FreecodeUiState(
    val selectedTab: AppTab = AppTab.DASHBOARD,
    val promptText: String = "",
    val selectedPlatform: TargetPlatform = TargetPlatform.ANDROID,
    val isGenerating: Boolean = false,
    val generationStatus: String = "",
    val generationProgress: GenerationProgress? = null,
    val generationError: String? = null,
    val activeProjectId: String? = null,
    val activeViewport: PreviewViewport = PreviewViewport.ANDROID,
    val builderPaneTab: BuilderPaneTab = BuilderPaneTab.PREVIEW,
    val selectedFileName: String = "index.html",
    val chatInput: String = "",
    val isChatSending: Boolean = false,
    val chatError: String? = null,
    val searchQuery: String = "",
    val platformFilter: TargetPlatform? = null,
    val aiConfig: AiEngineConfig = AiEngineConfig(),
    val showAiSettings: Boolean = false,
    val backendHealth: BackendHealthStatus = BackendHealthStatus(),
    val isTestingConnection: Boolean = false,
    val buildStatusLabel: String = "Idle",
    val buildLog: String = "Ready to compile real APKs (via Android SDK runner) or export Android Studio Gradle & ZIP archives.",
    val apkBuildState: ApkBuildState = ApkBuildState(),
    val isExporting: Boolean = false,
    val transientMessage: String? = null
)

class FreecodeViewModel(
    private val projectRepository: ProjectRepository,
    private val aiRepository: AiGeneratorRepository,
    private val aiPreferences: AiEnginePreferences,
    private val currentUserId: String
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        FreecodeUiState(aiConfig = aiPreferences.load())
    )
    val uiState: StateFlow<FreecodeUiState> = _uiState.asStateFlow()

    val projectsState: StateFlow<UiState<List<AppProject>>> =
        projectRepository.observeProjects(currentUserId)
            .map<List<AppProject>, UiState<List<AppProject>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing projects", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load projects."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    init {
        val initialConfig = _uiState.value.aiConfig
        if (initialConfig.isGithubBuildConfigured() || initialConfig.isDockerBuildConfigured()) {
            refreshCloudBuildHealth(initialConfig, closeSheet = false)
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun updatePrompt(text: String) {
        _uiState.update { it.copy(promptText = text, generationError = null) }
    }

    fun selectPlatform(platform: TargetPlatform) {
        _uiState.update { it.copy(selectedPlatform = platform) }
    }

    fun dismissGenerationError() {
        _uiState.update { it.copy(generationError = null) }
    }

    fun clearTransientMessage() {
        _uiState.update { it.copy(transientMessage = null) }
    }

    fun openProject(project: AppProject, targetTab: AppTab = AppTab.BUILDER) {
        val viewport = when (project.platformEnum()) {
            TargetPlatform.WEBSITE -> PreviewViewport.DESKTOP
            TargetPlatform.IOS -> PreviewViewport.IPHONE
            TargetPlatform.ANDROID -> PreviewViewport.ANDROID
        }
        _uiState.update {
            it.copy(
                activeProjectId = project.id,
                activeViewport = viewport,
                selectedFileName = "index.html",
                chatError = null,
                apkBuildState = ApkBuildState(),
                selectedTab = targetTab
            )
        }
    }

    fun selectViewport(viewport: PreviewViewport) {
        _uiState.update { it.copy(activeViewport = viewport) }
    }

    fun selectBuilderPane(pane: BuilderPaneTab) {
        _uiState.update { it.copy(builderPaneTab = pane) }
    }

    fun selectSourceFile(fileName: String) {
        _uiState.update { it.copy(selectedFileName = fileName) }
    }

    fun updateChatInput(text: String) {
        _uiState.update { it.copy(chatInput = text, chatError = null) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectPlatformFilter(filter: TargetPlatform?) {
        _uiState.update { it.copy(platformFilter = filter) }
    }

    fun setAiSettingsVisible(visible: Boolean) {
        _uiState.update { it.copy(showAiSettings = visible) }
    }

    fun saveAiConfig(newConfig: AiEngineConfig) {
        aiPreferences.save(newConfig)
        _uiState.update {
            it.copy(
                aiConfig = newConfig,
                generationError = null,
                transientMessage = "AI engine set to ${newConfig.shortBadge()}"
            )
        }
        val shouldCheckCloud = newConfig.isGithubBuildConfigured() ||
            newConfig.isDockerBuildConfigured() ||
            newConfig.mode == AiEngineMode.BACKEND
        if (shouldCheckCloud) {
            refreshCloudBuildHealth(newConfig, closeSheet = true)
        } else {
            _uiState.update {
                it.copy(
                    backendHealth = BackendHealthStatus(
                        connected = false,
                        androidSdkAvailable = false,
                        statusMessage = "Connect GitHub Actions Cloud CI or Docker Gradle Build Service for APK builds"
                    ),
                    showAiSettings = false
                )
            }
        }
    }

    private fun resolveActiveCloudProvider(config: AiEngineConfig): CloudBuildProvider? {
        return when (config.buildProvider) {
            CloudBuildProvider.GITHUB_ACTIONS -> when {
                config.isGithubBuildConfigured() -> CloudBuildProvider.GITHUB_ACTIONS
                config.isDockerBuildConfigured() -> CloudBuildProvider.DOCKER_SERVICE
                else -> null
            }
            CloudBuildProvider.DOCKER_SERVICE -> when {
                config.isDockerBuildConfigured() -> CloudBuildProvider.DOCKER_SERVICE
                config.isGithubBuildConfigured() -> CloudBuildProvider.GITHUB_ACTIONS
                else -> null
            }
        }
    }

    private fun refreshCloudBuildHealth(config: AiEngineConfig, closeSheet: Boolean) {
        val provider = resolveActiveCloudProvider(config)
        if (provider == null) {
            _uiState.update {
                it.copy(
                    backendHealth = BackendHealthStatus(
                        connected = false,
                        androidSdkAvailable = false,
                        statusMessage = "Enter GitHub CI credentials or Docker build service URL"
                    ),
                    isTestingConnection = false,
                    showAiSettings = if (closeSheet) false else it.showAiSettings
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isTestingConnection = true) }
            val health = when (provider) {
                CloudBuildProvider.GITHUB_ACTIONS -> aiRepository.checkGithubBuildHealth(
                    owner = config.githubOwner,
                    repo = config.githubRepo,
                    token = config.githubToken
                )
                CloudBuildProvider.DOCKER_SERVICE -> aiRepository.checkBackendHealth(
                    baseUrl = config.backendBaseUrl
                ).copy(activeProviderLabel = CloudBuildProvider.DOCKER_SERVICE.label)
            }
            _uiState.update {
                it.copy(
                    backendHealth = health,
                    isTestingConnection = false,
                    showAiSettings = if (closeSheet) false else it.showAiSettings,
                    transientMessage = health.statusMessage
                )
            }
        }
    }

    fun buildMyApp() {
        val state = _uiState.value
        val prompt = state.promptText.trim()
        if (prompt.isEmpty()) {
            _uiState.update { it.copy(generationError = "Describe the app or website you want to build first.") }
            return
        }
        if (!state.aiConfig.isConfigured()) {
            _uiState.update {
                it.copy(
                    generationError = "Complete your ${state.aiConfig.shortBadge()} configuration or switch to Built-in Gemini AI.",
                    showAiSettings = true
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGenerating = true,
                    generationStatus = "Starting ${state.aiConfig.shortBadge()}...",
                    generationProgress = null,
                    generationError = null
                )
            }

            val genResult = aiRepository.generateApp(
                config = state.aiConfig,
                platform = state.selectedPlatform,
                ideaPrompt = prompt,
                onProgress = { progress ->
                    _uiState.update {
                        it.copy(
                            generationProgress = progress,
                            generationStatus = "${progress.stageLabel}: ${progress.detail}"
                        )
                    }
                }
            )

            genResult.onSuccess { generated ->
                _uiState.update { it.copy(generationStatus = "Saving validated project to cloud...") }
                val scaffold = ProjectScaffold.buildScaffold(generated.name)
                val initialChat = listOf(
                    ChatEntry("user", prompt),
                    ChatEntry(
                        "assistant",
                        "Built & validated \"${generated.name}\" for ${state.selectedPlatform.label}. Preview it live, chat to refine features, or export real source ZIP packages."
                    )
                )
                val saveResult = projectRepository.createProject(
                    userId = currentUserId,
                    platform = state.selectedPlatform,
                    prompt = prompt,
                    generated = generated,
                    scaffold = scaffold,
                    chatHistory = initialChat
                )
                saveResult.onSuccess { projectId ->
                    val viewport = when (state.selectedPlatform) {
                        TargetPlatform.WEBSITE -> PreviewViewport.DESKTOP
                        TargetPlatform.IOS -> PreviewViewport.IPHONE
                        TargetPlatform.ANDROID -> PreviewViewport.ANDROID
                    }
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            generationStatus = "",
                            generationProgress = null,
                            promptText = "",
                            activeProjectId = projectId,
                            activeViewport = viewport,
                            builderPaneTab = BuilderPaneTab.PREVIEW,
                            selectedFileName = "index.html",
                            selectedTab = AppTab.BUILDER,
                            transientMessage = "Built & verified \"${generated.name}\""
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            generationStatus = "",
                            generationProgress = null,
                            generationError = "Generated app but failed to save: ${err.localizedMessage ?: "cloud error"}"
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        generationStatus = "",
                        generationProgress = null,
                        generationError = err.localizedMessage ?: "AI generation failed. Please try again."
                    )
                }
            }
        }
    }

    fun sendChatRefinement(activeProject: AppProject) {
        val state = _uiState.value
        val instruction = state.chatInput.trim()
        if (instruction.isEmpty()) return

        if (!state.aiConfig.isConfigured()) {
            _uiState.update {
                it.copy(
                    chatError = "Configure your AI engine or switch to Built-in Gemini AI.",
                    showAiSettings = true
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    chatInput = "",
                    isChatSending = true,
                    generationProgress = null,
                    chatError = null
                )
            }

            val refineResult = aiRepository.refineApp(
                config = state.aiConfig,
                project = activeProject,
                instruction = instruction,
                onProgress = { progress ->
                    _uiState.update {
                        it.copy(
                            generationProgress = progress,
                            generationStatus = "${progress.stageLabel}: ${progress.detail}"
                        )
                    }
                }
            )

            refineResult.onSuccess { updated ->
                val scaffold = ProjectScaffold.buildScaffold(updated.name)
                val updatedHistory = activeProject.chatEntries() + listOf(
                    ChatEntry("user", instruction),
                    ChatEntry("assistant", "Updated & validated \"${updated.name}\", and refreshed your live preview.")
                )
                val saveResult = projectRepository.updateProject(
                    userId = currentUserId,
                    projectId = activeProject.id,
                    platform = activeProject.platformEnum(),
                    generated = updated,
                    scaffold = scaffold,
                    chatHistory = updatedHistory
                )
                saveResult.onSuccess {
                    _uiState.update {
                        it.copy(
                            isChatSending = false,
                            generationStatus = "",
                            generationProgress = null,
                            transientMessage = "Applied & verified changes"
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isChatSending = false,
                            generationStatus = "",
                            generationProgress = null,
                            chatError = "Could not save edit: ${err.localizedMessage ?: "cloud error"}"
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isChatSending = false,
                        generationStatus = "",
                        generationProgress = null,
                        chatInput = instruction,
                        chatError = err.localizedMessage ?: "Could not apply edit. Previous version preserved."
                    )
                }
            }
        }
    }

    fun deleteProject(project: AppProject) {
        viewModelScope.launch {
            val result = projectRepository.deleteProject(currentUserId, project.id)
            result.onSuccess {
                _uiState.update { current ->
                    current.copy(
                        activeProjectId = if (current.activeProjectId == project.id) null else current.activeProjectId,
                        transientMessage = "Deleted \"${project.name}\""
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(transientMessage = "Delete failed: ${err.localizedMessage ?: "error"}")
                }
            }
        }
    }

    fun exportProjectZip(
        context: Context,
        targetUri: Uri,
        project: AppProject,
        mode: ExportPackageMode
    ) {
        viewModelScope.launch {
            val logBuilder = StringBuilder()
            logBuilder.append("[Freecode AI] Packaging ${mode.label} for \"${project.name}\"...\n")
            _uiState.update {
                it.copy(
                    isExporting = true,
                    buildStatusLabel = "Packaging...",
                    buildLog = logBuilder.toString()
                )
            }

            val result = ZipExportEngine.writeProjectZip(
                context = context,
                targetUri = targetUri,
                project = project,
                mode = mode,
                onLog = { line ->
                    logBuilder.append(line).append('\n')
                    _uiState.update { it.copy(buildLog = logBuilder.toString()) }
                }
            )

            result.onSuccess { bytes ->
                val kb = String.format(java.util.Locale.US, "%.1f", bytes / 1024.0)
                logBuilder.append("✓ Saved real ZIP archive (${kb} KB uncompressed source)\n")
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        buildStatusLabel = "Export Complete",
                        buildLog = logBuilder.toString(),
                        transientMessage = "Exported ${ZipExportEngine.suggestedFileName(project, mode)}"
                    )
                }
            }.onFailure { err ->
                logBuilder.append("✕ Export failed: ${err.localizedMessage ?: "unknown error"}\n")
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        buildStatusLabel = "Export Failed",
                        buildLog = logBuilder.toString(),
                        transientMessage = "Export failed"
                    )
                }
            }
        }
    }

    fun resetApkBuildState() {
        _uiState.update {
            it.copy(
                apkBuildState = ApkBuildState(),
                buildStatusLabel = "Idle"
            )
        }
    }

    fun buildAndroidBinary(
        context: Context,
        targetUri: Uri,
        project: AppProject,
        format: AndroidBuildFormat
    ) {
        val state = _uiState.value
        val config = state.aiConfig
        val activeProvider = resolveActiveCloudProvider(config)
        val slug = ProjectScaffold.slugify(project.name)
        val outputFileName = "$slug-${if (format == AndroidBuildFormat.AAB) "release" else "debug"}.${format.extension}"

        // AAB release bundles are supported only on the Docker Gradle Build Service
        val effectiveProvider = if (format == AndroidBuildFormat.AAB) {
            if (config.isDockerBuildConfigured()) CloudBuildProvider.DOCKER_SERVICE else null
        } else {
            activeProvider
        }

        if (effectiveProvider == null || !state.backendHealth.connected || !state.backendHealth.androidSdkAvailable) {
            val missingReason = when {
                format == AndroidBuildFormat.AAB && !config.isDockerBuildConfigured() ->
                    "Signed Play Store .AAB bundles require the self-hosted Docker Gradle Build Service URL in Settings."
                effectiveProvider == null ->
                    "No cloud Android build runner is configured yet. Open Build Settings to connect free GitHub Actions Cloud CI (no server needed) or a Docker Gradle Build Service, or download the source code ZIP."
                else ->
                    "Cloud Android build runner is not ready (${state.backendHealth.statusMessage}). Verify your configuration and retry."
            }
            _uiState.update {
                it.copy(
                    buildStatusLabel = "Runner Required",
                    buildLog = "✕ Cannot compile real ${format.label}: $missingReason",
                    apkBuildState = ApkBuildState(
                        phase = ApkBuildPhase.UNAVAILABLE,
                        currentStage = ApkBuildStage.PREPARING,
                        stageDetail = "Cloud Android SDK / Gradle runner not connected",
                        errorMessage = missingReason,
                        buildFormat = format
                    ),
                    transientMessage = "Connect cloud APK build runner first"
                )
            }
            return
        }

        viewModelScope.launch {
            val logBuilder = StringBuilder()
            val completed = mutableSetOf<ApkBuildStage>()

            val providerName = if (effectiveProvider == CloudBuildProvider.GITHUB_ACTIONS) {
                "GitHub Actions Cloud CI"
            } else {
                "Docker Gradle Build Service"
            }
            logBuilder.append("[Freecode AI] Starting real cloud ${format.label} build via $providerName for \"${project.name}\"...\n")
            _uiState.update {
                it.copy(
                    isExporting = true,
                    buildStatusLabel = "Preparing project...",
                    buildLog = logBuilder.toString(),
                    apkBuildState = ApkBuildState(
                        phase = ApkBuildPhase.BUILDING,
                        currentStage = ApkBuildStage.PREPARING,
                        completedStages = emptySet(),
                        stageDetail = "Preparing Android Studio Gradle project...",
                        progressFraction = 0.08f,
                        buildFormat = format
                    )
                )
            }

            val appendLog: (String) -> Unit = { line ->
                logBuilder.append(line).append('\n')
                _uiState.update { it.copy(buildLog = logBuilder.toString()) }
            }

            val markStage: (ApkBuildStage, String, Float) -> Unit = { stage, detail, fraction ->
                ApkBuildStage.entries
                    .filter { it.stepNumber < stage.stepNumber }
                    .forEach { completed.add(it) }
                _uiState.update {
                    it.copy(
                        buildStatusLabel = stage.label,
                        apkBuildState = it.apkBuildState.copy(
                            phase = ApkBuildPhase.BUILDING,
                            currentStage = stage,
                            completedStages = completed.toSet(),
                            stageDetail = detail,
                            progressFraction = fraction.coerceIn(0.05f, 0.96f),
                            errorMessage = null,
                            buildFormat = format
                        )
                    )
                }
            }

            val saveResult: Result<Long> = when (effectiveProvider) {
                CloudBuildProvider.GITHUB_ACTIONS -> {
                    aiRepository.buildGithubCloudApk(
                        context = context,
                        owner = config.githubOwner,
                        repo = config.githubRepo,
                        token = config.githubToken,
                        project = project,
                        targetUri = targetUri,
                        onStage = markStage,
                        onLog = appendLog
                    )
                }
                CloudBuildProvider.DOCKER_SERVICE -> {
                    val baseUrl = config.backendBaseUrl.trim()
                    val authToken = config.backendBuildToken.trim()
                    val buildResult = aiRepository.triggerAndroidBackendBuild(
                        baseUrl = baseUrl,
                        authToken = authToken,
                        project = project,
                        format = format,
                        onStage = markStage,
                        onLog = appendLog
                    )
                    buildResult.fold(
                        onSuccess = { downloadUrl ->
                            markStage(
                                ApkBuildStage.SIGNING,
                                "Downloading & verifying signed ${format.extension.uppercase()}...",
                                0.92f
                            )
                            aiRepository.downloadArtifactToUri(
                                context = context,
                                downloadUrl = downloadUrl,
                                authToken = authToken,
                                verifyApkHeader = format == AndroidBuildFormat.APK,
                                targetUri = targetUri,
                                onLog = appendLog
                            )
                        },
                        onFailure = { Result.failure(it) }
                    )
                }
            }

            saveResult.onSuccess { bytes ->
                val mb = String.format(java.util.Locale.US, "%.2f", bytes / (1024.0 * 1024.0))
                completed.addAll(ApkBuildStage.entries)
                appendLog("✓ Build completed! Saved verified ${format.label} as $outputFileName ($mb MB)")
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        buildStatusLabel = "Build completed",
                        apkBuildState = ApkBuildState(
                            phase = ApkBuildPhase.SUCCEEDED,
                            currentStage = ApkBuildStage.COMPLETED,
                            completedStages = completed.toSet(),
                            stageDetail = "Saved $outputFileName ($mb MB)",
                            progressFraction = 1f,
                            savedFileName = outputFileName,
                            savedBytes = bytes,
                            buildFormat = format
                        ),
                        transientMessage = "Saved verified ${format.label} ($mb MB)"
                    )
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Cloud Gradle compilation failed."
                appendLog("✕ Build failed: $msg")
                _uiState.update { current ->
                    current.copy(
                        isExporting = false,
                        buildStatusLabel = "Build Failed",
                        apkBuildState = current.apkBuildState.copy(
                            phase = ApkBuildPhase.FAILED,
                            errorMessage = msg
                        ),
                        transientMessage = "Build failed — see details"
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "FreecodeVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
