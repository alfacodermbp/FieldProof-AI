package com.fieldproof.ai.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fieldproof.ai.di.AppContainer
import com.fieldproof.ai.domain.model.AppLanguageMode
import com.fieldproof.ai.domain.model.AppSettings
import com.fieldproof.ai.domain.model.AppThemeMode
import com.fieldproof.ai.domain.repository.AiEngineRepository
import com.fieldproof.ai.domain.repository.SettingsRepository
import com.fieldproof.ai.ui.theme.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val aiEngineRepository: AiEngineRepository
) : ViewModel() {

    val uiState: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun setTheme(t: AppThemeMode) {
        viewModelScope.launch { settingsRepository.setTheme(t) }
    }

    fun setLanguage(l: AppLanguageMode) {
        viewModelScope.launch { settingsRepository.setLanguage(l) }
    }

    fun setReducedMotion(v: Boolean) {
        viewModelScope.launch { settingsRepository.setReducedMotion(v) }
    }

    fun setOfflineOnly(v: Boolean) {
        viewModelScope.launch { settingsRepository.setOfflineOnly(v) }
    }

    fun clearAllLocalData() {
        viewModelScope.launch {
            aiEngineRepository.unloadModel()
            settingsRepository.clearAllLocalData()
            _notice.value = "All local inspections, manifests, evidence files, SOPs, reports, and downloaded weights cleared."
        }
    }

    fun dismissNotice() {
        _notice.value = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: SettingsViewModel = viewModel(factory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(c: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return SettingsViewModel(container.settingsRepository, container.aiEngineRepository) as T
        }
    })
    val state by vm.uiState.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Background,
        topBar = {
            TopAppBar(
                title = { Text("Settings", color = OnBackground) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Back", tint = OnBackground) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
            )
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {

            if (notice != null) {
                item {
                    Surface(color = Accent.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(notice!!, style = MaterialTheme.typography.bodySmall, color = Accent, modifier = Modifier.weight(1f))
                            IconButton(onClick = vm::dismissNotice) {
                                Icon(Icons.Outlined.Close, "Dismiss", tint = Accent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            item { SettingsSectionHeader("Appearance") }

            item {
                SettingsRowDropdown(
                    icon = Icons.Outlined.Palette,
                    label = "Theme",
                    selected = state.theme.name.lowercase().replaceFirstChar { it.uppercase() },
                    options = AppThemeMode.values().map { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                    onSelect = { idx -> vm.setTheme(AppThemeMode.values()[idx]) }
                )
            }

            item {
                SettingsRowToggle(
                    icon = Icons.Outlined.Animation,
                    label = "Reduced motion",
                    checked = state.reducedMotion,
                    onCheckedChange = vm::setReducedMotion
                )
            }

            item { SettingsSectionHeader("Language") }

            item {
                SettingsRowDropdown(
                    icon = Icons.Outlined.Language,
                    label = "Language",
                    selected = if (state.language == AppLanguageMode.HINDI) "Hindi" else "English",
                    options = listOf("English", "Hindi"),
                    onSelect = { idx -> vm.setLanguage(if (idx == 1) AppLanguageMode.HINDI else AppLanguageMode.ENGLISH) }
                )
            }

            item { SettingsSectionHeader("Data & Privacy") }

            item {
                SettingsRowToggle(
                    icon = Icons.Outlined.WifiOff,
                    label = "Offline only (block optional model downloads)",
                    checked = state.offlineOnly,
                    onCheckedChange = vm::setOfflineOnly
                )
            }

            item {
                SettingsRowAction(
                    icon = Icons.Outlined.DeleteForever,
                    label = "Clear all local data",
                    tint = Critical,
                    onClick = { showClearDialog = true }
                )
            }

            item { SettingsSectionHeader("About") }

            item {
                SettingsRowInfo(label = "Version", value = "1.0.0")
            }
            item {
                SettingsRowInfo(label = "Engine Architecture", value = "Room · ML Kit · LiteRT")
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = SurfaceElevated,
            title = { Text("Clear All Local Data?", color = OnBackground) },
            text = {
                Text(
                    "This permanently removes all offline inspections, CSV manifests, private evidence photos, SOP documents, generated reports, and downloaded AI model weights.",
                    color = OnSurface
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    vm.clearAllLocalData()
                }) { Text("Clear Everything", color = Critical) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel", color = OnSurface) }
            }
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 20.dp))
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = Accent,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
    )
}

@Composable
private fun SettingsRowToggle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = OnSurface, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = OnBackground, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = OnAccent, checkedTrackColor = Accent)
        )
    }
    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 20.dp))
}

@Composable
private fun SettingsRowAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color = OnBackground,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = tint)
    }
    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 20.dp))
}

@Composable
private fun SettingsRowInfo(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = OnBackground, modifier = Modifier.weight(0.52f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = OnSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(0.48f))
    }
    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 20.dp))
}

@Composable
private fun SettingsRowDropdown(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: String,
    options: List<String>,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { expanded = true }.padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = OnSurface, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = OnBackground, modifier = Modifier.weight(1f))
        Text(selected, style = MaterialTheme.typography.bodyMedium, color = Accent)
        Icon(Icons.Outlined.ExpandMore, null, tint = OnSurface, modifier = Modifier.size(20.dp))
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = SurfaceElevated
        ) {
            options.forEachIndexed { idx, opt ->
                DropdownMenuItem(
                    text = { Text(opt, color = OnBackground) },
                    onClick = { onSelect(idx); expanded = false }
                )
            }
        }
    }
    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(horizontal = 20.dp))
}
