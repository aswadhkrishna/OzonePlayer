@file:OptIn(androidx.media3.common.util.UnstableApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package moe.rukamori.archivetune.kemo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.PlayerDockGeometry
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.KemoCharacterStyle
import moe.rukamori.archivetune.constants.KemoCharacterStyleKey
import moe.rukamori.archivetune.constants.KemoCustomPhotoVersionKey
import moe.rukamori.archivetune.constants.KemoDisplayMode
import moe.rukamori.archivetune.constants.KemoDisplayModeKey
import moe.rukamori.archivetune.constants.KemoPhotoShape
import moe.rukamori.archivetune.constants.KemoPhotoShapeKey
import moe.rukamori.archivetune.constants.KemoSize
import moe.rukamori.archivetune.constants.KemoSingLyricsKey
import moe.rukamori.archivetune.constants.KemoSizeKey
import moe.rukamori.archivetune.constants.MiniPlayerBottomSpacing
import moe.rukamori.archivetune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import moe.rukamori.archivetune.lyrics.LrcParser
import moe.rukamori.archivetune.lyrics.LyricsEntry
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.playback.dualplay.DualPlayState
import moe.rukamori.archivetune.ui.utils.LocalPlayerIsExpanded
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference
import kotlin.math.roundToInt
import kotlin.random.Random

private class KemoParticle(
    val cellIndex: Int,
    val spawnTimeEpochMs: Long,
    val startXPx: Float,
    var startYPx: Float = -1f,
    val durationMs: Long,
    val floatDistancePx: Float,
)

// Pixel speech bubble PNG (960x301, transparent RGBA, margins cropped).
// Tail tip: bottom row opaque pixels span x=523..544, centre 533.5/960 at y=100%.
// Inner dark fill (between the notes, inside the white outline, excl. tail):
// x=16%..83% (cyan note ends at 13.3%, purple starts at 85.6%), y=83..212px of 301
// (27.6%..70.8%). The three white dashes extend above the bubble body (to y=0),
// so the whole image top must stay clamped inside the screen bounds.
private const val KEMO_BUBBLE_TAIL_X_FRACTION = 0.556f
private const val KEMO_BUBBLE_TAIL_Y_FRACTION = 1f
private const val KEMO_BUBBLE_TEXT_LEFT_FRACTION = 0.16f
private const val KEMO_BUBBLE_TEXT_RIGHT_FRACTION = 0.83f
private const val KEMO_BUBBLE_TEXT_TOP_FRACTION = 0.276f
private const val KEMO_BUBBLE_TEXT_BOTTOM_FRACTION = 0.708f
private const val KEMO_BUBBLE_ASPECT = 960f / 301f

@Composable
fun KemoOverlay(
    bottomInset: Dp,
    floatingToolbarBottomPadding: Dp,
    navVisibleHeight: Dp,
    shouldShowNav: Boolean,
    isMiniPlayerVisible: Boolean,
    useRail: Boolean,
    scrollVisibilityFactor: Float,
    playerExpansionFraction: () -> Float = { 0f },
    modifier: Modifier = Modifier,
) {
    val (kemoMode, _) =
        rememberEnumPreference(
            KemoDisplayModeKey,
            defaultValue = KemoDisplayMode.WHILE_MUSIC_PLAYS,
        )

    // Mode OFF: absolutely nothing is composed or rendered.
    if (kemoMode == KemoDisplayMode.OFF) return

    val (kemoSize, _) =
        rememberEnumPreference(
            KemoSizeKey,
            defaultValue = KemoSize.NORMAL,
        )
    val (kemoCharacterStyle, _) =
        rememberEnumPreference(
            KemoCharacterStyleKey,
            defaultValue = KemoCharacterStyle.DEFAULT,
        )
    val (kemoPhotoShape, _) =
        rememberEnumPreference(
            KemoPhotoShapeKey,
            defaultValue = KemoPhotoShape.CIRCLE,
        )
    val (customPhotoVersion, _) =
        rememberPreference(
            KemoCustomPhotoVersionKey,
            defaultValue = 0L,
        )
    val (kemoSingsLyrics, _) =
        rememberPreference(
            KemoSingLyricsKey,
            defaultValue = true,
        )

    val assets = rememberKemoAssets() ?: return
    val customPhotoBitmap =
        if (kemoCharacterStyle == KemoCharacterStyle.CUSTOM_PHOTO) {
            rememberCustomKemoPhoto(customPhotoVersion)
        } else {
            null
        }
    val useCustomPhoto = kemoCharacterStyle == KemoCharacterStyle.CUSTOM_PHOTO && customPhotoBitmap != null
    val context = LocalContext.current
    // Decoded once for the lifetime of the overlay; never per frame.
    val speechBubbleBitmap =
        remember {
            BitmapFactory.decodeResource(
                context.resources,
                R.drawable.kemo_speech_bubble,
                BitmapFactory.Options().apply { inScaled = false },
            )?.asImageBitmap()
        }
    val density = LocalDensity.current.density
    val lifecycleOwner = LocalLifecycleOwner.current

    // ── 1. Hide Rules (Full player expanded, keyboard open) ──────────────────────────
    val isPlayerExpanded = LocalPlayerIsExpanded.current || playerExpansionFraction() > 0.05f
    val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val isSuppressed = isPlayerExpanded || isKeyboardOpen

    // ── 2. Playback State (Player A or Dual Play Player B) ─────────────────────────
    val playerConnection = LocalPlayerConnection.current
    val isPlayerAPlaying by (playerConnection?.isPlaying ?: flowOf(false)).collectAsStateWithLifecycle(false)
    val isDirectPlayerPlaying = playerConnection?.player?.isPlaying == true
    val isDirectPlayWhenReady = (playerConnection?.player?.playWhenReady == true &&
        playerConnection?.player?.playbackState != Player.STATE_ENDED &&
        playerConnection?.player?.playbackState != Player.STATE_IDLE)
    val dualPlayState by (playerConnection?.dualPlayEngine?.state ?: flowOf(DualPlayState())).collectAsStateWithLifecycle(DualPlayState())
    val isMusicPlaying = isPlayerAPlaying || isDirectPlayerPlaying || isDirectPlayWhenReady || (dualPlayState.enabled && dualPlayState.playerBIsPlaying)

    // Mascot singing: current lyric line from the player's lyrics pipeline.
    val singingLine = rememberKemoSingingLine(
        playerConnection = playerConnection,
        enabled = kemoSingsLyrics,
        isPlaying = isMusicPlaying,
    )
    val isSinging = kemoSingsLyrics && isMusicPlaying && singingLine != null
    // No "♪" prefix: the music notes are baked into the bubble PNG. Fitting
    // (ellipsis / marquee) is handled by the Text layout inside the bubble.
    val singingBubbleText = singingLine?.replace(Regex("\\s+"), " ")?.trim() ?: ""

    val currentIsMusicPlaying by rememberUpdatedState(isMusicPlaying)
    val currentKemoMode by rememberUpdatedState(kemoMode)

    // ── 3. System Animation Scale & Battery Saver Observers ────────────────────────
    val animationsDisabled = LocalAnimationsDisabled.current
    val powerManager = remember { context.getSystemService(PowerManager::class.java) }
    var isPowerSaveMode by remember { mutableStateOf(powerManager?.isPowerSaveMode == true) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                isPowerSaveMode = powerManager?.isPowerSaveMode == true
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        context.registerReceiver(receiver, filter)
        onDispose {
            context.unregisterReceiver(receiver)
        }
    }

    var animatorScale by remember {
        mutableFloatStateOf(
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ),
        )
    }

    DisposableEffect(context) {
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                animatorScale = Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                )
            }
        }
        context.contentResolver.registerContentObserver(uri, false, observer)
        onDispose {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }

    var isAppResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isAppResumed = event.targetState.isAtLeast(Lifecycle.State.RESUMED)
            if (event == Lifecycle.Event.ON_RESUME) {
                animatorScale = Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                )
                isPowerSaveMode = powerManager?.isPowerSaveMode == true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val canAnimate = isAppResumed && !isPowerSaveMode && animatorScale > 0f && !animationsDisabled

    // Gentle sway/bounce while a lyric line is being sung; flat when paused.
    val singTransition = rememberInfiniteTransition(label = "KemoSingSway")
    val singPhase by singTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "KemoSingPhase",
    )
    val singSwayDeg = if (isSinging && canAnimate) (singPhase - 0.5f) * 5f else 0f
    val singBouncePx = if (isSinging && canAnimate) {
        -singPhase * with(LocalDensity.current) { 3.dp.toPx() }
    } else {
        0f
    }

    // ── 4. Integer Pixel Scaling ───────────────────────────────────────────────────
    val pixelScale = kemoSize.scale
    val (frameWidth, frameHeight) = if (useCustomPhoto && customPhotoBitmap != null) {
        if (kemoPhotoShape == KemoPhotoShape.ORIGINAL) {
            val maxBase = 76f
            val w = customPhotoBitmap.width.toFloat().coerceAtLeast(1f)
            val h = customPhotoBitmap.height.toFloat().coerceAtLeast(1f)
            val ratio = maxBase / maxOf(w, h)
            (w * ratio).roundToInt().coerceAtLeast(24) to (h * ratio).roundToInt().coerceAtLeast(24)
        } else {
            68 to 68
        }
    } else {
        assets.spec.frameWidth to assets.spec.frameHeight
    }
    val spriteWidthPx = frameWidth * pixelScale
    val spriteHeightPx = frameHeight * pixelScale
    val spriteWidthDp = with(LocalDensity.current) { spriteWidthPx.toDp() }
    val spriteHeightDp = with(LocalDensity.current) { spriteHeightPx.toDp() }

    // ── 5. Lane Vertical Positioning & Smooth Transition ───────────────────────────
    val navDistance = if (shouldShowNav && !useRail) {
        floatingToolbarBottomPadding + navVisibleHeight
    } else {
        bottomInset
    }
    val navContribution = navDistance * scrollVisibilityFactor.coerceIn(0f, 1f)
    val miniPlayerContribution = if (isMiniPlayerVisible) {
        PlayerDockGeometry.miniPlayerHeight + MiniPlayerBottomSpacing
    } else {
        0.dp
    }
    val targetDockHeightDp = maxOf(bottomInset, navContribution) + miniPlayerContribution + KemoConfig.LANE_CLEARANCE_DP

    val animatedDockBottomDp by animateDpAsState(
        targetValue = targetDockHeightDp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "KemoDockSpring",
    )

    // ── 6. State Machine & Timers ──────────────────────────────────────────────────
    var isDragging by remember { mutableStateOf(false) }
    var activeOneShot by remember { mutableStateOf<KemoState?>(null) }
    var customYPosPx by remember { mutableStateOf<Float?>(null) }
    var lastTapTimeEpochMs by remember { mutableLongStateOf(0L) }
    var noPlaybackStartEpochMs by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }

    var currentState by remember {
        mutableStateOf(
            nextKemoState(
                mode = kemoMode,
                isDragging = false,
                activeOneShot = null,
                isMusicPlaying = isMusicPlaying,
                isSleepTimeoutReached = false,
            ) ?: KemoState.IDLE,
        )
    }

    // Movement & Hop state
    var xPosPx by remember { mutableFloatStateOf(64f * density) }
    var facingLeft by remember { mutableStateOf(false) }
    var isMovingHop by remember { mutableStateOf(false) }
    var isTapReaction by remember { mutableStateOf(false) }
    var hopsRemainingInWalk by remember { mutableIntStateOf(0) }

    // Timers
    var idleTimeMs by remember { mutableLongStateOf(0L) }
    var nextBlinkTimeMs by remember { mutableLongStateOf(Random.nextLong(KemoConfig.BLINK_MIN_INTERVAL_MS, KemoConfig.BLINK_MAX_INTERVAL_MS)) }
    var nextMoveTimeMs by remember { mutableLongStateOf(Random.nextLong(KemoConfig.IDLE_MIN_INTERVAL_MS, KemoConfig.IDLE_MAX_INTERVAL_MS)) }
    var animElapsedTimeMs by remember { mutableLongStateOf(0L) }

    // Particles
    val activeParticles = remember { mutableStateListOf<KemoParticle>() }
    var danceParticleTimerMs by remember { mutableLongStateOf(0L) }
    var danceNoteToggle by remember { mutableStateOf(false) }
    var sleepParticleTimerMs by remember { mutableLongStateOf(0L) }

    // Frame attributes for draw phase
    var currentFrameIndex by remember { mutableIntStateOf(0) }
    var currentDySpritePx by remember { mutableIntStateOf(0) }
    var currentStepFlip by remember { mutableStateOf(false) }
    var currentTotalAnimDurationMs by remember { mutableLongStateOf(960L) }
    var dragTiltDeltaX by remember { mutableFloatStateOf(0f) }

    // Speech bubble is shown ONLY while music is playing (in every display
    // mode), never while Kemo sleeps, is dragged, or the player is expanded.
    // Pop-in 180ms / fade-out 150ms with pivot at the tail tip (applied in the
    // bubble graphicsLayer below); instant when animations are not allowed.
    val showSingingBubble =
        kemoSingsLyrics && isMusicPlaying && !isSuppressed && !isDragging && currentState != KemoState.SLEEP
    val bubbleVisibility by animateFloatAsState(
        targetValue = if (showSingingBubble) 1f else 0f,
        animationSpec = tween(
            durationMillis = when {
                !canAnimate -> 0
                showSingingBubble -> 180
                else -> 150
            },
            easing = FastOutSlowInEasing,
        ),
        label = "KemoSingBubbleVisibility",
    )

    // Track playback changes
    LaunchedEffect(isMusicPlaying) {
        if (isMusicPlaying) {
            isMovingHop = false
            hopsRemainingInWalk = 0
            isTapReaction = false
            activeOneShot = null
        } else {
            noPlaybackStartEpochMs = SystemClock.uptimeMillis()
        }
    }

    // Target Alpha for Sleep / Fade
    val targetAlpha = remember(kemoMode, isMusicPlaying, isSuppressed, noPlaybackStartEpochMs, currentState) {
        if (isSuppressed) {
            0f
        } else if (kemoMode == KemoDisplayMode.WHILE_MUSIC_PLAYS) {
            if (isMusicPlaying || currentState == KemoState.DANCE || currentState == KemoState.HELD || currentState == KemoState.HOP || currentState == KemoState.HAPPY) {
                1f
            } else {
                val elapsedSinceStop = SystemClock.uptimeMillis() - noPlaybackStartEpochMs
                if (elapsedSinceStop >= KemoConfig.FADE_OUT_DURATION_WHILE_PLAYING_MS) 0f else 1f
            }
        } else {
            1f // ALWAYS mode: stays visible
        }
    }

    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(
            durationMillis = KemoConfig.FADE_TRANSITION_MS,
            easing = FastOutSlowInEasing,
        ),
        label = "KemoAlpha",
    )

    // Helper to spawn particles
    val spawnParticle: (Int) -> Unit = { cellIndex ->
        if (assets.particlesBitmap != null) {
            val mascotCenterX = xPosPx + (spriteWidthPx / 2f)
            val pCellSize = assets.spec.particles.cell
            val particleWidthPx = pCellSize * pixelScale
            val jitterSpritePx = if (cellIndex == 0) 0 else Random.nextInt(-4, 5)
            val startX = mascotCenterX - (particleWidthPx / 2f) + (jitterSpritePx * pixelScale)

            activeParticles.add(
                KemoParticle(
                    cellIndex = cellIndex,
                    spawnTimeEpochMs = SystemClock.uptimeMillis(),
                    startXPx = startX,
                    startYPx = -1f,
                    durationMs = KemoConfig.PARTICLE_DURATION_MS,
                    floatDistancePx = (KemoConfig.PARTICLE_FLOAT_SPRITE_PX * pixelScale).toFloat(),
                ),
            )
        }
    }

    // ── 7. Single Ticker Loop (Only while resumed & active) ─────────────────────────
    LaunchedEffect(canAnimate, isSuppressed, kemoMode, isMusicPlaying) {
        if (!canAnimate || isSuppressed) return@LaunchedEffect

        var lastFrameTime = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            val dt = (now - lastFrameTime).coerceIn(1L, 100L)
            lastFrameTime = now

            val nowUptime = SystemClock.uptimeMillis()

            // 1. Clean up expired particles
            if (activeParticles.isNotEmpty()) {
                activeParticles.removeAll { nowUptime - it.spawnTimeEpochMs >= it.durationMs }
            }

            // 2. State Machine Transitions via ONE pure function
            val timeWithoutMusic = nowUptime - noPlaybackStartEpochMs
            val sleepTimeout = if (currentKemoMode == KemoDisplayMode.WHILE_MUSIC_PLAYS) {
                KemoConfig.FADE_OUT_DURATION_WHILE_PLAYING_MS
            } else {
                KemoConfig.SLEEP_TIMEOUT_ALWAYS_MS
            }
            val isSleepTimeoutReached = !currentIsMusicPlaying && timeWithoutMusic >= sleepTimeout

            val targetState = nextKemoState(
                KemoStateInputs(
                    mode = currentKemoMode,
                    isDragging = isDragging,
                    activeOneShot = activeOneShot,
                    isMusicPlaying = currentIsMusicPlaying,
                    isSleepTimeoutReached = isSleepTimeoutReached,
                ),
            ) ?: KemoState.IDLE

            if (targetState != currentState) {
                currentState = targetState
                animElapsedTimeMs = 0L
            }

            // Particles generation
            if (currentState == KemoState.DANCE) {
                danceParticleTimerMs += dt
                if (danceParticleTimerMs >= KemoConfig.DANCE_NOTE_INTERVAL_MS) {
                    danceParticleTimerMs = 0L
                    danceNoteToggle = !danceNoteToggle
                    spawnParticle(if (danceNoteToggle) 1 else 2) // alternate note and note2
                }
            } else if (currentState == KemoState.SLEEP) {
                sleepParticleTimerMs += dt
                if (sleepParticleTimerMs >= KemoConfig.SLEEP_ZZZ_INTERVAL_MS) {
                    sleepParticleTimerMs = 0L
                    spawnParticle(3) // zzz
                }
            }

            // Handle IDLE state timers (Blink & Move-Hops) - only when music is NOT playing
            if (!currentIsMusicPlaying && currentState == KemoState.IDLE) {
                idleTimeMs += dt
                if (idleTimeMs >= nextBlinkTimeMs && hopsRemainingInWalk == 0) {
                    activeOneShot = KemoState.BLINK
                    animElapsedTimeMs = 0L
                    nextBlinkTimeMs = idleTimeMs + Random.nextLong(KemoConfig.BLINK_MIN_INTERVAL_MS, KemoConfig.BLINK_MAX_INTERVAL_MS)
                } else if (idleTimeMs >= nextMoveTimeMs && hopsRemainingInWalk == 0 && customYPosPx == null) {
                    // Start hop-walk sequence ONLY when in dock lane (never walk away when manually placed!)
                    hopsRemainingInWalk = Random.nextInt(2, 5) // 2 to 4 hops
                    facingLeft = Random.nextBoolean()
                    isMovingHop = true
                    activeOneShot = KemoState.HOP
                    animElapsedTimeMs = 0L
                    nextMoveTimeMs = idleTimeMs + Random.nextLong(KemoConfig.IDLE_MIN_INTERVAL_MS, KemoConfig.IDLE_MAX_INTERVAL_MS)
                }
            }

            // 3. Step Through Current Animation Spec
            val animKey = when (currentState) {
                KemoState.IDLE -> "idle"
                KemoState.BLINK -> "blink"
                KemoState.HOP -> "hop"
                KemoState.DANCE -> "dance"
                KemoState.SLEEP -> "sleep"
                KemoState.HAPPY, KemoState.HELD -> "happy"
            }
            val animSpec = assets.spec.animations[animKey] ?: assets.spec.animations["idle"]
            if (animSpec != null && animSpec.steps.isNotEmpty()) {
                val totalAnimDurationMs = animSpec.steps.sumOf { it.ms }
                currentTotalAnimDurationMs = totalAnimDurationMs
                animElapsedTimeMs += dt

                if (!animSpec.loop && animElapsedTimeMs >= totalAnimDurationMs) {
                    // Non-looping animation completed
                    when (activeOneShot) {
                        KemoState.BLINK -> {
                            activeOneShot = null
                            animElapsedTimeMs = 0L
                        }
                        KemoState.HOP -> {
                            if (isMovingHop) {
                                hopsRemainingInWalk--
                                if (hopsRemainingInWalk > 0) {
                                    // Continue next hop in walk series
                                    animElapsedTimeMs = 0L
                                } else {
                                    isMovingHop = false
                                    activeOneShot = null
                                    animElapsedTimeMs = 0L
                                }
                            } else if (isTapReaction) {
                                isTapReaction = false
                                activeOneShot = KemoState.HAPPY
                                animElapsedTimeMs = 0L
                            } else {
                                activeOneShot = null
                                animElapsedTimeMs = 0L
                            }
                        }
                        KemoState.HAPPY -> {
                            activeOneShot = null
                            animElapsedTimeMs = 0L
                        }
                        else -> {
                            activeOneShot = null
                            animElapsedTimeMs = 0L
                        }
                    }
                }

                // Determine active step
                val effectiveTimeMs = if (animSpec.loop && totalAnimDurationMs > 0) {
                    animElapsedTimeMs % totalAnimDurationMs
                } else {
                    animElapsedTimeMs.coerceAtMost(totalAnimDurationMs - 1)
                }

                var accumulated = 0L
                var activeStep = animSpec.steps.first()
                for (step in animSpec.steps) {
                    accumulated += step.ms
                    if (effectiveTimeMs < accumulated) {
                        activeStep = step
                        break
                    }
                }

                currentFrameIndex = activeStep.f
                currentDySpritePx = activeStep.dy
                currentStepFlip = activeStep.flip

                if (!isDragging) {
                    dragTiltDeltaX *= 0.85f
                }

                // 4. Horizontal movement during moving hop (only in dock lane when customYPosPx == null)
                if (currentState == KemoState.HOP && isMovingHop && customYPosPx == null && totalAnimDurationMs > 0 && !isDragging) {
                    val hopDistancePx = (KemoConfig.HOP_WALK_DISTANCE_SPRITE_PX * pixelScale).toFloat()
                    val dx = (hopDistancePx / totalAnimDurationMs) * dt
                    if (facingLeft) {
                        xPosPx -= dx
                    } else {
                        xPosPx += dx
                    }
                }
            }
        }
    }



    // Static frame when animation disabled (battery saver, animator duration scale 0)
    // Frame 1 (happy/paws up) while being held by user
    val effectiveFrameIndex = when {
        currentState == KemoState.HELD || isDragging -> 1
        canAnimate -> currentFrameIndex
        else -> 0
    }
    val effectiveDySpritePx = when {
        currentState == KemoState.HELD || isDragging -> -3
        canAnimate -> currentDySpritePx
        else -> 0
    }
    val effectiveStepFlip = if (canAnimate && !isDragging && currentState != KemoState.HELD) currentStepFlip else false
    val photoTransform = if (useCustomPhoto) {
        computeKemoPhotoTransform(
            state = currentState,
            animElapsedTimeMs = animElapsedTimeMs,
            totalAnimDurationMs = currentTotalAnimDurationMs,
            facingLeft = facingLeft,
            isDragging = isDragging,
            dragDeltaX = dragTiltDeltaX,
            canAnimate = canAnimate,
        )
    } else {
        null
    }

    // ── 8. Layout & Draw Phase ─────────────────────────────────────────────────────
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val parentWidthPx = constraints.maxWidth.toFloat()
        val parentHeightPx = constraints.maxHeight.toFloat()
        val minXPx = with(LocalDensity.current) { KemoConfig.HORIZONTAL_PADDING_DP.toPx() }
        val maxXPx = (parentWidthPx - spriteWidthPx - minXPx).coerceAtLeast(minXPx)

        // Boundary reflection: change direction if hitting edges
        if (xPosPx > maxXPx) {
            xPosPx = maxXPx
            facingLeft = true
            hopsRemainingInWalk = 0
        } else if (xPosPx < minXPx) {
            xPosPx = minXPx
            facingLeft = false
            hopsRemainingInWalk = 0
        }

        val densityScope = LocalDensity.current
        val statusBarTopPx = WindowInsets.statusBars.getTop(densityScope).toFloat()
        val navBarBottomPx = WindowInsets.navigationBars.getBottom(densityScope).toFloat()
        val minYPx = statusBarTopPx + with(densityScope) { 8.dp.toPx() }
        val maxYPx = (parentHeightPx - spriteHeightPx - maxOf(bottomInset.value * density, navBarBottomPx) - with(densityScope) { 8.dp.toPx() })
            .coerceAtLeast(minYPx)

        val dockBottomPx = with(densityScope) { animatedDockBottomDp.toPx() }
        val defaultLaneYPx = parentHeightPx - dockBottomPx - spriteHeightPx
        val currentBaseYPx = customYPosPx ?: defaultLaneYPx
        val activeDySpritePx = photoTransform?.dySpritePx ?: effectiveDySpritePx.toFloat()
        val mascotTopY = currentBaseYPx + (activeDySpritePx * pixelScale)

        val triggerTap: () -> Unit = {
            if (animatedAlpha > 0.05f) {
                val now = SystemClock.uptimeMillis()
                if (customYPosPx != null && (now - lastTapTimeEpochMs) < 400L) {
                    // Double tap while at custom position: snap back down to dock lane!
                    customYPosPx = null
                    spawnParticle(4) // spark particle
                    isMovingHop = false
                    hopsRemainingInWalk = 0
                    activeOneShot = KemoState.HOP
                    animElapsedTimeMs = 0L
                } else {
                    // Single tap: heart particle + happy hop
                    spawnParticle(0) // heart
                    isMovingHop = false
                    hopsRemainingInWalk = 0
                    isTapReaction = true
                    activeOneShot = KemoState.HOP
                    animElapsedTimeMs = 0L
                }
                lastTapTimeEpochMs = now
            }
        }

        // When faded out, completely skip composition and touch testing
        if (animatedAlpha <= 0.001f) {
            return@BoxWithConstraints
        }

        // 1. Floating Particles Layer (never consumes touches, drawn in parent coordinate space)
        val pBitmap = assets.particlesBitmap
        if (pBitmap != null && activeParticles.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pCellSize = assets.spec.particles.cell
                val pDstSize = IntSize(pCellSize * pixelScale, pCellSize * pixelScale)
                val pSrcSize = IntSize(pCellSize, pCellSize)
                val nowUptime = SystemClock.uptimeMillis()

                for (i in 0 until activeParticles.size) {
                    val p = activeParticles.getOrNull(i) ?: continue
                    val elapsed = nowUptime - p.spawnTimeEpochMs
                    if (elapsed in 0..p.durationMs) {
                        val progress = elapsed.toFloat() / p.durationMs
                        val pAlpha = (1f - progress) * animatedAlpha
                        if (p.startYPx < 0f) {
                            p.startYPx = mascotTopY - pDstSize.height + (2 * pixelScale)
                        }
                        val curY = p.startYPx - (p.floatDistancePx * progress)
                        val curX = p.startXPx

                        drawImage(
                            image = pBitmap,
                            srcOffset = IntOffset(p.cellIndex * pCellSize, 0),
                            srcSize = pSrcSize,
                            dstOffset = IntOffset(curX.roundToInt(), curY.roundToInt()),
                            dstSize = pDstSize,
                            alpha = pAlpha,
                            filterQuality = FilterQuality.None,
                        )
                    }
                }
            }
        }

        // 2. Mascot Hit-Box Box: exact sprite dimensions, supports both tap & drag-and-drop
        Box(
            modifier = Modifier
                .size(spriteWidthDp, spriteHeightDp)
                .graphicsLayer {
                    translationX = xPosPx
                    translationY = currentBaseYPx + if (photoTransform != null) photoTransform.dySpritePx * pixelScale else 0f
                    if (isSinging && canAnimate && !isDragging) {
                        translationY += singBouncePx
                    }
                    alpha = animatedAlpha * (photoTransform?.alphaMultiplier ?: 1f)
                    val dragScale = if (isDragging) 1.15f else 1f
                    scaleX = dragScale * (photoTransform?.scaleX ?: 1f)
                    scaleY = dragScale * (photoTransform?.scaleY ?: 1f)
                    rotationZ = (photoTransform?.rotationDeg ?: 0f) + if (isSinging && canAnimate && !isDragging) singSwayDeg else 0f
                    transformOrigin = TransformOrigin(0.5f, 0.85f)
                }
                .pointerInput(spriteWidthPx, spriteHeightPx, parentWidthPx, parentHeightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var isDrag = false
                        var dragAccumulated = Offset.Zero
                        val touchSlop = viewConfiguration.touchSlop
                        val pointerId = down.id

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break

                            if (!change.pressed) {
                                if (isDrag) {
                                    change.consume()
                                    isDragging = false
                                    dragTiltDeltaX = 0f
                                    // Drop logic: check if near dock lane
                                    val snapDistancePx = with(densityScope) { 64.dp.toPx() }
                                    val currentY = customYPosPx ?: defaultLaneYPx
                                    if (kotlin.math.abs(currentY - defaultLaneYPx) < snapDistancePx) {
                                        customYPosPx = null // return to dynamic dock tracking
                                    }
                                    isMovingHop = false
                                    hopsRemainingInWalk = 0
                                    activeOneShot = KemoState.HOP
                                    animElapsedTimeMs = 0L
                                } else {
                                    triggerTap()
                                }
                                break
                            }

                            val posChange = change.position - change.previousPosition
                            dragAccumulated += posChange

                            if (!isDrag) {
                                if (dragAccumulated.getDistance() > touchSlop) {
                                    isDrag = true
                                    isDragging = true
                                    activeOneShot = null
                                    change.consume()
                                    if (customYPosPx == null) {
                                        customYPosPx = defaultLaneYPx
                                    }
                                    isMovingHop = false
                                    hopsRemainingInWalk = 0
                                    spawnParticle(5) // sweat drop particle on pickup

                                    xPosPx = (xPosPx + dragAccumulated.x).coerceIn(minXPx, maxXPx)
                                    val newY = ((customYPosPx ?: defaultLaneYPx) + dragAccumulated.y).coerceIn(minYPx, maxYPx)
                                    customYPosPx = newY
                                    dragTiltDeltaX = dragAccumulated.x

                                    if (dragAccumulated.x > 2f) facingLeft = false
                                    else if (dragAccumulated.x < -2f) facingLeft = true
                                }
                            } else {
                                change.consume()
                                xPosPx = (xPosPx + posChange.x).coerceIn(minXPx, maxXPx)
                                val newY = ((customYPosPx ?: defaultLaneYPx) + posChange.y).coerceIn(minYPx, maxYPx)
                                customYPosPx = newY
                                dragTiltDeltaX = (dragTiltDeltaX * 0.5f) + posChange.x

                                if (posChange.x > 2f) facingLeft = false
                                else if (posChange.x < -2f) facingLeft = true
                            }
                        }
                    }
                }
                .semantics { invisibleToUser() },
        ) {
            if (useCustomPhoto && customPhotoBitmap != null) {
                val photoShape = when (kemoPhotoShape) {
                    KemoPhotoShape.CIRCLE -> CircleShape
                    KemoPhotoShape.ROUNDED_SQUARE -> RoundedCornerShape(percent = 24)
                    KemoPhotoShape.ORIGINAL -> RectangleShape
                }
                val contentScale = if (kemoPhotoShape == KemoPhotoShape.ORIGINAL) {
                    ContentScale.Fit
                } else {
                    ContentScale.Crop
                }
                val frameModifier = if (kemoPhotoShape == KemoPhotoShape.ORIGINAL) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxSize()
                        .shadow(elevation = 4.dp, shape = photoShape, clip = false)
                        .clip(photoShape)
                        .border(1.5.dp, Color.White.copy(alpha = 0.85f), photoShape)
                }
                Image(
                    bitmap = customPhotoBitmap,
                    contentDescription = null,
                    contentScale = contentScale,
                    modifier = frameModifier,
                )
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fWidth = assets.spec.frameWidth
                    val fHeight = assets.spec.frameHeight
                    val dyOffsetPx = effectiveDySpritePx * pixelScale
                    val shouldMirror = facingLeft xor effectiveStepFlip

                    if (shouldMirror) {
                        scale(scaleX = -1f, scaleY = 1f, pivot = Offset(size.width / 2f, size.height / 2f)) {
                            drawImage(
                                image = assets.spriteSheet,
                                srcOffset = IntOffset(effectiveFrameIndex * fWidth, 0),
                                srcSize = IntSize(fWidth, fHeight),
                                dstOffset = IntOffset(0, dyOffsetPx),
                                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                                filterQuality = FilterQuality.None,
                            )
                        }
                    } else {
                        drawImage(
                            image = assets.spriteSheet,
                            srcOffset = IntOffset(effectiveFrameIndex * fWidth, 0),
                            srcSize = IntSize(fWidth, fHeight),
                            dstOffset = IntOffset(0, dyOffsetPx),
                            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                            filterQuality = FilterQuality.None,
                        )
                    }
                }
            }
        }

        // 3. Singing speech bubble: the PNG pixel bubble (dark fill, white
        // outline, baked-in cyan/purple notes, emphasis dashes and tail).
        // Shown ONLY while music plays (see showSingingBubble); while playing
        // with no lyric line it shows empty, with a very small bob. The notes,
        // dashes and tail are part of the image and are not drawn in code.
        val bubbleBitmap = speechBubbleBitmap
        if (bubbleBitmap != null && (showSingingBubble || bubbleVisibility > 0.001f)) {
            // 240dp at the normal sprite size, scaled slightly with it.
            val bubbleWidthDp =
                (240.dp * (1f + (pixelScale - 2) * 0.15f))
                    .coerceAtMost(with(densityScope) { (parentWidthPx - 32.dp.toPx()).toDp() })
            val bubbleHeightDp = bubbleWidthDp / KEMO_BUBBLE_ASPECT
            val bubbleWidthPx = with(densityScope) { bubbleWidthDp.toPx() }
            val bubbleHeightPx = with(densityScope) { bubbleHeightDp.toPx() }
            val bubbleMinXPx = with(densityScope) { 8.dp.toPx() }
            val bubbleMaxXPx = (parentWidthPx - bubbleWidthPx - bubbleMinXPx).coerceAtLeast(bubbleMinXPx)
            // Tail tip (55.6% of width, 100% of height) sits ~4dp above the
            // sprite top, horizontally at the sprite centre, as close as the
            // 8dp screen clamp allows.
            val bubbleXPx =
                (xPosPx + spriteWidthPx / 2f - KEMO_BUBBLE_TAIL_X_FRACTION * bubbleWidthPx)
                    .coerceIn(bubbleMinXPx, bubbleMaxXPx)
            val bubbleBobPx = when {
                !canAnimate -> 0f
                isSinging -> singBouncePx
                else -> -singPhase * with(densityScope) { 1.5.dp.toPx() }
            }
            val tailTipYPx = mascotTopY + bubbleBobPx - with(densityScope) { 4.dp.toPx() }
            // Clamping the image top at minYPx also keeps the top-right
            // emphasis dashes (which extend above the bubble body) on screen.
            val bubbleYPx =
                (tailTipYPx - KEMO_BUBBLE_TAIL_Y_FRACTION * bubbleHeightPx).coerceAtLeast(minYPx)
            Box(
                modifier = Modifier
                    .size(bubbleWidthDp, bubbleHeightDp)
                    .graphicsLayer {
                        translationX = bubbleXPx
                        translationY = bubbleYPx
                        alpha = animatedAlpha * bubbleVisibility
                        val popScale = if (canAnimate) 0.85f + 0.15f * bubbleVisibility else 1f
                        scaleX = popScale
                        scaleY = popScale
                        rotationZ = singSwayDeg
                        transformOrigin =
                            TransformOrigin(KEMO_BUBBLE_TAIL_X_FRACTION, KEMO_BUBBLE_TAIL_Y_FRACTION)
                    }
                    .semantics { invisibleToUser() },
            ) {
                Image(
                    bitmap = bubbleBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize(),
                )
                // Lyric text only inside the measured inner dark rectangle,
                // between the two baked-in notes and inside the outline.
                Box(
                    modifier = Modifier
                        .offset(
                            x = bubbleWidthDp * KEMO_BUBBLE_TEXT_LEFT_FRACTION,
                            y = bubbleHeightDp * KEMO_BUBBLE_TEXT_TOP_FRACTION,
                        )
                        .size(
                            bubbleWidthDp * (KEMO_BUBBLE_TEXT_RIGHT_FRACTION - KEMO_BUBBLE_TEXT_LEFT_FRACTION),
                            bubbleHeightDp * (KEMO_BUBBLE_TEXT_BOTTOM_FRACTION - KEMO_BUBBLE_TEXT_TOP_FRACTION),
                        )
                        .padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = singingBubbleText,
                        transitionSpec = { fadeIn(animationSpec = tween(150)) togetherWith fadeOut(animationSpec = tween(150)) },
                        label = "KemoSingText",
                    ) { bubbleText ->
                        if (bubbleText.isNotEmpty()) {
                            val useMarquee = isSinging && canAnimate
                            Text(
                                text = bubbleText,
                                modifier = if (useMarquee) Modifier.basicMarquee() else Modifier,
                                color = Color.White,
                                fontSize = if (bubbleText.length > 28) 10.sp else 12.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    shadow = Shadow(
                                        color = Color.Black.copy(alpha = 0.6f),
                                        offset = Offset(1f, 1f),
                                        blurRadius = 0f,
                                    ),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pure helper: text of the lyric entry active at [positionMs], or null during
 * instrumental entries / long gaps / plain (untimed) lyrics. Uses the same
 * 300ms lead as LyricsDelegate.findCurrentLineIndex.
 */
internal fun kemoSingingLineText(entries: List<LyricsEntry>, positionMs: Long): String? {
    if (entries.isEmpty() || entries.all { it.time < 0L }) return null
    val adjusted = positionMs.coerceAtLeast(0L)
    val index = LrcParser.findCurrentLineIndex(entries, adjusted, 300L)
    val entry = entries.getOrNull(index) ?: return null
    if (entry.time < 0L || entry.isInstrumental || entry.text.isBlank()) return null
    val next = entries.getOrNull(index + 1) ?: return entry.text.trim().takeIf { it.isNotBlank() }
    if (next.time - entry.time > 5_000L && adjusted >= entry.time + 4_000L) return null
    return entry.text.trim().takeIf { it.isNotBlank() }
}

/**
 * Feeds the player's current lyric line to the mascot bubble. Parses through
 * the existing LrcParser pipeline (TTML / line-synced / plain) off the main
 * thread, then polls the player position at 250ms — only while playing — so
 * the overlay does not recompose every frame.
 */
@Composable
private fun rememberKemoSingingLine(
    playerConnection: PlayerConnection?,
    enabled: Boolean,
    isPlaying: Boolean,
): String? {
    if (!enabled || playerConnection == null) return null

    val metadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle(initialValue = null)
    val currentLyrics by playerConnection.currentLyrics.collectAsStateWithLifecycle(initialValue = null)
    val rawLyrics = remember(currentLyrics, metadata?.id) {
        currentLyrics
            ?.takeIf { it.id == metadata?.id }
            ?.lyrics
            ?.takeIf { it != LYRICS_NOT_FOUND }
    }
    val trackDurationMs = (metadata?.duration ?: 0) * 1000L
    val entries by produceState(
        initialValue = emptyList<LyricsEntry>(),
        key1 = rawLyrics,
        key2 = trackDurationMs,
    ) {
        val raw = rawLyrics
        value = if (raw == null) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) {
                val parsed = when {
                    LrcParser.isTtml(raw) -> LrcParser.parseTtml(raw, (trackDurationMs / 1000L).toInt())
                    LrcParser.isLineSyncedLrc(raw) -> LrcParser.parseLyrics(raw, trackDurationMs)
                    else -> raw.lines().filter { it.isNotBlank() }.map { LyricsEntry(time = -1L, text = it.trim()) }
                }
                LrcParser.insertInstrumentalBreaks(parsed, trackDurationMs)
            }
        }
    }

    var singingLine by remember(entries) { mutableStateOf<String?>(null) }
    val currentPlayerConnection by rememberUpdatedState(playerConnection)
    LaunchedEffect(entries, isPlaying) {
        if (!isPlaying || entries.isEmpty()) {
            singingLine = null
            return@LaunchedEffect
        }
        while (isActive) {
            singingLine = kemoSingingLineText(
                entries = entries,
                positionMs = currentPlayerConnection.player.currentPosition,
            )
            delay(250L)
        }
    }
    return singingLine
}
