package io.github.mangi.eta.agent.device.adb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PairingPlatform42Test {
    @Test fun android11UsesOnlyPlatformConscryptAndNewerVersionsUseThePublicApi() {
        val sample = byteArrayOf(1, 2, 3, 4)
        assertArrayEquals(sample, pairingMaterial(30, 4, { error("public API unavailable") }, { sample }))
        for (sdk in 31..37) {
            assertArrayEquals(sample, pairingMaterial(sdk, 4, { sample }, { error("legacy API not needed") }))
        }
    }

    @Test fun unavailableOrShortExportRefusesPairing() {
        assertThrows(PairingUnavailable::class.java) {
            pairingMaterial(30, 4, { null }, { throw NoSuchMethodException() })
        }
        assertThrows(PairingUnavailable::class.java) { pairingMaterial(30, 4, { null }, { null }) }
        assertThrows(PairingUnavailable::class.java) { pairingMaterial(30, 4, { null }, { ByteArray(2) }) }
    }
}
