package ru.voboost.clustermedia.cluster

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

/**
 * Whether another app is running (open or minimized), from activity usage events since boot.
 * Needs the GET_USAGE_STATS app op, granted over adb (install.bat).
 */
object AppTasks {
    // A force-stopped app reports no "destroyed": events before its stop (wall clock) are ignored
    private val stoppedAt = ConcurrentHashMap<String, Long>()

    /** Usage event types (UsageEvents.Event) that tell the activity lifecycle. */
    const val ACTIVITY_RESUMED = 1
    const val ACTIVITY_PAUSED = 2
    const val ACTIVITY_STOPPED = 23
    const val ACTIVITY_DESTROYED = 24

    /** True if [packageName] has a live activity, null if usage access is not granted. */
    fun isRunning(
        context: Context,
        packageName: String,
    ): Boolean? = events(context, packageName)?.let(::hasLiveActivity)

    /** True if all live activities of [packageName] are stopped (not visible anywhere), null if usage access is not granted. */
    fun isStopped(
        context: Context,
        packageName: String,
    ): Boolean? = events(context, packageName)?.let(::allStopped)

    /** [packageName] was force-stopped at [time] (wall clock): its activities before that are gone. */
    fun onForceStopped(
        packageName: String,
        time: Long,
    ) {
        stoppedAt[packageName] = time
    }

    private fun events(
        context: Context,
        packageName: String,
    ): List<Pair<String, Int>>? {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        if (mode != AppOpsManager.MODE_ALLOWED) return null
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = usage.queryEvents(now - SystemClock.elapsedRealtime(), now)
        val since = stoppedAt[packageName] ?: 0L
        val list = ArrayList<Pair<String, Int>>()
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            if (event.packageName == packageName && event.timeStamp > since) {
                list.add(event.className.orEmpty() to event.eventType)
            }
        }
        return list
    }

    /** True if some activity's last lifecycle event in [events] (class name, type) is not "destroyed". */
    fun hasLiveActivity(events: List<Pair<String, Int>>): Boolean = lastEvents(events).values.any { it != ACTIVITY_DESTROYED }

    /** True if there are live activities in [events] and all of them are stopped. */
    fun allStopped(events: List<Pair<String, Int>>): Boolean {
        val live = lastEvents(events).values.filter { it != ACTIVITY_DESTROYED }
        return live.isNotEmpty() && live.all { it == ACTIVITY_STOPPED }
    }

    private fun lastEvents(events: List<Pair<String, Int>>): Map<String, Int> {
        val last = HashMap<String, Int>()
        for ((activity, type) in events) {
            if (type == ACTIVITY_RESUMED || type == ACTIVITY_PAUSED || type == ACTIVITY_STOPPED || type == ACTIVITY_DESTROYED) {
                last[activity] = type
            }
        }
        return last
    }
}
