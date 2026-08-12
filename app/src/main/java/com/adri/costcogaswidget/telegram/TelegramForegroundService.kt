package com.adri.costcogaswidget.telegram

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.adri.costcogaswidget.MainActivity
import com.adri.costcogaswidget.R

/**
 * Keeps a single TDLib [Client][org.drinkless.tdlib.Client] connection alive
 * in the background so the Costco channel is listened to in (near) real
 * time, without any polling.
 *
 * Runs as a foreground service with a low-priority, silent notification so
 * Android is much less likely to kill the process. `START_STICKY` asks the
 * system to recreate the service (and therefore restart TDLib + reuse the
 * already-authenticated session) if it does get killed.
 *
 * This service assumes the user has already completed the login flow in
 * [MainActivity] - it does not implement any UI for entering phone/code/
 * password. If TDLib unexpectedly asks for those again (e.g. the session
 * was invalidated remotely), this just logs an error; the user has to
 * re-authenticate from MainActivity.
 */
class TelegramForegroundService : Service() {

    private var tdLibManager: TdLibManager? = null
    private val restartHandler = Handler(Looper.getMainLooper())
    private var restartAttempt = 0
    private var stopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        stopping = false

        if (tdLibManager == null) {
            startTdLibManager()
        }

        return START_STICKY
    }

    /**
     * Creates a fresh [TdLibManager]. Called on first start and again
     * whenever the previous client's connection closes, since a closed
     * TDLib client never recovers on its own - without this, a dropped
     * connection would silently stop delivering updates until the user
     * manually stopped and restarted the service from MainActivity.
     */
    private fun startTdLibManager() {
        tdLibManager = TdLibManager(applicationContext, listener = object : TdLibManager.Listener {
            override fun onWaitingForPhoneNumber() {
                Log.e(TAG, "Session lost: TDLib is asking for a phone number again. Re-authenticate from MainActivity.")
            }

            override fun onWaitingForCode() {
                Log.e(TAG, "Session lost: TDLib is asking for a verification code again. Re-authenticate from MainActivity.")
            }

            override fun onWaitingForPassword() {
                Log.e(TAG, "Session lost: TDLib is asking for the 2FA password again. Re-authenticate from MainActivity.")
            }

            override fun onAuthorized() {
                Log.i(TAG, "TDLib session restored, listening for new messages.")
                restartAttempt = 0
            }

            override fun onError(message: String) {
                Log.e(TAG, "TDLib error: $message")
            }

            override fun onChatsListed(chats: List<Pair<Long, String>>) {
                // Not used in the background service.
            }

            override fun onClosed() {
                tdLibManager = null
                if (stopping) return
                scheduleRestart()
            }
        }).also { it.start() }
    }

    private fun scheduleRestart() {
        val delayMillis = minOf(RESTART_BASE_DELAY_MS * (1L shl restartAttempt), RESTART_MAX_DELAY_MS)
        restartAttempt++
        Log.w(TAG, "TDLib connection closed, restarting in ${delayMillis}ms (attempt $restartAttempt)")
        restartHandler.postDelayed({
            if (!stopping) startTdLibManager()
        }, delayMillis)
    }

    override fun onDestroy() {
        stopping = true
        restartHandler.removeCallbacksAndMessages(null)
        tdLibManager?.dispose()
        tdLibManager = null
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = android.app.PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "TelegramFgService"
        private const val CHANNEL_ID = "telegram_listener_channel"
        private const val NOTIFICATION_ID = 1001
        private const val RESTART_BASE_DELAY_MS = 2_000L
        private const val RESTART_MAX_DELAY_MS = 60_000L
    }
}
