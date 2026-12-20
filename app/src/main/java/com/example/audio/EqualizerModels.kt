package com.example.audio

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt

const val MIN_EQ_DB = -15.0f
const val MAX_EQ_DB = 15.0f
const val DEFAULT_SPEAKER_MASK = 0xFF

fun clampEqDb(db: Float): Float =
    if (db.isNaN() || db.isInfinite()) 0f else db.coerceIn(MIN_EQ_DB, MAX_EQ_DB)

fun clampEffectUnit(value: Float): Float =
    if (value.isNaN() || value.isInfinite()) 0f else value.coerceIn(0f, 1f)

enum class EqBandCount(
    val count: Int,
    val shortLabel: String,
    val title: String,
    val frequenciesHz: List<Int>,
    val frequencyLabels: List<String>
) {
    EIGHT(
        count = 8,
        shortLabel = "8",
        title = "8-Band",
        frequenciesHz = listOf(60, 100, 230, 500, 1100, 2400, 5400, 12000),
        frequencyLabels = listOf("60", "100", "230", "500", "1.1K", "2.4K", "5.4K", "12K")
    ),
    SIXTEEN(
        count = 16,
        shortLabel = "16",
        title = "16-Band",
        frequenciesHz = listOf(
            31, 60, 100, 160, 230, 350, 500, 750,
            1100, 1600, 2400, 3600, 5400, 8000, 12000, 16000
        ),
        frequencyLabels = listOf(
            "31", "60", "100", "160", "230", "350", "500", "750",
            "1.1K", "1.6K", "2.4K", "3.6K", "5.4K", "8K", "12K", "16K"
        )
    ),
    TWENTY(
        count = 20,
        shortLabel = "20",
        title = "20-Band",
        frequenciesHz = listOf(
            31, 45, 62, 85, 125, 175, 250, 350, 500, 700,
            1000, 1400, 2000, 2800, 4000, 5600, 8000, 11000, 14000, 16000
        ),
        frequencyLabels = listOf(
            "31", "45", "62", "85", "125", "175", "250", "350", "500", "700",
            "1K", "1.4K", "2K", "2.8K", "4K", "5.6K", "8K", "11K", "14K", "16K"
        )
    );

    companion object {
        fun fromCount(count: Int): EqBandCount = when {
            count <= 8 -> EIGHT
            count <= 16 -> SIXTEEN
            else -> TWENTY
        }
    }
}

enum class SurroundSpeaker(
    val index: Int,
    val label: String,
    val shortLabel: String,
    val angleDegrees: Float,
    val ringRadiusRatio: Float,
    val panBias: Float,
    val frontBackBias: Float,
    val isSubwoofer: Boolean = false
) {
    FRONT_CENTER(
        index = 0,
        label = "Front Center",
        shortLabel = "FC",
        angleDegrees = -90f,
        ringRadiusRatio = 0.78f,
        panBias = 0f,
        frontBackBias = 1.0f
    ),
    FRONT_RIGHT(
        index = 1,
        label = "Front Right",
        shortLabel = "FR",
        angleDegrees = -42f,
        ringRadiusRatio = 0.86f,
        panBias = 0.78f,
        frontBackBias = 0.75f
    ),
    RIGHT_SURROUND(
        index = 2,
        label = "Right Surround",
        shortLabel = "RS",
        angleDegrees = 12f,
        ringRadiusRatio = 0.74f,
        panBias = 1.0f,
        frontBackBias = -0.15f
    ),
    REAR_RIGHT(
        index = 3,
        label = "Rear Right",
        shortLabel = "RR",
        angleDegrees = 52f,
        ringRadiusRatio = 0.86f,
        panBias = 0.82f,
        frontBackBias = -0.8f
    ),
    SUBWOOFER_LFE(
        index = 4,
        label = "Sub / Rear LFE",
        shortLabel = "SUB",
        angleDegrees = 102f,
        ringRadiusRatio = 0.88f,
        panBias = 0f,
        frontBackBias = -1.0f,
        isSubwoofer = true
    ),
    REAR_LEFT(
        index = 5,
        label = "Rear Left",
        shortLabel = "RL",
        angleDegrees = 148f,
        ringRadiusRatio = 0.86f,
        panBias = -0.82f,
        frontBackBias = -0.8f
    ),
    LEFT_SURROUND(
        index = 6,
        label = "Left Surround",
        shortLabel = "LS",
        angleDegrees = -168f,
        ringRadiusRatio = 0.74f,
        panBias = -1.0f,
        frontBackBias = -0.15f
    ),
    FRONT_LEFT(
        index = 7,
        label = "Front Left",
        shortLabel = "FL",
        angleDegrees = -132f,
        ringRadiusRatio = 0.86f,
        panBias = -0.78f,
        frontBackBias = 0.75f
    );

    fun isEnabledIn(mask: Int): Boolean = ((mask shr index) and 1) == 1
}

enum class ReverbRoom(val presetId: Short, val label: String) {
    NONE(0, "Off"),
    SMALL_ROOM(1, "Small Room"),
    MEDIUM_ROOM(2, "Studio Room"),
    LARGE_ROOM(3, "3D Cinema"),
    MEDIUM_HALL(4, "Concert Hall"),
    LARGE_HALL(5, "Live Arena"),
    PLATE(6, "Vocal Plate")
}

data class EqPreset(
    val id: String,
    val name: String,
    val category: String,
    val bands20Db: List<Float>,
    val bassBoost: Float = 0.25f,
    val virtualizer3D: Float = 0.35f,
    val loudnessGain: Float = 0.15f,
    val reverbRoom: ReverbRoom = ReverbRoom.NONE,
    val speakerMask: Int = DEFAULT_SPEAKER_MASK,
    val isUserSaved: Boolean = false
)

data class AudioEffectConfig(
    val enabled: Boolean = false,
    val bandCount: EqBandCount = EqBandCount.SIXTEEN,
    val presetId: String = "3d_cinema",
    val bands20Db: List<Float> = BUILT_IN_EQ_PRESETS.first { it.id == "3d_cinema" }.bands20Db,
    val bassBoost: Float = 0.35f,
    val virtualizer3D: Float = 0.55f,
    val loudnessGain: Float = 0.20f,
    val reverbRoom: ReverbRoom = ReverbRoom.NONE,
    val speakerMask: Int = DEFAULT_SPEAKER_MASK,
    val speakerRotationDeg: Float = 0f,
    val customPresets: List<EqPreset> = emptyList()
) {
    fun displayedBandGains(): List<Float> = AudioDspMath.extractBandsForMode(bands20Db, bandCount)

    fun activeSpeakerCount(): Int = SurroundSpeaker.entries.count { it.isEnabledIn(speakerMask) }
}

data class SpatialDspProfile(
    val centerChannelGainsDb: List<Float>,
    val leftChannelGainsDb: List<Float>,
    val rightChannelGainsDb: List<Float>,
    val effectiveBassStrength: Int,
    val effectiveVirtualizerStrength: Int,
    val effectiveLoudnessMb: Int,
    val effectiveReverbPreset: Short
)

data class AudioDspStatus(
    val isAttached: Boolean = false,
    val backendLabel: String = "Standby",
    val activeSessionsCount: Int = 0,
    val hardwareBandCount: Int = 16,
    val webAudioHookedCount: Int = 0,
    val lastError: String? = null
)

val BUILT_IN_EQ_PRESETS: List<EqPreset> = listOf(
    EqPreset(
        id = "flat",
        name = "Flat Reference",
        category = "Reference",
        bands20Db = List(20) { 0f },
        bassBoost = 0.0f,
        virtualizer3D = 0.0f,
        loudnessGain = 0.0f
    ),
    EqPreset(
        id = "3d_cinema",
        name = "3D Cinema",
        category = "3D Sound",
        bands20Db = listOf(3.8f, 4.4f, 4.0f, 3.0f, 1.8f, 0.8f, -0.5f, -1.6f, -1.2f, 0.4f, 1.8f, 2.8f, 3.5f, 4.2f, 4.6f, 4.0f, 3.2f, 2.8f, 2.5f, 2.2f),
        bassBoost = 0.45f,
        virtualizer3D = 0.72f,
        loudnessGain = 0.25f,
        reverbRoom = ReverbRoom.LARGE_ROOM
    ),
    EqPreset(
        id = "3d_concert",
        name = "3D Concert Hall",
        category = "3D Sound",
        bands20Db = listOf(3.2f, 3.6f, 3.2f, 2.4f, 1.5f, 0.5f, 0.0f, -0.6f, -0.8f, 0.2f, 1.2f, 2.2f, 3.0f, 3.8f, 4.2f, 4.5f, 4.2f, 3.6f, 3.0f, 2.6f),
        bassBoost = 0.35f,
        virtualizer3D = 0.85f,
        loudnessGain = 0.22f,
        reverbRoom = ReverbRoom.MEDIUM_HALL
    ),
    EqPreset(
        id = "3d_arena",
        name = "3D Live Arena",
        category = "3D Sound",
        bands20Db = listOf(4.5f, 5.2f, 4.8f, 3.6f, 2.2f, 0.9f, -0.4f, -1.4f, -1.0f, 0.5f, 2.0f, 3.4f, 4.4f, 5.0f, 5.2f, 4.8f, 4.4f, 3.8f, 3.4f, 3.0f),
        bassBoost = 0.55f,
        virtualizer3D = 0.90f,
        loudnessGain = 0.30f,
        reverbRoom = ReverbRoom.LARGE_HALL
    ),
    EqPreset(
        id = "bass_boost",
        name = "Bass Boost",
        category = "Bass",
        bands20Db = listOf(6.8f, 7.4f, 7.0f, 6.0f, 4.8f, 3.4f, 2.0f, 0.8f, 0.0f, -0.4f, 0.0f, 0.5f, 1.0f, 1.4f, 1.8f, 2.0f, 1.8f, 1.4f, 1.0f, 0.8f),
        bassBoost = 0.68f,
        virtualizer3D = 0.35f,
        loudnessGain = 0.22f
    ),
    EqPreset(
        id = "super_bass",
        name = "Super Bass",
        category = "Bass",
        bands20Db = listOf(10.5f, 11.2f, 10.8f, 9.4f, 7.5f, 5.2f, 3.0f, 1.2f, 0.0f, -1.0f, -0.6f, 0.2f, 1.2f, 2.0f, 2.5f, 2.8f, 2.4f, 1.8f, 1.2f, 1.0f),
        bassBoost = 0.90f,
        virtualizer3D = 0.40f,
        loudnessGain = 0.30f
    ),
    EqPreset(
        id = "deep_sub",
        name = "Deep Sub 31Hz",
        category = "Bass",
        bands20Db = listOf(12.0f, 11.0f, 9.5f, 7.2f, 4.5f, 2.2f, 0.6f, 0.0f, -0.5f, -0.4f, 0.0f, 0.6f, 1.2f, 1.6f, 2.0f, 2.2f, 2.0f, 1.6f, 1.2f, 0.8f),
        bassBoost = 0.95f,
        virtualizer3D = 0.45f,
        loudnessGain = 0.28f
    ),
    EqPreset(
        id = "punchy_kick",
        name = "Punchy Kick",
        category = "Bass",
        bands20Db = listOf(3.5f, 5.2f, 7.0f, 7.8f, 6.2f, 3.8f, 1.6f, 0.2f, -0.8f, -0.5f, 0.8f, 2.2f, 3.4f, 4.2f, 3.8f, 2.8f, 2.0f, 1.5f, 1.0f, 0.8f),
        bassBoost = 0.62f,
        virtualizer3D = 0.38f,
        loudnessGain = 0.20f
    ),
    EqPreset(
        id = "treble_sparkle",
        name = "Treble Sparkle",
        category = "Clarity",
        bands20Db = listOf(-1.0f, -0.8f, -0.4f, 0.0f, 0.2f, 0.4f, 0.6f, 0.8f, 1.0f, 1.6f, 2.4f, 3.4f, 4.6f, 5.8f, 6.8f, 7.6f, 8.0f, 7.6f, 6.8f, 6.0f),
        bassBoost = 0.10f,
        virtualizer3D = 0.45f,
        loudnessGain = 0.15f
    ),
    EqPreset(
        id = "vocal_clarity",
        name = "Crystal Vocal",
        category = "Clarity",
        bands20Db = listOf(-3.2f, -2.8f, -2.2f, -1.6f, -0.8f, 0.2f, 1.4f, 2.8f, 4.2f, 5.2f, 5.8f, 5.4f, 4.6f, 3.6f, 2.6f, 1.8f, 1.2f, 0.8f, 0.4f, 0.0f),
        bassBoost = 0.05f,
        virtualizer3D = 0.25f,
        loudnessGain = 0.20f,
        reverbRoom = ReverbRoom.PLATE
    ),
    EqPreset(
        id = "podcast_voice",
        name = "Podcast & Voice",
        category = "Clarity",
        bands20Db = listOf(-5.0f, -4.4f, -3.5f, -2.4f, -1.2f, 0.4f, 1.8f, 3.0f, 4.0f, 4.6f, 4.8f, 4.4f, 3.6f, 2.8f, 1.8f, 1.0f, 0.4f, -0.2f, -0.6f, -1.0f),
        bassBoost = 0.0f,
        virtualizer3D = 0.10f,
        loudnessGain = 0.35f
    ),
    EqPreset(
        id = "pop",
        name = "Pop Hit",
        category = "Genres",
        bands20Db = listOf(2.4f, 3.0f, 3.2f, 2.8f, 1.8f, 0.8f, 0.0f, -0.6f, -0.4f, 0.8f, 2.2f, 3.4f, 4.2f, 4.0f, 3.4f, 2.8f, 2.4f, 2.0f, 1.8f, 1.5f),
        bassBoost = 0.32f,
        virtualizer3D = 0.42f,
        loudnessGain = 0.20f
    ),
    EqPreset(
        id = "rock",
        name = "Arena Rock",
        category = "Genres",
        bands20Db = listOf(4.6f, 5.0f, 4.8f, 4.0f, 2.8f, 1.2f, -0.4f, -1.6f, -1.8f, -0.6f, 1.0f, 2.4f, 3.6f, 4.6f, 5.2f, 5.4f, 5.0f, 4.4f, 3.8f, 3.2f),
        bassBoost = 0.42f,
        virtualizer3D = 0.48f,
        loudnessGain = 0.22f
    ),
    EqPreset(
        id = "hiphop",
        name = "Hip-Hop & Trap",
        category = "Genres",
        bands20Db = listOf(8.2f, 8.6f, 7.8f, 6.2f, 4.4f, 2.2f, 0.6f, -0.6f, -1.0f, -0.2f, 1.0f, 2.0f, 2.8f, 3.6f, 4.2f, 4.4f, 3.8f, 3.0f, 2.2f, 1.6f),
        bassBoost = 0.78f,
        virtualizer3D = 0.44f,
        loudnessGain = 0.26f
    ),
    EqPreset(
        id = "edm",
        name = "EDM Festival",
        category = "Genres",
        bands20Db = listOf(7.4f, 8.0f, 7.6f, 6.4f, 4.6f, 2.4f, 0.4f, -1.2f, -1.6f, -0.6f, 1.2f, 2.8f, 4.4f, 5.6f, 6.2f, 6.4f, 5.8f, 5.0f, 4.2f, 3.6f),
        bassBoost = 0.72f,
        virtualizer3D = 0.68f,
        loudnessGain = 0.28f
    ),
    EqPreset(
        id = "electronic",
        name = "Electronic",
        category = "Genres",
        bands20Db = listOf(5.4f, 6.0f, 5.8f, 4.8f, 3.2f, 1.6f, 0.0f, -1.0f, -0.8f, 0.4f, 1.8f, 3.0f, 4.0f, 4.8f, 5.2f, 5.0f, 4.4f, 3.8f, 3.2f, 2.8f),
        bassBoost = 0.55f,
        virtualizer3D = 0.60f,
        loudnessGain = 0.22f
    ),
    EqPreset(
        id = "dance",
        name = "Dance Club",
        category = "Genres",
        bands20Db = listOf(5.8f, 6.4f, 6.2f, 5.0f, 3.6f, 2.0f, 0.6f, 0.0f, -0.4f, 0.6f, 1.8f, 2.8f, 3.8f, 4.6f, 5.0f, 4.8f, 4.2f, 3.4f, 2.8f, 2.2f),
        bassBoost = 0.60f,
        virtualizer3D = 0.56f,
        loudnessGain = 0.24f,
        reverbRoom = ReverbRoom.SMALL_ROOM
    ),
    EqPreset(
        id = "club",
        name = "Night Club",
        category = "Genres",
        bands20Db = listOf(6.2f, 6.8f, 6.4f, 5.2f, 3.6f, 1.8f, 0.4f, -0.4f, 0.4f, 1.6f, 2.6f, 3.4f, 3.8f, 3.6f, 3.2f, 2.8f, 2.4f, 2.0f, 1.6f, 1.2f),
        bassBoost = 0.66f,
        virtualizer3D = 0.62f,
        loudnessGain = 0.26f,
        reverbRoom = ReverbRoom.MEDIUM_ROOM
    ),
    EqPreset(
        id = "jazz",
        name = "Warm Jazz",
        category = "Genres",
        bands20Db = listOf(2.8f, 3.2f, 3.0f, 2.4f, 1.6f, 0.8f, 0.4f, 0.8f, 1.6f, 2.2f, 2.4f, 2.0f, 1.6f, 2.0f, 2.8f, 3.4f, 3.2f, 2.6f, 2.0f, 1.6f),
        bassBoost = 0.25f,
        virtualizer3D = 0.50f,
        loudnessGain = 0.14f,
        reverbRoom = ReverbRoom.SMALL_ROOM
    ),
    EqPreset(
        id = "classical",
        name = "Symphony Classical",
        category = "Genres",
        bands20Db = listOf(3.0f, 3.4f, 3.0f, 2.2f, 1.2f, 0.4f, 0.0f, -0.4f, -0.2f, 0.4f, 1.2f, 2.0f, 2.8f, 3.4f, 4.0f, 4.4f, 4.6f, 4.2f, 3.6f, 3.0f),
        bassBoost = 0.18f,
        virtualizer3D = 0.72f,
        loudnessGain = 0.12f,
        reverbRoom = ReverbRoom.MEDIUM_HALL
    ),
    EqPreset(
        id = "acoustic",
        name = "Acoustic Studio",
        category = "Genres",
        bands20Db = listOf(2.2f, 2.8f, 3.0f, 2.6f, 1.8f, 1.2f, 1.0f, 1.2f, 1.6f, 2.0f, 2.4f, 2.8f, 3.2f, 3.4f, 3.2f, 2.8f, 2.4f, 2.0f, 1.6f, 1.2f),
        bassBoost = 0.18f,
        virtualizer3D = 0.36f,
        loudnessGain = 0.14f
    ),
    EqPreset(
        id = "rnb",
        name = "R&B / Soul",
        category = "Genres",
        bands20Db = listOf(5.2f, 5.8f, 5.4f, 4.4f, 3.0f, 1.4f, 0.2f, -0.4f, 0.4f, 1.4f, 2.4f, 2.8f, 2.6f, 2.2f, 2.4f, 2.8f, 3.0f, 2.6f, 2.2f, 1.8f),
        bassBoost = 0.56f,
        virtualizer3D = 0.44f,
        loudnessGain = 0.20f
    ),
    EqPreset(
        id = "metal",
        name = "Heavy Metal",
        category = "Genres",
        bands20Db = listOf(4.2f, 4.8f, 4.6f, 3.8f, 2.4f, 0.8f, -1.2f, -2.8f, -3.4f, -2.4f, -0.6f, 1.4f, 3.2f, 4.8f, 5.8f, 6.2f, 5.6f, 4.6f, 3.8f, 3.0f),
        bassBoost = 0.45f,
        virtualizer3D = 0.40f,
        loudnessGain = 0.24f
    ),
    EqPreset(
        id = "indie",
        name = "Indie / Alt",
        category = "Genres",
        bands20Db = listOf(1.8f, 2.4f, 2.6f, 2.2f, 1.4f, 0.6f, -0.2f, -0.6f, 0.2f, 1.2f, 2.4f, 3.2f, 3.6f, 3.2f, 2.6f, 2.2f, 1.8f, 1.4f, 1.0f, 0.8f),
        bassBoost = 0.22f,
        virtualizer3D = 0.42f,
        loudnessGain = 0.16f
    ),
    EqPreset(
        id = "latin",
        name = "Latin Groove",
        category = "Genres",
        bands20Db = listOf(4.4f, 4.8f, 4.4f, 3.4f, 2.0f, 0.8f, 0.0f, -0.6f, 0.2f, 1.4f, 2.6f, 3.4f, 4.0f, 4.4f, 4.6f, 4.4f, 3.8f, 3.2f, 2.6f, 2.0f),
        bassBoost = 0.48f,
        virtualizer3D = 0.50f,
        loudnessGain = 0.20f
    ),
    EqPreset(
        id = "lounge",
        name = "Chill Lounge",
        category = "Genres",
        bands20Db = listOf(3.8f, 4.2f, 3.8f, 3.0f, 2.0f, 1.0f, 0.4f, 0.0f, -0.4f, 0.2f, 1.0f, 1.6f, 2.0f, 2.4f, 2.6f, 2.4f, 2.0f, 1.6f, 1.2f, 0.8f),
        bassBoost = 0.36f,
        virtualizer3D = 0.58f,
        loudnessGain = 0.12f,
        reverbRoom = ReverbRoom.SMALL_ROOM
    ),
    EqPreset(
        id = "piano",
        name = "Grand Piano",
        category = "Instruments",
        bands20Db = listOf(1.2f, 1.8f, 2.2f, 2.4f, 2.0f, 1.4f, 0.8f, 0.4f, 0.8f, 1.6f, 2.4f, 3.0f, 3.4f, 3.2f, 2.8f, 2.4f, 2.0f, 1.6f, 1.2f, 0.8f),
        bassBoost = 0.15f,
        virtualizer3D = 0.45f,
        loudnessGain = 0.12f,
        reverbRoom = ReverbRoom.MEDIUM_HALL
    ),
    EqPreset(
        id = "folk",
        name = "Folk & Strings",
        category = "Genres",
        bands20Db = listOf(0.8f, 1.4f, 1.8f, 2.0f, 1.6f, 1.0f, 0.6f, 0.8f, 1.4f, 2.0f, 2.6f, 3.0f, 3.4f, 3.2f, 2.6f, 2.0f, 1.6f, 1.2f, 0.8f, 0.6f),
        bassBoost = 0.14f,
        virtualizer3D = 0.32f,
        loudnessGain = 0.12f
    ),
    EqPreset(
        id = "gaming",
        name = "Gaming 3D Footsteps",
        category = "Utility",
        bands20Db = listOf(3.0f, 3.6f, 3.2f, 2.2f, 0.8f, -0.8f, -1.6f, -1.2f, 0.2f, 1.8f, 3.4f, 4.8f, 5.8f, 6.2f, 5.6f, 4.6f, 3.8f, 3.0f, 2.2f, 1.6f),
        bassBoost = 0.38f,
        virtualizer3D = 0.92f,
        loudnessGain = 0.30f
    ),
    EqPreset(
        id = "night_mode",
        name = "Late Night Gentle",
        category = "Utility",
        bands20Db = listOf(-4.5f, -3.8f, -2.8f, -1.6f, -0.4f, 0.6f, 1.4f, 2.0f, 2.6f, 3.0f, 3.2f, 3.0f, 2.4f, 1.8f, 1.0f, 0.2f, -0.6f, -1.4f, -2.2f, -3.0f),
        bassBoost = 0.0f,
        virtualizer3D = 0.20f,
        loudnessGain = 0.40f
    )
)

object AudioDspMath {

    fun allPresets(customPresets: List<EqPreset>): List<EqPreset> =
        BUILT_IN_EQ_PRESETS + customPresets

    fun findPresetById(id: String, customPresets: List<EqPreset>): EqPreset? =
        BUILT_IN_EQ_PRESETS.firstOrNull { it.id == id }
            ?: customPresets.firstOrNull { it.id == id }

    fun normalizeBands20(raw: List<Float>): List<Float> =
        List(20) { idx -> clampEqDb(raw.getOrElse(idx) { 0f }) }

    fun extractBandsForMode(bands20Db: List<Float>, mode: EqBandCount): List<Float> {
        val canonical = normalizeBands20(bands20Db)
        if (mode == EqBandCount.TWENTY) return canonical
        return resampleCurveForFrequencies(
            sourceFreqsHz = EqBandCount.TWENTY.frequenciesHz,
            sourceGainsDb = canonical,
            targetFreqsHz = mode.frequenciesHz
        )
    }

    /**
     * Updates the edited band in the active [mode] grid and propagates a smooth localized curve
     * onto the canonical 20-band representation so switching 8 <-> 16 <-> 20 preserves fidelity.
     */
    fun applyBandEditTo20Curve(
        current20Db: List<Float>,
        mode: EqBandCount,
        bandIndex: Int,
        newDb: Float
    ): List<Float> {
        val canonical = normalizeBands20(current20Db)
        val clamped = clampEqDb(newDb)
        if (bandIndex !in 0 until mode.count) return canonical
        if (mode == EqBandCount.TWENTY) {
            return canonical.toMutableList().apply { this[bandIndex] = clamped }
        }
        val freqs20 = EqBandCount.TWENTY.frequenciesHz
        val modeFreqs = mode.frequenciesHz
        val targetLog = ln(modeFreqs[bandIndex].toDouble())
        val prevSpan = if (bandIndex > 0) targetLog - ln(modeFreqs[bandIndex - 1].toDouble()) else 0.7
        val nextSpan = if (bandIndex < modeFreqs.lastIndex) ln(modeFreqs[bandIndex + 1].toDouble()) - targetLog else 0.7
        val halfSpan = minOf(prevSpan, nextSpan).coerceAtLeast(0.25)

        val weights = List(20) { i20 ->
            val fLog = ln(freqs20[i20].toDouble())
            val dist = abs(fLog - targetLog)
            if (dist < halfSpan) {
                (0.5 * (1.0 + cos((dist / halfSpan) * PI))).toFloat()
            } else {
                0f
            }
        }.toMutableList()

        // Ensure the bracketing 20-band bins carry full weight so +/-15dB never loses headroom
        val lo20 = freqs20.indexOfLast { it <= modeFreqs[bandIndex] }.coerceAtLeast(0)
        val hi20 = freqs20.indexOfFirst { it >= modeFreqs[bandIndex] }.let { if (it == -1) 19 else it }
        weights[lo20] = 1.0f
        weights[hi20] = 1.0f

        val currentDisplayed = extractBandsForMode(canonical, mode)[bandIndex]
        val delta = clamped - currentDisplayed
        val unitResponse = extractBandsForMode(weights, mode)[bandIndex].coerceAtLeast(0.05f)
        val scale = delta / unitResponse

        return List(20) { i20 ->
            clampEqDb(canonical[i20] + weights[i20] * scale)
        }
    }

    /**
     * Interpolates a frequency/gain curve in log-frequency space onto any target center frequencies
     * (used both for 8/16/20 conversions and mapping onto Android 5-band fallback Equalizer).
     */
    fun resampleCurveForFrequencies(
        sourceFreqsHz: List<Int>,
        sourceGainsDb: List<Float>,
        targetFreqsHz: List<Int>
    ): List<Float> {
        if (sourceFreqsHz.isEmpty() || sourceGainsDb.isEmpty() || targetFreqsHz.isEmpty()) {
            return targetFreqsHz.map { 0f }
        }
        val srcCount = minOf(sourceFreqsHz.size, sourceGainsDb.size)
        val srcLogs = DoubleArray(srcCount) { i ->
            ln(sourceFreqsHz[i].coerceAtLeast(10).toDouble())
        }
        return targetFreqsHz.map { targetHz ->
            val targetLog = ln(targetHz.coerceAtLeast(10).toDouble())
            when {
                srcCount == 1 -> clampEqDb(sourceGainsDb[0])
                targetLog <= srcLogs.first() -> clampEqDb(sourceGainsDb.first())
                targetLog >= srcLogs.last() -> clampEqDb(sourceGainsDb[srcCount - 1])
                else -> {
                    var hi = 1
                    while (hi < srcCount && srcLogs[hi] < targetLog) hi++
                    val lo = (hi - 1).coerceAtLeast(0)
                    val span = (srcLogs[hi] - srcLogs[lo]).coerceAtLeast(1e-6)
                    val t = ((targetLog - srcLogs[lo]) / span).toFloat().coerceIn(0f, 1f)
                    val smoothT = ((1.0 - cos(t * PI)) * 0.5).toFloat()
                    clampEqDb(sourceGainsDb[lo] * (1f - smoothT) + sourceGainsDb[hi] * smoothT)
                }
            }
        }
    }

    fun toggleSpeakerMask(mask: Int, speaker: SurroundSpeaker): Int {
        val bit = 1 shl speaker.index
        return (mask and 0xFF) xor bit
    }

    fun computeSpatialDspProfile(config: AudioEffectConfig): SpatialDspProfile {
        val activeGains = extractBandsForMode(config.bands20Db, config.bandCount)
        val enabledSpeakers = SurroundSpeaker.entries.filter { it.isEnabledIn(config.speakerMask) }
        val activeCount = enabledSpeakers.size

        if (activeCount == 0) {
            return SpatialDspProfile(
                centerChannelGainsDb = activeGains.map { (it - 3.5f).coerceAtLeast(MIN_EQ_DB) },
                leftChannelGainsDb = activeGains.map { (it - 3.5f).coerceAtLeast(MIN_EQ_DB) },
                rightChannelGainsDb = activeGains.map { (it - 3.5f).coerceAtLeast(MIN_EQ_DB) },
                effectiveBassStrength = 0,
                effectiveVirtualizerStrength = 0,
                effectiveLoudnessMb = 0,
                effectiveReverbPreset = ReverbRoom.NONE.presetId
            )
        }

        val leftWeightSum = enabledSpeakers.filter { it.panBias < -0.1f }.sumOf { abs(it.panBias).toDouble() }.toFloat()
        val rightWeightSum = enabledSpeakers.filter { it.panBias > 0.1f }.sumOf { abs(it.panBias).toDouble() }.toFloat()
        val centerOn = SurroundSpeaker.FRONT_CENTER.isEnabledIn(config.speakerMask)
        val subOn = SurroundSpeaker.SUBWOOFER_LFE.isEnabledIn(config.speakerMask)
        val rearCount = enabledSpeakers.count { it.frontBackBias < -0.1f }

        // Differential L/R balance based on left/right speaker bank toggling (subtle acoustic staging)
        val maxSideWeight = 2.6f
        val leftLevelBiasDb = ((leftWeightSum - rightWeightSum) / maxSideWeight).coerceIn(-1f, 1f) * 3.8f +
            if (leftWeightSum <= 0.01f) -6.0f else 0f
        val rightLevelBiasDb = ((rightWeightSum - leftWeightSum) / maxSideWeight).coerceIn(-1f, 1f) * 3.8f +
            if (rightWeightSum <= 0.01f) -6.0f else 0f

        val freqs = config.bandCount.frequenciesHz
        val leftChannel = activeGains.mapIndexed { idx, baseDb ->
            val hz = freqs[idx]
            val subAdj = when {
                hz <= 125 && subOn -> 1.4f
                hz <= 125 && !subOn -> -2.2f
                else -> 0f
            }
            val vocalAdj = when {
                hz in 400..3600 && centerOn -> 0.8f
                hz in 400..3600 && !centerOn -> -1.4f
                else -> 0f
            }
            val airAdj = if (hz >= 4000 && rearCount > 0) (rearCount / 3f) * 1.1f else 0f
            clampEqDb(baseDb + leftLevelBiasDb + subAdj + vocalAdj + airAdj)
        }

        val rightChannel = activeGains.mapIndexed { idx, baseDb ->
            val hz = freqs[idx]
            val subAdj = when {
                hz <= 125 && subOn -> 1.4f
                hz <= 125 && !subOn -> -2.2f
                else -> 0f
            }
            val vocalAdj = when {
                hz in 400..3600 && centerOn -> 0.8f
                hz in 400..3600 && !centerOn -> -1.4f
                else -> 0f
            }
            val airAdj = if (hz >= 4000 && rearCount > 0) (rearCount / 3f) * 1.1f else 0f
            clampEqDb(baseDb + rightLevelBiasDb + subAdj + vocalAdj + airAdj)
        }

        val bassUnit = clampEffectUnit(config.bassBoost) * (if (subOn) 1.0f else 0.35f)
        val surroundEngagement = (activeCount / 8f).coerceIn(0.15f, 1f) *
            ((rearCount + if (centerOn) 1 else 0).coerceAtLeast(1) / 4f).coerceIn(0.4f, 1f)
        val virtUnit = clampEffectUnit(config.virtualizer3D) * surroundEngagement
        val loudMb = (clampEffectUnit(config.loudnessGain) * 1100f * (if (centerOn) 1.0f else 0.72f)).roundToInt()

        return SpatialDspProfile(
            centerChannelGainsDb = activeGains,
            leftChannelGainsDb = leftChannel,
            rightChannelGainsDb = rightChannel,
            effectiveBassStrength = (bassUnit * 1000f).roundToInt().coerceIn(0, 1000),
            effectiveVirtualizerStrength = (virtUnit * 1000f).roundToInt().coerceIn(0, 1000),
            effectiveLoudnessMb = loudMb.coerceIn(0, 1200),
            effectiveReverbPreset = config.reverbRoom.presetId
        )
    }

    fun formatDb(db: Float): String {
        val rounded = (clampEqDb(db) * 10f).roundToInt() / 10f
        val prefix = if (rounded > 0f) "+" else ""
        return "$prefix${String.format(Locale.US, "%.1f", rounded)}dB"
    }

    fun encodeBandsCsv(bands: List<Float>): String =
        normalizeBands20(bands).joinToString(",") {
            String.format(Locale.US, "%.2f", it)
        }

    fun decodeBandsCsv(csv: String?): List<Float> {
        if (csv.isNullOrBlank()) return List(20) { 0f }
        val parts = csv.split(',').mapNotNull { it.trim().toFloatOrNull() }
        return if (parts.isEmpty()) List(20) { 0f } else normalizeBands20(parts)
    }

    fun encodeUserPresets(presets: List<EqPreset>): String {
        return presets.joinToString("\n") { p ->
            val cleanName = p.name.replace("|", " ").replace("\n", " ").trim().ifBlank { "Custom" }
            val cleanId = p.id.replace("|", "_").replace("\n", "_")
            listOf(
                cleanId,
                cleanName,
                encodeBandsCsv(p.bands20Db),
                String.format(Locale.US, "%.3f", clampEffectUnit(p.bassBoost)),
                String.format(Locale.US, "%.3f", clampEffectUnit(p.virtualizer3D)),
                String.format(Locale.US, "%.3f", clampEffectUnit(p.loudnessGain)),
                p.reverbRoom.name,
                p.speakerMask.toString()
            ).joinToString("|")
        }
    }

    fun decodeUserPresets(raw: String?): List<EqPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val parts = trimmed.split('|')
            if (parts.size < 3) return@mapNotNull null
            val id = parts[0].trim().ifBlank { "user_${trimmed.hashCode()}" }
            val name = parts[1].trim().ifBlank { "Custom" }
            val bands = decodeBandsCsv(parts[2])
            val bass = clampEffectUnit(parts.getOrNull(3)?.toFloatOrNull() ?: 0.25f)
            val virt = clampEffectUnit(parts.getOrNull(4)?.toFloatOrNull() ?: 0.35f)
            val loud = clampEffectUnit(parts.getOrNull(5)?.toFloatOrNull() ?: 0.15f)
            val reverb = parts.getOrNull(6)?.let { r ->
                runCatching { ReverbRoom.valueOf(r) }.getOrNull()
            } ?: ReverbRoom.NONE
            val mask = (parts.getOrNull(7)?.toIntOrNull() ?: DEFAULT_SPEAKER_MASK) and 0xFF
            EqPreset(
                id = id,
                name = name,
                category = "Saved",
                bands20Db = bands,
                bassBoost = bass,
                virtualizer3D = virt,
                loudnessGain = loud,
                reverbRoom = reverb,
                speakerMask = mask,
                isUserSaved = true
            )
        }
    }
}
