package io.hflindroid.app.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.hflindroid.app.HFLinDroidApp
import io.hflindroid.app.MainActivity

class VmForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                (application as? HFLinDroidApp)?.sessionManager?.stopVm()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                (application as? HFLinDroidApp)?.sessionManager?.togglePause()
            }
        }
        val vmName = intent?.getStringExtra(EXTRA_VM_NAME) ?: "Linux VM"
        startForeground(NOTIF_ID, buildNotification(vmName))
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Active Virtual Machine",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps running QEMU sessions alive in the background."
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(vmName: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, VmForegroundService::class.java).apply { action = ACTION_PAUSE },
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, VmForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("HFLinDroid • $vmName")
            .setContentText("QEMU session active")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, "Pause/Resume", pauseIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "hflindroid_vm"
        const val NOTIF_ID = 4201
        const val EXTRA_VM_NAME = "vm_name"
        const val ACTION_STOP = "io.hflindroid.app.STOP_VM"
        const val ACTION_PAUSE = "io.hflindroid.app.PAUSE_VM"
    }
}
