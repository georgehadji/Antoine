package antoine.core.format

import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * How long a download still takes, rounded up so that it stays calm: to a minute, and to 5 seconds within the last
 * one. Null without a size and a speed, and past a day, where it says nothing useful.
 */
fun timeLeft(downloaded: Long, total: Long?, bytesPerSecond: Double?): Duration? {
    if (total == null || downloaded >= total) return null
    if (bytesPerSecond == null || !bytesPerSecond.isFinite() || bytesPerSecond <= 0) return null
    val seconds = (total - downloaded) / bytesPerSecond
    if (seconds > 1.days.inWholeSeconds) return null
    val step = if (seconds > 55) 60 else 5
    return (ceil(seconds / step).toLong() * step).seconds
}

/** "3:20" or "1:02:03" for a length in seconds; empty when there is none. Ports `formatDuration` (format.ts). */
fun formatDuration(seconds: Double): String {
    if (!seconds.isFinite() || seconds <= 0) return ""
    val total = Math.round(seconds) // half up, as JavaScript's Math.round does for positive numbers
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val secs = total % 60
    val ss = secs.toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$ss" else "$minutes:$ss"
}
