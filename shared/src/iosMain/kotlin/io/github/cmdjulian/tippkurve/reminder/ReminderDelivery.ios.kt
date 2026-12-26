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
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Also listed in Info.plist and in iOSApp.swift. */
private const val TASK = "io.github.cmdjulian.tippkurve.reminders"

internal actual fun reminderDelivery(): ReminderDelivery {
    UNUserNotificationCenter.currentNotificationCenter().delegate = foregroundNotifications
    return IosReminderDelivery
}

/** iOS shows the reminders by itself, even if the app is closed. */
private object IosReminderDelivery : ReminderDelivery {
    override val isAvailable: Boolean get() = true

    // iOS decides when the app may run in the background, which is often later than asked for.
    override val checkAhead: Duration get() = 3.hours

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
        planCheck()
    }

    override fun showNow(key: String, group: String, title: String, text: String) {
        val content = UNMutableNotificationContent().apply {
            setTitle(title)
            setBody(text)
            setSound(UNNotificationSound.defaultSound)
            setThreadIdentifier(group)
        }
        UNUserNotificationCenter.currentNotificationCenter()
            .addNotificationRequest(UNNotificationRequest.requestWithIdentifier(key, content, trigger = null), null)
    }

    override fun watchChats(on: Boolean) = planCheck()

    /** iOS only keeps one plan per task, so the same one serves reminders and chats. */
    @OptIn(ExperimentalForeignApi::class)
    private fun planCheck() {
        val settings = Settings()
        val reminders = settings.getLongOrNull(CHECK_KEY)
        val chats = (Clock.System.now() + 15.minutes).epochSeconds.takeIf { settings.getBoolean(CHATS_KEY, false) }
        val next = listOfNotNull(reminders, chats).minOrNull()
        if (next == null) {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK)
        } else {
            val request = BGAppRefreshTaskRequest(TASK)
            request.earliestBeginDate = NSDate.dateWithTimeIntervalSince1970(next.toDouble())
            // Fails if the user has switched off background activity. The reminders come nevertheless.
            BGTaskScheduler.sharedScheduler.submitTaskRequest(request, null)
        }
    }

    override fun show(reminder: Reminder) = Unit
}

/** Without it, iOS shows nothing while the app is open. */
private class ForegroundNotifications :
    NSObject(),
    UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        willPresentNotification: UNNotification,
        withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
    ) = withCompletionHandler(UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionSound)
}

/** iOS itself only keeps a weak reference to it. */
private val foregroundNotifications = ForegroundNotifications()

/** For iOSApp.swift, when iOS lets the app run in the background. */
suspend fun checkReminders() {
    // First of all the next time, because iOS may stop the app at any moment.
    val chatNews = ChatNews(Settings(), WebKicktippRepository())
    chatNews.resume()
    chatNews.check()
    val nextReminders = Instant.fromEpochSeconds(Settings().getLong(CHECK_KEY, 0))
    if (Clock.System.now() >= nextReminders) Reminders(Settings(), WebKicktippRepository()).check()
}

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
