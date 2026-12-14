package com.example.flashlight

internal object EepromProfileExport {
    private const val HEX = "0123456789ABCDEF"

    /** Sparse Intel HEX records for the working profiles. */
    fun encode(profiles: List<ProfileConfig>, active: Int): String = buildString {
        require(profiles.map(ProfileConfig::index).sorted() == listOf(0, 1, 2, 3))
        for (profile in profiles.sortedBy { ProfileConfig.address(it.index) }) {
            profile.bytes(active).asList().chunked(16).forEachIndexed { i, payload ->
                val address = ProfileConfig.address(profile.index) + i * 16
                val record = intArrayOf(16, 0, address, 0) + payload.toIntArray()
                append(':')
                for (byte in record) appendHexByte(byte)
                appendHexByte(-record.sum() and 0xff)
                appendLine()
            }
        }
        appendLine(":00000001FF")
    }

    private fun StringBuilder.appendHexByte(value: Int) {
        append(HEX[value ushr 4])
        append(HEX[value and 0x0f])
    }
}
