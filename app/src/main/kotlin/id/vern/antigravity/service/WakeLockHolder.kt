package id.vern.antigravity.service

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log

import java.util.concurrent.atomic.AtomicInteger

class WakeLockHolder {

    companion object {
        private const val TAG = "WakeLockHolder"
        private const val LOCK_TAG = "id.vern.antigravity:wakelock"
        private const val WIFI_LOCK_TAG = "id.vern.antigravity:wifilock"
        private const val MIN_EXTENSION_DELTA_MS = 60_000L

        internal fun shouldExtendWakeLock(
            isHeld: Boolean,
            nowElapsedMs: Long,
            expiresAtElapsedMs: Long,
            safeTimeoutMs: Long
        ): Boolean {
            if (!isHeld) return true
            val remainingMs = expiresAtElapsedMs - nowElapsedMs
            val requestedExpiryMs = nowElapsedMs + safeTimeoutMs
            return remainingMs < (safeTimeoutMs / 2L) ||
                (requestedExpiryMs - expiresAtElapsedMs) > MIN_EXTENSION_DELTA_MS
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var expiresAtElapsedMs: Long = 0L
    private val refCount = AtomicInteger(0)

    @Synchronized
    fun acquire(context: Context, timeoutMs: Long = 10 * 60 * 1000L) {
        val count = refCount.incrementAndGet()
        acquireOrExtendLocksLocked(context, timeoutMs, count)
    }

    /**
     * Extends active CPU and Wi-Fi locks without incrementing [refCount].
     * Used by periodic execution heartbeats during long-running agent tasks.
     */
    @Synchronized
    fun renewIfHeld(context: Context, timeoutMs: Long = 10 * 60 * 1000L) {
        val count = refCount.get()
        if (count <= 0) return
        acquireOrExtendLocksLocked(context, timeoutMs, count)
    }

    private fun acquireOrExtendLocksLocked(context: Context, timeoutMs: Long, count: Int) {
        val appContext = context.applicationContext ?: context
        val safeTimeoutMs = timeoutMs.coerceAtLeast(1_000L)
        val now = SystemClock.elapsedRealtime()
        val requestedExpiry = now + safeTimeoutMs

        try {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null) {
                if (wakeLock == null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, LOCK_TAG).apply {
                        setReferenceCounted(false)
                    }
                }
                wakeLock?.let { lock ->
                    if (shouldExtendWakeLock(lock.isHeld, now, expiresAtElapsedMs, safeTimeoutMs)) {
                        val targetExpiry = maxOf(requestedExpiry, if (lock.isHeld) expiresAtElapsedMs else 0L)
                        val effectiveTimeoutMs = (targetExpiry - now).coerceAtLeast(safeTimeoutMs)
                        lock.acquire(effectiveTimeoutMs)
                        expiresAtElapsedMs = now + effectiveTimeoutMs
                        Log.i(TAG, "Partial WakeLock held (timeout=${effectiveTimeoutMs}ms, active=$count)")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to acquire WakeLock: ${e.message}")
        }

        try {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null) {
                if (wifiLock == null) {
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        @Suppress("DEPRECATION")
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    wifiLock = wm.createWifiLock(mode, WIFI_LOCK_TAG).apply {
                        setReferenceCounted(false)
                    }
                }
                wifiLock?.let { lock ->
                    if (!lock.isHeld) {
                        lock.acquire()
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to acquire WifiLock: ${e.message}")
        }
    }

    @Synchronized
    fun release(force: Boolean = false) {
        val remaining = if (force) {
            refCount.set(0)
            0
        } else {
            refCount.updateAndGet { current -> (current - 1).coerceAtLeast(0) }
        }
        if (remaining > 0) {
            Log.i(TAG, "Partial WakeLock retained (active=$remaining)")
            return
        }
        expiresAtElapsedMs = 0L
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
                Log.i(TAG, "Partial WakeLock released")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to release WakeLock: ${e.message}")
        } finally {
            wakeLock = null
        }
        try {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to release WifiLock: ${e.message}")
        } finally {
            wifiLock = null
        }
    }

    val isHeld: Boolean
        get() = wakeLock?.isHeld == true
}

