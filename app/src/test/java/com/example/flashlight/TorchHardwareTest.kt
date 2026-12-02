package com.example.flashlight

import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TorchHardwareTest {
    @Test fun missingCameraIsAControlledFailure() {
        val hardware = TorchHardware(RuntimeEnvironment.getApplication())
        try {
            hardware.transmit(AbsoluteTransmitter.prepare("0", 10, 9), 0)
            fail("Expected no flash hardware")
        } catch (_: TorchHardware.Unavailable) { }
    }
}
