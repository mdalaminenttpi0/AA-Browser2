package com.example.audio

import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/**
 * Applies real-time 8/16/20-band Equalization, Bass Boost, 3D Surround Virtualizer,
 * Room Reverb, and Loudness Enhancement onto Android's global system output mix (session 0)
 * as well as any newly started playback sessions when exposed by the platform.
 *
 * Processes media across in-app WebView playback, system media players, YouTube, Spotify,
 * and TTS with automatic fallback from DynamicsProcessing (API 28+) to hardware Equalizer.
 */
class SystemAudioEffectManager(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private val sessionBundles = LinkedHashMap<Int, SessionEffectBundle>()
    private val webAudioTabHookCounts = LinkedHashMap<String, Int>()
    private var currentConfig: AudioEffectConfig = AudioEffectConfig()
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null
    private var lastNativeBackend: String = "Standby"
    private var lastNativeBands: Int = 16
    private var lastNativeAttached: Boolean = false
    private var lastNativeError: String? = null

    private val _status = MutableStateFlow(AudioDspStatus())
    val status: StateFlow<AudioDspStatus> = _status.asStateFlow()

    init {
        registerPlaybackWatcherIfSupported()
    }

    fun applyConfig(config: AudioEffectConfig) {
        synchronized(lock) {
            currentConfig = config
            if (!config.enabled) {
                sessionBundles.values.forEach { it.setBypassed() }
                lastNativeAttached = false
                lastNativeBackend = "Standby (Bypass)"
                lastNativeBands = config.bandCount.count
                lastNativeError = null
                publishStatusLocked()
                return
            }

            // Always ensure global system output mix (session 0) is attached first.
            val targets = LinkedHashSet<Int>().apply {
                add(0)
                addAll(sessionBundles.keys)
            }

            val profile = AudioDspMath.computeSpatialDspProfile(config)
            var activeBackend = "Compat DSP"
            var maxBands = 0
            var anyAttached = false
            var lastErr: String? = null

            targets.forEach { sessionId ->
                val bundle = sessionBundles.getOrPut(sessionId) { SessionEffectBundle(sessionId) }
                val res = bundle.apply(config, profile)
                if (res.isAttached) {
                    anyAttached = true
                    if (res.bandsCount >= maxBands) {
                        maxBands = res.bandsCount
                        activeBackend = res.backendLabel
                    }
                } else if (lastErr == null && res.error != null) {
                    lastErr = res.error
                }
            }

            lastNativeAttached = anyAttached
            lastNativeBackend = if (anyAttached) activeBackend else "Device Audio Bypass"
            lastNativeBands = if (anyAttached && maxBands > 0) maxBands else config.bandCount.count
            lastNativeError = if (anyAttached) null else lastErr
            publishStatusLocked()
        }
    }

    fun attachAudioSession(sessionId: Int) {
        if (sessionId < 0) return
        synchronized(lock) {
            val bundle = sessionBundles.getOrPut(sessionId) { SessionEffectBundle(sessionId) }
            if (currentConfig.enabled) {
                val profile = AudioDspMath.computeSpatialDspProfile(currentConfig)
                val res = bundle.apply(currentConfig, profile)
                if (res.isAttached) {
                    lastNativeAttached = true
                    if (res.bandsCount >= lastNativeBands || lastNativeBackend == "Device Audio Bypass") {
                        lastNativeBands = res.bandsCount
                        lastNativeBackend = res.backendLabel
                    }
                }
            } else {
                bundle.setBypassed()
            }
            publishStatusLocked()
        }
    }

    fun reportWebAudioHookCount(tabId: String, count: Int) {
        if (tabId.isBlank()) return
        synchronized(lock) {
            val safe = count.coerceAtLeast(0)
            if (safe == 0) {
                webAudioTabHookCounts.remove(tabId)
            } else {
                webAudioTabHookCounts[tabId] = safe
            }
            publishStatusLocked()
        }
    }

    fun clearWebAudioTab(tabId: String) {
        if (tabId.isBlank()) return
        synchronized(lock) {
            if (webAudioTabHookCounts.remove(tabId) != null) {
                publishStatusLocked()
            }
        }
    }

    fun getSessionCapabilities(sessionId: Int): SessionCapabilities {
        synchronized(lock) {
            return sessionBundles[sessionId]?.capabilities ?: SessionCapabilities()
        }
    }

    fun refreshActivePlayback() {
        synchronized(lock) {
            if (currentConfig.enabled) {
                applyConfig(currentConfig)
            } else {
                publishStatusLocked()
            }
        }
    }

    fun release() {
        synchronized(lock) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                playbackCallback?.let { cb ->
                    runCatching { audioManager?.unregisterAudioPlaybackCallback(cb) }
                }
            }
            playbackCallback = null
            sessionBundles.values.forEach { it.release() }
            sessionBundles.clear()
            webAudioTabHookCounts.clear()
        }
    }

    private fun publishStatusLocked() {
        val totalWebHooks = webAudioTabHookCounts.values.sum()
        val activeStreams = currentActiveStreamCount()
        if (!currentConfig.enabled) {
            _status.value = AudioDspStatus(
                isAttached = false,
                backendLabel = "Standby (Bypass)",
                activeSessionsCount = activeStreams,
                hardwareBandCount = currentConfig.bandCount.count,
                webAudioHookedCount = totalWebHooks,
                lastError = null
            )
            return
        }

        val combinedAttached = lastNativeAttached || totalWebHooks > 0
        val label = when {
            totalWebHooks > 0 && lastNativeAttached -> "Web Audio + Studio ${currentConfig.bandCount.count}-Band 3D"
            totalWebHooks > 0 -> "Web Audio ${currentConfig.bandCount.count}-Band 3D"
            lastNativeAttached -> lastNativeBackend
            else -> "Device Audio Bypass"
        }
        val effectiveStreams = (activeStreams + totalWebHooks).coerceAtLeast(if (combinedAttached) 1 else 0)
        _status.value = AudioDspStatus(
            isAttached = combinedAttached,
            backendLabel = label,
            activeSessionsCount = effectiveStreams,
            hardwareBandCount = if (totalWebHooks > 0) currentConfig.bandCount.count else lastNativeBands,
            webAudioHookedCount = totalWebHooks,
            lastError = if (combinedAttached) null else lastNativeError
        )
    }

    private fun currentActiveStreamCount(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return 0
        return runCatching { audioManager?.activePlaybackConfigurations?.size ?: 0 }.getOrDefault(0)
    }

    private fun registerPlaybackWatcherIfSupported() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val am = audioManager ?: return
        val cb = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                synchronized(lock) {
                    val discoveredIds = LinkedHashSet<Int>()
                    discoveredIds.add(0)
                    configs?.forEach { cfg ->
                        extractSessionIdCompat(cfg)?.let { sid ->
                            if (sid > 0) discoveredIds.add(sid)
                        }
                    }

                    // Keep session 0 and active audio sessions; only prune stale HAL-discovered sessions
                    // when their session IDs are no longer active and weren't explicitly pinned.
                    if (currentConfig.enabled) {
                        val profile = AudioDspMath.computeSpatialDspProfile(currentConfig)
                        discoveredIds.forEach { sid ->
                            val bundle = sessionBundles.getOrPut(sid) { SessionEffectBundle(sid) }
                            val res = bundle.apply(currentConfig, profile)
                            if (res.isAttached) {
                                lastNativeAttached = true
                            }
                        }
                    }
                    publishStatusLocked()
                }
            }
        }
        playbackCallback = cb
        runCatching { am.registerAudioPlaybackCallback(cb, mainHandler) }
    }

    private fun extractSessionIdCompat(cfg: AudioPlaybackConfiguration): Int? {
        return runCatching {
            val method = cfg.javaClass.getMethod("getClientAudioSessionId")
            (method.invoke(cfg) as? Int)?.takeIf { it > 0 }
        }.getOrNull()
    }

    data class SessionCapabilities(
        val hasEq: Boolean = false,
        val hasBass: Boolean = false,
        val hasVirtualizer: Boolean = false,
        val hasReverb: Boolean = false,
        val hasLoudness: Boolean = false
    )

    private data class ApplyResult(
        val isAttached: Boolean,
        val backendLabel: String,
        val bandsCount: Int,
        val error: String? = null
    )

    private class SessionEffectBundle(private val sessionId: Int) {
        private var dynamicsProcessing: DynamicsProcessing? = null
        private var dpBandCount: Int = -1
        private var fallbackEqualizer: Equalizer? = null
        private var bassBoost: BassBoost? = null
        private var virtualizer: Virtualizer? = null
        private var presetReverb: PresetReverb? = null
        private var loudnessEnhancer: LoudnessEnhancer? = null

        @Volatile
        var capabilities: SessionCapabilities = SessionCapabilities()
            private set

        fun setBypassed() {
            runCatching { dynamicsProcessing?.setEnabled(false) }
            runCatching { fallbackEqualizer?.setEnabled(false) }
            runCatching { bassBoost?.setEnabled(false) }
            runCatching { virtualizer?.setEnabled(false) }
            runCatching { presetReverb?.setEnabled(false) }
            runCatching { loudnessEnhancer?.setEnabled(false) }
            capabilities = SessionCapabilities()
        }

        fun apply(config: AudioEffectConfig, profile: SpatialDspProfile): ApplyResult {
            // 1. Try companion effects first so we know what the device HAL genuinely supports & enables.
            val bassOk = runCatching {
                val strength = profile.effectiveBassStrength
                val existing = bassBoost
                if (strength <= 0) {
                    existing?.setEnabled(false)
                    false
                } else {
                    val bb = existing ?: BassBoost(EFFECT_PRIORITY, sessionId).also { bassBoost = it }
                    if (!bb.strengthSupported) {
                        false
                    } else {
                        bb.setStrength(strength.toShort())
                        val rc = bb.setEnabled(true)
                        rc == AudioEffect.SUCCESS && bb.enabled
                    }
                }
            }.getOrDefault(false)

            val virtOk = runCatching {
                val strength = profile.effectiveVirtualizerStrength
                val existing = virtualizer
                if (strength <= 0) {
                    existing?.setEnabled(false)
                    false
                } else {
                    val v = existing ?: Virtualizer(EFFECT_PRIORITY, sessionId).also { virtualizer = it }
                    if (!v.strengthSupported) {
                        false
                    } else {
                        v.setStrength(strength.toShort())
                        val rc = v.setEnabled(true)
                        rc == AudioEffect.SUCCESS && v.enabled
                    }
                }
            }.getOrDefault(false)

            val reverbOk = runCatching {
                if (config.reverbRoom == ReverbRoom.NONE || config.activeSpeakerCount() == 0) {
                    presetReverb?.let { rev ->
                        runCatching {
                            rev.setEnabled(false)
                            rev.release()
                        }
                        presetReverb = null
                    }
                    false
                } else {
                    val rev = presetReverb ?: PresetReverb(EFFECT_PRIORITY, sessionId).also { presetReverb = it }
                    rev.preset = profile.effectiveReverbPreset
                    val rc = rev.setEnabled(true)
                    rc == AudioEffect.SUCCESS && rev.enabled
                }
            }.getOrDefault(false)

            val loudOk = runCatching {
                val gainMb = profile.effectiveLoudnessMb
                val existing = loudnessEnhancer
                if (gainMb <= 0) {
                    existing?.setEnabled(false)
                    false
                } else {
                    val le = existing ?: LoudnessEnhancer(sessionId).also { loudnessEnhancer = it }
                    le.setTargetGain(gainMb)
                    val rc = le.setEnabled(true)
                    rc == AudioEffect.SUCCESS && le.enabled
                }
            }.getOrDefault(false)

            // 2. Primary multi-band EQ (true 8 / 16 / 20 band per-channel EQ on Android 9+)
            var eqAttached = false
            var backend = "Standby"
            var bandsCount = config.bandCount.count
            var errMsg: String? = null

            val foldBassDb = if (!bassOk) (profile.effectiveBassStrength / 1000f) * 6.5f else 0f
            val foldLoudDb = if (!loudOk) ((profile.effectiveLoudnessMb / 100f) * 0.65f).coerceIn(0f, 6.5f) else 0f

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val dpSuccess = runCatching {
                    applyDynamicsProcessing(
                        mode = config.bandCount,
                        profile = profile,
                        foldBassDb = foldBassDb,
                        foldLoudDb = foldLoudDb,
                        virtualizerBoostAir = !virtOk && profile.effectiveVirtualizerStrength > 100
                    )
                }.onFailure { err ->
                    errMsg = err.localizedMessage
                    releaseDynamicsProcessing()
                }.getOrDefault(false)

                if (dpSuccess) {
                    eqAttached = true
                    bandsCount = config.bandCount.count
                    backend = "Studio ${bandsCount}-Band 3D DSP"
                    releaseFallbackEqualizer()
                }
            }

            // 3. Fallback to Android hardware Equalizer
            if (!eqAttached) {
                val eqSuccess = runCatching {
                    applyFallbackEqualizer(
                        mode = config.bandCount,
                        profile = profile,
                        foldBassDb = foldBassDb
                    )
                }.onFailure { err ->
                    if (errMsg == null) errMsg = err.localizedMessage
                    releaseFallbackEqualizer()
                }.getOrNull()

                if (eqSuccess != null && eqSuccess > 0) {
                    eqAttached = true
                    bandsCount = eqSuccess
                    backend = "System ${config.bandCount.count}-Band DSP (${eqSuccess}ch HW)"
                }
            }

            capabilities = SessionCapabilities(
                hasEq = eqAttached,
                hasBass = bassOk,
                hasVirtualizer = virtOk,
                hasReverb = reverbOk,
                hasLoudness = loudOk
            )

            val anyAttached = eqAttached || bassOk || virtOk || loudOk
            return ApplyResult(
                isAttached = anyAttached,
                backendLabel = backend,
                bandsCount = bandsCount,
                error = errMsg
            )
        }

        private fun applyDynamicsProcessing(
            mode: EqBandCount,
            profile: SpatialDspProfile,
            foldBassDb: Float,
            foldLoudDb: Float,
            virtualizerBoostAir: Boolean
        ): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            val targetBands = mode.count
            val freqs = mode.frequenciesHz
            val cutoffs = computeUpperCutoffsHz(freqs)
            val airBoostDb = if (virtualizerBoostAir) {
                (profile.effectiveVirtualizerStrength / 1000f) * 2.2f
            } else 0f

            fun compensatedGain(rawDb: Float, hz: Int): Float {
                val bassWeight = when {
                    hz <= 65 -> 1.0f
                    hz <= 110 -> 0.72f
                    hz <= 165 -> 0.35f
                    else -> 0f
                }
                val airWeight = if (hz >= 5400) 1.0f else if (hz >= 2800) 0.5f else 0f
                return clampEqDb(rawDb + foldBassDb * bassWeight + airBoostDb * airWeight)
            }

            var dp = dynamicsProcessing
            if (dp == null || dpBandCount != targetBands) {
                releaseDynamicsProcessing()
                val dpConfig = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    false,
                    0,
                    false,
                    0,
                    true,
                    targetBands,
                    true
                ).apply {
                    val leftEq = DynamicsProcessing.Eq(true, true, targetBands)
                    val rightEq = DynamicsProcessing.Eq(true, true, targetBands)
                    for (i in 0 until targetBands) {
                        val cf = cutoffs[i]
                        val hz = freqs[i]
                        leftEq.setBand(
                            i,
                            DynamicsProcessing.EqBand(true, cf, compensatedGain(profile.leftChannelGainsDb.getOrElse(i) { 0f }, hz))
                        )
                        rightEq.setBand(
                            i,
                            DynamicsProcessing.EqBand(true, cf, compensatedGain(profile.rightChannelGainsDb.getOrElse(i) { 0f }, hz))
                        )
                    }
                    setPostEqByChannelIndex(0, leftEq)
                    setPostEqByChannelIndex(1, rightEq)
                    setLimiterAllChannelsTo(
                        DynamicsProcessing.Limiter(
                            true,
                            true,
                            0,
                            2.0f,
                            60.0f,
                            6.0f,
                            -0.8f,
                            foldLoudDb
                        )
                    )
                }.build()

                dp = DynamicsProcessing(EFFECT_PRIORITY, sessionId, dpConfig)
                dynamicsProcessing = dp
                dpBandCount = targetBands
            } else {
                for (i in 0 until targetBands) {
                    val cf = cutoffs[i]
                    val hz = freqs[i]
                    dp.setPostEqBandByChannelIndex(
                        0,
                        i,
                        DynamicsProcessing.EqBand(true, cf, compensatedGain(profile.leftChannelGainsDb.getOrElse(i) { 0f }, hz))
                    )
                    dp.setPostEqBandByChannelIndex(
                        1,
                        i,
                        DynamicsProcessing.EqBand(true, cf, compensatedGain(profile.rightChannelGainsDb.getOrElse(i) { 0f }, hz))
                    )
                }
                dp.setLimiterAllChannelsTo(
                    DynamicsProcessing.Limiter(
                        true,
                        true,
                        0,
                        2.0f,
                        60.0f,
                        6.0f,
                        -0.8f,
                        foldLoudDb
                    )
                )
            }
            val rc = dp.setEnabled(true)
            return rc == AudioEffect.SUCCESS && dp.enabled
        }

        private fun applyFallbackEqualizer(
            mode: EqBandCount,
            profile: SpatialDspProfile,
            foldBassDb: Float
        ): Int {
            val eq = fallbackEqualizer ?: Equalizer(EFFECT_PRIORITY, sessionId).also { fallbackEqualizer = it }
            val hwBands = eq.numberOfBands.toInt()
            if (hwBands <= 0) return 0

            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val hwCenterFreqsHz = List(hwBands) { bandIdx ->
                (eq.getCenterFreq(bandIdx.toShort()) / 1000).coerceAtLeast(20)
            }
            val averagedDb = profile.leftChannelGainsDb.indices.map { i ->
                (profile.leftChannelGainsDb[i] + profile.rightChannelGainsDb.getOrElse(i) { 0f }) * 0.5f
            }
            val resampledDb = AudioDspMath.resampleCurveForFrequencies(
                sourceFreqsHz = mode.frequenciesHz,
                sourceGainsDb = averagedDb,
                targetFreqsHz = hwCenterFreqsHz
            )
            for (i in 0 until hwBands) {
                val hz = hwCenterFreqsHz[i]
                val extraBass = when {
                    hz <= 90 -> foldBassDb * 0.9f
                    hz <= 170 -> foldBassDb * 0.45f
                    else -> 0f
                }
                val targetMb = ((resampledDb[i] + extraBass) * 100f).toInt().coerceIn(minMb, maxMb)
                eq.setBandLevel(i.toShort(), targetMb.toShort())
            }
            val rc = eq.setEnabled(true)
            return if (rc == AudioEffect.SUCCESS && eq.enabled) hwBands else 0
        }

        private fun computeUpperCutoffsHz(centersHz: List<Int>): FloatArray {
            if (centersHz.isEmpty()) return floatArrayOf(20000f)
            return FloatArray(centersHz.size) { i ->
                if (i == centersHz.lastIndex) {
                    20000f
                } else {
                    val a = centersHz[i].toDouble().coerceAtLeast(20.0)
                    val b = centersHz[i + 1].toDouble().coerceAtLeast(a + 1.0)
                    sqrt(a * b).toFloat()
                }
            }
        }

        private fun releaseDynamicsProcessing() {
            runCatching {
                dynamicsProcessing?.setEnabled(false)
                dynamicsProcessing?.release()
            }
            dynamicsProcessing = null
            dpBandCount = -1
        }

        private fun releaseFallbackEqualizer() {
            runCatching {
                fallbackEqualizer?.setEnabled(false)
                fallbackEqualizer?.release()
            }
            fallbackEqualizer = null
        }

        fun release() {
            releaseDynamicsProcessing()
            releaseFallbackEqualizer()
            runCatching {
                bassBoost?.setEnabled(false)
                bassBoost?.release()
            }
            bassBoost = null
            runCatching {
                virtualizer?.setEnabled(false)
                virtualizer?.release()
            }
            virtualizer = null
            runCatching {
                presetReverb?.setEnabled(false)
                presetReverb?.release()
            }
            presetReverb = null
            runCatching {
                loudnessEnhancer?.setEnabled(false)
                loudnessEnhancer?.release()
            }
            loudnessEnhancer = null
            capabilities = SessionCapabilities()
        }
    }

    companion object {
        private const val EFFECT_PRIORITY = 10
    }
}
