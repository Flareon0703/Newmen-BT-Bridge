package com.newmen.btbridge.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.newmen.btbridge.R
import com.newmen.btbridge.bt.BluetoothUiState
import com.newmen.btbridge.bt.HidRegStatus
import com.newmen.btbridge.engine.BridgeEngine
import com.newmen.btbridge.engine.BridgeMode
import com.newmen.btbridge.engine.InputSourceKind
import com.newmen.btbridge.engine.RuntimeUiState
import com.newmen.btbridge.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the bridge alive while the app is not on screen. A foreground service is
 * essential: Android's Bluetooth HID Device service unregisters apps that drop
 * below foreground importance.
 */
class BridgeService : Service() {
    private val engine: BridgeEngine get() = (application as NewmenApp).engine
    private var observing = false
    private var scope: CoroutineScope? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val gd = intent.getBooleanExtra(EXTRA_GD, engine.settings.current.gdModeDefault)
                startForegroundCompat(buildNotification("Starting bridge…"))
                engine.startBridge(if (gd) BridgeMode.GAMING_GD else BridgeMode.NORMAL)
                startObserving()
            }

            ACTION_STOP -> {
                engine.stopBridge()
                stopObserving()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopObserving()
        engine.stopBridge()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startObserving() {
        if (observing) return
        observing = true
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = newScope
        newScope.launch {
            combine(engine.runtime, engine.btState) { runtime, bt -> runtime to bt }.collect { (runtime, bt) ->
                if (runtime.running) {
                    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.notify(NOTIFICATION_ID, buildNotification(statusText(runtime, bt)))
                }
            }
        }
    }

    private fun stopObserving() {
        observing = false
        scope?.cancel()
        scope = null
    }

    private fun statusText(runtime: RuntimeUiState, bt: BluetoothUiState): String {
        val modeLabel = if (runtime.mode == BridgeMode.GAMING_GD) "GD Mode" else "Normal mode"
        val source = when (runtime.inputSource) {
            InputSourceKind.USB_DIRECT -> "USB direct"
            InputSourceKind.SYSTEM_INPUT -> "system input"
            InputSourceKind.NONE -> "starting"
        }
        val host = if (bt.isConnected) {
            "· sending to ${bt.connectedName ?: bt.connectedAddress}"
        } else {
            when (bt.regStatus) {
                HidRegStatus.REGISTERED -> "· waiting for host"
                HidRegStatus.REGISTERING, HidRegStatus.ACQUIRING_PROXY -> "· preparing Bluetooth"
                HidRegStatus.UNAVAILABLE, HidRegStatus.ERROR -> "· Bluetooth HID unavailable"
                HidRegStatus.IDLE -> "· Bluetooth idle"
            }
        }
        return "$modeLabel · $source $host"
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, "Bridge status", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shows the bridge state while it runs"
            setShowBadge(false)
            enableVibration(false)
            enableLights(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val immutable = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            immutable
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BridgeService::class.java).setAction(ACTION_STOP),
            immutable
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle("Newmen BT Bridge")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Stop bridge", stopIntent)
            .build()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    companion object {
        private const val CHANNEL_ID = "bridge_status"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_START = "com.newmen.btbridge.action.START"
        private const val ACTION_STOP = "com.newmen.btbridge.action.STOP"
        private const val EXTRA_GD = "gd"

        fun start(context: Context, gdMode: Boolean) {
            val intent = Intent(context, BridgeService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_GD, gdMode)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BridgeService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }.onFailure {
                runCatching { context.stopService(Intent(context, BridgeService::class.java)) }
            }
        }
    }
}
