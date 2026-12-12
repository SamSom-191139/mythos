package com.mythos.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mythos.app.data.ProviderConfig
import com.mythos.app.data.plugin.JsPluginRunner
import com.mythos.app.data.plugin.MythosPlugin
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.DeepObsidian
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.ElevatedSlate
import com.mythos.app.ui.theme.ErrorRed
import com.mythos.app.ui.theme.OutlineSubtle
import com.mythos.app.ui.theme.SoftCyan
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    tmdbApiKey: String,
    wyzieApiKey: String,
    subdlApiKey: String,
    openSubtitlesApiKey: String,
    geminiApiKey: String,
    audioWorkerUrl: String = "",
    subtitlesEnabled: Boolean,
    onSubtitleEnabledChange: (Boolean) -> Unit,
    defaultLanguage: String,
    plugins: List<MythosPlugin>,
    onSaveApiKey: (String) -> Unit,
    onSaveWyzieApiKey: (String) -> Unit,
    onSaveSubdlApiKey: (String) -> Unit,
    onSaveOpenSubtitlesApiKey: (String) -> Unit,
    onSaveGeminiApiKey: (String) -> Unit,
    onSaveAudioWorkerUrl: (String) -> Unit = {},
    onSelectDefaultLanguage: (String) -> Unit,
    onUpsertPlugin: (MythosPlugin) -> Unit,
    onUpsertPlugins: (List<MythosPlugin>) -> Unit,
    onTogglePlugin: (String, Boolean) -> Unit,
    onDeletePlugin: (String) -> Unit,
    onResetPlugins: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pluginRunner = remember(context) { JsPluginRunner(context) }

    var apiKeyInput by remember(tmdbApiKey) { mutableStateOf(tmdbApiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var apiKeySavedNotice by remember { mutableStateOf(false) }
    var pluginUrlInput by remember { mutableStateOf("") }
    var pluginInstallStatus by remember { mutableStateOf<String?>(null) }
    var isInstallingPlugin by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier
            .fillMaxSize()
            .background(DeepObsidian)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary
            )
        }

        // TMDB API Key Section
        item {
            Surface(
                color = DarkSlate,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, OutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "TMDB API Key",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Used to fetch movies, TV series, anime, and search results from TMDB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = {
                            apiKeyInput = it
                            apiKeySavedNotice = false
                        },
                        singleLine = true,
                        label = { Text("TMDB v3 API Key") },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showApiKey = !showApiKey }) {
                                Text(
                                    text = if (showApiKey) "Hide" else "Show",
                                    color = SoftCyan
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricViolet,
                            unfocusedBorderColor = OutlineSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (apiKeySavedNotice) {
                            Text(
                                text = "API Key saved",
                                style = MaterialTheme.typography.labelMedium,
                                color = SoftCyan
                            )
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }
                        Button(
                            onClick = {
                                onSaveApiKey(apiKeyInput)
                                apiKeySavedNotice = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
                        ) {
                            Text("Save Key")
                        }
                    }
                }
            }
        }

        // Subtitle controls and provider keys
        item {
            Surface(
                color = DarkSlate,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, OutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Arabic subtitles", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("Search configured services for Arabic subtitles", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Switch(checked = subtitlesEnabled, onCheckedChange = onSubtitleEnabledChange)
                    }
                    SubtitleApiKeyEntry("Wyzie", wyzieApiKey, onSaveWyzieApiKey)
                    SubtitleApiKeyEntry("SubDL", subdlApiKey, onSaveSubdlApiKey)
                    SubtitleApiKeyEntry("OpenSubtitles.com", openSubtitlesApiKey, onSaveOpenSubtitlesApiKey)
                    SubtitleApiKeyEntry("Gemini AI (EN→AR Translator)", geminiApiKey, onSaveGeminiApiKey)
                    SubtitleApiKeyEntry("Audio Subtitle Worker URL", audioWorkerUrl, onSaveAudioWorkerUrl, isUrlField = true)
                }
            }
        }

        // Default Language Section
        item {
            Surface(
                color = DarkSlate,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, OutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Default Language",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ProviderConfig.SUPPORTED_LANGUAGES.forEach { lang ->
                            val selected = defaultLanguage.equals(lang.code, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectDefaultLanguage(lang.code) },
                                label = { Text(lang.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ElevatedSlate,
                                    labelColor = TextSecondary,
                                    selectedContainerColor = SoftCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = SoftCyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = OutlineSubtle,
                                    selectedBorderColor = SoftCyan
                                )
                            )
                        }
                    }
                }
            }
        }

        // On-Device JS Plugins Section
        item {
            Surface(
                color = DarkSlate,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, OutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "On-Device JS Plugins",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        IconButton(onClick = onResetPlugins) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = "Reset default plugins",
                                tint = TextSecondary
                            )
                        }
                    }
                    Text(
                        text = "Runs directly on your phone's IP to fetch streams for ExoPlayer. Paste any .js plugin or Nuvio manifest.json repository URL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Button(
                        onClick = {
                            isInstallingPlugin = true
                            pluginInstallStatus = "Syncing SafaaSalam Arabic-Nuvio..."
                            scope.launch {
                                val result = pluginRunner.fetchPluginsFromUrl(MythosPlugin.SAFAA_SALAM_REPO_URL)
                                isInstallingPlugin = false
                                result.onSuccess { imported ->
                                    onUpsertPlugins(imported)
                                    val enabledCount = imported.count { it.enabled }
                                    pluginInstallStatus = "Synced ${imported.size} SafaaSalam Arabic providers ($enabledCount enabled)"
                                }.onFailure { err ->
                                    pluginInstallStatus = err.localizedMessage ?: "Sync failed"
                                }
                            }
                        },
                        enabled = !isInstallingPlugin,
                        colors = ButtonDefaults.buttonColors(containerColor = SoftCyan.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Sync SafaaSalam Working Providers",
                            color = SoftCyan
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = pluginUrlInput,
                            onValueChange = {
                                pluginUrlInput = it
                                pluginInstallStatus = null
                            },
                            singleLine = true,
                            label = { Text("Plugin .js or manifest.json URL") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricViolet,
                                unfocusedBorderColor = OutlineSubtle,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (pluginUrlInput.isBlank()) return@Button
                                isInstallingPlugin = true
                                pluginInstallStatus = "Installing..."
                                scope.launch {
                                    val result = pluginRunner.fetchPluginsFromUrl(pluginUrlInput)
                                    isInstallingPlugin = false
                                    result.onSuccess { imported ->
                                        onUpsertPlugins(imported)
                                        pluginUrlInput = ""
                                        pluginInstallStatus = if (imported.size == 1) {
                                            "Installed ${imported.first().name} v${imported.first().version}"
                                        } else {
                                            "Imported ${imported.size} providers from manifest"
                                        }
                                    }.onFailure { err ->
                                        pluginInstallStatus = err.localizedMessage ?: "Install failed"
                                    }
                                }
                            },
                            enabled = !isInstallingPlugin && pluginUrlInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
                        ) {
                            Text("Install")
                        }
                    }
                    if (!pluginInstallStatus.isNullOrBlank()) {
                        Text(
                            text = pluginInstallStatus.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = SoftCyan
                        )
                    }

                    val userPlugins = plugins.filter { it.id.lowercase() !in setOf("akwam", "cineby", "vixsrc") }
                    userPlugins.forEach { plugin ->
                        Surface(
                            color = ElevatedSlate,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${plugin.name} (v${plugin.version})",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = if (plugin.sourceUrl.isNotBlank()) {
                                            "${plugin.category.label} • Remote"
                                        } else {
                                            "${plugin.category.label} • Built-in"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SoftCyan
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(
                                        checked = plugin.enabled,
                                        onCheckedChange = { onTogglePlugin(plugin.id, it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = TextPrimary,
                                            checkedTrackColor = ElectricViolet
                                        )
                                    )
                                    IconButton(
                                        onClick = { onDeletePlugin(plugin.id) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete plugin",
                                            tint = ErrorRed,
                                            modifier = Modifier.size(18.dp)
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
}

@Composable
private fun SubtitleApiKeyEntry(
    provider: String,
    savedKey: String,
    onSave: (String) -> Unit,
    isUrlField: Boolean = false
) {
    var keyInput by remember(provider, savedKey) { mutableStateOf(savedKey) }
    var savedNotice by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = keyInput,
        onValueChange = { keyInput = it; savedNotice = false },
        singleLine = true,
        label = { Text(if (isUrlField) provider else "$provider API Key") },
        visualTransformation = if (isUrlField) VisualTransformation.None else PasswordVisualTransformation(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ElectricViolet,
            unfocusedBorderColor = OutlineSubtle,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        modifier = Modifier.fillMaxWidth()
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = when {
                savedNotice && isUrlField -> "Worker URL saved"
                savedNotice -> "$provider key saved"
                isUrlField -> "Optional • e.g. http://192.168.1.50:8765"
                else -> "Optional • used for Arabic subtitle search"
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (savedNotice) SoftCyan else TextSecondary
        )
        Button(
            onClick = { onSave(keyInput); savedNotice = true },
            colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
        ) { Text("Save") }
    }
}
