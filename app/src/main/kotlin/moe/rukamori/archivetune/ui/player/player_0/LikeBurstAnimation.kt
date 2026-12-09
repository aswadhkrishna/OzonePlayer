package moe.rukamori.archivetune.ui.player.player_0

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import kotlin.random.Random

@Stable
class LikeBurstState {
    internal val bursts = mutableStateListOf<LikeBurst>()
    private var nextId = 0L
    private var likeRequestAllowedAt = 0L

    fun trigger(position: Offset? = null) {
        bursts += LikeBurst(
            id = ++nextId,
            position = position,
            rotationDegrees = Random.nextFloat() * 30f - 15f,
        )
    }

    fun shouldDispatchLike(isLiked: Boolean): Boolean {
        if (isLiked) {
            likeRequestAllowedAt = 0L
            return false
        }
        val now = System.currentTimeMillis()
        if (now < likeRequestAllowedAt) return false
        // Avoid toggling twice while the player state is still observing the first like.
        likeRequestAllowedAt = now + 2_000L
        return true
    }

    fun markLikeRequested() {
        likeRequestAllowedAt = System.currentTimeMillis() + 2_000L
    }

    internal fun remove(burst: LikeBurst) {
        bursts.remove(burst)
    }
}

internal data class LikeBurst(
    val id: Long,
    val position: Offset?,
    val rotationDegrees: Float,
)

@Composable
internal fun LikeBurstLayer(
    state: LikeBurstState,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val floatDistancePx = with(density) { 40.dp.toPx() }

        state.bursts.forEach { burst ->
            key(burst.id) {
                val position = burst.position ?: Offset(widthPx / 2f, heightPx / 2f)
                val centerX = with(density) { position.x.toDp() }
                val centerY = with(density) { position.y.toDp() }
                val scale = remember { Animatable(0f) }
                val alpha = remember { Animatable(1f) }
                val translationY = remember { Animatable(0f) }

                LaunchedEffect(reducedMotion) {
                    if (reducedMotion) {
                        scale.snapTo(1f)
                        alpha.animateTo(0f, tween(durationMillis = 220))
                    } else {
                        scale.animateTo(
                            1.2f,
                            spring(dampingRatio = 0.55f, stiffness = 900f),
                        )
                        scale.animateTo(
                            1f,
                            spring(dampingRatio = 0.72f, stiffness = 900f),
                        )
                        delay(50)
                        coroutineScope {
                            launch { alpha.animateTo(0f, tween(durationMillis = 500)) }
                            launch { translationY.animateTo(-floatDistancePx, tween(durationMillis = 500)) }
                        }
                    }
                    state.remove(burst)
                }

                Box(
                    modifier = Modifier
                        .offset(x = centerX - 42.dp, y = centerY - 42.dp)
                        .size(84.dp)
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                            this.alpha = alpha.value
                            rotationZ = burst.rotationDegrees
                            this.translationY = translationY.value
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_heart_filled),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(Color(0xFFFF2D55)),
                        modifier = Modifier
                            .size(72.dp)
                            .shadow(12.dp, CircleShape),
                    )
                }
            }
        }
    }
}
