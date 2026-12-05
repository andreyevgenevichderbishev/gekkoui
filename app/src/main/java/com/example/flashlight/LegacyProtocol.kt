package com.example.flashlight

/** Exact legacy encoding, including the 9-bit checksum when its value is 256. */
object LegacyProtocol {
    fun getinBin(value: Int): String {
        var id = value
        val result = StringBuilder()
        while (id > 0) {
            result.append(id % 2)
            id /= 2
        }
        while (result.length < 8) result.append('0')
        return result.toString()
    }

    fun getConfigBin(profile: ProfileConfig): String {
        val config = profile.toLegacyValues()
        var checkSum = 4
        var j = 1
        var k = 0
        val result = StringBuilder("0 0000 0000 110 0010 0000 110 ")
        when (config[0]) {
            0 -> result.append("0000 0000 110 0000 0000 110")
            1 -> { result.append("0000 1100 110 0000 0000 110"); checkSum += 48 }
            2 -> { result.append("0000 0100 110 0000 0000 110"); checkSum += 32 }
            3 -> { result.append("0000 1000 110 0000 0000 110"); checkSum += 16 }
        }
        for (i in 1..9) {
            result.append(getinBin(config[i])).append(" 110 ")
            checkSum += config[i]
        }
        for (i in 10..13) {
            result.append(config[i])
            k += config[i] * j
            j *= 2
        }
        result.append("1000 110 ")
        for (i in 14..15) {
            result.append(getinBin(config[i])).append(" 110 ")
            checkSum += config[i]
        }
        checkSum += k + 16
        checkSum = 256 - checkSum % 256
        return result.append(getinBin(checkSum)).toString()
    }
}
