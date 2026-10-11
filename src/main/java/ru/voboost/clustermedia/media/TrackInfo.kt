package ru.voboost.clustermedia.media

import android.graphics.Bitmap

/**
 * Currently mirrored track.
 *
 * @property packageName app that owns the media session
 * @property cover album art, null if the app provides none (or it is still loading)
 * @property durationMs track length, 0 if unknown
 * @property positionMs playback position at [positionTime], -1 if unknown
 * @property positionTime SystemClock.elapsedRealtime of [positionMs]
 * @property speed playback speed for extrapolating the position
 */
data class TrackInfo(
    val packageName: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val playing: Boolean,
    val cover: Bitmap? = null,
    val durationMs: Long = 0,
    val positionMs: Long = -1,
    val positionTime: Long = 0,
    val speed: Float = 1f,
) {
    /** Played part of the track (0..1) at [now] (elapsedRealtime), null if unknown. */
    fun progress(now: Long): Float? = position(now)?.let { it.toFloat() / durationMs }

    /** Playback position in ms at [now] (elapsed realtime), within the duration; null if unknown. */
    fun position(now: Long): Long? {
        if (durationMs <= 0 || positionMs < 0) return null
        val position = if (playing) positionMs + ((now - positionTime) * speed).toLong() else positionMs
        return position.coerceIn(0, durationMs)
    }

    /** True if the text part shown by the native cluster card differs. */
    fun textDiffers(other: TrackInfo?): Boolean =
        other == null ||
            title != other.title ||
            artist != other.artist ||
            album != other.album ||
            playing != other.playing
}
