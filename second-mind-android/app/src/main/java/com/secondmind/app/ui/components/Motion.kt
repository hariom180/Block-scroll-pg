package com.secondmind.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * One place for every animation timing in Snag, so all screens feel like the same app.
 */
object Motion {
    const val Quick = 150
    const val Short = 220
    const val Medium = 320
    const val Long = 420

    /** Material "emphasized" curve: fast start, very soft landing. Used for screens moving in. */
    val Emphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Used for things leaving the screen. */
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    val Standard: Easing = FastOutSlowInEasing
}

/**
 * Click with a small spring "press" feedback: the element shrinks a little while the finger is
 * down and springs back on release.
 *
 * Put this FIRST in a modifier chain (before size/clip/background/border/padding) so the whole
 * element — background and border included — scales, not only its content.
 */
fun Modifier.bounceClick(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "pressScale"
    )
    Modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick
        )
}

/** Smoothly fades from the current colour to [target] whenever [target] changes. */
@Composable
fun animatedColor(target: Color, durationMillis: Int = Motion.Short): Color =
    animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis, easing = Motion.Standard),
        label = "color"
    ).value

/**
 * Swaps between two states (e.g. pinned / not pinned, light / dark icon) with a little
 * scale-and-fade "pop" instead of a hard cut.
 */
@Composable
fun <T> PopSwap(
    targetState: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            ContentTransform(
                targetContentEnter = fadeIn(tween(Motion.Short, delayMillis = 40)) +
                    scaleIn(spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), initialScale = 0.4f),
                initialContentExit = fadeOut(tween(Motion.Quick)) +
                    scaleOut(tween(Motion.Quick), targetScale = 0.4f),
                sizeTransform = null
            )
        },
        label = "popSwap"
    ) { state -> content(state) }
}

/**
 * Makes list cards rise and fade in the first time they are shown, one after another.
 * [seen] remembers which cards already did it, so scrolling back up does not replay it.
 */
fun Modifier.staggerIn(
    key: Any,
    index: Int,
    seen: MutableSet<Any> = StaggerMemory.seen
): Modifier = composed {
    val alreadySeen = remember(key) { key in seen }
    val progress = remember(key) { Animatable(if (alreadySeen) 1f else 0f) }
    LaunchedEffect(key) {
        if (!alreadySeen) {
            seen.add(key)
            delay(index.coerceIn(0, 7) * 45L)
            progress.animateTo(1f, tween(Motion.Long, easing = Motion.Emphasized))
        }
    }
    Modifier.graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 36.dp.toPx()
    }
}

/** Cards that already played their entrance in this app session (so it is not replayed on every visit). */
object StaggerMemory {
    val seen: MutableSet<Any> = HashSet()
}
