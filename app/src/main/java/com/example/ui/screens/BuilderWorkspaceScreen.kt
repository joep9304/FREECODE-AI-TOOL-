package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.AndroidProjectGenerator
import com.example.data.AppProject
import com.example.data.PreviewViewport
import com.example.data.ProjectScaffold
import com.example.data.TargetPlatform
import com.example.ui.BuilderPaneTab
import com.example.ui.FreecodeUiState
import com.example.ui.components.GenerationProgressCard
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.PlatformBadge
import com.example.ui.theme.Electric300
import com.example.ui.theme.Electric400
import com.example.ui.theme.IndigoBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.Navy700
import com.example.ui.theme.Navy850
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950
import com.example.ui.theme.Obsidian
import com.example.ui.theme.Rose300
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate50
import com.example.ui.theme.VioletGlow400
import com.example.ui.theme.VioletGlow500
import com.example.ui.theme.VioletGlow600

private val CHAT_SUGGESTIONS = listOf(
    "Add a search bar",
    "Improve mobile spacing",
    "Add dark/light toggle",
    "Add clear all button"
)

@Composable
fun BuilderWorkspaceScreen(
    uiState: FreecodeUiState,
    activeProject: AppProject?,
    onSelectPane: (BuilderPaneTab) -> Unit,
    onSelectViewport: (PreviewViewport) -> Unit,
    onSelectFile: (String) -> Unit,
    onChatInputChange: (String) -> Unit,
    onSendChat: (AppProject) -> Unit,
    onDownloadClick: () -> Unit,
    onGoToDashboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (activeProject == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RocketLaunch,
                        contentDescription = null,
                        tint = VioletGlow400,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "No app loaded in preview",
                        style = MaterialTheme.typography.titleLarge,
                        color = Slate50
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Build an app from the dashboard or open one from Projects to preview, refine with AI chat, and inspect source code.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate400
                    )
                    Spacer(Modifier.height(18.dp))
                    GradientPrimaryButton(
                        text = "Build My First App",
                        onClick = onGoToDashboard,
                        testTag = "empty_preview_build_button"
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Active Project Header
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Navy900.copy(alpha = 0.9f),
            border = BorderStroke(1.dp, IndigoBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = activeProject.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = Slate50,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        PlatformBadge(platform = activeProject.platformEnum())
                    }
                    Text(
                        text = activeProject.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate400,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onDownloadClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VioletGlow600),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("workspace_download_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = if (activeProject.platformEnum() == TargetPlatform.ANDROID) "Download APK" else "Export",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (activeProject.platformEnum() == TargetPlatform.ANDROID) "Get APK" else "Export",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val isWide = maxWidth >= 820.dp
            if (isWide) {
                // Canonical Tablet/Expanded split layout
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AiChatPanel(
                        project = activeProject,
                        uiState = uiState,
                        onChatInputChange = onChatInputChange,
                        onSendChat = { onSendChat(activeProject) },
                        modifier = Modifier
                            .weight(0.38f)
                            .fillMaxSize()
                    )
                    Column(
                        modifier = Modifier
                            .weight(0.62f)
                            .fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaneSwitchChip(
                                label = "Live Preview",
                                selected = uiState.builderPaneTab != BuilderPaneTab.CODE,
                                onClick = { onSelectPane(BuilderPaneTab.PREVIEW) },
                                modifier = Modifier.testTag("tab_preview_wide")
                            )
                            PaneSwitchChip(
                                label = "Source Code",
                                selected = uiState.builderPaneTab == BuilderPaneTab.CODE,
                                onClick = { onSelectPane(BuilderPaneTab.CODE) },
                                modifier = Modifier.testTag("tab_code_wide")
                            )
                        }
                        if (uiState.builderPaneTab == BuilderPaneTab.CODE) {
                            SourceCodePanel(
                                project = activeProject,
                                selectedFile = uiState.selectedFileName,
                                onSelectFile = onSelectFile,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            LivePreviewPanel(
                                project = activeProject,
                                viewport = uiState.activeViewport,
                                onSelectViewport = onSelectViewport,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else {
                // Phone layout: crisp 3-tab segmented switcher
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BuilderPaneTab.entries.forEach { tab ->
                            PaneSwitchChip(
                                label = tab.label,
                                selected = uiState.builderPaneTab == tab,
                                onClick = { onSelectPane(tab) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("builder_tab_${tab.name.lowercase()}")
                            )
                        }
                    }

                    when (uiState.builderPaneTab) {
                        BuilderPaneTab.PREVIEW -> LivePreviewPanel(
                            project = activeProject,
                            viewport = uiState.activeViewport,
                            onSelectViewport = onSelectViewport,
                            modifier = Modifier.weight(1f)
                        )

                        BuilderPaneTab.CHAT -> AiChatPanel(
                            project = activeProject,
                            uiState = uiState,
                            onChatInputChange = onChatInputChange,
                            onSendChat = { onSendChat(activeProject) },
                            modifier = Modifier.weight(1f)
                        )

                        BuilderPaneTab.CODE -> SourceCodePanel(
                            project = activeProject,
                            selectedFile = uiState.selectedFileName,
                            onSelectFile = onSelectFile,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaneSwitchChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) VioletGlow500.copy(alpha = 0.25f) else Navy900,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) VioletGlow400 else IndigoBorder
        )
    ) {
        Box(
            modifier = Modifier
                .height(48.dp)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) Slate50 else Slate300,
                maxLines = 1
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LivePreviewPanel(
    project: AppProject,
    viewport: PreviewViewport,
    onSelectViewport: (PreviewViewport) -> Unit,
    modifier: Modifier = Modifier
) {
    val combinedHtml = remember(project.id, project.indexHtml, project.stylesCss, project.appJs) {
        ProjectScaffold.buildCombinedPreviewHtml(project)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Navy950,
        border = BorderStroke(1.dp, IndigoBorder)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Viewport switcher bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Navy900)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhoneAndroid,
                    contentDescription = "Viewport",
                    tint = Electric400,
                    modifier = Modifier.size(16.dp)
                )
                PreviewViewport.entries.forEach { vp ->
                    val active = vp == viewport
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectViewport(vp) }
                            .testTag("viewport_${vp.name.lowercase()}"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) Electric400.copy(alpha = 0.2f) else Color.Transparent,
                        border = BorderStroke(1.dp, if (active) Electric400 else IndigoBorder)
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = vp.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) Slate50 else Slate400
                            )
                        }
                    }
                }
            }

            // Sandboxed device frame preview
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Obsidian)
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                val frameModifier = when {
                    viewport.widthDp != null && viewport.heightDp != null -> Modifier
                        .width(viewport.widthDp.dp)
                        .height(viewport.heightDp.dp)
                        .clip(RoundedCornerShape(if (viewport == PreviewViewport.IPHONE) 28.dp else 18.dp))
                    else -> Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                }

                Surface(
                    modifier = frameModifier,
                    shape = RoundedCornerShape(if (viewport == PreviewViewport.IPHONE) 28.dp else 18.dp),
                    color = Color.White,
                    border = BorderStroke(
                        width = if (viewport == PreviewViewport.DESKTOP) 1.dp else 4.dp,
                        color = Navy700
                    )
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                webChromeClient = WebChromeClient()
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val url = request?.url?.toString().orEmpty()
                                        // Keep navigation locked inside the preview sandbox origin
                                        return !url.startsWith("https://preview.freecode.local/") &&
                                            url != "about:blank"
                                    }
                                }
                                loadDataWithBaseURL(
                                    "https://preview.freecode.local/",
                                    combinedHtml,
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                                tag = combinedHtml
                            }
                        },
                        update = { webView ->
                            if (webView.tag != combinedHtml) {
                                webView.loadDataWithBaseURL(
                                    "https://preview.freecode.local/",
                                    combinedHtml,
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                                webView.tag = combinedHtml
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AiChatPanel(
    project: AppProject,
    uiState: FreecodeUiState,
    onChatInputChange: (String) -> Unit,
    onSendChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val entries = project.chatEntries()
    val listState = rememberLazyListState()

    LaunchedEffect(entries.size, uiState.isChatSending) {
        if (entries.isNotEmpty()) {
            listState.animateScrollToItem(entries.size - 1)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Navy950,
        border = BorderStroke(1.dp, IndigoBorder)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Navy900)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "AI Chat Assistant",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate50
                    )
                    Text(
                        text = "Refine & add features live",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate400
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Navy850,
                    border = BorderStroke(1.dp, IndigoBorder)
                ) {
                    Text(
                        text = uiState.aiConfig.shortBadge(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Electric300,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (entries.isEmpty()) {
                    item {
                        Text(
                            text = "Ask AI to add a feature, tweak colors, or refine layouts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate400
                        )
                    }
                }
                items(entries) { entry ->
                    val isUser = entry.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isUser) VioletGlow600.copy(alpha = 0.35f) else Navy900,
                            border = BorderStroke(
                                1.dp,
                                if (isUser) VioletGlow400.copy(alpha = 0.55f) else IndigoBorder
                            ),
                            modifier = Modifier.padding(
                                start = if (isUser) 32.dp else 0.dp,
                                end = if (isUser) 0.dp else 32.dp
                            )
                        ) {
                            Text(
                                text = entry.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isUser) Slate50 else Slate200,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                if (uiState.isChatSending) {
                    item {
                        GenerationProgressCard(
                            progress = uiState.generationProgress,
                            fallbackStatus = uiState.generationStatus.ifBlank { "Updating source files..." },
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }

            if (uiState.chatError != null) {
                Text(
                    text = uiState.chatError,
                    style = MaterialTheme.typography.bodySmall,
                    color = Rose300,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CHAT_SUGGESTIONS.forEach { hint ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Navy900,
                        border = BorderStroke(1.dp, IndigoBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !uiState.isChatSending) {
                                onChatInputChange(hint)
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate300
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.chatInput,
                    onValueChange = onChatInputChange,
                    placeholder = { Text("Ask AI to edit this app...", color = Slate400) },
                    singleLine = true,
                    enabled = !uiState.isChatSending,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Obsidian,
                        unfocusedContainerColor = Obsidian,
                        focusedBorderColor = VioletGlow400,
                        unfocusedBorderColor = IndigoBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_refinement_input")
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (uiState.isChatSending || uiState.chatInput.isBlank()) Navy850 else VioletGlow600
                ) {
                    IconButton(
                        onClick = onSendChat,
                        enabled = !uiState.isChatSending && uiState.chatInput.isNotBlank(),
                        modifier = Modifier.testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send edit request",
                            tint = Slate50,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceCodePanel(
    project: AppProject,
    selectedFile: String,
    onSelectFile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val files = remember(project) {
        val base = linkedMapOf<String, String>()
        base.putAll(project.filesMap())
        val androidFiles = AndroidProjectGenerator.generate(project).files
        val keyAndroidPaths = listOf(
            "app/src/main/AndroidManifest.xml",
            "app/build.gradle.kts",
            "settings.gradle.kts",
            "app/src/main/res/values/strings.xml"
        )
        keyAndroidPaths.forEach { path ->
            androidFiles[path]?.let { content -> base[path] = content }
        }
        androidFiles.keys.firstOrNull { it.endsWith("MainActivity.kt") }?.let { ktPath ->
            base[ktPath] = androidFiles[ktPath].orEmpty()
        }
        base
    }
    val activeKey = if (files.containsKey(selectedFile)) selectedFile else files.keys.first()
    val content = files[activeKey].orEmpty()
    var copied by remember(activeKey) { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Obsidian,
        border = BorderStroke(1.dp, IndigoBorder)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // File picker strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Navy900)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = "Source files",
                    tint = VioletGlow400,
                    modifier = Modifier.size(16.dp)
                )
                files.keys.forEach { fileName ->
                    val active = fileName == activeKey
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (active) VioletGlow500.copy(alpha = 0.25f) else Color.Transparent,
                        border = BorderStroke(1.dp, if (active) VioletGlow400 else IndigoBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectFile(fileName) }
                    ) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = fileName.substringAfterLast('/'),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Slate50 else Slate400
                            )
                        }
                    }
                }
            }

            // Active filename + copy bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Navy950)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = activeKey,
                    style = MaterialTheme.typography.labelSmall,
                    color = Electric300,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText(activeKey, content))
                            copied = true
                        }
                        .padding(horizontal = 10.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy file contents",
                        tint = Slate300,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (copied) "Copied" else "Copy",
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate200
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text(
                    text = content,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = Electric300
                )
            }
        }
    }
}
