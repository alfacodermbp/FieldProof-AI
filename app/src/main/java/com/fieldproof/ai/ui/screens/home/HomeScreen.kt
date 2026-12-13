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

@Composable
fun HomeScreen(
    container: AppContainer,
    onNewInspection: (String) -> Unit,
    onResumeInspection: (String) -> Unit,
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
    val state by vm.uiState.collectAsStateWithLifecycle()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val metrics by container.aiEngineRepository.getPerformanceMetrics()
        .collectAsStateWithLifecycle(initialValue = PerformanceMetrics(null, null, null, null, null, null, null))
    val animationsEnabled = rememberAnimationsEnabled(settings.reducedMotion, metrics.thermalStatus)

    Scaffold(
        containerColor = Background,
        bottomBar = {
            HomeBottomBar(
                onHistory = onOpenHistory,
                onSop = onOpenSop,
                onDevLab = onOpenDevLab,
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
            // Header with subtle floating 3D intelligence core behind text
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 28.dp)
                ) {
                    IntelligenceCubeCore(
                        animate = animationsEnabled,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(96.dp)
                    )
                    Column(Modifier.align(Alignment.CenterStart)) {
                        Text("FieldProof", style = MaterialTheme.typography.labelSmall, color = Accent)
                        Spacer(Modifier.height(4.dp))
                        Text("Inspection Hub", style = MaterialTheme.typography.headlineMedium, color = OnBackground)
                    }
                }
            }

            // Status chips row
            item {
                Row(
                    Modifier.padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val engineLabel = when (state.engineStatus) {
                        EngineStatus.Ready -> "Local LLM ready"
                        is EngineStatus.Loading -> "Engine loading…"
                        is EngineStatus.Error -> "Rules-only (LLM error)"
                        else -> "Rules-only mode"
                    }
                    StatusChip(label = engineLabel, isActive = state.engineStatus == EngineStatus.Ready)
                    StatusChip(
                        label = if (state.isOnline) "Network available (offline-ready)" else "Offline mode",
                        isActive = !state.isOnline
                    )
                }
                Spacer(Modifier.height(24.dp))
            }

            // Active inspection banner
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
                    AccentButton(
                        text = "New Inspection",
                        onClick = { vm.startNewInspection(onNewInspection) },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Outlined.Add, null, modifier = Modifier.size(20.dp)) }
                    )
                }
                Spacer(Modifier.height(32.dp))
            }

            // Quick actions
            item {
                Text(
                    "Quick access",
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
                Spacer(Modifier.height(32.dp))
            }

            // Recent inspections
            item {
                Text(
                    "Recent activity",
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
                            if (inspection.manifestId.isNullOrBlank()) {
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
            TextButton(onClick = onResume, colors = ButtonDefaults.textButtonColors(contentColor = Accent)) {
                Text("Resume")
            }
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
    onDevLab: () -> Unit,
    onSettings: () -> Unit
) {
    NavigationBar(containerColor = Surface) {
        NavigationBarItem(
            selected = true,
            onClick = {},
            icon = { Icon(Icons.Outlined.Home, null) },
            label = { Text("Home") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Accent,
                selectedTextColor = Accent,
                indicatorColor = SurfaceElevated
            )
        )
        NavigationBarItem(
            selected = false,
            onClick = onHistory,
            icon = { Icon(Icons.Outlined.History, null) },
            label = { Text("History") }
        )
        NavigationBarItem(
            selected = false,
            onClick = onSop,
            icon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null) },
            label = { Text("SOPs") }
        )
        NavigationBarItem(
            selected = false,
            onClick = onSettings,
            icon = { Icon(Icons.Outlined.Settings, null) },
            label = { Text("Settings") }
        )
    }
}
