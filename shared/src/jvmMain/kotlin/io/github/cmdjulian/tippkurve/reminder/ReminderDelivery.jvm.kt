package io.github.cmdjulian.tippkurve.reminder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import dev.nucleusframework.notification.AuthorizationOption
import dev.nucleusframework.notification.DateComponents
import dev.nucleusframework.notification.NotificationCenter
import dev.nucleusframework.notification.NotificationContent
import dev.nucleusframework.notification.NotificationRequest
import dev.nucleusframework.notification.NotificationSound
import dev.nucleusframework.notification.NotificationTrigger
import dev.nucleusframework.notification.common.NotificationManager
import dev.nucleusframework.notification.common.notification
import kotlinx.coroutines.launch
import java.time.ZoneId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant

private val isMac = System.getProperty("os.name").startsWith("Mac")

internal actual fun reminderDelivery(): ReminderDelivery = if (isMac) MacReminderDelivery else DesktopReminderDelivery

/** macOS shows the reminders by itself, even if the app is closed. */
private object MacReminderDelivery : ReminderDelivery {
    // macOS only accepts notifications from a packaged app.
    override val isAvailable: Boolean by lazy { System.getProperty("jpackage.app-path") != null && NotificationCenter.isAvailable }
    override val checkAhead: Duration get() = 5.minutes

    override fun schedule(reminders: List<Reminder>, nextCheck: Instant?) {
        if (!isAvailable) return
        NotificationCenter.removeAllPendingNotifications()
        reminders.forEach { reminder ->
            val time = reminder.at.toJavaInstant().atZone(ZoneId.systemDefault())
            NotificationCenter.add(
                NotificationRequest(
                    identifier = reminder.id,
                    content = NotificationContent(
                        title = reminder.title,
                        body = reminder.text,
                        sound = NotificationSound.Default,
                        threadIdentifier = reminder.community,
                    ),
                    trigger = NotificationTrigger.Calendar(
                        DateComponents(
                            year = time.year,
                            month = time.monthValue,
                            day = time.dayOfMonth,
                            hour = time.hour,
                            minute = time.minute,
                            second = time.second,
                        ),
                    ),
                ),
            )
        }
    }

    override fun show(reminder: Reminder) = Unit
}

/** Windows and Linux only show reminders while the app runs. */
private object DesktopReminderDelivery : ReminderDelivery {
    override val isAvailable: Boolean by lazy { NotificationManager.isAvailable() }
    override val checkAhead: Duration get() = Duration.ZERO

    override fun schedule(reminders: List<Reminder>, nextCheck: Instant?) = Unit

    override fun show(reminder: Reminder) {
        notification(title = reminder.title, message = reminder.text).send()
    }
}

@Composable
internal actual fun rememberReminderPermission(onResult: (Boolean) -> Unit): () -> Unit {
    val currentOnResult by rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    return {
        if (isMac) {
            NotificationCenter.requestAuthorization(setOf(AuthorizationOption.ALERT, AuthorizationOption.SOUND)) { granted, _ ->
                scope.launch { currentOnResult(granted) }
            }
        } else {
            currentOnResult(true)
        }
    }
}
