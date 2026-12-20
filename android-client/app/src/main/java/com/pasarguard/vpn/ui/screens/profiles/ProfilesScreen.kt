package com.pasarguard.vpn.ui.screens.profiles

import com.pasarguard.vpn.ui.components.AtlasPlate
import com.pasarguard.vpn.ui.components.Plate
import com.pasarguard.vpn.ui.components.PasarSheetHandle
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.pasarguard.vpn.ui.components.PasarDialog
import com.pasarguard.vpn.ui.screens.diagnostics.NetworkGlyph
import com.pasarguard.vpn.ui.screens.diagnostics.NetworkHeader
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.AppSettings
import com.pasarguard.vpn.domain.model.SubscriptionProfile
import com.pasarguard.vpn.domain.repository.SettingsRepository
import com.pasarguard.vpn.domain.repository.SubscriptionRepository
import com.pasarguard.vpn.domain.usecase.ParseSubscriptionInputUseCase
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.EmptyStateView
import com.pasarguard.vpn.ui.components.GlassCard
import com.pasarguard.vpn.ui.components.GradientButton
import com.pasarguard.vpn.ui.theme.LocalPersianDigits
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import com.pasarguard.vpn.util.Formatters
import com.pasarguard.vpn.worker.SubscriptionSyncWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfilesUiState(
    val profiles: List<SubscriptionProfile> = emptyList(),
    val refreshIntervalHours: Int = 6,
    val isBusy: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class ProfilesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val subscriptionRepository: SubscriptionRepository,
    private val settingsRepository: SettingsRepository,
    private val parseInput: ParseSubscriptionInputUseCase
) : ViewModel() {

    private val isBusy = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ProfilesUiState> = combine(
        subscriptionRepository.observeProfiles(),
        settingsRepository.settings,
        isBusy,
        error
    ) { profiles, settings: AppSettings, busy, err ->
        ProfilesUiState(
            profiles = profiles,
            refreshIntervalHours = settings.autoRefreshIntervalHours,
            isBusy = busy,
            error = err
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfilesUiState())

    fun addProfile(name: String, rawInput: String, colorHex: Long, onDone: () -> Unit) {
        viewModelScope.launch {
            isBusy.value = true
            error.value = null
            val creds = parseInput(rawInput).getOrElse {
                error.value = it.localizedMessage ?: "Invalid subscription link"
                isBusy.value = false
                return@launch
            }
            subscriptionRepository.addProfile(name.ifBlank { "Profile" }, rawInput.trim(), colorHex)
                .onSuccess {
                    isBusy.value = false
                    onDone()
                }
                .onFailure {
                    error.value = it.localizedMessage ?: "Failed to add profile"
                    isBusy.value = false
                }
        }
    }

    fun switchProfile(profileId: String) {
        viewModelScope.launch {
            isBusy.value = true
            error.value = null
            subscriptionRepository.switchProfile(profileId)
                .onFailure { error.value = it.localizedMessage }
            isBusy.value = false
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            subscriptionRepository.deleteProfile(profileId)
        }
    }

    fun setRefreshInterval(hours: Int) {
        viewModelScope.launch {
            settingsRepository.setAutoRefreshIntervalHours(hours)
            SubscriptionSyncWorker.schedule(context, hours.toLong())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfilesScreen(
    onBack: () -> Unit,
    viewModel: ProfilesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = PasarGuardTheme.colors
    val persianDigits = LocalPersianDigits.current
    var showAddSheet by remember { mutableStateOf(false) }

    val colorPalette = listOf(0xFF06B6D4L, 0xFF10B981L, 0xFF8B5CF6L, 0xFFF59E0BL, 0xFFF43F5EL)

    var removing by remember { mutableStateOf<String?>(null) }
    state.profiles.find { !it.isActive && it.id == removing }?.let { profile ->
        PasarDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.action_delete)) },
            text = { Text(stringResource(R.string.net_profile_delete, profile.name)) },
            confirmButton = {
                TextButton(onClick = { removing = null; viewModel.deleteProfile(profile.id) }) {
                    Text(stringResource(R.string.action_delete), color = colors.statusDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    DeepSpaceBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = Spacing.md),
                contentPadding = PaddingValues(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                item {
                    NetworkHeader(stringResource(R.string.profiles_title), onBack)
                }
                item { AtlasPlate(Plate.ID) }
                if (state.isBusy) {
                    item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                }
                if (state.error != null && !showAddSheet) {
                    item {
                        Text(state.error.orEmpty(), style = MaterialTheme.typography.bodyMedium,
                            color = colors.statusDanger)
                    }
                }
                if (state.profiles.isEmpty()) {
                    item {
                        EmptyStateView(
                            icon = Icons.Rounded.Person,
                            title = stringResource(R.string.profiles_empty_title),
                            description = stringResource(R.string.profiles_empty_desc)
                        )
                    }
                } else {
                    items(state.profiles.sortedByDescending { it.isActive }, key = { it.id }) { profile ->
                        val active = profile.isActive
                        val tint = Color(profile.colorHex)
                        val shape = RoundedCornerShape(24.dp)
                        GlassCard(
                            modifier = Modifier.fillMaxWidth().semantics { selected = active }
                                .then(if (active) Modifier.border(1.dp, tint.copy(.75f), shape) else Modifier),
                            cornerRadius = 24.dp,
                            contentPadding = PaddingValues(0.dp),
                            onClick = if (active || state.isBusy) null else ({ viewModel.switchProfile(profile.id) })
                        ) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(Brush.linearGradient(listOf(
                                        tint.copy(if (active) .17f else .075f), tint.copy(.01f)
                                    )), shape)
                                    .padding(horizontal = 14.dp, vertical = if (active) 20.dp else 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                NetworkGlyph(Icons.Rounded.Person, tint)
                                Column(Modifier.weight(1f)) {
                                    if (active) Text(stringResource(R.string.net_active), color = colors.statusConnected,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text(profile.name, style = MaterialTheme.typography.titleMedium,
                                        color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = if (profile.lastSyncedEpochMs > 0L) {
                                            stringResource(R.string.sub_last_synced,
                                                Formatters.formatRelativeSync(profile.lastSyncedEpochMs, persianDigits))
                                        } else stringResource(R.string.net_no_sync),
                                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary
                                    )
                                }
                                if (active) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = colors.statusConnected)
                                } else {
                                    IconButton(onClick = { removing = profile.id }, enabled = !state.isBusy) {
                                        Icon(Icons.Rounded.Delete, stringResource(R.string.action_delete),
                                            tint = colors.statusDanger)
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    GradientButton(
                        text = stringResource(R.string.profiles_add),
                        leadingIcon = Icons.Rounded.Add,
                        onClick = { showAddSheet = true },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                // Auto-Refresh Interval Card
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NetworkGlyph(Icons.Rounded.Sync)
                            Spacer(Modifier.width(Spacing.sm))
                            Text(
                                text = stringResource(R.string.profiles_refresh_interval),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                        }
                        Spacer(Modifier.height(Spacing.sm))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            listOf(
                                0 to stringResource(R.string.profiles_interval_manual),
                                1 to stringResource(R.string.net_hours, Formatters.formatNumber(1L, persianDigits)),
                                6 to stringResource(R.string.net_hours, Formatters.formatNumber(6L, persianDigits)),
                                12 to stringResource(R.string.net_hours, Formatters.formatNumber(12L, persianDigits)),
                                24 to stringResource(R.string.net_hours, Formatters.formatNumber(24L, persianDigits))
                            ).forEach { (hours, label) ->
                                FilterChip(
                                    selected = state.refreshIntervalHours == hours,
                                    onClick = { viewModel.setRefreshInterval(hours) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }

            }
        }
    }

    if (showAddSheet) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var selectedColor by remember { mutableLongStateOf(colorPalette.first()) }

        ModalBottomSheet(dragHandle = { PasarSheetHandle() },
            onDismissRequest = { showAddSheet = false },
            containerColor = colors.backgroundCanvas,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                    .padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Text(
                    text = stringResource(R.string.profiles_add),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.profiles_name_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    visualTransformation = PasswordVisualTransformation(),
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.login_input_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(Modifier.fillMaxWidth().selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    colorPalette.forEachIndexed { index, hex ->
                        val label = stringResource(R.string.net_color,
                            Formatters.formatNumber(index + 1L, persianDigits))
                        Box(
                            Modifier.size(48.dp).clip(CircleShape)
                                .semantics { contentDescription = label }
                                .selectable(selectedColor == hex, role = Role.RadioButton, onClick = { selectedColor = hex })
                                .padding(5.dp)
                                .background(Color(hex), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selectedColor == hex) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = Color.White,
                                    modifier = Modifier.background(Color.Black.copy(.35f), CircleShape))
                            }
                        }
                    }
                }
                state.error?.let {
                    Text(it, color = colors.statusDanger, style = MaterialTheme.typography.bodySmall)
                }
                GradientButton(
                    text = stringResource(R.string.action_save),
                    isLoading = state.isBusy,
                    enabled = url.isNotBlank(),
                    onClick = {
                        viewModel.addProfile(name, url, selectedColor) {
                            showAddSheet = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
