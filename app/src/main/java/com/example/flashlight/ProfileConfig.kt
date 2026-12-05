package com.example.flashlight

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
) {
    init {
        require(index in 0..3)
        require(buttonActions.size == 9 && buttonActions.all { it in 0..14 })
        require(additionalLevel in LevelCurrent.MIN_LEVEL..LevelCurrent.MAX_LEVEL)
        require(startupLevel in LevelCurrent.MIN_LEVEL..LevelCurrent.MAX_LEVEL)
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

    companion object {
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
            if (values == null || values.size != 16 || values[0] != profile ||
                (10..13).any { values[it] !in 0..1 }) return default(profile)
            return try {
                ProfileConfig(
                    index = profile,
                    buttonActions = values.slice(1..9),
                    beaconEnabled = values[10] == 1,
                    backlightEnabled = values[11] == 1,
                    discreteAdjustment = values[12] == 1,
                    memoryEnabled = values[13] == 1,
                    // Older profiles used level 0 for minimum brightness.
                    additionalLevel = legacyLevel(values[14]),
                    startupLevel = legacyLevel(values[15]),
                )
            } catch (_: IllegalArgumentException) {
                default(profile)
            }
        }

        private fun legacyLevel(value: Int) = if (value == 0) LevelCurrent.MIN_LEVEL else value

        fun decode(profile: Int, raw: Any?): ProfileConfig {
            if (raw !is String || raw.length > 256) return default(profile)
            val tokens = raw.split(',').dropLastWhile { it.isEmpty() }
            if (tokens.size != 16) return default(profile)
            val values = IntArray(16) { tokens[it].trim().toIntOrNull() ?: return default(profile) }
            return restore(profile, values)
        }
    }
}
