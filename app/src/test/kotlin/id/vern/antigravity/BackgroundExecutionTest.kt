package id.vern.antigravity

import id.vern.antigravity.gateway.SystemGatewayServer
import id.vern.antigravity.service.CoreServerService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundExecutionTest {

    @Test
    fun shouldHoldServiceWakeLock_trueWhenExecutingOrKeepAwakeEnabled() {
        assertFalse(CoreServerService.shouldHoldServiceWakeLock(hasActiveExecution = false, keepAwakeEnabled = false))
        assertTrue(CoreServerService.shouldHoldServiceWakeLock(hasActiveExecution = true, keepAwakeEnabled = false))
        assertTrue(CoreServerService.shouldHoldServiceWakeLock(hasActiveExecution = false, keepAwakeEnabled = true))
        assertTrue(CoreServerService.shouldHoldServiceWakeLock(hasActiveExecution = true, keepAwakeEnabled = true))
    }

    @Test
    fun clampWakeLockTimeoutMs_clampsOutOfBoundsValues() {
        assertEquals(60_000L, SystemGatewayServer.clampWakeLockTimeoutMs(5_000L))
        assertEquals(60_000L, SystemGatewayServer.clampWakeLockTimeoutMs(60_000L))
        assertEquals(900_000L, SystemGatewayServer.clampWakeLockTimeoutMs(900_000L))
        assertEquals(1_800_000L, SystemGatewayServer.clampWakeLockTimeoutMs(1_800_000L))
        assertEquals(1_800_000L, SystemGatewayServer.clampWakeLockTimeoutMs(7_200_000L))
    }
}
