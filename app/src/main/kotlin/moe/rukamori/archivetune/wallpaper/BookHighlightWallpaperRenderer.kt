/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import java.lang.Character
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import moe.rukamori.archivetune.lyrics.LyricsEntry

/**
 * Native hardware-Canvas renderer porting [BookHighlightLyricsView] for Android's [WallpaperService]:
 * - Warm tactile paper canvas (`#F7F3EA`) with pre-baked low-cost paper grain & subtle edge vignette.
 * - 5x5 unified serif book-page spread with surrounding song lyrics embedded in deterministic inner-core
 *   cells (`StaticLayout` preserving Malayalam, Tamil, Arabic, and Latin BiDi shaping).
 * - Smooth 380–560ms cubic ease-in-out camera pan + 1.06f -> 0.91f -> 1.06f zoom breath centering the
 *   active lyric cleanly inside the Lock Screen safe zone.
 * - Live Stabilo Yellow (`#FFE854`) highlighter sweep synced to `positionMs` + clamped pen-tip follow.
 */
internal class BookHighlightWallpaperRenderer(
    context: Context,
) : LyricsWallpaperRenderer {
    private val density = context.resources.displayMetrics.density
    private val scaledDensity = context.resources.displayMetrics.scaledDensity

    private var stageW = 0
    private var stageH = 0
    private var safeTop = 0f
    private var safeBottom = 0f

    // Geometry in px (recomputed on surface size change).
    private var gutterXPx = 0f
    private var gutterYPx = 0f
    private var cellWPx = 0f
    private var cellHPx = 0f
    private var cellPadHPx = 0f
    private var cellPadVPx = 0f
    private var cellInnerHPx = 1f
    private var linesPerCell = 8
    private var charsPerLineEst = 28

    // Cached 5x5 cells & active runs for current rolling window.
    private var cachedLinesRef: List<LyricsEntry> = emptyList()
    private var cachedAnchorIdx = -1
    private var cachedWindowKey = ""
    private val cells = ArrayList<BookWpCell>(25)
    private var activeCell: BookWpCell? = null
    private val activeRuns = ArrayList<BookWpHighlightRun>(16)
    private var activeRunsCenterX = 0f
    private var activeRunsCenterY = 0f
    private var hasActiveRunsCenter = false

    // Camera pan & zoom breath state.
    private var camInitialized = false
    private var camCurrentX = 0f
    private var camCurrentY = 0f
    private var camStartX = 0f
    private var camStartY = 0f
    private var camTargetX = 0f
    private var camTargetY = 0f
    private var panStartElapsedMs = 0L
    private var panDurationMs = 440f
    private var isPanning = false
    private var camScale = 1.06f

    // Damped Stabilo pen-tip follow & seek detector.
    private var penFollowX = 0f
    private var penFollowY = 0f
    private var lastWallElapsedMs = -1L
    private var lastPosMs = Long.MIN_VALUE

    // Pre-allocated paints & pre-baked paper texture/vignette (zero per-frame allocs).
    private val paperPaint = Paint().apply { color = PAPER_COLOR }
    private val grainPaint = Paint()
    private var grainBitmap: Bitmap? = null
    private val vignettePaint = Paint()
    private val proseTextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = PROSE_INK_COLOR
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        }
    private val highlightOuterPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = HIGHLIGHT_OUTER_COLOR
        }
    private val highlightCorePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = HIGHLIGHT_CORE_COLOR
        }
    private val highlightWashPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = HIGHLIGHT_WASH_COLOR
        }
    private val tmpOuterRect = RectF()
    private val tmpCoreRect = RectF()
    private val sweepSegments = ArrayList<BookWpSegment>(16)

    init {
        initPaperGrainShader()
    }

    private fun initPaperGrainShader() {
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        var state = 0x5A17C0DE
        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            state += 0x6D2B79F5
            var t = state
            t = (t xor (t ushr 15)) * (t or 1)
            t = t xor (t + ((t xor (t ushr 7)) * (t or 61)))
            val r = (t xor (t ushr 14)) and 0xFF
            // Subtle warm fiber speckle at ~3% alpha.
            pixels[i] =
                if ((r and 1) == 0) Color.argb((r % 9) + 2, 110, 92, 68)
                else Color.argb((r % 7) + 2, 255, 252, 245)
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        grainBitmap = bmp
        grainPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    override fun onSurfaceSizeChanged(
        width: Int,
        height: Int,
        safeTopPx: Float,
        safeBottomPx: Float,
    ) {
        val changed = stageW != width || stageH != height || abs(safeTop - safeTopPx) > 1f || abs(safeBottom - safeBottomPx) > 1f
        stageW = width
        stageH = height
        safeTop = safeTopPx
        safeBottom = safeBottomPx
        if (!changed || width <= 0 || height <= 0) return

        val w = width.toFloat()
        val h = height.toFloat()
        val safeH = (safeBottom - safeTop).coerceAtLeast(h * 0.36f)

        gutterXPx = 20f * density
        gutterYPx = 4f * density
        cellWPx = w * 0.78f
        cellHPx = maxOf(safeH * 0.92f, h * 0.62f)
        cellPadHPx = 18f * density
        cellPadVPx = 6f * density
        cellInnerHPx = (cellHPx - cellPadVPx * 2f).coerceAtLeast(1f)

        val baseSp = (w / scaledDensity * 0.056f).coerceIn(18f, 23f)
        val lineHeightPx = baseSp * 1.42f * scaledDensity
        proseTextPaint.textSize = baseSp * scaledDensity
        linesPerCell = floor((cellInnerHPx / lineHeightPx).toDouble()).toInt().coerceAtLeast(4)
        val approxCharW = (baseSp * 0.50f) * scaledDensity
        charsPerLineEst = ((cellWPx - cellPadHPx * 2f) / approxCharW.coerceAtLeast(1f)).toInt().coerceIn(12, 80)

        vignettePaint.shader =
            LinearGradient(
                0f,
                0f,
                0f,
                h,
                intArrayOf(
                    Color.argb(28, 35, 39, 48),
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    Color.argb(34, 35, 39, 48),
                ),
                floatArrayOf(0f, 0.20f, 0.80f, 1f),
                Shader.TileMode.CLAMP,
            )

        cachedWindowKey = ""
        camInitialized = false
    }

    override fun reset() {
        cachedLinesRef = emptyList()
        cachedAnchorIdx = -1
        cachedWindowKey = ""
        cells.clear()
        activeCell = null
        activeRuns.clear()
        hasActiveRunsCenter = false
        camInitialized = false
        isPanning = false
        penFollowX = 0f
        penFollowY = 0f
        lastWallElapsedMs = -1L
        lastPosMs = Long.MIN_VALUE
    }

    override fun release() {
        cells.clear()
        activeRuns.clear()
        grainPaint.shader = null
        vignettePaint.shader = null
        val bmp = grainBitmap
        grainBitmap = null
        if (bmp != null && !bmp.isRecycled) {
            bmp.recycle()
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
            cachedAnchorIdx = -1
            cachedWindowKey = ""
            camInitialized = false
            lastWallElapsedMs = -1L
            lastPosMs = Long.MIN_VALUE
        }

        // Seek & frame delta tracking (paused/stall safe).
        val wallDeltaMs =
            if (lastWallElapsedMs < 0L) -1L
            else (nowElapsedMs - lastWallElapsedMs)
        val isSeekJump =
            wallDeltaMs in 0L..300L &&
                lastPosMs != Long.MIN_VALUE &&
                abs((positionMs - lastPosMs) - wallDeltaMs) > 650L
        lastWallElapsedMs = nowElapsedMs
        lastPosMs = positionMs

        val rawActiveIdx = if (lines.isEmpty()) -1 else findBookActiveLineIndex(lines, positionMs)
        val anchorIdx = if (lines.isEmpty() || rawActiveIdx < 0) -1 else retainedBookLineIndex(lines, rawActiveIdx)
        val isHeld = anchorIdx >= 0 && anchorIdx != rawActiveIdx

        val anchorChanged = anchorIdx != cachedAnchorIdx
        if (anchorChanged || cachedWindowKey.isEmpty()) {
            cachedAnchorIdx = anchorIdx
            rebuildBookSpreadIfNeeded(lines, anchorIdx)
            val desired = computeDesiredCameraTarget(anchorIdx)
            if (!camInitialized || isSeekJump) {
                camInitialized = true
                camCurrentX = desired.x
                camCurrentY = desired.y
                camStartX = desired.x
                camStartY = desired.y
                camTargetX = desired.x
                camTargetY = desired.y
                camScale = 1.06f
                isPanning = false
                penFollowX = 0f
                penFollowY = 0f
            } else if (anchorChanged) {
                camStartX = camCurrentX
                camStartY = camCurrentY
                camTargetX = desired.x
                camTargetY = desired.y
                val dist = hypot(camTargetX - camStartX, camTargetY - camStartY)
                panDurationMs = (380f + (dist / stageW.toFloat().coerceAtLeast(1f)) * 180f).coerceIn(380f, 560f)
                panStartElapsedMs = nowElapsedMs
                isPanning = dist > 1f
                if (!isPanning) camScale = 1.06f
            }
        }

        // Step camera pan & zoom breath (1.06f -> 0.91f -> 1.06f).
        if (isPanning) {
            val rawT = ((nowElapsedMs - panStartElapsedMs).toFloat() / panDurationMs).coerceIn(0f, 1f)
            val eased = cubicFastOutSlowIn(rawT)
            camCurrentX = camStartX + (camTargetX - camStartX) * eased
            camCurrentY = camStartY + (camTargetY - camStartY) * eased
            camScale = 1.06f - 0.15f * sin(rawT * PI.toFloat())
            if (rawT >= 1f) {
                camCurrentX = camTargetX
                camCurrentY = camTargetY
                camScale = 1.06f
                isPanning = false
            }
        } else {
            camScale = 1.06f
        }

        // Compute Stabilo sweep fraction + damped pen-tip follow.
        val activeLine = if (anchorIdx in lines.indices) lines[anchorIdx] else null
        val sweepFrac =
            if (activeLine != null) lineSweepFraction(lines, anchorIdx, positionMs)
            else 0f
        computeConsumedSegments(activeRuns, sweepFrac, sweepSegments)

        if (wallDeltaMs in 1L..300L) {
            val targetFollowX: Float
            val targetFollowY: Float
            if (!snapshot.isPlaying || isHeld || isPanning || activeRuns.isEmpty() || !hasActiveRunsCenter || activeLine == null) {
                targetFollowX = 0f
                targetFollowY = 0f
            } else {
                val tipX: Float
                val tipY: Float
                if (sweepSegments.isNotEmpty()) {
                    val lastSeg = sweepSegments[sweepSegments.lastIndex]
                    tipX = lastSeg.tipX
                    tipY = lastSeg.tipY
                } else {
                    val firstRun = activeRuns[0]
                    tipX = if (!firstRun.isRtl) firstRun.minLeft else firstRun.maxRight
                    tipY = (firstRun.top + firstRun.bottom) * 0.5f
                }
                val maxFX = stageW * 0.16f
                val maxFY = (safeBottom - safeTop).coerceAtLeast(stageH * 0.30f) * 0.08f
                targetFollowX = ((tipX - activeRunsCenterX) * 0.35f).coerceIn(-maxFX, maxFX)
                targetFollowY = ((tipY - activeRunsCenterY) * 0.35f).coerceIn(-maxFY, maxFY)
            }
            val dtSec = wallDeltaMs.coerceAtMost(50L).toFloat() / 1000f
            val lambda = if (isPanning || isHeld) 11f else 7.5f
            val followAlpha = 1f - exp(-lambda * dtSec)
            penFollowX =
                if (abs(targetFollowX - penFollowX) < 0.05f) targetFollowX
                else penFollowX + (targetFollowX - penFollowX) * followAlpha
            penFollowY =
                if (abs(targetFollowY - penFollowY) < 0.05f) targetFollowY
                else penFollowY + (targetFollowY - penFollowY) * followAlpha
        }

        // Draw scene with unified layer alpha only when crossfading (< 1f).
        val sceneAlphaInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
        val needLayer = sceneAlphaInt < 254
        val saveId =
            if (needLayer) canvas.saveLayerAlpha(0f, 0f, stageW.toFloat(), stageH.toFloat(), sceneAlphaInt)
            else -1

        try {
            // 1. Warm tactile paper background + subtle grain.
            canvas.drawRect(0f, 0f, stageW.toFloat(), stageH.toFloat(), paperPaint)
            canvas.drawRect(0f, 0f, stageW.toFloat(), stageH.toFloat(), grainPaint)

            // 2. Camera transform centered at the Lock Screen safe-zone optical center.
            val safeCenterX = stageW * 0.50f
            val safeCenterY = (safeTop + safeBottom) * 0.50f
            canvas.save()
            canvas.translate(safeCenterX, safeCenterY)
            canvas.scale(camScale, camScale)
            canvas.translate(-(camCurrentX + penFollowX), -(camCurrentY + penFollowY))

            // Viewport culling bounds in world canvas coordinates.
            val invScale = 1f / camScale.coerceAtLeast(0.5f)
            val visLeft = (camCurrentX + penFollowX) - safeCenterX * invScale - cellWPx * 0.2f
            val visRight = (camCurrentX + penFollowX) + (stageW - safeCenterX) * invScale + cellWPx * 0.2f
            val visTop = (camCurrentY + penFollowY) - safeCenterY * invScale - cellHPx * 0.2f
            val visBot = (camCurrentY + penFollowY) + (stageH - safeCenterY) * invScale + cellHPx * 0.2f

            val bleedX = 2.5f * density
            val bleedY = 1.5f * density
            val cornerR = 6f * density
            val theActiveCell = activeCell

            for (i in cells.indices) {
                val cell = cells[i]
                if (
                    cell.leftPx + cellWPx < visLeft ||
                    cell.leftPx > visRight ||
                    cell.topPx + cellHPx < visTop ||
                    cell.topPx > visBot
                ) {
                    continue
                }
                val contentX = cell.leftPx + cellPadHPx
                val contentY = cell.topPx + cellPadVPx

                canvas.save()
                canvas.clipRect(cell.leftPx, cell.topPx, cell.leftPx + cellWPx, cell.topPx + cellHPx)
                canvas.translate(contentX, contentY)

                if (cell === theActiveCell && activeLine != null && sweepSegments.isNotEmpty()) {
                    // Behind active glyphs: soft outer yellow bleed + crisp Stabilo core.
                    drawHighlightPass(canvas, sweepSegments, bleedX, bleedY, cornerR, isWash = false)
                }

                // Muted charcoal prose for inactive cells, crisp prose+active ink on active cell.
                proseTextPaint.alpha = if (cell === theActiveCell) 235 else 170
                cell.layout.draw(canvas)

                if (cell === theActiveCell && activeLine != null && sweepSegments.isNotEmpty()) {
                    // Over active glyphs: subtle translucent Stabilo wash.
                    drawHighlightPass(canvas, sweepSegments, bleedX, bleedY, cornerR, isWash = true)
                }
                canvas.restore()
            }

            canvas.restore()

            // 3. Subtle page-edge vignette.
            canvas.drawRect(0f, 0f, stageW.toFloat(), stageH.toFloat(), vignettePaint)
        } finally {
            if (saveId >= 0) {
                canvas.restoreToCount(saveId)
            }
        }
    }

    private fun drawHighlightPass(
        canvas: Canvas,
        segments: List<BookWpSegment>,
        bleedX: Float,
        bleedY: Float,
        cornerR: Float,
        isWash: Boolean,
    ) {
        for (i in segments.indices) {
            val s = segments[i]
            val sw = (s.right - s.left).coerceAtLeast(0f)
            val lh = (s.bottom - s.top).coerceAtLeast(0f)
            if (sw <= 0.1f || lh <= 0.1f) continue

            if (!isWash) {
                tmpOuterRect.set(s.left - bleedX, s.top - bleedY, s.right + bleedX, s.bottom + bleedY)
                val outR = minOf(cornerR, tmpOuterRect.height() * 0.5f).coerceAtLeast(0f)
                canvas.drawRoundRect(tmpOuterRect, outR, outR, highlightOuterPaint)

                tmpCoreRect.set(s.left - bleedX * 0.5f, s.top - bleedY * 0.5f, s.right + bleedX * 0.5f, s.bottom + bleedY * 0.5f)
                val coreR = minOf(cornerR, tmpCoreRect.height() * 0.5f).coerceAtLeast(0f)
                canvas.drawRoundRect(tmpCoreRect, coreR, coreR, highlightCorePaint)
            } else {
                tmpCoreRect.set(s.left - bleedX * 0.5f, s.top - bleedY * 0.5f, s.right + bleedX * 0.5f, s.bottom + bleedY * 0.5f)
                val coreR = minOf(cornerR, tmpCoreRect.height() * 0.5f).coerceAtLeast(0f)
                canvas.drawRoundRect(tmpCoreRect, coreR, coreR, highlightWashPaint)
            }
        }
    }

    // =========================================================================
    // Book Spread Generation & Active Highlight Run Extraction
    // =========================================================================

    private fun rebuildBookSpreadIfNeeded(
        lines: List<LyricsEntry>,
        anchorIdx: Int,
    ) {
        if (stageW <= 0 || stageH <= 0) return

        val windowIndices =
            if (anchorIdx >= 0 && lines.isNotEmpty()) {
                (anchorIdx - 2..anchorIdx + 2)
                    .filter { it in lines.indices }
                    .filter { idx -> idx == anchorIdx || lines[idx].text.isNotBlank() }
            } else {
                emptyList()
            }
        val key = "$anchorIdx:${windowIndices.joinToString(",")}:${stageW}x$stageH"
        if (key == cachedWindowKey) return
        cachedWindowKey = key

        cells.clear()
        activeCell = null
        activeRuns.clear()
        hasActiveRunsCenter = false

        val cellInnerW = (cellWPx - cellPadHPx * 2f).roundToInt().coerceAtLeast(100)
        val minTargetChars = maxOf(1800, (linesPerCell + 3) * 55, (linesPerCell + 3) * charsPerLineEst * 2)

        for (row in 0 until 5) {
            for (col in 0 until 5) {
                val leftPx = (cellWPx + gutterXPx) * col.toFloat()
                val topPx = (cellHPx + gutterYPx) * row.toFloat()
                val passage = BOOK_PASSAGES[(col + row * 5) % BOOK_PASSAGES.size]
                val passageText = "${passage.first} ${passage.second}"
                val lyricIdx = windowIndices.firstOrNull { cellForLineIndex(it) == (col to row) }

                if (lyricIdx == null) {
                    val plain =
                        buildString {
                            while (length < minTargetChars) {
                                append(passageText)
                                append(' ')
                            }
                        }
                    val layout =
                        StaticLayout.Builder
                            .obtain(plain, 0, plain.length, proseTextPaint, cellInnerW)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(0f, 1.40f)
                            .setIncludePad(false)
                            .build()
                    cells += BookWpCell(col, row, leftPx, topPx, null, layout, null)
                } else {
                    val raw = lines[lyricIdx].text.trim()
                    val wrapped = wrapLyricIsolate(raw)
                    val tieredPrefix =
                        when {
                            raw.length > 600 -> 40
                            raw.length > 300 -> 80
                            else -> 160
                        }
                    val estLines = raw.length / charsPerLineEst.coerceAtLeast(1) + raw.count { it == '\n' } + 1
                    val prefixLinesAllowed = (linesPerCell - estLines - 1).coerceAtLeast(0)
                    val prefixChars = minOf(tieredPrefix, prefixLinesAllowed * charsPerLineEst)
                    val prefixPlain = if (prefixChars > 0) passageText.take(prefixChars).trimEnd() + " " else ""
                    val suffixPlain =
                        buildString {
                            append(' ')
                            while (prefixPlain.length + wrapped.length + length < minTargetChars) {
                                append(passageText)
                                append(' ')
                            }
                        }

                    val ssb = SpannableStringBuilder()
                    ssb.append(prefixPlain)
                    val spanStart = ssb.length
                    ssb.append(wrapped)
                    val spanEnd = ssb.length
                    ssb.append(suffixPlain)

                    if (lyricIdx == anchorIdx) {
                        ssb.setSpan(TypefaceSpan("sans-serif"), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        ssb.setSpan(StyleSpan(Typeface.BOLD), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        ssb.setSpan(RelativeSizeSpan(1.10f), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        ssb.setSpan(ForegroundColorSpan(ACTIVE_INK_COLOR), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    } else {
                        ssb.setSpan(StyleSpan(Typeface.BOLD), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        ssb.setSpan(ForegroundColorSpan(PROSE_INK_COLOR), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }

                    val layout =
                        StaticLayout.Builder
                            .obtain(ssb, 0, ssb.length, proseTextPaint, cellInnerW)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(0f, 1.40f)
                            .setIncludePad(false)
                            .build()

                    val cell = BookWpCell(col, row, leftPx, topPx, lyricIdx, layout, spanStart until spanEnd)
                    cells += cell
                    if (lyricIdx == anchorIdx) {
                        activeCell = cell
                        buildActiveHighlightRuns(layout, ssb, spanStart, spanEnd)
                    }
                }
            }
        }
    }

    private fun buildActiveHighlightRuns(
        layout: StaticLayout,
        text: CharSequence,
        start: Int,
        end: Int,
    ) {
        activeRuns.clear()
        hasActiveRunsCenter = false
        val lineCount = layout.lineCount
        if (lineCount <= 0 || end <= start) return

        val visibleEnd = layout.getLineEnd(lineCount - 1).coerceIn(start, end)
        if (visibleEnd <= start) return
        val maxOff = (text.length - 1).coerceAtLeast(0)

        var lastKept = -1
        var isolatesSkipped = 0
        for (off in start until visibleEnd) {
            val ch = text[off]
            if (ch == '\u2068' || ch == '\u2067' || ch == '\u2069' || Character.isLowSurrogate(ch)) {
                isolatesSkipped++
                continue
            }
            val line = layout.getLineForOffset(off)
            if (line < 0 || line >= lineCount) break
            val top = layout.getLineTop(line).toFloat()
            if (top >= cellInnerHPx) break
            val bottom = layout.getLineBottom(line).toFloat()
            val isRtl = layout.isRtlCharAt(off)
            val lineEndOff = layout.getLineEnd(line)
            val x0 = layout.getPrimaryHorizontal(off)
            val nextOff = off + 1
            val x1 =
                if (nextOff < lineEndOff && nextOff <= maxOff) {
                    if (layout.isRtlCharAt(nextOff) == isRtl) layout.getPrimaryHorizontal(nextOff)
                    else layout.getSecondaryHorizontal(nextOff)
                } else {
                    if (isRtl) layout.getLineLeft(line) else layout.getLineRight(line)
                }
            val boxL = minOf(x0, x1)
            val boxR = maxOf(x0, x1)

            val last = activeRuns.lastOrNull()
            val contiguous =
                lastKept >= 0 &&
                    (off == lastKept + 1 || (isolatesSkipped > 0 && off == lastKept + 1 + isolatesSkipped))
            if (last != null && contiguous && last.line == line && last.isRtl == isRtl) {
                activeRuns[activeRuns.lastIndex] =
                    last.copy(
                        minLeft = minOf(last.minLeft, boxL),
                        maxRight = maxOf(last.maxRight, boxR),
                    )
            } else {
                activeRuns += BookWpHighlightRun(line, boxL, boxR, top, bottom, isRtl)
            }
            lastKept = off
            isolatesSkipped = 0
        }

        if (activeRuns.isNotEmpty()) {
            var minL = Float.POSITIVE_INFINITY
            var maxR = Float.NEGATIVE_INFINITY
            var minT = Float.POSITIVE_INFINITY
            var maxB = Float.NEGATIVE_INFINITY
            for (r in activeRuns) {
                if (r.minLeft < minL) minL = r.minLeft
                if (r.maxRight > maxR) maxR = r.maxRight
                if (r.top < minT) minT = r.top
                if (r.bottom > maxB) maxB = r.bottom
            }
            activeRunsCenterX = (minL + maxR) * 0.5f
            activeRunsCenterY = (minT + maxB) * 0.5f
            hasActiveRunsCenter = true
        }
    }

    private fun computeDesiredCameraTarget(anchorIdx: Int): PointFResult {
        val cell = activeCell
        if (cell != null && hasActiveRunsCenter) {
            return PointFResult(
                x = cell.leftPx + cellPadHPx + activeRunsCenterX,
                y = cell.topPx + cellPadVPx + activeRunsCenterY,
            )
        }
        val gridCoord = if (anchorIdx >= 0) cellForLineIndex(anchorIdx) else (2 to 2)
        return PointFResult(
            x = gridCoord.first * (cellWPx + gutterXPx) + cellWPx * 0.5f,
            y = gridCoord.second * (cellHPx + gutterYPx) + cellHPx * 0.5f,
        )
    }

    private fun lineSweepFraction(
        lines: List<LyricsEntry>,
        lineIndex: Int,
        posMs: Long,
    ): Float {
        val line = lines[lineIndex]
        val words = line.words
        if (!words.isNullOrEmpty()) {
            var totalChars = 0
            for (w in words) totalChars += w.text.length
            if (totalChars > 0) {
                var charOffset = 0f
                for (w in words) {
                    val len = w.text.length.toFloat()
                    val wStartMs = (w.startTime * 1000.0).toLong()
                    val rawEndMs = (w.endTime * 1000.0).toLong()
                    if (posMs < wStartMs) {
                        return (charOffset / totalChars).coerceIn(0f, 1f)
                    }
                    val wDurMs =
                        if (rawEndMs > wStartMs) rawEndMs - wStartMs
                        else (w.text.length * 70L).coerceIn(220L, 900L)
                    if (posMs < wStartMs + wDurMs) {
                        val frac = ((posMs - wStartMs).toFloat() / wDurMs.toFloat()).coerceIn(0f, 1f)
                        return ((charOffset + frac * len) / totalChars).coerceIn(0f, 1f)
                    }
                    charOffset += len
                }
                return 1f
            }
        }

        val endMs =
            if (line.durationMs > 0L) line.time + line.durationMs
            else {
                val nextStart = lines.getOrNull(lineIndex + 1)?.time
                if (nextStart != null && nextStart > line.time) {
                    val gap = nextStart - line.time
                    if (gap > 3000L) minOf(nextStart - 1L, line.time + 4000L) else (nextStart - 1L)
                } else {
                    line.time + (line.text.trim().length * 65L).coerceIn(2200L, 4500L)
                }
            }
        val dur = (endMs - line.time).coerceAtLeast(300L).toFloat()
        val frac = ((posMs - line.time).toFloat() / dur).coerceIn(0f, 1f)
        return frac * frac * (3f - 2f * frac)
    }

    private fun computeConsumedSegments(
        runs: List<BookWpHighlightRun>,
        fraction: Float,
        out: MutableList<BookWpSegment>,
    ) {
        out.clear()
        if (runs.isEmpty()) return
        var total = 0f
        for (r in runs) total += (r.maxRight - r.minLeft).coerceAtLeast(0f)
        if (total <= 0f) return
        var remaining = total * fraction.coerceIn(0f, 1f)
        if (remaining <= 0.001f) return

        for (r in runs) {
            val rw = (r.maxRight - r.minLeft).coerceAtLeast(0f)
            if (rw <= 0f) continue
            val take = minOf(remaining, rw)
            if (take <= 0.001f) continue
            val x = if (!r.isRtl) r.minLeft else r.maxRight - take
            val tipX = if (!r.isRtl) r.minLeft + take else r.maxRight - take
            out += BookWpSegment(x, r.top, x + take, r.bottom, tipX, (r.top + r.bottom) * 0.5f)
            remaining -= take
            if (remaining <= 0.001f) break
        }
    }

    private companion object {
        const val PAPER_COLOR = 0xFFF7F3EA.toInt()
        const val PROSE_INK_COLOR = 0xFF4E5563.toInt()
        const val ACTIVE_INK_COLOR = 0xFF0E1117.toInt()
        const val HIGHLIGHT_OUTER_COLOR = 0x66FFE854.toInt()
        const val HIGHLIGHT_CORE_COLOR = 0xFFFFE854.toInt()
        const val HIGHLIGHT_WASH_COLOR = 0x2CFFE854.toInt()

        val INNER_CYCLE: List<Pair<Int, Int>> =
            listOf(
                2 to 2,
                3 to 2,
                3 to 1,
                2 to 1,
                1 to 1,
                3 to 3,
                2 to 3,
                1 to 2,
                1 to 3,
            )

        val BOOK_PASSAGES: List<Pair<String, String>> =
            listOf(
                "That morning had begun with a thin grey light at the windows, and by the time the kettle had boiled she was already thinking again of" to
                    ", the memory settling beside her as she poured the tea and watched the steam rise, curling slowly into the cold and quiet kitchen air.",
                "He walked a long way through the village before the rain stopped, and all the while his mind kept returning, almost against his will, to" to
                    ", turning the words over and over as the wet road shone under his feet and the rooftops dripped steadily on either side of the lane.",
                "In the letter she had written the night before, and never sent, there was one passage she kept rereading in her head, beginning" to
                    "and ending there, where the sentence broke off and left the rest of the page blank beneath the fading lamplight in the small front room.",
                "The old house remembered everything, or so it seemed when the floorboards creaked in the empty hall and the stairs whispered upward toward" to
                    ", the landing filling with evening shadow while somewhere below a door moved gently in a draught that smelled of rain and dust.",
                "She had promised herself she would not speak of it again, yet when the train pulled slowly out of the station she found herself murmuring" to
                    "under her breath, the carriage rocking softly as the fields slid past the window and the last light thinned behind the hills.",
                "It was the kind of afternoon that stretches out beyond all measure, when every clock seems reluctant and every road leads only toward" to
                    ", and he walked on through the heat with his hands in his pockets, listening to the distant church bell mark an hour that refused to arrive.",
                "Long after the others had gone to bed, she sat at the table with the accounts spread out before her, reading the same lines again, the ones that began" to
                    "and trailed away into silence while the candle guttered and the night pressed patiently against the cold glass of the window.",
                "The market was loud with bells and shouting and the smell of oranges, but above it all, clear as if spoken close beside him, he heard" to
                    "rising through the crowd as he stopped between the stalls, the cup in his hand forgotten while pigeons turned in the brightening sky overhead.",
                "Nobody in the house slept well that winter, and in the small hours, when the pipes knocked and the wind worried at the shutters, she would repeat" to
                    "to herself like a charm against the dark, until the grey dawn seeped under the curtains and the room grew ordinary and bearable once more.",
                "Years later he would still remember the exact quality of that light, the way the dust hung in it, and how, standing in the doorway, he whispered" to
                    "into the empty room, the words lingering there long after he had turned away and gone down the silent stairs toward the garden gate.",
            )

        fun cellForLineIndex(index: Int): Pair<Int, Int> =
            INNER_CYCLE[Math.floorMod(index, INNER_CYCLE.size)]
    }
}

private data class PointFResult(val x: Float, val y: Float)

private data class BookWpCell(
    val col: Int,
    val row: Int,
    val leftPx: Float,
    val topPx: Float,
    val lyricIndex: Int?,
    val layout: StaticLayout,
    val lyricRange: IntRange?,
)

private data class BookWpHighlightRun(
    val line: Int,
    val minLeft: Float,
    val maxRight: Float,
    val top: Float,
    val bottom: Float,
    val isRtl: Boolean,
)

private data class BookWpSegment(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val tipX: Float,
    val tipY: Float,
)

private fun findBookActiveLineIndex(lines: List<LyricsEntry>, posMs: Long): Int {
    if (lines.isEmpty()) return -1
    if (posMs < lines.first().time) return 0
    var active = 0
    for (i in lines.indices) {
        if (lines[i].time <= posMs) active = i else break
    }
    return active.coerceIn(0, lines.lastIndex)
}

private fun retainedBookLineIndex(lines: List<LyricsEntry>, rawIndex: Int): Int {
    if (lines.isEmpty()) return -1
    val clamped = rawIndex.coerceIn(0, lines.lastIndex)
    if (lines[clamped].text.isNotBlank()) return clamped
    for (i in clamped - 1 downTo 0) {
        if (lines[i].text.isNotBlank()) return i
    }
    return 0
}

private fun isBookPrimaryStrongRtl(text: String): Boolean {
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

private fun wrapLyricIsolate(text: String): String =
    if (isBookPrimaryStrongRtl(text)) "\u2067$text\u2069" else "\u2068$text\u2069"

private fun cubicFastOutSlowIn(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}
