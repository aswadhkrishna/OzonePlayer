/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.onboarding.OnboardingCommunityActionUiModel
import moe.rukamori.archivetune.onboarding.OnboardingUiState
import moe.rukamori.archivetune.ui.screens.onboarding.components.ExpressivePageHeader
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingContentMaxWidth
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingPagePadding
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingPalette
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily

@Composable
internal fun CommunityPage(
    uiState: OnboardingUiState,
    pageIndex: Int,
    onCommunityAction: (OnboardingCommunityActionUiModel) -> Unit,
) {
    val page = uiState.pages[pageIndex]

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = OnboardingPagePadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = page.id.name, contentType = "header") {
            ExpressivePageHeader(
                iconResId = page.iconResId,
                titleResId = page.titleResId,
                subtitleResId = page.subtitleResId,
                isCompleted = true,
            )
        }
        item(key = "community_group", contentType = "community_group") {
            val cardShape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .widthIn(max = OnboardingContentMaxWidth)
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(OnboardingPalette.ElevatedFrostedGlass)
                    .border(
                        width = 0.75.dp,
                        brush = OnboardingPalette.SpecularGlassRim,
                        shape = cardShape,
                    ),
            ) {
                uiState.communityActions.forEachIndexed { index, item ->
                    GlassCommunityRow(
                        action = item,
                        onCommunityAction = onCommunityAction,
                    )
                    if (index < uiState.communityActions.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = Color.White.copy(alpha = 0.08f),
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassCommunityRow(
    action: OnboardingCommunityActionUiModel,
    onCommunityAction: (OnboardingCommunityActionUiModel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val iconShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCommunityAction(action) }
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(iconShape)
                .background(Color.White.copy(alpha = 0.07f))
                .border(0.75.dp, Color.White.copy(alpha = 0.12f), iconShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(action.iconResId),
                contentDescription = null,
                tint = OnboardingPalette.WarmIvory,
                modifier = Modifier.size(20.dp),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(action.titleResId),
                style = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = OnboardingPalette.WarmIvory,
                ),
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = stringResource(action.descriptionResId),
                style = TextStyle(
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontSize = 12.5.sp,
                    color = OnboardingPalette.WarmStone,
                ),
            )
        }

        Icon(
            painter = painterResource(R.drawable.ic_arrow_right),
            contentDescription = null,
            tint = OnboardingPalette.WarmStone,
            modifier = Modifier.size(16.dp),
        )
    }
}
