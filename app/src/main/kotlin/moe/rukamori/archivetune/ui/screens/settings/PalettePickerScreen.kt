/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.CustomThemeColorKey
import moe.rukamori.archivetune.constants.SavedAccentPresetsKey
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.theme.ThemePreviews
import moe.rukamori.archivetune.ui.theme.TestThemeWrapper
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.rememberPreference
import kotlin.math.roundToInt
import kotlin.random.Random

val TargetAccentColors =
    listOf(
        Color(0xFFED5564),
        Color(0xFF4A90D9),
        Color(0xFF1DB954),
        Color(0xFF9B59B6),
        Color(0xFFE67E22),
        Color(0xFF1ABC9C),
        Color(0xFF708090),
        Color(0xFFFF69B4),
        Color(0xFF2AABEE),
        Color(0xFFF59E0B),
    )

@Serializable
data class SavedAccentPreset(
    val id: String,
    val name: String,
    val hex: String,
)

private val accentPresetJson = Json { ignoreUnknownKeys = true }

internal fun normalizeAccentHex(raw: String): String {
    val clean = raw.trim().removePrefix("#").uppercase()
    if (clean.length == 6 && clean.all { it in '0'..'9' || it in 'A'..'F' }) {
        return "#$clean"
    }
    if (clean.length == 8 && clean.all { it in '0'..'9' || it in 'A'..'F' }) {
        return "#${clean.takeLast(6)}"
    }
    return "#ED5564"
}

internal fun parseAccentHexColor(raw: String): Color =
    runCatching {
        Color(android.graphics.Color.parseColor(normalizeAccentHex(raw)))
    }.getOrElse { Color(0xFFED5564) }

internal fun Color.toAccentHexString(): String =
    String.format("#%06X", 0xFFFFFF and toArgb())

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PalettePickerScreen(navController: NavController) {
    val (customThemeColor, onCustomThemeColorChange) =
        rememberPreference(
            CustomThemeColorKey,
            defaultValue = "#ED5564",
        )
    val (savedPresetsRaw, onSavedPresetsRawChange) =
        rememberPreference(
            SavedAccentPresetsKey,
            defaultValue = "[]",
        )

    val savedPresets =
        remember(savedPresetsRaw) {
            runCatching { accentPresetJson.decodeFromString<List<SavedAccentPreset>>(savedPresetsRaw) }
                .getOrElse { emptyList() }
        }

    val normalizedActiveHex =
        remember(customThemeColor) {
            if (customThemeColor == "default" || customThemeColor.isBlank()) {
                "#ED5564"
            } else {
                normalizeAccentHex(customThemeColor)
            }
        }
    val initialColor = remember(normalizedActiveHex) { parseAccentHexColor(normalizedActiveHex) }
    val initialHsl =
        remember(initialColor) {
            FloatArray(3).also { ColorUtils.colorToHSL(initialColor.toArgb(), it) }
        }

    var hue by remember(normalizedActiveHex) { mutableFloatStateOf(initialHsl[0]) }
    var saturation by remember(normalizedActiveHex) { mutableFloatStateOf(initialHsl[1]) }
    var lightness by remember(normalizedActiveHex) { mutableFloatStateOf(initialHsl[2].coerceIn(0.18f, 0.85f)) }
    var hexInput by rememberSaveable(normalizedActiveHex) { mutableStateOf(normalizedActiveHex) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var presetNameInput by rememberSaveable { mutableStateOf("") }

    val draftColor = remember(hue, saturation, lightness) { Color.hsl(hue, saturation, lightness) }
    val draftHex = remember(draftColor) { draftColor.toAccentHexString() }
    val animatedPreviewColor by animateColorAsState(
        targetValue = draftColor,
        animationSpec = tween(180),
        label = "AccentStudioPreview",
    )

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { SettingsTopBarTitle { Text(stringResource(R.string.accent_color_studio)) } },
                navigationIcon = {
                    SettingsTonalBackButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                        contentDescription = stringResource(R.string.back_button_desc),
                    )
                },
                actions = {
                    MaterialIconButton(
                        onClick = {
                            val h = Random.nextFloat() * 360f
                            val s = 0.55f + Random.nextFloat() * 0.35f
                            val l = 0.45f + Random.nextFloat() * 0.22f
                            hue = h
                            saturation = s
                            lightness = l
                            val randomized = Color.hsl(h, s, l).toAccentHexString()
                            hexInput = randomized
                            onCustomThemeColorChange(randomized)
                        },
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = stringResource(R.string.shuffle))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { paddingValues ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Live Accent Preview Card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(animatedPreviewColor, animatedPreviewColor.copy(alpha = 0.72f)),
                                    ),
                                )
                                .border(2.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f), CircleShape),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.accent_studio_live_preview),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = draftHex,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            presetNameInput = ""
                            showSaveDialog = true
                        },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.save))
                    }
                }
            }

            // Hue / Saturation / Lightness Sliders + Hex Input
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${stringResource(R.string.accent_studio_hue)} (${hue.roundToInt()}°)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Slider(
                        value = hue,
                        onValueChange = {
                            hue = it
                            hexInput = Color.hsl(hue, saturation, lightness).toAccentHexString()
                        },
                        onValueChangeFinished = {
                            onCustomThemeColorChange(draftHex)
                        },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(thumbColor = animatedPreviewColor, activeTrackColor = animatedPreviewColor),
                    )

                    Text(
                        text = "${stringResource(R.string.accent_studio_saturation)} (${(saturation * 100).roundToInt()}%)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Slider(
                        value = saturation,
                        onValueChange = {
                            saturation = it
                            hexInput = Color.hsl(hue, saturation, lightness).toAccentHexString()
                        },
                        onValueChangeFinished = {
                            onCustomThemeColorChange(draftHex)
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = animatedPreviewColor, activeTrackColor = animatedPreviewColor),
                    )

                    Text(
                        text = "${stringResource(R.string.accent_studio_lightness)} (${(lightness * 100).roundToInt()}%)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Slider(
                        value = lightness,
                        onValueChange = {
                            lightness = it
                            hexInput = Color.hsl(hue, saturation, lightness).toAccentHexString()
                        },
                        onValueChangeFinished = {
                            onCustomThemeColorChange(draftHex)
                        },
                        valueRange = 0.18f..0.85f,
                        colors = SliderDefaults.colors(thumbColor = animatedPreviewColor, activeTrackColor = animatedPreviewColor),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = hexInput,
                            onValueChange = { raw ->
                                hexInput = raw.take(9)
                                val trimmed = raw.trim().removePrefix("#")
                                if (trimmed.length == 6 && trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                                    val parsed = parseAccentHexColor("#$trimmed")
                                    val nextHsl = FloatArray(3)
                                    ColorUtils.colorToHSL(parsed.toArgb(), nextHsl)
                                    hue = nextHsl[0]
                                    saturation = nextHsl[1]
                                    lightness = nextHsl[2].coerceIn(0.18f, 0.85f)
                                }
                            },
                            label = { Text("Hex") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val normalized = normalizeAccentHex(hexInput)
                                hexInput = normalized
                                onCustomThemeColorChange(normalized)
                            },
                        ) {
                            Text(stringResource(R.string.accent_studio_apply))
                        }
                    }
                }
            }

            // Saved Custom Presets
            if (savedPresets.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.accent_studio_saved_presets),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    savedPresets.forEach { preset ->
                        val presetColor = remember(preset.hex) { parseAccentHexColor(preset.hex) }
                        val selected = normalizedActiveHex.equals(normalizeAccentHex(preset.hex), ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier =
                                Modifier
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) presetColor else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(16.dp),
                                    )
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        val norm = normalizeAccentHex(preset.hex)
                                        hexInput = norm
                                        onCustomThemeColorChange(norm)
                                    },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(presetColor),
                                )
                                Text(text = preset.name, style = MaterialTheme.typography.labelLarge)
                                MaterialIconButton(
                                    onClick = {
                                        val next = savedPresets.filterNot { it.id == preset.id }
                                        onSavedPresetsRawChange(accentPresetJson.encodeToString(next))
                                    },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.delete),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Swatches
            Text(
                text = stringResource(R.string.accent_studio_swatches),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TargetAccentColors.forEach { color ->
                    val hexString = color.toAccentHexString()
                    val isSelected = normalizedActiveHex.equals(hexString, ignoreCase = true)

                    Box(
                        modifier =
                            Modifier
                                .size(52.dp)
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .clickable {
                                    hexInput = hexString
                                    onCustomThemeColorChange(hexString)
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                painter = painterResource(R.drawable.check),
                                contentDescription = null,
                                tint =
                                    if (color.red * 0.2126 + color.green * 0.7152 + color.blue * 0.0722 > 0.5) {
                                        Color.Black
                                    } else {
                                        Color.White
                                    },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(stringResource(R.string.accent_studio_save_preset)) },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text(stringResource(R.string.accent_studio_preset_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanName = presetNameInput.trim().ifBlank { draftHex }
                        val updated =
                            savedPresets +
                                SavedAccentPreset(
                                    id = "${System.currentTimeMillis()}",
                                    name = cleanName,
                                    hex = draftHex,
                                )
                        onSavedPresetsRawChange(accentPresetJson.encodeToString(updated))
                        showSaveDialog = false
                    },
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
fun ThemeCreatorScreen(navController: NavController) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        Toast.makeText(context, R.string.accent_color_studio, Toast.LENGTH_SHORT).show()
        navController.navigateUp()
    }
    Box(modifier = Modifier.fillMaxSize())
}

@ThemePreviews
@Composable
private fun PalettePickerScreenPreview() {
    TestThemeWrapper {
        PalettePickerScreen(navController = rememberNavController())
    }
}
