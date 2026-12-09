package com.gammaerp.android.ui.components

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * Subtle tap feedback, gated by the user's setting.
 *
 * The old version asked for a 12 ms buzz at the lowest documented amplitude,
 * which most phones simply do not produce. A predefined click (29+) or a short
 * 22 ms pulse is what the panel actually renders.
 */
fun hapticTap(context: Context, enabled: Boolean = true) {
    if (!enabled) return
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    } ?: return
    if (!vibrator.hasVibrator()) return
    runCatching {
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        } else {
            VibrationEffect.createOneShot(22, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrator.vibrate(effect)
    }
}

/**
 * One buzz for every tap anywhere in the app, so no button has to remember to
 * ask for it. A drag or a scroll is not a tap: it must move less than a thumb
 * wobble and lift quickly.
 */
fun Modifier.hapticOnEveryTap(context: Context, enabled: Boolean = true): Modifier {
    if (!enabled) return this
    return this.pointerInput(enabled) {
        val slop = 24.dp.toPx()
        awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent(PointerEventPass.Initial)
                val start = down.changes.firstOrNull { it.pressed } ?: continue
                val id = start.id
                val startedAt = SystemClock.uptimeMillis()
                var moved = 0f
                var released = false
                while (!released) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == id } ?: break
                    if (change.pressed) {
                        moved += (change.position - change.previousPosition).getDistance()
                    } else {
                        released = true
                    }
                }
                val quick = SystemClock.uptimeMillis() - startedAt < 700
                if (released && quick && moved < slop) hapticTap(context, true)
            }
        }
    }
}
