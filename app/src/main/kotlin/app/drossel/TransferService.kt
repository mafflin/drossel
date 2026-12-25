package app.drossel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps the app running during a transfer, also with the screen off, and shows how it's going. The
 * transfer itself runs in [CameraWork].
 */
class TransferService : Service() {
    private val scope = MainScope()
    private var watching: Job? = null
    private val app
        get() = application as DrosselApp

    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val awake by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "drossel:transfer")
            .apply { setReferenceCounted(false) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                getString(R.string.transfers),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        notifications.cancel(RESULT)
        // Always needed, even if the transfer has already ended. Otherwise Android stops the app.
        startForeground(
            PROGRESS,
            notification(progress()),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        watching?.cancel()
        watching = scope.launch {
            val updates = launch { showProgress() }
            app.work.isTransferring.first { !it }
            updates.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            if (!app.isVisible)
                resultNotice(app.pickedPhotos.state.value, app.browsePhotos.state.value)?.let {
                    notifications.notify(RESULT, notification(it))
                }
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun progress() =
        progressNotice(app.pickedPhotos.state.value, app.browsePhotos.state.value)

    private suspend fun showProgress() {
        combine(app.pickedPhotos.state, app.browsePhotos.state) { fetch, browse ->
                progressNotice(fetch, browse)
            }
            .distinctUntilChanged()
            .conflate()
            .collect {
                // The limit is for when something hangs. Each photo that arrives extends it.
                awake.acquire(AWAKE.inWholeMilliseconds)
                notifications.notify(PROGRESS, notification(it))
                delay(UPDATE_INTERVAL)
            }
    }

    private fun notification(notice: TransferNotice): Notification {
        val isRunning = app.work.isTransferring.value
        val builder =
            Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_camera)
                .setContentTitle(notice.title)
                .setContentText(notice.text)
                .setContentIntent(openApp(this, askToStop = false))
                .setOngoing(isRunning)
                .setAutoCancel(!isRunning)
                .setOnlyAlertOnce(true)
        if (isRunning) builder.setProgress(MAX_PERCENT, notice.percent ?: 0, notice.percent == null)
        if (notice.canCancel) {
            val cancel = openApp(this, askToStop = true)
            builder.addAction(
                Notification.Action.Builder(null, getString(R.string.cancel), cancel).build()
            )
        }
        return builder.build()
    }

    override fun onDestroy() {
        scope.cancel()
        awake.release()
    }

    companion object {
        const val PROGRESS = 1
        const val RESULT = 2
        /** Android ignores updates that come faster. */
        private val UPDATE_INTERVAL = 1.seconds
        private const val CHANNEL = "transfers"
        private const val ASK_TO_STOP = "app.drossel.ASK_TO_STOP"
        private val AWAKE = 10.minutes
        private const val MAX_PERCENT = 100

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, TransferService::class.java))
            } catch (_: IllegalStateException) {
                // Not allowed because the app was just left. The transfer goes on for as long as
                // Android lets it.
            }
        }

        /** Whether the user tapped Cancel in the notification. */
        fun asksToStop(intent: Intent) = intent.action == ASK_TO_STOP

        private fun openApp(context: Context, askToStop: Boolean): PendingIntent {
            val intent =
                Intent(context, MainActivity::class.java)
                    .setAction(if (askToStop) ASK_TO_STOP else Intent.ACTION_MAIN)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
            return PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
