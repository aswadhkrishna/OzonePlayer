/*
 * Ozone Player (2026)
 * Home Impression Cooldown, Refresh Epoch/Seed & 7-Day Related-Map TTL Store
 * SharedPreferences-backed (zero Room schema changes).
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import android.content.Context
import android.content.SharedPreferences
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicInteger

internal object HomeImpressionStore {
    private const val PREFS_NAME = "ozone_home_impressions"
    private const val KEY_ENTRIES = "impressions_v1"
    private const val KEY_EPOCH = "refresh_epoch_v1"
    private const val KEY_RELATED_TTL = "related_map_ttl_v1"

    private const val MAX_IMPRESSIONS = 150
    private const val MAX_RELATED_TTL_ENTRIES = 500
    const val IMPRESSION_WINDOW_MS = 24L * 60L * 60L * 1000L
    const val RECENT_HALF_WINDOW_MS = 12L * 60L * 60L * 1000L
    const val RELATED_MAP_TTL_MS = 7L * 24L * 60L * 60L * 1000L

    private data class ImpressionEntry(
        val trackId: String,
        val shownCount: Int,
        val lastShownMs: Long,
    )

    private val lock = Any()
    private val impressions = LinkedHashMap<String, ImpressionEntry>(MAX_IMPRESSIONS + 8)
    private val relatedTimestamps = LinkedHashMap<String, Long>(MAX_RELATED_TTL_ENTRIES + 16)
    private val epochCounter = AtomicInteger(1)
    private val sessionSalt: Long = System.nanoTime()

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var loaded = false

    fun initialize(context: Context) {
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            if (!loaded) {
                loadLocked()
                loaded = true
            }
        }
    }

    fun currentRefreshEpoch(): Int = epochCounter.get()

    fun nextRefreshEpoch(): Int {
        val next = epochCounter.incrementAndGet()
        synchronized(lock) {
            prefs?.edit()?.putInt(KEY_EPOCH, next)?.apply()
        }
        return next
    }

    fun currentRefreshSeed(): Long {
        val epoch = epochCounter.get().toLong()
        return (epoch * -7046029254386353131L) xor sessionSalt
    }

    fun recordShown(
        trackIds: Collection<String>,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (trackIds.isEmpty()) return
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            for (rawId in trackIds) {
                val id = rawId.trim()
                if (id.isEmpty()) continue
                val prev = impressions.remove(id)
                val nextCount = ((prev?.shownCount ?: 0) + 1).coerceAtMost(10)
                impressions[id] = ImpressionEntry(
                    trackId = id,
                    shownCount = nextCount,
                    lastShownMs = nowMs,
                )
            }
            trimImpressionsLocked()
            persistImpressionsLocked()
        }
    }

    fun cooldownPenalty(
        trackId: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): Float {
        val id = trackId?.trim().orEmpty()
        if (id.isEmpty()) return 0f
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            val entry = impressions[id] ?: return 0f
            return computePenalty(entry, nowMs)
        }
    }

    fun penaltiesSnapshot(nowMs: Long = System.currentTimeMillis()): Map<String, Float> =
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            if (impressions.isEmpty()) return emptyMap()
            val map = HashMap<String, Float>(impressions.size)
            for ((id, entry) in impressions) {
                val p = computePenalty(entry, nowMs)
                if (p < 0f) map[id] = p
            }
            map
        }

    fun isRelatedMappingStale(
        songId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val id = songId.trim()
        if (id.isEmpty()) return false
        synchronized(lock) {
            val ts = relatedTimestamps[id] ?: return true
            return (nowMs - ts) >= RELATED_MAP_TTL_MS
        }
    }

    fun markRelatedMappingRefreshed(
        songId: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val id = songId.trim()
        if (id.isEmpty()) return
        synchronized(lock) {
            relatedTimestamps.remove(id)
            relatedTimestamps[id] = nowMs
            val it = relatedTimestamps.entries.iterator()
            while (relatedTimestamps.size > MAX_RELATED_TTL_ENTRIES && it.hasNext()) {
                it.next()
                it.remove()
            }
            persistRelatedTtlLocked()
        }
    }

    fun clearForTest() {
        synchronized(lock) {
            impressions.clear()
            relatedTimestamps.clear()
            epochCounter.set(1)
            loaded = true
            prefs?.edit()?.clear()?.apply()
        }
    }

    private fun computePenalty(
        entry: ImpressionEntry,
        nowMs: Long,
    ): Float {
        val ageMs = (nowMs - entry.lastShownMs).coerceAtLeast(0L)
        if (ageMs >= IMPRESSION_WINDOW_MS) return 0f
        if (ageMs < RECENT_HALF_WINDOW_MS) {
            return if (entry.shownCount >= 2) -30f else -18f
        }
        val remainingFraction = (IMPRESSION_WINDOW_MS - ageMs).toFloat() / RECENT_HALF_WINDOW_MS.toFloat()
        return -18f * remainingFraction.coerceIn(0f, 1f)
    }

    private fun pruneExpiredLocked(nowMs: Long) {
        val cutoff = nowMs - IMPRESSION_WINDOW_MS
        val it = impressions.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value.lastShownMs < cutoff) {
                it.remove()
            }
        }
    }

    private fun trimImpressionsLocked() {
        val it = impressions.entries.iterator()
        while (impressions.size > MAX_IMPRESSIONS && it.hasNext()) {
            it.next()
            it.remove()
        }
    }

    private fun loadLocked() {
        val p = prefs ?: return
        val savedEpoch = p.getInt(KEY_EPOCH, 1).coerceAtLeast(1)
        epochCounter.set(savedEpoch)

        val nowMs = System.currentTimeMillis()
        val cutoff = nowMs - IMPRESSION_WINDOW_MS
        val raw = p.getString(KEY_ENTRIES, null).orEmpty()
        if (raw.isNotBlank()) {
            raw.split('\n').forEach { line ->
                val parts = line.split('\t')
                if (parts.size < 3) return@forEach
                val id = parts[0]
                val count = parts[1].toIntOrNull() ?: return@forEach
                val ts = parts[2].toLongOrNull() ?: return@forEach
                if (id.isNotBlank() && ts >= cutoff) {
                    impressions[id] = ImpressionEntry(id, count.coerceAtLeast(1), ts)
                }
            }
            trimImpressionsLocked()
        }

        val rawTtl = p.getString(KEY_RELATED_TTL, null).orEmpty()
        if (rawTtl.isNotBlank()) {
            rawTtl.split('\n').forEach { line ->
                val parts = line.split('\t')
                if (parts.size < 2) return@forEach
                val id = parts[0]
                val ts = parts[1].toLongOrNull() ?: return@forEach
                if (id.isNotBlank() && (nowMs - ts) < RELATED_MAP_TTL_MS) {
                    relatedTimestamps[id] = ts
                }
            }
        }
    }

    private fun persistImpressionsLocked() {
        val p = prefs ?: return
        val serialized = buildString {
            impressions.values.forEach { e ->
                append(e.trackId.replace('\t', ' ').replace('\n', ' '))
                append('\t')
                append(e.shownCount)
                append('\t')
                append(e.lastShownMs)
                append('\n')
            }
        }.trimEnd('\n')
        p.edit().putString(KEY_ENTRIES, serialized).apply()
    }

    private fun persistRelatedTtlLocked() {
        val p = prefs ?: return
        val serialized = buildString {
            relatedTimestamps.forEach { (id, ts) ->
                append(id.replace('\t', ' ').replace('\n', ' '))
                append('\t')
                append(ts)
                append('\n')
            }
        }.trimEnd('\n')
        p.edit().putString(KEY_RELATED_TTL, serialized).apply()
    }
}
