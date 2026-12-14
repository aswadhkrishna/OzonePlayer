/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.text.TextPaint
import android.text.TextUtils
import android.view.Choreographer
import android.view.SurfaceHolder
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.constants.LiveWallpaperBottomInsetKey
import moe.rukamori.archivetune.constants.LiveWallpaperIdleImageVersionKey
import moe.rukamori.archivetune.constants.LiveWallpaperMode
import moe.rukamori.archivetune.constants.LiveWallpaperModeKey
import moe.rukamori.archivetune.constants.LiveWallpaperSafeZoneEnabledKey
import moe.rukamori.archivetune.constants.LiveWallpaperTopInsetKey
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.LyricsAnimationStyleKey
import moe.rukamori.archivetune.extensions.toEnum
import moe.rukamori.archivetune.utils.dataStore

internal interface LyricsWallpaperRenderer {
    fun onSurfaceSizeChanged(
        width: Int,
        height: Int,
        safeTopPx: Float,
        safeBottomPx: Float,
    )

    fun draw(
        canvas: Canvas,
        snapshot: WallpaperPlaybackSnapshot,
        positionMs: Long,
        nowElapsedMs: Long,
        alpha: Float,
    )

    fun reset() {}

    fun release() {}
}

/**
 * Native Android [WallpaperService] rendering OzonePlayer's live synced lyrics
 * directly onto a hardware-accelerated surface when music is playing, and resting
 * with zero frame-loop CPU usage on the user's idle static wallpaper (or OLED black)
 * whenever paused, stopped, or invisible.
 */
class OzoneLyricsWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = LyricsWallpaperEngine()

    companion object {
        const val IDLE_WALLPAPER_FILENAME = "live_wallpaper_idle.jpg"
        private const val CROSSFADE_DURATION_MS = 550f
        private const val PAUSE_HOLD_DELAY_MS = 1200L

        fun idleWallpaperFile(context: Context): File = File(context.filesDir, IDLE_WALLPAPER_FILENAME)
    }

    private inner class LyricsWallpaperEngine : Engine() {
        private val engineJob = SupervisorJob()
        private val engineScope = CoroutineScope(engineJob + Dispatchers.Main.immediate)
        private val choreographer = Choreographer.getInstance()

        private var surfaceValid = false
        private var isVisible = false
        private var surfaceWidth = 0
        private var surfaceHeight = 0

        private var safeTopPx = 0f
        private var safeBottomPx = 0f
        private var lastSafeZoneEnabled = true
        private var lastTopInset = 0.28f
        private var lastBottomInset = 0.16f

        private var idleBitmap: Bitmap? = null
        private var loadedIdleVersion = Long.MIN_VALUE
        private var loadedIdleWidth = 0
        private var loadedIdleHeight = 0
        private val idleDrawMatrix = Matrix()
        private val idleBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private var idleLoadJob: Job? = null

        private val scrimPaint = Paint()
        private val captionTitlePaint =
            TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = Color.WHITE
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                setShadowLayer(8f, 0f, 2f, Color.argb(170, 0, 0, 0))
            }
        private val captionArtistPaint =
            TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = Color.argb(205, 232, 236, 244)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                setShadowLayer(6f, 0f, 1.5f, Color.argb(160, 0, 0, 0))
            }

        private var lyricsFadeAlpha = 0f
        private var lyricsFadeStartAlpha = 0f
        private var lyricsFadeTargetAlpha = 0f
        private var lyricsFadeStartElapsedMs = 0L

        private var idleDimAlpha = 0f
        private var idleDimStartAlpha = 0f
        private var idleDimTargetAlpha = 0f
        private var idleDimStartElapsedMs = 0L

        private var pauseHoldJob: Job? = null
        private var frameScheduled = false
        private var latestSnapshot: WallpaperPlaybackSnapshot = LyricsWallpaperBridge.currentSnapshot

        private var typeGardenRenderer: TypeGardenWallpaperRenderer? = null
        private var bookHighlightRenderer: BookHighlightWallpaperRenderer? = null
        private var activeRenderer: LyricsWallpaperRenderer? = null

        private val frameCallback =
            Choreographer.FrameCallback {
                frameScheduled = false
                if (!isVisible || !surfaceValid) return@FrameCallback
                val nowElapsedMs = SystemClock.elapsedRealtime()
                stepTransitions(nowElapsedMs)
                drawFrame(nowElapsedMs)
                if (shouldKeepFrameLoopRunning()) {
                    scheduleNextFrame()
                }
            }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            LyricsWallpaperBridge.onEngineCreated()

            engineScope.launch {
                applicationContext.dataStore.data
                    .map { prefs ->
                        WallpaperPrefSlice(
                            playerStyle =
                                prefs[LyricsAnimationStyleKey]?.toEnum(LyricsAnimationStyle.TYPE_GARDEN)
                                    ?: LyricsAnimationStyle.TYPE_GARDEN,
                            mode =
                                prefs[LiveWallpaperModeKey]?.toEnum(LiveWallpaperMode.FOLLOW_PLAYER)
                                    ?: LiveWallpaperMode.FOLLOW_PLAYER,
                            safeZoneEnabled = prefs[LiveWallpaperSafeZoneEnabledKey] ?: true,
                            topInset = (prefs[LiveWallpaperTopInsetKey] ?: 0.28f).coerceIn(0.15f, 0.42f),
                            bottomInset = (prefs[LiveWallpaperBottomInsetKey] ?: 0.16f).coerceIn(0.08f, 0.28f),
                            idleVersion = prefs[LiveWallpaperIdleImageVersionKey] ?: 0L,
                        )
                    }
                    .distinctUntilChanged()
                    .collect { pref ->
                        LyricsWallpaperBridge.updatePreferences(
                            activePlayerStyle = pref.playerStyle,
                            wallpaperMode = pref.mode,
                            safeZoneEnabled = pref.safeZoneEnabled,
                            topInsetFraction = pref.topInset,
                            bottomInsetFraction = pref.bottomInset,
                            idleImageVersion = pref.idleVersion,
                        )
                    }
            }

            engineScope.launch {
                LyricsWallpaperBridge.snapshot.collect { snap ->
                    onSnapshotUpdated(snap)
                }
            }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            surfaceValid = true
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int,
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceValid = width > 0 && height > 0
            surfaceWidth = width
            surfaceHeight = height
            recomputeSafeZoneAndNotify(latestSnapshot)
            updateIdleDrawMatrix()
            reloadIdleBitmapIfNeeded(latestSnapshot.idleImageVersion, force = false)
            if (isVisible && surfaceValid) {
                drawFrame(SystemClock.elapsedRealtime())
                ensureFrameLoop()
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            isVisible = visible
            if (!visible) {
                stopFrameLoop()
            } else if (surfaceValid && surfaceWidth > 0 && surfaceHeight > 0) {
                val now = SystemClock.elapsedRealtime()
                stepTransitions(now)
                drawFrame(now)
                ensureFrameLoop()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            surfaceValid = false
            stopFrameLoop()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            stopFrameLoop()
            pauseHoldJob?.cancel()
            idleLoadJob?.cancel()
            engineScope.cancel()
            activeRenderer = null
            typeGardenRenderer?.release()
            typeGardenRenderer = null
            bookHighlightRenderer?.release()
            bookHighlightRenderer = null
            idleBitmap?.let { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
            idleBitmap = null
            LyricsWallpaperBridge.onEngineDestroyed()
            super.onDestroy()
        }

        private fun onSnapshotUpdated(newSnap: WallpaperPlaybackSnapshot) {
            val prevSnap = latestSnapshot
            latestSnapshot = newSnap

            if (newSnap.idleImageVersion != loadedIdleVersion) {
                reloadIdleBitmapIfNeeded(newSnap.idleImageVersion, force = true)
            }

            if (
                newSnap.safeZoneEnabled != lastSafeZoneEnabled ||
                newSnap.topInsetFraction != lastTopInset ||
                newSnap.bottomInsetFraction != lastBottomInset
            ) {
                recomputeSafeZoneAndNotify(newSnap)
            }

            if (prevSnap.songId != newSnap.songId) {
                activeRenderer?.reset()
            }
            ensureActiveRenderer(newSnap)

            val nowElapsedMs = SystemClock.elapsedRealtime()
            val hasPlayingSynced = newSnap.isPlaying && newSnap.syncedLines.isNotEmpty()
            val hasPlayingNoLyrics = newSnap.isPlaying && newSnap.syncedLines.isEmpty() && !newSnap.songId.isNullOrBlank()

            when {
                hasPlayingSynced -> {
                    pauseHoldJob?.cancel()
                    pauseHoldJob = null
                    startLyricsFade(target = 1f, nowElapsedMs = nowElapsedMs)
                    startIdleDimFade(target = 0f, nowElapsedMs = nowElapsedMs)
                }
                hasPlayingNoLyrics -> {
                    pauseHoldJob?.cancel()
                    pauseHoldJob = null
                    startLyricsFade(target = 0f, nowElapsedMs = nowElapsedMs)
                    startIdleDimFade(target = 1f, nowElapsedMs = nowElapsedMs)
                }
                newSnap.songId.isNullOrBlank() -> {
                    pauseHoldJob?.cancel()
                    pauseHoldJob = null
                    startLyricsFade(target = 0f, nowElapsedMs = nowElapsedMs)
                    startIdleDimFade(target = 0f, nowElapsedMs = nowElapsedMs)
                }
                else -> {
                    // Paused on an active track: hold for ~1200ms before fading cleanly back to idle
                    // so brief pauses/seeks do not flicker. Choreographer stays asleep during hold.
                    val needsReturnToIdle = lyricsFadeTargetAlpha > 0.001f || idleDimTargetAlpha > 0.001f
                    if (needsReturnToIdle && pauseHoldJob?.isActive != true) {
                        pauseHoldJob =
                            engineScope.launch {
                                delay(PAUSE_HOLD_DELAY_MS)
                                val snapAfterHold = latestSnapshot
                                if (!snapAfterHold.isPlaying) {
                                    val now = SystemClock.elapsedRealtime()
                                    startLyricsFade(target = 0f, nowElapsedMs = now)
                                    startIdleDimFade(target = 0f, nowElapsedMs = now)
                                    if (isVisible && surfaceValid) {
                                        drawFrame(now)
                                        ensureFrameLoop()
                                    }
                                }
                            }
                    }
                }
            }

            if (isVisible && surfaceValid && surfaceWidth > 0 && surfaceHeight > 0) {
                drawFrame(nowElapsedMs)
                ensureFrameLoop()
            }
        }

        private fun recomputeSafeZoneAndNotify(snap: WallpaperPlaybackSnapshot) {
            lastSafeZoneEnabled = snap.safeZoneEnabled
            lastTopInset = snap.topInsetFraction
            lastBottomInset = snap.bottomInsetFraction
            if (surfaceWidth <= 0 || surfaceHeight <= 0) return

            val h = surfaceHeight.toFloat()
            if (snap.safeZoneEnabled) {
                safeTopPx = h * snap.topInsetFraction.coerceIn(0.15f, 0.42f)
                safeBottomPx = h * (1f - snap.bottomInsetFraction.coerceIn(0.08f, 0.28f))
            } else {
                safeTopPx = h * 0.08f
                safeBottomPx = h * 0.92f
            }
            if (safeBottomPx < safeTopPx + 120f) {
                safeBottomPx = (safeTopPx + 120f).coerceAtMost(h)
            }
            typeGardenRenderer?.onSurfaceSizeChanged(surfaceWidth, surfaceHeight, safeTopPx, safeBottomPx)
            bookHighlightRenderer?.onSurfaceSizeChanged(surfaceWidth, surfaceHeight, safeTopPx, safeBottomPx)
        }

        private fun ensureActiveRenderer(snap: WallpaperPlaybackSnapshot): LyricsWallpaperRenderer {
            val target: LyricsWallpaperRenderer =
                if (snap.resolvedStyle() == LiveWallpaperMode.BOOK_HIGHLIGHT) {
                    bookHighlightRenderer ?: BookHighlightWallpaperRenderer(applicationContext).also {
                        bookHighlightRenderer = it
                        if (surfaceWidth > 0 && surfaceHeight > 0) {
                            it.onSurfaceSizeChanged(surfaceWidth, surfaceHeight, safeTopPx, safeBottomPx)
                        }
                    }
                } else {
                    typeGardenRenderer ?: TypeGardenWallpaperRenderer(applicationContext).also {
                        typeGardenRenderer = it
                        if (surfaceWidth > 0 && surfaceHeight > 0) {
                            it.onSurfaceSizeChanged(surfaceWidth, surfaceHeight, safeTopPx, safeBottomPx)
                        }
                    }
                }
            if (activeRenderer !== target) {
                activeRenderer = target
                if (surfaceWidth > 0 && surfaceHeight > 0) {
                    target.onSurfaceSizeChanged(surfaceWidth, surfaceHeight, safeTopPx, safeBottomPx)
                }
                target.reset()
            }
            return target
        }

        private fun startLyricsFade(
            target: Float,
            nowElapsedMs: Long,
        ) {
            if (lyricsFadeTargetAlpha == target) return
            lyricsFadeStartAlpha = lyricsFadeAlpha
            lyricsFadeTargetAlpha = target
            lyricsFadeStartElapsedMs = nowElapsedMs
        }

        private fun startIdleDimFade(
            target: Float,
            nowElapsedMs: Long,
        ) {
            if (idleDimTargetAlpha == target) return
            idleDimStartAlpha = idleDimAlpha
            idleDimTargetAlpha = target
            idleDimStartElapsedMs = nowElapsedMs
        }

        private fun isLyricsTransitioning(): Boolean =
            kotlin.math.abs(lyricsFadeAlpha - lyricsFadeTargetAlpha) > 0.002f

        private fun isIdleDimTransitioning(): Boolean =
            kotlin.math.abs(idleDimAlpha - idleDimTargetAlpha) > 0.002f

        private fun stepTransitions(nowElapsedMs: Long) {
            if (isLyricsTransitioning()) {
                val rawT = ((nowElapsedMs - lyricsFadeStartElapsedMs) / CROSSFADE_DURATION_MS).coerceIn(0f, 1f)
                val eased = cubicInOut(rawT)
                lyricsFadeAlpha = lyricsFadeStartAlpha + (lyricsFadeTargetAlpha - lyricsFadeStartAlpha) * eased
                if (rawT >= 1f) {
                    lyricsFadeAlpha = lyricsFadeTargetAlpha
                }
            } else {
                lyricsFadeAlpha = lyricsFadeTargetAlpha
            }

            if (isIdleDimTransitioning()) {
                val rawT = ((nowElapsedMs - idleDimStartElapsedMs) / CROSSFADE_DURATION_MS).coerceIn(0f, 1f)
                val eased = cubicInOut(rawT)
                idleDimAlpha = idleDimStartAlpha + (idleDimTargetAlpha - idleDimStartAlpha) * eased
                if (rawT >= 1f) {
                    idleDimAlpha = idleDimTargetAlpha
                }
            } else {
                idleDimAlpha = idleDimTargetAlpha
            }
        }

        private fun shouldKeepFrameLoopRunning(): Boolean {
            if (!isVisible || !surfaceValid || surfaceWidth <= 0 || surfaceHeight <= 0) return false
            if (isLyricsTransitioning() || isIdleDimTransitioning()) return true
            val snap = latestSnapshot
            return snap.isPlaying && snap.syncedLines.isNotEmpty() && lyricsFadeAlpha > 0.002f
        }

        private fun ensureFrameLoop() {
            if (shouldKeepFrameLoopRunning()) {
                scheduleNextFrame()
            } else {
                stopFrameLoop()
            }
        }

        private fun scheduleNextFrame() {
            if (frameScheduled) return
            frameScheduled = true
            choreographer.postFrameCallback(frameCallback)
        }

        private fun stopFrameLoop() {
            if (!frameScheduled) return
            frameScheduled = false
            choreographer.removeFrameCallback(frameCallback)
        }

        private fun drawFrame(nowElapsedMs: Long) {
            val holder = surfaceHolder
            val surface = holder.surface
            if (surface == null || !surface.isValid || surfaceWidth <= 0 || surfaceHeight <= 0) return

            val canvas =
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        holder.lockHardwareCanvas()
                    } else {
                        holder.lockCanvas()
                    }
                } catch (_: Throwable) {
                    null
                } ?: return

            try {
                renderScene(canvas, nowElapsedMs)
            } finally {
                try {
                    holder.unlockCanvasAndPost(canvas)
                } catch (_: Throwable) {
                }
            }
        }

        private fun renderScene(
            canvas: Canvas,
            nowElapsedMs: Long,
        ) {
            val snap = latestSnapshot
            val showIdleLayer = lyricsFadeAlpha < 0.998f
            if (showIdleLayer) {
                canvas.drawColor(Color.BLACK)
                val bmp = idleBitmap
                if (bmp != null && !bmp.isRecycled) {
                    idleBitmapPaint.alpha = ((1f - lyricsFadeAlpha) * 255f).roundToInt().coerceIn(0, 255)
                    canvas.drawBitmap(bmp, idleDrawMatrix, idleBitmapPaint)
                }
                if (idleDimAlpha > 0.005f) {
                    val effectiveDim = idleDimAlpha * (1f - lyricsFadeAlpha)
                    scrimPaint.color = Color.argb((effectiveDim * 82f).roundToInt().coerceIn(0, 255), 0, 0, 0)
                    canvas.drawRect(0f, 0f, surfaceWidth.toFloat(), surfaceHeight.toFloat(), scrimPaint)
                    if (snap.title.isNotBlank()) {
                        drawNoLyricsCaption(canvas, snap, effectiveDim)
                    }
                }
            }

            if (lyricsFadeAlpha > 0.005f && snap.syncedLines.isNotEmpty()) {
                val positionMs = snap.currentPositionMs(nowElapsedMs)
                ensureActiveRenderer(snap).draw(
                    canvas = canvas,
                    snapshot = snap,
                    positionMs = positionMs,
                    nowElapsedMs = nowElapsedMs,
                    alpha = lyricsFadeAlpha,
                )
            }
        }

        private fun drawNoLyricsCaption(
            canvas: Canvas,
            snap: WallpaperPlaybackSnapshot,
            alpha: Float,
        ) {
            val marginH = surfaceWidth * 0.07f
            val densityScale = resources.displayMetrics.density
            captionTitlePaint.textSize = 15f * densityScale
            captionArtistPaint.textSize = 12.5f * densityScale
            captionTitlePaint.alpha = (alpha * 225f).roundToInt().coerceIn(0, 255)
            captionArtistPaint.alpha = (alpha * 175f).roundToInt().coerceIn(0, 255)

            val maxW = (surfaceWidth - marginH * 2f).coerceAtLeast(80f)
            val titleText = TextUtils.ellipsize(snap.title, captionTitlePaint, maxW, TextUtils.TruncateAt.END).toString()
            val artistText =
                if (snap.artist.isNotBlank()) {
                    TextUtils.ellipsize(snap.artist, captionArtistPaint, maxW, TextUtils.TruncateAt.END).toString()
                } else {
                    ""
                }

            val bottomAnchor = (if (safeBottomPx > 0f) safeBottomPx else surfaceHeight * 0.84f) - 10f * densityScale
            if (artistText.isNotEmpty()) {
                canvas.drawText(artistText, marginH, bottomAnchor, captionArtistPaint)
                canvas.drawText(titleText, marginH, bottomAnchor - 19f * densityScale, captionTitlePaint)
            } else {
                canvas.drawText(titleText, marginH, bottomAnchor, captionTitlePaint)
            }
        }

        private fun reloadIdleBitmapIfNeeded(
            version: Long,
            force: Boolean,
        ) {
            val reqW = surfaceWidth
            val reqH = surfaceHeight
            if (reqW <= 0 || reqH <= 0) return
            if (!force && loadedIdleVersion == version && loadedIdleWidth == reqW && loadedIdleHeight == reqH) {
                return
            }
            loadedIdleVersion = version
            loadedIdleWidth = reqW
            loadedIdleHeight = reqH

            idleLoadJob?.cancel()
            idleLoadJob =
                engineScope.launch {
                    val decoded =
                        withContext(Dispatchers.IO) {
                            decodeSampledIdleBitmap(applicationContext, reqW, reqH)
                        }
                    val previous = idleBitmap
                    idleBitmap = decoded
                    updateIdleDrawMatrix()
                    if (previous != null && previous !== decoded && !previous.isRecycled) {
                        previous.recycle()
                    }
                    if (isVisible && surfaceValid) {
                        drawFrame(SystemClock.elapsedRealtime())
                    }
                }
        }

        private fun updateIdleDrawMatrix() {
            val bmp = idleBitmap ?: return
            if (bmp.isRecycled || surfaceWidth <= 0 || surfaceHeight <= 0) return
            val bw = bmp.width.toFloat().coerceAtLeast(1f)
            val bh = bmp.height.toFloat().coerceAtLeast(1f)
            val sw = surfaceWidth.toFloat()
            val sh = surfaceHeight.toFloat()
            val scale = max(sw / bw, sh / bh)
            val dx = (sw - bw * scale) * 0.5f
            val dy = (sh - bh * scale) * 0.5f
            idleDrawMatrix.reset()
            idleDrawMatrix.setScale(scale, scale)
            idleDrawMatrix.postTranslate(dx, dy)
        }
    }
}

private data class WallpaperPrefSlice(
    val playerStyle: LyricsAnimationStyle,
    val mode: LiveWallpaperMode,
    val safeZoneEnabled: Boolean,
    val topInset: Float,
    val bottomInset: Float,
    val idleVersion: Long,
)

private fun cubicInOut(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return if (c < 0.5f) {
        4f * c * c * c
    } else {
        val f = -2f * c + 2f
        1f - (f * f * f) * 0.5f
    }
}

private fun decodeSampledIdleBitmap(
    context: Context,
    targetW: Int,
    targetH: Int,
): Bitmap? {
    val file = OzoneLyricsWallpaperService.idleWallpaperFile(context)
    if (!file.isFile || file.length() <= 0L) return null
    return runCatching {
        val bounds =
            BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return@runCatching null

        var sampleSize = 1
        while ((srcW / (sampleSize * 2)) >= targetW && (srcH / (sampleSize * 2)) >= targetH) {
            sampleSize *= 2
        }
        val decodeOpts =
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }.getOrNull()
}
