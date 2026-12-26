package io.github.cmdjulian.tippkurve.save

import kotlinx.coroutines.withTimeoutOrNull

/** Tips are saved with a short delay, so the app must not quit before the last ones are on their way. */
object OpenSaves {
    internal var finishAll: (suspend () -> Unit)? = null

    suspend fun finish() {
        withTimeoutOrNull(MAX_WAIT_MILLIS) { finishAll?.invoke() }
    }

    private const val MAX_WAIT_MILLIS = 8000L
}
