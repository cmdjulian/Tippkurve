package io.github.cmdjulian.tippkurve.reminder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.kicktipp.WebKicktippRepository
import kotlinx.cinterop.ExperimentalForeignApi
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitSecond
import platform.Foundation.NSCalendarUnitTimeZone
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** Also listed in Info.plist and in iOSApp.swift. */
private const val TASK = "io.github.cmdjulian.tippkurve.reminders"

internal actual fun reminderDelivery(): ReminderDelivery = IosReminderDelivery

/** iOS shows the reminders by itself, even if the app is closed. */
private object IosReminderDelivery : ReminderDelivery {
    override val isAvailable: Boolean get() = true

    // iOS decides when the app may run in the background, which is often later than asked for.
    override val checkAhead: Duration get() = 3.hours

    @OptIn(ExperimentalForeignApi::class)
    override fun schedule(reminders: List<Reminder>, nextCheck: Instant?) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.removeAllPendingNotificationRequests()
        reminders.forEach { reminder ->
            val content = UNMutableNotificationContent().apply {
                setTitle(reminder.title)
                setBody(reminder.text)
                setSound(UNNotificationSound.defaultSound)
                setThreadIdentifier(reminder.community)
            }
            val units = NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or NSCalendarUnitHour or
                NSCalendarUnitMinute or NSCalendarUnitSecond or NSCalendarUnitTimeZone
            val date = NSDate.dateWithTimeIntervalSince1970(reminder.at.epochSeconds.toDouble())
            val trigger = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(
                NSCalendar.currentCalendar.components(units, fromDate = date),
                repeats = false,
            )
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(reminder.id, content, trigger), null)
        }
        if (nextCheck == null) {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK)
        } else {
            val request = BGAppRefreshTaskRequest(TASK)
            request.earliestBeginDate = NSDate.dateWithTimeIntervalSince1970(nextCheck.epochSeconds.toDouble())
            // Fails if the user has switched off background activity. The reminders come nevertheless.
            BGTaskScheduler.sharedScheduler.submitTaskRequest(request, null)
        }
    }

    override fun show(reminder: Reminder) = Unit
}

/** For iOSApp.swift, when iOS lets the app run in the background. */
suspend fun checkReminders() = Reminders(Settings(), WebKicktippRepository()).check()

@Composable
internal actual fun rememberReminderPermission(onResult: (Boolean) -> Unit): () -> Unit {
    val currentOnResult by rememberUpdatedState(onResult)
    return {
        UNUserNotificationCenter.currentNotificationCenter()
            .requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { granted, _ ->
                dispatch_async(dispatch_get_main_queue()) { currentOnResult(granted) }
            }
    }
}
