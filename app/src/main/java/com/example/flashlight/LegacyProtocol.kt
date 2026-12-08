package com.example.flashlight

/** Exact legacy encoding, including the 9-bit checksum when its value is 256. */
object LegacyProtocol {
    private val profileAddresses = intArrayOf(0x00, 0x30, 0x20, 0x10)

    internal fun profileAddress(index: Int): Int = profileAddresses[index]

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

    internal fun profileBytes(profile: ProfileConfig): IntArray {
        val config = profile.toLegacyValues()
        var flags = 0x10 // Keep the interface unlocked after writing a profile.
        for (i in 10..13) flags = flags or (config[i] shl (i - 10))
        return config.copyOfRange(1, 10) + intArrayOf(flags, config[14], config[15])
    }

    internal fun decodeProfile(index: Int, bytes: IntArray): ProfileConfig {
        require(bytes.size == 12)
        val actions = bytes.take(9)
        require(actions.all { it in 0..17 })
        val flags = bytes[9]
        if (flags and 0x20 != 0 || actions.any { it > 14 }) throw UnsupportedEepromProfile(index)
        return ProfileConfig(
            index = index,
            buttonActions = actions,
            beaconEnabled = flags and 0x01 != 0,
            backlightEnabled = flags and 0x02 != 0,
            discreteAdjustment = flags and 0x04 != 0,
            memoryEnabled = flags and 0x08 != 0,
            additionalLevel = bytes[10].coerceAtLeast(LevelCurrent.MIN_LEVEL),
            startupLevel = bytes[11].coerceAtLeast(LevelCurrent.MIN_LEVEL),
        )
    }

    fun getConfigBin(profile: ProfileConfig): String {
        val address = profileAddress(profile.index)
        val payload = profileBytes(profile)
        val result = StringBuilder("0 0000 0000 110 0010 0000 110 ")
        result.append(getinBin(address).chunked(4).joinToString(" ")).append(" 110 0000 0000 110")
        for (value in payload) result.append(getinBin(value)).append(" 110 ")
        val checkSum = 256 - (4 + address + payload.sum()) % 256
        return result.append(getinBin(checkSum)).toString()
    }
}
