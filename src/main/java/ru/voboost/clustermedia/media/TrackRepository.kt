package ru.voboost.clustermedia.media

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

/**
 * In-process holder of the current track. Listeners are called on the main thread.
 */
object TrackRepository {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(TrackInfo?) -> Unit>()

    /** Current track or null if no allowed session is active. */
    @Volatile
    var current: TrackInfo? = null
        private set

    /** Publishes a new state; no-op if unchanged. */
    fun update(track: TrackInfo?) {
        if (track == current) return
        current = track
        mainHandler.post { listeners.forEach { it(track) } }
    }

    /** Adds [listener] and immediately delivers the current state. */
    fun addListener(listener: (TrackInfo?) -> Unit) {
        listeners.add(listener)
        val track = current
        mainHandler.post { if (listener in listeners) listener(track) }
    }

    fun removeListener(listener: (TrackInfo?) -> Unit) {
        listeners.remove(listener)
    }
}
