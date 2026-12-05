package com.example.flashlight

import java.math.BigDecimal

/** Decimal milliseconds at 0.1 ms resolution, represented exactly as integer nanoseconds. */
object TimingValue {
    fun parse(text: String): Long {
        val normalized = text.trim().replace(',', '.')
        require(normalized.matches(Regex("[0-9]+(?:\\.[0-9])?"))) {
            "Введите миллисекунды с одной цифрой после запятой, например 9,5"
        }
        val millis = BigDecimal(normalized)
        require(millis >= BigDecimal("0.1") && millis <= BigDecimal(Int.MAX_VALUE)) {
            "Длительность должна быть от 0,1 до ${Int.MAX_VALUE} мс"
        }
        return millis.movePointRight(6).longValueExact()
    }

    fun format(nanos: Long): String = BigDecimal.valueOf(nanos, 6).stripTrailingZeros().toPlainString()
}
