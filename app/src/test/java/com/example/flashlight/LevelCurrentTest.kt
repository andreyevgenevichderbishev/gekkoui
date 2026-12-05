package com.example.flashlight

import org.junit.Assert.*
import org.junit.Test

class LevelCurrentTest {
    @Test fun measuredCurrentsAreExactAndIntermediateLevelsAreMonotonic() {
        assertEquals(listOf(1, 63, 82, 101, 120), LevelCurrent.stockLevels)
        assertEquals(listOf(3, 77, 235, 740, 3000), LevelCurrent.stockLevels.map(LevelCurrent::milliamps))
        for (level in 2..120) {
            assertTrue(LevelCurrent.milliamps(level) >= LevelCurrent.milliamps(level - 1))
        }
        assertEquals(3, LevelCurrent.minMilliamps)
        assertEquals(3000, LevelCurrent.maxMilliamps)
        // Level 100 is near the top of the 82–101 interval in the original LUT.
        assertEquals(693, LevelCurrent.milliamps(100))
    }

    @Test fun everyInputUsesTheNearestCurrentAndTiesPreferTheLowerLevel() {
        for (current in 3..3000) {
            val selected = LevelCurrent.nearestLevel(current)
            val difference = kotlin.math.abs(LevelCurrent.milliamps(selected) - current)
            for (level in 1..120) {
                val otherDifference = kotlin.math.abs(LevelCurrent.milliamps(level) - current)
                assertTrue(otherDifference > difference || (otherDifference == difference && level >= selected))
            }
        }
        assertEquals(1, LevelCurrent.nearestLevel(3))
        assertEquals(63, LevelCurrent.nearestLevel(78))
        assertEquals(101, LevelCurrent.nearestLevel(750))
        assertEquals(102, LevelCurrent.nearestLevel(780))
        assertEquals(120, LevelCurrent.nearestLevel(3000))
    }

    @Test fun invalidCurrentInputIsRejected() {
        for (current in listOf(Int.MIN_VALUE, 0, 2, 3001, Int.MAX_VALUE)) {
            try { LevelCurrent.nearestLevel(current); fail("Invalid current accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }
}
