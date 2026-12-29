/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily

@Composable
internal fun ExpressivePageHeader(
    iconResId: Int,
    titleResId: Int,
    subtitleResId: Int,
    isCompleted: Boolean = false,
) {
    Column(
        modifier = Modifier
            .widthIn(max = OnboardingContentMaxWidth)
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OnboardingGlassHeroBadge(
            iconRes = iconResId,
            contentDescription = null,
            isCompleted = isCompleted,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(titleResId),
            style = TextStyle(
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                letterSpacing = (-0.6).sp,
                color = OnboardingPalette.WarmIvory,
            ),
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(subtitleResId),
            style = TextStyle(
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.Normal,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = OnboardingPalette.WarmStone,
            ),
            textAlign = TextAlign.Center,
        )
    }
}
