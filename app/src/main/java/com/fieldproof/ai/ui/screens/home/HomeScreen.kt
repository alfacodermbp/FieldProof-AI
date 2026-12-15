package com.fieldproof.ai.ui.screens.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fieldproof.ai.di.AppContainer
import com.fieldproof.ai.domain.model.*
import com.fieldproof.ai.ui.components.*
import com.fieldproof.ai.ui.theme.*
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    onNewInspection: (String) -> Unit,
    onResumeInspection: (String) -> Unit,
    onOpenReport: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSop: () -> Unit,
    onOpenDevLab: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val vm: HomeViewModel = viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(c: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return HomeViewModel(
                    container.inspectionRepository,
                    container.aiEngineRepository,
                    container.connectivityMonitor.isOnline
                ) as T
            }
        }
    )
    val error by vm.creationError.collectAsStateWithLifecycle()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val animationsEnabled = LocalMotionEnabled.current

    Scaffold(
        containerColor = Background,
        bottomBar = {
            HomeBottomBar(
                onHistory = onOpenHistory,
                onSop = onOpenSop,
                onSettings = onOpenSettings
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().drawWithCache {
                        val light = Brush.radialGradient(
                            listOf(Success.copy(.21f), Color.Transparent),
                            Offset(size.width * .82f, size.height * .42f), size.width * .62f
                        )
                        val grid = Success.copy(.075f)
                        val step = 26.dp.toPx()
                        onDrawBehind {
                            drawRect(light)
                            for (i in 0..(size.width / step).toInt()) {
                                drawLine(grid, Offset(i * step, 0f), Offset(i * step, size.height))
                            }
                            for (i in 0..(size.height / step).toInt()) {
                                drawLine(grid, Offset(0f, i * step), Offset(size.width, i * step))
                            }
                        }
                    }.padding(horizontal = 20.dp, vertical = 22.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.VerifiedUser, null, tint = Accent, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(9.dp))
                        Text("FIELDPROOF AI", fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                            style = MaterialTheme.typography.titleMedium, color = OnBackground)
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("See.\nVerify.", style = MaterialTheme.typography.displayLarge,
                                fontWeight = FontWeight.Bold, color = OnBackground)
                            Text("Act.", style = MaterialTheme.typography.displayLarge,
                                fontWeight = FontWeight.Bold, color = Accent)
                        }
                        IntelligenceCubeCore(animationsEnabled, Modifier.fillMaxWidth(.45f).aspectRatio(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Intelligent inspections. Verifiable evidence.",
                        style = MaterialTheme.typography.bodyMedium, color = OnSurface)
                }
            }

            item {
                FlowRow(
                    Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val engineLabel = when (state.engineStatus) {
                        EngineStatus.Ready -> "Local LLM ready"
                        is EngineStatus.Loading -> "Engine loading…"
                        is EngineStatus.Error -> "Rules-only (LLM error)"
                        else -> "Rules-only mode"
                    }
                    StatusChip(label = engineLabel, isActive = state.engineStatus == EngineStatus.Ready)
                    StatusChip(
                        label = if (state.isOnline) "Online / Offline-ready" else "Offline mode",
                        isActive = !state.isOnline
                    )
                }

            }

            // Active inspection banner
            error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
            if (state.activeInspection != null) {
                item {
                    val active = state.activeInspection!!
                    ActiveInspectionBanner(
                        inspection = active,
                        onResume = {
                            if (active.manifestId.isNullOrBlank()) {
                                onNewInspection(active.id)
                            } else {
                                onResumeInspection(active.id)
                            }
                        }
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }

            // New inspection CTA
            item {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    FieldProofActionButton(
                        text = "New Inspection",
                        onClick = { vm.startNewInspection(onNewInspection) },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Outlined.Add, null, modifier = Modifier.size(20.dp)) }
                    )
                }
                Spacer(Modifier.height(24.dp))
            }

            // Quick actions
            item {
                Text(
                    "QUICK ACCESS",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickActionCard(Icons.Outlined.History, "History", onClick = onOpenHistory, Modifier.weight(1f))
                    QuickActionCard(Icons.AutoMirrored.Outlined.MenuBook, "SOPs", onClick = onOpenSop, Modifier.weight(1f))
                    QuickActionCard(Icons.Outlined.Science, "Dev Lab", onClick = onOpenDevLab, Modifier.weight(1f))
                }
                Spacer(Modifier.height(24.dp))
            }

            // Recent inspections
            item {
                Text(
                    "RECENT ACTIVITY",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(12.dp))
            }

            if (state.recentInspections.isEmpty()) {
                item {
                    Box(Modifier.padding(horizontal = 20.dp)) {
                        EmptyState(
                            icon = { Icon(Icons.AutoMirrored.Outlined.Assignment, null, Modifier.size(40.dp)) },
                            headline = "No inspections yet",
                            subtext = "Start your first inspection to see it here."
                        )
                    }
                }
            } else {
                items(state.recentInspections) { inspection ->
                    InspectionRow(
                        inspection = inspection,
                        onClick = {
                            if (inspection.status != InspectionStatus.IN_PROGRESS) {
                                onOpenReport(inspection.id)
                            } else if (inspection.manifestId.isNullOrBlank()) {
                                onNewInspection(inspection.id)
                            } else {
                                onResumeInspection(inspection.id)
                            }
                        }
                    )
                    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 20.dp))
                }
            }
        }
    }
}

@Composable
private fun ActiveInspectionBanner(inspection: Inspection, onResume: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceElevated,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(Warning, CircleShape)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("In progress", style = MaterialTheme.typography.labelSmall, color = Warning)
                Text(inspection.name, style = MaterialTheme.typography.titleMedium, color = OnBackground)
            }
            SecondaryButton("Resume", onClick = onResume)
        }
    }
}

@Composable
private fun QuickActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Surface,
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = OnSurface)
        }
    }
}

@Composable
private fun InspectionRow(inspection: Inspection, onClick: () -> Unit) {
    val formatter = DateTimeFormatter.ofPattern("dd MMM").withZone(ZoneId.systemDefault())
    val statusColor = when (inspection.status) {
        InspectionStatus.IN_PROGRESS -> Warning
        InspectionStatus.COMPLETE    -> Accent
        InspectionStatus.FLAGGED     -> Critical
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).background(statusColor, CircleShape))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(inspection.name, style = MaterialTheme.typography.bodyMedium, color = OnBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatter.format(inspection.updatedAt), style = MaterialTheme.typography.labelSmall, color = OnSurface)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = OnSurface, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun HomeBottomBar(
    onHistory: () -> Unit,
    onSop: () -> Unit,
    onSettings: () -> Unit
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun select(destination: () -> Unit) {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        destination()
    }
    Surface(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(34.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        color = Surface
    ) {
        NavigationBar(containerColor = Surface, windowInsets = WindowInsets(0)) {
            NavigationBarItem(
                selected = true,
                onClick = {},
                icon = { Icon(Icons.Outlined.Home, null, Modifier.size(27.dp)) },
                label = { Text("Home") },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Accent,
                    selectedTextColor = Accent,
                    indicatorColor = Accent.copy(.14f)
                )
            )
            NavigationBarItem(
                selected = false,
                onClick = { select(onHistory) },
                icon = { Icon(Icons.Outlined.History, null) },
                label = { Text("History") }
            )
            NavigationBarItem(
                selected = false,
                onClick = { select(onSop) },
                icon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null) },
                label = { Text("SOPs") }
            )
            NavigationBarItem(
                selected = false,
                onClick = { select(onSettings) },
                icon = { Icon(Icons.Outlined.Settings, null) },
                label = { Text("Settings") }
            )
        }
    }
}
