package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal const val LAUNCH_INTRO_EXIT_FADE_MS = 240
internal const val LAUNCH_INTRO_DURATION_MS = 3_000L
internal const val LAUNCH_INTRO_PLAY_BUDGET_MS = LAUNCH_INTRO_DURATION_MS - LAUNCH_INTRO_EXIT_FADE_MS

@Composable
fun LaunchIntroOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val latestOnFinished by rememberUpdatedState(onFinished)

    var completed by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var currentFrame by remember { mutableStateOf<DecodedIntroFrame?>(null) }
    var playerRef by remember { mutableStateOf<TransparentVideoPlayer?>(null) }

    fun finishOnce() {
        if (!completed) {
            completed = true
            playerRef?.release()
            latestOnFinished()
        }
    }

    val player = remember(context) {
        TransparentVideoPlayer(
            context = context,
            rawResId = R.raw.launch_intro,
            targetDurationMs = LAUNCH_INTRO_PLAY_BUDGET_MS,
            onFrame = { frame ->
                if (!completed) {
                    currentFrame = frame
                }
            },
            onFinished = { _ ->
                // Video finished playing completely (or failed cleanly): trigger exit fade immediately
                // so total animation + fade finishes completely within 3 seconds.
                finishOnce()
            }
        )
    }
    playerRef = player

    // Hard cap at play budget so the entire animation + exit fade finishes completely within 3 seconds
    LaunchedEffect(Unit) {
        player.start(coroutineScope)
        var elapsedActiveMs = 0L
        val tickMs = 50L
        while (elapsedActiveMs < LAUNCH_INTRO_PLAY_BUDGET_MS && !completed) {
            delay(tickMs)
            if (!isPaused) {
                elapsedActiveMs += tickMs
            }
        }
        finishOnce()
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    isPaused = true
                    player.setPaused(true)
                }
                Lifecycle.Event.ON_RESUME -> {
                    isPaused = false
                    if (!completed) player.setPaused(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    // Full-screen edge-to-edge transparent overlay covering the entire screen during the 3s launch intro
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("launch_intro_overlay")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
        ) {
            val frame = currentFrame ?: return@Canvas
            val viewW = size.width.roundToInt().coerceAtLeast(1)
            val viewH = size.height.roundToInt().coerceAtLeast(1)
            val ndc = computeAdaptiveVideoNdcScale(
                viewWidth = viewW,
                viewHeight = viewH,
                videoWidth = frame.videoWidth,
                videoHeight = frame.videoHeight
            )
            val dstW = (size.width * ndc.scaleX).roundToInt().coerceAtLeast(1)
            val dstH = (size.height * ndc.scaleY).roundToInt().coerceAtLeast(1)
            val dstX = ((size.width - dstW) * 0.5f).roundToInt()
            val dstY = ((size.height - dstH) * 0.5f).roundToInt()

            drawImage(
                image = frame.bitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(frame.bitmap.width, frame.bitmap.height),
                dstOffset = IntOffset(dstX, dstY),
                dstSize = IntSize(dstW, dstH),
                filterQuality = FilterQuality.Medium
            )
        }
    }
}
