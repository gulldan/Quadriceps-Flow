package com.gigaflow.voice.ui.overlay

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gigaflow.voice.R
import com.gigaflow.voice.dictation.DictationState
import com.gigaflow.voice.ui.theme.BubbleOnSurface
import com.gigaflow.voice.ui.theme.BubbleSurface
import com.gigaflow.voice.ui.theme.FlowAmber
import kotlin.math.max
import kotlin.math.pow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * Floating window content: idle bubble, recording pill
 * "✕ | waveform | timer | ✓", recognition spinner, and an error state.
 */
@Composable
internal fun OverlayContent(
    state: StateFlow<DictationState>,
    amplitude: StateFlow<Float>,
    warnAfterMs: Long,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onFinish: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val dictationState by state.collectAsStateWithLifecycle()

    // Outer padding leaves room for the shadow (the window clips content to its bounds).
    Box(Modifier.padding(8.dp)) {
        // No transition animation: a tap swaps the bubble for the whole pill at once
        // (an "island", like Wispr Flow). Animating the size on the WRAP_CONTENT overlay
        // window caused a per-frame resize — the pill used to crawl out in stutters.
        when (val s = dictationState) {
            is DictationState.Idle -> IdleBubble(onStart, onDrag, onDragEnd)
            DictationState.Starting -> ProgressPill(stringResource(R.string.status_mic_starting), onCancel)
            DictationState.Stopping -> ProgressPill(stringResource(R.string.status_stopping))
            is DictationState.Recording -> RecordingPill(
                startedAtMs = s.startedAtMs,
                amplitude = amplitude,
                warnAfterMs = warnAfterMs,
                onCancel = onCancel,
                onFinish = onFinish,
            )

            is DictationState.Processing -> ProgressPill(stringResource(R.string.bubble_processing))
            is DictationState.Error -> ErrorPill(
                message = s.message,
                onDismiss = onCancel,
            )
        }
    }
}

@Composable
private fun IdleBubble(
    onStart: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    // Like Wispr Flow: the bubble shrinks slightly after 5 seconds of inactivity.
    var shrunk by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(5_000)
        shrunk = true
    }
    val scale by animateFloatAsState(if (shrunk) 0.72f else 1f, label = "bubbleScale")
    val alpha by animateFloatAsState(if (shrunk) 0.85f else 1f, label = "bubbleAlpha")
    val bubbleShape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .size(60.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change, amount ->
                        change.consume()
                        onDrag(amount.x, amount.y)
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                )
            }
            .clickable(role = Role.Button, onClick = onStart)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .shadow(8.dp, bubbleShape)
            .background(BubbleSurface, bubbleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_mic),
            contentDescription = stringResource(R.string.bubble_mic),
            tint = BubbleOnSurface,
            modifier = Modifier.size(32.dp),
        )
    }
}

@Composable
private fun RecordingPill(
    startedAtMs: Long,
    amplitude: StateFlow<Float>,
    warnAfterMs: Long,
    onCancel: () -> Unit,
    onFinish: () -> Unit,
) {
    var elapsedMs by remember { mutableLongStateOf(0L) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(startedAtMs) {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        while (true) {
            elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
            delay(1000L - elapsedMs % 1000L)
        }
    }

    Pill {
        IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.bubble_cancel),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Waveform(
            amplitude = amplitude,
            modifier = Modifier
                .width(92.dp)
                .height(30.dp),
        )
        // Fixed width: otherwise the timer's variable-width digits change the pill
        // width on every tick and force the overlay window to re-measure.
        Text(
            text = formatElapsed(elapsedMs),
            style = MaterialTheme.typography.labelLarge,
            color = if (elapsedMs >= warnAfterMs) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            modifier = Modifier.width(52.dp),
        )
        FilledIconButton(
            onClick = onFinish,
            modifier = Modifier.size(48.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = stringResource(R.string.bubble_done),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ProgressPill(message: String, onCancel: (() -> Unit)? = null) {
    Pill {
        CircularProgressIndicator(
            modifier = Modifier
                .padding(start = 12.dp)
                .size(22.dp),
            strokeWidth = 2.5.dp,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        if (onCancel != null) {
            IconButton(onClick = onCancel) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.bubble_cancel))
            }
        }
    }
}

@Composable
private fun ErrorPill(
    message: String,
    onDismiss: () -> Unit,
) {
    Pill {
        Icon(
            painter = painterResource(R.drawable.ic_error),
            contentDescription = null,
            tint = FlowAmber,
            modifier = Modifier
                .padding(start = 12.dp)
                .size(20.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .widthIn(max = 150.dp),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.bubble_cancel),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Pill(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .height(56.dp)
                .padding(horizontal = 8.dp),
        ) {
            content()
        }
    }
}

/**
 * Scrolling loudness waveform, redrawn every frame (withFrameNanos): a new bar is
 * pushed every [PUSH_INTERVAL_MS], and between pushes the whole strip slides smoothly
 * along x — so the motion is continuous, without stutter. The input level is smoothed
 * with a low-pass filter, and the strip fades out at its edges.
 */
@Composable
private fun Waveform(amplitude: StateFlow<Float>, modifier: Modifier = Modifier) {
    val barColor = MaterialTheme.colorScheme.primary
    // +2 bars beyond the edges so the strip enters/exits without jumps.
    val levels = remember { FloatArray(BAR_COUNT + 2) }
    var scrollFraction by remember { mutableFloatStateOf(0f) }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(amplitude) {
        var smoothed = 0f
        var lastPushNanos = -1L
        while (true) {
            withFrameNanos { now ->
                if (lastPushNanos < 0) lastPushNanos = now
                // Low-pass smoothing of the level on every frame.
                smoothed += (amplitude.value - smoothed) * 0.25f

                val sincePushMs = (now - lastPushNanos) / 1_000_000f
                if (sincePushMs >= PUSH_INTERVAL_MS) {
                    for (i in 0 until levels.size - 1) levels[i] = levels[i + 1]
                    levels[levels.size - 1] = smoothed
                    lastPushNanos = now
                }
                scrollFraction =
                    ((now - lastPushNanos) / 1_000_000f / PUSH_INTERVAL_MS).coerceIn(0f, 1f)
                frameTick = now
            }
        }
    }

    Canvas(modifier) {
        @Suppress("UNUSED_EXPRESSION")
        frameTick // subscribe to per-frame invalidation

        val slot = size.width / BAR_COUNT
        val barWidth = slot * 0.52f
        val inset = (slot - barWidth) / 2f
        for (i in levels.indices) {
            // i=0 is already past the left edge; the last bar slides in from the right.
            val x = (i - 1 - scrollFraction) * slot + inset
            if (x + barWidth < -slot || x > size.width + slot) continue

            // Perceptual curve: quiet speech stays visible, loud speech doesn't hit the ceiling.
            val level = levels[i].pow(0.65f)
            val barHeight = max(barWidth, level * size.height)

            // Fade out at the strip edges.
            val center = x + barWidth / 2f
            val edgeFade = (center / (slot * 1.2f)).coerceIn(0f, 1f) *
                ((size.width - center) / (slot * 1.2f)).coerceIn(0f, 1f)

            drawRoundRect(
                color = barColor.copy(alpha = 0.35f + 0.65f * edgeFade),
                topLeft = Offset(x, (size.height - barHeight) / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private const val BAR_COUNT = 18

/** Interval between new waveform bars, ms (smooth scroll in between). */
private const val PUSH_INTERVAL_MS = 72f
