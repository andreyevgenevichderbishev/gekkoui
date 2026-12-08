package com.example.flashlight

internal object EepromProfileExport {
    private const val HEX = "0123456789ABCDEF"

    /** Sparse Intel HEX records for the working profiles. */
    fun encode(profiles: List<ProfileConfig>): String = buildString {
        require(profiles.map(ProfileConfig::index).sorted() == listOf(0, 1, 2, 3))
        for (profile in profiles.sortedBy { LegacyProtocol.profileAddress(it.index) }) {
            val payload = LegacyProtocol.profileBytes(profile)
            val address = LegacyProtocol.profileAddress(profile.index)
            val record = intArrayOf(payload.size, address ushr 8, address and 0xff, 0) + payload
            append(':')
            for (byte in record) appendHexByte(byte)
            appendHexByte(-record.sum() and 0xff)
            appendLine()
        }
        appendLine(":00000001FF")
    }

    private fun StringBuilder.appendHexByte(value: Int) {
        append(HEX[value ushr 4])
        append(HEX[value and 0x0f])
    }
}
