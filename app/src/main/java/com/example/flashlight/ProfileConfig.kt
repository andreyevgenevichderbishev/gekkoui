package com.example.flashlight

/** Panda UI A1. The active bank belongs to the device, never to a copied profile. */
data class ProfileConfig(
    val index: Int,
    val actions: List<Int>,
    val moon: Int,
    val main: Int,
    val extra: Int,
    val options: Int,
    val system: Int,
    val ticks: Int,
    val low: Int,
    val high: Int,
    val step: Int,
    val levels: List<Int>,
) {
    init {
        require(index in 0..3 && actions.size == 12)
        require(actions.all { it in 0..255 && (it and 127) <= 27 })
        require(actions.indices.none { it % 2 == 1 && (actions[it] and 127) == 18 })
        require(moon in 1..120 && main in 1..120 && extra in 1..120)
        require(options in 0..255 && system in 0..127 && ticks in 20..50)
        require(low in 1..120 && high in low..120 && step in 0..120)
        require(levels.size <= 8 && levels.all { it in 1..120 })
        if (step == 0) {
            require(levels.isNotEmpty() && levels.first() == low && levels.last() == high)
            require(levels.zipWithNext().all { (a,b) -> a < b })
        }
    }

    fun bytes(active: Int): IntArray = intArrayOf(
        *actions.toIntArray(), moon, main, extra, options, system, ticks, low, high, step,
        *levels.toIntArray().copyOf(8), if (system and 4 != 0) 0x5a else 0,
        if (index == 0) address(active) else 0, 0xa1
    )

    companion object {
        const val SELECTOR = 0x9e
        fun address(i: Int): Int { require(i in 0..3); return 0x80 + 32*i }
        fun selectorIndex(value: Int) = (0..3).firstOrNull { address(it) == value } ?: 0

        fun parse(index: Int, data: IntArray): ProfileConfig {
            require(data.size == 32 && data.all { it in 0..255 } && data[31] == 0xa1)
            val levels = data.slice(21..28).dropLastWhile { it == 0 }
            // Never turn a missing or corrupt 5 A acknowledgement into an active request.
            val system = if (data[29] == 0x5a) data[16] else data[16] and 4.inv()
            return ProfileConfig(index, data.take(12),data[12],data[13],data[14],data[15],
                system,data[17],data[18],data[19],data[20],levels)
        }

        fun default(i: Int): ProfileConfig {
            val normal = listOf(2,1,3,4,8,7,11,9,15,24,19,10)
            val explicit = listOf(63,82,101)
            return when(i) {
                0 -> ProfileConfig(i,normal,27,63,82,0x37,0,30,63,101,0,explicit)
                1 -> ProfileConfig(i,normal,1,63,82,0x39,8,30,27,110,19,emptyList())
                2 -> ProfileConfig(i,normal,27,63,82,0x3f,8,30,44,101,19,emptyList())
                3 -> ProfileConfig(i,listOf(2,1,3,4,8,7,18,15,9,17,19,10),27,63,101,0x15,16,50,63,101,0,explicit)
                else -> throw IllegalArgumentException()
            }
        }
    }
}
