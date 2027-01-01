/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.lyrics

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.constants.EnableLastWaveOriginalsKey
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

@Serializable
internal data class LastWaveOriginalsResponse(
    val durationMs: Long = 0L,
    val lines: List<LastWaveOriginalsLine> = emptyList(),
)

@Serializable
internal data class LastWaveOriginalsLine(
    val start: Long,
    val end: Long? = null,
    val text: String,
    val isBg: Boolean = false,
    val vocalist: String? = null,
    val romanized: String? = null,
    val words: List<LastWaveOriginalsWord> = emptyList(),
)

@Serializable
internal data class LastWaveOriginalsWord(
    val text: String,
    val start: Long,
    val end: Long? = null,
)

/**
 * Fetches rich word- and line-synced lyrics from the official LastWave Originals API
 * (`https://clashgram.org/v1/lyrics`) and encodes them cleanly as TTML for Ozone's parser.
 */
object LastWaveOriginalsLyricsProvider : LyricsProvider {
    private const val ENDPOINT_URL = "https://clashgram.org/v1/lyrics"
    private val YT_VIDEO_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    override val name: String = "LastWave Originals"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableLastWaveOriginalsKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        album: String?,
        duration: Int,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val ytId = id.trim().takeIf { YT_VIDEO_ID_REGEX.matches(it) }
            val q = LyricsQueryNormalizer.cleanQuery(title, artist, album)
            if ((q.title.isBlank() || q.fullCleanArtist.isBlank()) && ytId == null) {
                error("Insufficient metadata for LastWave Originals lookup")
            }

            val urlBuilder = ENDPOINT_URL.toHttpUrl().newBuilder()
            q.title.takeIf { it.isNotBlank() }?.let { urlBuilder.addQueryParameter("title", it) }
            q.fullCleanArtist.takeIf { it.isNotBlank() }?.let { urlBuilder.addQueryParameter("artist", it) }
            q.album?.takeIf { it.isNotBlank() }?.let { urlBuilder.addQueryParameter("album", it) }
            if (duration > 0) {
                urlBuilder.addQueryParameter("duration", duration.toString())
            }
            ytId?.let { urlBuilder.addQueryParameter("yt_id", it) }

            val request =
                Request.Builder()
                    .url(urlBuilder.build())
                    .header("User-Agent", "OzonePlayer/1.0 (https://github.com/aswadhkrishna/OzonePlayer)")
                    .header("Accept", "application/json")
                    .get()
                    .build()

            val body =
                SharedLyricsEngine.okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code}")
                    }
                    response.body?.string()?.takeIf { it.isNotBlank() } ?: error("Empty response body")
                }

            val parsed = json.decodeFromString<LastWaveOriginalsResponse>(body)
            if (duration > 0 && parsed.durationMs > 0L) {
                val candSec = (parsed.durationMs / 1000L).toInt()
                if (!LyricsQueryNormalizer.durationMatches(duration, candSec, maxDeltaSec = 6)) {
                    error("Duration mismatch: query=$duration, returned=$candSec")
                }
            }
            convertToTtml(parsed) ?: error("No usable lyrics returned")
        }.onFailure { throwable ->
            if (throwable is CancellationException) throw throwable
        }
    }

    internal fun convertToTtml(response: LastWaveOriginalsResponse): String? {
        val entries = response.lines.filter { it.text.isNotBlank() }.sortedBy { it.start }
        if (entries.isEmpty()) return null

        val hasWordTimings = entries.any { entry -> entry.words.any { it.text.isNotBlank() } }
        val timingAttr = if (hasWordTimings) "Word" else "Line"
        val hasSecondVocalist = entries.any { it.vocalist == "v2" }
        val maxEndMs =
            maxOf(
                response.durationMs,
                entries.lastOrNull()?.let { it.end ?: (it.start + 4_000L) } ?: 0L,
            ).coerceAtLeast(1L)

        return buildString {
            append("""<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="$timingAttr">""")
            append("<head><metadata>")
            append("""<ttm:agent type="person" xml:id="v1"/>""")
            if (hasSecondVocalist) {
                append("""<ttm:agent type="person" xml:id="v2"/>""")
            }
            append("</metadata></head>")
            append("""<body dur="${maxEndMs}ms"><div>""")

            entries.forEachIndexed { index, entry ->
                val nextStart = entries.asSequence().drop(index + 1).firstOrNull { it.start > entry.start }?.start
                val lineEnd = (entry.end ?: nextStart ?: maxEndMs).coerceAtLeast(entry.start + 100L)
                val agent = if (entry.vocalist == "v2") "v2" else "v1"

                append("""<p begin="${entry.start}ms" end="${lineEnd}ms" ttm:agent="$agent" itunes:key="L${index + 1}">""")
                if (entry.isBg) {
                    append("""<span ttm:role="x-bg">""")
                }

                val wordPieces = entry.words.withIndex().filter { it.value.text.isNotBlank() }
                if (wordPieces.isEmpty()) {
                    append(escapeXml(entry.text.trim()))
                } else {
                    var cursor = 0
                    wordPieces.forEachIndexed { wordIndex, piece ->
                        val word = piece.value
                        val cleanWord = word.text.trim()
                        val idx = entry.text.indexOf(cleanWord, cursor)
                        val separated =
                            if (idx >= 0) {
                                entry.text.substring(cursor, idx).any { it.isWhitespace() }
                            } else {
                                word.text.first().isWhitespace() ||
                                    wordPieces.getOrNull(wordIndex - 1)?.let { prev ->
                                        entry.text.indexOf(prev.value.text.trim()) >= 0 ||
                                            entry.words.subList(prev.index, piece.index)
                                                .any { it.text.lastOrNull()?.isWhitespace() == true }
                                    } == true
                            }
                        if (wordIndex > 0 && separated) {
                            append(' ')
                        }
                        if (idx >= 0) {
                            cursor = idx + cleanWord.length
                        }
                        val wordEnd = (word.end ?: wordPieces.getOrNull(wordIndex + 1)?.value?.start ?: lineEnd)
                            .coerceAtLeast(word.start + 40L)
                        append("""<span begin="${word.start}ms" end="${wordEnd}ms">""")
                        append(escapeXml(cleanWord))
                        append("</span>")
                    }
                }

                if (entry.isBg) {
                    append("</span>")
                }
                append("</p>")
            }

            append("</div></body></tt>")
        }
    }

    private fun escapeXml(input: String): String =
        buildString(input.length + 8) {
            input.forEach { ch ->
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&apos;")
                    else -> append(ch)
                }
            }
        }
}
