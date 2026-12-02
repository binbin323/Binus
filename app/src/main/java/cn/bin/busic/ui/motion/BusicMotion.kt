package cn.bin.busic.ui.motion

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Shared element keys linking the Mini-Player capsule and the Full-Screen Now Playing page.
 */
object BusicPlayerSharedKeys {
    const val SURFACE = "busic_player_surface"
    const val ARTWORK = "busic_player_artwork"
    const val TITLE = "busic_player_title"
    const val ARTIST = "busic_player_artist"
    const val PLAY_BUTTON = "busic_player_play_button"
}

/**
 * iOS-inspired spring physics tuned for snappy, elastic ("Q弹") tactile feedback.
 */
object BusicMotion {

    /** Noticeable elastic overshoot for pills, icons, hearts, and cover scale. */
    fun <T> bouncySpring(
        dampingRatio: Float = 0.54f,
        stiffness: Float = 420f
    ): SpringSpec<T> = spring(
        dampingRatio = dampingRatio,
        stiffness = stiffness
    )

    /** Snappy spring for tactile press-and-release rebounds. */
    fun <T> snappySpring(
        dampingRatio: Float = 0.50f,
        stiffness: Float = 560f
    ): SpringSpec<T> = spring(
        dampingRatio = dampingRatio,
        stiffness = stiffness
    )

    /** Smooth iOS sheet/modal spring for Now Playing expand & swipe-dismiss. */
    fun sheetFloatSpring(): SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = 380f
    )

    fun sheetOffsetSpring(): SpringSpec<IntOffset> = spring(
        dampingRatio = 0.78f,
        stiffness = 380f
    )

    /** Crisp critically-damped horizontal page transition spring (zero long oscillation tail). */
    fun pageOffsetSpring(): SpringSpec<IntOffset> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 560f
    )

    /** Elastic capsule indicator slide spring. */
    fun indicatorDpSpring(): SpringSpec<Dp> = spring(
        dampingRatio = 0.62f,
        stiffness = 460f
    )

    /** Shared container bounds spring: fluid iOS bloom with gentle Q-bounce settle. */
    @OptIn(ExperimentalSharedTransitionApi::class)
    val sharedSurfaceTransform = BoundsTransform { _, _ ->
        spring(dampingRatio = 0.78f, stiffness = 390f)
    }

    /** Shared album artwork bounds spring: slightly juicier elastic pop. */
    @OptIn(ExperimentalSharedTransitionApi::class)
    val sharedArtworkTransform = BoundsTransform { _, _ ->
        spring(dampingRatio = 0.72f, stiffness = 370f)
    }

    /** Shared track title/artist bounds spring: crisp glide without jitter. */
    @OptIn(ExperimentalSharedTransitionApi::class)
    val sharedTextTransform = BoundsTransform { _, _ ->
        spring(dampingRatio = 0.80f, stiffness = 400f)
    }

    /** Shared play/pause button bounds spring: tactile Q-bouncy pop. */
    @OptIn(ExperimentalSharedTransitionApi::class)
    val sharedControlTransform = BoundsTransform { _, _ ->
        spring(dampingRatio = 0.70f, stiffness = 410f)
    }
}

/**
 * Continuous local-coordinate morphing Shape for the shared player container: smoothly morphs
 * corner radius from the 28.dp Mini-Player capsule (`expandProgress = 0f`) to edge-to-edge full
 * screen (`expandProgress = 1f`) while seamlessly blending top-corner drag rounding.
 */
data class PlayerSurfaceMorphShape(
    val expandProgress: Float,
    val dragCornerDp: Dp = 0.dp
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val t = expandProgress.coerceIn(0f, 1f)
        val maxCornerPx = with(density) { 28.dp.toPx() }
        val dragCornerPx = with(density) { dragCornerDp.coerceAtLeast(0.dp).toPx() }
        // Cubic ease-out keeps the expanding sheet nicely rounded until the final moment
        val morphCornerPx = maxCornerPx * (1f - t * t * t)
        val maxAllowed = (size.minDimension / 2f).coerceAtLeast(0f)
        val topRadiusPx = maxOf(morphCornerPx, dragCornerPx).coerceIn(0f, maxAllowed)
        val bottomRadiusPx = morphCornerPx.coerceIn(0f, maxAllowed)
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                topLeftCornerRadius = CornerRadius(topRadiusPx, topRadiusPx),
                topRightCornerRadius = CornerRadius(topRadiusPx, topRadiusPx),
                bottomRightCornerRadius = CornerRadius(bottomRadiusPx, bottomRadiusPx),
                bottomLeftCornerRadius = CornerRadius(bottomRadiusPx, bottomRadiusPx)
            )
        )
    }
}

/**
 * Continuous local-coordinate morphing Shape for the shared album artwork: smoothly morphs from a
 * perfect circle (`expandProgress = 0f`) to a target rounded cover (`expandProgress = 1f`,
 * default 28.dp in Cover Mode or 12.dp in Lyrics Mini-Header) regardless of screen width or inset.
 */
data class PlayerArtworkMorphShape(
    val expandProgress: Float,
    val fullCornerDp: Dp = 28.dp
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val t = expandProgress.coerceIn(0f, 1f)
        val circleRadiusPx = (size.minDimension / 2f).coerceAtLeast(0f)
        val fullCornerPx = with(density) { fullCornerDp.toPx() }.coerceAtMost(circleRadiusPx)
        val radiusPx = (circleRadiusPx + (fullCornerPx - circleRadiusPx) * t)
            .coerceIn(0f, circleRadiusPx)
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        )
    }
}

/**
 * Applies an iOS-like Q-bouncy press compression & elastic overshoot rebound.
 * Implemented as a direct @Composable modifier factory (avoiding legacy Modifier.composed
 * materialization overhead) with GPU-layer deferred scale reads.
 */
@Composable
fun Modifier.bouncyClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.92f,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = if (isPressed) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 700f)
        } else {
            BusicMotion.snappySpring(dampingRatio = 0.44f, stiffness = 500f)
        },
        label = "bouncyScale"
    )
    return this
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}
