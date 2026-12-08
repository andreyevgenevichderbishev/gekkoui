package com.example.flashlight

/** Exact legacy encoding, including the 9-bit checksum when its value is 256. */
object LegacyProtocol {
    private val profileAddresses = intArrayOf(0x00, 0x30, 0x20, 0x10)

    internal fun profileAddress(index: Int): Int = profileAddresses[index]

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

    internal fun profileBytes(profile: ProfileConfig): IntArray {
        val config = profile.toLegacyValues()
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
        return config.copyOfRange(1, 10) + intArrayOf(flags, config[14], config[15])
    }

    internal fun decodeProfile(bytes: IntArray, current: ProfileConfig): ProfileConfig {
        require(bytes.size == 12)
        val flags = bytes[9]
        val trunite = flags and 0x20 != 0
        val actions = bytes.take(9).mapIndexed { index, value ->
            when {
                trunite && index == 0 -> current.buttonActions[0]
                value == 16 || value == 17 -> 0
                trunite && value in TRUNITE_HIDDEN_ACTIONS -> 0
                else -> value
            }
        }
        val additional = bytes[10].coerceAtLeast(LevelCurrent.MIN_LEVEL)
        val main = bytes[11].coerceAtLeast(LevelCurrent.MIN_LEVEL)
        return current.copy(
            buttonActions = actions,
            beaconEnabled = flags and 0x01 != 0,
            backlightEnabled = flags and 0x02 != 0,
            discreteAdjustment = if (trunite) current.discreteAdjustment else flags and 0x04 != 0,
            memoryEnabled = flags and 0x08 != 0,
            additionalLevel = if (trunite) current.additionalLevel else additional,
            startupLevel = if (trunite) current.startupLevel else main,
            truniteEnabled = trunite,
            truniteStartup = if (trunite) {
                TruniteStartup.entries.getOrElse(flags ushr 6) { TruniteStartup.LOW }
            } else current.truniteStartup,
            truniteMed = if (trunite) main else current.truniteMed,
            truniteHi = if (trunite) additional else current.truniteHi,
            truniteTurbo5a = if (trunite) bytes[0] and 1 != 0 else current.truniteTurbo5a,
            truniteMoonlight3ma = if (trunite) bytes[0] and 2 == 0 else current.truniteMoonlight3ma,
        ).also { require(!it.truniteEnabled || it.hasValidTruniteLevels) }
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
