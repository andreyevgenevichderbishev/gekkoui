package com.example.flashlight

/** EEPROM write (command 4). First sync byte, LSB first, 2 stop bits, modulo 256. */
object LegacyProtocol {
    private fun write(address: Int, data: IntArray): String {
        require(data.size in 1..128 && data.all { it in 0..255 })
        require(address >= 0x80 && address + data.size <= 256 || address == 14 && data.size == 2)
        val frame = intArrayOf(0,4,address,0) + data
        return (frame + (-frame.sum() and 255)).joinToString("") {
            "0" + it.toString(2).padStart(8,'0').reversed() + "11"
        }
    }

    fun profile(config: ProfileConfig, active: Int) =
        write(ProfileConfig.address(config.index), config.bytes(active))
    fun activate(active: Int) = write(ProfileConfig.SELECTOR,intArrayOf(ProfileConfig.address(active)))
    fun all(profiles: List<ProfileConfig>, active: Int): String {
        require(profiles.map { it.index } == (0..3).toList())
        return write(128, profiles.flatMap { it.bytes(active).toList() }.toIntArray())
    }
    fun calibrate(text: String): String {
        val raw = text.trim().replace(',','.')
        require(Regex("[0-9](?:[.][0-9]{1,3})?").matches(raw))
        val mv = raw.toBigDecimal().movePointRight(3).intValueExact()
        require(mv in 0xa00..0x10ff)
        return write(14,intArrayOf(mv and 255,(mv ushr 8) or 128))
    }
}
