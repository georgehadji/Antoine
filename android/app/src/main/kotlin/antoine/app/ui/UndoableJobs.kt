package antoine.app.ui

import antoine.app.Job
import antoine.app.JobRepository
import antoine.app.finished
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the user can still take back. */
sealed interface Undo {
    data class Cancelled(val id: String) : Undo

    data class Removed(val jobs: List<Job>) : Undo
}

/** Cancelling and removing downloads, with the offer to take the last one back. [onResumed]: a cancelled one is queued again. */
class UndoableJobs(private val jobs: JobRepository, private val onResumed: (Job) -> Unit) {
    private val latest = MutableStateFlow<Undo?>(null)
    val offer: StateFlow<Undo?> = latest.asStateFlow()

    fun cancel(id: String) {
        if (jobs.cancel(id)) latest.value = Undo.Cancelled(id)
    }

    /** Takes ended downloads off the list. */
    fun remove(ids: Set<String>) {
        val removed = jobs.remove(ids)
        if (removed.isNotEmpty()) latest.value = Undo.Removed(removed)
    }

    fun removeFinished() = remove(jobs.jobs.value.filter { it.state.finished }.map { it.id }.toSet())

    /** The [offer] is over. [takeBack]: the user took it. */
    fun end(offer: Undo, takeBack: Boolean) {
        latest.compareAndSet(offer, null)
        if (!takeBack) return
        when (offer) {
            is Undo.Removed -> jobs.restore(offer.jobs)
            is Undo.Cancelled -> if (jobs.retry(offer.id)) jobs.get(offer.id)?.let(onResumed)
        }
    }
}
