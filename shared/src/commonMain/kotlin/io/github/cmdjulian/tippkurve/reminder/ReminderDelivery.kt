package io.github.cmdjulian.tippkurve.reminder

import androidx.compose.runtime.Composable
import kotlin.time.Duration
import kotlin.time.Instant

/** How reminders reach the user on this system. */
internal interface ReminderDelivery {
    /** False if the app cannot show any, for example on a Mac when it was started from the IDE. */
    val isAvailable: Boolean

    /**
     * How long before a reminder the app checks whether it is still needed. That has to be earlier if the system shows
     * reminders by itself.
     */
    val checkAhead: Duration

    /** True if the system shows planned reminders by itself, so that the app only learns about it afterwards. */
    val showsPlanned: Boolean get() = checkAhead > Duration.ZERO

    /** Replaces everything that was planned before. The app should get to run at [nextCheck] if that is possible. */
    fun schedule(reminders: List<Reminder>, nextCheck: Instant?)

    /** Shows something at once, and replaces what was shown for the same [key]. */
    fun showNow(key: String, group: String, title: String, text: String)

    /** Lets the app look for new chat messages from time to time while it is closed, if that is possible. */
    fun watchChats(on: Boolean)

    /** Does nothing if the system shows reminders by itself. */
    fun show(reminder: Reminder)
}

internal expect fun reminderDelivery(): ReminderDelivery

/** Returns what asks the user for the permission to show notifications. The system only asks if it is not decided yet. */
@Composable
internal expect fun rememberReminderPermission(onResult: (Boolean) -> Unit): () -> Unit
