package id.vern.antigravity.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import id.vern.antigravity.BuildConfig
import id.vern.antigravity.R
import id.vern.antigravity.gateway.SystemGatewayServer
import id.vern.antigravity.util.AppLogger
import id.vern.antigravity.viewmodel.AntigravityViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.TimeUnit

class CoreServerService : Service() {

    companion object {
        private const val TAG = "CoreServerService"
        private const val STARTUP_WAKELOCK_MS = 15_000L
        private const val EXECUTION_WAKELOCK_MS = 15 * 60 * 1000L
        private const val EXECUTION_WAKELOCK_RENEW_INTERVAL_MS = 4 * 60 * 1000L
        const val ACTION_START = "id.vern.antigravity.action.START"
        const val ACTION_STOP = "id.vern.antigravity.action.STOP"
        const val ACTION_RESTART = "id.vern.antigravity.action.RESTART"

        fun startService(context: Context) {
            val appContext = context.applicationContext ?: context
            val intent = Intent(appContext, CoreServerService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val appContext = context.applicationContext ?: context
            val intent = Intent(appContext, CoreServerService::class.java)
            try {
                appContext.stopService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to stop CoreServerService: ${e.message}")
            }
        }

        internal fun shouldHoldServiceWakeLock(
            hasActiveExecution: Boolean,
            keepAwakeEnabled: Boolean
        ): Boolean = hasActiveExecution || keepAwakeEnabled

        fun readKeepAwakePreference(context: Context): Boolean {
            val prefs = context.getSharedPreferences(AntigravityViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(AntigravityViewModel.KEY_KEEP_AWAKE_IN_BACKGROUND, false)
        }

        fun syncKeepAwakeMode(context: Context, enabled: Boolean) {
            val appContext = context.applicationContext ?: context
            ForegroundNotification.setKeepAwakeMode(enabled)
            if (enabled) {
                runCatching { startService(appContext) }
            }
        }
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val wakeLockHolder = WakeLockHolder()
    private val daemonRestartMutex = Mutex()
    private var gatewayServer: SystemGatewayServer? = null

    inner class LocalBinder : Binder() {
        fun getService(): CoreServerService = this@CoreServerService
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "Creating CoreServerService...")
        val keepAwake = readKeepAwakePreference(this)
        ForegroundNotification.setKeepAwakeMode(keepAwake)
        val initialStatus = getString(
            if (keepAwake) R.string.notification_engine_keep_awake else R.string.notification_engine_active
        )
        ForegroundNotification.start(this, initialStatus)
        serviceScope.launch(Dispatchers.Main.immediate) {
            ForegroundNotification.observeExecution(this@CoreServerService)
        }
        observeExecutionWakeLock()
        wakeLockHolder.acquire(this, STARTUP_WAKELOCK_MS)
        serviceScope.launch {
            delay(STARTUP_WAKELOCK_MS)
            wakeLockHolder.release()
        }

        gatewayServer = SystemGatewayServer(this, BuildConfig.GATEWAY_PORT, wakeLockHolder).also {
            SystemGatewayServer.ensureGatewayToken(this)
        }
        gatewayServer?.start()

        startBackgroundDaemon()
        serviceScope.launch {
            delay(2_500L)
            AntigravityViewModel.resumeInterruptedTurnsHeadless(this@CoreServerService)
        }
        AppLogger.d("Engine", "CoreServerService running on ports ${BuildConfig.CORE_PORT} & ${BuildConfig.GATEWAY_PORT}")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                Log.i(TAG, "Stop action requested")
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                Log.i(TAG, "Restart action requested")
                serviceScope.launch {
                    daemonRestartMutex.withLock {
                        stopBackgroundDaemon()
                        startBackgroundDaemonSync()
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // android:stopWithTask="false" keeps CoreServerService alive across recents swipe;
        // ensure foreground state and WakeLocks remain intact while agent tasks or keep-awake run.
        if (shouldHoldServiceWakeLock(
                hasActiveExecution = ForegroundNotification.hasActiveExecutions(),
                keepAwakeEnabled = ForegroundNotification.isKeepAwakeEnabled()
            )
        ) {
            wakeLockHolder.renewIfHeld(this, EXECUTION_WAKELOCK_MS)
        }
    }

    override fun onDestroy() {
        Log.i(TAG, "Destroying CoreServerService...")
        serviceScope.cancel()
        dismissNotification()
        Thread { stopBackgroundDaemon() }.apply {
            isDaemon = true
            name = "agy-daemon-stop"
            start()
        }
        gatewayServer?.stop()
        LspClientService.shutdownAll()
        wakeLockHolder.release(force = true)
        AppLogger.d("Engine", "CoreServerService stopped")
        super.onDestroy()
    }

    private fun observeExecutionWakeLock() {
        serviceScope.launch {
            var executionLockHeld = false
            try {
                combine(
                    ForegroundNotification.observeActiveExecutionState(),
                    ForegroundNotification.observeKeepAwakeState()
                ) { isActive, keepAwake ->
                    shouldHoldServiceWakeLock(isActive, keepAwake)
                }.distinctUntilChanged().collectLatest { shouldHold ->
                    if (shouldHold) {
                        if (!executionLockHeld) {
                            wakeLockHolder.acquire(this@CoreServerService, EXECUTION_WAKELOCK_MS)
                            executionLockHeld = true
                        }
                        while (currentCoroutineContext().isActive) {
                            delay(EXECUTION_WAKELOCK_RENEW_INTERVAL_MS)
                            wakeLockHolder.renewIfHeld(this@CoreServerService, EXECUTION_WAKELOCK_MS)
                        }
                    } else if (executionLockHeld) {
                        wakeLockHolder.release()
                        executionLockHeld = false
                    }
                }
            } finally {
                if (executionLockHeld) {
                    wakeLockHolder.release()
                }
            }
        }
    }

    private fun dismissNotification() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.cancel(ForegroundNotification.NOTIFICATION_ID)
        } catch (e: Exception) {
            Log.w(TAG, "Error dismissing notification: ${e.message}")
        }
    }

    private fun buildDaemonProcess(command: String): ProcessBuilder? {
        val prefixDir = File(filesDir, "usr")
        val daemonBin = File(prefixDir, "bin/agy-daemon")
        if (!daemonBin.canExecute()) return null

        val homeDir = File(filesDir, "home").apply { mkdirs() }
        val tmpDir = File(filesDir, "tmp").apply { mkdirs() }
        val appDataDir = File(homeDir, ".gemini/antigravity-cli").apply { mkdirs() }
        val certFile = File(prefixDir, "etc/tls/cert.pem")
        val opensslConf = File(prefixDir, "etc/tls/openssl.cnf")
        val devNull = File("/dev/null")

        return ProcessBuilder(daemonBin.absolutePath, command).apply {
            directory(homeDir)
            if (devNull.exists()) {
                redirectInput(devNull)
                redirectOutput(ProcessBuilder.Redirect.to(devNull))
                redirectError(ProcessBuilder.Redirect.to(devNull))
            }
            environment().apply {
                put("PATH", "${prefixDir.absolutePath}/bin:${filesDir.absolutePath}/engine/bin:/system/bin")
                put("LD_LIBRARY_PATH", "${prefixDir.absolutePath}/lib:/system/lib64")
                put("HOME", homeDir.absolutePath)
                put("PREFIX", prefixDir.absolutePath)
                put("TMPDIR", tmpDir.absolutePath)
                put("TERM", "xterm-256color")
                put("GODEBUG", "netdns=cgo")
                put("AGY_APPLICATION_ID", packageName)
                put("APPLICATION_ID", packageName)
                put("ANTIGRAVITY_APP_DATA_DIR", appDataDir.absolutePath)
                if (certFile.exists()) {
                    put("SSL_CERT_FILE", certFile.absolutePath)
                    put("CURL_CA_BUNDLE", certFile.absolutePath)
                }
                if (opensslConf.exists()) {
                    put("OPENSSL_CONF", opensslConf.absolutePath)
                }
            }
        }
    }

    private fun startBackgroundDaemon() {
        serviceScope.launch {
            daemonRestartMutex.withLock {
                delay(1500)
                startBackgroundDaemonSync()
            }
        }
    }

    private fun startBackgroundDaemonSync() {
        try {
            buildDaemonProcess("start")?.let { pb ->
                Log.i(TAG, "Starting autonomous background daemon...")
                pb.start()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to launch agy-daemon: ${e.message}")
        }
    }

    private fun stopBackgroundDaemon() {
        try {
            buildDaemonProcess("stop")?.let { pb ->
                Log.i(TAG, "Stopping background daemon...")
                val p = pb.start()
                if (!p.waitFor(1500, TimeUnit.MILLISECONDS)) {
                    p.destroyForcibly()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping daemon: ${e.message}")
        }
    }
}

