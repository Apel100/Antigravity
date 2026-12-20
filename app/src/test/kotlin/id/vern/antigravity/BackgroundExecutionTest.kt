package id.vern.antigravity

import android.app.ApplicationExitInfo
import id.vern.antigravity.gateway.SystemGatewayServer
import id.vern.antigravity.service.CoreServerService
import id.vern.antigravity.service.RecoveryRecord
import id.vern.antigravity.service.TurnRecoveryManager
import id.vern.antigravity.service.WakeLockHolder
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

    @Test
    fun shouldExtendWakeLock_avoidsFrequentBinderFloodAndAllowsUpgrades() {
        val timeout15m = 15 * 60 * 1000L
        val now = 1_000_000L
        assertTrue(WakeLockHolder.shouldExtendWakeLock(isHeld = false, nowElapsedMs = now, expiresAtElapsedMs = 0L, safeTimeoutMs = timeout15m))
        // Still > 7.5 min left and delta <= 60s: skip Binder IPC
        assertFalse(
            WakeLockHolder.shouldExtendWakeLock(
                isHeld = true,
                nowElapsedMs = now,
                expiresAtElapsedMs = now + timeout15m - 10_000L,
                safeTimeoutMs = timeout15m
            )
        )
        // Below half remaining (< 7.5 min): renew
        assertTrue(
            WakeLockHolder.shouldExtendWakeLock(
                isHeld = true,
                nowElapsedMs = now,
                expiresAtElapsedMs = now + 6 * 60 * 1000L,
                safeTimeoutMs = timeout15m
            )
        )
        // Upgrading short 15s lock to 15m lock: extend immediately
        assertTrue(
            WakeLockHolder.shouldExtendWakeLock(
                isHeld = true,
                nowElapsedMs = now,
                expiresAtElapsedMs = now + 15_000L,
                safeTimeoutMs = timeout15m
            )
        )
    }

    @Test
    fun isEligibleForRecovery_enforcesShellAttemptAndAgeGuards() {
        val now = 10_000_000L
        val valid = RecoveryRecord(
            convId = "conv-1",
            cliSessionId = "cli-1",
            startedAtMs = now - 60_000L,
            updatedAtMs = now - 10_000L,
            autoResumeCount = 0,
            isShellCommand = false
        )
        assertTrue(TurnRecoveryManager.isEligibleForRecovery(valid, nowMs = now, isExecuting = false))
        assertFalse(TurnRecoveryManager.isEligibleForRecovery(valid, nowMs = now, isExecuting = true))
        assertFalse(TurnRecoveryManager.isEligibleForRecovery(valid.copy(isShellCommand = true), nowMs = now, isExecuting = false))
        assertFalse(TurnRecoveryManager.isEligibleForRecovery(valid.copy(autoResumeCount = TurnRecoveryManager.MAX_AUTO_RESUME_ATTEMPTS), nowMs = now, isExecuting = false))
        assertFalse(TurnRecoveryManager.isEligibleForRecovery(valid.copy(updatedAtMs = now - TurnRecoveryManager.MAX_RECOVERY_AGE_MS - 1L), nowMs = now, isExecuting = false))
        assertTrue(TurnRecoveryManager.isEligibleForRecovery(valid.copy(updatedAtMs = now + 30_000L), nowMs = now, isExecuting = false))
    }

    @Test
    fun formatExitReasonLine_formatsMemoryAndReasonCleanly() {
        val line = TurnRecoveryManager.formatExitReasonLine(
            reason = ApplicationExitInfo.REASON_LOW_MEMORY,
            status = 9,
            pssKb = 409_600L,
            rssKb = 716_800L,
            timestampMs = 1_700_000_000_000L,
            description = "excessive memory"
        )
        assertTrue(line.contains("reason=LOW_MEMORY"))
        assertTrue(line.contains("pss=400MB"))
        assertTrue(line.contains("rss=700MB"))
        assertTrue(line.contains("desc=excessive memory"))
    }
}
