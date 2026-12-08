package com.gammaerp.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import com.gammaerp.android.domain.money
import com.gammaerp.android.ui.LocalAppChrome

/**
 * Press feedback for a tappable surface: it shrinks slightly while a finger is
 * on it.
 *
 * It watches the gesture itself instead of reading an InteractionSource, so a
 * caller only writes `.pressScale()` — there is no second object to keep in
 * sync with the clickable, which is what silently broke the earlier version.
 */
@Composable
fun Modifier.pressScale(pressedScale: Float = 0.97f): Modifier {
    val context = LocalContext.current
    val vibrationEnabled by rememberUpdatedState(LocalAppChrome.current.vibrationEnabled)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = tween(
            durationMillis = if (pressed) 90 else 220,
            easing = FastOutSlowInEasing,
        ),
        label = "press-scale",
    )
    return this
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                hapticTap(context, vibrationEnabled)
                // Returns when the finger lifts, or null once the gesture
                // becomes a scroll, so the scale never sticks.
                waitForUpOrCancellation()
                pressed = false
            }
        }
        .scale(scale)
}

/**
 * Press feedback for a full-width list row, which should not visibly jump the
 * way a compact card can.
 */
@Composable
fun Modifier.rowPressScale(): Modifier = pressScale(pressedScale = 0.985f)

/** Money that rolls to a new value instead of snapping to it. */
@Composable
fun AnimatedMoney(
    cents: Long,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
) {
    val value by animateFloatAsState(
        targetValue = cents.toFloat(),
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "money",
    )
    val shown = value.toLong()
    Text(
        text = if (shown < 0) "−" + money(-shown) else money(shown),
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Which sections already played their entrance during one visit to a screen.
 * Plain memory, not state: it is only read when a section is (re)composed.
 */
class EntranceMemory internal constructor() {
    private val done = mutableSetOf<Any>()

    internal fun contains(key: Any): Boolean = key in done

    internal fun add(key: Any) {
        done += key
    }
}

@Composable
fun rememberEntranceMemory(): EntranceMemory = remember { EntranceMemory() }

/**
 * Fades and lifts a section on its first appearance. The memory is held by the
 * screen, so a section that scrolls out of a lazy list and comes back stays
 * put instead of fading in again. [index] staggers neighbours.
 */
@Composable
fun Modifier.sectionAppear(memory: EntranceMemory, key: Any, index: Int = 0): Modifier {
    val seen = memory.contains(key)
    val progress = remember(key) { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(key) {
        if (seen) return@LaunchedEffect
        // Marked first: a fade interrupted by a scroll must not play twice.
        memory.add(key)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 320,
                delayMillis = index.coerceIn(0, 8) * 40,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 14f
    }
}
