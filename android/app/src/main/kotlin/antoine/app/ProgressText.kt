package antoine.app

import android.content.res.Resources
import antoine.core.Step
import antoine.core.format.formatBytes
import antoine.core.format.timeLeft
import kotlin.time.Duration

/** How a running job is going, in words: the same on its card, on its own screen and in the notification. */
internal fun progressText(res: Resources, state: JobState.Running): String {
    if (state.waiting != null) {
        return res.getString(
            when (state.waiting) {
                Waiting.Network -> R.string.waiting_network
                Waiting.Wifi -> R.string.waiting_wifi
                Waiting.Stalled -> R.string.waiting_stalled
            },
        )
    }
    val video = if (state.item != null && state.items != null) res.getString(R.string.item_of, state.item, state.items) else null
    return listOfNotNull(video, step(res, state) ?: amount(res, state)).joinToString(SEPARATOR)
}

private fun step(res: Resources, state: JobState.Running): String? = when (state.step) {
    null -> null
    Step.Joining -> res.getString(R.string.step_joining)
    Step.MakingMp3 -> res.getString(R.string.step_mp3)
    Step.Finishing -> res.getString(R.string.step_finishing)
}

private fun amount(res: Resources, state: JobState.Running): String {
    if (state.downloaded <= 0) return res.getString(R.string.starting)
    val done = formatBytes(state.downloaded.toDouble())
    val total = state.total?.takeIf { it > 0 }
    val speed = formatBytes(state.bytesPerSecond ?: 0.0)
    // in a playlist it would be the time left of this video, not of the download
    val left = if (state.items == null) timeLeft(state.downloaded, total, state.bytesPerSecond) else null
    return listOfNotNull(
        if (total == null) done else res.getString(R.string.downloaded_of, done, formatBytes(total.toDouble())),
        if (speed.isEmpty()) null else res.getString(R.string.speed, speed),
        left?.let { left(res, it) },
    ).joinToString(SEPARATOR)
}

private fun left(res: Resources, time: Duration): String = time.toComponents { hours, minutes, seconds, _ ->
    when {
        hours > 0 -> res.getString(R.string.left_hours, hours, minutes)
        minutes > 0 -> res.getString(R.string.left_minutes, minutes)
        else -> res.getString(R.string.left_seconds, seconds)
    }
}

private const val SEPARATOR = " · "
