package com.example.flashlight

import kotlin.math.abs
import kotlin.math.roundToInt

/** Panda PA3 nominal currents below LUT 13, original calibration above it. */
object LevelCurrent {
    const val MIN_LEVEL = 1
    const val MAX_LEVEL = 120

    private val lut = intArrayOf(0,2,4,6,8,10,13,16,19,23,28,33,38,
        45,52,59,68,78,89,102,116,131,149,169,191,216,
        244,275,311,350,395,445,502,565,637,717,807,
        909,1024,1153,1299,1464,1650,1860,2098,2368,
        2674,3022,3418,3871,4389,4983,5670,6466,
        7395,8490,9797,11383,13365,15965,19786)
    val calibration = listOf(1 to 3, 63 to 77, 82 to 235, 101 to 740, 120 to 3000)
    val stockLevels: List<Int> = calibration.map { it.first }

    // The Java current formula is proportional to these values plus 12.
    // Both constants cancel when computing a position between calibration anchors.
    private fun lutValue(level: Int): Double {
        val index = level / 2
        return if (level % 2 == 0) lut[index].toDouble()
        else (lut[index] + lut[index + 1]) / 2.0
    }

    // Nominal average currents in microamps, rounded from Panda-PA3/pulse.inc.
    private val pa3 = intArrayOf(187,244,319,412,525,694,900,1162,1499,1949,2530,3280)
    private val currents = IntArray(MAX_LEVEL - MIN_LEVEL + 1) { index ->
        if (index < pa3.size) return@IntArray pa3[index]
        val level = index + MIN_LEVEL
        val upper = calibration.indexOfFirst { it.first >= level }.coerceAtLeast(1)
        val (lowerLevel, lowerMa) = calibration[upper - 1]
        val (upperLevel, upperMa) = calibration[upper]
        val lowerLut = lutValue(lowerLevel)
        val position = (lutValue(level) - lowerLut) / (lutValue(upperLevel) - lowerLut)
        (lowerMa + position * (upperMa - lowerMa)).roundToInt() * 1000
    }
    val minMilliamps get() = currents.first() / 1000.0
    val maxMilliamps get() = currents.last() / 1000

    fun milliamps(level: Int): Double {
        require(level in MIN_LEVEL..MAX_LEVEL)
        return currents[level - MIN_LEVEL] / 1000.0
    }

    fun nearestLevel(milliamps: Double): Int {
        require(milliamps in minMilliamps..maxMilliamps.toDouble())
        val microamps = milliamps * 1000
        return (MIN_LEVEL..MAX_LEVEL).minBy { abs(currents[it - MIN_LEVEL] - microamps) }
    }
}
