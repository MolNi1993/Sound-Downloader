package app.sounddownloader

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale

/** Keeps the work alive in the background, with the progress in a notification. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = graph.engine
        if (intent?.action == ACTION_STOP) {
            engine.stop()
            if (!engine.flow.value.running) stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(this, ID_PROGRESS, progressNotification(engine.flow.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: RuntimeException) {
            // Android refuses once the daily background time is used up and the app is not in front.
            graph.log.error(R.string.log_error, e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (engine.flow.value.running) return START_NOT_STICKY
        NotificationManagerCompat.from(this).cancel(ID_RESULT)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SoundDownloader:download").apply { acquire(6 * 60 * 60 * 1000L) }
        val job = when (intent?.action) {
            ACTION_ZIP -> engine.startZip(graph.scope)
            ACTION_IMPORT -> engine.startImport(graph.scope, intent.data ?: Uri.EMPTY)
            ACTION_BANK -> graph.bankPage?.let { engine.startBankFile(graph.scope, it) } ?: engine.start(graph.scope)
            else -> engine.start(graph.scope)
        }
        scope.launch {
            val updates = launch {
                while (true) {
                    notify(ID_PROGRESS, progressNotification(engine.flow.value))
                    delay(1000)
                }
            }
            job.join()
            updates.cancel()
            finish(engine.flow.value)
        }
        return START_NOT_STICKY
    }

    /** Android allows six hours of background work a day; then the rest waits for the next start. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        graph.log.problem(R.string.log_time_limit)
        graph.engine.stop(Outcome.TIME_LIMIT)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun finish(state: RunState) {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (state.outcome != Outcome.STOPPED) notify(ID_RESULT, resultNotification(state))
        stopSelf()
    }

    override fun onDestroy() {
        wakeLock?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun notify(id: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(this).notify(id, notification)
    }

    private fun texts(): Context {
        val c = Languages.wrap(this, graph.settings.value.language)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, c.getString(R.string.channel_progress), NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_RESULT, c.getString(R.string.channel_result), NotificationManager.IMPORTANCE_DEFAULT),
        )
        return c
    }

    private fun openApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun progressNotification(state: RunState): android.app.Notification {
        val c = texts()
        val percent = state.percent.toInt()
        val builder = NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(c.getString(R.string.notification_title, c.percentText(state.percent), state.done + state.failed, state.total))
            .setContentText(
                state.remainingMs?.let { c.getString(R.string.notification_remaining, c.durationText(it)) } ?: c.getString(state.phase.text),
            )
            .setContentIntent(openApp())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0, c.getString(R.string.stop),
                PendingIntent.getService(this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE),
            )
        if (Build.VERSION.SDK_INT >= 36) {
            // Shows up as a live update in the status bar and on the lock screen.
            builder.setStyle(NotificationCompat.ProgressStyle().setProgress(percent)).setRequestPromotedOngoing(true)
                .setShortCriticalText(c.percentText(state.percent))
        } else {
            builder.setProgress(100, percent, state.phase == Phase.PREPARE)
        }
        return builder.build()
    }

    private fun resultNotification(state: RunState): android.app.Notification {
        val c = texts()
        val text = when {
            state.zipUri != null -> c.getString(R.string.zip_ready)
            state.outcome == Outcome.FINISHED && state.limited == 0 && graph.store.items.any { it.waitsForPage } -> c.getString(R.string.bank_step_short)
            else -> c.outcomeText(state)
        }
        return NotificationCompat.Builder(this, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(c.getString(R.string.app_name))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
    }

    companion object {
        private const val CHANNEL_PROGRESS = "progress"
        private const val CHANNEL_RESULT = "result"
        private const val ID_PROGRESS = 1
        private const val ID_RESULT = 2
        private const val ACTION_START = "start"
        private const val ACTION_STOP = "stop"
        private const val ACTION_ZIP = "zip"
        private const val ACTION_IMPORT = "import"
        private const val ACTION_BANK = "bank"

        private fun run(context: Context, action: String, data: Uri? = null) = ContextCompat.startForegroundService(
            context, Intent(context, DownloadService::class.java).setAction(action).setData(data).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )

        fun start(context: Context) = run(context, ACTION_START)
        fun zip(context: Context) = run(context, ACTION_ZIP)
        fun bank(context: Context) = run(context, ACTION_BANK)
        fun import(context: Context, uri: Uri) = run(context, ACTION_IMPORT, uri)
    }
}

fun Context.durationText(ms: Long): String {
    val s = (ms + 500) / 1000
    val locale: Locale = resources.configuration.locales[0]
    return if (s >= 3600) String.format(locale, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(locale, "%d:%02d", s / 60, s % 60)
}

fun Context.percentText(percent: Float): String {
    val format = java.text.NumberFormat.getPercentInstance(resources.configuration.locales[0])
    return format.format((percent.toInt()) / 100.0)
}

fun Context.sizeText(bytes: Long): String {
    val format = java.text.NumberFormat.getNumberInstance(resources.configuration.locales[0])
    val (value, unit) = when {
        bytes >= 1_000_000_000 -> bytes / 1e9 to "GB"
        bytes >= 1_000_000 -> bytes / 1e6 to "MB"
        else -> bytes / 1e3 to "KB"
    }
    format.maximumFractionDigits = if (value < 100 && unit != "KB") 1 else 0
    return "${format.format(value)}\u00A0$unit"
}

/** Joins details with dots. In right-to-left languages each part keeps its own direction. */
fun Context.details(vararg parts: String): String {
    val rtl = resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
    return parts.filter { it.isNotEmpty() }.joinToString(" · ") { if (rtl) "\u2068$it\u2069" else it }
}

/** Date and time in the format of the phone, in the language of this context. */
fun Context.momentText(ms: Long): String =
    DateFormat.getMediumDateFormat(this).format(Date(ms)) + ", " + DateFormat.getTimeFormat(this).format(Date(ms))

fun Context.outcomeText(state: RunState): String {
    val limit = if (state.limited > 0) getString(R.string.outcome_limit, state.done, state.limited, momentText(state.limitedUntil)) else null
    val result = when (state.outcome) {
        Outcome.FINISHED -> when {
            state.failed > 0 -> getString(R.string.outcome_partly, state.done, state.failed)
            limit != null -> null
            else -> getString(R.string.outcome_finished, state.done)
        }
        Outcome.STOPPED -> getString(R.string.outcome_stopped)
        Outcome.TIME_LIMIT -> getString(R.string.outcome_time_limit)
        Outcome.NETWORK -> getString(R.string.outcome_network)
        Outcome.STORAGE -> getString(R.string.outcome_storage)
        Outcome.NONE -> null
    }
    return listOfNotNull(limit, result).joinToString("\n\n")
}
