package com.example

import com.example.audio.AudioDspMath
import com.example.audio.AudioEffectConfig
import com.example.audio.BUILT_IN_EQ_PRESETS
import com.example.audio.EqBandCount
import com.example.audio.ReverbRoom
import com.example.audio.StudioDspProcessor
import com.example.audio.SurroundSpeaker
import com.example.audio.WebAudioDspScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EqualizerDspTest {

    @Test
    fun webAudioDspScript_buildsAccurateJsonFor8_16_20Bands() {
        EqBandCount.entries.forEach { mode ->
            val preset = BUILT_IN_EQ_PRESETS.first { it.id == "3d_cinema" }
            val cfg = AudioEffectConfig(
                enabled = true,
                bandCount = mode,
                presetId = preset.id,
                bands20Db = preset.bands20Db,
                bassBoost = 0.65f,
                virtualizer3D = 0.85f,
                loudnessGain = 0.40f,
                reverbRoom = ReverbRoom.LARGE_HALL,
                speakerMask = 0xAB
            )

            val json = WebAudioDspScript.buildConfigJson(cfg)
            assertTrue(json.contains("\"enabled\":true"))
            assertTrue(json.contains("\"bandCount\":${mode.count}"))
            val expectedFreqs = mode.frequenciesHz.joinToString(",", prefix = "[", postfix = "]")
            assertTrue(json.contains("\"freqs\":$expectedFreqs"))
            val gainsMatch = Regex("\"gains\":\\[([^\\]]+)]").find(json)
            assertTrue(gainsMatch != null)
            val parsedGains = gainsMatch!!.groupValues[1].split(",").map { it.toDouble() }
            assertEquals(mode.count, parsedGains.size)
            assertTrue(json.contains("\"bassBoost\":0.650"))
            assertTrue(json.contains("\"virtualizer3D\":0.850"))
            assertTrue(json.contains("\"loudnessGain\":0.400"))
            assertTrue(json.contains("\"reverbRoom\":\"LARGE_HALL\""))
            assertTrue(json.contains("\"speakerMask\":${0xAB}"))
        }
    }

    @Test
    fun webAudioDspScript_includesCloudflareGuardAndRuntimeHooks() {
        val cfg = AudioEffectConfig(enabled = true, bandCount = EqBandCount.SIXTEEN)
        val js = WebAudioDspScript.buildApplyConfigJs(cfg)
        assertTrue(js.contains("challenges.cloudflare.com"))
        assertTrue(js.contains("/cdn-cgi/"))
        assertTrue(js.contains("createMediaElementSource"))
        assertTrue(js.contains("isCorsSafeMedia"))
        assertTrue(js.contains("onWebAudioActiveCount"))
        assertTrue(js.contains("window.__aaDspApply"))
        assertTrue(js.contains("\"enabled\":true"))
    }

    @Test
    fun spatialDspProfile_scalesVirtualizerAndRespectsSpeakerMask() {
        val fullSpeakers = AudioEffectConfig(
            enabled = true,
            bandCount = EqBandCount.SIXTEEN,
            bands20Db = List(20) { 0f },
            bassBoost = 0.8f,
            virtualizer3D = 1.0f,
            loudnessGain = 0.5f,
            reverbRoom = ReverbRoom.MEDIUM_HALL,
            speakerMask = 0xFF
        )
        val fullProfile = AudioDspMath.computeSpatialDspProfile(fullSpeakers)
        // With all 8 speakers active and divider = 4f, virtualizer scales to 1000 cleanly
        assertEquals(1000, fullProfile.effectiveVirtualizerStrength)
        assertEquals(800, fullProfile.effectiveBassStrength)
        assertEquals(550, fullProfile.effectiveLoudnessMb)
        assertEquals(ReverbRoom.MEDIUM_HALL.presetId, fullProfile.effectiveReverbPreset)

        // Turning off all speakers attenuates and zeros effects
        val noSpeakers = fullSpeakers.copy(speakerMask = 0)
        val mutedProfile = AudioDspMath.computeSpatialDspProfile(noSpeakers)
        assertEquals(0, mutedProfile.effectiveVirtualizerStrength)
        assertEquals(0, mutedProfile.effectiveBassStrength)
        assertEquals(0, mutedProfile.effectiveLoudnessMb)
        assertEquals(ReverbRoom.NONE.presetId, mutedProfile.effectiveReverbPreset)
        assertTrue(mutedProfile.leftChannelGainsDb.all { it <= -3.4f })

        // Turning off subwoofer lowers effective bass; turning off left bank lowers left channel vs right
        val rightOnlyMask = (1 shl SurroundSpeaker.FRONT_RIGHT.index) or
            (1 shl SurroundSpeaker.RIGHT_SURROUND.index) or
            (1 shl SurroundSpeaker.REAR_RIGHT.index) or
            (1 shl SurroundSpeaker.FRONT_CENTER.index)
        val rightHeavy = fullSpeakers.copy(speakerMask = rightOnlyMask)
        val rightProfile = AudioDspMath.computeSpatialDspProfile(rightHeavy)
        assertTrue(rightProfile.effectiveBassStrength < fullProfile.effectiveBassStrength)
        assertTrue(rightProfile.rightChannelGainsDb.average() > rightProfile.leftChannelGainsDb.average())
    }

    @Test
    fun studioDspProcessor_synthesizesNonZeroStereoAndProcessesEqAnd3DSound() {
        val sampleRate = 44100
        var energyL = 0.0
        var energyR = 0.0
        for (i in 0L until 2000L) {
            val (l, r) = StudioDspProcessor.synthesizeTestFrame(i, sampleRate)
            assertFalse(l.isNaN() || l.isInfinite())
            assertFalse(r.isNaN() || r.isInfinite())
            energyL += abs(l.toDouble())
            energyR += abs(r.toDouble())
        }
        assertTrue(energyL > 10.0)
        assertTrue(energyR > 10.0)

        // Bypass mode returns exact dry frame
        val bypassProc = StudioDspProcessor(sampleRate)
        val disabledCfg = AudioEffectConfig(enabled = false, bassBoost = 1f, virtualizer3D = 1f)
        val (bL, bR) = bypassProc.processFrame(0.25f, -0.15f, disabledCfg)
        assertEquals(0.25f, bL, 0.0001f)
        assertEquals(-0.15f, bR, 0.0001f)

        // Enabled EQ + Bass + 3D + Reverb modifies signal compared to flat unity
        val flatProc = StudioDspProcessor(sampleRate)
        val boostedProc = StudioDspProcessor(sampleRate)
        val flatCfg = AudioEffectConfig(
            enabled = true,
            bandCount = EqBandCount.TWENTY,
            bands20Db = List(20) { 0f },
            bassBoost = 0f,
            virtualizer3D = 0f,
            loudnessGain = 0f,
            reverbRoom = ReverbRoom.NONE,
            speakerMask = 0xFF
        )
        val boostedCfg = flatCfg.copy(
            bands20Db = List(20) { idx -> if (idx < 6) 10f else 4f },
            bassBoost = 0.9f,
            virtualizer3D = 0.95f,
            loudnessGain = 0.6f,
            reverbRoom = ReverbRoom.LARGE_HALL
        )

        var flatEnergy = 0.0
        var boostedEnergy = 0.0
        var maxStereoDelta = 0.0
        for (i in 0L until 1024L) {
            val (dryL, dryR) = StudioDspProcessor.synthesizeTestFrame(i, sampleRate)
            val (fL, fR) = flatProc.processFrame(dryL, dryR, flatCfg)
            val (eL, eR) = boostedProc.processFrame(dryL, dryR, boostedCfg)
            assertFalse(eL.isNaN() || eL.isInfinite())
            assertFalse(eR.isNaN() || eR.isInfinite())
            flatEnergy += abs(fL) + abs(fR)
            boostedEnergy += abs(eL) + abs(eR)
            maxStereoDelta = maxOf(maxStereoDelta, abs(eL - eR).toDouble())
        }
        assertTrue(boostedEnergy > flatEnergy * 1.1)
        assertTrue(maxStereoDelta > 0.05)

        // Muting all speakers (speakerMask = 0) strongly attenuates output
        val mutedProc = StudioDspProcessor(sampleRate)
        val mutedCfg = boostedCfg.copy(speakerMask = 0)
        var mutedEnergy = 0.0
        for (i in 0L until 1024L) {
            val (dryL, dryR) = StudioDspProcessor.synthesizeTestFrame(i, sampleRate)
            val (mL, mR) = mutedProc.processFrame(dryL, dryR, mutedCfg)
            mutedEnergy += abs(mL) + abs(mR)
        }
        assertTrue(mutedEnergy < flatEnergy * 0.25)

        // Verify hardware skip flags produce distinct output when bass/eq are skipped vs software-processed
        val swProc = StudioDspProcessor(sampleRate)
        val hwDelegatedProc = StudioDspProcessor(sampleRate)
        var swSample = 0f
        var hwSample = 0f
        for (i in 0L until 256L) {
            val (dryL, dryR) = StudioDspProcessor.synthesizeTestFrame(i, sampleRate)
            swSample = swProc.processFrame(dryL, dryR, boostedCfg).first
            hwSample = hwDelegatedProc.processFrame(
                dryL,
                dryR,
                boostedCfg,
                skipSoftwareEq = true,
                skipBassAndLoudness = true
            ).first
        }
        assertNotEquals(swSample, hwSample, 0.01f)
    }
}
