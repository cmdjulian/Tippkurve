package io.github.cmdjulian.tippkurve.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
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

private const val PUNCTUAL = 0
private const val WHILE_IDLE = 1
private const val CHAT_CHECK = 2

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

    private fun alarmIntent(requestCode: Int, action: String? = null): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, ReminderReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    override fun watchChats(on: Boolean) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = alarmIntent(CHAT_CHECK, ReminderReceiver.CHATS)
        if (!on) return alarms.cancel(intent)
        // Does not wake up the phone. A chat message can wait until somebody looks at it.
        val first = SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES
        alarms.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, first, AlarmManager.INTERVAL_FIFTEEN_MINUTES, intent)
    }

    override fun show(reminder: Reminder) = post(
        reminder.key,
        NotificationChannelCompat.Builder("tips", NotificationManagerCompat.IMPORTANCE_HIGH).setName("Fehlende Tipps").build(),
        NotificationCompat.CATEGORY_REMINDER,
        reminder.title,
        reminder.text,
    )

    override fun showNow(key: String, group: String, title: String, text: String) = post(
        key,
        NotificationChannelCompat.Builder("chats", NotificationManagerCompat.IMPORTANCE_DEFAULT).setName("Chatnachrichten").build(),
        NotificationCompat.CATEGORY_MESSAGE,
        title,
        text,
    )

    private fun post(key: String, channel: NotificationChannelCompat, category: String, title: String, text: String) {
        val isAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!isAllowed) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(channel)
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        manager.notify(
            key.hashCode(),
            NotificationCompat.Builder(context, channel.id)
                .setSmallIcon(R.drawable.ic_reminder)
                .setColor(0xFFC4161C.toInt())
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(category)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** Runs at the planned times, and after a restart or an update, which delete all alarms. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val chatNews = ChatNews(Settings(), WebKicktippRepository())
                if (intent.action == CHATS) {
                    chatNews.check()
                } else {
                    chatNews.resume()
                    Reminders(Settings(), WebKicktippRepository()).check()
                }
            } finally {
                result.finish()
            }
        }
    }

    internal companion object {
        const val CHATS = "io.github.cmdjulian.tippkurve.CHATS"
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
