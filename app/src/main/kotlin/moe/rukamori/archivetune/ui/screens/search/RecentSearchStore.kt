/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.search

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.SearchFilter.Companion.FILTER_ALBUM
import moe.rukamori.archivetune.innertube.SearchFilter.Companion.FILTER_ARTIST
import moe.rukamori.archivetune.innertube.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import moe.rukamori.archivetune.innertube.SearchFilter.Companion.FILTER_SONG
import moe.rukamori.archivetune.innertube.pages.MoodAndGenres
import moe.rukamori.archivetune.lowdata.LowDataManager
import moe.rukamori.archivetune.ui.screens.getCachedMoodAndGenresArtworkUrl
import moe.rukamori.archivetune.ui.screens.resolveMoodJewelGradient
import moe.rukamori.archivetune.ui.utils.resize
import moe.rukamori.archivetune.ui.utils.resolveHighResArtworkUrl
import org.json.JSONArray
import kotlin.math.abs

/**
 * Locked Tinted OLED + Warm Ivory aesthetic tokens for Search, Explore & Suggestions.
 */
internal object SearchTokens {
    val OledCanvas = Color(0xFF050608)
    val SearchSurface = Color(0xFF101216)
    val SearchSurfaceFocused = Color(0xFF151820)
    val WarmIvory = Color(0xFFF5F3EE)
    val DeepInk = Color(0xFF0B0C0E)
    val PrimaryText = Color(0xFFF5F4F2)
    val MutedText = Color(0xFF9A9FA9)
    val HairlineRim = Color.White.copy(alpha = 0.10f)
    val SubtleRim = Color.White.copy(alpha = 0.08f)
    val FocusedRim = Color(0xFFF5F3EE).copy(alpha = 0.40f)
    val HairlineDivider = Color.White.copy(alpha = 0.05f)
}

/**
 * Lightweight SharedPreferences-backed store for recent search queries.
 * Max 8 unique entries, ordered most-recent-first. Zero Room DB schema changes.
 */
internal object RecentSearchStore {
    private const val PREFS_NAME = "ozone_recent_searches"
    private const val KEY_QUERIES = "queries_json"
    private const val MAX_ENTRIES = 8

    private val _queries = MutableStateFlow<List<String>>(emptyList())
    val queries: StateFlow<List<String>> = _queries.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_QUERIES, null)
            val parsed = parseQueries(raw)
            _queries.value = parsed
            loaded = true
        }
    }

    fun add(
        context: Context,
        rawQuery: String,
    ) {
        val cleaned = rawQuery.trim()
        if (cleaned.isEmpty()) return
        ensureLoaded(context)
        synchronized(this) {
            val next = buildList<String> {
                add(cleaned)
                _queries.value.forEach { existing ->
                    if (!existing.equals(cleaned, ignoreCase = true) && size < MAX_ENTRIES) {
                        add(existing)
                    }
                }
            }
            _queries.value = next
            persist(context, next)
        }
    }

    fun remove(
        context: Context,
        query: String,
    ) {
        ensureLoaded(context)
        synchronized(this) {
            val next = _queries.value.filterNot { it.equals(query, ignoreCase = true) }
            _queries.value = next
            persist(context, next)
        }
    }

    fun clear(context: Context) {
        ensureLoaded(context)
        synchronized(this) {
            _queries.value = emptyList()
            persist(context, emptyList())
        }
    }

    private fun parseQueries(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList<String> {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotEmpty() && none { it.equals(value, ignoreCase = true) } && size < MAX_ENTRIES) {
                        add(value)
                    }
                }
            }
        }.getOrElse { emptyList() }
    }

    private fun persist(
        context: Context,
        items: List<String>,
    ) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_QUERIES, arr.toString())
            .apply()
    }
}

/**
 * Lightweight in-memory bridge allowing Quick Filter pills inside the expanded empty search
 * overlay to prime OnlineSearchViewModel's initial filter without altering navigation routes.
 */
internal object SearchQuickFilterBridge {
    private val _selectedFilter = MutableStateFlow<SearchFilter?>(null)
    val selectedFilter: StateFlow<SearchFilter?> = _selectedFilter.asStateFlow()

    fun toggleFilter(filter: SearchFilter) {
        _selectedFilter.value = if (_selectedFilter.value == filter) null else filter
    }

    fun consumePendingFilter(): SearchFilter? {
        val current = _selectedFilter.value
        _selectedFilter.value = null
        return current
    }
}

internal fun performSearchLightTick(haptic: HapticFeedback) {
    runCatching {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }.getOrElse {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
}

@Composable
internal fun rememberSearchHdArtworkModel(
    url: String?,
    sizeDp: Dp,
    targetPx: Int = 544,
    cacheKeyPrefix: String = "search_hd",
): ImageRequest? {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isLowData = LowDataManager.isLowDataModeActive.value
    val normalizedUrl = remember(url, isLowData, targetPx) {
        url?.takeIf { it.isNotBlank() }?.let { raw ->
            if (isLowData) raw.resize(150, 150) else raw.resolveHighResArtworkUrl(targetPx = targetPx)
        }
    } ?: return null

    val decodePx = remember(density, sizeDp, isLowData, targetPx) {
        if (isLowData) 150 else with(density) { maxOf(sizeDp.roundToPx(), 256).coerceAtMost(targetPx) }
    }

    return remember(context, normalizedUrl, decodePx, cacheKeyPrefix) {
        ImageRequest.Builder(context)
            .data(normalizedUrl)
            .memoryCacheKey("$cacheKeyPrefix:$normalizedUrl:$decodePx")
            .diskCacheKey("$cacheKeyPrefix:$normalizedUrl")
            .diskCachePolicy(CachePolicy.ENABLED)
            .size(decodePx, decodePx)
            .precision(Precision.INEXACT)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .allowHardware(true)
            .crossfade(true)
            .build()
    }
}

@Composable
internal fun SearchDiscoverySectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    text = eyebrow.uppercase(),
                    color = SearchTokens.MutedText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = title,
                color = SearchTokens.PrimaryText,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailingAction?.invoke()
    }
}

@Composable
internal fun SearchRecentChipsRow(
    queries: List<String>,
    onQueryClick: (String) -> Unit,
    onRemoveQuery: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (queries.isEmpty()) return

    val haptic = LocalHapticFeedback.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        ) {
            Text(
                text = "Recent",
                color = SearchTokens.MutedText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "Clear",
                color = SearchTokens.MutedText.copy(alpha = 0.85f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        performSearchLightTick(haptic)
                        onClearAll()
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = queries,
                key = { "recent_chip_$it" },
            ) { query ->
                RecentQueryChip(
                    query = query,
                    onClick = {
                        performSearchLightTick(haptic)
                        onQueryClick(query)
                    },
                    onRemove = {
                        performSearchLightTick(haptic)
                        onRemoveQuery(query)
                    },
                )
            }
        }
    }
}

@Composable
private fun RecentQueryChip(
    query: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 460f),
        label = "RecentChipScale",
    )
    val shape = RoundedCornerShape(18.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(34.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(SearchTokens.SearchSurface)
            .border(width = 1.dp, color = SearchTokens.HairlineRim, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(start = 12.dp, end = 6.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.history),
            contentDescription = null,
            tint = SearchTokens.WarmIvory.copy(alpha = 0.65f),
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = query,
            color = SearchTokens.PrimaryText,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(4.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove),
        ) {
            Icon(
                painter = painterResource(R.drawable.close),
                contentDescription = stringResource(R.string.remove_from_history),
                tint = SearchTokens.MutedText.copy(alpha = 0.80f),
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@Composable
internal fun SearchQuickFiltersRow(
    selectedFilter: SearchFilter?,
    onToggleFilter: (SearchFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val filters = remember {
        listOf(
            FILTER_SONG to R.string.filter_songs,
            FILTER_ARTIST to R.string.filter_artists,
            FILTER_ALBUM to R.string.filter_albums,
            FILTER_COMMUNITY_PLAYLIST to R.string.filter_playlists,
        )
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Quick Filters",
            color = SearchTokens.MutedText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp,
            maxLines = 1,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = filters,
                key = { (filter, _) -> "quick_filter_${filter.value}" },
            ) { (filter, labelRes) ->
                val isSelected = selectedFilter == filter
                val shape = RoundedCornerShape(18.dp)
                val bgColor = if (isSelected) SearchTokens.WarmIvory else SearchTokens.SearchSurface
                val textColor = if (isSelected) SearchTokens.DeepInk else SearchTokens.PrimaryText
                val borderColor = if (isSelected) SearchTokens.WarmIvory else SearchTokens.HairlineRim
                val iconRes = when (filter) {
                    FILTER_SONG -> R.drawable.music_note
                    FILTER_ARTIST -> R.drawable.person
                    FILTER_ALBUM -> R.drawable.album
                    else -> R.drawable.playlist_play
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(shape)
                        .background(bgColor)
                        .border(width = 1.dp, color = borderColor, shape = shape)
                        .clickable {
                            performSearchLightTick(haptic)
                            onToggleFilter(filter)
                        }
                        .padding(horizontal = 13.dp),
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = textColor.copy(alpha = if (isSelected) 0.90f else 0.72f),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(labelRes),
                        color = textColor,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SearchTrendingChipsRow(
    terms: List<String>,
    onTermClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (terms.isEmpty()) return

    val haptic = LocalHapticFeedback.current
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Trending Right Now",
            color = SearchTokens.MutedText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp,
            maxLines = 1,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = terms,
                key = { "trending_term_$it" },
            ) { term ->
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (isPressed) 0.96f else 1f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = 460f),
                    label = "TrendingChipScale",
                )
                val shape = RoundedCornerShape(18.dp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(34.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(shape)
                        .background(SearchTokens.SearchSurface)
                        .border(width = 1.dp, color = SearchTokens.SubtleRim, shape = shape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                performSearchLightTick(haptic)
                                onTermClick(term)
                            },
                        )
                        .padding(horizontal = 12.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.trending_up),
                        contentDescription = null,
                        tint = SearchTokens.WarmIvory.copy(alpha = 0.70f),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = term,
                        color = SearchTokens.PrimaryText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

internal data class QuickVibeItem(
    val mood: MoodAndGenres.Item,
    val fallbackArtworkUrl: String?,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SearchQuickVibesRow(
    vibes: List<QuickVibeItem>,
    onVibeClick: (MoodAndGenres.Item) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (vibes.isEmpty()) return

    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current

    Column(modifier = modifier.fillMaxWidth()) {
        SearchDiscoverySectionHeader(
            title = "Quick Vibes",
            eyebrow = "CURATED",
        )

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                items = vibes,
                key = { "vibe_${it.mood.title}_${it.mood.endpoint.browseId}_${it.mood.endpoint.params.orEmpty()}" },
                contentType = { "quick_vibe_card" },
            ) { vibe ->
                val vibeKey = "vibe_${vibe.mood.title}_${vibe.mood.endpoint.browseId}_${vibe.mood.endpoint.params.orEmpty()}"
                val cachedMoodArt = getCachedMoodAndGenresArtworkUrl(vibe.mood.endpoint)
                val coverUrl = cachedMoodArt ?: vibe.fallbackArtworkUrl
                val imageModel = rememberSearchHdArtworkModel(
                    url = coverUrl,
                    sizeDp = 148.dp,
                    targetPx = 544,
                    cacheKeyPrefix = "quick_vibe",
                )
                val (gradStart, gradEnd) = remember(vibe.mood.title) {
                    resolveMoodJewelGradient(vibe.mood.title)
                }
                val bgBrush = remember(gradStart, gradEnd) {
                    Brush.linearGradient(
                        colors = listOf(gradStart, gradEnd),
                        start = Offset.Zero,
                        end = Offset(260f, 380f),
                    )
                }
                val vignetteBrush = remember {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.22f),
                            Color.Black.copy(alpha = 0.78f),
                        ),
                    )
                }

                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.95f else 1f,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
                    label = "QuickVibeScale",
                )
                val cardShape = RoundedCornerShape(18.dp)

                Box(
                    modifier = Modifier
                        .width(108.dp)
                        .height(148.dp)
                        .graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        }
                        .clip(cardShape)
                        .background(bgBrush)
                        .border(width = 1.dp, color = SearchTokens.HairlineRim, shape = cardShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                performSearchLightTick(haptic)
                                onVibeClick(vibe.mood)
                            },
                        ),
                ) {
                    if (imageModel != null) {
                        AsyncImage(
                            model = imageModel,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // Subtle horizontal parallax driven purely in draw phase.
                                    val layoutInfo = listState.layoutInfo
                                    val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == vibeKey }
                                    if (itemInfo != null && layoutInfo.viewportSize.width > 0) {
                                        val viewportCenter = layoutInfo.viewportStartOffset + layoutInfo.viewportSize.width / 2f
                                        val itemCenter = itemInfo.offset + itemInfo.size / 2f
                                        val normalized = ((itemCenter - viewportCenter) / (layoutInfo.viewportSize.width / 2f)).coerceIn(-1.2f, 1.2f)
                                        translationX = normalized * -10f
                                        val scaleFactor = 1.12f - abs(normalized) * 0.02f
                                        scaleX = scaleFactor
                                        scaleY = scaleFactor
                                    } else {
                                        scaleX = 1.10f
                                        scaleY = 1.10f
                                    }
                                },
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(vignetteBrush),
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "VIBE",
                            color = Color.White.copy(alpha = 0.60f),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = vibe.mood.title,
                            color = SearchTokens.PrimaryText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 16.sp,
                            letterSpacing = (-0.2).sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
