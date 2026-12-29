package com.example.data

import android.content.Context
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class TargetPlatform(val id: String, val label: String, val shortLabel: String) {
    ANDROID("android", "Android App", "Android"),
    IOS("ios", "iPhone App", "iPhone"),
    WEBSITE("website", "Website", "Website");

    companion object {
        fun fromId(raw: String): TargetPlatform =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: ANDROID
    }
}

enum class PreviewViewport(val label: String, val widthDp: Int?, val heightDp: Int?) {
    ANDROID("Android", 340, 500),
    IPHONE("iPhone", 340, 500),
    TABLET("Tablet", 620, 480),
    DESKTOP("Desktop", null, null)
}

enum class AiEngineMode(val id: String, val label: String, val description: String) {
    FIREBASE_GEMINI(
        "firebase_gemini",
        "Built-in Gemini AI (Recommended)",
        "Zero setup via Firebase AI Logic & App Check. No API key required."
    ),
    OLLAMA(
        "ollama",
        "Local Ollama Server",
        "Connect to an open-source Ollama instance on your local network."
    ),
    OPENAI_COMPAT(
        "openai_compat",
        "OpenAI-Compatible Endpoint",
        "Connect to Groq, OpenRouter, vLLM, or any open-source chat endpoint."
    ),
    BACKEND(
        "backend",
        "Freecode Node.js Backend",
        "Connect to your self-hosted server.js for AI & Android SDK APK/AAB builds."
    );

    companion object {
        fun fromId(raw: String?): AiEngineMode =
            entries.firstOrNull { it.id == raw } ?: FIREBASE_GEMINI
    }
}

enum class CloudBuildProvider(val id: String, val label: String) {
    GITHUB_ACTIONS("github_actions", "GitHub Actions Cloud CI"),
    DOCKER_SERVICE("docker_service", "Docker Gradle Build Service");

    companion object {
        fun fromId(raw: String?): CloudBuildProvider =
            entries.firstOrNull { it.id == raw } ?: GITHUB_ACTIONS
    }
}

data class AiEngineConfig(
    val mode: AiEngineMode = AiEngineMode.FIREBASE_GEMINI,
    val ollamaUrl: String = "http://10.0.2.2:11434",
    val ollamaModel: String = "qwen2.5-coder:7b",
    val customEndpoint: String = "",
    val customModel: String = "",
    val customApiKey: String = "",
    val buildProvider: CloudBuildProvider = CloudBuildProvider.GITHUB_ACTIONS,
    val githubOwner: String = "",
    val githubRepo: String = "",
    val githubToken: String = "",
    val backendBaseUrl: String = "",
    val backendBuildToken: String = ""
) {
    fun shortBadge(): String = when (mode) {
        AiEngineMode.FIREBASE_GEMINI -> "Gemini AI"
        AiEngineMode.OLLAMA -> "Ollama"
        AiEngineMode.OPENAI_COMPAT -> "Custom API"
        AiEngineMode.BACKEND -> "Backend"
    }

    fun isConfigured(): Boolean = when (mode) {
        AiEngineMode.FIREBASE_GEMINI -> true
        AiEngineMode.OLLAMA -> ollamaUrl.isNotBlank() && ollamaModel.isNotBlank()
        AiEngineMode.OPENAI_COMPAT -> customEndpoint.isNotBlank() && customModel.isNotBlank()
        AiEngineMode.BACKEND -> backendBaseUrl.isNotBlank()
    }

    fun isGithubBuildConfigured(): Boolean =
        githubOwner.isNotBlank() && githubRepo.isNotBlank() && githubToken.isNotBlank()

    fun isDockerBuildConfigured(): Boolean = backendBaseUrl.isNotBlank()

    fun isCloudBuildConfigured(): Boolean = when (buildProvider) {
        CloudBuildProvider.GITHUB_ACTIONS -> isGithubBuildConfigured()
        CloudBuildProvider.DOCKER_SERVICE -> isDockerBuildConfigured()
    }
}

class AiEnginePreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "freecode_ai_engine_prefs",
        Context.MODE_PRIVATE
    )

    fun load(): AiEngineConfig = AiEngineConfig(
        mode = AiEngineMode.fromId(prefs.getString(KEY_MODE, AiEngineMode.FIREBASE_GEMINI.id)),
        ollamaUrl = prefs.getString(KEY_OLLAMA_URL, "http://10.0.2.2:11434").orEmpty(),
        ollamaModel = prefs.getString(KEY_OLLAMA_MODEL, "qwen2.5-coder:7b").orEmpty(),
        customEndpoint = prefs.getString(KEY_CUSTOM_ENDPOINT, "").orEmpty(),
        customModel = prefs.getString(KEY_CUSTOM_MODEL, "").orEmpty(),
        customApiKey = prefs.getString(KEY_CUSTOM_API_KEY, "").orEmpty(),
        buildProvider = CloudBuildProvider.fromId(
            prefs.getString(KEY_BUILD_PROVIDER, CloudBuildProvider.GITHUB_ACTIONS.id)
        ),
        githubOwner = prefs.getString(KEY_GITHUB_OWNER, "").orEmpty(),
        githubRepo = prefs.getString(KEY_GITHUB_REPO, "").orEmpty(),
        githubToken = prefs.getString(KEY_GITHUB_TOKEN, "").orEmpty(),
        backendBaseUrl = prefs.getString(KEY_BACKEND_URL, "").orEmpty(),
        backendBuildToken = prefs.getString(KEY_BACKEND_TOKEN, "").orEmpty()
    )

    fun save(config: AiEngineConfig) {
        prefs.edit()
            .putString(KEY_MODE, config.mode.id)
            .putString(KEY_OLLAMA_URL, config.ollamaUrl.trim())
            .putString(KEY_OLLAMA_MODEL, config.ollamaModel.trim())
            .putString(KEY_CUSTOM_ENDPOINT, config.customEndpoint.trim())
            .putString(KEY_CUSTOM_MODEL, config.customModel.trim())
            .putString(KEY_CUSTOM_API_KEY, config.customApiKey.trim())
            .putString(KEY_BUILD_PROVIDER, config.buildProvider.id)
            .putString(KEY_GITHUB_OWNER, config.githubOwner.trim())
            .putString(KEY_GITHUB_REPO, config.githubRepo.trim())
            .putString(KEY_GITHUB_TOKEN, config.githubToken.trim())
            .putString(KEY_BACKEND_URL, config.backendBaseUrl.trim())
            .putString(KEY_BACKEND_TOKEN, config.backendBuildToken.trim())
            .apply()
    }

    private companion object {
        const val KEY_MODE = "mode"
        const val KEY_OLLAMA_URL = "ollama_url"
        const val KEY_OLLAMA_MODEL = "ollama_model"
        const val KEY_CUSTOM_ENDPOINT = "custom_endpoint"
        const val KEY_CUSTOM_MODEL = "custom_model"
        const val KEY_CUSTOM_API_KEY = "custom_api_key"
        const val KEY_BUILD_PROVIDER = "build_provider"
        const val KEY_GITHUB_OWNER = "github_owner"
        const val KEY_GITHUB_REPO = "github_repo"
        const val KEY_GITHUB_TOKEN = "github_token"
        const val KEY_BACKEND_URL = "backend_url"
        const val KEY_BACKEND_TOKEN = "backend_token"
    }
}

data class BackendHealthStatus(
    val connected: Boolean = false,
    val aiConnected: Boolean = false,
    val aiProvider: String? = null,
    val androidSdkAvailable: Boolean = false,
    val gradleVersion: String? = null,
    val javaVersion: String? = null,
    val authRequired: Boolean = false,
    val iosRunnerConfigured: Boolean = false,
    val activeProviderLabel: String? = null,
    val statusMessage: String = "Connect GitHub Actions Cloud CI or Docker Gradle Build Service for APK builds"
)

data class ChatEntry(
    val role: String,
    val text: String
)

data class GeneratedAppPayload(
    val name: String,
    val summary: String,
    val indexHtml: String,
    val stylesCss: String,
    val appJs: String
)

enum class GenerationStageStatus {
    PENDING,
    ACTIVE,
    CONTINUING,
    RETRYING,
    DONE,
    FAILED
}

data class GenerationStageStep(
    val id: String,
    val label: String,
    val status: GenerationStageStatus = GenerationStageStatus.PENDING,
    val detail: String = ""
)

data class GenerationProgress(
    val title: String,
    val currentStage: Int,
    val totalStages: Int,
    val stageLabel: String,
    val detail: String,
    val progressFraction: Float,
    val steps: List<GenerationStageStep> = emptyList()
)

enum class AndroidBuildFormat(
    val id: String,
    val label: String,
    val mimeType: String,
    val extension: String
) {
    APK(
        id = "apk",
        label = "Android .APK",
        mimeType = "application/vnd.android.package-archive",
        extension = "apk"
    ),
    AAB(
        id = "aab",
        label = "Play Store .AAB",
        mimeType = "application/octet-stream",
        extension = "aab"
    )
}

enum class ApkBuildStage(val stepNumber: Int, val label: String) {
    PREPARING(1, "Preparing project"),
    DEPENDENCIES(2, "Installing dependencies"),
    COMPILING(3, "Compiling Android application"),
    SIGNING(4, "Signing APK"),
    COMPLETED(5, "Build completed");

    companion object {
        fun fromServerStage(raw: String): ApkBuildStage? = when (raw.trim().lowercase()) {
            "preparing", "prepare", "preparing_project", "init", "scaffold" -> PREPARING
            "dependencies", "installing_dependencies", "deps", "gradle_sync", "resolve" -> DEPENDENCIES
            "compiling", "compile", "compiling_android", "build", "assembling", "dex" -> COMPILING
            "signing", "sign", "signing_apk", "packaging", "apksigner" -> SIGNING
            "completed", "complete", "done", "succeeded", "success" -> COMPLETED
            else -> null
        }
    }
}

enum class ApkBuildPhase {
    IDLE,
    BUILDING,
    SUCCEEDED,
    FAILED,
    UNAVAILABLE
}

data class ApkBuildState(
    val phase: ApkBuildPhase = ApkBuildPhase.IDLE,
    val currentStage: ApkBuildStage? = null,
    val completedStages: Set<ApkBuildStage> = emptySet(),
    val stageDetail: String = "",
    val progressFraction: Float = 0f,
    val errorMessage: String? = null,
    val savedFileName: String? = null,
    val savedBytes: Long? = null,
    val buildFormat: AndroidBuildFormat = AndroidBuildFormat.APK
)

@Keep
@IgnoreExtraProperties
data class AppProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val summary: String = "",
    val platform: String = TargetPlatform.ANDROID.id,
    val prompt: String = "",
    val indexHtml: String = "",
    val stylesCss: String = "",
    val appJs: String = "",
    val packageJson: String = "",
    val capacitorConfig: String = "",
    val androidWorkflow: String = "",
    val iosWorkflow: String = "",
    val chatHistory: List<Map<String, String>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun platformEnum(): TargetPlatform = TargetPlatform.fromId(platform)

    fun filesMap(): Map<String, String> = linkedMapOf(
        "index.html" to indexHtml,
        "styles.css" to stylesCss,
        "app.js" to appJs,
        "package.json" to packageJson,
        "capacitor.config.json" to capacitorConfig,
        ".github/workflows/android-build.yml" to androidWorkflow,
        ".github/workflows/ios-build.yml" to iosWorkflow
    )

    fun chatEntries(): List<ChatEntry> = chatHistory.mapNotNull { entry ->
        val role = entry["role"] ?: return@mapNotNull null
        val text = entry["text"] ?: return@mapNotNull null
        ChatEntry(role = role, text = text)
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
