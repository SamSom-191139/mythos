package com.mythos.app.ui.settings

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mythos.app.data.ProviderConfig
import com.mythos.app.data.api.CineProApiService
import com.mythos.app.data.model.ProviderCategory
import com.mythos.app.data.model.WebProvider
import com.mythos.app.data.plugin.JsPluginRunner
import com.mythos.app.data.plugin.MythosPlugin
import kotlinx.coroutines.launch
import com.mythos.app.ui.theme.DarkSlate
import com.mythos.app.ui.theme.DeepObsidian
import com.mythos.app.ui.theme.ElectricViolet
import com.mythos.app.ui.theme.ElevatedSlate
import com.mythos.app.ui.theme.ErrorRed
import com.mythos.app.ui.theme.OutlineSubtle
import com.mythos.app.ui.theme.SoftCyan
import com.mythos.app.ui.theme.TextPrimary
import com.mythos.app.ui.theme.TextSecondary
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    tmdbApiKey: String,
    cineProServerUrl: String,
    defaultLanguage: String,
    restrictToProviderDomain: Boolean,
    providers: List<WebProvider>,
    plugins: List<MythosPlugin>,
    onSaveApiKey: (String) -> Unit,
    onSaveCineProServerUrl: (String) -> Unit,
    onSelectDefaultLanguage: (String) -> Unit,
    onToggleRestrictDomain: (Boolean) -> Unit,
    onUpsertProvider: (WebProvider) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onMoveProvider: (String, Int) -> Unit,
    onResetProviders: () -> Unit,
    onUpsertPlugin: (MythosPlugin) -> Unit,
    onTogglePlugin: (String, Boolean) -> Unit,
    onDeletePlugin: (String) -> Unit,
    onResetPlugins: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cineProApi = remember { CineProApiService() }
    val pluginRunner = remember(context) { JsPluginRunner(context) }
    var apiKeyInput by remember(tmdbApiKey) { mutableStateOf(tmdbApiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var apiKeySavedNotice by remember { mutableStateOf(false) }
    var cineProUrlInput by remember(cineProServerUrl) { mutableStateOf(cineProServerUrl) }
    var cineProStatus by remember { mutableStateOf<String?>(null) }
    var isTestingCinePro by remember { mutableStateOf(false) }
    var pluginUrlInput by remember { mutableStateOf("") }
    var pluginInstallStatus by remember { mutableStateOf<String?>(null) }
    var isInstallingPlugin by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<WebProvider?>(null) }
    var isAddingNew by remember { mutableStateOf(false) }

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
                shape = RoundedCornerShape(16.dp),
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

        // CinePro Core (OMSS) Server Section
        item {
            Surface(
                color = DarkSlate,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "CinePro Core (OMSS) Server",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Optional: Connect to your self-hosted CinePro Core instance (github.com/cinepro-org/core) to resolve 50+ direct HLS/MP4 stream sources.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = cineProUrlInput,
                        onValueChange = {
                            cineProUrlInput = it
                            cineProStatus = null
                        },
                        singleLine = true,
                        label = { Text("Server URL (e.g. http://192.168.1.10:3000)") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricViolet,
                            unfocusedBorderColor = OutlineSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!cineProStatus.isNullOrBlank()) {
                        Text(
                            text = cineProStatus.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (cineProStatus?.startsWith("Connected") == true || cineProStatus == "Server URL saved") {
                                SoftCyan
                            } else {
                                ErrorRed
                            }
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (cineProUrlInput.isBlank()) {
                                    cineProStatus = "Enter a server URL first"
                                } else {
                                    isTestingCinePro = true
                                    cineProStatus = "Testing..."
                                    scope.launch {
                                        val result = cineProApi.checkHealth(cineProUrlInput)
                                        isTestingCinePro = false
                                        cineProStatus = result.fold(
                                            onSuccess = { it },
                                            onFailure = { it.localizedMessage ?: "Connection failed" }
                                        )
                                    }
                                }
                            },
                            enabled = !isTestingCinePro,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Test")
                        }
                        Button(
                            onClick = {
                                onSaveCineProServerUrl(cineProUrlInput)
                                cineProStatus = "Server URL saved"
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save URL")
                        }
                    }
                }
            }
        }

        // Default Language Section
        item {
            Surface(
                color = DarkSlate,
                shape = RoundedCornerShape(16.dp),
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
                    Text(
                        text = "Pre-selected when routing titles to your web providers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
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

        // Browser Security / Redirect Blocker
        item {
            Surface(
                color = DarkSlate,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Strict Domain Lock",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Restrict WebView navigation to the active provider's host domain to block ad redirects.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = restrictToProviderDomain,
                        onCheckedChange = onToggleRestrictDomain,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = TextPrimary,
                            checkedTrackColor = ElectricViolet
                        )
                    )
                }
            }
        }

        // On-Device JS Plugins Section
        item {
            Surface(
                color = DarkSlate,
                shape = RoundedCornerShape(16.dp),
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
                        text = "Runs directly on your phone's IP to fetch streams for ExoPlayer. Install custom .js plugins from any GitHub Raw URL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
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
                            label = { Text("Plugin .js URL") },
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
                                    val result = pluginRunner.fetchPluginFromUrl(pluginUrlInput)
                                    isInstallingPlugin = false
                                    result.onSuccess { plugin ->
                                        onUpsertPlugin(plugin)
                                        pluginUrlInput = ""
                                        pluginInstallStatus = "Installed ${plugin.name} v${plugin.version}"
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

                    plugins.forEach { plugin ->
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

        // Manage Web Providers Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Manage Web Providers",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onResetProviders) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = "Reset default providers",
                            tint = TextSecondary
                        )
                    }
                    Button(
                        onClick = {
                            isAddingNew = true
                            editingProvider = WebProvider(
                                id = UUID.randomUUID().toString(),
                                name = "",
                                searchUrlTemplate = "https://example.com/search?q={query}",
                                supportedLanguages = listOf("en"),
                                category = ProviderCategory.MOVIES_TV,
                                priority = providers.size + 1
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }
        }

        // Providers List
        itemsIndexed(providers, key = { _, p -> p.id }) { index, provider ->
            Surface(
                color = DarkSlate,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                color = ElectricViolet.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "#${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricViolet,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = provider.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row {
                            IconButton(
                                onClick = { onMoveProvider(provider.id, -1) },
                                enabled = index > 0,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowUpward,
                                    contentDescription = "Move up",
                                    tint = if (index > 0) TextSecondary else OutlineSubtle,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onMoveProvider(provider.id, 1) },
                                enabled = index < providers.lastIndex,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowDownward,
                                    contentDescription = "Move down",
                                    tint = if (index < providers.lastIndex) TextSecondary else OutlineSubtle,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    isAddingNew = false
                                    editingProvider = provider
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit provider",
                                    tint = SoftCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDeleteProvider(provider.id) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete provider",
                                    tint = ErrorRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = provider.searchUrlTemplate,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            color = ElevatedSlate,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = provider.category.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Surface(
                            color = ElevatedSlate,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = provider.supportedLanguages.joinToString(", ") { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = SoftCyan,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    editingProvider?.let { provider ->
        ProviderEditorDialog(
            initial = provider,
            isNew = isAddingNew,
            onDismiss = { editingProvider = null },
            onSave = { updated ->
                onUpsertProvider(updated)
                editingProvider = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderEditorDialog(
    initial: WebProvider,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (WebProvider) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var urlTemplate by remember { mutableStateOf(initial.searchUrlTemplate) }
    var category by remember { mutableStateOf(initial.category) }
    var selectedLanguages by remember { mutableStateOf(initial.supportedLanguages.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlate,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(text = if (isNew) "Add Web Provider" else "Edit Web Provider")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Provider Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = urlTemplate,
                    onValueChange = { urlTemplate = it },
                    label = { Text("Search URL Template ({query})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProviderCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
                Text(
                    text = "Supported Languages",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProviderConfig.SUPPORTED_LANGUAGES.forEach { lang ->
                        val active = selectedLanguages.any { it.equals(lang.code, ignoreCase = true) }
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedLanguages = if (active) {
                                    selectedLanguages.filterNot { it.equals(lang.code, ignoreCase = true) }.toSet()
                                } else {
                                    selectedLanguages + lang.code
                                }
                            },
                            label = { Text(lang.displayName) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val langs = selectedLanguages.ifEmpty { setOf("all") }.toList()
                    onSave(
                        initial.copy(
                            name = name.trim().ifBlank { "Custom Provider" },
                            searchUrlTemplate = urlTemplate.trim(),
                            category = category,
                            supportedLanguages = langs
                        )
                    )
                },
                enabled = urlTemplate.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
