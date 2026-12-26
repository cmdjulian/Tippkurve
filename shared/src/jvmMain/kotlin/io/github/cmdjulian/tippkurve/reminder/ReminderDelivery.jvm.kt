package io.github.cmdjulian.tippkurve.reminder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import dev.nucleusframework.notification.AuthorizationOption
import dev.nucleusframework.notification.DateComponents
import dev.nucleusframework.notification.DeliveredNotification
import dev.nucleusframework.notification.NotificationCenter
import dev.nucleusframework.notification.NotificationCenterDelegate
import dev.nucleusframework.notification.NotificationContent
import dev.nucleusframework.notification.NotificationRequest
import dev.nucleusframework.notification.NotificationResponse
import dev.nucleusframework.notification.NotificationSound
import dev.nucleusframework.notification.NotificationTrigger
import dev.nucleusframework.notification.PresentationOption
import dev.nucleusframework.notification.common.NotificationManager
import dev.nucleusframework.notification.common.notification
import io.github.cmdjulian.tippkurve.BackgroundApp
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
    override val isAvailable: Boolean by lazy {
        (BackgroundApp.isInstalled && NotificationCenter.isAvailable).also { if (it) NotificationCenter.setDelegate(MacNotificationDelegate) }
    }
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

    override fun showNow(key: String, group: String, title: String, text: String) {
        if (!isAvailable) return
        val content = NotificationContent(title = title, body = text, sound = NotificationSound.Default, threadIdentifier = group)
        NotificationCenter.add(NotificationRequest(identifier = key, content = content, trigger = null))
    }

    override fun watchChats(on: Boolean) = Unit

    override fun show(reminder: Reminder) = Unit
}

/** Without it, macOS shows nothing while the app is in front, and a click does not bring back a closed window. */
private object MacNotificationDelegate : NotificationCenterDelegate {
    override fun willPresent(notification: DeliveredNotification): Set<PresentationOption> =
        setOf(PresentationOption.BANNER, PresentationOption.SOUND)

    override fun didReceive(response: NotificationResponse) = BackgroundApp.onOpen()
}

/** Windows and Linux only show reminders while the app runs. */
private object DesktopReminderDelivery : ReminderDelivery {
    override val isAvailable: Boolean by lazy { NotificationManager.isAvailable() }
    override val checkAhead: Duration get() = Duration.ZERO

    override fun schedule(reminders: List<Reminder>, nextCheck: Instant?) = Unit

    override fun show(reminder: Reminder) {
        showNow(reminder.key, reminder.community, reminder.title, reminder.text)
    }

    override fun showNow(key: String, group: String, title: String, text: String) {
        notification(title = title, message = text, onActivated = { BackgroundApp.onOpen() }).send()
    }

    override fun watchChats(on: Boolean) = Unit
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
