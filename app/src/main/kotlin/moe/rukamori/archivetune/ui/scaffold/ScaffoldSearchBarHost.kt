package moe.rukamori.archivetune.ui.scaffold

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.kyant.backdrop.Backdrop
import dev.chrisbanes.haze.HazeState
import moe.rukamori.archivetune.OnlineSearchSortMenu
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.SearchSource
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.TopSearch
import moe.rukamori.archivetune.ui.screens.Screens
import moe.rukamori.archivetune.ui.screens.search.OnlineSearchResultRoutePrefix
import moe.rukamori.archivetune.ui.screens.search.SearchListenMode
import moe.rukamori.archivetune.ui.utils.backToMain

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScaffoldSearchBarHost(
    searchState: ScaffoldSearchState,
    navController: NavHostController,
    navBackStackEntry: NavBackStackEntry?,
    navigationItems: List<Screens>,
    searchHazeState: HazeState?,
    isMiniPlayerVisible: Boolean,
    disableAnimations: Boolean,
    pureBlack: Boolean,
    blurRadius: Float,
    modifier: Modifier = Modifier,
    glassBackdrop: Backdrop? = null,
    onOpenListenModal: ((SearchListenMode) -> Unit)? = null,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val voiceSearchLauncher = rememberVoiceSearchLauncher(searchState)
    val (onlineSearchViewModel, onlineSearchSortState) = rememberOnlineSearchSort(navBackStackEntry)
    val onlineSearchSort by onlineSearchSortState
    val currentRoute = navBackStackEntry?.destination?.route

    AnimatedVisibility(
        visible = searchState.active || currentRoute?.startsWith(OnlineSearchResultRoutePrefix) == true,
        enter = fadeIn(animationSpec = tween(durationMillis = if (disableAnimations) 0 else 300)),
        exit = fadeOut(animationSpec = tween(durationMillis = if (disableAnimations) 0 else 200)),
    ) {
        TopSearch(
            query = searchState.query,
            onQueryChange = searchState.onQueryChange,
            onSearch = searchState.onSearch,
            active = searchState.active,
            onActiveChange = searchState.onActiveChange,
            placeholder = {
                Text(
                    text = stringResource(
                        when (searchState.searchSource) {
                            SearchSource.LOCAL -> R.string.search_library
                            SearchSource.ONLINE -> R.string.search_yt_music
                        },
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                IconButton(
                    onClick = {
                        searchState.onActiveChange(!searchState.active)
                    },
                    onLongClick = {
                        if (!searchState.active && !navigationItems.fastAny { it.route == currentRoute }) navController.backToMain()
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (searchState.active) R.drawable.arrow_back else R.drawable.ic_search,
                        ),
                        contentDescription = stringResource(
                            if (searchState.active) R.string.close else R.string.search,
                        ),
                        modifier = Modifier.size(21.dp),
                    )
                }
            },
            trailingIcon = {
                val isLowDataActive by moe.rukamori.archivetune.lowdata.LowDataManager.isLowDataModeActive.collectAsState()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isLowDataActive) {
                        Icon(
                            painter = painterResource(R.drawable.android_cell),
                            contentDescription = stringResource(R.string.low_data_mode_title),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 2.dp).size(18.dp),
                        )
                    }
                    if (searchState.active) {
                        if (searchState.query.text.isNotEmpty()) {
                            IconButton(
                                onClick = { searchState.onQueryChange(TextFieldValue("")) },
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = stringResource(R.string.close),
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    keyboardController?.hide()
                                    if (onOpenListenModal != null) {
                                        onOpenListenModal(SearchListenMode.VOICE)
                                    } else {
                                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        }
                                        runCatching { voiceSearchLauncher.launch(intent) }
                                    }
                                },
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.mic),
                                    contentDescription = stringResource(R.string.voice_search),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            if (onOpenListenModal != null) {
                                IconButton(
                                    onClick = {
                                        keyboardController?.hide()
                                        onOpenListenModal(SearchListenMode.SONG)
                                    },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.graphic_eq),
                                        contentDescription = "Identify song",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                searchState.onSearchSourceChange(
                                    if (searchState.searchSource == SearchSource.ONLINE) SearchSource.LOCAL else SearchSource.ONLINE,
                                )
                            },
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                painter = painterResource(
                                    when (searchState.searchSource) {
                                        SearchSource.LOCAL -> R.drawable.library_music
                                        SearchSource.ONLINE -> R.drawable.language
                                    },
                                ),
                                contentDescription = stringResource(
                                    when (searchState.searchSource) {
                                        SearchSource.LOCAL -> R.string.search_library
                                        SearchSource.ONLINE -> R.string.search_yt_music
                                    },
                                ),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else if (onlineSearchViewModel != null) {
                        OnlineSearchSortMenu(selectedSort = onlineSearchSort, onSortSelected = onlineSearchViewModel::updateSort)
                    }
                }
            },
            modifier = modifier.focusRequester(searchState.searchBarFocusRequester),
            focusRequester = searchState.searchBarFocusRequester,
            leftFocusRequester = searchState.tvRailFocusRequester,
            colors = if (pureBlack && searchState.active) {
                SearchBarDefaults.colors(
                    containerColor = Color.Black,
                    dividerColor = Color.DarkGray,
                    inputFieldColors = TextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.Gray,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        cursorColor = Color.White,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
            } else {
                SearchBarDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            },
            hazeState = searchHazeState,
            pureBlack = pureBlack,
            blurRadius = blurRadius,
            glassBackdrop = glassBackdrop,
        ) {
            ScaffoldSearchResults(
                searchSource = searchState.searchSource,
                query = searchState.query,
                onQueryChange = searchState.onQueryChange,
                onDismiss = { searchState.onActiveChange(false) },
                navController = navController,
                isMiniPlayerVisible = isMiniPlayerVisible,
                disableAnimations = disableAnimations,
                pureBlack = pureBlack,
            )
        }
    }
}
