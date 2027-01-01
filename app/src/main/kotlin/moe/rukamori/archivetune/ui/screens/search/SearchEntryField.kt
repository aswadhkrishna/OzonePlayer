/*
 * ArchiveTune (2026)
 * Â© Rukamori â€” github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kyant.backdrop.Backdrop
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.search.SearchDiscoveryUiModel
import moe.rukamori.archivetune.ui.component.LocalGlassBackdrop
import moe.rukamori.archivetune.ui.screens.MoodAndGenresButton
import moe.rukamori.archivetune.ui.screens.buildYouTubeBrowseRoute
import moe.rukamori.archivetune.viewmodels.SearchDiscoveryTab

@Composable
internal fun SearchEntryField(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFocused: Boolean = false,
    glassBackdrop: Backdrop? = LocalGlassBackdrop.current,
    pureBlack: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHighlighted = isFocused || isPressed

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "SearchEntryPressScale",
    )
    val surfaceColor by animateColorAsState(
        targetValue = if (isHighlighted) SearchTokens.SearchSurfaceFocused else SearchTokens.SearchSurface,
        animationSpec = tween(durationMillis = 160),
        label = "SearchEntrySurface",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isHighlighted) SearchTokens.FocusedRim else SearchTokens.HairlineRim,
        animationSpec = tween(durationMillis = 160),
        label = "SearchEntryBorder",
    )

    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(color = surfaceColor, shape = shape)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    performSearchLightTick(haptic)
                    onClick()
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = SearchTokens.WarmIvory.copy(alpha = 0.86f),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.search_yt_music),
                color = SearchTokens.MutedText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.language),
                contentDescription = null,
                tint = SearchTokens.WarmIvory.copy(alpha = 0.78f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun SearchDiscoveryTabs(
    selectedTab: SearchDiscoveryTab,
    onTabSelected: (SearchDiscoveryTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = remember { SearchDiscoveryTab.entries }
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val haptic = LocalHapticFeedback.current

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            val tabWidth = maxWidth / tabs.size
            val indicatorWidth = 48.dp
            val targetOffset = tabWidth * selectedIndex + (tabWidth - indicatorWidth) / 2
            val animatedOffset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 420f,
                ),
                label = "SearchTabIndicatorOffset",
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEach { tab ->
                        val isSelected = selectedTab == tab
                        val textColor by animateColorAsState(
                            targetValue = if (isSelected) SearchTokens.WarmIvory else SearchTokens.MutedText,
                            animationSpec = tween(durationMillis = 180),
                            label = "SearchTabTextColor",
                        )

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        if (!isSelected) {
                                            performSearchLightTick(haptic)
                                            onTabSelected(tab)
                                        }
                                    },
                                ),
                        ) {
                            Text(
                                text = stringResource(
                                    when (tab) {
                                        SearchDiscoveryTab.EXPLORE -> R.string.explore
                                        SearchDiscoveryTab.SUGGESTIONS -> R.string.suggestions
                                    },
                                ),
                                color = textColor,
                                fontSize = 14.5.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                letterSpacing = (-0.1).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .offset(x = animatedOffset)
                            .width(indicatorWidth)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(SearchTokens.WarmIvory),
                    )
                }
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = SearchTokens.HairlineDivider,
        )
    }
}

@Composable
internal fun SearchMoodAndGenresGrid(
    data: SearchDiscoveryUiModel,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    val rows = remember(data.moodAndGenres) { data.moodAndGenres.chunked(2) }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        rows.forEachIndexed { rowIndex, rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowItems.forEachIndexed { colIndex, item ->
                    val globalIndex = rowIndex * 2 + colIndex
                    MoodAndGenresButton(
                        title = item.title,
                        stripeColor = item.stripeColor,
                        endpoint = item.endpoint,
                        entranceIndex = globalIndex,
                        animateEntrance = true,
                        onClick = {
                            item.endpoint.browseId.takeIf { it.isNotBlank() }?.let { browseId ->
                                navController.navigate(buildYouTubeBrowseRoute(browseId, item.endpoint.params))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

internal val SuggestedSongGroupHorizontalPadding = 12.dp
internal val SuggestedSongGroupVerticalPadding = 2.dp
internal val SuggestedSongGroupItemSpacing = 2.dp
private val SuggestedSongGroupLargeCorner = 28.dp
private val SuggestedSongGroupSmallCorner = 6.dp

internal fun segmentedSuggestedSongShape(
    index: Int,
    count: Int,
): Shape {
    val large = SuggestedSongGroupLargeCorner
    val small = SuggestedSongGroupSmallCorner
    return when {
        count <= 1 -> RoundedCornerShape(large)
        index == 0 -> RoundedCornerShape(
            topStart = large,
            topEnd = large,
            bottomEnd = small,
            bottomStart = small,
        )
        index == count - 1 -> RoundedCornerShape(
            topStart = small,
            topEnd = small,
            bottomEnd = large,
            bottomStart = large,
        )
        else -> RoundedCornerShape(small)
    }
}
