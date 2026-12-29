package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppProject
import com.example.data.TargetPlatform
import com.example.data.UiState
import com.example.ui.FreecodeUiState
import com.example.ui.components.FreePolicyBanner
import com.example.ui.components.GenerationProgressCard
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.PlatformBadge
import com.example.ui.components.iconVector
import com.example.ui.theme.Amber400
import com.example.ui.theme.Electric300
import com.example.ui.theme.Electric400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.IndigoBorder
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950
import com.example.ui.theme.Obsidian
import com.example.ui.theme.Rose300
import com.example.ui.theme.Rose400
import com.example.ui.theme.Rose950
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate50
import com.example.ui.theme.VioletGlow300
import com.example.ui.theme.VioletGlow400
import com.example.ui.theme.VioletGlow500

private val STARTER_IDEAS = listOf(
    "Habit tracker with daily streaks and filters",
    "Expense splitter calculator with local save",
    "Pomodoro focus timer with task list",
    "Recipe box with search and favorites"
)

@Composable
fun DashboardScreen(
    uiState: FreecodeUiState,
    projectsState: UiState<List<AppProject>>,
    onPromptChange: (String) -> Unit,
    onPlatformSelect: (TargetPlatform) -> Unit,
    onBuildClick: () -> Unit,
    onDismissError: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenProject: (AppProject) -> Unit,
    onDownloadProject: (AppProject) -> Unit,
    onViewAllProjects: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                FreePolicyBanner()

                // Hero & Prompt Composer Card
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = VioletGlow500.copy(alpha = 0.42f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = VioletGlow500.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, VioletGlow400.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = VioletGlow300,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "OPEN APP CREATION STUDIO",
                                style = MaterialTheme.typography.labelSmall,
                                color = VioletGlow300
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = "Your Ideas. Your Apps.",
                        style = MaterialTheme.typography.headlineLarge,
                        color = Slate50
                    )
                    Text(
                        text = "Absolutely Free.",
                        style = MaterialTheme.typography.headlineLarge,
                        color = Electric400
                    )

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = "Describe your mobile app or website. Preview it live, refine with AI chat, and export real source archives.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Slate300
                    )

                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = "What would you like to build today?",
                        style = MaterialTheme.typography.titleSmall,
                        color = Electric300
                    )

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = uiState.promptText,
                        onValueChange = onPromptChange,
                        placeholder = {
                            Text(
                                text = "Example: Build a daily habit tracker app with streak counters, dark theme, category filters, and local storage...",
                                color = Slate400,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        minLines = 4,
                        maxLines = 7,
                        enabled = !uiState.isGenerating,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Obsidian.copy(alpha = 0.9f),
                            unfocusedContainerColor = Obsidian.copy(alpha = 0.78f),
                            focusedBorderColor = VioletGlow400,
                            unfocusedBorderColor = IndigoBorder,
                            focusedTextColor = Slate50,
                            unfocusedTextColor = Slate50
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("main_prompt_input")
                    )

                    Spacer(Modifier.height(10.dp))

                    // Starter prompt chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        STARTER_IDEAS.forEach { idea ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Navy950.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, IndigoBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !uiState.isGenerating) {
                                        onPromptChange(idea)
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = idea,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Slate300,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = "TARGET PLATFORM",
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate400
                    )
                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TargetPlatform.entries.forEach { platform ->
                            val selected = uiState.selectedPlatform == platform
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("platform_pill_${platform.id}")
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = !uiState.isGenerating) {
                                        onPlatformSelect(platform)
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) VioletGlow500.copy(alpha = 0.25f) else Navy950,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) VioletGlow400 else IndigoBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = platform.iconVector(),
                                        contentDescription = platform.label,
                                        tint = if (selected) Slate50 else Slate400,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = platform.shortLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) Slate50 else Slate300,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    GradientPrimaryButton(
                        text = if (uiState.isGenerating) "Building Your App..." else "Build My App",
                        icon = Icons.Rounded.Bolt,
                        loading = uiState.isGenerating,
                        enabled = !uiState.isGenerating,
                        onClick = onBuildClick,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "build_my_app_button"
                    )

                    AnimatedVisibility(visible = uiState.isGenerating) {
                        GenerationProgressCard(
                            progress = uiState.generationProgress,
                            fallbackStatus = uiState.generationStatus,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }

                    AnimatedVisibility(visible = uiState.generationError != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = Rose950,
                            border = BorderStroke(1.dp, Rose400.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = "Error",
                                    tint = Rose400,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = uiState.generationError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Rose300,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = onDismissError) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Dismiss error",
                                        tint = Rose300,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Recently Created Projects
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recently Created Projects",
                            style = MaterialTheme.typography.titleLarge,
                            color = Slate50
                        )
                        TextButton(
                            onClick = onViewAllProjects,
                            modifier = Modifier.testTag("view_all_projects_button")
                        ) {
                            Text("View All", color = Electric400)
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = Electric400,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    when (projectsState) {
                        is UiState.Loading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = VioletGlow400, modifier = Modifier.size(28.dp))
                            }
                        }

                        is UiState.Error -> {
                            Text(
                                text = projectsState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = Rose300
                            )
                        }

                        is UiState.Success -> {
                            val recent = projectsState.data.take(4)
                            if (recent.isEmpty()) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = Navy950.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, IndigoBorder)
                                ) {
                                    Text(
                                        text = "No projects yet. Describe your first app above and tap Build My App.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Slate400,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    recent.forEach { project ->
                                        RecentProjectRow(
                                            project = project,
                                            onOpen = { onOpenProject(project) },
                                            onDownload = { onDownloadProject(project) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Architecture Status
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Platform Architecture Status",
                        style = MaterialTheme.typography.titleLarge,
                        color = Slate50
                    )
                    Spacer(Modifier.height(12.dp))
                    ArchitectureStatusRow(
                        dotColor = Emerald400,
                        title = "Live App Preview & ZIP Exports",
                        subtitle = "Runs on-device in a sandboxed WebView with real SAF ZIP archiving."
                    )
                    Spacer(Modifier.height(10.dp))
                    ArchitectureStatusRow(
                        dotColor = if (uiState.aiConfig.isConfigured()) Emerald400 else Amber400,
                        title = "AI Generation Engine: ${uiState.aiConfig.shortBadge()}",
                        subtitle = uiState.aiConfig.mode.description,
                        onClick = onOpenAiSettings
                    )
                    Spacer(Modifier.height(10.dp))
                    ArchitectureStatusRow(
                        dotColor = if (uiState.backendHealth.androidSdkAvailable) Emerald400 else Amber400,
                        title = "Android APK / AAB Compiler",
                        subtitle = if (uiState.backendHealth.androidSdkAvailable) {
                            "Android SDK detected on connected backend runner."
                        } else {
                            "Requires self-hosted Docker/Node Android SDK runner (or GitHub Actions CI from ZIP)."
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    ArchitectureStatusRow(
                        dotColor = Electric400,
                        title = "iPhone (iOS) Build Pathway",
                        subtitle = "Exports Capacitor Xcode scaffold + free GitHub Actions macOS workflow."
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentProjectRow(
    project: AppProject,
    onOpen: () -> Unit,
    onDownload: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp),
        color = Navy950.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, IndigoBorder)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlatformBadge(platform = project.platformEnum())
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate50,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = project.summary.ifBlank { project.prompt },
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate400,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onOpen) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Open and preview ${project.name}",
                    tint = VioletGlow400,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(onClick = onDownload) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Export ${project.name}",
                    tint = Electric400,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ArchitectureStatusRow(
    dotColor: Color,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onClick)
                    .padding(vertical = 4.dp)
                else Modifier
            ),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = Slate50
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Slate400
            )
        }
    }
}
