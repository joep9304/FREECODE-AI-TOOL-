package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppProject
import com.example.data.TargetPlatform
import com.example.data.UiState
import com.example.ui.FreecodeUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.PlatformBadge
import com.example.ui.theme.Electric400
import com.example.ui.theme.IndigoBorder
import com.example.ui.theme.Navy900
import com.example.ui.theme.Obsidian
import com.example.ui.theme.Rose300
import com.example.ui.theme.Rose400
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate50
import com.example.ui.theme.VioletGlow400
import com.example.ui.theme.VioletGlow500
import com.example.ui.theme.VioletGlow600
import java.text.DateFormat
import java.util.Date

@Composable
fun ProjectsScreen(
    uiState: FreecodeUiState,
    projectsState: UiState<List<AppProject>>,
    onSearchChange: (String) -> Unit,
    onFilterSelect: (TargetPlatform?) -> Unit,
    onNewAppClick: () -> Unit,
    onOpenProject: (AppProject) -> Unit,
    onDownloadProject: (AppProject) -> Unit,
    onDeleteProject: (AppProject) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<AppProject?>(null) }

    pendingDelete?.let { project ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Navy900,
            title = { Text("Delete project?", color = Slate50) },
            text = {
                Text(
                    "\"${project.name}\" and its generated source files will be removed from your account.",
                    color = Slate300
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProject(project)
                        pendingDelete = null
                    }
                ) {
                    Text("Delete", color = Rose400)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = Slate300)
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Project Manager",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Slate50
                            )
                            Text(
                                text = "Your saved Android, iPhone, and Website builds.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate400
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onNewAppClick,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = VioletGlow600),
                            modifier = Modifier.testTag("projects_new_app_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New App")
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Search projects...", color = Slate400) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Slate400) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Obsidian,
                            unfocusedContainerColor = Obsidian,
                            focusedBorderColor = VioletGlow400,
                            unfocusedBorderColor = IndigoBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("projects_search_input")
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterPill(
                            label = "All",
                            selected = uiState.platformFilter == null,
                            onClick = { onFilterSelect(null) }
                        )
                        TargetPlatform.entries.forEach { platform ->
                            FilterPill(
                                label = platform.label,
                                selected = uiState.platformFilter == platform,
                                onClick = { onFilterSelect(platform) }
                            )
                        }
                    }
                }
            }
        }

        when (projectsState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = VioletGlow400)
                    }
                }
            }

            is UiState.Error -> {
                item {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 820.dp)
                    ) {
                        Text(
                            text = projectsState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Rose300
                        )
                    }
                }
            }

            is UiState.Success -> {
                val query = uiState.searchQuery.trim().lowercase()
                val filtered = projectsState.data.filter { project ->
                    val matchesPlatform = uiState.platformFilter == null ||
                        project.platformEnum() == uiState.platformFilter
                    val matchesQuery = query.isEmpty() ||
                        project.name.lowercase().contains(query) ||
                        project.summary.lowercase().contains(query)
                    matchesPlatform && matchesQuery
                }

                if (filtered.isEmpty()) {
                    item {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 820.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = Slate400,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = if (projectsState.data.isEmpty()) "No projects created yet" else "No matching projects",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Slate50
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Create an app from the Build tab to preview, refine, and export it here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Slate400
                                )
                                Spacer(Modifier.height(14.dp))
                                GradientPrimaryButton(
                                    text = "Create New App",
                                    onClick = onNewAppClick
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { project ->
                        ProjectCardItem(
                            project = project,
                            onOpen = { onOpenProject(project) },
                            onDownload = { onDownloadProject(project) },
                            onDelete = { pendingDelete = project },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 820.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) VioletGlow500.copy(alpha = 0.25f) else Navy900,
        border = BorderStroke(1.dp, if (selected) VioletGlow400 else IndigoBorder)
    ) {
        Box(
            modifier = Modifier
                .height(48.dp)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) Slate50 else Slate300
            )
        }
    }
}

@Composable
private fun ProjectCardItem(
    project: AppProject,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateLabel = remember(project.updatedAt, project.createdAt) {
        val ts = project.updatedAt ?: project.createdAt
        if (ts != null) DateFormat.getDateInstance(DateFormat.MEDIUM).format(ts.toDate())
        else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date())
    }

    GlassCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlatformBadge(platform = project.platformEnum())
            Text(
                text = dateLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Slate400
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = project.name,
            style = MaterialTheme.typography.titleLarge,
            color = Slate50,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = project.summary.ifBlank { project.prompt },
            style = MaterialTheme.typography.bodySmall,
            color = Slate300,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onOpen,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VioletGlow600),
                modifier = Modifier.weight(1f)
            ) {
                Text("Open & Preview")
            }
            OutlinedButton(
                onClick = onDownload,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Electric400.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Export ${project.name}",
                    tint = Electric400,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete ${project.name}",
                    tint = Rose400,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
