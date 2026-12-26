package io.github.cmdjulian.tippkurve.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.kicktipp.WebKicktippRepository
import io.github.cmdjulian.tippkurve.shared.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Instant

private const val CHANNEL = "tips"
private const val PUNCTUAL = 0
private const val WHILE_IDLE = 1

/** The shortest one that Android allows. */
private const val WINDOW_MILLIS = 10 * 60 * 1000L

/** Must be called when the process starts, which can also happen for a reminder and without any screen. */
fun initReminders(context: Context) {
    AndroidReminderDelivery.context = context.applicationContext
}

internal actual fun reminderDelivery(): ReminderDelivery = AndroidReminderDelivery

internal object AndroidReminderDelivery : ReminderDelivery {
    lateinit var context: Context

    override val isAvailable: Boolean get() = true
    override val checkAhead: Duration get() = Duration.ZERO

    override fun schedule(reminders: List<Reminder>, nextCheck: Instant?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (nextCheck == null) {
            alarms.cancel(alarmIntent(PUNCTUAL))
            alarms.cancel(alarmIntent(WHILE_IDLE))
            return
        }
        val time = nextCheck.toEpochMilliseconds()
        // Without a special permission there is no alarm for both: the first one is punctual but waits while the phone
        // sleeps deeply, and the second one wakes it up but can be an hour late. Whichever comes first does the work.
        alarms.setWindow(AlarmManager.RTC_WAKEUP, time, WINDOW_MILLIS, alarmIntent(PUNCTUAL))
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarmIntent(WHILE_IDLE))
    }

    private fun alarmIntent(requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    override fun show(reminder: Reminder) {
        val isAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!isAllowed) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH).setName("Fehlende Tipps").build(),
        )
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        manager.notify(
            reminder.key.hashCode(),
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_reminder)
                .setColor(0xFFC01C00.toInt())
                .setContentTitle(reminder.title)
                .setContentText(reminder.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** Runs at the planned time, and after a restart or an update, which delete all alarms. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                Reminders(Settings(), WebKicktippRepository()).check()
            } finally {
                result.finish()
            }
        }
    }
}

@Composable
internal actual fun rememberReminderPermission(onResult: (Boolean) -> Unit): () -> Unit {
    val currentOnResult by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(RequestPermission()) { currentOnResult(it) }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            currentOnResult(NotificationManagerCompat.from(AndroidReminderDelivery.context).areNotificationsEnabled())
        }
    }
}
