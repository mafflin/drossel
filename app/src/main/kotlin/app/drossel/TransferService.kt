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

/** Keeps the app running during a transfer, which itself runs in [CameraWork]. */
class TransferService : Service() {
    private val scope = MainScope()
    private var watchJob: Job? = null
    private val app
        get() = application as DrosselApp

    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val awake by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, LOCK_NAME)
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
        // Needed even if the transfer has already ended. Otherwise Android stops the app.
        startForeground(
            PROGRESS,
            notification(progress()),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        watchJob?.cancel()
        watchJob = scope.launch {
            val updates = launch { showProgress() }
            app.work.isTransferring.first { isTransferring -> !isTransferring }
            updates.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            if (!app.isVisible) showResult()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        awake.release()
    }

    private fun showResult() {
        val notice =
            buildResultNotice(
                app.connector.state.value,
                app.pickedPhotos.state.value,
                app.browsePhotos.state.value,
            ) ?: return
        notifications.notify(RESULT, notification(notice))
    }

    private fun progress() =
        buildProgressNotice(
            app.connector.state.value,
            app.pickedPhotos.state.value,
            app.browsePhotos.state.value,
        )

    private suspend fun showProgress() {
        combine(
                app.connector.state,
                app.pickedPhotos.state,
                app.browsePhotos.state,
                ::buildProgressNotice,
            )
            .distinctUntilChanged()
            .conflate()
            .collect { notice ->
                // Limited in case something hangs. Each photo extends it.
                awake.acquire(AWAKE.inWholeMilliseconds)
                notifications.notify(PROGRESS, notification(notice))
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

    companion object {
        const val PROGRESS = 1
        const val RESULT = 2
        /** Android ignores faster updates. */
        private val UPDATE_INTERVAL = 1.seconds
        private const val CHANNEL = "transfers"
        private const val ASK_TO_STOP = "app.drossel.ASK_TO_STOP"

        /** The intents already differ by their action. */
        private const val REQUEST_CODE = 0

        /** Shown in Android's battery reports. */
        private const val LOCK_NAME = "drossel:transfer"
        private val AWAKE = 10.minutes

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, TransferService::class.java))
            } catch (_: IllegalStateException) {
                // The app was just left. The transfer goes on for as long as Android lets it.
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
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
