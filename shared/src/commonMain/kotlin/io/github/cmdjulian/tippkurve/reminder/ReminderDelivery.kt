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

    /** Replaces everything that was planned before. The app should get to run at [nextCheck] if that is possible. */
    fun schedule(reminders: List<Reminder>, nextCheck: Instant?)

    /** Does nothing if the system shows reminders by itself. */
    fun show(reminder: Reminder)
}

internal expect fun reminderDelivery(): ReminderDelivery

/** Returns what asks the user for the permission to show notifications. The system only asks if it is not decided yet. */
@Composable
internal expect fun rememberReminderPermission(onResult: (Boolean) -> Unit): () -> Unit
