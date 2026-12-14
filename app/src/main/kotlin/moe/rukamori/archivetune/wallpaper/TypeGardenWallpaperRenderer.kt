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
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.DrawableRes
import java.lang.Character
import java.text.BreakIterator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.lyrics.LyricsEntry

/**
 * Native hardware-Canvas renderer porting [TypeGardenLyricsView] for Android's [WallpaperService]:
 * - 5 chapter-synced palettes with deterministic chapter map and 750ms ARGB morphing.
 * - Dual rotating corner flowers (`R.drawable.tg_flower_1..5`) strictly layered ABOVE lyric text.
 * - Lock-screen safe-zone auto-fitted `StaticLayout` (Typeface.SERIF Bold) preserving Malayalam,
 *   Tamil, Arabic, and Latin HarfBuzz shaping, revealed via a feathered Botanical Ink-Bloom
 *   gradient mask (DST_IN) + per-grapheme/word-band kinetic spring bloom (no `|` caret).
 * - Mulberry32 3-pass procedural vines/thorns/leaves/6-petal spiral roses + 3-state butterflies.
 */
internal class TypeGardenWallpaperRenderer(
    private val context: Context,
) : LyricsWallpaperRenderer {
    private val density = context.resources.displayMetrics.density
    private val scaledDensity = context.resources.displayMetrics.scaledDensity

    private var stageW = 0
    private var stageH = 0
    private var safeTop = 0f
    private var safeBottom = 0f

    // Async flower bitmap decoding (max ~512px) with procedural fallback while loading.
    private val flowerBitmaps = arrayOfNulls<Bitmap>(CHAPTER_THEMES.size)
    private val decodeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var decodeJob: Job? = null

    // Chapter tracking & 750ms palette / 650ms flower transition.
    private var cachedLinesRef: List<LyricsEntry> = emptyList()
    private var chapterMap: IntArray = IntArray(0)
    private var settledChapter = 0
    private var outgoingChapter = 0
    private var themeMorphStartMs = 0L
    private var themeMorphDone = true
    private var flowerMorphStartMs = 0L
    private var flowerMorphDone = true

    // Active & outgoing line snapshots (measured + procedural botany cached on line change).
    private var cachedAnchorIdx = -1
    private var cachedMeasured: WpMeasuredLyric? = null
    private var cachedBotany: WpGardenLine? = null

    private var outgoingMeasured: WpMeasuredLyric? = null
    private var outgoingBotany: WpGardenLine? = null
    private var outgoingLine: LyricsEntry? = null
    private var outgoingFrozenPosMs = 0L
    private var witherStartElapsedMs = 0L
    private var witherActive = false

    // Wall-clock animation counters (frozen cleanly when paused).
    private var lastFrameElapsedMs = -1L
    private var playElapsedMs = 0L
    private var idleElapsedSec = 0f

    // Pre-allocated drawing tools (zero per-frame heap allocations).
    private val bgPaint = Paint()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private val buttStrokePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
            strokeJoin = Paint.Join.ROUND
        }
    private val textPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    // Reusable saveLayer + feathered ink-dissolve shaders (positioned via Matrix).
    private val layerPaint = Paint()
    private val maskPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
    private val blushPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
    private val ltrFeatherShader =
        LinearGradient(
            0f,
            0f,
            1f,
            0f,
            intArrayOf(
                Color.BLACK,
                Color.argb(189, 0, 0, 0),
                Color.argb(66, 0, 0, 0),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.33f, 0.67f, 1f),
            Shader.TileMode.CLAMP,
        )
    private val rtlFeatherShader =
        LinearGradient(
            0f,
            0f,
            1f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(66, 0, 0, 0),
                Color.argb(189, 0, 0, 0),
                Color.BLACK,
            ),
            floatArrayOf(0f, 0.33f, 0.67f, 1f),
            Shader.TileMode.CLAMP,
        )
    private var cachedBlushRoseColor = Int.MIN_VALUE
    private var ltrBlushShader: LinearGradient? = null
    private var rtlBlushShader: LinearGradient? = null
    private val shaderMatrix = Matrix()
    private val flowerMatrix = Matrix()
    private val ovalRect = RectF()
    private val layerBounds = RectF()

    // Reusable paths (rewound before every stroke/shape).
    private val fallbackPetalPath = Path()
    private val vinePath = Path()
    private val leafPath = Path()
    private val veinPath = Path()
    private val thornPath = Path()
    private val petalPath = Path()
    private val spiralPath = Path()
    private val calyxPath = Path()
    private val curlPath = Path()
    private val wingPath = Path()
    private val spotPath = Path()
    private val bodyPath = Path()

    private val activeCursor = WpRevealCursor()
    private val outgoingCursor = WpRevealCursor()
    private val flockState = WpFlockState()
    private val stageCtx = WpStageContext()

    init {
        startFlowerBitmapDecoding()
    }

    private fun startFlowerBitmapDecoding() {
        decodeJob =
            decodeScope.launch {
                val res = context.resources
                CHAPTER_THEMES.forEachIndexed { idx, theme ->
                    val decoded = decodeDownsampledFlower(res, theme.flowerRes, maxDimPx = 512)
                    if (decoded != null) {
                        flowerBitmaps[idx] = decoded
                    }
                }
            }
    }

    override fun onSurfaceSizeChanged(
        width: Int,
        height: Int,
        safeTopPx: Float,
        safeBottomPx: Float,
    ) {
        val sizeChanged = stageW != width || stageH != height || abs(safeTop - safeTopPx) > 1f || abs(safeBottom - safeBottomPx) > 1f
        stageW = width
        stageH = height
        safeTop = safeTopPx
        safeBottom = safeBottomPx
        if (sizeChanged) {
            cachedMeasured = null
            cachedBotany = null
        }
        flockState.ensureInitialized(width.toFloat(), height.toFloat())
    }

    override fun reset() {
        cachedLinesRef = emptyList()
        chapterMap = IntArray(0)
        cachedAnchorIdx = -1
        cachedMeasured = null
        cachedBotany = null
        outgoingMeasured = null
        outgoingBotany = null
        outgoingLine = null
        witherActive = false
        lastFrameElapsedMs = -1L
        settledChapter = 0
        outgoingChapter = 0
        themeMorphDone = true
        flowerMorphDone = true
        flockState.onLinesChanged()
    }

    override fun release() {
        decodeJob?.cancel()
        decodeScope.cancel()
        for (i in flowerBitmaps.indices) {
            val bmp = flowerBitmaps[i]
            flowerBitmaps[i] = null
            if (bmp != null && !bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }

    override fun draw(
        canvas: Canvas,
        snapshot: WallpaperPlaybackSnapshot,
        positionMs: Long,
        nowElapsedMs: Long,
        alpha: Float,
    ) {
        if (stageW <= 0 || stageH <= 0 || alpha <= 0.004f) return

        val lines = snapshot.syncedLines
        if (lines !== cachedLinesRef) {
            cachedLinesRef = lines
            chapterMap = computeChapterIndices(lines)
            cachedAnchorIdx = -1
            cachedMeasured = null
            cachedBotany = null
            outgoingMeasured = null
            outgoingBotany = null
            outgoingLine = null
            witherActive = false
            flockState.onLinesChanged()
        }

        // Step clock state safely (0dt on first frame or after visibility pause).
        val dtMs =
            if (lastFrameElapsedMs < 0L) 0L
            else (nowElapsedMs - lastFrameElapsedMs).coerceIn(0L, 100L)
        lastFrameElapsedMs = nowElapsedMs
        val dtSec = dtMs / 1000f
        if (snapshot.isPlaying && dtMs > 0L) {
            playElapsedMs += dtMs
            idleElapsedSec += dtSec
        }

        val rawActiveIdx = if (lines.isEmpty()) -1 else findActiveLineIndex(lines, positionMs)
        val anchorIdx = if (lines.isEmpty() || rawActiveIdx < 0) -1 else retainedLineIndex(lines, rawActiveIdx)
        val activeLine = lines.getOrNull(anchorIdx)

        // Update chapter morph targets cleanly.
        val targetChapter = if (anchorIdx in chapterMap.indices) chapterMap[anchorIdx] else 0
        if (targetChapter != settledChapter) {
            outgoingChapter = settledChapter
            settledChapter = targetChapter
            themeMorphStartMs = nowElapsedMs
            themeMorphDone = false
            flowerMorphStartMs = nowElapsedMs
            flowerMorphDone = false
        }

        // Rebuild cached StaticLayout + Mulberry32 botany only when anchor or surface changes.
        if (anchorIdx != cachedAnchorIdx || cachedMeasured == null) {
            val prevMeasured = cachedMeasured
            val prevBotany = cachedBotany
            val prevLine = if (cachedAnchorIdx in lines.indices) lines[cachedAnchorIdx] else null
            if (cachedAnchorIdx != anchorIdx && prevMeasured != null && prevBotany != null && prevLine != null) {
                outgoingMeasured = prevMeasured
                outgoingBotany = prevBotany
                outgoingLine = prevLine
                val prevEnd = effectiveLineEndMs(lines, cachedAnchorIdx)
                outgoingFrozenPosMs =
                    if (positionMs >= prevLine.time) positionMs
                    else maxOf(prevEnd, prevLine.time + 2500L)
                witherStartElapsedMs = nowElapsedMs
                witherActive = true
            }

            cachedAnchorIdx = anchorIdx
            if (anchorIdx >= 0 && activeLine != null && activeLine.text.isNotBlank()) {
                val measured =
                    measureLyric(
                        lines = lines,
                        lineIndex = anchorIdx,
                        line = activeLine,
                        stageW = stageW.toFloat(),
                        stageH = stageH.toFloat(),
                        safeTop = safeTop,
                        safeBottom = safeBottom,
                    )
                cachedMeasured = measured
                cachedBotany =
                    buildGardenLine(
                        lineIndex = anchorIdx,
                        line = activeLine,
                        measured = measured,
                        stageW = stageW.toFloat(),
                        stageH = stageH.toFloat(),
                    )
            } else {
                cachedMeasured = null
                cachedBotany = null
            }
        }

        // Step butterfly state machine only while playing/advancing.
        stageCtx.lines = lines
        stageCtx.anchorIndex = anchorIdx
        stageCtx.activeLine = activeLine
        stageCtx.measured = cachedMeasured
        stageCtx.botany = cachedBotany
        stageCtx.viewportW = stageW.toFloat()
        stageCtx.viewportH = stageH.toFloat()
        stageCtx.butterflyBaseSizePx = 13.5f * density
        if (snapshot.isPlaying && dtSec > 0f) {
            flockState.step(
                dtSec = dtSec,
                nowMs = positionMs,
                breezeSec = idleElapsedSec,
                stage = stageCtx,
            )
        } else {
            flockState.ensureInitialized(stageW.toFloat(), stageH.toFloat())
        }

        // Compute chapter transition progress.
        val colorT =
            if (themeMorphDone) 1f
            else {
                val raw = ((nowElapsedMs - themeMorphStartMs) / 750f).coerceIn(0f, 1f)
                if (raw >= 1f) {
                    themeMorphDone = true
                    1f
                } else {
                    fastOutSlowIn(raw)
                }
            }
        val flowerT =
            if (flowerMorphDone) 1f
            else {
                val raw = ((nowElapsedMs - flowerMorphStartMs) / 650f).coerceIn(0f, 1f)
                if (raw >= 1f) {
                    flowerMorphDone = true
                    1f
                } else {
                    fastOutSlowIn(raw)
                }
            }

        val prevTheme = CHAPTER_THEMES[outgoingChapter.coerceIn(0, CHAPTER_THEMES.lastIndex)]
        val curTheme = CHAPTER_THEMES[settledChapter.coerceIn(0, CHAPTER_THEMES.lastIndex)]
        val bgColor = lerpArgb(prevTheme.bg, curTheme.bg, colorT)
        val textColor = lerpArgb(prevTheme.text, curTheme.text, colorT)
        val stemColor = lerpArgb(prevTheme.stem, curTheme.stem, colorT)
        val roseColor = lerpArgb(prevTheme.rose, curTheme.rose, colorT)
        val lineColor = lerpArgb(prevTheme.line, curTheme.line, colorT)

        // Wrap entire scene in single unified layer alpha only during crossfades (< 1f).
        val sceneAlphaInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
        val needSceneLayer = sceneAlphaInt < 254
        val sceneSaveId =
            if (needSceneLayer) {
                canvas.saveLayerAlpha(0f, 0f, stageW.toFloat(), stageH.toFloat(), sceneAlphaInt)
            } else {
                -1
            }

        try {
            // Pass 1: Chapter Background Fill.
            bgPaint.color = bgColor
            canvas.drawRect(0f, 0f, stageW.toFloat(), stageH.toFloat(), bgPaint)

            val wither =
                if (witherActive) {
                    val wt = ((nowElapsedMs - witherStartElapsedMs) / 320f).coerceIn(0f, 1f)
                    if (wt >= 1f) {
                        witherActive = false
                        outgoingMeasured = null
                        outgoingBotany = null
                        outgoingLine = null
                        0f
                    } else {
                        1f - fastOutSlowIn(wt)
                    }
                } else {
                    0f
                }

            val outM = outgoingMeasured
            val outB = outgoingBotany
            val outL = outgoingLine

            val curM = cachedMeasured
            val curB = cachedBotany
            val curL = activeLine

            val boilTick = (playElapsedMs / 120L).toInt()
            val breezeSec = idleElapsedSec
            val featherPx = 22f * density
            val floatMaxPx = 10f * density

            if (wither > 0.005f && outM != null && outB != null && outL != null) {
                computeRevealCursor(outM, outL, outgoingFrozenPosMs, outgoingCursor)
            }
            if (curM != null && curL != null) {
                computeRevealCursor(curM, curL, positionMs, activeCursor)
            }

            // Pass 2: Background Garden Botany (layer == 0 stems, leaves, roses behind text).
            if (wither > 0.005f && outM != null && outB != null && outL != null) {
                canvas.save()
                canvas.translate(outM.topLeftX, outM.topLeftY)
                drawBotanyLayer(
                    canvas = canvas,
                    botany = outB,
                    targetLayer = 0,
                    nowMs = outgoingFrozenPosMs,
                    boilTick = boilTick,
                    breezeSec = breezeSec,
                    wither = wither,
                    bgColor = bgColor,
                    stemColor = stemColor,
                    roseColor = roseColor,
                    lineColor = lineColor,
                )
                canvas.restore()
            }
            if (curM != null && curL != null && curB != null) {
                canvas.save()
                canvas.translate(curM.topLeftX, curM.topLeftY)
                drawBotanyLayer(
                    canvas = canvas,
                    botany = curB,
                    targetLayer = 0,
                    nowMs = positionMs,
                    boilTick = boilTick,
                    breezeSec = breezeSec,
                    wither = 1f,
                    bgColor = bgColor,
                    stemColor = stemColor,
                    roseColor = roseColor,
                    lineColor = lineColor,
                )
                canvas.restore()
            }

            // Pass 3: Serif Lyric Typography (outgoing withering text + incoming ink-bloom text).
            if (wither > 0.005f && outM != null && outB != null && outL != null) {
                canvas.save()
                canvas.translate(outM.topLeftX, outM.topLeftY)
                drawRevealedText(
                    canvas = canvas,
                    measured = outM,
                    cursor = outgoingCursor,
                    nowMs = outgoingFrozenPosMs,
                    textColor = withAlpha(textColor, wither),
                    roseColor = withAlpha(roseColor, wither),
                    featherPx = featherPx,
                    floatMaxPx = floatMaxPx,
                    drawBloom = false,
                )
                canvas.restore()
            }
            if (curM != null && curL != null) {
                canvas.save()
                canvas.translate(curM.topLeftX, curM.topLeftY)
                drawRevealedText(
                    canvas = canvas,
                    measured = curM,
                    cursor = activeCursor,
                    nowMs = positionMs,
                    textColor = textColor,
                    roseColor = roseColor,
                    featherPx = featherPx,
                    floatMaxPx = floatMaxPx,
                    drawBloom = true,
                )
                canvas.restore()
            }

            // Pass 4: Foreground Garden Botany (layer == 1 stems, leaves, roses weaving over text).
            if (wither > 0.005f && outM != null && outB != null && outL != null) {
                canvas.save()
                canvas.translate(outM.topLeftX, outM.topLeftY)
                drawBotanyLayer(
                    canvas = canvas,
                    botany = outB,
                    targetLayer = 1,
                    nowMs = outgoingFrozenPosMs,
                    boilTick = boilTick,
                    breezeSec = breezeSec,
                    wither = wither,
                    bgColor = bgColor,
                    stemColor = stemColor,
                    roseColor = roseColor,
                    lineColor = lineColor,
                )
                canvas.restore()
            }
            if (curM != null && curL != null && curB != null) {
                canvas.save()
                canvas.translate(curM.topLeftX, curM.topLeftY)
                drawBotanyLayer(
                    canvas = canvas,
                    botany = curB,
                    targetLayer = 1,
                    nowMs = positionMs,
                    boilTick = boilTick,
                    breezeSec = breezeSec,
                    wither = 1f,
                    bgColor = bgColor,
                    stemColor = stemColor,
                    roseColor = roseColor,
                    lineColor = lineColor,
                )
                canvas.restore()
            }

            // Pass 5: Main Rotating Corner Flowers (Bottom-Left Hero + Top-Right Accent) —
            // strictly layered ABOVE lyric text and foreground vines.
            val heroX = stageW * 0.08f
            val heroY = stageH * 0.89f
            val heroDiam = stageW * 0.54f
            val accentX = stageW * 0.92f
            val accentY = stageH * 0.14f
            val accentDiam = stageW * 0.26f
            val heroAngle = (idleElapsedSec * 8f) % 360f
            val accentAngle = (-idleElapsedSec * 12f) % 360f

            val outBmp = flowerBitmaps.getOrNull(outgoingChapter)
            val curBmp = flowerBitmaps.getOrNull(settledChapter)
            if (outgoingChapter != settledChapter && flowerT < 0.999f) {
                val outAlpha = 1f - flowerT
                val outScale = 1f - 0.12f * flowerT
                drawCornerFlower(canvas, outBmp, prevTheme, heroX, heroY, heroDiam, heroAngle, outScale, outAlpha)
                drawCornerFlower(canvas, outBmp, prevTheme, accentX, accentY, accentDiam, accentAngle, outScale, outAlpha)
            }
            val inAlpha = if (outgoingChapter != settledChapter) flowerT else 1f
            val inScale = if (outgoingChapter != settledChapter) 0.82f + 0.18f * flowerT else 1f
            drawCornerFlower(canvas, curBmp, curTheme, heroX, heroY, heroDiam, heroAngle, inScale, inAlpha)
            drawCornerFlower(canvas, curBmp, curTheme, accentX, accentY, accentDiam, accentAngle, inScale, inAlpha)

            // Pass 6 (Topmost Layer): 3-State Ambient & Word-Perching Butterfly Flock.
            drawButterflies(
                canvas = canvas,
                baseSizePx = 13.5f * density,
                textColor = textColor,
                roseColor = roseColor,
                stemColor = stemColor,
                lineColor = lineColor,
            )
        } finally {
            if (sceneSaveId >= 0) {
                canvas.restoreToCount(sceneSaveId)
            }
        }
    }

    // =========================================================================
    // Corner Flowers
    // =========================================================================

    private fun drawCornerFlower(
        canvas: Canvas,
        bitmap: Bitmap?,
        theme: WpChapterTheme,
        cx: Float,
        cy: Float,
        diameterPx: Float,
        angleDeg: Float,
        scale: Float,
        alpha: Float,
    ) {
        if (alpha <= 0.005f || diameterPx <= 1f || scale <= 0.01f) return
        if (bitmap != null && !bitmap.isRecycled && bitmap.width > 0) {
            val fitScale = (diameterPx / bitmap.width.toFloat()) * scale
            flowerMatrix.reset()
            flowerMatrix.postTranslate(-bitmap.width * 0.5f, -bitmap.height * 0.5f)
            flowerMatrix.postScale(fitScale, fitScale)
            flowerMatrix.postRotate(angleDeg)
            flowerMatrix.postTranslate(cx, cy)
            bitmapPaint.alpha = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
            canvas.drawBitmap(bitmap, flowerMatrix, bitmapPaint)
        } else {
            val r = (diameterPx * 0.44f) * scale
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(angleDeg)
            fillPaint.color = withAlpha(theme.rose, 0.24f * alpha)
            val petalCount = 6
            for (p in 0 until petalCount) {
                val theta = (p * (2.0 * PI / petalCount)).toFloat()
                val tipX = cos(theta) * r
                val tipY = sin(theta) * r
                val orthoX = -sin(theta) * (r * 0.44f)
                val orthoY = cos(theta) * (r * 0.44f)
                fallbackPetalPath.rewind()
                fallbackPetalPath.moveTo(0f, 0f)
                fallbackPetalPath.cubicTo(
                    tipX * 0.35f + orthoX,
                    tipY * 0.35f + orthoY,
                    tipX * 0.85f + orthoX * 0.65f,
                    tipY * 0.85f + orthoY * 0.65f,
                    tipX,
                    tipY,
                )
                fallbackPetalPath.cubicTo(
                    tipX * 0.85f - orthoX * 0.65f,
                    tipY * 0.85f - orthoY * 0.65f,
                    tipX * 0.35f - orthoX,
                    tipY * 0.35f - orthoY,
                    0f,
                    0f,
                )
                fallbackPetalPath.close()
                canvas.drawPath(fallbackPetalPath, fillPaint)
            }
            fillPaint.color = withAlpha(theme.line, 0.32f * alpha)
            canvas.drawCircle(0f, 0f, r * 0.18f, fillPaint)
            canvas.restore()
        }
    }

    // =========================================================================
    // StaticLayout Measurement & Auto-Fit Safe-Zone Framing
    // =========================================================================

    private fun measureLyric(
        lines: List<LyricsEntry>,
        lineIndex: Int,
        line: LyricsEntry,
        stageW: Float,
        stageH: Float,
        safeTop: Float,
        safeBottom: Float,
    ): WpMeasuredLyric {
        val rawText = line.text.trim()
        val isRtlPrimary = isPrimaryStrongRtl(rawText)
        val isolatedStr = if (isRtlPrimary) "\u2067$rawText\u2069" else "\u2068$rawText\u2069"
        val complexScript = containsComplexScript(rawText)

        // Lock-screen safe zone + generous >= 12% horizontal margin so words never clip.
        val horizPad = maxOf(28f * density, stageW * 0.13f)
        val safeWidthPx = (stageW - horizPad * 2f).coerceAtLeast(100f)
        val safeWidthInt = safeWidthPx.toInt().coerceAtLeast(100)
        val safeHeightPx = (safeBottom - safeTop).coerceAtLeast(stageH * 0.32f)

        val wordStarts = mutableListOf<Int>()
        val wordEnds = mutableListOf<Int>()
        var wsCount = 0
        var scanIdx = 0
        while (scanIdx < rawText.length) {
            val ch = rawText[scanIdx]
            if (ch.isWhitespace() || ch == '-' || ch == '/') {
                scanIdx++
                continue
            }
            val tokStart = scanIdx
            while (scanIdx < rawText.length) {
                val c = rawText[scanIdx]
                if (c.isWhitespace() || c == '-' || c == '/') break
                scanIdx++
            }
            wordStarts += tokStart + 1
            wordEnds += scanIdx + 1
            if (tokStart == 0 || rawText[tokStart - 1].isWhitespace()) wsCount++
        }

        val targetStartSp =
            when {
                rawText.length <= 16 && wsCount <= 3 -> 46f
                rawText.length <= 32 && wsCount <= 6 -> 38f
                rawText.length <= 54 && wsCount <= 9 -> 32f
                else -> 28f
            }

        var chosenSp = targetStartSp
        var finalSp = 18f
        var layout: StaticLayout
        while (true) {
            textPaint.textSize = chosenSp * scaledDensity
            textPaint.letterSpacing = if (complexScript) 0f else -0.02f
            val candidate =
                StaticLayout.Builder
                    .obtain(isolatedStr, 0, isolatedStr.length, textPaint, safeWidthInt)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(0f, 1.90f)
                    .setIncludePad(false)
                    .build()
            layout = candidate
            finalSp = chosenSp
            val fits =
                candidate.width <= safeWidthPx + 0.5f &&
                    candidate.height <= safeHeightPx + 0.5f &&
                    allLinesAndWordsFit(candidate, isolatedStr, wordStarts, wordEnds, safeWidthPx)
            if (fits || chosenSp <= 18f) break
            chosenSp = (chosenSp - 1.5f).coerceAtLeast(18f)
        }

        val fontSizePx = finalSp * scaledDensity
        textPaint.textSize = fontSizePx
        textPaint.letterSpacing = if (complexScript) 0f else -0.02f

        val topY =
            if (layout.height <= safeHeightPx + 0.5f) {
                safeTop + ((safeHeightPx - layout.height) * 0.45f).coerceAtLeast(0f)
            } else {
                (safeTop + (safeHeightPx - layout.height) * 0.5f).coerceAtLeast(0f)
            }
        val topLeftX = (stageW - layout.width) * 0.5f

        val breaker = BreakIterator.getCharacterInstance()
        breaker.setText(rawText)
        val rawClusters = mutableListOf<Pair<Int, Int>>()
        var start = breaker.first()
        var end = breaker.next()
        while (end != BreakIterator.DONE) {
            if (end > start) rawClusters += (start + 1) to (end + 1)
            start = end
            end = breaker.next()
        }

        val lineCount = layout.lineCount
        val maxOffset = (isolatedStr.length - 1).coerceAtLeast(0)
        val visualLineRuns = MutableList(lineCount) { mutableListOf<WpLineRunBounds>() }

        val weights = FloatArray(rawClusters.size)
        var totalWeight = 0f
        for (idx in rawClusters.indices) {
            val sOff = rawClusters[idx].first
            val ch = isolatedStr[sOff]
            val w =
                when {
                    ch.isWhitespace() -> 1.85f
                    ch == ',' || ch == '.' || ch == '!' || ch == '?' || ch == ';' || ch == ':' -> 1.45f
                    else -> 1.0f
                }
            weights[idx] = w
            totalWeight += w
        }
        if (totalWeight <= 0f) totalWeight = 1f

        val clusters = ArrayList<WpGraphemeCluster>(rawClusters.size)
        var runningWeight = 0f
        for (idx in rawClusters.indices) {
            val (sOff, eOff) = rawClusters[idx]
            val clampedStart = sOff.coerceIn(0, maxOffset)
            val visLine = layout.getLineForOffset(clampedStart).coerceIn(0, (lineCount - 1).coerceAtLeast(0))
            val isRtl = layout.isRtlCharAt(clampedStart)
            val lineEndOff = layout.getLineEnd(visLine)

            var minL = Float.POSITIVE_INFINITY
            var maxR = Float.NEGATIVE_INFINITY
            for (off in sOff until eOff) {
                if (off > maxOffset) break
                val ch = isolatedStr[off]
                if (Character.isLowSurrogate(ch)) continue
                val x0 = layout.getPrimaryHorizontal(off)
                val nextOff = off + 1
                val x1 =
                    if (nextOff < lineEndOff && nextOff <= maxOffset) {
                        if (layout.isRtlCharAt(nextOff) == isRtl) {
                            layout.getPrimaryHorizontal(nextOff)
                        } else {
                            layout.getSecondaryHorizontal(nextOff)
                        }
                    } else {
                        if (isRtl) layout.getLineLeft(visLine) else layout.getLineRight(visLine)
                    }
                val l = minOf(x0, x1)
                val r = maxOf(x0, x1)
                if (l.isFinite() && r.isFinite()) {
                    minL = minOf(minL, l)
                    maxR = maxOf(maxR, r)
                }
            }
            if (!minL.isFinite() || !maxR.isFinite()) {
                val fb = layout.getLineLeft(visLine)
                minL = fb
                maxR = fb
            }
            if (maxR < minL) {
                val tmp = minL
                minL = maxR
                maxR = tmp
            }

            val runsOnLine = visualLineRuns[visLine]
            val lastRun = runsOnLine.lastOrNull()
            val runIdx: Int
            if (lastRun != null && lastRun.isRtl == isRtl) {
                runIdx = runsOnLine.lastIndex
                runsOnLine[runIdx] =
                    lastRun.copy(
                        minLeft = minOf(lastRun.minLeft, minL),
                        maxRight = maxOf(lastRun.maxRight, maxR),
                    )
            } else {
                runIdx = runsOnLine.size
                runsOnLine += WpLineRunBounds(minLeft = minL, maxRight = maxR, isRtl = isRtl)
            }

            val wStart = runningWeight / totalWeight
            runningWeight += weights[idx]
            val wEnd = (runningWeight / totalWeight).coerceAtMost(1f)
            val isWs = (sOff until eOff).all { off -> off <= maxOffset && isolatedStr[off].isWhitespace() }

            clusters +=
                WpGraphemeCluster(
                    startOffset = sOff,
                    endOffset = eOff,
                    visualLine = visLine,
                    runIndexOnLine = runIdx,
                    minLeft = minL,
                    maxRight = maxR,
                    lineTop = layout.getLineTop(visLine).toFloat(),
                    lineBottom = layout.getLineBottom(visLine).toFloat(),
                    lineBaseline = layout.getLineBaseline(visLine).toFloat(),
                    isRtl = isRtl,
                    isWhitespace = isWs,
                    cumWeightStart = wStart,
                    cumWeightEnd = wEnd,
                )
        }

        // Syllable spans from LrcParser word timestamps when available.
        val syllableSpans = mutableListOf<WpSyllableSpan>()
        val wordsList = line.words
        if (!wordsList.isNullOrEmpty() && clusters.isNotEmpty()) {
            var searchRawOffset = 0
            for (word in wordsList) {
                val wText = word.text
                if (wText.isEmpty()) continue
                val matchIdx = rawText.indexOf(wText, startIndex = searchRawOffset)
                val spanRawStart: Int
                val spanRawEnd: Int
                if (matchIdx >= 0) {
                    spanRawStart = matchIdx + 1
                    spanRawEnd = matchIdx + wText.length + 1
                    searchRawOffset = matchIdx + wText.length
                } else {
                    val trimmed = wText.trim()
                    val tMatch = if (trimmed.isNotEmpty()) rawText.indexOf(trimmed, startIndex = searchRawOffset) else -1
                    if (tMatch >= 0) {
                        spanRawStart = tMatch + 1
                        spanRawEnd = tMatch + trimmed.length + 1
                        searchRawOffset = tMatch + trimmed.length
                    } else {
                        continue
                    }
                }
                var firstC = -1
                var lastC = -1
                for (cIdx in clusters.indices) {
                    val c = clusters[cIdx]
                    if (c.endOffset > spanRawStart && c.startOffset < spanRawEnd) {
                        if (firstC < 0) firstC = cIdx
                        lastC = cIdx
                    }
                }
                if (firstC >= 0) {
                    val sMs = (word.startTime * 1000.0).roundToInt().coerceAtLeast(0)
                    val rawEndMs = (word.endTime * 1000.0).roundToInt().coerceAtLeast(0)
                    val durEnd = if (rawEndMs > sMs) rawEndMs else sMs + (wText.length * 70).coerceIn(180, 750)
                    syllableSpans += WpSyllableSpan(sMs, durEnd, firstC, lastC)
                }
            }
        }

        // Word-top anchors for butterflies, core boxes for rose legibility, and wordIds for bridges/cuts.
        val wordAnchors = mutableListOf<WpWordAnchor>()
        val wordCoreBoxes = mutableListOf<RectF>()
        val wordIds = IntArray(clusters.size) { -1 }
        var curWordId = 0
        var inWord = false
        var wMinX = Float.POSITIVE_INFINITY
        var wMaxX = Float.NEGATIVE_INFINITY
        var wLineTop = 0f
        var wLineBot = 0f
        var wLineBase = 0f
        var wLine = -1
        fun flushWord() {
            if (wMinX.isFinite() && wMaxX > wMinX) {
                val wordTopY = (wLineBase - fontSizePx * 0.82f).coerceAtLeast(wLineTop)
                wordAnchors += WpWordAnchor(topLeftX + (wMinX + wMaxX) * 0.5f, topY + wordTopY, wLine)
                wordCoreBoxes +=
                    RectF(
                        wMinX,
                        (wLineBase - fontSizePx * 0.78f).coerceAtLeast(wLineTop),
                        wMaxX,
                        (wLineBase + fontSizePx * 0.16f).coerceAtMost(wLineBot),
                    )
            }
            wMinX = Float.POSITIVE_INFINITY
            wMaxX = Float.NEGATIVE_INFINITY
            wLine = -1
        }
        for (idx in clusters.indices) {
            val c = clusters[idx]
            if (c.isWhitespace) {
                if (inWord) {
                    flushWord()
                    curWordId++
                    inWord = false
                }
            } else {
                if (wLine != -1 && wLine != c.visualLine) {
                    flushWord()
                    curWordId++
                }
                inWord = true
                wordIds[idx] = curWordId
                wLine = c.visualLine
                wLineTop = c.lineTop
                wLineBot = c.lineBottom
                wLineBase = c.lineBaseline
                wMinX = minOf(wMinX, c.minLeft)
                wMaxX = maxOf(wMaxX, c.maxRight)
            }
        }
        if (inWord) flushWord()

        val lineEndMs = effectiveLineEndMs(lines, lineIndex)
        val typingFinishMs =
            if (syllableSpans.isNotEmpty()) {
                var maxF = line.time
                for (span in syllableSpans) {
                    val activeMs = ((span.endMs - span.startMs) * 0.85f).coerceAtLeast(60f)
                    val e = span.startMs.toLong() + activeMs.toLong()
                    if (e > maxF) maxF = e
                }
                maxF
            } else {
                val dur =
                    if (lineEndMs > line.time) (lineEndMs - line.time).toFloat()
                    else (rawText.length * 65).coerceIn(2200, 4500).toFloat()
                line.time + (dur * 0.70f).coerceIn(420f, 4500f).toLong()
            }

        val clusterBirths = LongArray(clusters.size)
        val clusterEnds = LongArray(clusters.size)
        computeClusterTimings(
            lineStartMs = line.time,
            lineEndMs = lineEndMs,
            cleanLength = rawText.length,
            clusters = clusters,
            syllableSpans = syllableSpans,
            outBirths = clusterBirths,
            outEnds = clusterEnds,
        )

        for (lIdx in visualLineRuns.indices) {
            val runsOnLine = visualLineRuns[lIdx]
            for (rIdx in runsOnLine.indices) {
                var firstB = Long.MAX_VALUE
                var lastB = Long.MIN_VALUE
                var lastE = Long.MIN_VALUE
                for (cIdx in clusters.indices) {
                    val c = clusters[cIdx]
                    if (c.visualLine == lIdx && c.runIndexOnLine == rIdx) {
                        val b = clusterBirths[cIdx]
                        val e = clusterEnds[cIdx]
                        if (b < firstB) firstB = b
                        if (b > lastB) lastB = b
                        if (e > lastE) lastE = e
                    }
                }
                if (firstB == Long.MAX_VALUE) {
                    firstB = line.time
                    lastB = line.time
                    lastE = line.time
                }
                runsOnLine[rIdx] =
                    runsOnLine[rIdx].copy(
                        firstClusterBirthMs = firstB,
                        lastClusterBirthMs = lastB,
                        lastClusterEndMs = lastE,
                    )
            }
        }

        val bloomBands = mutableListOf<WpBloomBand>()
        if (complexScript) {
            var openBand = false
            var bLine = -1
            var bRun = -1
            var bWord = -1
            var bMinL = 0f
            var bMaxR = 0f
            var bTop = 0f
            var bBot = 0f
            var bBase = 0f
            var bRtl = false
            var bBirth = 0L
            fun flushBand() {
                if (openBand && bMaxR > bMinL) {
                    bloomBands += WpBloomBand(bLine, bRun, bMinL, bMaxR, bTop, bBot, bBase, bRtl, bBirth)
                }
                openBand = false
            }
            for (cIdx in clusters.indices) {
                val c = clusters[cIdx]
                val wId = wordIds[cIdx]
                if (c.isWhitespace || wId < 0) {
                    flushBand()
                    continue
                }
                if (openBand && bLine == c.visualLine && bRun == c.runIndexOnLine && bWord == wId) {
                    bMinL = minOf(bMinL, c.minLeft)
                    bMaxR = maxOf(bMaxR, c.maxRight)
                    bBirth = minOf(bBirth, clusterBirths[cIdx])
                } else {
                    flushBand()
                    openBand = true
                    bLine = c.visualLine
                    bRun = c.runIndexOnLine
                    bWord = wId
                    bMinL = c.minLeft
                    bMaxR = c.maxRight
                    bTop = c.lineTop
                    bBot = c.lineBottom
                    bBase = c.lineBaseline
                    bRtl = c.isRtl
                    bBirth = clusterBirths[cIdx]
                }
            }
            flushBand()
        } else {
            for (cIdx in clusters.indices) {
                val c = clusters[cIdx]
                if (c.isWhitespace || c.maxRight - c.minLeft <= 0.05f) continue
                bloomBands +=
                    WpBloomBand(
                        visualLine = c.visualLine,
                        runIndexOnLine = c.runIndexOnLine,
                        minLeft = c.minLeft,
                        maxRight = c.maxRight,
                        lineTop = c.lineTop,
                        lineBottom = c.lineBottom,
                        lineBaseline = c.lineBaseline,
                        isRtl = c.isRtl,
                        birthMs = clusterBirths[cIdx],
                    )
            }
        }

        return WpMeasuredLyric(
            layout = layout,
            topLeftX = topLeftX,
            topLeftY = topY,
            fontSizePx = fontSizePx,
            letterSpacing = if (complexScript) 0f else -0.02f,
            cleanLength = rawText.length,
            isComplexScript = complexScript,
            lineStartMs = line.time,
            lineEndMs = lineEndMs,
            typingFinishMs = typingFinishMs,
            clusters = clusters,
            clusterBirths = clusterBirths,
            visualLineRuns = visualLineRuns,
            bloomBands = bloomBands,
            syllableSpans = syllableSpans,
            wordTopAnchors = wordAnchors,
            wordCoreBoxes = wordCoreBoxes,
            wordIds = wordIds,
        )
    }

    private fun allLinesAndWordsFit(
        layout: StaticLayout,
        isolatedStr: String,
        wordStarts: List<Int>,
        wordEnds: List<Int>,
        safeWidthPx: Float,
    ): Boolean {
        val tol = safeWidthPx + 0.5f
        for (l in 0 until layout.lineCount) {
            if (layout.getLineRight(l) - layout.getLineLeft(l) > tol) return false
        }
        val maxOff = (isolatedStr.length - 1).coerceAtLeast(0)
        for (i in wordStarts.indices) {
            val wS = wordStarts[i].coerceIn(0, maxOff)
            val wE = wordEnds[i].coerceIn(wS, isolatedStr.length)
            if (wE <= wS) continue
            val lastOff = (wE - 1).coerceAtLeast(wS)
            val l0 = layout.getLineForOffset(wS)
            val l1 = layout.getLineForOffset(lastOff)
            if (l0 != l1) return false
            val x0 = layout.getPrimaryHorizontal(wS)
            val lineEnd = layout.getLineEnd(l0)
            val x1 =
                if (wE < lineEnd && wE <= maxOff) layout.getPrimaryHorizontal(wE)
                else if (layout.isRtlCharAt(wS)) layout.getLineLeft(l0)
                else layout.getLineRight(l0)
            if (abs(x1 - x0) > tol) return false
        }
        return true
    }

    // =========================================================================
    // Reveal Cursor & Botanical Ink-Bloom Text Renderer (No `|` Cursor)
    // =========================================================================

    private fun computeRevealCursor(
        measured: WpMeasuredLyric,
        line: LyricsEntry,
        nowMs: Long,
        out: WpRevealCursor,
    ) {
        val clusters = measured.clusters
        if (clusters.isEmpty()) {
            out.hasVisibleGlyphs = false
            return
        }
        val lastIdx = clusters.lastIndex
        var clusterPosFloat = 0f

        val spans = measured.syllableSpans
        if (spans.isNotEmpty()) {
            var resolved = false
            for (span in spans) {
                if (nowMs < span.startMs) {
                    clusterPosFloat = span.firstCluster.toFloat()
                    resolved = true
                    break
                }
                val activeSpanMs = ((span.endMs - span.startMs) * 0.85f).coerceAtLeast(60f)
                if (nowMs < span.startMs + activeSpanMs) {
                    val frac = ((nowMs - span.startMs).toFloat() / activeSpanMs).coerceIn(0f, 1f)
                    val count = (span.lastCluster - span.firstCluster + 1).coerceAtLeast(1)
                    clusterPosFloat = span.firstCluster + frac * count
                    resolved = true
                    break
                }
            }
            if (!resolved) clusterPosFloat = (lastIdx + 1).toFloat()
        } else {
            val dur =
                if (measured.lineEndMs > line.time) (measured.lineEndMs - line.time).toFloat()
                else (measured.cleanLength * 65).coerceIn(2200, 4500).toFloat()
            val typingWindowMs = (dur * 0.70f).coerceIn(420f, 4500f)
            val rawFrac = ((nowMs - line.time).toFloat() / typingWindowMs).coerceIn(0f, 1f)
            if (rawFrac <= 0f) {
                clusterPosFloat = 0f
            } else if (rawFrac >= 1f) {
                clusterPosFloat = (lastIdx + 1).toFloat()
            } else {
                var matched = false
                for (i in clusters.indices) {
                    val c = clusters[i]
                    if (rawFrac <= c.cumWeightEnd) {
                        val spanW = (c.cumWeightEnd - c.cumWeightStart).coerceAtLeast(0.0001f)
                        val sub = ((rawFrac - c.cumWeightStart) / spanW).coerceIn(0f, 1f)
                        clusterPosFloat = i + sub
                        matched = true
                        break
                    }
                }
                if (!matched) clusterPosFloat = (lastIdx + 1).toFloat()
            }
        }

        if (clusterPosFloat <= 0.001f) {
            val first = clusters.first()
            out.activeVisualLine = first.visualLine
            out.activeRunIndexOnLine = first.runIndexOnLine
            out.revealEdgeX = if (first.isRtl) first.maxRight else first.minLeft
            out.hasVisibleGlyphs = false
            return
        }

        val idx = clusterPosFloat.toInt().coerceIn(0, lastIdx)
        val sub = (clusterPosFloat - idx).coerceIn(0f, 1f)
        val cluster = clusters[idx]
        val completedAll = clusterPosFloat >= lastIdx + 0.999f

        val edgeX =
            when {
                completedAll -> if (cluster.isRtl) cluster.minLeft else cluster.maxRight
                measured.isComplexScript ->
                    if (cluster.isRtl) cluster.maxRight - (cluster.maxRight - cluster.minLeft) * sub
                    else cluster.minLeft + (cluster.maxRight - cluster.minLeft) * sub
                else -> {
                    val eased = (sub * 1.45f).coerceIn(0f, 1f)
                    if (cluster.isRtl) cluster.maxRight - (cluster.maxRight - cluster.minLeft) * eased
                    else cluster.minLeft + (cluster.maxRight - cluster.minLeft) * eased
                }
            }

        out.activeVisualLine = cluster.visualLine
        out.activeRunIndexOnLine = cluster.runIndexOnLine
        out.revealEdgeX = edgeX
        out.hasVisibleGlyphs = true
    }

    private fun drawRevealedText(
        canvas: Canvas,
        measured: WpMeasuredLyric,
        cursor: WpRevealCursor,
        nowMs: Long,
        textColor: Int,
        roseColor: Int,
        featherPx: Float,
        floatMaxPx: Float,
        drawBloom: Boolean,
    ) {
        val layout = measured.layout
        if (layout.lineCount <= 0 || Color.alpha(textColor) <= 1 || !cursor.hasVisibleGlyphs) return

        textPaint.textSize = measured.fontSizePx
        textPaint.letterSpacing = measured.letterSpacing
        ensureBlushShaders(roseColor)

        val linePadY = measured.fontSizePx * 0.24f
        val activeVisLine = cursor.activeVisualLine
        val activeRunIdx = cursor.activeRunIndexOnLine
        val bands = measured.bloomBands

        for (lineIdx in 0 until layout.lineCount) {
            if (lineIdx > activeVisLine) break
            val runBounds = measured.visualLineRuns.getOrNull(lineIdx).orEmpty()
            if (runBounds.isEmpty()) continue

            val cTop = (layout.getLineTop(lineIdx) - linePadY).coerceAtLeast(-linePadY)
            val cBottom = layout.getLineBottom(lineIdx) + linePadY

            if (lineIdx < activeVisLine) {
                var allSettled = true
                for (rIdx in runBounds.indices) {
                    val run = runBounds[rIdx]
                    val tailDone = (nowMs - run.lastClusterEndMs) >= BLOOM_DUR_MS
                    val bloomDone = !drawBloom || (nowMs - run.lastClusterBirthMs) >= BLOOM_DUR_MS
                    if (!tailDone || !bloomDone) {
                        allSettled = false
                        break
                    }
                }
                if (allSettled) {
                    textPaint.color = textColor
                    canvas.save()
                    canvas.clipRect(-24f, cTop, layout.width.toFloat() + 24f, cBottom)
                    layout.draw(canvas)
                    canvas.restore()
                    continue
                }
            }

            for (rIdx in runBounds.indices) {
                if (lineIdx == activeVisLine && rIdx > activeRunIdx) break
                val run = runBounds[rIdx]
                val leftPad = if (rIdx == 0) 10f else 1.5f
                val rightPad = if (rIdx == runBounds.lastIndex) 10f else 1.5f
                val rLeft = run.minLeft - leftPad
                val rRight = run.maxRight + rightPad
                if (rRight <= rLeft) continue

                val isPastRun = lineIdx < activeVisLine || rIdx < activeRunIdx
                val tailElapsed = (nowMs - run.lastClusterEndMs).coerceAtLeast(0L)
                val tailT =
                    if (isPastRun || nowMs >= run.lastClusterEndMs) {
                        (tailElapsed.toFloat() / BLOOM_DUR_MS).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                val bloomDone = !drawBloom || (nowMs - run.lastClusterBirthMs) >= BLOOM_DUR_MS

                if (tailT >= 0.999f && bloomDone) {
                    textPaint.color = textColor
                    canvas.save()
                    canvas.clipRect(rLeft, cTop, rRight, cBottom)
                    layout.draw(canvas)
                    canvas.restore()
                    continue
                }

                val baseFront: Float
                val transpX: Float
                val opaqueX: Float
                if (!run.isRtl) {
                    baseFront = if (isPastRun) run.maxRight else cursor.revealEdgeX.coerceIn(rLeft, run.maxRight)
                    val extraSlide = (rRight - run.maxRight) + featherPx
                    transpX = baseFront + extraSlide * tailT
                    opaqueX = transpX - featherPx
                    if (transpX <= rLeft) continue
                } else {
                    baseFront = if (isPastRun) run.minLeft else cursor.revealEdgeX.coerceIn(run.minLeft, rRight)
                    val extraSlide = (run.minLeft - rLeft) + featherPx
                    transpX = baseFront - extraSlide * tailT
                    opaqueX = transpX + featherPx
                    if (transpX >= rRight) continue
                }

                val needsMask = if (run.isRtl) opaqueX > rLeft else opaqueX < rRight
                val padX = featherPx + measured.fontSizePx * 0.65f
                val padYTop = maxOf(linePadY, measured.fontSizePx * 0.65f)
                val padYBot = maxOf(linePadY, floatMaxPx + measured.fontSizePx * 0.65f)
                layerBounds.set(rLeft - padX, cTop - padYTop, rRight + padX, cBottom + padYBot)

                val layerSaveId =
                    if (needsMask) canvas.saveLayer(layerBounds, layerPaint)
                    else -1
                try {
                    if (!drawBloom) {
                        textPaint.color = textColor
                        canvas.save()
                        canvas.clipRect(rLeft, cTop, rRight, cBottom)
                        layout.draw(canvas)
                        canvas.restore()
                    } else {
                        var firstBandIdx = -1
                        var lastBandIdx = -1
                        var firstUnsettledIdx = -1
                        var settledCount = 0
                        for (bIdx in bands.indices) {
                            val b = bands[bIdx]
                            if (b.visualLine == lineIdx && b.runIndexOnLine == rIdx) {
                                if (firstBandIdx < 0) firstBandIdx = bIdx
                                lastBandIdx = bIdx
                                if (firstUnsettledIdx < 0) {
                                    if (nowMs - b.birthMs >= BLOOM_DUR_MS) settledCount++
                                    else firstUnsettledIdx = bIdx
                                }
                            }
                        }

                        if (firstBandIdx >= 0) {
                            if (firstUnsettledIdx < 0) {
                                textPaint.color = textColor
                                canvas.save()
                                canvas.clipRect(rLeft, cTop, rRight, cBottom)
                                layout.draw(canvas)
                                canvas.restore()
                            } else {
                                if (settledCount > 0) {
                                    val firstUnsettled = bands[firstUnsettledIdx]
                                    if (!run.isRtl) {
                                        val sRight = firstUnsettled.minLeft.coerceIn(rLeft, rRight)
                                        if (sRight > rLeft) {
                                            textPaint.color = textColor
                                            canvas.save()
                                            canvas.clipRect(rLeft, cTop, sRight, cBottom)
                                            layout.draw(canvas)
                                            canvas.restore()
                                        }
                                    } else {
                                        val sLeft = firstUnsettled.maxRight.coerceIn(rLeft, rRight)
                                        if (rRight > sLeft) {
                                            textPaint.color = textColor
                                            canvas.save()
                                            canvas.clipRect(sLeft, cTop, rRight, cBottom)
                                            layout.draw(canvas)
                                            canvas.restore()
                                        }
                                    }
                                }

                                for (bIdx in firstUnsettledIdx..lastBandIdx) {
                                    val band = bands[bIdx]
                                    if (band.visualLine != lineIdx || band.runIndexOnLine != rIdx) continue
                                    val rawElapsed = nowMs - band.birthMs
                                    val crossed =
                                        if (!run.isRtl) band.minLeft < baseFront - 0.5f
                                        else band.maxRight > baseFront + 0.5f
                                    val elapsed = if (crossed) rawElapsed.coerceAtLeast(1L) else rawElapsed
                                    if (elapsed <= 0L) continue

                                    val clipL =
                                        if ((!run.isRtl && bIdx == firstBandIdx) || (run.isRtl && bIdx == lastBandIdx)) {
                                            minOf(band.minLeft, rLeft)
                                        } else {
                                            band.minLeft
                                        }
                                    val clipR =
                                        if ((!run.isRtl && bIdx == lastBandIdx) || (run.isRtl && bIdx == firstBandIdx)) {
                                            maxOf(band.maxRight, rRight)
                                        } else {
                                            band.maxRight
                                        }
                                    if (clipR <= clipL) continue

                                    if (elapsed >= BLOOM_DUR_MS) {
                                        textPaint.color = textColor
                                        canvas.save()
                                        canvas.clipRect(clipL, cTop, clipR, cBottom)
                                        layout.draw(canvas)
                                        canvas.restore()
                                    } else {
                                        val p = (elapsed.toFloat() / BLOOM_DUR_MS).coerceIn(0f, 1f)
                                        val spring = bloomSpring(p)
                                        val bloomScale = 0.78f + 0.22f * spring
                                        val invP = 1f - p
                                        val floatDy = floatMaxPx * (invP * invP * invP)
                                        val inkColor = lerpArgb(roseColor, textColor, p)
                                        val haloPulse = sin(p * PI.toFloat()).coerceIn(0f, 1f)
                                        val pivotX = (band.minLeft + band.maxRight) * 0.5f
                                        val pivotY = (band.lineBaseline - measured.fontSizePx * 0.34f).coerceIn(band.lineTop, band.lineBottom)

                                        val textAlphaF = Color.alpha(textColor) / 255f
                                        val haloAlphaF = 0.22f * haloPulse * textAlphaF
                                        if (haloAlphaF > 0.005f) {
                                            val bandW = band.maxRight - band.minLeft
                                            val haloRx = maxOf(bandW * 0.62f, measured.fontSizePx * 0.62f) * bloomScale
                                            val haloRy = measured.fontSizePx * 0.66f * bloomScale
                                            val cy = pivotY + floatDy

                                            haloPaint.color = withAlpha(roseColor, haloAlphaF * 0.32f)
                                            ovalRect.set(pivotX - haloRx * 1.32f, cy - haloRy * 1.32f, pivotX + haloRx * 1.32f, cy + haloRy * 1.32f)
                                            canvas.drawOval(ovalRect, haloPaint)

                                            haloPaint.color = withAlpha(roseColor, haloAlphaF * 0.55f)
                                            ovalRect.set(pivotX - haloRx * 0.85f, cy - haloRy * 0.85f, pivotX + haloRx * 0.85f, cy + haloRy * 0.85f)
                                            canvas.drawOval(ovalRect, haloPaint)

                                            haloPaint.color = withAlpha(roseColor, haloAlphaF * 0.80f)
                                            ovalRect.set(pivotX - haloRx * 0.45f, cy - haloRy * 0.45f, pivotX + haloRx * 0.45f, cy + haloRy * 0.45f)
                                            canvas.drawOval(ovalRect, haloPaint)
                                        }

                                        val enterAlpha = (p / 0.22f).coerceIn(0.18f, 1f)
                                        textPaint.color = withAlpha(inkColor, enterAlpha)
                                        canvas.save()
                                        canvas.translate(pivotX, pivotY + floatDy)
                                        canvas.scale(bloomScale, bloomScale)
                                        canvas.translate(-pivotX, -pivotY)
                                        canvas.clipRect(clipL, cTop, clipR, cBottom)
                                        layout.draw(canvas)
                                        canvas.restore()
                                    }
                                }
                            }
                        }
                    }

                    if (needsMask) {
                        if (drawBloom && measured.isComplexScript) {
                            val blushW = (featherPx * 1.5f).coerceAtLeast(1f)
                            val shader = if (!run.isRtl) ltrBlushShader else rtlBlushShader
                            if (shader != null) {
                                val startX = if (!run.isRtl) transpX - blushW else transpX
                                shaderMatrix.reset()
                                shaderMatrix.setScale(blushW, 1f)
                                shaderMatrix.postTranslate(startX, 0f)
                                shader.setLocalMatrix(shaderMatrix)
                                blushPaint.shader = shader
                                blushPaint.alpha = Color.alpha(textColor)
                                canvas.drawRect(layerBounds, blushPaint)
                            }
                        }

                        val maskW = featherPx.coerceAtLeast(1f)
                        val maskStartX = if (!run.isRtl) opaqueX else transpX
                        val maskShader = if (!run.isRtl) ltrFeatherShader else rtlFeatherShader
                        shaderMatrix.reset()
                        shaderMatrix.setScale(maskW, 1f)
                        shaderMatrix.postTranslate(maskStartX, 0f)
                        maskShader.setLocalMatrix(shaderMatrix)
                        maskPaint.shader = maskShader
                        canvas.drawRect(layerBounds, maskPaint)
                    }
                } finally {
                    if (layerSaveId >= 0) {
                        canvas.restoreToCount(layerSaveId)
                    }
                }
            }
        }
    }

    private fun ensureBlushShaders(roseColor: Int) {
        val rgb = roseColor and 0x00FFFFFF
        if (cachedBlushRoseColor == rgb && ltrBlushShader != null && rtlBlushShader != null) return
        cachedBlushRoseColor = rgb
        val cMid = Color.argb(140, Color.red(roseColor), Color.green(roseColor), Color.blue(roseColor))
        val cTip = Color.argb(215, Color.red(roseColor), Color.green(roseColor), Color.blue(roseColor))
        ltrBlushShader =
            LinearGradient(
                0f,
                0f,
                1f,
                0f,
                intArrayOf(Color.TRANSPARENT, cMid, cTip),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        rtlBlushShader =
            LinearGradient(
                0f,
                0f,
                1f,
                0f,
                intArrayOf(cTip, cMid, Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
    }

    // =========================================================================
    // Procedural Botanical Engine (Mulberry32, Vines, Bridges, Roses, 8fps Boil)
    // =========================================================================

    private fun buildGardenLine(
        lineIndex: Int,
        line: LyricsEntry,
        measured: WpMeasuredLyric,
        stageW: Float,
        stageH: Float,
    ): WpGardenLine {
        val clusters = measured.clusters
        if (clusters.isEmpty()) return WpGardenLine(emptyList(), emptyList(), emptyList(), emptyList())

        val lineSeed = ((lineIndex + 1) * 73856093) xor (measured.cleanLength * 19349663) xor line.time.toInt() xor 0x517CC1B7
        val prng = WpPrng(lineSeed)
        val clusterBirths = measured.clusterBirths
        val fontSize = measured.fontSizePx
        val minAnchorSpacing = (fontSize * 0.54f).coerceAtLeast(20f)

        val stagePadPx = minOf(stageW, stageH) * 0.03f
        val minStageX = stagePadPx - measured.topLeftX
        val maxStageX = (stageW - stagePadPx - measured.topLeftX).coerceAtLeast(minStageX)
        val minStageY = (maxOf(safeTop * 0.35f, stagePadPx)) - measured.topLeftY
        val maxStageY = (minOf(stageH - stagePadPx, safeBottom + (stageH - safeBottom) * 0.55f) - measured.topLeftY).coerceAtLeast(minStageY)
        val vineEdgePad = fontSize * 0.42f
        val vineMinX = (minStageX + vineEdgePad).coerceAtMost((minStageX + maxStageX) * 0.5f)
        val vineMaxX = (maxStageX - vineEdgePad).coerceAtLeast(vineMinX)
        val vineMinY = (minStageY + vineEdgePad).coerceAtMost((minStageY + maxStageY) * 0.5f)
        val vineMaxY = (maxStageY - vineEdgePad).coerceAtLeast(vineMinY)
        val vineCushion = fontSize * 0.55f

        val anchors = mutableListOf<WpAnchorNode>()
        var lastPickedX = Float.NEGATIVE_INFINITY
        var lastPickedLine = -1
        for (i in clusters.indices) {
            val c = clusters[i]
            if (c.isWhitespace) continue
            val wId = measured.wordIds[i]
            val isWordStart = i == 0 || measured.wordIds[i - 1] != wId
            val isWordEnd = i == clusters.lastIndex || measured.wordIds[i + 1] != wId
            val cx = (c.minLeft + c.maxRight) * 0.5f
            val lineChanged = lastPickedLine != c.visualLine
            val farEnough = abs(cx - lastPickedX) >= minAnchorSpacing
            if (isWordStart || isWordEnd || lineChanged || farEnough) {
                val shoulderY = (c.lineBaseline - fontSize * 0.58f).coerceIn(c.lineTop, c.lineBaseline)
                val baseY = (c.lineBaseline + fontSize * 0.08f).coerceIn(c.lineBaseline, c.lineBottom)
                anchors +=
                    WpAnchorNode(
                        clusterIdx = i,
                        x = cx,
                        shoulderY = shoulderY,
                        baseY = baseY,
                        birthMs = clusterBirths[i],
                        wordId = wId,
                        visualLine = c.visualLine,
                        isRtl = c.isRtl,
                    )
                lastPickedX = cx
                lastPickedLine = c.visualLine
            }
        }

        val vines = mutableListOf<WpVine>()
        val bridges = mutableListOf<WpBridge>()
        val cutStubs = mutableListOf<WpCutStub>()
        val roses = mutableListOf<WpRose>()
        val baseStroke = (fontSize * 0.046f).coerceIn(2.2f, 4.6f)
        val coreBoxes = measured.wordCoreBoxes

        fun isOverWordCore(px: Float, py: Float, pad: Float): Boolean {
            for (r in coreBoxes) {
                if (px >= r.left - pad && px <= r.right + pad && py >= r.top - pad && py <= r.bottom + pad) {
                    return true
                }
            }
            return false
        }

        fun buildWeaveSegments(segCount: Int, startLayer: Int, strokeW: Float): List<WpWeaveSegment> {
            val segs = ArrayList<WpWeaveSegment>(segCount)
            var u = 0f
            var layer = startLayer
            for (s in 0 until segCount) {
                val maxAllowed = (1f - (segCount - 1 - s) * 0.14f).coerceAtLeast(u + 0.04f)
                val nextU = if (s == segCount - 1) 1f else minOf(u + prng.range(0.18f, 0.40f), maxAllowed)
                if (nextU > u + 0.015f) {
                    segs += WpWeaveSegment(u, nextU, layer, strokeW * (0.72f + 0.28f * (1f - u * 0.5f)))
                }
                u = nextU
                layer = 1 - layer
                if (u >= 0.99f) break
            }
            if (segs.isEmpty()) segs += WpWeaveSegment(0f, 1f, startLayer, strokeW)
            return segs
        }

        fun layerAtU(segs: List<WpWeaveSegment>, u: Float): Int {
            for (seg in segs) {
                if (u >= seg.u0 && u <= seg.u1) return seg.layer
            }
            return segs.last().layer
        }

        val densityScale = if (anchors.size > 16) 0.80f else 1f
        for (aIdx in anchors.indices) {
            val anchor = anchors[aIdx]
            val mustSpawn = vines.isEmpty() && aIdx == anchors.lastIndex
            val spawnChance = (if (aIdx == 0 || aIdx == anchors.lastIndex || aIdx % 2 == 0) 0.84f else 0.56f) * densityScale
            if (!mustSpawn && prng.nextFloat() > spawnChance) continue

            val isDownward = !mustSpawn && prng.nextFloat() < 0.24f
            val rootX = (anchor.x + prng.range(-fontSize * 0.08f, fontSize * 0.08f)).coerceIn(minStageX, maxStageX)
            val rootY = (if (isDownward) anchor.baseY else anchor.shoulderY).coerceIn(minStageY, maxStageY)
            var angle =
                if (isDownward) (PI / 2.0).toFloat() + prng.range(-0.52f, 0.52f)
                else (-PI / 2.0).toFloat() + prng.range(-0.62f, 0.62f)

            val maxLenMult = if (!isDownward && anchor.visualLine == 0) 1.75f else 2.25f
            val totalLen = fontSize * prng.range(0.85f, maxLenMult)
            val steps = 13
            val ptsX = FloatArray(steps + 1)
            val ptsY = FloatArray(steps + 1)
            ptsX[0] = rootX
            ptsY[0] = rootY

            val drift = prng.range(-0.10f, 0.10f)
            val waveAmp = prng.range(0.10f, 0.26f)
            val waveFreq = prng.range(0.42f, 0.78f)
            val wavePhase = prng.range(0f, (PI * 2.0).toFloat())
            val stepLen = totalLen / steps

            var curX = rootX
            var curY = rootY
            for (s in 1..steps) {
                angle += drift + sin(s * waveFreq + wavePhase) * waveAmp
                curX = softClamp(curX + cos(angle) * stepLen, vineMinX, vineMaxX, vineCushion)
                curY = softClamp(curY + sin(angle) * stepLen, vineMinY, vineMaxY, vineCushion)
                ptsX[s] = curX
                ptsY[s] = curY
            }

            val vineStrokeW = baseStroke * prng.range(0.82f, 1.15f)
            val growDurMs = prng.range(320f, 480f)
            val segments = buildWeaveSegments(prng.intRange(2, 5), if (prng.nextFloat() < 0.62f) 0 else 1, vineStrokeW)

            val thorns = mutableListOf<WpThorn>()
            val thornCount = prng.intRange(1, 4)
            for (t in 0 until thornCount) {
                val u = prng.range(0.22f, 0.78f)
                thorns += WpThorn(u, if (t % 2 == 0) 1f else -1f, fontSize * prng.range(0.09f, 0.15f), layerAtU(segments, u))
            }

            val leaves = mutableListOf<WpLeaf>()
            val leafCount = prng.intRange(2, 5)
            for (l in 0 until leafCount) {
                val u = prng.range(0.25f, 0.85f)
                val side = if (l % 2 == 0) 1f else -1f
                leaves +=
                    WpLeaf(
                        u = u,
                        angleOffsetRad = side * prng.range(0.55f, 1.05f),
                        len = fontSize * prng.range(0.26f, 0.44f),
                        width = fontSize * prng.range(0.11f, 0.18f),
                        birthOffsetMs = (u * growDurMs * 0.65f).toInt(),
                        layer = layerAtU(segments, u),
                    )
            }

            val hasRose = !isDownward && (mustSpawn || prng.nextFloat() < 0.48f || (roses.isEmpty() && aIdx >= anchors.lastIndex - 1))
            val tipX = ptsX[steps]
            val tipY = ptsY[steps]
            val vineIdx = vines.size
            var curl: WpCurl? = null

            if (hasRose) {
                val roseRadius = fontSize * prng.range(0.24f, 0.40f)
                val rMinX = (minStageX + roseRadius).coerceAtMost((minStageX + maxStageX) * 0.5f)
                val rMaxX = (maxStageX - roseRadius).coerceAtLeast(rMinX)
                val rMinY = (minStageY + roseRadius).coerceAtMost((minStageY + maxStageY) * 0.5f)
                val rMaxY = (maxStageY - roseRadius).coerceAtLeast(rMinY)
                val roseX = softClamp(tipX, rMinX, rMaxX, roseRadius * 0.6f)
                val roseY = softClamp(tipY, rMinY, rMaxY, roseRadius * 0.6f)
                val overCore = isOverWordCore(roseX, roseY, roseRadius * 0.45f)
                val roseLayer = if (overCore) (if (prng.nextFloat() < 0.78f) 0 else 1) else (if (prng.nextFloat() < 0.55f) 0 else 1)
                roses +=
                    WpRose(
                        x = roseX,
                        y = roseY,
                        radius = roseRadius,
                        birthMs = anchor.birthMs + (growDurMs * 0.72f).toLong(),
                        layer = roseLayer,
                        turns = prng.range(1.8f, 2.8f),
                        baseRotRad = prng.range(0f, (PI * 2.0).toFloat()),
                        seed = prng.intRange(1, 999999),
                        attachedVineIndex = vineIdx,
                    )
            } else {
                if (prng.nextFloat() < 0.65f) {
                    val tipLayer = layerAtU(segments, 0.90f)
                    val tipBirthOffset = (growDurMs * 0.68f).toInt()
                    leaves += WpLeaf(0.90f, 0.52f, fontSize * prng.range(0.22f, 0.34f), fontSize * prng.range(0.09f, 0.14f), tipBirthOffset, tipLayer)
                    leaves += WpLeaf(0.90f, -0.52f, fontSize * prng.range(0.22f, 0.34f), fontSize * prng.range(0.09f, 0.14f), tipBirthOffset + 35, tipLayer)
                }
                if (prng.nextFloat() < 0.45f) {
                    curl =
                        WpCurl(
                            layer = segments.last().layer,
                            direction = if (prng.nextFloat() < 0.5f) 1f else -1f,
                            radius = fontSize * prng.range(0.11f, 0.18f),
                            turns = prng.range(1.3f, 2.1f),
                            strokeW = vineStrokeW * 0.65f,
                        )
                }
            }

            vines +=
                WpVine(
                    ptsX = ptsX,
                    ptsY = ptsY,
                    birthMs = anchor.birthMs,
                    growDurMs = growDurMs,
                    swayPhase = prng.range(0f, (PI * 2.0).toFloat()),
                    segments = segments,
                    thorns = thorns,
                    leaves = leaves,
                    curl = curl,
                    seed = prng.intRange(1, 999999),
                )
        }

        // Word bridges & space-cut recoil stubs.
        for (k in 0 until anchors.lastIndex) {
            val a0 = anchors[k]
            val a1 = anchors[k + 1]
            if (a0.wordId == a1.wordId && a0.visualLine == a1.visualLine) {
                val archDir = if (prng.nextFloat() < 0.60f) -1f else 1f
                val y0 = if (archDir < 0f) a0.shoulderY else a0.baseY
                val y1 = if (archDir < 0f) a1.shoulderY else a1.baseY
                val dx = a1.x - a0.x
                val archH = fontSize * prng.range(0.24f, 0.52f) * archDir
                val cp1x = a0.x + dx * 0.30f
                val cp1y = y0 + archH
                val cp2x = a0.x + dx * 0.70f
                val cp2y = y1 + archH

                val steps = 10
                val ptsX = FloatArray(steps + 1)
                val ptsY = FloatArray(steps + 1)
                for (s in 0..steps) {
                    val t = s.toFloat() / steps
                    val mt = 1f - t
                    ptsX[s] = softClamp(mt * mt * mt * a0.x + 3f * mt * mt * t * cp1x + 3f * mt * t * t * cp2x + t * t * t * a1.x, vineMinX, vineMaxX, vineCushion)
                    ptsY[s] = softClamp(mt * mt * mt * y0 + 3f * mt * mt * t * cp1y + 3f * mt * t * t * cp2y + t * t * t * y1, vineMinY, vineMaxY, vineCushion)
                }

                val bridgeStrokeW = baseStroke * 0.85f
                val bridgeDurMs = (a1.birthMs - a0.birthMs).toFloat().coerceIn(180f, 500f)
                val segs = buildWeaveSegments(prng.intRange(2, 4), if (prng.nextFloat() < 0.5f) 0 else 1, bridgeStrokeW)
                val bLeaves = mutableListOf<WpLeaf>()
                if (prng.nextFloat() < 0.65f) {
                    val lu = prng.range(0.32f, 0.68f)
                    bLeaves +=
                        WpLeaf(
                            u = lu,
                            angleOffsetRad = archDir * prng.range(0.55f, 0.95f),
                            len = fontSize * prng.range(0.20f, 0.34f),
                            width = fontSize * prng.range(0.08f, 0.14f),
                            birthOffsetMs = (lu * bridgeDurMs * 0.65f).toInt(),
                            layer = layerAtU(segs, lu),
                        )
                }
                bridges +=
                    WpBridge(
                        ptsX = ptsX,
                        ptsY = ptsY,
                        strokeW = bridgeStrokeW,
                        birthMs = minOf(a0.birthMs, a1.birthMs) + 30L,
                        growDurMs = bridgeDurMs,
                        segments = segs,
                        leaves = bLeaves,
                        seed = prng.intRange(1, 999999),
                    )
            } else if (a0.wordId != a1.wordId) {
                val nextIdx = (a0.clusterIdx + 1).coerceAtMost(clusters.lastIndex)
                val spaceBirthMs = maxOf(clusterBirths[nextIdx], a0.birthMs + 75L)
                val dirSign = if (a0.isRtl) -1f else 1f
                val stubAngle = if (prng.nextFloat() < 0.5f) -0.35f else 0.25f
                cutStubs +=
                    WpCutStub(
                        startX = a0.x,
                        startY = a0.shoulderY + (a0.baseY - a0.shoulderY) * 0.4f,
                        dirX = dirSign * cos(stubAngle),
                        dirY = sin(stubAngle),
                        maxLen = fontSize * prng.range(0.24f, 0.38f),
                        strokeW = baseStroke * 0.9f,
                        birthMs = a0.birthMs,
                        cutMs = spaceBirthMs,
                        layer = if (prng.nextFloat() < 0.5f) 0 else 1,
                        seed = prng.intRange(1, 999999),
                    )
            }
        }

        return WpGardenLine(vines, bridges, cutStubs, roses)
    }

    private fun drawBotanyLayer(
        canvas: Canvas,
        botany: WpGardenLine,
        targetLayer: Int,
        nowMs: Long,
        boilTick: Int,
        breezeSec: Float,
        wither: Float,
        bgColor: Int,
        stemColor: Int,
        roseColor: Int,
        lineColor: Int,
    ) {
        if (wither <= 0.01f) return
        val isWithering = wither < 0.999f

        // 1. Weaving Vines + Thorns, Leaves & Curls.
        for (vIdx in botany.vines.indices) {
            val vine = botany.vines[vIdx]
            val elapsedMs = (nowMs - vine.birthMs).toFloat()
            if (elapsedMs <= 0f) continue
            val rawGrow = (elapsedMs / vine.growDurMs).coerceIn(0f, 1f)
            val maxU = 1f - (1f - rawGrow) * (1f - rawGrow) * (1f - rawGrow)
            if (maxU <= 0.01f) continue

            val maxIdx = vine.ptsX.lastIndex
            val rootX = vine.ptsX[0]
            val rootY = vine.ptsY[0]
            val ageSec = elapsedMs / 1000f
            val birthSway = exp(-ageSec * 3.2f) * sin(ageSec * 11f) * 0.14f
            val breezeSway = sin(breezeSec * 1.45f + vine.swayPhase) * 0.035f
            val boilRot = boilHash(vine.seed, boilTick) * 0.03f
            val wiltDroop = if (isWithering) (1f - wither) * 0.08f * (if ((vine.seed and 1) == 0) 1f else -1f) else 0f
            val jx = boilHash(vine.seed xor 0x1A2B3C4D, boilTick) * 1.15f
            val jy = boilHash(vine.seed xor 0x5E6F7A8B, boilTick) * 1.15f
            val totalSwayRad = birthSway + breezeSway + boilRot + wiltDroop
            val stemScale = if (isWithering) 0.85f + 0.15f * wither else 1f

            canvas.save()
            canvas.translate(rootX + jx, rootY + jy)
            canvas.rotate(totalSwayRad * 180f / PI.toFloat())
            if (isWithering) canvas.scale(stemScale, stemScale)
            canvas.translate(-rootX, -rootY)

            for (seg in vine.segments) {
                if (seg.layer != targetLayer) continue
                val uEnd = minOf(seg.u1, maxU)
                if (uEnd <= seg.u0 + 0.005f) continue
                vinePath.rewind()
                val (sx, sy, sIdx) = evalPolyline(vine.ptsX, vine.ptsY, seg.u0)
                vinePath.moveTo(sx, sy)
                val lastWhole = (uEnd * maxIdx).toInt().coerceIn(0, maxIdx)
                for (i in (sIdx + 1)..lastWhole) {
                    if (i > 0 && i <= maxIdx) vinePath.lineTo(vine.ptsX[i], vine.ptsY[i])
                }
                val (ex, ey, _) = evalPolyline(vine.ptsX, vine.ptsY, uEnd)
                vinePath.lineTo(ex, ey)
                strokePaint.color = withAlpha(stemColor, wither)
                strokePaint.strokeWidth = if (isWithering) seg.strokeW * (0.35f + 0.65f * wither) else seg.strokeW
                canvas.drawPath(vinePath, strokePaint)
            }

            for (thorn in vine.thorns) {
                if (thorn.layer != targetLayer || maxU < thorn.u) continue
                val tGrow = ((maxU - thorn.u) / 0.10f).coerceIn(0.15f, 1f)
                val (tx, ty, idx) = evalPolyline(vine.ptsX, vine.ptsY, thorn.u)
                val tang = atan2(vine.ptsY[idx + 1] - vine.ptsY[idx], vine.ptsX[idx + 1] - vine.ptsX[idx])
                drawThorn(canvas, tx, ty, tang, thorn.side, thorn.len * tGrow * wither, stemColor, wither)
            }

            for (leaf in vine.leaves) {
                if (leaf.layer != targetLayer || maxU < leaf.u) continue
                val lElapsed = elapsedMs - leaf.birthOffsetMs
                if (lElapsed <= 0f) continue
                val lScale = gardenSpring(lElapsed / 1000f) * wither
                val (lx, ly, idx) = evalPolyline(vine.ptsX, vine.ptsY, leaf.u)
                val tang = atan2(vine.ptsY[idx + 1] - vine.ptsY[idx], vine.ptsX[idx + 1] - vine.ptsX[idx])
                drawLeaf(canvas, lx, ly, tang + leaf.angleOffsetRad, leaf.len, leaf.width, lScale, stemColor, bgColor, wither)
            }

            val curl = vine.curl
            if (curl != null && curl.layer == targetLayer && maxU > 0.92f) {
                val curlGrow = ((maxU - 0.92f) / 0.08f).coerceIn(0f, 1f)
                val tipX = vine.ptsX[maxIdx]
                val tipY = vine.ptsY[maxIdx]
                val tang = atan2(vine.ptsY[maxIdx] - vine.ptsY[maxIdx - 1], vine.ptsX[maxIdx] - vine.ptsX[maxIdx - 1])
                curlPath.rewind()
                val maxA = curl.turns * 2f * PI.toFloat() * curlGrow
                val centerDist = curl.radius * (0.55f + 0.45f * wither)
                val cx = tipX + cos(tang + curl.direction * (PI.toFloat() / 2f)) * centerDist
                val cy = tipY + sin(tang + curl.direction * (PI.toFloat() / 2f)) * centerDist
                val startAng = atan2(tipY - cy, tipX - cx)
                val steps = 24
                for (s in 0..steps) {
                    val f = s.toFloat() / steps
                    val ang = startAng + curl.direction * maxA * f
                    val r = centerDist * (1f - f * 0.78f)
                    val px = cx + cos(ang) * r
                    val py = cy + sin(ang) * r
                    if (s == 0) curlPath.moveTo(px, py) else curlPath.lineTo(px, py)
                }
                strokePaint.color = withAlpha(stemColor, 0.90f * wither)
                strokePaint.strokeWidth = if (isWithering) curl.strokeW * (0.4f + 0.6f * wither) else curl.strokeW
                canvas.drawPath(curlPath, strokePaint)
            }

            canvas.restore()
        }

        // 2. Arching Word Bridges.
        for (bridge in botany.bridges) {
            val elapsedMs = (nowMs - bridge.birthMs).toFloat()
            if (elapsedMs <= 0f) continue
            val rawGrow = (elapsedMs / bridge.growDurMs).coerceIn(0f, 1f)
            val maxU = 1f - (1f - rawGrow) * (1f - rawGrow)
            if (maxU <= 0.01f) continue

            val jx = boilHash(bridge.seed, boilTick) * 0.9f
            val jy = boilHash(bridge.seed xor 0x3C4D5E6F, boilTick) * 0.9f
            val maxIdx = bridge.ptsX.lastIndex

            canvas.save()
            canvas.translate(jx, jy)
            for (seg in bridge.segments) {
                if (seg.layer != targetLayer) continue
                val uEnd = minOf(seg.u1, maxU)
                if (uEnd <= seg.u0 + 0.005f) continue
                vinePath.rewind()
                val (sx, sy, sIdx) = evalPolyline(bridge.ptsX, bridge.ptsY, seg.u0)
                vinePath.moveTo(sx, sy)
                val lastWhole = (uEnd * maxIdx).toInt().coerceIn(0, maxIdx)
                for (i in (sIdx + 1)..lastWhole) vinePath.lineTo(bridge.ptsX[i], bridge.ptsY[i])
                val (ex, ey, _) = evalPolyline(bridge.ptsX, bridge.ptsY, uEnd)
                vinePath.lineTo(ex, ey)
                strokePaint.color = withAlpha(stemColor, 0.88f * wither)
                strokePaint.strokeWidth = if (isWithering) bridge.strokeW * (0.35f + 0.65f * wither) else bridge.strokeW
                canvas.drawPath(vinePath, strokePaint)
            }
            for (leaf in bridge.leaves) {
                if (leaf.layer != targetLayer || maxU < leaf.u) continue
                val lElapsed = elapsedMs - leaf.birthOffsetMs
                if (lElapsed <= 0f) continue
                val lScale = gardenSpring(lElapsed / 1000f) * wither
                val (lx, ly, idx) = evalPolyline(bridge.ptsX, bridge.ptsY, leaf.u)
                val tang = atan2(bridge.ptsY[idx + 1] - bridge.ptsY[idx], bridge.ptsX[idx + 1] - bridge.ptsX[idx])
                drawLeaf(canvas, lx, ly, tang + leaf.angleOffsetRad, leaf.len, leaf.width, lScale, stemColor, bgColor, wither)
            }
            canvas.restore()
        }

        // 3. Space-Cut Recoil Stubs.
        for (stub in botany.cutStubs) {
            if (stub.layer != targetLayer) continue
            val elapsedMs = (nowMs - stub.birthMs).toFloat()
            if (elapsedMs <= 0f) continue
            val growFrac = (elapsedMs / 180f).coerceIn(0f, 1f)
            val cutSec = ((nowMs - stub.cutMs).toFloat() / 1000f).coerceAtLeast(0f)
            val recoilFrac = if (nowMs <= stub.cutMs) 0f else gardenSpring(cutSec, k = 9f, w = 18f) * 0.56f
            val len = stub.maxLen * (growFrac - recoilFrac).coerceIn(0.18f, 1f) * wither
            if (len <= 1f) continue

            val sx = stub.startX + boilHash(stub.seed, boilTick) * 0.8f
            val sy = stub.startY + boilHash(stub.seed xor 0x11223344, boilTick) * 0.8f
            val ex = sx + stub.dirX * len
            val ey = sy + stub.dirY * len
            vinePath.rewind()
            vinePath.moveTo(sx, sy)
            vinePath.quadTo((sx + ex) * 0.5f, (sy + ey) * 0.5f - len * 0.14f, ex, ey)
            buttStrokePaint.color = withAlpha(stemColor, 0.86f * wither)
            buttStrokePaint.strokeWidth = stub.strokeW
            canvas.drawPath(vinePath, buttStrokePaint)
        }

        // 4. 6-Petal Spiral Roses.
        for (rose in botany.roses) {
            if (rose.layer != targetLayer) continue
            val elapsedMs = (nowMs - rose.birthMs).toFloat()
            if (elapsedMs <= 0f) continue

            val hostVine = botany.vines.getOrNull(rose.attachedVineIndex)
            var cx = rose.x
            var cy = rose.y
            if (hostVine != null) {
                val vAgeSec = ((nowMs - hostVine.birthMs).toFloat() / 1000f).coerceAtLeast(0f)
                val birthSway = exp(-vAgeSec * 3.2f) * sin(vAgeSec * 11f) * 0.14f
                val breezeSway = sin(breezeSec * 1.45f + hostVine.swayPhase) * 0.035f
                val boilRot = boilHash(hostVine.seed, boilTick) * 0.03f
                val wiltDroop = if (isWithering) (1f - wither) * 0.08f * (if ((hostVine.seed and 1) == 0) 1f else -1f) else 0f
                val rx0 = hostVine.ptsX[0]
                val ry0 = hostVine.ptsY[0]
                val stemScale = if (isWithering) 0.85f + 0.15f * wither else 1f
                val sx = rx0 + (rose.x - rx0) * stemScale
                val sy = ry0 + (rose.y - ry0) * stemScale
                val rad = birthSway + breezeSway + boilRot + wiltDroop
                val cosR = cos(rad)
                val sinR = sin(rad)
                val dx = sx - rx0
                val dy = sy - ry0
                cx = rx0 + dx * cosR - dy * sinR + boilHash(hostVine.seed xor 0x1A2B3C4D, boilTick) * 1.15f
                cy = ry0 + dx * sinR + dy * cosR + boilHash(hostVine.seed xor 0x5E6F7A8B, boilTick) * 1.15f
            }

            val roseBoil = boilHash(rose.seed, boilTick) * 0.03f
            drawSpiralRose(canvas, rose, cx, cy, elapsedMs, roseBoil, wither, stemColor, roseColor, lineColor, bgColor)
        }
    }

    private fun drawLeaf(
        canvas: Canvas,
        x: Float,
        y: Float,
        angleRad: Float,
        len: Float,
        width: Float,
        scale: Float,
        stemColor: Int,
        bgColor: Int,
        alpha: Float,
    ) {
        if (scale <= 0.02f || alpha <= 0.01f) return
        val l = len * scale
        val w = width * scale
        val cosA = cos(angleRad)
        val sinA = sin(angleRad)
        val tipX = x + cosA * l
        val tipY = y + sinA * l
        val normX = -sinA * w
        val normY = cosA * w

        leafPath.rewind()
        leafPath.moveTo(x, y)
        leafPath.cubicTo(
            x + cosA * l * 0.28f + normX,
            y + sinA * l * 0.28f + normY,
            x + cosA * l * 0.72f + normX * 0.55f,
            y + sinA * l * 0.72f + normY * 0.55f,
            tipX,
            tipY,
        )
        leafPath.cubicTo(
            x + cosA * l * 0.72f - normX * 0.55f,
            y + sinA * l * 0.72f - normY * 0.55f,
            x + cosA * l * 0.28f - normX,
            y + sinA * l * 0.28f - normY,
            x,
            y,
        )
        leafPath.close()
        fillPaint.color = withAlpha(stemColor, alpha)
        canvas.drawPath(leafPath, fillPaint)

        veinPath.rewind()
        veinPath.moveTo(x + cosA * l * 0.07f, y + sinA * l * 0.07f)
        veinPath.quadTo(
            x + cosA * l * 0.45f + normX * 0.10f,
            y + sinA * l * 0.45f + normY * 0.10f,
            x + cosA * l * 0.83f,
            y + sinA * l * 0.83f,
        )
        strokePaint.color = withAlpha(bgColor, 0.88f * alpha)
        strokePaint.strokeWidth = (l * 0.065f).coerceIn(1.0f, 2.2f)
        canvas.drawPath(veinPath, strokePaint)
    }

    private fun drawThorn(
        canvas: Canvas,
        x: Float,
        y: Float,
        tangentRad: Float,
        side: Float,
        len: Float,
        stemColor: Int,
        alpha: Float,
    ) {
        if (len <= 0.5f || alpha <= 0.01f) return
        val cosT = cos(tangentRad)
        val sinT = sin(tangentRad)
        val tipAngle = tangentRad + side * 1.12f
        val tipX = x + cos(tipAngle) * len
        val tipY = y + sin(tipAngle) * len
        val baseHalf = len * 0.36f
        thornPath.rewind()
        thornPath.moveTo(x - cosT * baseHalf, y - sinT * baseHalf)
        thornPath.lineTo(tipX, tipY)
        thornPath.lineTo(x + cosT * baseHalf * 0.55f, y + sinT * baseHalf * 0.55f)
        thornPath.close()
        fillPaint.color = withAlpha(stemColor, alpha)
        canvas.drawPath(thornPath, fillPaint)
    }

    private fun drawSpiralRose(
        canvas: Canvas,
        rose: WpRose,
        cx: Float,
        cy: Float,
        elapsedMs: Float,
        boilRot: Float,
        wither: Float,
        stemColor: Int,
        roseColor: Int,
        lineColor: Int,
        bgColor: Int,
    ) {
        val baseRadius = rose.radius * wither
        if (baseRadius <= 1f) return

        val calyxScale = gardenSpring(elapsedMs / 1000f)
        if (calyxScale > 0.02f) {
            calyxPath.rewind()
            val cr = baseRadius * 0.98f * calyxScale
            val lobes = 5
            val stepRad = (2f * PI.toFloat()) / lobes
            for (i in 0 until lobes) {
                val a0 = rose.baseRotRad + 0.35f + i * stepRad
                val aMid = a0 + stepRad * 0.5f
                val a1 = a0 + stepRad
                val x0 = cos(a0) * cr * 0.58f
                val y0 = sin(a0) * cr * 0.58f
                val qx = cos(aMid) * cr * 1.08f
                val qy = sin(aMid) * cr * 1.08f
                val x1 = cos(a1) * cr * 0.58f
                val y1 = sin(a1) * cr * 0.58f
                if (i == 0) calyxPath.moveTo(x0, y0)
                calyxPath.quadTo(qx, qy, x1, y1)
            }
            calyxPath.close()
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(boilRot * 180f / PI.toFloat())
            fillPaint.color = withAlpha(stemColor, 0.85f * wither)
            canvas.drawPath(calyxPath, fillPaint)
            canvas.restore()
        }

        val backColor = lerpArgb(roseColor, bgColor, 0.24f)
        val highlightColor = lerpArgb(roseColor, lineColor, 0.58f)
        val spiralColor =
            if (argbLuminance(roseColor) > 0.5f) lerpArgb(roseColor, bgColor, 0.55f)
            else lerpArgb(lineColor, Color.WHITE, 0.25f)
        val triadStep = (2.0 * PI / 3.0).toFloat()
        val roseAngleDeg = (rose.baseRotRad + boilRot) * 180f / PI.toFloat()

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(roseAngleDeg)

        for (pIdx in 0 until 6) {
            val pElapsed = elapsedMs - pIdx * 85f
            if (pElapsed <= 0f) continue
            val pScale = gardenSpring(pElapsed / 1000f)
            if (pScale <= 0.01f) continue

            val isBack = pIdx < 3
            val theta = if (isBack) pIdx * triadStep + 0.14f else (pIdx - 3) * triadStep + (PI.toFloat() / 3f)
            val dist = baseRadius * (if (isBack) 0.42f else 0.34f) * pScale
            val rx = baseRadius * (if (isBack) 0.62f else 0.56f) * pScale
            val ry = baseRadius * (if (isBack) 0.46f else 0.42f) * pScale

            canvas.save()
            canvas.rotate(theta * 180f / PI.toFloat())
            canvas.translate(dist, 0f)
            petalPath.rewind()
            petalPath.moveTo(-rx * 0.6f, 0f)
            petalPath.cubicTo(-rx * 0.35f, -ry, rx * 0.65f, -ry * 1.08f, rx, -ry * 0.14f)
            petalPath.cubicTo(rx * 1.06f, 0f, rx * 1.02f, ry * 0.18f, rx * 0.92f, ry * 0.32f)
            petalPath.cubicTo(rx * 0.52f, ry * 1.06f, -rx * 0.35f, ry * 0.95f, -rx * 0.6f, 0f)
            petalPath.close()
            fillPaint.color = withAlpha(if (isBack) backColor else roseColor, wither)
            canvas.drawPath(petalPath, fillPaint)

            if (!isBack) {
                veinPath.rewind()
                veinPath.moveTo(rx * 0.05f, -ry * 0.52f)
                veinPath.cubicTo(rx * 0.45f, -ry * 0.64f, rx * 0.72f, -ry * 0.35f, rx * 0.78f, 0f)
                strokePaint.color = withAlpha(highlightColor, 0.55f * wither)
                strokePaint.strokeWidth = (baseRadius * 0.09f).coerceIn(1.0f, 2.4f)
                canvas.drawPath(veinPath, strokePaint)
            }
            canvas.restore()
        }

        val spiralFrac = ((elapsedMs - 240f) / 340f).coerceIn(0f, 1f)
        if (spiralFrac > 0.05f) {
            spiralPath.rewind()
            val maxTheta = rose.turns * 2f * PI.toFloat() * spiralFrac
            val steps = 28
            val maxR = baseRadius * 0.42f
            for (s in 0..steps) {
                val frac = s.toFloat() / steps
                val th = maxTheta * frac
                val rr = maxR * (th / (rose.turns * 2f * PI.toFloat()))
                val sx = cos(th) * rr
                val sy = sin(th) * rr
                if (s == 0) spiralPath.moveTo(sx, sy) else spiralPath.lineTo(sx, sy)
            }
            strokePaint.color = withAlpha(spiralColor, 0.85f * wither)
            strokePaint.strokeWidth = (baseRadius * 0.11f).coerceIn(1.0f, 2.5f)
            canvas.drawPath(spiralPath, strokePaint)
        }

        canvas.restore()
    }

    // =========================================================================
    // 3-State Butterfly Flock Rendering
    // =========================================================================

    private fun drawButterflies(
        canvas: Canvas,
        baseSizePx: Float,
        textColor: Int,
        roseColor: Int,
        stemColor: Int,
        lineColor: Int,
    ) {
        if (baseSizePx <= 1f) return
        val hindColor = lerpArgb(textColor, roseColor, 0.18f)
        val rimColor = withAlpha(stemColor, 0.36f)
        val antWidth = (baseSizePx * 0.08f).coerceIn(0.9f, 1.8f)

        for (b in flockState.butterflies) {
            if (b.x <= 0f && b.y <= 0f) continue
            val s = baseSizePx * b.scale
            val wingScaleX = (0.18f + 0.82f * b.open).coerceIn(0.16f, 1.0f)
            val angDeg = b.angRad * 180f / PI.toFloat()

            canvas.save()
            canvas.translate(b.x, b.y)
            canvas.rotate(angDeg)

            for (sideIdx in 0..1) {
                val side = if (sideIdx == 0) -1f else 1f
                val wSpan = s * wingScaleX

                // Hindwing
                wingPath.rewind()
                wingPath.moveTo(0f, s * 0.04f)
                wingPath.cubicTo(side * wSpan * 0.62f, s * 0.08f, side * wSpan * 0.92f, s * 0.44f, side * wSpan * 0.66f, s * 0.78f)
                wingPath.cubicTo(side * wSpan * 0.38f, s * 0.92f, side * wSpan * 0.12f, s * 0.66f, 0f, s * 0.34f)
                wingPath.close()
                fillPaint.color = withAlpha(hindColor, 0.88f)
                canvas.drawPath(wingPath, fillPaint)
                strokePaint.color = rimColor
                strokePaint.strokeWidth = 1.0f
                canvas.drawPath(wingPath, strokePaint)

                // Forewing
                wingPath.rewind()
                wingPath.moveTo(0f, -s * 0.14f)
                wingPath.cubicTo(side * wSpan * 0.48f, -s * 0.96f, side * wSpan * 1.18f, -s * 0.92f, side * wSpan * 1.08f, -s * 0.22f)
                wingPath.cubicTo(side * wSpan * 0.96f, s * 0.18f, side * wSpan * 0.36f, s * 0.24f, 0f, s * 0.16f)
                wingPath.close()
                fillPaint.color = withAlpha(textColor, 0.93f)
                canvas.drawPath(wingPath, fillPaint)
                canvas.drawPath(wingPath, strokePaint)

                // Forewing oval spot
                spotPath.rewind()
                val fx = side * wSpan * 0.58f
                val fy = -s * 0.34f
                val fRx = (wSpan * 0.20f).coerceAtLeast(1f)
                val fRy = s * 0.16f
                spotPath.moveTo(fx - fRx, fy)
                spotPath.cubicTo(fx - fRx, fy - fRy, fx + fRx, fy - fRy, fx + fRx, fy)
                spotPath.cubicTo(fx + fRx, fy + fRy, fx - fRx, fy + fRy, fx - fRx, fy)
                spotPath.close()
                fillPaint.color = withAlpha(roseColor, 0.90f)
                canvas.drawPath(spotPath, fillPaint)

                // Hindwing dot
                fillPaint.color = withAlpha(lineColor, 0.72f)
                canvas.drawCircle(side * wSpan * 0.42f, s * 0.44f, (wSpan * 0.12f).coerceAtLeast(0.8f), fillPaint)
            }

            // Body & antennae
            bodyPath.rewind()
            val bw = (s * 0.085f).coerceAtLeast(1.2f)
            bodyPath.moveTo(0f, -s * 0.38f)
            bodyPath.cubicTo(bw, -s * 0.28f, bw, s * 0.16f, 0f, s * 0.48f)
            bodyPath.cubicTo(-bw, s * 0.16f, -bw, -s * 0.28f, 0f, -s * 0.38f)
            bodyPath.close()
            fillPaint.color = stemColor
            canvas.drawPath(bodyPath, fillPaint)

            strokePaint.color = stemColor
            strokePaint.strokeWidth = antWidth
            fillPaint.color = withAlpha(roseColor, 0.90f)
            for (sideIdx in 0..1) {
                val side = if (sideIdx == 0) -1f else 1f
                curlPath.rewind()
                curlPath.moveTo(side * bw * 0.35f, -s * 0.34f)
                curlPath.quadTo(side * s * 0.14f, -s * 0.62f, side * s * 0.28f, -s * 0.70f)
                canvas.drawPath(curlPath, strokePaint)
                canvas.drawCircle(side * s * 0.28f, -s * 0.70f, (s * 0.045f).coerceAtLeast(1.0f), fillPaint)
            }

            canvas.restore()
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private data class EvalPt(val x: Float, val y: Float, val idx: Int)

    private fun evalPolyline(ptsX: FloatArray, ptsY: FloatArray, u: Float): EvalPt {
        val maxIdx = ptsX.lastIndex
        if (maxIdx <= 0) return EvalPt(ptsX.firstOrNull() ?: 0f, ptsY.firstOrNull() ?: 0f, 0)
        val clamped = u.coerceIn(0f, 1f) * maxIdx
        val idx = clamped.toInt().coerceIn(0, maxIdx - 1)
        val f = clamped - idx
        return EvalPt(
            ptsX[idx] + (ptsX[idx + 1] - ptsX[idx]) * f,
            ptsY[idx] + (ptsY[idx + 1] - ptsY[idx]) * f,
            idx,
        )
    }

    private companion object {
        const val BLOOM_DUR_MS = 260L

        val CHAPTER_THEMES =
            listOf(
                WpChapterTheme(
                    bg = 0xFF140A1F.toInt(),
                    text = 0xFFFFFFFF.toInt(),
                    stem = 0xFF2FB8A6.toInt(),
                    rose = 0xFFE63CFF.toInt(),
                    line = 0xFFF9D1FF.toInt(),
                    flowerRes = R.drawable.tg_flower_1,
                ),
                WpChapterTheme(
                    bg = 0xFF133A2A.toInt(),
                    text = 0xFFF6F1E7.toInt(),
                    stem = 0xFF7FD18B.toInt(),
                    rose = 0xFFFF6B7A.toInt(),
                    line = 0xFFFFD6DB.toInt(),
                    flowerRes = R.drawable.tg_flower_2,
                ),
                WpChapterTheme(
                    bg = 0xFFF3EEE4.toInt(),
                    text = 0xFF161214.toInt(),
                    stem = 0xFF1C2B8F.toInt(),
                    rose = 0xFFA80D32.toInt(),
                    line = 0xFFFFD2C4.toInt(),
                    flowerRes = R.drawable.tg_flower_3,
                ),
                WpChapterTheme(
                    bg = 0xFF000000.toInt(),
                    text = 0xFFFFFFFF.toInt(),
                    stem = 0xFF3257FF.toInt(),
                    rose = 0xFFFF1400.toInt(),
                    line = 0xFFFFB4A8.toInt(),
                    flowerRes = R.drawable.tg_flower_4,
                ),
                WpChapterTheme(
                    bg = 0xFF0D1B4C.toInt(),
                    text = 0xFFFFFFFF.toInt(),
                    stem = 0xFF9FB4FF.toInt(),
                    rose = 0xFFFFCA58.toInt(),
                    line = 0xFFFFE6B8.toInt(),
                    flowerRes = R.drawable.tg_flower_5,
                ),
            )
    }
}

private data class WpChapterTheme(
    val bg: Int,
    val text: Int,
    val stem: Int,
    val rose: Int,
    val line: Int,
    @DrawableRes val flowerRes: Int,
)

private data class WpGraphemeCluster(
    val startOffset: Int,
    val endOffset: Int,
    val visualLine: Int,
    val runIndexOnLine: Int,
    val minLeft: Float,
    val maxRight: Float,
    val lineTop: Float,
    val lineBottom: Float,
    val lineBaseline: Float,
    val isRtl: Boolean,
    val isWhitespace: Boolean,
    val cumWeightStart: Float,
    val cumWeightEnd: Float,
)

private data class WpLineRunBounds(
    val minLeft: Float,
    val maxRight: Float,
    val isRtl: Boolean,
    val firstClusterBirthMs: Long = 0L,
    val lastClusterBirthMs: Long = 0L,
    val lastClusterEndMs: Long = 0L,
)

private data class WpBloomBand(
    val visualLine: Int,
    val runIndexOnLine: Int,
    val minLeft: Float,
    val maxRight: Float,
    val lineTop: Float,
    val lineBottom: Float,
    val lineBaseline: Float,
    val isRtl: Boolean,
    val birthMs: Long,
)

private data class WpSyllableSpan(
    val startMs: Int,
    val endMs: Int,
    val firstCluster: Int,
    val lastCluster: Int,
)

private data class WpWordAnchor(
    val centerX: Float,
    val topY: Float,
    val lineIndex: Int,
)

private data class WpMeasuredLyric(
    val layout: StaticLayout,
    val topLeftX: Float,
    val topLeftY: Float,
    val fontSizePx: Float,
    val letterSpacing: Float,
    val cleanLength: Int,
    val isComplexScript: Boolean,
    val lineStartMs: Long,
    val lineEndMs: Long,
    val typingFinishMs: Long,
    val clusters: List<WpGraphemeCluster>,
    val clusterBirths: LongArray,
    val visualLineRuns: List<List<WpLineRunBounds>>,
    val bloomBands: List<WpBloomBand>,
    val syllableSpans: List<WpSyllableSpan>,
    val wordTopAnchors: List<WpWordAnchor>,
    val wordCoreBoxes: List<RectF>,
    val wordIds: IntArray,
)

private class WpRevealCursor {
    var activeVisualLine: Int = 0
    var activeRunIndexOnLine: Int = 0
    var revealEdgeX: Float = 0f
    var hasVisibleGlyphs: Boolean = false
}

private class WpPrng(seed: Int) {
    private var state: Int = seed

    fun nextFloat(): Float {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + ((t xor (t ushr 7)) * (t or 61)))
        val res = t xor (t ushr 14)
        return (res.toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f
    }

    fun range(min: Float, max: Float): Float = min + (max - min) * nextFloat()

    fun intRange(min: Int, maxExclusive: Int): Int {
        val span = (maxExclusive - min).coerceAtLeast(1)
        return (min + (nextFloat() * span).toInt()).coerceIn(min, maxExclusive - 1)
    }
}

private data class WpWeaveSegment(val u0: Float, val u1: Float, val layer: Int, val strokeW: Float)
private data class WpThorn(val u: Float, val side: Float, val len: Float, val layer: Int)
private data class WpLeaf(val u: Float, val angleOffsetRad: Float, val len: Float, val width: Float, val birthOffsetMs: Int, val layer: Int)
private data class WpCurl(val layer: Int, val direction: Float, val radius: Float, val turns: Float, val strokeW: Float)
private data class WpRose(
    val x: Float,
    val y: Float,
    val radius: Float,
    val birthMs: Long,
    val layer: Int,
    val turns: Float,
    val baseRotRad: Float,
    val seed: Int,
    val attachedVineIndex: Int,
)
private data class WpVine(
    val ptsX: FloatArray,
    val ptsY: FloatArray,
    val birthMs: Long,
    val growDurMs: Float,
    val swayPhase: Float,
    val segments: List<WpWeaveSegment>,
    val thorns: List<WpThorn>,
    val leaves: List<WpLeaf>,
    val curl: WpCurl?,
    val seed: Int,
)
private data class WpBridge(
    val ptsX: FloatArray,
    val ptsY: FloatArray,
    val strokeW: Float,
    val birthMs: Long,
    val growDurMs: Float,
    val segments: List<WpWeaveSegment>,
    val leaves: List<WpLeaf>,
    val seed: Int,
)
private data class WpCutStub(
    val startX: Float,
    val startY: Float,
    val dirX: Float,
    val dirY: Float,
    val maxLen: Float,
    val strokeW: Float,
    val birthMs: Long,
    val cutMs: Long,
    val layer: Int,
    val seed: Int,
)
private class WpGardenLine(
    val vines: List<WpVine>,
    val bridges: List<WpBridge>,
    val cutStubs: List<WpCutStub>,
    val roses: List<WpRose>,
)
private data class WpAnchorNode(
    val clusterIdx: Int,
    val x: Float,
    val shoulderY: Float,
    val baseY: Float,
    val birthMs: Long,
    val wordId: Int,
    val visualLine: Int,
    val isRtl: Boolean,
)

private class WpStageContext {
    var lines: List<LyricsEntry> = emptyList()
    var anchorIndex: Int = -1
    var activeLine: LyricsEntry? = null
    var measured: WpMeasuredLyric? = null
    var botany: WpGardenLine? = null
    var viewportW: Float = 0f
    var viewportH: Float = 0f
    var butterflyBaseSizePx: Float = 36f
}

private enum class WpButterflyState { FLUTTERING, FLYING_TO_PERCH, PERCHED, TAKEOFF }
private enum class WpPerchMode { NONE, INTRO_CORNER, LYRIC_ANCHOR }

private class WpButterfly(val index: Int) {
    var state: WpButterflyState = WpButterflyState.FLUTTERING
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var angRad: Float = 0f
    var flapPhase: Float = index * 1.47f
    var open: Float = 0.72f
    val scale: Float = when (index) { 0 -> 1.08f; 1 -> 0.94f; 2 -> 0.88f; else -> 1.00f }
    val homeNormX: Float = when (index) { 0 -> 0.22f; 1 -> 0.78f; 2 -> 0.15f; else -> 0.85f }
    val homeNormY: Float = when (index) { 0 -> 0.28f; 1 -> 0.30f; 2 -> 0.52f; else -> 0.54f }
    val orbitAmpX: Float = if (index < 2) 0.14f else 0.08f
    val orbitAmpY: Float = if (index < 2) 0.07f else 0.12f
    val orbitSpeed: Float = 0.55f + (index % 3) * 0.13f
    val phaseOffset: Float = index * 1.68f
    val flapSpeed: Float = 15.5f + (index % 3) * 2.2f

    var perchMode: WpPerchMode = WpPerchMode.NONE
    var perchSlotIdx: Int = -1
    var perchIsRose: Boolean = false
    var perchX: Float = 0f
    var perchY: Float = 0f
    var takeoffTimerSec: Float = 0f
    var sitFlexTimerSec: Float = 0f
    var nextSitFlexInSec: Float = 1.8f + index * 0.65f
}

private class WpFlockState {
    val butterflies = Array(4) { WpButterfly(it) }
    private var initialized = false
    private var lastAnchorIdx = -1
    private var lastPosMs = Long.MIN_VALUE
    private var lastPerchMode = WpPerchMode.NONE

    private val candX = FloatArray(4)
    private val candY = FloatArray(4)
    private val candIsRose = BooleanArray(4)
    private val candSlotIdx = IntArray(4)
    private var candCount = 0

    fun onLinesChanged() {
        lastAnchorIdx = -1
        lastPosMs = Long.MIN_VALUE
        lastPerchMode = WpPerchMode.NONE
        for (b in butterflies) {
            if (b.state == WpButterflyState.PERCHED || b.state == WpButterflyState.FLYING_TO_PERCH) {
                triggerTakeoff(b, 0f, 0f)
            }
        }
    }

    fun ensureInitialized(w: Float, h: Float) {
        if (initialized || w <= 1f || h <= 1f) return
        initialized = true
        for (b in butterflies) {
            b.x = w * b.homeNormX
            b.y = h * b.homeNormY
            b.vx = 0f
            b.vy = 0f
            b.angRad = ((b.index % 2) * 2 - 1) * 0.18f
            b.open = 0.72f
            b.state = WpButterflyState.FLUTTERING
        }
    }

    private fun triggerTakeoff(b: WpButterfly, w: Float, h: Float) {
        val refW = if (w > 1f) w else 1080f
        val refH = if (h > 1f) h else 1920f
        val side = if (b.x >= refW * 0.5f) 1f else -1f
        b.state = WpButterflyState.TAKEOFF
        b.takeoffTimerSec = 0.44f + (b.index % 2) * 0.08f
        b.vx = side * refW * (0.14f + (b.index % 2) * 0.05f)
        b.vy = -refH * (0.24f + (b.index % 3) * 0.04f)
        b.perchMode = WpPerchMode.NONE
        b.perchSlotIdx = -1
        b.perchIsRose = false
    }

    private fun resolveRoseTarget(roseIdx: Int, nowMs: Long, breezeSec: Float, stage: WpStageContext, outIdx: Int): Boolean {
        val m = stage.measured ?: return false
        val botany = stage.botany ?: return false
        val rose = botany.roses.getOrNull(roseIdx) ?: return false
        val host = botany.vines.getOrNull(rose.attachedVineIndex)
        var lx = rose.x
        var ly = rose.y
        if (host != null) {
            val ageSec = ((nowMs - host.birthMs).toFloat() / 1000f).coerceAtLeast(0f)
            val rad = exp(-ageSec * 3.2f) * sin(ageSec * 11f) * 0.14f + sin(breezeSec * 1.45f + host.swayPhase) * 0.035f
            val rx0 = host.ptsX[0]
            val ry0 = host.ptsY[0]
            val dx = rose.x - rx0
            val dy = rose.y - ry0
            val c = cos(rad)
            val s = sin(rad)
            lx = rx0 + dx * c - dy * s
            ly = ry0 + dx * s + dy * c
        }
        candX[outIdx] = m.topLeftX + lx
        candY[outIdx] = m.topLeftY + ly - rose.radius * 0.52f
        return true
    }

    private fun addWordCandidate(anchors: List<WpWordAnchor>, aIdx: Int, pad: Float) {
        if (candCount >= 3 || aIdx !in anchors.indices) return
        val a = anchors[aIdx]
        candX[candCount] = a.centerX
        candY[candCount] = a.topY - pad
        candIsRose[candCount] = false
        candSlotIdx[candCount] = aIdx
        candCount++
    }

    private fun refreshCandidates(mode: WpPerchMode, nowMs: Long, breezeSec: Float, stage: WpStageContext) {
        candCount = 0
        val w = stage.viewportW
        val h = stage.viewportH
        if (mode == WpPerchMode.INTRO_CORNER) {
            candX[0] = w * 0.21f; candY[0] = h * 0.78f; candIsRose[0] = false; candSlotIdx[0] = 0
            candX[1] = w * 0.83f; candY[1] = h * 0.21f; candIsRose[1] = false; candSlotIdx[1] = 1
            candCount = 2
            return
        }
        if (mode != WpPerchMode.LYRIC_ANCHOR) return
        val m = stage.measured ?: return
        val anchors = m.wordTopAnchors
        if (anchors.isEmpty()) return
        val pad = stage.butterflyBaseSizePx * 0.34f

        var bloomedRoseIdx = -1
        val roses = stage.botany?.roses
        if (roses != null) {
            for (rIdx in roses.indices) {
                if (nowMs >= roses[rIdx].birthMs + 320L) {
                    bloomedRoseIdx = rIdx
                    break
                }
            }
        }

        val count = anchors.size
        if (count == 1) {
            addWordCandidate(anchors, 0, pad)
            if (bloomedRoseIdx >= 0 && resolveRoseTarget(bloomedRoseIdx, nowMs, breezeSec, stage, candCount)) {
                candIsRose[candCount] = true; candSlotIdx[candCount] = bloomedRoseIdx; candCount++
            }
        } else if (count == 2) {
            addWordCandidate(anchors, 0, pad)
            addWordCandidate(anchors, 1, pad)
            if (bloomedRoseIdx >= 0 && resolveRoseTarget(bloomedRoseIdx, nowMs, breezeSec, stage, candCount)) {
                candIsRose[candCount] = true; candSlotIdx[candCount] = bloomedRoseIdx; candCount++
            }
        } else {
            addWordCandidate(anchors, 0, pad)
            if (bloomedRoseIdx >= 0 && resolveRoseTarget(bloomedRoseIdx, nowMs, breezeSec, stage, candCount)) {
                candIsRose[candCount] = true; candSlotIdx[candCount] = bloomedRoseIdx; candCount++
            } else {
                addWordCandidate(anchors, count / 2, pad)
            }
            addWordCandidate(anchors, count - 1, pad)
        }
    }

    fun step(dtSec: Float, nowMs: Long, breezeSec: Float, stage: WpStageContext) {
        val w = stage.viewportW
        val h = stage.viewportH
        if (w <= 1f || h <= 1f) return
        ensureInitialized(w, h)

        val anchorChanged = stage.anchorIndex != lastAnchorIdx
        val seeked = lastPosMs != Long.MIN_VALUE && abs(nowMs - lastPosMs) > 550L
        lastAnchorIdx = stage.anchorIndex
        lastPosMs = nowMs

        if (anchorChanged || seeked) {
            for (b in butterflies) {
                if (b.state == WpButterflyState.PERCHED || b.state == WpButterflyState.FLYING_TO_PERCH) {
                    triggerTakeoff(b, w, h)
                }
            }
        }

        val lines = stage.lines
        val m = stage.measured
        val perchMode =
            when {
                lines.isEmpty() -> WpPerchMode.NONE
                nowMs < lines.first().time -> WpPerchMode.INTRO_CORNER
                m != null -> {
                    val heldAfterTyping = nowMs >= m.typingFinishMs + 900L
                    val inBreak = m.lineEndMs > m.lineStartMs && nowMs > m.lineEndMs + 300L
                    if (heldAfterTyping || inBreak) WpPerchMode.LYRIC_ANCHOR else WpPerchMode.NONE
                }
                else -> WpPerchMode.NONE
            }

        if (perchMode == WpPerchMode.NONE && lastPerchMode != WpPerchMode.NONE) {
            for (b in butterflies) {
                if (b.state == WpButterflyState.PERCHED || b.state == WpButterflyState.FLYING_TO_PERCH) {
                    triggerTakeoff(b, w, h)
                }
            }
        }

        if (perchMode != WpPerchMode.NONE) {
            refreshCandidates(perchMode, nowMs, breezeSec, stage)
            for (i in 0 until candCount) {
                val b = butterflies[i]
                if (b.state == WpButterflyState.FLUTTERING ||
                    (b.state == WpButterflyState.FLYING_TO_PERCH && (b.perchMode != perchMode || anchorChanged))
                ) {
                    b.state = WpButterflyState.FLYING_TO_PERCH
                    b.perchMode = perchMode
                    b.perchIsRose = candIsRose[i]
                    b.perchSlotIdx = candSlotIdx[i]
                    b.perchX = candX[i]
                    b.perchY = candY[i]
                } else if ((b.state == WpButterflyState.PERCHED || b.state == WpButterflyState.FLYING_TO_PERCH) &&
                    b.perchMode == perchMode &&
                    b.perchIsRose == candIsRose[i] &&
                    b.perchSlotIdx == candSlotIdx[i]
                ) {
                    b.perchX = candX[i]
                    b.perchY = candY[i]
                }
            }
        }
        lastPerchMode = perchMode

        val marginX = w * 0.06f
        val marginY = h * 0.08f
        val safePad = stage.butterflyBaseSizePx * 2.2f

        for (b in butterflies) {
            when (b.state) {
                WpButterflyState.TAKEOFF -> {
                    b.takeoffTimerSec -= dtSec
                    val side = if (b.x >= w * 0.5f) 1f else -1f
                    b.vx += side * w * 0.22f * dtSec
                    b.vy += -h * 0.34f * dtSec
                    b.vx *= exp(-dtSec * 2.2f)
                    b.vy *= exp(-dtSec * 2.2f)
                    b.x += b.vx * dtSec
                    b.y += b.vy * dtSec
                    b.flapPhase += dtSec * 23f
                    b.open = (0.5f + 0.5f * sin(b.flapPhase)).coerceIn(0.08f, 1f)
                    val targetBank = (b.vx / (w * 0.35f)).coerceIn(-0.75f, 0.75f)
                    b.angRad += (targetBank - b.angRad) * (1f - exp(-dtSec * 10f))
                    if (b.takeoffTimerSec <= 0f) b.state = WpButterflyState.FLUTTERING
                }

                WpButterflyState.FLUTTERING -> {
                    val orbitA = breezeSec * b.orbitSpeed + b.phaseOffset
                    var tx = w * b.homeNormX + sin(orbitA) * w * b.orbitAmpX
                    var ty = h * b.homeNormY + sin(orbitA * 2f + 0.7f) * h * b.orbitAmpY
                    if (perchMode == WpPerchMode.NONE && m != null) {
                        val bL = m.topLeftX - safePad
                        val bT = m.topLeftY - safePad
                        val bR = m.topLeftX + m.layout.width + safePad
                        val bB = m.topLeftY + m.layout.height + safePad
                        if (b.x in bL..bR && b.y in bT..bB) {
                            val rdx = b.x - (bL + bR) * 0.5f
                            val rdy = b.y - (bT + bB) * 0.5f
                            val rDist = hypot(rdx, rdy).coerceAtLeast(1f)
                            tx += (rdx / rDist) * w * 0.18f
                            ty += -h * 0.16f + (rdy / rDist) * h * 0.08f
                        }
                    }
                    b.vx += ((tx - b.x) * 4.2f - b.vx * 2.7f) * dtSec
                    b.vy += ((ty - b.y) * 4.2f - b.vy * 2.7f) * dtSec
                    b.x += b.vx * dtSec
                    b.y += b.vy * dtSec + sin(b.flapPhase * 0.45f) * 16f * dtSec
                    b.flapPhase += dtSec * b.flapSpeed
                    b.open = (0.5f + 0.5f * sin(b.flapPhase)).coerceIn(0.08f, 1f)
                    val targetBank = (b.vx / (w * 0.30f)).coerceIn(-0.72f, 0.72f)
                    b.angRad += (targetBank - b.angRad) * (1f - exp(-dtSec * 8f))
                }

                WpButterflyState.FLYING_TO_PERCH -> {
                    val dx = b.perchX - b.x
                    val dy = b.perchY - b.y
                    val dist = hypot(dx, dy)
                    if (dist < 5f && hypot(b.vx, b.vy) < 34f) {
                        b.state = WpButterflyState.PERCHED
                        b.x = b.perchX; b.y = b.perchY; b.vx = 0f; b.vy = 0f
                        b.sitFlexTimerSec = 0f
                        b.nextSitFlexInSec = 1.6f + b.index * 0.65f
                    } else {
                        val arcFactor = ((dist - 24f) / 180f).coerceIn(0f, 1f)
                        val invDist = 1f / dist.coerceAtLeast(1f)
                        val swirl = sin(dist * 0.014f + b.phaseOffset) * 52f * arcFactor
                        val pullK = if (dist < 48f) 11.5f else 6.8f
                        val dampK = if (dist < 48f) 6.4f else 4.2f
                        b.vx += ((dx + (-dy * invDist) * swirl) * pullK - b.vx * dampK) * dtSec
                        b.vy += ((dy + (dx * invDist) * swirl) * pullK - b.vy * dampK) * dtSec
                        b.x += b.vx * dtSec
                        b.y += b.vy * dtSec
                        val flapRate = 6.5f + 10.5f * (dist / (h * 0.25f)).coerceIn(0f, 1f)
                        b.flapPhase += dtSec * flapRate
                        b.open = (0.45f + 0.45f * sin(b.flapPhase)).coerceIn(0.10f, 0.96f)
                        val settleBank = if (dist < 56f) ((b.index % 2) * 2 - 1) * 0.18f else (b.vx / (w * 0.32f)).coerceIn(-0.68f, 0.68f)
                        b.angRad += (settleBank - b.angRad) * (1f - exp(-dtSec * 9f))
                    }
                }

                WpButterflyState.PERCHED -> {
                    val bx = if (b.perchIsRose) 0f else sin(breezeSec * 1.45f + b.phaseOffset) * 2.0f
                    val by = if (b.perchIsRose) 0f else cos(breezeSec * 1.15f + b.phaseOffset) * 1.0f
                    b.x = b.perchX + bx
                    b.y = b.perchY + by
                    b.flapPhase += dtSec * 2.15f
                    var burstBoost = 0f
                    if (b.sitFlexTimerSec > 0f) {
                        b.sitFlexTimerSec = (b.sitFlexTimerSec - dtSec).coerceAtLeast(0f)
                        burstBoost = 0.44f * sin((1f - b.sitFlexTimerSec / 0.56f) * PI.toFloat())
                    } else {
                        b.nextSitFlexInSec -= dtSec
                        if (b.nextSitFlexInSec <= 0f) {
                            b.sitFlexTimerSec = 0.56f
                            b.nextSitFlexInSec = 2.6f + (b.index % 3) * 0.65f
                        }
                    }
                    b.open = (0.22f + 0.14f * sin(b.flapPhase) + burstBoost).coerceIn(0.06f, 0.95f)
                    val sitTilt = ((b.index % 2) * 2 - 1) * 0.18f + sin(breezeSec * 1.2f + b.phaseOffset) * 0.04f
                    b.angRad += (sitTilt - b.angRad) * (1f - exp(-dtSec * 8f))
                }
            }
            b.x = b.x.coerceIn(marginX, (w - marginX).coerceAtLeast(marginX))
            b.y = b.y.coerceIn(marginY, (h - marginY).coerceAtLeast(marginY))
        }
    }
}

// =============================================================================
// Shared Pure Helpers
// =============================================================================

private fun decodeDownsampledFlower(
    res: android.content.res.Resources,
    @DrawableRes resId: Int,
    maxDimPx: Int,
): Bitmap? =
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(res, resId, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return@runCatching null
        var sample = 1
        while (maxOf(w / (sample * 2), h / (sample * 2)) >= maxDimPx) {
            sample *= 2
        }
        val opts =
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        BitmapFactory.decodeResource(res, resId, opts)
    }.getOrNull()

private fun computeChapterIndices(lines: List<LyricsEntry>): IntArray {
    if (lines.isEmpty()) return IntArray(0)
    val result = IntArray(lines.size)
    var chapter = 0
    var linesInChapter = 0
    var prevNonBlank = -1
    for (i in lines.indices) {
        if (lines[i].text.isBlank()) {
            result[i] = chapter
            continue
        }
        if (prevNonBlank >= 0) {
            val prev = lines[prevNonBlank]
            val prevEnd = if (prev.durationMs > 0L) prev.time + prev.durationMs else prev.time + 3500L
            if (lines[i].time - prevEnd > 2200L || linesInChapter >= 4) {
                chapter = (chapter + 1) % 5
                linesInChapter = 1
            } else {
                linesInChapter++
            }
        } else {
            linesInChapter = 1
        }
        result[i] = chapter
        prevNonBlank = i
    }
    return result
}

private fun findActiveLineIndex(lines: List<LyricsEntry>, posMs: Long): Int {
    if (lines.isEmpty()) return -1
    if (posMs < lines.first().time) return 0
    var active = 0
    for (i in lines.indices) {
        if (lines[i].time <= posMs) active = i else break
    }
    return active.coerceIn(0, lines.lastIndex)
}

private fun retainedLineIndex(lines: List<LyricsEntry>, rawIndex: Int): Int {
    if (lines.isEmpty()) return -1
    val clamped = rawIndex.coerceIn(0, lines.lastIndex)
    if (lines[clamped].text.isNotBlank()) return clamped
    for (i in clamped - 1 downTo 0) {
        if (lines[i].text.isNotBlank()) return i
    }
    return 0
}

private fun effectiveLineEndMs(lines: List<LyricsEntry>, idx: Int): Long {
    val line = lines.getOrNull(idx) ?: return 0L
    if (line.durationMs > 0L) return line.time + line.durationMs
    val words = line.words
    if (!words.isNullOrEmpty()) {
        val lastEnd = (words.last().endTime * 1000.0).roundToInt().toLong()
        if (lastEnd > line.time) return lastEnd
    }
    val nextTime = lines.getOrNull(idx + 1)?.time
    if (nextTime != null && nextTime > line.time) {
        val gap = nextTime - line.time
        return if (gap > 3000L) minOf(nextTime - 1L, line.time + 4000L) else (nextTime - 1L)
    }
    return line.time + (line.text.trim().length * 65L).coerceIn(2200L, 4500L)
}

private fun computeClusterTimings(
    lineStartMs: Long,
    lineEndMs: Long,
    cleanLength: Int,
    clusters: List<WpGraphemeCluster>,
    syllableSpans: List<WpSyllableSpan>,
    outBirths: LongArray,
    outEnds: LongArray,
) {
    if (clusters.isEmpty()) return
    if (syllableSpans.isNotEmpty()) {
        val assigned = BooleanArray(clusters.size)
        val spanEndByC = LongArray(clusters.size)
        for (span in syllableSpans) {
            val activeMs = ((span.endMs - span.startMs) * 0.85f).coerceAtLeast(60f)
            val activeEndMs = span.startMs.toLong() + activeMs.toLong()
            val count = (span.lastCluster - span.firstCluster + 1).coerceAtLeast(1)
            for (cIdx in span.firstCluster..span.lastCluster) {
                if (cIdx in clusters.indices) {
                    val f0 = (cIdx - span.firstCluster).toFloat() / count.toFloat()
                    val f1 = (cIdx + 1 - span.firstCluster).toFloat() / count.toFloat()
                    outBirths[cIdx] = span.startMs + (f0 * activeMs).toLong()
                    outEnds[cIdx] = (span.startMs + (f1 * activeMs).toLong()).coerceAtLeast(outBirths[cIdx] + 1L)
                    spanEndByC[cIdx] = activeEndMs
                    assigned[cIdx] = true
                }
            }
        }
        var lastEnd = lineStartMs
        for (i in clusters.indices) {
            if (assigned[i]) {
                lastEnd = spanEndByC[i]
            } else {
                var nextStart = Long.MAX_VALUE
                for (j in i + 1 until clusters.size) {
                    if (assigned[j]) {
                        nextStart = outBirths[j]
                        break
                    }
                }
                val b = minOf(lastEnd, nextStart).coerceAtLeast(lineStartMs)
                outBirths[i] = b
                outEnds[i] = maxOf(b, lastEnd)
            }
        }
    } else {
        val dur =
            if (lineEndMs > lineStartMs) (lineEndMs - lineStartMs).toFloat()
            else (cleanLength * 65).coerceIn(2200, 4500).toFloat()
        val windowMs = (dur * 0.70f).coerceIn(420f, 4500f)
        for (i in clusters.indices) {
            val b = lineStartMs + (clusters[i].cumWeightStart * windowMs).toLong()
            val e = lineStartMs + (clusters[i].cumWeightEnd * windowMs).toLong()
            outBirths[i] = b
            outEnds[i] = maxOf(b + 1L, e)
        }
    }
}

private fun bloomSpring(p: Float): Float {
    if (p <= 0f) return 0f
    if (p >= 1f) return 1f
    return 1f - exp(-3.1f * p) * cos(1.5f * PI.toFloat() * p)
}

private fun gardenSpring(tSec: Float, k: Float = 7f, w: Float = 15f): Float {
    if (tSec <= 0f) return 0f
    return (1f - exp(-tSec * k) * cos(tSec * w)).coerceIn(0f, 1.25f)
}

private fun boilHash(seed: Int, boilTick: Int): Float {
    var h = seed xor (boilTick * 0x45D9F3B)
    h = (h xor (h ushr 16)) * 0x45D9F3B
    h = (h xor (h ushr 16)) * 0x45D9F3B
    h = h xor (h ushr 16)
    return ((h and 0xFFFF) / 32767.5f) - 1f
}

private fun softClamp(v: Float, minB: Float, maxB: Float, cushion: Float): Float {
    if (minB >= maxB) return (minB + maxB) * 0.5f
    val c = cushion.coerceAtMost((maxB - minB) * 0.25f).coerceAtLeast(1f)
    return when {
        v < minB + c -> {
            val over = (minB + c) - v
            minB + c * (1f - over / (over + c))
        }
        v > maxB - c -> {
            val over = v - (maxB - c)
            maxB - c * (1f - over / (over + c))
        }
        else -> v
    }.coerceIn(minB, maxB)
}

private fun fastOutSlowIn(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun lerpArgb(a: Int, b: Int, t: Float): Int {
    val f = t.coerceIn(0f, 1f)
    val aA = Color.alpha(a)
    val aR = Color.red(a)
    val aG = Color.green(a)
    val aB = Color.blue(a)
    return Color.argb(
        (aA + (Color.alpha(b) - aA) * f).roundToInt().coerceIn(0, 255),
        (aR + (Color.red(b) - aR) * f).roundToInt().coerceIn(0, 255),
        (aG + (Color.green(b) - aG) * f).roundToInt().coerceIn(0, 255),
        (aB + (Color.blue(b) - aB) * f).roundToInt().coerceIn(0, 255),
    )
}

private fun withAlpha(argb: Int, factor: Float): Int {
    val a = (Color.alpha(argb) * factor.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
    return (argb and 0x00FFFFFF) or (a shl 24)
}

private fun argbLuminance(argb: Int): Float =
    (0.2126f * Color.red(argb) + 0.7152f * Color.green(argb) + 0.0722f * Color.blue(argb)) / 255f

private fun containsComplexScript(text: String): Boolean {
    for (ch in text) {
        val code = ch.code
        if (
            code in 0x0600..0x06FF ||
            code in 0x0750..0x077F ||
            code in 0x0900..0x097F ||
            code in 0x0B80..0x0BFF ||
            code in 0x0C00..0x0C7F ||
            code in 0x0C80..0x0CFF ||
            code in 0x0D00..0x0D7F ||
            code in 0x0E00..0x0E7F
        ) {
            return true
        }
    }
    return false
}

private fun isPrimaryStrongRtl(text: String): Boolean {
    for (c in text) {
        when (Character.getDirectionality(c)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            else -> continue
        }
    }
    return false
}
