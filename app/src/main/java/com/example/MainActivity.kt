package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Preview
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.configureAppCheck
import com.example.core.performSignOut
import com.example.data.AiEnginePreferences
import com.example.data.AiGeneratorRepository
import com.example.data.ProjectRepository
import com.example.data.UiState
import com.example.ui.AppTab
import com.example.ui.FreecodeViewModel
import com.example.ui.components.BrandLogoMark
import com.example.ui.components.ObsidianAtmosphere
import com.example.ui.components.StatusDotPill
import com.example.ui.screens.AiSettingsSheet
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BuilderWorkspaceScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExportsScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.theme.Electric400
import com.example.ui.theme.FreecodeAiTheme
import com.example.ui.theme.IndigoBorder
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate50
import com.example.ui.theme.VioletGlow400
import com.example.ui.theme.VioletGlow500
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            FreecodeAiTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedStudio(currentUserId = user.uid)
        }
    }
}

@Composable
private fun AuthenticatedStudio(currentUserId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: FreecodeViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                FreecodeViewModel(
                    projectRepository = ProjectRepository(db),
                    aiRepository = AiGeneratorRepository(),
                    aiPreferences = AiEnginePreferences(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.transientMessage) {
        val msg = uiState.transientMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearTransientMessage()
        }
    }

    BackHandler(enabled = uiState.selectedTab != AppTab.DASHBOARD) {
        viewModel.selectTab(AppTab.DASHBOARD)
    }

    val activeProject = remember(uiState.activeProjectId, projectsState) {
        val list = (projectsState as? UiState.Success)?.data.orEmpty()
        list.firstOrNull { it.id == uiState.activeProjectId }
    }

    if (uiState.showAiSettings) {
        AiSettingsSheet(
            currentConfig = uiState.aiConfig,
            isTesting = uiState.isTestingConnection,
            onDismiss = { viewModel.setAiSettingsVisible(false) },
            onSave = { viewModel.saveAiConfig(it) }
        )
    }

    ObsidianAtmosphere {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 840.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = {
                    SnackbarHost(hostState = snackbarHostState) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = Navy800,
                            contentColor = Slate50
                        )
                    }
                },
                topBar = {
                    StudioTopBar(
                        aiBadge = uiState.aiConfig.shortBadge(),
                        aiReady = uiState.aiConfig.isConfigured(),
                        onAiSettingsClick = { viewModel.setAiSettingsVisible(true) },
                        onSignOutClick = {
                            performSignOut(
                                credentialManager = credentialManager,
                                scope = scope
                            )
                        },
                        onBrandClick = { viewModel.selectTab(AppTab.DASHBOARD) }
                    )
                },
                bottomBar = {
                    if (!useRail) {
                        StudioBottomBar(
                            selectedTab = uiState.selectedTab,
                            onSelectTab = { viewModel.selectTab(it) }
                        )
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        StudioNavRail(
                            selectedTab = uiState.selectedTab,
                            onSelectTab = { viewModel.selectTab(it) }
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (uiState.selectedTab) {
                            AppTab.DASHBOARD -> DashboardScreen(
                                uiState = uiState,
                                projectsState = projectsState,
                                onPromptChange = viewModel::updatePrompt,
                                onPlatformSelect = viewModel::selectPlatform,
                                onBuildClick = viewModel::buildMyApp,
                                onDismissError = viewModel::dismissGenerationError,
                                onOpenAiSettings = { viewModel.setAiSettingsVisible(true) },
                                onOpenProject = { viewModel.openProject(it, AppTab.BUILDER) },
                                onDownloadProject = { viewModel.openProject(it, AppTab.EXPORTS) },
                                onViewAllProjects = { viewModel.selectTab(AppTab.PROJECTS) }
                            )

                            AppTab.BUILDER -> BuilderWorkspaceScreen(
                                uiState = uiState,
                                activeProject = activeProject,
                                onSelectPane = viewModel::selectBuilderPane,
                                onSelectViewport = viewModel::selectViewport,
                                onSelectFile = viewModel::selectSourceFile,
                                onChatInputChange = viewModel::updateChatInput,
                                onSendChat = viewModel::sendChatRefinement,
                                onDownloadClick = { viewModel.selectTab(AppTab.EXPORTS) },
                                onGoToDashboard = { viewModel.selectTab(AppTab.DASHBOARD) }
                            )

                            AppTab.PROJECTS -> ProjectsScreen(
                                uiState = uiState,
                                projectsState = projectsState,
                                onSearchChange = viewModel::updateSearchQuery,
                                onFilterSelect = viewModel::selectPlatformFilter,
                                onNewAppClick = { viewModel.selectTab(AppTab.DASHBOARD) },
                                onOpenProject = { viewModel.openProject(it, AppTab.BUILDER) },
                                onDownloadProject = { viewModel.openProject(it, AppTab.EXPORTS) },
                                onDeleteProject = viewModel::deleteProject
                            )

                            AppTab.EXPORTS -> ExportsScreen(
                                uiState = uiState,
                                activeProject = activeProject,
                                onExportZip = viewModel::exportProjectZip,
                                onBuildAndroidBinary = viewModel::buildAndroidBinary,
                                onPreviewApp = { viewModel.selectTab(AppTab.BUILDER) },
                                onBuildAgain = {
                                    viewModel.resetApkBuildState()
                                    viewModel.selectTab(AppTab.DASHBOARD)
                                },
                                onOpenAiSettings = { viewModel.setAiSettingsVisible(true) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioTopBar(
    aiBadge: String,
    aiReady: Boolean,
    onAiSettingsClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onBrandClick: () -> Unit
) {
    Surface(
        color = Navy950.copy(alpha = 0.88f),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets(top = 0))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onBrandClick,
                        modifier = Modifier.testTag("brand_logo_button")
                    ) {
                        BrandLogoMark()
                    }
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "FREECODE ",
                                style = MaterialTheme.typography.titleMedium,
                                color = Slate50
                            )
                            Text(
                                text = "AI",
                                style = MaterialTheme.typography.titleMedium,
                                color = Electric400
                            )
                        }
                        Text(
                            text = "OPEN APP STUDIO",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate400
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDotPill(
                        label = aiBadge,
                        active = aiReady,
                        onClick = onAiSettingsClick,
                        testTag = "open_ai_settings_button"
                    )
                    IconButton(
                        onClick = onSignOutClick,
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = "Sign out",
                            tint = Slate300,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = IndigoBorder.copy(alpha = 0.55f), thickness = 1.dp)
        }
    }
}

private fun AppTab.icons(): Pair<ImageVector, ImageVector> = when (this) {
    AppTab.DASHBOARD -> Icons.Rounded.AutoAwesome to Icons.Outlined.AutoAwesome
    AppTab.BUILDER -> Icons.Rounded.Preview to Icons.Outlined.Preview
    AppTab.PROJECTS -> Icons.Rounded.Folder to Icons.Outlined.Folder
    AppTab.EXPORTS -> Icons.Rounded.Download to Icons.Outlined.Download
}

@Composable
private fun StudioBottomBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    Surface(color = Navy950.copy(alpha = 0.94f)) {
        Column {
            HorizontalDivider(color = IndigoBorder.copy(alpha = 0.55f), thickness = 1.dp)
            NavigationBar(
                containerColor = Color.Transparent,
                contentColor = Slate50
            ) {
                AppTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val (filledIcon, outlinedIcon) = tab.icons()
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        icon = {
                            Icon(
                                imageVector = if (selected) filledIcon else outlinedIcon,
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = VioletGlow400,
                            selectedTextColor = Slate50,
                            indicatorColor = VioletGlow500.copy(alpha = 0.2f),
                            unselectedIconColor = Slate400,
                            unselectedTextColor = Slate400
                        ),
                        modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioNavRail(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    NavigationRail(
        containerColor = Navy900.copy(alpha = 0.9f),
        contentColor = Slate50
    ) {
        AppTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val (filledIcon, outlinedIcon) = tab.icons()
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    Icon(
                        imageVector = if (selected) filledIcon else outlinedIcon,
                        contentDescription = tab.label
                    )
                },
                label = { Text(tab.label) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = VioletGlow400,
                    selectedTextColor = Slate50,
                    indicatorColor = VioletGlow500.copy(alpha = 0.2f),
                    unselectedIconColor = Slate400,
                    unselectedTextColor = Slate400
                ),
                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
            )
        }
    }
}
