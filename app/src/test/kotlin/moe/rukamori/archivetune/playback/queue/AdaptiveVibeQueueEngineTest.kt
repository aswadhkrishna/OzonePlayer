/*
 * Ozone Player (2026) | Adaptive Vibe Queue Engine v2 Unit Tests
 * GNU General Public License v3.0
 */

package moe.rukamori.archivetune.playback.queue

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata as Media3Metadata
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.playback.processor.AcousticVibeAnalyzer
import moe.rukamori.archivetune.playback.processor.AcousticVibeAudioProcessor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class AdaptiveVibeQueueEngineTest {

    @Before
    fun setup() {
        SongVibeMatcher.clearCachesForTest()
        SongVibeMatcher.isEnabled = true
    }

    @After
    fun tearDown() {
        SongVibeMatcher.clearCachesForTest()
    }

    private fun makeMetadata(
        id: String,
        title: String,
        artist: String,
        durationSec: Int = 210,
    ): MediaMetadata =
        MediaMetadata(
            id = id,
            title = title,
            artists = listOf(MediaMetadata.Artist(id = "art_$id", name = artist)),
            duration = durationSec,
        )

    private fun makeItem(meta: MediaMetadata): MediaItem =
        MediaItem.Builder()
            .setMediaId(meta.id)
            .setTag(meta)
            .setMediaMetadata(
                Media3Metadata.Builder()
                    .setTitle(meta.title)
                    .setArtist(meta.artists.joinToString(", ") { it.name })
                    .build(),
            )
            .build()

    private fun makeItem(
        id: String,
        title: String,
        artist: String,
        durationSec: Int = 210,
    ): MediaItem = makeItem(makeMetadata(id, title, artist, durationSec))

    @Test
    fun `malayalam melody seed hard-drops kuthu and dj candidates even when 80 percent are kuthu`() {
        val seed = makeMetadata("seed_ml", "Pavizha Mazha", "K.S. Harisankar")
        val target = SessionVibeTarget(
            targetVibe = SongVibe.LOVE_ROMANTIC,
            targetEnergy = 38,
            dominantLanguage = LanguageTag.ML,
            lockMode = VibeLockMode.AUTO_SMART,
        )

        val candidates = listOf(
            makeItem("k1", "Illuminati", "Sushin Shyam"),
            makeItem("k2", "Arabic Kuthu", "Anirudh Ravichander"),
            makeItem("k3", "Vaathi Coming", "Anirudh Ravichander"),
            makeItem("k4", "Adichupoli Party DJ Remix", "DJ Mashup"),
            makeItem("k5", "Kudukku Mass", "Vineeth"),
            makeItem("k6", "Jimikki Kammal", "Shaan Rahman"),
            makeItem("k7", "Pala Palli", "Athul Narukara"),
            makeItem("k8", "Naa Ready", "Anirudh"),
            makeItem("m1", "Malare", "Vijay Yesudas"),
            makeItem("m2", "Darshana", "Hesham Abdul Wahab"),
        )

        val result = SongVibeMatcher.curate(
            candidates = candidates,
            target = target,
            existingItems = listOf(makeItem(seed)),
        )

        val acceptedIds = result.accepted.map { it.mediaId }
        assertEquals(listOf("m1", "m2"), acceptedIds)
        assertEquals(8, result.droppedCount)
    }

    @Test
    fun `kuthu party seed hard-drops sad lofi and acoustic tracks`() {
        val seed = makeMetadata("seed_party", "Arabic Kuthu", "Anirudh Ravichander")
        val target = SessionVibeTarget(
            targetVibe = SongVibe.POWER_DANCE,
            targetEnergy = 88,
            dominantLanguage = LanguageTag.TA,
            lockMode = VibeLockMode.AUTO_SMART,
        )

        val candidates = listOf(
            makeItem("s1", "Kanave Kanave", "Anirudh Ravichander"),
            makeItem("s2", "Vaseegara (Slowed + Reverb Lofi)", "Bombay Jayashri"),
            makeItem("s3", "Channa Mereya Unplugged Acoustic", "Arijit Singh"),
            makeItem("p1", "Vaathi Coming", "Anirudh Ravichander"),
            makeItem("p2", "Hukum - Thalaivar Alappara", "Anirudh Ravichander"),
        )

        val result = SongVibeMatcher.curate(
            candidates = candidates,
            target = target,
            existingItems = listOf(makeItem(seed)),
        )

        val acceptedIds = result.accepted.map { it.mediaId }.toSet()
        assertEquals(setOf("p1", "p2"), acceptedIds)
        assertEquals(3, result.droppedCount)
    }

    @Test
    fun `normalized title deduplication drops lyrical video and official audio duplicates`() {
        val target = SessionVibeTarget(
            targetVibe = SongVibe.LOVE_ROMANTIC,
            targetEnergy = 40,
            lockMode = VibeLockMode.AUTO_SMART,
        )
        val candidates = listOf(
            makeItem("yt_1", "Malare (Lyrical Video)", "Vijay Yesudas, Rajesh Murugesan"),
            makeItem("yt_2", "Malare [Official Audio]", "Vijay Yesudas"),
            makeItem("yt_3", "Aaromale (Official Video)", "Alphons Joseph"),
        )

        val result = SongVibeMatcher.curate(candidates = candidates, target = target)
        assertEquals(listOf("yt_1", "yt_3"), result.accepted.map { it.mediaId })
        assertEquals(1, result.droppedCount)
    }

    @Test
    fun `artist spacing avoids back to back same primary artist when alternatives exist`() {
        val target = SessionVibeTarget(
            targetVibe = SongVibe.LOVE_ROMANTIC,
            targetEnergy = 40,
            lockMode = VibeLockMode.AUTO_SMART,
        )
        val candidates = listOf(
            makeItem("a1", "Kesariya", "Arijit Singh"),
            makeItem("a2", "Tum Hi Ho", "Arijit Singh"),
            makeItem("b1", "Malare", "Vijay Yesudas"),
        )

        val result = SongVibeMatcher.curate(candidates = candidates, target = target)
        val artists = result.accepted.map {
            SongVibeMatcher.normalizePrimaryArtist(it.mediaMetadata.artist?.toString())
        }
        assertEquals(3, artists.size)
        // Arijit Singh tracks should not appear consecutively when Vijay Yesudas is available
        assertFalse(artists[0] == "arijit singh" && artists[1] == "arijit singh")
        assertFalse(artists[1] == "arijit singh" && artists[2] == "arijit singh")
    }

    @Test
    fun `user pinned play-next and add-to-queue tracks are never purged on early skip or vibe lock change`() {
        val controller = SessionVibeController(
            isSmartVibeEnabledProvider = { true },
            isBeastModeActiveProvider = { false },
        )

        val seed = makeMetadata("seed", "Pavizha Mazha", "Harisankar")
        controller.onUserStartQueue(seed)

        val items = mutableListOf(
            makeItem(seed),
            makeItem("pinned_party", "Illuminati", "Sushin Shyam"),
            makeItem("unpinned_party", "Arabic Kuthu", "Anirudh"),
            makeItem("melody_ok", "Malare", "Vijay Yesudas"),
        )
        controller.pinUserTracks(listOf(items[1]))

        val removedIndices = mutableListOf<Int>()
        var paginationTriggered = false
        controller.attachHostDelegate(
            object : SessionVibeController.HostQueueDelegate {
                override fun getCurrentMediaItemIndex(): Int = 0
                override fun getMediaItemCount(): Int = items.size
                override fun getMediaItemAt(index: Int): MediaItem = items[index]
                override fun removeMediaItem(index: Int) {
                    removedIndices.add(index)
                    items.removeAt(index)
                }
                override fun isCuratableQueueActive(): Boolean = true
                override fun isAutoAddedMediaId(mediaId: String): Boolean = false
                override fun isListenTogetherGuest(): Boolean = false
                override fun getRepeatMode(): Int = Player.REPEAT_MODE_OFF
                override fun isSuppressAutoPlayback(): Boolean = false
                override fun hasNextPage(): Boolean = true
                override fun triggerPagination() { paginationTriggered = true }
                override fun triggerAutomixRefill() {}
            },
        )

        // Early skip on another high-energy track
        val skipped = makeMetadata("bad_skip", "Vaathi Coming", "Anirudh")
        val purged = controller.onTrackSkippedEarly(
            metadata = skipped,
            listenMs = 8_000L,
            reason = Player.MEDIA_ITEM_TRANSITION_REASON_SEEK,
            purgeOnMain = true,
        )
        assertTrue(purged)

        // Switch explicitly to MELODY_CHILL lock
        controller.setUserLockMode(VibeLockMode.MELODY_CHILL, purgeOnMain = true)

        val remainingIds = items.map { it.mediaId }
        assertTrue("Pinned track must never be purged", "pinned_party" in remainingIds)
        assertFalse("Unpinned kuthu track must be purged", "unpinned_party" in remainingIds)
        assertTrue("Compatible melody must remain", "melody_ok" in remainingIds)
        assertTrue("Pagination refill should trigger when <= 4 upcoming remain", paginationTriggered)
    }

    @Test
    fun `early skip under 18s updates session target and purges incompatible upcoming tracks`() {
        val controller = SessionVibeController(
            isSmartVibeEnabledProvider = { true },
            isBeastModeActiveProvider = { false },
        )
        val calmSeed = makeMetadata("c1", "Nee Paartha Vizhigal", "Anirudh")
        controller.onUserStartQueue(calmSeed)

        val items = mutableListOf(
            makeItem(calmSeed),
            makeItem("party1", "Badass", "Anirudh"),
            makeItem("party2", "Hukum", "Anirudh"),
            makeItem("love1", "Idhazhin Oram", "Anirudh"),
        )
        controller.attachHostDelegate(
            object : SessionVibeController.HostQueueDelegate {
                override fun getCurrentMediaItemIndex(): Int = 0
                override fun getMediaItemCount(): Int = items.size
                override fun getMediaItemAt(index: Int): MediaItem = items[index]
                override fun removeMediaItem(index: Int) { items.removeAt(index) }
                override fun isCuratableQueueActive(): Boolean = true
                override fun isAutoAddedMediaId(mediaId: String): Boolean = false
                override fun isListenTogetherGuest(): Boolean = false
                override fun getRepeatMode(): Int = Player.REPEAT_MODE_OFF
                override fun isSuppressAutoPlayback(): Boolean = false
                override fun hasNextPage(): Boolean = false
                override fun triggerPagination() {}
                override fun triggerAutomixRefill() {}
            },
        )

        val skippedParty = makeMetadata("skipped_kuthu", "Arabic Kuthu", "Anirudh")
        val didSkip = controller.onTrackSkippedEarly(
            metadata = skippedParty,
            listenMs = 9_500L,
            reason = Player.MEDIA_ITEM_TRANSITION_REASON_SEEK,
            purgeOnMain = true,
        )

        assertTrue(didSkip)
        assertTrue("skipped_kuthu" in controller.rejectedMediaIds)
        assertEquals(SongVibe.LOVE_ROMANTIC, controller.currentSessionTarget().targetVibe)
        // AUTO_SMART selectively purges incompatible party tracks immediately on early skip.
        assertEquals(listOf("c1", "love1"), items.map { it.mediaId })
    }

    @Test
    fun `listen together guest disables live queue purge`() {
        val controller = SessionVibeController(
            isSmartVibeEnabledProvider = { true },
            isBeastModeActiveProvider = { false },
        )
        controller.onUserStartQueue(makeMetadata("s1", "Malare", "Vijay Yesudas"))
        val items = mutableListOf(
            makeItem("s1", "Malare", "Vijay Yesudas"),
            makeItem("p1", "Badass", "Anirudh"),
        )
        controller.attachHostDelegate(
            object : SessionVibeController.HostQueueDelegate {
                override fun getCurrentMediaItemIndex(): Int = 0
                override fun getMediaItemCount(): Int = items.size
                override fun getMediaItemAt(index: Int): MediaItem = items[index]
                override fun removeMediaItem(index: Int) { items.removeAt(index) }
                override fun isCuratableQueueActive(): Boolean = true
                override fun isAutoAddedMediaId(mediaId: String): Boolean = false
                override fun isListenTogetherGuest(): Boolean = true
                override fun getRepeatMode(): Int = Player.REPEAT_MODE_OFF
                override fun isSuppressAutoPlayback(): Boolean = false
                override fun hasNextPage(): Boolean = false
                override fun triggerPagination() {}
                override fun triggerAutomixRefill() {}
            },
        )

        val removed = controller.purgeIncompatibleUpcoming()
        assertEquals(0, removed)
        assertEquals(2, items.size)
    }

    @Test
    fun `fixed playlist is protected in AUTO_SMART mode and only filtered on manual lock`() {
        val controller = SessionVibeController(
            isSmartVibeEnabledProvider = { true },
            isBeastModeActiveProvider = { false },
        )
        controller.onUserStartQueue(makeMetadata("s1", "Malare", "Vijay Yesudas"))
        val items = mutableListOf(
            makeItem("s1", "Malare", "Vijay Yesudas"),
            makeItem("p1", "Badass", "Anirudh"),
        )
        controller.attachHostDelegate(
            object : SessionVibeController.HostQueueDelegate {
                override fun getCurrentMediaItemIndex(): Int = 0
                override fun getMediaItemCount(): Int = items.size
                override fun getMediaItemAt(index: Int): MediaItem = items[index]
                override fun removeMediaItem(index: Int) { items.removeAt(index) }
                override fun isCuratableQueueActive(): Boolean = false
                override fun isAutoAddedMediaId(mediaId: String): Boolean = false
                override fun isListenTogetherGuest(): Boolean = false
                override fun getRepeatMode(): Int = Player.REPEAT_MODE_OFF
                override fun isSuppressAutoPlayback(): Boolean = false
                override fun hasNextPage(): Boolean = false
                override fun triggerPagination() {}
                override fun triggerAutomixRefill() {}
            },
        )

        assertEquals(0, controller.purgeIncompatibleUpcoming())
        assertEquals(2, items.size)

        controller.setUserLockMode(VibeLockMode.MELODY_CHILL, purgeOnMain = true)
        assertEquals(listOf("s1"), items.map { it.mediaId })
    }

    @Test
    fun `over-fetch loop fetches extra pages up to max 2 retries when heavily filtered`() = runTest {
        val controller = SessionVibeController(
            isSmartVibeEnabledProvider = { true },
            isBeastModeActiveProvider = { false },
        )
        controller.onUserStartQueue(makeMetadata("seed", "Pavizha Mazha", "Harisankar"))
        // Strict vibe-bucket filtering runs when an explicit vibe lock mode is active.
        controller.setUserLockMode(VibeLockMode.MELODY_CHILL, purgeOnMain = false)

        val pages = listOf(
            // Page 1: 90% dropped, only 1 melody
            listOf(
                makeItem("k1", "Illuminati", "Sushin"),
                makeItem("k2", "Badass", "Anirudh"),
                makeItem("k3", "Hukum", "Anirudh"),
                makeItem("k4", "Vaathi Coming", "Anirudh"),
                makeItem("k5", "Naa Ready", "Anirudh"),
                makeItem("k6", "Arabic Kuthu", "Anirudh"),
                makeItem("k7", "Kudukku", "Vineeth"),
                makeItem("k8", "Jimikki", "Shaan"),
                makeItem("k9", "Pala Palli", "Athul"),
                makeItem("m1", "Malare", "Vijay Yesudas"),
            ),
            // Page 2 (extra retry 1): still < 3 total (1 + 1 = 2) and >75% dropped
            listOf(
                makeItem("k10", "DJ Remix 1", "DJ"),
                makeItem("k11", "DJ Remix 2", "DJ"),
                makeItem("k12", "Phonk Beats", "DJ"),
                makeItem("k13", "Bass Boosted", "DJ"),
                makeItem("m2", "Darshana", "Hesham Abdul Wahab"),
            ),
            // Page 3 (extra retry 2): still heavily filtered, adds 1 more (total 3), then must stop at max 2 extra retries
            listOf(
                makeItem("k14", "Trap Club", "DJ"),
                makeItem("k15", "Hardstyle Party", "DJ"),
                makeItem("k16", "EDM Rave", "DJ"),
                makeItem("k17", "Techno Bass", "DJ"),
                makeItem("m3", "Aaromale", "Alphons Joseph"),
            ),
            // Page 4: must NEVER be fetched (exceeds max 2 extra retries)
            listOf(
                makeItem("m4", "Kesariya", "Arijit Singh"),
            ),
        )

        val fetchedCount = AtomicInteger(0)
        val result = VibeQueueCurator.fetchCuratedPagesWithOverFetch(
            initialBatch = null,
            hasNextPage = { fetchedCount.get() < pages.size },
            fetchNextPage = { pages[fetchedCount.getAndIncrement()] },
            isStillValid = { true },
            shouldCurate = true,
            sessionVibeController = controller,
            vibeProfileDao = null,
            existingItems = emptyList(),
        )

        assertEquals(3, fetchedCount.get()) // 1 primary + 2 extra retries
        assertEquals(setOf("m1", "m2", "m3"), result.map { it.mediaId }.toSet())
    }

    @Test
    fun `over-fetch loop aborts cleanly when playGeneration changes`() = runTest {
        val controller = SessionVibeController(
            isSmartVibeEnabledProvider = { true },
            isBeastModeActiveProvider = { false },
        )
        controller.onUserStartQueue(makeMetadata("seed", "Malare", "Vijay Yesudas"))

        var currentGeneration = 1L
        val expectedGeneration = 1L
        val fetchedCount = AtomicInteger(0)

        val result = VibeQueueCurator.fetchCuratedPagesWithOverFetch(
            initialBatch = null,
            hasNextPage = { fetchedCount.get() < 3 },
            fetchNextPage = {
                val pageIdx = fetchedCount.getAndIncrement()
                if (pageIdx == 0) {
                    // Simulate user tapping a different song while page 1 is in flight
                    currentGeneration = 2L
                }
                listOf(makeItem("m_$pageIdx", "Darshana", "Hesham"))
            },
            isStillValid = { currentGeneration == expectedGeneration },
            shouldCurate = true,
            sessionVibeController = controller,
            vibeProfileDao = null,
            existingItems = emptyList(),
        )

        assertEquals(1, fetchedCount.get())
        assertTrue(result.isEmpty())
    }

    @Test
    fun `acoustic analyzer separates percussive high-energy envelope from calm melody envelope`() {
        val frames = 700 // 14s at 50 Hz
        val kuthuRms = FloatArray(frames) { i -> if (i % 10 == 0) 0.72f else 0.48f }
        val kuthuPeak = FloatArray(frames) { i -> if (i % 10 == 0) 0.96f else 0.70f }
        val kuthuHf = FloatArray(frames) { i -> if (i % 10 == 0) 0.58f else 0.25f }

        val kuthuFeatures = AcousticVibeAnalyzer.analyzeEnvelope(
            rms = kuthuRms,
            peak = kuthuPeak,
            hfRms = kuthuHf,
            frameCount = frames,
            envelopeHz = 50,
            metadataHint = SongVibe.NEUTRAL,
        )
        assertEquals(SongVibe.POWER_DANCE, kuthuFeatures.vibeClass)
        assertTrue(kuthuFeatures.energyScore >= 72)

        val melodyRms = FloatArray(frames) { i -> 0.08f + 0.04f * kotlin.math.sin(i * 0.05f) }
        val melodyPeak = FloatArray(frames) { i -> melodyRms[i] * 3.8f }
        val melodyHf = FloatArray(frames) { i -> 0.02f + 0.008f * kotlin.math.sin(i * 0.05f) }

        val melodyFeatures = AcousticVibeAnalyzer.analyzeEnvelope(
            rms = melodyRms,
            peak = melodyPeak,
            hfRms = melodyHf,
            frameCount = frames,
            envelopeHz = 50,
            metadataHint = SongVibe.NEUTRAL,
        )
        assertTrue(melodyFeatures.vibeClass.isCalmFamily)
        assertTrue(melodyFeatures.energyScore <= 48)
    }

    @Test
    fun `AUTO_SMART curates vibe and language matched tracks anchored to seedMetadata`() = runTest {
        val controller = SessionVibeController(
            isSmartVibeEnabledProvider = { true },
            isBeastModeActiveProvider = { false },
        )
        val seed = makeMetadata("seed_ml", "Pavizha Mazha", "K.S. Harisankar")
        controller.onUserStartQueue(seed)

        val candidates = listOf(
            makeItem("k1", "Arabic Kuthu", "Anirudh Ravichander"),
            makeItem("k2", "Adichupoli Party DJ Remix", "DJ Mashup"),
            makeItem("m1", "Malare", "Vijay Yesudas"),
            makeItem("m2", "Darshana", "Hesham Abdul Wahab"),
        )

        // Pass an unrelated item at the tail of existingItems to ensure curation does NOT drift from anchor seed.
        val result = VibeQueueCurator.curateItems(
            candidates = candidates,
            existingItems = listOf(makeItem(seed), makeItem("drift", "Illuminati", "Sushin Shyam")),
            sessionVibeController = controller,
            vibeProfileDao = null,
        )

        assertEquals(setOf("m1", "m2"), result.accepted.map { it.mediaId }.toSet())
    }

    @Test
    fun `filterPoolBBySeedVibe drops off-vibe and off-language related tracks`() {
        val seed = makeMetadata("seed_ml", "Pavizha Mazha", "K.S. Harisankar")
        val related = listOf(
            makeItem("p1", "Arabic Kuthu", "Anirudh Ravichander"),
            makeItem("p2", "Illuminati", "Sushin Shyam"),
            makeItem("m1", "Malare", "Vijay Yesudas"),
        )

        val gated = VibeQueueCurator.filterPoolBBySeedVibe(
            relatedItems = related,
            seedMetadata = seed,
        )

        assertEquals(listOf("m1"), gated.map { it.mediaId })
    }

    @Test
    fun `acoustic audio processor passes pcm bytes through bit-identically`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val processor = AcousticVibeAudioProcessor(
            scope = TestScope(dispatcher),
            computeDispatcher = dispatcher,
            onProfileComputed = { _, _ -> },
        )
        processor.configure(AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.onTrackChanged(
            mediaId = "track_1",
            durationSec = 30,
            initialPositionMs = 10_000L,
            metadataHint = SongVibe.NEUTRAL,
            languageHint = LanguageTag.ML,
            alreadyHighConfidence = false,
            batterySaverActive = false,
        )

        val sampleCount = 512
        val inputBytes = ByteArray(sampleCount * 2)
        val bb = ByteBuffer.wrap(inputBytes).order(ByteOrder.nativeOrder())
        for (i in 0 until sampleCount) {
            bb.putShort(((i * 137) % 16000 - 8000).toShort())
        }
        bb.rewind()

        processor.queueInput(bb)
        val output = processor.output
        assertEquals(inputBytes.size, output.remaining())
        val outBytes = ByteArray(output.remaining())
        output.get(outBytes)
        assertTrue(inputBytes.contentEquals(outBytes))
        advanceUntilIdle()
    }
}
