package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ApkBuildPhase
import com.example.data.ApkBuildStage
import com.example.data.ApkBuildState
import com.example.data.GenerationProgress
import com.example.data.GenerationStageStatus
import com.example.data.TargetPlatform
import com.example.ui.theme.Amber300
import com.example.ui.theme.Amber400
import com.example.ui.theme.Amber950
import com.example.ui.theme.Electric300
import com.example.ui.theme.Electric400
import com.example.ui.theme.Electric500
import com.example.ui.theme.Emerald300
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald950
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
import com.example.ui.theme.VioletGlow400
import com.example.ui.theme.VioletGlow500
import com.example.ui.theme.VioletGlow600

@Composable
fun ObsidianAtmosphere(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Obsidian)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Obsidian, Navy950, Obsidian)
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VioletGlow500.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(w * 0.12f, h * 0.08f),
                    radius = w * 0.72f
                ),
                center = Offset(w * 0.12f, h * 0.08f),
                radius = w * 0.72f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Electric500.copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(w * 0.88f, h * 0.24f),
                    radius = w * 0.68f
                ),
                center = Offset(w * 0.88f, h * 0.24f),
                radius = w * 0.68f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Electric400.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.92f),
                    radius = w * 0.65f
                ),
                center = Offset(w * 0.5f, h * 0.92f),
                radius = w * 0.65f
            )
        }
        content()
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = IndigoBorder.copy(alpha = 0.75f),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = Navy900.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Navy800.copy(alpha = 0.55f),
                            Navy950.copy(alpha = 0.92f)
                        )
                    )
                )
                .padding(16.dp),
            content = content
        )
    }
}

@Composable
fun BrandLogoMark(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(VioletGlow500, Electric500, Electric400)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "FC",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = Slate50
        )
    }
}

@Composable
fun GradientPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    testTag: String? = null
) {
    val brush = if (enabled) {
        Brush.horizontalGradient(colors = listOf(VioletGlow600, VioletGlow500, Electric500))
    } else {
        Brush.horizontalGradient(colors = listOf(Navy800, Navy800))
    }
    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(brush)
            .clickable(enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Slate50,
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(10.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (enabled) Slate50 else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (enabled) Slate50 else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun FreePolicyBanner(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Emerald950.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, Emerald400.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Free access",
                tint = Emerald400,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Free access: no subscriptions, no credits, and real ZIP source exports.",
                style = MaterialTheme.typography.bodySmall,
                color = Emerald300
            )
        }
    }
}

@Composable
fun StatusDotPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val dotColor = if (active) Emerald400 else VioletGlow400
    Surface(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = Navy900.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, VioletGlow500.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

fun TargetPlatform.iconVector(): ImageVector = when (this) {
    TargetPlatform.ANDROID -> Icons.Rounded.Android
    TargetPlatform.IOS -> Icons.Rounded.PhoneIphone
    TargetPlatform.WEBSITE -> Icons.Outlined.Language
}

@Composable
fun PlatformBadge(
    platform: TargetPlatform,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Electric500.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, Electric400.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = platform.iconVector(),
                contentDescription = platform.label,
                tint = Electric400,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = platform.shortLabel.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = Electric400
            )
        }
    }
}

@Composable
fun GenerationProgressCard(
    progress: GenerationProgress?,
    fallbackStatus: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("generation_progress_card"),
        shape = RoundedCornerShape(14.dp),
        color = Navy950,
        border = BorderStroke(1.dp, Electric400.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (progress == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = VioletGlow400,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = fallbackStatus.ifBlank { "Preparing multi-stage generation..." },
                        style = MaterialTheme.typography.bodySmall,
                        color = Electric300
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = progress.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate50,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Stage ${progress.currentStage}/${progress.totalStages}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Electric300
                    )
                }

                LinearProgressIndicator(
                    progress = { progress.progressFraction.coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = VioletGlow400,
                    trackColor = Navy800,
                    strokeCap = StrokeCap.Round
                )

                Text(
                    text = "${progress.stageLabel}: ${progress.detail}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Electric300,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (progress.steps.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        progress.steps.forEach { step ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                when (step.status) {
                                    GenerationStageStatus.DONE -> Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Completed",
                                        tint = Emerald400,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    GenerationStageStatus.ACTIVE -> CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = VioletGlow400,
                                        strokeWidth = 2.dp
                                    )
                                    GenerationStageStatus.CONTINUING -> Icon(
                                        imageVector = Icons.Rounded.Autorenew,
                                        contentDescription = "Auto-continuing",
                                        tint = Electric400,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    GenerationStageStatus.RETRYING -> Icon(
                                        imageVector = Icons.Rounded.Replay,
                                        contentDescription = "Retrying",
                                        tint = Amber400,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    GenerationStageStatus.FAILED -> Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = "Failed",
                                        tint = Rose400,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    GenerationStageStatus.PENDING -> Icon(
                                        imageVector = Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = "Pending",
                                        tint = Slate400.copy(alpha = 0.6f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = step.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (step.status == GenerationStageStatus.ACTIVE ||
                                            step.status == GenerationStageStatus.CONTINUING ||
                                            step.status == GenerationStageStatus.RETRYING
                                        ) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = when (step.status) {
                                        GenerationStageStatus.DONE -> Emerald300
                                        GenerationStageStatus.ACTIVE, GenerationStageStatus.CONTINUING -> Slate50
                                        GenerationStageStatus.RETRYING -> Amber400
                                        GenerationStageStatus.FAILED -> Rose400
                                        GenerationStageStatus.PENDING -> Slate400
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (step.detail.isNotBlank() && step.status == GenerationStageStatus.DONE) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = step.detail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Slate300,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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

@Composable
fun ApkBuildProgressCard(
    buildState: ApkBuildState,
    onRetry: () -> Unit,
    onConfigureRunner: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (buildState.phase == ApkBuildPhase.IDLE) return

    val borderColor = when (buildState.phase) {
        ApkBuildPhase.SUCCEEDED -> Emerald400.copy(alpha = 0.55f)
        ApkBuildPhase.FAILED -> Rose400.copy(alpha = 0.55f)
        ApkBuildPhase.UNAVAILABLE -> Amber400.copy(alpha = 0.55f)
        else -> Electric400.copy(alpha = 0.55f)
    }

    val containerColor = when (buildState.phase) {
        ApkBuildPhase.SUCCEEDED -> Emerald950.copy(alpha = 0.65f)
        ApkBuildPhase.FAILED -> Rose950.copy(alpha = 0.72f)
        ApkBuildPhase.UNAVAILABLE -> Amber950.copy(alpha = 0.65f)
        else -> Navy950
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("apk_build_progress_card"),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (buildState.phase) {
                        ApkBuildPhase.BUILDING -> "Compiling ${buildState.buildFormat.label}..."
                        ApkBuildPhase.SUCCEEDED -> "Build completed"
                        ApkBuildPhase.FAILED -> "APK build failed"
                        ApkBuildPhase.UNAVAILABLE -> "Android SDK Build Runner Required"
                        ApkBuildPhase.IDLE -> ""
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = when (buildState.phase) {
                        ApkBuildPhase.SUCCEEDED -> Emerald300
                        ApkBuildPhase.FAILED -> Rose300
                        ApkBuildPhase.UNAVAILABLE -> Amber300
                        else -> Slate50
                    }
                )
                if (buildState.phase == ApkBuildPhase.BUILDING && buildState.currentStage != null) {
                    Text(
                        text = "Step ${buildState.currentStage.stepNumber}/${ApkBuildStage.entries.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Electric300
                    )
                }
            }

            if (buildState.phase == ApkBuildPhase.BUILDING || buildState.phase == ApkBuildPhase.SUCCEEDED || buildState.phase == ApkBuildPhase.FAILED) {
                LinearProgressIndicator(
                    progress = { buildState.progressFraction.coerceIn(0.06f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = when (buildState.phase) {
                        ApkBuildPhase.SUCCEEDED -> Emerald400
                        ApkBuildPhase.FAILED -> Rose400
                        else -> VioletGlow400
                    },
                    trackColor = Navy800,
                    strokeCap = StrokeCap.Round
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ApkBuildStage.entries.forEach { stage ->
                        val isDone = stage in buildState.completedStages ||
                            buildState.phase == ApkBuildPhase.SUCCEEDED
                        val isFailed = buildState.phase == ApkBuildPhase.FAILED &&
                            buildState.currentStage == stage
                        val isActive = buildState.phase == ApkBuildPhase.BUILDING &&
                            buildState.currentStage == stage

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            when {
                                isDone -> Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "${stage.label} completed",
                                    tint = Emerald400,
                                    modifier = Modifier.size(16.dp)
                                )
                                isFailed -> Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = "${stage.label} failed",
                                    tint = Rose400,
                                    modifier = Modifier.size(16.dp)
                                )
                                isActive -> CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    color = VioletGlow400,
                                    strokeWidth = 2.dp
                                )
                                else -> Icon(
                                    imageVector = Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = "${stage.label} pending",
                                    tint = Slate400.copy(alpha = 0.55f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stage.label,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (isActive || isDone || isFailed) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = when {
                                    isDone -> Emerald300
                                    isFailed -> Rose300
                                    isActive -> Slate50
                                    else -> Slate400
                                }
                            )
                        }
                    }
                }
            }

            if (buildState.stageDetail.isNotBlank() && buildState.phase == ApkBuildPhase.BUILDING) {
                Text(
                    text = buildState.stageDetail,
                    style = MaterialTheme.typography.labelSmall,
                    color = Electric300,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (buildState.phase == ApkBuildPhase.SUCCEEDED && !buildState.savedFileName.isNullOrBlank()) {
                val mb = buildState.savedBytes?.let {
                    String.format(java.util.Locale.US, "%.2f MB", it / (1024.0 * 1024.0))
                }.orEmpty()
                Text(
                    text = "Saved genuine signed package: ${buildState.savedFileName} ${if (mb.isNotBlank()) "($mb)" else ""}. Open it from your phone's Files or Downloads app to install.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Emerald300
                )
            }

            if (!buildState.errorMessage.isNullOrBlank() &&
                (buildState.phase == ApkBuildPhase.FAILED || buildState.phase == ApkBuildPhase.UNAVAILABLE)
            ) {
                Text(
                    text = buildState.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (buildState.phase == ApkBuildPhase.FAILED) Rose300 else Amber300
                )
            }

            if (buildState.phase == ApkBuildPhase.FAILED) {
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VioletGlow600, contentColor = Slate50),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("retry_apk_build_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Retry APK Build")
                }
            } else if (buildState.phase == ApkBuildPhase.UNAVAILABLE) {
                OutlinedButton(
                    onClick = onConfigureRunner,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Amber400.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("configure_runner_from_card_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = Amber300,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Configure Build Server", color = Amber300)
                }
            }
        }
    }
}
