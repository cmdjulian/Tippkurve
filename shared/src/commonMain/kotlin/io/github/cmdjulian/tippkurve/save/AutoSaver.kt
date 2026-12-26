package io.github.cmdjulian.tippkurve.save

import io.github.cmdjulian.tippkurve.kicktipp.KicktippException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the card of a tip shows about saving it. */
internal sealed interface SaveStatus {
    /** Waits for further changes. [change] differs for every one, so that the countdown starts again. */
    data class Waiting(val change: Int) : SaveStatus
    data object Saving : SaveStatus
    data object Saved : SaveStatus
    data class Failed(val message: String) : SaveStatus
}

/**
 * Saves every change after a short break without further changes to the same [K]. Whatever is ready at the same time
 * and belongs to the same group [G] is saved with one request. Must only be used on the main thread.
 */
internal class AutoSaver<G, K, V>(
    private val scope: CoroutineScope,
    /** Throws if nothing of it, or not everything, was stored. */
    private val save: suspend (G, Map<K, V>) -> Unit,
    private val describe: (Exception) -> String,
    private val onStatus: (G, K, SaveStatus?) -> Unit,
) {
    private data class Change<G, V>(val group: G, val value: V)

    private val waiting = mutableMapOf<K, Pair<Change<G, V>, Job>>()
    private val ready = mutableMapOf<K, Change<G, V>>()
    private val failed = mutableMapOf<K, Change<G, V>>()
    private var worker: Job? = null
    private var changes = 0

    fun change(group: G, key: K, value: V) {
        forget(key)
        val job = scope.launch {
            delay(COOLDOWN_MILLIS)
            waiting.remove(key)?.let { (change, _) -> ready[key] = change }
            work()
        }
        waiting[key] = Change(group, value) to job
        onStatus(group, key, SaveStatus.Waiting(++changes))
    }

    /** For a tip that is incomplete or back at what is stored. A request that is already on its way still finishes. */
    fun cancel(group: G, key: K) {
        forget(key)
        onStatus(group, key, null)
    }

    /** Skips the break, and tries again what has failed. */
    fun saveNow() {
        waiting.forEach { (key, entry) ->
            entry.second.cancel()
            ready[key] = entry.first
        }
        waiting.clear()
        failed.forEach { (key, change) -> if (key !in ready) ready[key] = change }
        failed.clear()
        work()
    }

    /** Before the app closes or the session ends. */
    suspend fun finish() {
        saveNow()
        worker?.join()
    }

    private fun forget(key: K) {
        waiting.remove(key)?.second?.cancel()
        ready.remove(key)
        failed.remove(key)
    }

    private fun work() {
        if (worker?.isActive == true || ready.isEmpty()) return
        worker = scope.launch {
            while (ready.isNotEmpty()) {
                val group = ready.values.first().group
                val batch = ready.filterValues { it.group == group }
                batch.keys.forEach { ready.remove(it) }
                batch.keys.forEach { onStatus(group, it, SaveStatus.Saving) }
                if (!store(group, batch, isLast = batch.size == 1)) {
                    // One match that has started must not keep the others from being saved.
                    batch.forEach { (key, change) -> store(group, mapOf(key to change), isLast = true) }
                }
            }
        }
    }

    private suspend fun store(group: G, batch: Map<K, Change<G, V>>, isLast: Boolean): Boolean {
        val status = try {
            save(group, batch.mapValues { it.value.value })
            SaveStatus.Saved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val isRejected = e is KicktippException.TipsClosed || e is KicktippException.TipsNotSaved
            if (isRejected && !isLast) return false
            SaveStatus.Failed(describe(e))
        }
        batch.forEach { (key, change) ->
            // A newer change has its own status.
            if (key in waiting || key in ready) return@forEach
            if (status is SaveStatus.Failed) failed[key] = change
            onStatus(group, key, status)
        }
        return true
    }

    companion object {
        const val COOLDOWN_MILLIS = 2500L
    }
}
