package com.example.flashlight

import java.io.Reader

internal data class ProfileFile(val profiles: List<ProfileConfig>, val active: Int?)

internal object EepromProfileImport {
    private const val EEPROM_SIZE = 256
    private const val PROFILE_SIZE = 32
    private const val MAX_FILE_CHARS = 32_768

    fun read(input: Reader): ProfileFile {
        val text = StringBuilder()
        val buffer = CharArray(1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(text.length + count <= MAX_FILE_CHARS)
            text.append(buffer, 0, count)
        }
        val data = parse(text)
        val profiles = (0..3).mapNotNull { index ->
            val start = ProfileConfig.address(index)
            val bytes = data.copyOfRange(start, start + PROFILE_SIZE)
            if (bytes.all { it == -1 }) null else {
                require(bytes.none { it == -1 })
                ProfileConfig.parse(index, bytes)
            }
        }
        require(profiles.isNotEmpty())
        return ProfileFile(profiles, data[ProfileConfig.SELECTOR].takeIf { it >= 0 }?.let(ProfileConfig::selectorIndex))
    }

    private fun parse(text: CharSequence): IntArray {
        val data = IntArray(EEPROM_SIZE) { -1 }
        var base = 0L
        var ended = false
        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim().let { if (index == 0) it.removePrefix("\uFEFF") else it }
            if (line.isEmpty()) return@forEachIndexed
            require(!ended && line.startsWith(':') && line.length in 11..521 && line.length % 2 == 1)
            val record = IntArray((line.length - 1) / 2) { byteIndex ->
                val start = 1 + byteIndex * 2
                val high = hexDigit(line[start])
                val low = hexDigit(line[start + 1])
                (high shl 4) or low
            }
            val count = record[0]
            val offset = (record[1] shl 8) or record[2]
            require(record.size == count + 5 && (record.sum() and 0xff) == 0)
            when (record[3]) {
                0 -> {
                    val start = base + offset
                    require(start + count <= EEPROM_SIZE)
                    for (i in 0 until count) {
                        val address = start.toInt() + i
                        val value = record[i + 4]
                        require(data[address] == -1 || data[address] == value)
                        data[address] = value
                    }
                }
                1 -> {
                    require(offset == 0 && count == 0)
                    ended = true
                }
                2, 4 -> {
                    require(offset == 0 && count == 2)
                    val segment = (record[4] shl 8) or record[5]
                    base = segment.toLong() shl (if (record[3] == 2) 4 else 16)
                }
                3, 5 -> require(offset == 0 && count == 4)
                else -> throw IllegalArgumentException("Unknown Intel HEX record type")
            }
        }
        require(ended)
        return data
    }

    private fun hexDigit(char: Char): Int = when (char) {
        in '0'..'9' -> char - '0'
        in 'A'..'F' -> char - 'A' + 10
        in 'a'..'f' -> char - 'a' + 10
        else -> throw IllegalArgumentException("Invalid Intel HEX digit")
    }
}
