package com.yakun.nook

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DeviceAdminReceiver
import android.content.Intent

class ScreenAdmin : DeviceAdminReceiver()

// The foreground lifetime matches the open dashboard with screen following enabled.
class ScreenLinkService : Service() {
    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel("screen", getString(R.string.screen_channel), NotificationManager.IMPORTANCE_LOW)
        requireNotNull(getSystemService(NotificationManager::class.java)).createNotificationChannel(channel)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, channel.id)
            .setSmallIcon(R.drawable.ic_nook)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.screen_notification))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        startForeground(1, notification)
    }

    override fun onBind(intent: Intent) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY
}
