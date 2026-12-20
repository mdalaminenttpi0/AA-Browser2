package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.annotation.RawRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.max

internal data class AdaptiveVideoNdcScale(
    val scaleX: Float,
    val scaleY: Float
)

internal fun computeAdaptiveVideoNdcScale(
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int
): AdaptiveVideoNdcScale {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
        return AdaptiveVideoNdcScale(1f, 1f)
    }
    val viewW = viewWidth.toFloat()
    val viewH = viewHeight.toFloat()
    val vidW = videoWidth.toFloat()
    val vidH = videoHeight.toFloat()

    val scaleXFit = viewW / vidW
    val scaleYFit = viewH / vidH
    val fitScale = minOf(scaleXFit, scaleYFit)
    val fillScale = maxOf(scaleXFit, scaleYFit)

    val targetScale = if (viewH >= viewW && (fillScale / scaleXFit) <= 1.50f) {
        fillScale
    } else {
        fitScale
    }

    return AdaptiveVideoNdcScale(
        scaleX = (vidW * targetScale) / viewW,
        scaleY = (vidH * targetScale) / viewH
    )
}

/**
 * Keys out the dark video backdrop while keeping glowing gold/peach text, heart, and sparkles
 * bright and crisp with smooth anti-aliased edges. Returns packed ARGB_8888 integer.
 */
internal fun keyOutIntroRgbPixel(r: Int, g: Int, b: Int): Int {
    val luma = (77 * r + 150 * g + 29 * b) shr 8
    val peak = max(r, max(g, b))
    val intensity = (luma * 65 + peak * 35) / 100
    if (intensity <= 56) return 0
    if (intensity >= 102) {
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    val t = (intensity - 56) / 46f
    val alphaF = t * t * (3f - 2f * t)
    val alpha = (alphaF * 255f + 0.5f).toInt().coerceIn(0, 255)
    if (alpha == 0) return 0

    val cleanR = (((r - 36).coerceAtLeast(0)) * 5 shr 2).coerceAtMost(255)
    val cleanG = (((g - 15).coerceAtLeast(0)) * 5 shr 2).coerceAtMost(255)
    val cleanB = (((b - 15).coerceAtLeast(0)) * 5 shr 2).coerceAtMost(255)

    val finalR = (cleanR + ((r - cleanR) * alphaF).toInt()).coerceIn(0, 255)
    val finalG = (cleanG + ((g - cleanG) * alphaF).toInt()).coerceIn(0, 255)
    val finalB = (cleanB + ((b - cleanB) * alphaF).toInt()).coerceIn(0, 255)

    return (alpha shl 24) or (finalR shl 16) or (finalG shl 8) or finalB
}

internal data class DecodedIntroFrame(
    val bitmap: ImageBitmap,
    val videoWidth: Int,
    val videoHeight: Int,
    val frameIndex: Int
)

internal fun computeIntroTimeScale(
    trackDurationUs: Long,
    targetDurationMs: Long
): Double {
    if (targetDurationMs <= 0L || trackDurationUs <= 0L) return 1.0
    val targetUs = targetDurationMs * 1_000L
    return (targetUs.toDouble() / trackDurationUs.toDouble()).coerceIn(0.2, 1.0)
}

/**
 * Software-buffer MediaCodec decoder that converts raw H.264/AAC launch video frames into
 * transparent ARGB [ImageBitmap] frames and PCM audio without using TextureView, SurfaceTexture,
 * or EGL14, avoiding emulator/device SurfaceTexture EGL_BAD_ATTRIBUTE context issues.
 */
internal class TransparentVideoPlayer(
    private val context: Context,
    @RawRes private val rawResId: Int,
    private val targetDurationMs: Long = 3_000L,
    private val onFrame: (DecodedIntroFrame) -> Unit,
    private val onFinished: (decodedAnyFrame: Boolean) -> Unit
) {
    @Volatile
    private var paused = false

    @Volatile
    private var stopped = false

    private var playbackJob: Job? = null
    private var audioJob: Job? = null

    fun start(scope: CoroutineScope) {
        if (playbackJob != null) return
        playbackJob = scope.launch(Dispatchers.Default) {
            audioJob = launch(Dispatchers.IO) {
                runCatching { decodeAndPlayAudio() }
            }
            var decodedAny = false
            val success = runCatching {
                decodeAndRenderVideo { decodedAny = true }
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                false
            }
            audioJob?.cancel()
            if (!stopped) {
                withContext(Dispatchers.Main) { onFinished(success && decodedAny) }
            }
        }
    }

    fun setPaused(isPaused: Boolean) {
        paused = isPaused
    }

    fun release() {
        stopped = true
        audioJob?.cancel()
        playbackJob?.cancel()
    }

    private suspend fun waitIfPaused(): Long {
        if (!paused) return 0L
        val pauseStart = System.nanoTime()
        while (paused && !stopped) {
            delay(25L)
        }
        return System.nanoTime() - pauseStart
    }

    private suspend fun decodeAndRenderVideo(onDecodedFrame: () -> Unit): Boolean {
        val sessionStartNs = System.nanoTime()
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            context.resources.openRawResourceFd(rawResId).use { afd ->
                extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            var videoTrackIndex = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    videoFormat = format
                    break
                }
            }
            if (videoTrackIndex < 0 || videoFormat == null) return false

            extractor.selectTrack(videoTrackIndex)
            val mime = videoFormat.getString(MediaFormat.KEY_MIME) ?: return false
            val trackDurationUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
                videoFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            var timeScale = computeIntroTimeScale(trackDurationUs, targetDurationMs)

            codec = MediaCodec.createDecoderByType(mime).apply {
                val configured = runCatching {
                    videoFormat.setInteger(
                        MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                    )
                    configure(videoFormat, null, null, 0)
                }.isSuccess
                if (!configured) {
                    val freshFormat = extractor.getTrackFormat(videoTrackIndex)
                    configure(freshFormat, null, null, 0)
                }
                start()
            }

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var firstPtsUs = -1L
            var startWallNs = 0L
            var pausedTotalNs = 0L
            var renderedFrames = 0

            // Double-buffered bitmaps so UI never reads a bitmap while the decoder writes to it
            var argbBuffer: IntArray? = null
            var backBitmaps: Array<Bitmap>? = null
            var imageBitmaps: Array<ImageBitmap>? = null
            var bufferIndex = 0
            var rowBuffer: ByteArray? = null
            var uRowBuffer: ByteArray? = null
            var vRowBuffer: ByteArray? = null

            while (!stopped && !outputDone && kotlinx.coroutines.currentCoroutineContext().isActive) {
                pausedTotalNs += waitIfPaused()
                if (stopped) break

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    sampleSize,
                                    extractor.sampleTime,
                                    0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 8_000L)
                if (outIdx >= 0) {
                    val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    if (bufferInfo.size > 0 && !stopped) {
                        if (firstPtsUs < 0L) {
                            firstPtsUs = bufferInfo.presentationTimeUs
                            startWallNs = System.nanoTime()
                            val setupElapsedMs = ((startWallNs - sessionStartNs) / 1_000_000L)
                                .coerceIn(0L, targetDurationMs / 2)
                            val remainingBudgetMs = (targetDurationMs - setupElapsedMs).coerceAtLeast(1_200L)
                            timeScale = computeIntroTimeScale(trackDurationUs, remainingBudgetMs)
                        }
                        val targetNs = ((bufferInfo.presentationTimeUs - firstPtsUs) * timeScale * 1_000.0).toLong()
                        val elapsedNs = System.nanoTime() - startWallNs - pausedTotalNs
                        val behindSchedule = renderedFrames > 0 && !isEos && (elapsedNs - targetNs) > 35_000_000L

                        if (!behindSchedule) {
                            val image = runCatching { codec.getOutputImage(outIdx) }.getOrNull()
                            if (image != null && image.format == ImageFormat.YUV_420_888) {
                                try {
                                    val crop = image.cropRect
                                    val srcW = crop.width().coerceAtLeast(2)
                                    val srcH = crop.height().coerceAtLeast(2)
                                    val step = if (srcW >= 720) 2 else 1
                                    val outW = (srcW / step).coerceAtLeast(1)
                                    val outH = (srcH / step).coerceAtLeast(1)

                                    val pixels = argbBuffer?.takeIf { it.size == outW * outH }
                                        ?: IntArray(outW * outH).also { argbBuffer = it }
                                    val bitmaps = backBitmaps
                                        ?.takeIf { it[0].width == outW && it[0].height == outH }
                                        ?: arrayOf(
                                            Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888),
                                            Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                        ).also {
                                            backBitmaps = it
                                            imageBitmaps = arrayOf(it[0].asImageBitmap(), it[1].asImageBitmap())
                                        }

                                    val yRowSize = image.planes[0].rowStride
                                    val uvRowSize = image.planes[1].rowStride
                                    val vRowSize = image.planes[2].rowStride
                                    val yBufTmp = rowBuffer?.takeIf { it.size >= yRowSize }
                                        ?: ByteArray(yRowSize).also { rowBuffer = it }
                                    val uBufTmp = uRowBuffer?.takeIf { it.size >= uvRowSize }
                                        ?: ByteArray(uvRowSize).also { uRowBuffer = it }
                                    val vBufTmp = vRowBuffer?.takeIf { it.size >= vRowSize }
                                        ?: ByteArray(vRowSize).also { vRowBuffer = it }

                                    convertAndKeyYuvImage(
                                        image = image,
                                        outWidth = outW,
                                        outHeight = outH,
                                        step = step,
                                        outPixels = pixels,
                                        yRowBuf = yBufTmp,
                                        uRowBuf = uBufTmp,
                                        vRowBuf = vBufTmp
                                    )

                                    val slot = bufferIndex and 1
                                    bufferIndex++
                                    renderedFrames++
                                    val targetBitmap = bitmaps[slot]
                                    targetBitmap.setPixels(pixels, 0, outW, 0, 0, outW, outH)
                                    val frameBitmap = imageBitmaps!![slot]

                                    val waitMs = (targetNs - (System.nanoTime() - startWallNs - pausedTotalNs)) / 1_000_000L
                                    if (waitMs > 2L) {
                                        delay(waitMs.coerceAtMost(120L))
                                    }

                                    if (!stopped) {
                                        onDecodedFrame()
                                        withContext(Dispatchers.Main) {
                                            if (!stopped) {
                                                onFrame(
                                                    DecodedIntroFrame(
                                                        bitmap = frameBitmap,
                                                        videoWidth = srcW,
                                                        videoHeight = srcH,
                                                        frameIndex = bufferIndex
                                                    )
                                                )
                                            }
                                        }
                                    }
                                } finally {
                                    image.close()
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (isEos) {
                        outputDone = true
                    }
                }
            }
            return true
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun convertAndKeyYuvImage(
        image: Image,
        outWidth: Int,
        outHeight: Int,
        step: Int,
        outPixels: IntArray,
        yRowBuf: ByteArray,
        uRowBuf: ByteArray,
        vRowBuf: ByteArray
    ) {
        val crop = image.cropRect
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuffer = yPlane.buffer
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        val yLimit = yBuffer.limit()
        val uLimit = uBuffer.limit()
        val vLimit = vBuffer.limit()

        val cropLeft = crop.left
        val cropTop = crop.top

        var outIdx = 0
        for (oy in 0 until outHeight) {
            val sy = cropTop + oy * step
            val yOffset = sy * yRowStride
            val yReadLen = minOf(yRowStride, yLimit - yOffset)
            if (yReadLen <= 0) {
                for (ox in 0 until outWidth) outPixels[outIdx++] = 0
                continue
            }
            copyRow(yBuffer, yOffset, yRowBuf, yReadLen)

            val uvY = sy ushr 1
            val uOffset = uvY * uRowStride
            val vOffset = uvY * vRowStride
            val uReadLen = minOf(uRowStride, uLimit - uOffset).coerceAtLeast(0)
            val vReadLen = minOf(vRowStride, vLimit - vOffset).coerceAtLeast(0)
            if (uReadLen > 0) copyRow(uBuffer, uOffset, uRowBuf, uReadLen)
            if (vReadLen > 0) copyRow(vBuffer, vOffset, vRowBuf, vReadLen)

            var sx = cropLeft
            for (ox in 0 until outWidth) {
                val yIdx = sx * yPixelStride
                val yVal = if (yIdx in 0 until yReadLen) (yRowBuf[yIdx].toInt() and 0xFF) else 16
                val c = yVal - 16
                // Fast reject very dark pixels before chroma lookup & RGB matrix math
                if (c <= 14) {
                    outPixels[outIdx++] = 0
                    sx += step
                    continue
                }

                val uvX = sx ushr 1
                val uIdx = uvX * uPixelStride
                val vIdx = uvX * vPixelStride
                val uVal = if (uIdx in 0 until uReadLen) (uRowBuf[uIdx].toInt() and 0xFF) else 128
                val vVal = if (vIdx in 0 until vReadLen) (vRowBuf[vIdx].toInt() and 0xFF) else 128

                val d = uVal - 128
                val e = vVal - 128
                val yScaled = 298 * c + 128
                val r = ((yScaled + 409 * e) shr 8).coerceIn(0, 255)
                val g = ((yScaled - 100 * d - 208 * e) shr 8).coerceIn(0, 255)
                val b = ((yScaled + 516 * d) shr 8).coerceIn(0, 255)

                outPixels[outIdx++] = keyOutIntroRgbPixel(r, g, b)
                sx += step
            }
        }
    }

    private fun copyRow(src: ByteBuffer, offset: Int, dst: ByteArray, length: Int) {
        src.position(offset)
        src.get(dst, 0, length)
    }

    private suspend fun decodeAndPlayAudio() {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var audioTrack: AudioTrack? = null
        try {
            context.resources.openRawResourceFd(rawResId).use { afd ->
                extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return

            extractor.selectTrack(audioTrackIndex)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return
            val sampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channelCount = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val channelConfig = if (channelCount <= 1) {
                AudioFormat.CHANNEL_OUT_MONO
            } else {
                AudioFormat.CHANNEL_OUT_STEREO
            }

            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                channelConfig,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val audioDurationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            val audioScale = computeIntroTimeScale(audioDurationUs, targetDurationMs)

            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelConfig)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .apply {
                    if (audioScale < 0.99) {
                        val speed = (1.0 / audioScale).toFloat().coerceIn(1.0f, 2.0f)
                        runCatching { playbackParams = playbackParams.setSpeed(speed) }
                    }
                    play()
                }

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(audioFormat, null, null, 0)
                start()
            }

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var pcmScratch = ByteArray(4096)

            while (!stopped && !outputDone && kotlinx.coroutines.currentCoroutineContext().isActive) {
                if (paused) {
                    runCatching {
                        if (audioTrack.playState == AudioTrack.PLAYSTATE_PLAYING) audioTrack.pause()
                    }
                    waitIfPaused()
                    if (stopped) break
                    runCatching {
                        if (audioTrack.playState != AudioTrack.PLAYSTATE_PLAYING) audioTrack.play()
                    }
                }

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 8_000L)
                if (outIdx >= 0) {
                    val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    if (info.size > 0 && !stopped) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null) {
                            if (pcmScratch.size < info.size) {
                                pcmScratch = ByteArray(info.size)
                            }
                            outBuf.position(info.offset)
                            outBuf.get(pcmScratch, 0, info.size)
                            audioTrack.write(pcmScratch, 0, info.size)
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (isEos) outputDone = true
                }
            }
        } finally {
            runCatching { audioTrack?.stop() }
            runCatching { audioTrack?.release() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
