/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.share

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.constants.SharePromptFirstUsageAtKey
import moe.rukamori.archivetune.constants.SharePromptHasInteractedKey
import moe.rukamori.archivetune.constants.SharePromptHomeVisitCountKey
import moe.rukamori.archivetune.constants.SharePromptLastDismissedAtKey
import moe.rukamori.archivetune.constants.SharePromptLastShareAtKey
import moe.rukamori.archivetune.constants.SharePromptLastShownAtKey
import moe.rukamori.archivetune.utils.dataStore
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SharePromptRepository(
    private val dataStore: DataStore<Preferences>,
    private val config: SharePromptConfig = SharePromptConfig.DEFAULT,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        dataStore = context.dataStore,
        config = SharePromptConfig.DEFAULT,
        ioDispatcher = Dispatchers.IO,
    )

    private val mutex = Mutex()

    val stateFlow: Flow<SharePromptState> =
        dataStore.data
            .map { prefs -> prefs.toSharePromptState() }
            .distinctUntilChanged()

    suspend fun currentState(): SharePromptState = stateFlow.first()

    suspend fun recordHomeVisit() {
        withContext(ioDispatcher) {
            mutex.withLock {
                val now = nowMsProvider()
                dataStore.edit { prefs ->
                    if ((prefs[SharePromptFirstUsageAtKey] ?: 0L) <= 0L) {
                        prefs[SharePromptFirstUsageAtKey] = now
                    }
                    val currentVisits = prefs[SharePromptHomeVisitCountKey] ?: 0
                    prefs[SharePromptHomeVisitCountKey] = currentVisits + 1
                }
            }
        }
    }

    suspend fun isEligibleNow(promptContext: SharePromptContext = SharePromptContext.HOME_CLEAR): Boolean =
        withContext(ioDispatcher) {
            mutex.withLock {
                val state = dataStore.data.first().toSharePromptState()
                SharePromptPolicy.isEligible(
                    state = state,
                    nowMs = nowMsProvider(),
                    config = config,
                    promptContext = promptContext,
                )
            }
        }

    suspend fun tryAcquirePopupDisplay(promptContext: SharePromptContext = SharePromptContext.HOME_CLEAR): Boolean {
        if (!promptContext.canPresent) return false
        return withContext(ioDispatcher) {
            mutex.withLock {
                currentCoroutineContext().ensureActive()
                val now = nowMsProvider()
                val state = dataStore.data.first().toSharePromptState()
                val eligible =
                    SharePromptPolicy.isEligible(
                        state = state,
                        nowMs = now,
                        config = config,
                        promptContext = promptContext,
                    )
                if (!eligible) return@withLock false
                currentCoroutineContext().ensureActive()
                dataStore.edit { prefs ->
                    prefs[SharePromptLastShownAtKey] = now
                }
                true
            }
        }
    }

    suspend fun recordDismissal() {
        withContext(ioDispatcher) {
            mutex.withLock {
                val now = nowMsProvider()
                dataStore.edit { prefs ->
                    prefs[SharePromptHasInteractedKey] = true
                    prefs[SharePromptLastDismissedAtKey] = now
                    val lastShown = prefs[SharePromptLastShownAtKey] ?: 0L
                    if (lastShown <= 0L) {
                        prefs[SharePromptLastShownAtKey] = now
                    }
                }
            }
        }
    }

    suspend fun recordSuccessfulShare(fromPopup: Boolean) {
        withContext(ioDispatcher) {
            mutex.withLock {
                writeSuccessfulShare(
                    dataStore = dataStore,
                    nowMs = nowMsProvider(),
                    fromPopup = fromPopup,
                )
            }
        }
    }

    companion object {
        suspend fun writeSuccessfulShare(
            dataStore: DataStore<Preferences>,
            nowMs: Long = System.currentTimeMillis(),
            fromPopup: Boolean = false,
        ) {
            dataStore.edit { prefs ->
                prefs[SharePromptLastShareAtKey] = nowMs
                if (fromPopup) {
                    prefs[SharePromptHasInteractedKey] = true
                    val lastShown = prefs[SharePromptLastShownAtKey] ?: 0L
                    if (lastShown <= 0L) {
                        prefs[SharePromptLastShownAtKey] = nowMs
                    }
                }
            }
        }
    }

    private fun Preferences.toSharePromptState(): SharePromptState =
        SharePromptState(
            homeVisitCount = this[SharePromptHomeVisitCountKey] ?: 0,
            firstUsageTimestampMs = this[SharePromptFirstUsageAtKey] ?: 0L,
            lastPopupDisplayTimestampMs = this[SharePromptLastShownAtKey] ?: 0L,
            lastDismissedTimestampMs = this[SharePromptLastDismissedAtKey] ?: 0L,
            lastShareTimestampMs = this[SharePromptLastShareAtKey] ?: 0L,
            hasInteracted = this[SharePromptHasInteractedKey] ?: false,
        )
}
