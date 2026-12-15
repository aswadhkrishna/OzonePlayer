/*
 * Ozone Player (2026)
 * AutoEq Headphone Correction Selection Dialog
 * GPL-3.0 License
 */

package moe.rukamori.archivetune.ui.menu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.playback.autoeq.AutoEqEntry
import moe.rukamori.archivetune.playback.autoeq.AutoEqFilter
import moe.rukamori.archivetune.playback.autoeq.AutoEqFilterType
import moe.rukamori.archivetune.playback.autoeq.AutoEqRepository
import moe.rukamori.archivetune.ui.component.DefaultDialog

@Composable
fun AutoEqPickerDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEnabled by AutoEqRepository.isEnabled.collectAsState()
    val activeProfile by AutoEqRepository.activeProfile.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<AutoEqEntry>>(emptyList()) }
    var isLoadingIndex by remember { mutableStateOf(false) }
    var isDownloadingProfile by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showCustomEditorDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        isLoadingIndex = true
        errorMessage = null
        try {
            val defaultResults = AutoEqRepository.searchModels(searchQuery.ifEmpty { "sony" }, limit = 40)
            searchResults = defaultResults
        } catch (e: Exception) {
            errorMessage = e.message ?: "Failed to load headphone database"
        } finally {
            isLoadingIndex = false
        }
    }

    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            searchResults = runCatching { AutoEqRepository.searchModels("sony", 40) }.getOrDefault(emptyList())
            return@LaunchedEffect
        }
        val results = runCatching { AutoEqRepository.searchModels(searchQuery, 60) }.getOrDefault(emptyList())
        searchResults = results
    }

    DefaultDialog(
        onDismiss = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.equalizer),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = "Headphone Correction (AutoEq)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                )
            }
        },
        buttons = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.ok))
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Active Profile Card
            if (activeProfile != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isEnabled) Color(0xFF4CAF50) else Color.Gray)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = activeProfile?.name ?: "",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "${activeProfile?.source} • ${activeProfile?.filters?.size ?: 0} bands • ${activeProfile?.preampDb ?: 0f} dB preamp",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        AutoEqRepository.setEnabled(!isEnabled)
                                    }
                                }
                            ) {
                                Text(if (isEnabled) "Active" else "Off")
                            }

                            IconButton(
                                onClick = {
                                    scope.launch {
                                        AutoEqRepository.selectProfile(null)
                                    }
                                }
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = "Clear",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Import / Export / Manual Parametric Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { showImportDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.autoeq_import), fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        val exported = AutoEqRepository.exportActiveParametricText()
                        if (exported != null) {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("AutoEq ParametricEQ", exported))
                            Toast.makeText(context, R.string.autoeq_exported_clipboard, Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, R.string.autoeq_no_active_profile, Toast.LENGTH_SHORT).show()
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.autoeq_export), fontSize = 12.sp)
                }
                FilledTonalButton(
                    onClick = { showCustomEditorDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.autoeq_custom), fontSize = 12.sp)
                }
            }

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search 8,000+ headphones (e.g. Sony XM4, AirPods)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                trailingIcon = {
                    if (isLoadingIndex || isDownloadingProfile) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage ?: "",
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                )
            }

            // Results List
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(searchResults, key = { it.path }) { entry ->
                    val isSelected = activeProfile?.name == entry.name

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isDownloadingProfile) {
                                scope.launch {
                                    isDownloadingProfile = true
                                    try {
                                        val profile = AutoEqRepository.loadProfile(entry)
                                        AutoEqRepository.selectProfile(profile)
                                    } catch (e: Exception) {
                                        errorMessage = "Failed to download profile: ${e.message}"
                                    } finally {
                                        isDownloadingProfile = false
                                    }
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Measured by ${entry.source}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    painter = painterResource(R.drawable.check),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var profileName by remember { mutableStateOf("Imported AutoEq") }
        var parametricText by remember { mutableStateOf("") }
        var importError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text(stringResource(R.string.autoeq_import_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        label = { Text(stringResource(R.string.accent_studio_preset_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = parametricText,
                        onValueChange = { parametricText = it },
                        label = { Text("ParametricEQ.txt") },
                        placeholder = { Text("Preamp: -4.2 dB\nFilter 1: ON PK Fc 105 Hz Gain 4.5 dB Q 0.70") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (importError != null) {
                        Text(importError.orEmpty(), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = parametricText.isNotBlank(),
                    onClick = {
                        scope.launch {
                            runCatching {
                                AutoEqRepository.importParametricProfile(parametricText, profileName)
                            }.onSuccess {
                                showImportDialog = false
                                Toast.makeText(context, R.string.autoeq_imported, Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                importError = err.message ?: "Invalid ParametricEQ format"
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.autoeq_import))
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showCustomEditorDialog) {
        var profileName by remember { mutableStateOf(activeProfile?.name ?: "Custom Parametric") }
        var preampText by remember { mutableStateOf((activeProfile?.preampDb ?: 0f).toString()) }
        val bands =
            remember {
                mutableStateListOf<AutoEqFilter>().apply {
                    val existing = activeProfile?.filters.orEmpty()
                    if (existing.isNotEmpty()) {
                        addAll(existing)
                    } else {
                        add(AutoEqFilter(AutoEqFilterType.LOW_SHELF, 100f, 3.0f, 0.71f))
                        add(AutoEqFilter(AutoEqFilterType.PEAK, 1000f, 0.0f, 1.0f))
                        add(AutoEqFilter(AutoEqFilterType.HIGH_SHELF, 8000f, 2.0f, 0.71f))
                    }
                }
            }

        AlertDialog(
            onDismissRequest = { showCustomEditorDialog = false },
            title = { Text(stringResource(R.string.autoeq_custom_editor_title)) },
            text = {
                Column(
                    modifier =
                        Modifier
                            .heightIn(max = 400.dp)
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = profileName,
                            onValueChange = { profileName = it },
                            label = { Text(stringResource(R.string.accent_studio_preset_name)) },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f),
                        )
                        OutlinedTextField(
                            value = preampText,
                            onValueChange = { preampText = it },
                            label = { Text("Preamp (dB)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    bands.forEachIndexed { idx, band ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(
                                            AutoEqFilterType.PEAK to "PK",
                                            AutoEqFilterType.LOW_SHELF to "LSC",
                                            AutoEqFilterType.HIGH_SHELF to "HSC",
                                        ).forEach { (ft, label) ->
                                            FilterChip(
                                                selected = band.type == ft,
                                                onClick = { bands[idx] = band.copy(type = ft) },
                                                label = { Text(label, fontSize = 11.sp) },
                                            )
                                        }
                                    }
                                    if (bands.size > 1) {
                                        TextButton(onClick = { bands.removeAt(idx) }) {
                                            Text("×", fontSize = 16.sp)
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    var freqDraft by remember(idx, band.freqHz) { mutableStateOf(band.freqHz.toInt().toString()) }
                                    var gainDraft by remember(idx, band.gainDb) { mutableStateOf(band.gainDb.toString()) }
                                    var qDraft by remember(idx, band.q) { mutableStateOf(band.q.toString()) }

                                    OutlinedTextField(
                                        value = freqDraft,
                                        onValueChange = {
                                            freqDraft = it
                                            it.toFloatOrNull()?.takeIf { v -> v in 10f..22000f }?.let { v ->
                                                bands[idx] = bands[idx].copy(freqHz = v)
                                            }
                                        },
                                        label = { Text("Hz") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = gainDraft,
                                        onValueChange = {
                                            gainDraft = it
                                            it.toFloatOrNull()?.takeIf { v -> v in -24f..24f }?.let { v ->
                                                bands[idx] = bands[idx].copy(gainDb = v)
                                            }
                                        },
                                        label = { Text("dB") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = qDraft,
                                        onValueChange = {
                                            qDraft = it
                                            it.toFloatOrNull()?.takeIf { v -> v in 0.1f..20f }?.let { v ->
                                                bands[idx] = bands[idx].copy(q = v)
                                            }
                                        },
                                        label = { Text("Q") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { bands.add(AutoEqFilter(AutoEqFilterType.PEAK, 2000f, 0f, 1.0f)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.autoeq_add_band))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val preamp = preampText.toFloatOrNull()?.coerceIn(-24f, 12f) ?: 0f
                        scope.launch {
                            AutoEqRepository.saveCustomProfile(
                                name = profileName,
                                preampDb = preamp,
                                filters = bands.toList(),
                            )
                            showCustomEditorDialog = false
                        }
                    },
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomEditorDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}
