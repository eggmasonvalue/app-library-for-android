package dev.eggmasonvalue.applibrary.library

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import dev.eggmasonvalue.applibrary.appLibrary
import dev.eggmasonvalue.applibrary.ui.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps a user-started full sort running independently of the activity. */
class SortService : Service() {
    private val scope = MainScope()
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private var work: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "App sorting", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (work?.isActive == true) return START_NOT_STICKY
        val sorter = appLibrary.sorter
        try {
            val initial = sorter.state.value as? Sorter.State.Running
            startForeground(NOTIFICATION_ID, notification(initial), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Could not promote sort service; running in process", e)
            sorter.launchFullSortFallback()
            stopSelf()
            return START_NOT_STICKY
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not promote sort service; running in process", e)
            sorter.launchFullSortFallback()
            stopSelf()
            return START_NOT_STICKY
        }
        work =
            scope.launch {
                val updates =
                    launch {
                        sorter.state.collect { state ->
                            if (state is Sorter.State.Running && state.full) manager.notify(NOTIFICATION_ID, notification(state))
                        }
                    }
                try {
                    sorter.executeFullSort()
                } finally {
                    updates.cancel()
                    finish()
                }
            }
        return START_NOT_STICKY
    }

    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        work?.cancel()
        finish()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun finish() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(state: Sorter.State.Running?): Notification =
        Notification
            .Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle("Sorting apps")
            .setContentText(state?.detail ?: state?.step ?: "Starting sort")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(state?.total ?: 0, state?.done ?: 0, (state?.total ?: 0) == 0)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            ).build()

    companion object {
        private const val TAG = "AppLibrary"
        private const val CHANNEL_ID = "sorting"
        private const val NOTIFICATION_ID = 1

        internal fun startFullSort(context: Context): Boolean =
            try {
                context.startForegroundService(Intent(context, SortService::class.java)) != null
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Could not start sort service; running in process", e)
                false
            } catch (e: SecurityException) {
                Log.w(TAG, "Could not start sort service; running in process", e)
                false
            }
    }
}
