package com.example.flashlight

/** Exact legacy encoding, including the 9-bit checksum when its value is 256. */
object LegacyProtocol {
    fun writeEepromWord(address: Int, value: Int): String {
        require(address in 0..0xfe && value in 0..0xffff)
        val bytes = intArrayOf(0, 4, address, 0, value and 0xff, value ushr 8)
        val checksum = -bytes.sum() and 0xff
        return (bytes + checksum).joinToString(" ") { "0${getinBin(it)}11" }
    }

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
        var flags = 0x10 // Keep the interface unlocked after writing a profile.
        for (i in 10..13) flags = flags or (config[i] shl (i - 10))
        if (profile.truniteEnabled) {
            require(profile.hasValidTruniteLevels)
            flags = (flags and 0x04.inv()) or 0x20 or (profile.truniteStartup.flagValue shl 6)
            // Trunite uses the 2C byte for Turbo and Moonlight flags.
            val turboBit = if (profile.truniteTurbo5a) 1 else 0
            val moonlightBit = if (profile.truniteMoonlight3ma) 0 else 2
            config[1] = turboBit or moonlightBit
            for (i in 2..9) if (config[i] in TRUNITE_HIDDEN_ACTIONS) config[i] = 0
            config[14] = profile.truniteHi
            config[15] = profile.truniteMed
        }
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
        result.append(getinBin(flags)).append(" 110 ")
        for (i in 14..15) {
            result.append(getinBin(config[i])).append(" 110 ")
            checkSum += config[i]
        }
        checkSum += flags
        checkSum = 256 - checkSum % 256
        return result.append(getinBin(checkSum)).toString()
    }
}
