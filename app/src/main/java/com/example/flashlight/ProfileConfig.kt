package com.example.flashlight

enum class TruniteStartup(val flagValue: Int) {
    LOW(0), MED(1), HI(2),
}

internal const val VOLTMETER_ACTION = 15
internal val TRUNITE_HIDDEN_ACTIONS = setOf(1, 2, 9)

/** A profile uses named fields. Only the persistence and optical codecs use legacy positions. */
data class ProfileConfig(
    val index: Int,
    val buttonActions: List<Int>,
    val beaconEnabled: Boolean,
    val backlightEnabled: Boolean,
    val discreteAdjustment: Boolean,
    val memoryEnabled: Boolean,
    val additionalLevel: Int,
    val startupLevel: Int,
    val truniteEnabled: Boolean = false,
    val truniteStartup: TruniteStartup = TruniteStartup.LOW,
    val truniteMed: Int = 82,
    val truniteHi: Int = 101,
    val truniteTurbo5a: Boolean = false,
    val truniteMoonlight3ma: Boolean = false,
) {
    init {
        require(index in 0..3)
        require(buttonActions.size == 9 && buttonActions.all { it in 0..VOLTMETER_ACTION })
        require(additionalLevel in LevelCurrent.MIN_LEVEL..LevelCurrent.MAX_LEVEL)
        require(startupLevel in LevelCurrent.MIN_LEVEL..LevelCurrent.MAX_LEVEL)
        require(truniteMed in LevelCurrent.MIN_LEVEL..LevelCurrent.MAX_LEVEL)
        require(truniteHi in LevelCurrent.MIN_LEVEL..LevelCurrent.MAX_LEVEL)
    }

    fun toLegacyValues(): IntArray = intArrayOf(
        index,
        *buttonActions.toIntArray(),
        if (beaconEnabled) 1 else 0,
        if (backlightEnabled) 1 else 0,
        if (discreteAdjustment) 1 else 0,
        if (memoryEnabled) 1 else 0,
        additionalLevel,
        startupLevel,
    )

    fun toStoredValues(): IntArray {
        val legacy = toLegacyValues()
        if (!truniteEnabled && truniteStartup == TruniteStartup.LOW && truniteMed == 82 && truniteHi == 101 &&
            !truniteTurbo5a && !truniteMoonlight3ma) {
            return legacy
        }
        return legacy + intArrayOf(
            if (truniteEnabled) 1 else 0,
            truniteStartup.flagValue,
            truniteMed,
            truniteHi,
            if (truniteTurbo5a) 1 else 0,
            if (truniteMoonlight3ma) 1 else 0,
        )
    }

    val hasValidTruniteLevels: Boolean get() = truniteMed in 64 until truniteHi && truniteHi < 120

    companion object {
        private val storedSizes = setOf(16, 20, 22)
        private val defaultActions = listOf(
            listOf(2, 0, 0, 0, 4, 0, 0, 0, 0),
            listOf(1, 0, 0, 0, 4, 0, 0, 13, 0),
            listOf(2, 0, 3, 5, 4, 6, 10, 14, 11),
            listOf(2, 0, 3, 0, 4, 8, 10, 12, 0),
        )

        fun default(profile: Int): ProfileConfig {
            val index = profile.coerceIn(0, 3)
            return ProfileConfig(
                index = index,
                buttonActions = defaultActions[index],
                beaconEnabled = false,
                backlightEnabled = index == 1 || index == 2,
                discreteAdjustment = index == 0 || index == 3,
                memoryEnabled = index != 3,
                additionalLevel = 100,
                startupLevel = 120,
            )
        }

        fun restore(profile: Int, values: IntArray?): ProfileConfig {
            if (values == null || values.size !in storedSizes || values[0] != profile ||
                (10..13).any { values[it] !in 0..1 }) return default(profile)
            val trunite = values.drop(16)
            return try {
                ProfileConfig(
                    index = profile,
                    buttonActions = values.slice(1..9).map { action ->
                        if (action == 16 || action == 17) 0 else action
                    },
                    beaconEnabled = values[10] == 1,
                    backlightEnabled = values[11] == 1,
                    discreteAdjustment = values[12] == 1,
                    memoryEnabled = values[13] == 1,
                    // Older profiles used level 0 for minimum brightness.
                    additionalLevel = legacyLevel(values[14]),
                    startupLevel = legacyLevel(values[15]),
                    truniteEnabled = trunite.getOrNull(0) == 1,
                    truniteStartup = TruniteStartup.entries.firstOrNull { it.flagValue == trunite.getOrNull(1) }
                        ?: TruniteStartup.LOW,
                    truniteMed = trunite.getOrNull(2)?.takeIf { it in 1..120 } ?: 82,
                    truniteHi = trunite.getOrNull(3)?.takeIf { it in 1..120 } ?: 101,
                    truniteTurbo5a = trunite.getOrNull(4) == 1,
                    truniteMoonlight3ma = trunite.getOrNull(5) == 1,
                )
            } catch (_: IllegalArgumentException) {
                default(profile)
            }
        }

        private fun legacyLevel(value: Int) = if (value == 0) LevelCurrent.MIN_LEVEL else value

        fun decode(profile: Int, raw: Any?): ProfileConfig {
            if (raw !is String || raw.length > 256) return default(profile)
            val tokens = raw.split(',').dropLastWhile { it.isEmpty() }
            if (tokens.size !in storedSizes) return default(profile)
            val values = IntArray(tokens.size) { tokens[it].trim().toIntOrNull() ?: return default(profile) }
            return restore(profile, values)
        }
    }
}
