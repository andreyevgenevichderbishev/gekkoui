package com.example.flashlight

import java.math.BigDecimal

internal object IndigoCalibration {
    const val VOLTAGE_ADDRESS = 0x0e
    private val voltagePattern = Regex("[0-9]+(?:[.,][0-9]{1,3})?")

    fun voltageRequest(text: String): Int? {
        val input = text.trim()
        if (!voltagePattern.matches(input)) return null
        val millivolts = BigDecimal(input.replace(',', '.')).movePointRight(3)
        if (millivolts < BigDecimal.valueOf(2560) || millivolts > BigDecimal.valueOf(4351)) return null
        return 0x8000 or millivolts.intValueExact()
    }
}
