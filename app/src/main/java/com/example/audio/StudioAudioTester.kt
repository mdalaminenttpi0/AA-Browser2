package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure Kotlin real-time stereo Biquad + 3D Haas/Mid-Side + Room Reverb DSP processor
 * and ambient synth generator used for live Equalizer & 3D Surround auditioning.
 */
class StudioDspProcessor(private val sampleRate: Int = 44100) {

    private class Biquad {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0
        private var z1L = 0.0
        private var z2L = 0.0
        private var z1R = 0.0
        private var z2R = 0.0

        private var lastMode = -1
        private var lastFreq = -1.0
        private var lastQ = -1.0
        private var lastGain = -999.0

        fun updatePeaking(freqHz: Double, q: Double, gainDb: Double, sr: Double) {
            if (lastMode == 0 && freqHz == lastFreq && q == lastQ && gainDb == lastGain) return
            lastMode = 0; lastFreq = freqHz; lastQ = q; lastGain = gainDb
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * (freqHz / sr).coerceIn(0.0005, 0.45)
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.25))
            val a0 = 1.0 + alpha / a
            b0 = (1.0 + alpha * a) / a0
            b1 = (-2.0 * cosW) / a0
            b2 = (1.0 - alpha * a) / a0
            a1 = (-2.0 * cosW) / a0
            a2 = (1.0 - alpha / a) / a0
        }

        fun updateLowShelf(freqHz: Double, gainDb: Double, sr: Double) {
            if (lastMode == 1 && freqHz == lastFreq && gainDb == lastGain) return
            lastMode = 1; lastFreq = freqHz; lastGain = gainDb
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * (freqHz / sr).coerceIn(0.0005, 0.45)
            val cosW = cos(w0)
            val sinW = sin(w0)
            val beta = 2.0 * kotlin.math.sqrt(a) * (sinW / kotlin.math.sqrt(2.0))
            val a0 = (a + 1.0) + (a - 1.0) * cosW + beta
            b0 = (a * ((a + 1.0) - (a - 1.0) * cosW + beta)) / a0
            b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW)) / a0
            b2 = (a * ((a + 1.0) - (a - 1.0) * cosW - beta)) / a0
            a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW)) / a0
            a2 = ((a + 1.0) + (a - 1.0) * cosW - beta) / a0
        }

        fun updateHighShelf(freqHz: Double, gainDb: Double, sr: Double) {
            if (lastMode == 2 && freqHz == lastFreq && gainDb == lastGain) return
            lastMode = 2; lastFreq = freqHz; lastGain = gainDb
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * (freqHz / sr).coerceIn(0.0005, 0.45)
            val cosW = cos(w0)
            val sinW = sin(w0)
            val beta = 2.0 * kotlin.math.sqrt(a) * (sinW / kotlin.math.sqrt(2.0))
            val a0 = (a + 1.0) - (a - 1.0) * cosW + beta
            b0 = (a * ((a + 1.0) + (a - 1.0) * cosW + beta)) / a0
            b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW)) / a0
            b2 = (a * ((a + 1.0) + (a - 1.0) * cosW - beta)) / a0
            a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosW)) / a0
            a2 = ((a + 1.0) - (a - 1.0) * cosW - beta) / a0
        }

        fun processL(x: Double): Double {
            val y = b0 * x + z1L
            z1L = b1 * x - a1 * y + z2L
            z2L = b2 * x - a2 * y
            return y
        }

        fun processR(x: Double): Double {
            val y = b0 * x + z1R
            z1R = b1 * x - a1 * y + z2R
            z2R = b2 * x - a2 * y
            return y
        }
    }

    private val eqFilters = Array(20) { Biquad() }
    private val bassShelf = Biquad()
    private val bassKick = Biquad()
    private val vocalCenterFilter = Biquad()
    private val airShelf = Biquad()

    private val haasRingSize = (sampleRate * 0.04).toInt().coerceAtLeast(256)
    private val haasRing = DoubleArray(haasRingSize)
    private var haasWriteIdx = 0
    private val haasDelayL = (sampleRate * 0.0085).toInt().coerceIn(8, haasRingSize - 2)
    private val haasDelayR = (sampleRate * 0.0135).toInt().coerceIn(12, haasRingSize - 2)

    private val revBufL1 = DoubleArray((sampleRate * 0.031).toInt().coerceAtLeast(64))
    private val revBufL2 = DoubleArray((sampleRate * 0.047).toInt().coerceAtLeast(64))
    private val revBufR1 = DoubleArray((sampleRate * 0.037).toInt().coerceAtLeast(64))
    private val revBufR2 = DoubleArray((sampleRate * 0.053).toInt().coerceAtLeast(64))
    private var revIdxL1 = 0
    private var revIdxL2 = 0
    private var revIdxR1 = 0
    private var revIdxR2 = 0

    fun processFrame(
        dryLeft: Float,
        dryRight: Float,
        config: AudioEffectConfig,
        skipSoftwareEq: Boolean = false,
        skipBassAndLoudness: Boolean = false,
        skipSpatial: Boolean = false,
        skipReverb: Boolean = false
    ): Pair<Float, Float> {
        if (!config.enabled) {
            return dryLeft to dryRight
        }

        val sr = sampleRate.toDouble()
        var l = dryLeft.toDouble()
        var r = dryRight.toDouble()

        val freqs = config.bandCount.frequenciesHz
        val gains = config.displayedBandGains()
        val n = minOf(20, freqs.size, gains.size)
        val qVal = when {
            n <= 8 -> 1.25
            n <= 16 -> 1.85
            else -> 2.35
        }

        if (!skipSoftwareEq) {
            for (i in 0 until n) {
                val g = clampEqDb(gains[i]).toDouble()
                if (abs(g) < 0.05) continue
                val f = eqFilters[i]
                f.updatePeaking(freqs[i].toDouble(), qVal, g, sr)
                l = f.processL(l)
                r = f.processR(r)
            }
        }

        val mask = config.speakerMask and 0xFF
        val fc = (mask and 1) != 0
        val fr = (mask and 2) != 0
        val rs = (mask and 4) != 0
        val rr = (mask and 8) != 0
        val sub = (mask and 16) != 0
        val rl = (mask and 32) != 0
        val ls = (mask and 64) != 0
        val fl = (mask and 128) != 0
        val activeCount = listOf(fc, fr, rs, rr, sub, rl, ls, fl).count { it }

        val bassUnit = clampEffectUnit(config.bassBoost).toDouble()
        val v3d = clampEffectUnit(config.virtualizer3D).toDouble()
        val loudUnit = clampEffectUnit(config.loudnessGain).toDouble()

        if (!skipBassAndLoudness) {
            val bassGain = bassUnit * (if (sub) 11.5 else 3.0) + (if (sub) 1.0 else -2.5)
            bassShelf.updateLowShelf(68.0, bassGain, sr)
            l = bassShelf.processL(l)
            r = bassShelf.processR(r)

            bassKick.updatePeaking(105.0, 0.9, bassUnit * (if (sub) 4.2 else 0.8), sr)
            l = bassKick.processL(l)
            r = bassKick.processR(r)
        }

        var outL = l
        var outR = r
        if (!skipSpatial) {
            val sidePresence = if (ls || rs) 1.0 else 0.45
            val rearPresence = ((if (rl) 1 else 0) + (if (rr) 1 else 0)) / 2.0
            airShelf.updateHighShelf(7800.0, v3d * (1.4 + 1.8 * rearPresence), sr)
            l = airShelf.processL(l)
            r = airShelf.processR(r)

            var mid = (l + r) * 0.5
            val side = (l - r) * 0.5
            vocalCenterFilter.updatePeaking(1750.0, 0.75, if (fc) (1.6 + v3d * 0.9) else -4.5, sr)
            mid = vocalCenterFilter.processL(mid) * (if (fc) 1.0 else 0.62)

            haasRing[haasWriteIdx] = (l + r) * 0.5
            val idxL = (haasWriteIdx - haasDelayL + haasRingSize) % haasRingSize
            val idxR = (haasWriteIdx - haasDelayR + haasRingSize) % haasRingSize
            haasWriteIdx = (haasWriteIdx + 1) % haasRingSize

            val haasAmp = v3d * (0.16 + 0.16 * rearPresence + 0.08 * sidePresence)
            val hL = haasRing[idxL]
            val hR = haasRing[idxR]

            val sideWidth = 1.0 + v3d * (0.60 + 0.65 * sidePresence + 0.50 * rearPresence)
            outL = mid + side * sideWidth + hL * haasAmp - hR * haasAmp * 0.65
            outR = mid - side * sideWidth + hR * haasAmp - hL * haasAmp * 0.65

            if (!skipBassAndLoudness) {
                val leftBank = (if (fl) 1.0 else 0.0) + (if (ls) 0.9 else 0.0) + (if (rl) 0.85 else 0.0)
                val rightBank = (if (fr) 1.0 else 0.0) + (if (rs) 0.9 else 0.0) + (if (rr) 0.85 else 0.0)
                val stageMute = if (activeCount == 0) 0.05 else 1.0
                val lGain = (if (leftBank > 0) minOf(1.24, 0.56 + (leftBank / 2.75) * 0.60) else if (fc) 0.24 else 0.06) * stageMute
                val rGain = (if (rightBank > 0) minOf(1.24, 0.56 + (rightBank / 2.75) * 0.60) else if (fc) 0.24 else 0.06) * stageMute
                outL *= lGain
                outR *= rGain
            }
        }

        val baseWet = when (config.reverbRoom) {
            ReverbRoom.NONE -> 0.0
            ReverbRoom.SMALL_ROOM -> 0.18
            ReverbRoom.MEDIUM_ROOM -> 0.25
            ReverbRoom.LARGE_ROOM -> 0.30
            ReverbRoom.MEDIUM_HALL -> 0.34
            ReverbRoom.LARGE_HALL -> 0.38
            ReverbRoom.PLATE -> 0.26
        }
        if (!skipReverb && baseWet > 0.0 && activeCount > 0) {
            val fb = when (config.reverbRoom) {
                ReverbRoom.SMALL_ROOM -> 0.42
                ReverbRoom.MEDIUM_ROOM -> 0.52
                ReverbRoom.LARGE_ROOM -> 0.60
                ReverbRoom.MEDIUM_HALL -> 0.66
                ReverbRoom.LARGE_HALL -> 0.72
                ReverbRoom.PLATE -> 0.58
                ReverbRoom.NONE -> 0.0
            }
            val cL1 = revBufL1[revIdxL1]
            val cL2 = revBufL2[revIdxL2]
            val cR1 = revBufR1[revIdxR1]
            val cR2 = revBufR2[revIdxR2]
            revBufL1[revIdxL1] = outL + cL1 * fb
            revBufL2[revIdxL2] = outL + cL2 * (fb * 0.92)
            revBufR1[revIdxR1] = outR + cR1 * fb
            revBufR2[revIdxR2] = outR + cR2 * (fb * 0.92)
            revIdxL1 = (revIdxL1 + 1) % revBufL1.size
            revIdxL2 = (revIdxL2 + 1) % revBufL2.size
            revIdxR1 = (revIdxR1 + 1) % revBufR1.size
            revIdxR2 = (revIdxR2 + 1) % revBufR2.size

            val wet = baseWet * (0.55 + 0.45 * v3d)
            outL = outL * (1.0 - wet * 0.22) + (cL1 + cL2) * 0.5 * wet
            outR = outR * (1.0 - wet * 0.22) + (cR1 + cR2) * 0.5 * wet
        }

        val loudDb = if (skipBassAndLoudness) 0.0 else {
            loudUnit * 8.5 * (if (activeCount == 0) 0.0 else if (fc) 1.0 else 0.8)
        }
        val loudGain = 10.0.pow(loudDb / 20.0)
        val finalL = tanh((outL * loudGain).coerceIn(-4.0, 4.0)).toFloat()
        val finalR = tanh((outR * loudGain).coerceIn(-4.0, 4.0)).toFloat()
        return finalL to finalR
    }

    companion object {
        /**
         * Rich full-spectrum stereo reference synth (55 Hz sub bass + 220 Hz warm pad + stereo chimes)
         * so sub-bass, mid-range vocal bands, treble sparkle, and 3D stereo width are immediately audible.
         */
        fun synthesizeTestFrame(sampleIndex: Long, sampleRate: Int): Pair<Float, Float> {
            val t = sampleIndex.toDouble() / sampleRate.toDouble()
            val beatPos = (t * 2.0) % 1.0 // 120 BPM groove pulse
            val kickEnv = exp(-beatPos * 10.5)
            val kickFreq = 54.0 + 75.0 * exp(-beatPos * 28.0)
            val subBass = sin(2.0 * PI * kickFreq * t) * kickEnv * 0.34 +
                sin(2.0 * PI * 62.0 * t) * 0.14

            val chordStep = ((t / 2.0).toInt()) % 4
            val rootHz = when (chordStep) {
                0 -> 220.0
                1 -> 196.0
                2 -> 174.61
                else -> 164.81
            }
            val pad = (sin(2.0 * PI * rootHz * t) * 0.13 +
                sin(2.0 * PI * (rootHz * 1.5) * t) * 0.09 +
                sin(2.0 * PI * (rootHz * 2.0) * t) * 0.06)

            val arpPos = (t * 4.0) % 1.0
            val arpEnv = exp(-arpPos * 7.5)
            val panAngle = (t * 1.35)
            val chimeFreq = rootHz * (2.5 + ((t * 4.0).toInt() % 3) * 0.5)
            val chime = sin(2.0 * PI * chimeFreq * t) * arpEnv * 0.14 +
                sin(2.0 * PI * 6200.0 * t) * arpEnv * 0.035

            val panL = 0.5 + 0.42 * sin(panAngle)
            val panR = 0.5 - 0.42 * sin(panAngle)
            val dryL = (subBass + pad + chime * panL * 1.4).toFloat()
            val dryR = (subBass + pad + chime * panR * 1.4).toFloat()
            return dryL to dryR
        }
    }
}

class StudioAudioTester(
    context: Context,
    private val audioEffectManager: SystemAudioEffectManager,
    private val scope: CoroutineScope
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    @Volatile
    private var activeConfig: AudioEffectConfig = AudioEffectConfig()
    private var playJob: Job? = null

    fun updateConfig(config: AudioEffectConfig) {
        activeConfig = config
    }

    fun toggle(config: AudioEffectConfig) {
        if (_isPlaying.value) {
            stop()
        } else {
            start(config)
        }
    }

    fun start(config: AudioEffectConfig) {
        activeConfig = config
        if (playJob?.isActive == true) return
        _isPlaying.value = true

        playJob = scope.launch(Dispatchers.Default) {
            val sampleRate = 44100
            val minBufBytes = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val sessionId = runCatching {
                audioManager?.generateAudioSessionId() ?: AudioManager.ERROR
            }.getOrDefault(AudioManager.ERROR).let { if (it > 0) it else 0 }

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBufBytes * 2)
                    .apply { if (sessionId > 0) setSessionId(sessionId) }
                    .build()
            }.getOrNull()

            if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                runCatching { track?.release() }
                _isPlaying.value = false
                return@launch
            }

            if (track.audioSessionId > 0) {
                audioEffectManager.attachAudioSession(track.audioSessionId)
            }

            val processor = StudioDspProcessor(sampleRate)
            val framesPerWrite = 512
            val pcmBuffer = ShortArray(framesPerWrite * 2)
            var sampleIdx = 0L

            try {
                track.play()
                while (isActive && _isPlaying.value) {
                    val cfg = activeConfig
                    val caps = audioEffectManager.getSessionCapabilities(track.audioSessionId)
                    for (f in 0 until framesPerWrite) {
                        val (dryL, dryR) = StudioDspProcessor.synthesizeTestFrame(sampleIdx++, sampleRate)
                        val (outL, outR) = processor.processFrame(
                            dryLeft = dryL,
                            dryRight = dryR,
                            config = cfg,
                            skipSoftwareEq = caps.hasEq,
                            skipBassAndLoudness = caps.hasEq || caps.hasBass || caps.hasLoudness,
                            skipSpatial = caps.hasVirtualizer,
                            skipReverb = caps.hasReverb
                        )
                        pcmBuffer[f * 2] = (outL.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                        pcmBuffer[f * 2 + 1] = (outR.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    }
                    track.write(pcmBuffer, 0, pcmBuffer.size)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching {
                    track.pause()
                    track.flush()
                    track.release()
                }
                _isPlaying.value = false
            }
        }
    }

    fun stop() {
        _isPlaying.value = false
        playJob?.cancel()
        playJob = null
    }
}
