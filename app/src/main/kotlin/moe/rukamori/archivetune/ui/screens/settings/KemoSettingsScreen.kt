/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.KemoCharacterStyle
import moe.rukamori.archivetune.constants.KemoCharacterStyleKey
import moe.rukamori.archivetune.constants.KemoCustomPhotoVersionKey
import moe.rukamori.archivetune.constants.KemoDisplayMode
import moe.rukamori.archivetune.constants.KemoDisplayModeKey
import moe.rukamori.archivetune.constants.KemoPhotoShape
import moe.rukamori.archivetune.constants.KemoPhotoShapeKey
import moe.rukamori.archivetune.constants.KemoSize
import moe.rukamori.archivetune.constants.KemoSizeKey
import moe.rukamori.archivetune.kemo.KemoCustomPhotoManager
import moe.rukamori.archivetune.kemo.rememberCustomKemoPhoto
import moe.rukamori.archivetune.ui.component.EnumListPreference
import moe.rukamori.archivetune.ui.component.PreferenceEntry
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference

@Composable
fun KemoSettingsScreen(
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val (kemoMode, onKemoModeChange) =
        rememberEnumPreference(
            KemoDisplayModeKey,
            defaultValue = KemoDisplayMode.WHILE_MUSIC_PLAYS,
        )
    val (kemoSize, onKemoSizeChange) =
        rememberEnumPreference(
            KemoSizeKey,
            defaultValue = KemoSize.NORMAL,
        )
    val (kemoCharacterStyle, onKemoCharacterStyleChange) =
        rememberEnumPreference(
            KemoCharacterStyleKey,
            defaultValue = KemoCharacterStyle.DEFAULT,
        )
    val (kemoPhotoShape, onKemoPhotoShapeChange) =
        rememberEnumPreference(
            KemoPhotoShapeKey,
            defaultValue = KemoPhotoShape.CIRCLE,
        )
    val (customPhotoVersion, onCustomPhotoVersionChange) =
        rememberPreference(
            KemoCustomPhotoVersionKey,
            defaultValue = 0L,
        )

    val customPhotoBitmap =
        if (kemoMode != KemoDisplayMode.OFF && kemoCharacterStyle == KemoCharacterStyle.CUSTOM_PHOTO) {
            rememberCustomKemoPhoto(customPhotoVersion)
        } else {
            null
        }

    val photoPickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia(),
        ) { uri ->
            if (uri != null) {
                coroutineScope.launch {
                    val saved = KemoCustomPhotoManager.saveCustomPhotoFromUri(context, uri)
                    if (saved) {
                        onCustomPhotoVersionChange(System.currentTimeMillis())
                        onKemoCharacterStyleChange(KemoCharacterStyle.CUSTOM_PHOTO)
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.kemo_custom_photo_save_failed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }

    val launchPhotoPicker = {
        try {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } catch (_: Exception) {
        }
    }

    OzoneSettingsScaffold(
        title = { Text(stringResource(R.string.kemo_title)) },
        onBackClick = navController::navigateUp,
        onBackLongClick = navController::backToMain,
        modifier = modifier,
    ) {
        PreferenceGroup(
            title = stringResource(R.string.kemo_title),
        ) {
            item {
                EnumListPreference(
                    title = { Text(stringResource(R.string.kemo_title)) },
                    description = stringResource(R.string.kemo_desc),
                    icon = { Icon(painterResource(R.drawable.mood), null, modifier = Modifier.size(24.dp)) },
                    selectedValue = kemoMode,
                    onValueSelected = onKemoModeChange,
                    valueText = {
                        when (it) {
                            KemoDisplayMode.OFF -> stringResource(R.string.kemo_off)
                            KemoDisplayMode.ALWAYS -> stringResource(R.string.kemo_always)
                            KemoDisplayMode.WHILE_MUSIC_PLAYS -> stringResource(R.string.kemo_while_music)
                        }
                    },
                )
            }

            item(visible = kemoMode != KemoDisplayMode.OFF) {
                EnumListPreference(
                    title = { Text(stringResource(R.string.kemo_size_title)) },
                    description = stringResource(R.string.kemo_size_desc),
                    icon = { Icon(painterResource(R.drawable.style), null, modifier = Modifier.size(24.dp)) },
                    selectedValue = kemoSize,
                    onValueSelected = onKemoSizeChange,
                    valueText = {
                        when (it) {
                            KemoSize.SMALL -> stringResource(R.string.kemo_size_small)
                            KemoSize.NORMAL -> stringResource(R.string.kemo_size_normal)
                            KemoSize.LARGE -> stringResource(R.string.kemo_size_large)
                        }
                    },
                )
            }

            item(visible = kemoMode != KemoDisplayMode.OFF) {
                EnumListPreference(
                    title = { Text(stringResource(R.string.kemo_character_title)) },
                    description = stringResource(R.string.kemo_character_desc),
                    icon = { Icon(painterResource(R.drawable.mood), null, modifier = Modifier.size(24.dp)) },
                    selectedValue = kemoCharacterStyle,
                    onValueSelected = { selected ->
                        onKemoCharacterStyleChange(selected)
                        if (selected == KemoCharacterStyle.CUSTOM_PHOTO && !KemoCustomPhotoManager.hasCustomPhoto(context)) {
                            launchPhotoPicker()
                        }
                    },
                    valueText = {
                        when (it) {
                            KemoCharacterStyle.DEFAULT -> stringResource(R.string.kemo_character_default)
                            KemoCharacterStyle.CUSTOM_PHOTO -> stringResource(R.string.kemo_character_custom_photo)
                        }
                    },
                )
            }

            item(visible = kemoMode != KemoDisplayMode.OFF && kemoCharacterStyle == KemoCharacterStyle.CUSTOM_PHOTO) {
                val previewShape =
                    when (kemoPhotoShape) {
                        KemoPhotoShape.CIRCLE -> CircleShape
                        KemoPhotoShape.ROUNDED_SQUARE -> RoundedCornerShape(10.dp)
                        KemoPhotoShape.ORIGINAL -> RectangleShape
                    }
                val hasPhoto = customPhotoBitmap != null || KemoCustomPhotoManager.hasCustomPhoto(context)

                PreferenceEntry(
                    title = { Text(stringResource(R.string.kemo_custom_photo_title)) },
                    description =
                        stringResource(
                            if (hasPhoto) R.string.kemo_custom_photo_selected_desc else R.string.kemo_custom_photo_pick_desc,
                        ),
                    icon = { Icon(painterResource(R.drawable.image), null, modifier = Modifier.size(24.dp)) },
                    trailingContent =
                        if (customPhotoBitmap != null) {
                            {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Image(
                                        bitmap = customPhotoBitmap,
                                        contentDescription = null,
                                        contentScale = if (kemoPhotoShape == KemoPhotoShape.ORIGINAL) ContentScale.Fit else ContentScale.Crop,
                                        modifier =
                                            Modifier
                                                .size(36.dp)
                                                .clip(previewShape)
                                                .then(
                                                    if (kemoPhotoShape != KemoPhotoShape.ORIGINAL) {
                                                        Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, previewShape)
                                                    } else {
                                                        Modifier
                                                    },
                                                ),
                                    )
                                    IconButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                KemoCustomPhotoManager.deleteCustomPhoto(context)
                                                onCustomPhotoVersionChange(System.currentTimeMillis())
                                                onKemoCharacterStyleChange(KemoCharacterStyle.DEFAULT)
                                            }
                                        },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.close),
                                            contentDescription = stringResource(R.string.kemo_custom_photo_remove),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            null
                        },
                    onClick = launchPhotoPicker,
                )
            }

            item(visible = kemoMode != KemoDisplayMode.OFF && kemoCharacterStyle == KemoCharacterStyle.CUSTOM_PHOTO) {
                EnumListPreference(
                    title = { Text(stringResource(R.string.kemo_photo_shape_title)) },
                    description = stringResource(R.string.kemo_photo_shape_desc),
                    icon = { Icon(painterResource(R.drawable.style), null, modifier = Modifier.size(24.dp)) },
                    selectedValue = kemoPhotoShape,
                    onValueSelected = onKemoPhotoShapeChange,
                    valueText = {
                        when (it) {
                            KemoPhotoShape.CIRCLE -> stringResource(R.string.kemo_photo_shape_circle)
                            KemoPhotoShape.ROUNDED_SQUARE -> stringResource(R.string.kemo_photo_shape_rounded)
                            KemoPhotoShape.ORIGINAL -> stringResource(R.string.kemo_photo_shape_original)
                        }
                    },
                )
            }
        }
    }
}
