package com.example.flashlight

import org.junit.Assert.*
import org.junit.Test

class LevelCurrentTest {
    @Test fun measuredCurrentsAreExactAndIntermediateLevelsAreMonotonic() {
        assertEquals(listOf(1, 63, 82, 101, 120), LevelCurrent.stockLevels)
        assertEquals(listOf(0.187, 77.0, 235.0, 740.0, 3000.0), LevelCurrent.stockLevels.map(LevelCurrent::milliamps))
        for (level in 2..120) {
            assertTrue(LevelCurrent.milliamps(level) >= LevelCurrent.milliamps(level - 1))
        }
        assertEquals(0.187, LevelCurrent.minMilliamps, 0.0)
        assertEquals(3000, LevelCurrent.maxMilliamps)
        // Level 100 is near the top of the 82–101 interval in the original LUT.
        assertEquals(693.0, LevelCurrent.milliamps(100), 0.0)
    }

    @Test fun everyInputUsesTheNearestCurrentAndTiesPreferTheLowerLevel() {
        for (current in 3..3000) {
            val selected = LevelCurrent.nearestLevel(current.toDouble())
            val difference = kotlin.math.abs(LevelCurrent.milliamps(selected) - current)
            for (level in 1..120) {
                val otherDifference = kotlin.math.abs(LevelCurrent.milliamps(level) - current)
                assertTrue(otherDifference > difference || (otherDifference == difference && level >= selected))
            }
        }
        assertEquals(12, LevelCurrent.nearestLevel(3.0))
        assertEquals(63, LevelCurrent.nearestLevel(78.0))
        assertEquals(101, LevelCurrent.nearestLevel(750.0))
        assertEquals(102, LevelCurrent.nearestLevel(780.0))
        assertEquals(120, LevelCurrent.nearestLevel(3000.0))
    }

    @Test fun invalidCurrentInputIsRejected() {
        for (current in listOf(Int.MIN_VALUE, 0, 3001, Int.MAX_VALUE)) {
            try { LevelCurrent.nearestLevel(current.toDouble()); fail("Invalid current accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun allPa3LevelsMatchNominalCurrentsAndRoundTrip() {
        val targets = listOf(187,244,319,412,525,694,900,1162,1499,1949,2530,3280)
        targets.forEachIndexed { i, ua ->
            assertEquals(ua / 1000.0, LevelCurrent.milliamps(i+1), 0.0)
            assertEquals(i+1, LevelCurrent.nearestLevel(ua / 1000.0))
        }
        // The existing P4 model rounds the first regular level to 5 mA.
        assertEquals(5.0, LevelCurrent.milliamps(13), 0.0)
        assertEquals(12, LevelCurrent.nearestLevel(4.0))
        assertEquals(13, LevelCurrent.nearestLevel(4.2))
        assertThrows(IllegalArgumentException::class.java) { LevelCurrent.nearestLevel(0.186) }
    }
}
