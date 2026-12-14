package com.example.flashlight

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PandaTest {
    private val profiles = (0..3).map(ProfileConfig::default)
    private fun decode(s: String): List<Int> {
        val bytes = s.chunked(11).map {
            assertEquals(11,it.length)
            assertTrue(it.startsWith("0") && it.endsWith("11"))
            it.substring(1,9).reversed().toInt(2)
        }
        assertEquals(0,bytes.sum() and 255)
        return bytes.dropLast(1)
    }
    @Test fun firmwareFileIsExact() {
        val file = File("../panda-ui.eep").readLines().joinToString("\n",postfix="\n")
        assertEquals(file,EepromProfileExport.encode(profiles,0))
        assertEquals(ProfileFile(profiles,0),EepromProfileImport.read(file.reader()))
        assertThrows(IllegalArgumentException::class.java) {
            EepromProfileImport.read(file.replaceFirst("0201","0202").reader())
        }
        assertThrows(IllegalArgumentException::class.java) {
            EepromProfileImport.read(":020000000102FB\n:00000001FF".reader())
        }
    }
    @Test fun packetsIncludeAddressAndOnlyExpectedBytes() {
        for (bank in 0..3) {
            val sel = 128+bank*32
            assertEquals(listOf(0,4,158,0,sel),decode(LegacyProtocol.activate(bank)))
            val all = decode(LegacyProtocol.all(profiles,bank))
            assertEquals(132,all.size)
            assertEquals(listOf(0,4,128,0),all.take(4))
            assertEquals(sel,all[34])
            profiles.forEachIndexed { i,p ->
                val frame = decode(LegacyProtocol.profile(p,bank))
                assertEquals(listOf(0,4,128+32*i,0),frame.take(4))
                assertEquals(all.drop(4+32*i).take(32),frame.drop(4))
            }
        }
        assertEquals(listOf(0,4,14,0,216,142),decode(LegacyProtocol.calibrate("3,800")))
        for (value in listOf("4.352","2.559","3.1234","", "4e0"))
            assertThrows(IllegalArgumentException::class.java) { LegacyProtocol.calibrate(value) }
    }
    @Test fun everyFlagAndAction() {
        for (i in 0..255) {
            val p = profiles[0].copy(options=i,system=i and 127,actions=List(12) { n ->
                val code=(i+n)%28
                (if (n%2==1 && code==18) 0 else code) or (i and 128)
            })
            val data=p.bytes(2)
            assertEquals(if(i and 4 == 0) 0 else 90,data[29])
            assertEquals(p,ProfileConfig.parse(0,data))
            assertEquals(36,decode(LegacyProtocol.profile(p,2)).size)
        }
        assertThrows(IllegalArgumentException::class.java) { profiles[0].copy(system=128) }
        assertThrows(IllegalArgumentException::class.java) { profiles[0].copy(actions=List(12){28}) }
        val p = profiles[0].copy(system=4)
        val data=p.bytes(1)
        data[29]=0
        assertEquals(0,ProfileConfig.parse(0,data).system)
        data[31]=0
        assertThrows(IllegalArgumentException::class.java) { ProfileConfig.parse(0,data) }
        assertThrows(IllegalArgumentException::class.java) { p.copy(levels=listOf(63,63,101)) }
    }

    @Test fun exportFramesForFirmwareSimulator() {
        val folder = File("build/p4-interop")
        folder.mkdirs()
        val frames = profiles.map { LegacyProtocol.profile(it,0) } + listOf(
            LegacyProtocol.all(profiles,0),LegacyProtocol.activate(3),LegacyProtocol.calibrate("3.80"))
        File(folder,"frames.txt").writeText(frames.joinToString("\n"))
    }
}
