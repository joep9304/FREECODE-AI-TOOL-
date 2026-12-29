package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.AiEngineConfig
import com.example.data.AiEngineMode
import com.example.data.CloudBuildProvider
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.theme.Electric300
import com.example.ui.theme.Electric400
import com.example.ui.theme.IndigoBorder
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy850
import com.example.ui.theme.Navy900
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate50
import com.example.ui.theme.VioletGlow400

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsSheet(
    currentConfig: AiEngineConfig,
    isTesting: Boolean,
    onDismiss: () -> Unit,
    onSave: (AiEngineConfig) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedMode by remember(currentConfig) { mutableStateOf(currentConfig.mode) }
    var ollamaUrl by remember(currentConfig) { mutableStateOf(currentConfig.ollamaUrl) }
    var ollamaModel by remember(currentConfig) { mutableStateOf(currentConfig.ollamaModel) }
    var customEndpoint by remember(currentConfig) { mutableStateOf(currentConfig.customEndpoint) }
    var customModel by remember(currentConfig) { mutableStateOf(currentConfig.customModel) }
    var customApiKey by remember(currentConfig) { mutableStateOf(currentConfig.customApiKey) }
    var buildProvider by remember(currentConfig) { mutableStateOf(currentConfig.buildProvider) }
    var githubOwner by remember(currentConfig) { mutableStateOf(currentConfig.githubOwner) }
    var githubRepo by remember(currentConfig) { mutableStateOf(currentConfig.githubRepo) }
    var githubToken by remember(currentConfig) { mutableStateOf(currentConfig.githubToken) }
    var backendBaseUrl by remember(currentConfig) { mutableStateOf(currentConfig.backendBaseUrl) }
    var backendBuildToken by remember(currentConfig) { mutableStateOf(currentConfig.backendBuildToken) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Navy900,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "AI Engine Setup",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Choose how Freecode AI generates and edits real source code. Zero mock generation.",
                style = MaterialTheme.typography.bodySmall,
                color = Slate300
            )

            AiEngineMode.entries.forEach { mode ->
                val active = mode == selectedMode
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_mode_${mode.id}")
                        .clickable { selectedMode = mode },
                    shape = RoundedCornerShape(14.dp),
                    color = if (active) Navy850 else Navy900,
                    border = BorderStroke(
                        width = if (active) 1.5.dp else 1.dp,
                        color = if (active) VioletGlow400 else IndigoBorder
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        RadioButton(
                            selected = active,
                            onClick = { selectedMode = mode }
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(modifier = Modifier.padding(top = 6.dp)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate300
                            )
                        }
                    }
                }
            }

            when (selectedMode) {
                AiEngineMode.FIREBASE_GEMINI -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Navy850,
                        border = BorderStroke(1.dp, IndigoBorder)
                    ) {
                        Text(
                            text = "Uses Firebase AI Logic with App Check attestation. Primary model: gemini-4-hydrogen with automatic fallback to gemini-3.5-flash-lite. No API key needed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate300,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                AiEngineMode.OLLAMA -> {
                    OutlinedTextField(
                        value = ollamaUrl,
                        onValueChange = { ollamaUrl = it },
                        label = { Text("Ollama Base URL") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ollama_url_input")
                    )
                    OutlinedTextField(
                        value = ollamaModel,
                        onValueChange = { ollamaModel = it },
                        label = { Text("Open-Source Model Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ollama_model_input")
                    )
                    Text(
                        text = "Tip: Start Ollama with OLLAMA_ORIGINS=\"*\" ollama serve. On emulator, localhost maps to 10.0.2.2.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate300
                    )
                }

                AiEngineMode.OPENAI_COMPAT -> {
                    OutlinedTextField(
                        value = customEndpoint,
                        onValueChange = { customEndpoint = it },
                        label = { Text("Chat Completions Endpoint URL") },
                        placeholder = { Text("https://openrouter.ai/api/v1/chat/completions") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_endpoint_input")
                    )
                    OutlinedTextField(
                        value = customModel,
                        onValueChange = { customModel = it },
                        label = { Text("Model ID") },
                        placeholder = { Text("qwen/qwen-2.5-coder-32b-instruct:free") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_model_input")
                    )
                    OutlinedTextField(
                        value = customApiKey,
                        onValueChange = { customApiKey = it },
                        label = { Text("API Key (stored locally on device only)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_api_key_input")
                    )
                }

                AiEngineMode.BACKEND -> {
                    Text(
                        text = "Uses your self-hosted Freecode server for AI generation as well as Gradle APK builds below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate300
                    )
                }
            }

            // Cloud Android APK Build Service selector (GitHub Actions Cloud CI or Docker Gradle Service)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Navy850,
                border = BorderStroke(1.dp, IndigoBorder)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Cloud Android Build Service",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate50
                    )
                    Text(
                        text = "Compile genuine installable debug .APK files on a cloud Linux runner with JDK 17, Android SDK 35, and Gradle 8.10.2 — zero Android Studio required on your phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate300
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CloudBuildProvider.entries.forEach { provider ->
                            val active = buildProvider == provider
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("build_provider_${provider.id}")
                                    .clickable { buildProvider = provider },
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) Navy800 else Navy900,
                                border = BorderStroke(
                                    width = if (active) 1.5.dp else 1.dp,
                                    color = if (active) Electric400 else IndigoBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = if (provider == CloudBuildProvider.GITHUB_ACTIONS) {
                                            "GitHub Actions CI"
                                        } else {
                                            "Docker Service"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (active) Electric300 else Slate300,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    if (buildProvider == CloudBuildProvider.GITHUB_ACTIONS) {
                        Text(
                            text = "Free cloud Linux builds via GitHub Actions. If the repo does not exist yet, Freecode AI creates a private build repo automatically and deletes temporary build branches when finished.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate300
                        )
                        OutlinedTextField(
                            value = githubOwner,
                            onValueChange = { githubOwner = it },
                            label = { Text("GitHub Username or Org") },
                            placeholder = { Text("e.g. alexdev") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_owner_input")
                        )
                        OutlinedTextField(
                            value = githubRepo,
                            onValueChange = { githubRepo = it },
                            label = { Text("Build Repository Name") },
                            placeholder = { Text("freecode-apk-builds") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_repo_input")
                        )
                        OutlinedTextField(
                            value = githubToken,
                            onValueChange = { githubToken = it },
                            label = { Text("GitHub Personal Access Token") },
                            placeholder = { Text("Scopes: repo + workflow (or Contents/Actions/Workflows RW)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_token_input")
                        )
                        Text(
                            text = "Stored privately on this device only. Sent strictly over HTTPS to api.github.com.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate300
                        )
                    } else {
                        Text(
                            text = "Self-hosted Linux runner using the included /apk-build-service Docker image (supports both Debug .APK and Release .AAB).",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate300
                        )
                        OutlinedTextField(
                            value = backendBaseUrl,
                            onValueChange = { backendBaseUrl = it },
                            label = { Text("Build Service Base URL") },
                            placeholder = { Text("https://your-apk-builder.run.app") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("backend_url_input")
                        )
                        OutlinedTextField(
                            value = backendBuildToken,
                            onValueChange = { backendBuildToken = it },
                            label = { Text("Build Service Token (optional)") },
                            placeholder = { Text("Matches BUILD_API_TOKEN env var") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("backend_token_input")
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            GradientPrimaryButton(
                text = if (isTesting) "Checking connection..." else "Save Settings",
                loading = isTesting,
                onClick = {
                    onSave(
                        AiEngineConfig(
                            mode = selectedMode,
                            ollamaUrl = ollamaUrl,
                            ollamaModel = ollamaModel,
                            customEndpoint = customEndpoint,
                            customModel = customModel,
                            customApiKey = customApiKey,
                            buildProvider = buildProvider,
                            githubOwner = githubOwner,
                            githubRepo = githubRepo,
                            githubToken = githubToken,
                            backendBaseUrl = backendBaseUrl,
                            backendBuildToken = backendBuildToken
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "save_ai_config_button"
            )
        }
    }
}
