package ru.voboost.clustermedia.cluster

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import android.os.SystemClock

/**
 * Whether another app is running (open or minimized), from activity usage events since boot.
 * Needs the GET_USAGE_STATS app op, granted over adb (install.bat).
 */
object AppTasks {
    /** Usage event types (UsageEvents.Event) that tell the activity lifecycle. */
    const val ACTIVITY_RESUMED = 1
    const val ACTIVITY_PAUSED = 2
    const val ACTIVITY_STOPPED = 23
    const val ACTIVITY_DESTROYED = 24

    /** True if [packageName] has a live activity, null if usage access is not granted. */
    fun isRunning(
        context: Context,
        packageName: String,
    ): Boolean? {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        if (mode != AppOpsManager.MODE_ALLOWED) return null
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = usage.queryEvents(now - SystemClock.elapsedRealtime(), now)
        val list = ArrayList<Pair<String, Int>>()
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            if (event.packageName == packageName) list.add(event.className.orEmpty() to event.eventType)
        }
        return hasLiveActivity(list)
    }

    /** True if some activity's last lifecycle event in [events] (class name, type) is not "destroyed". */
    fun hasLiveActivity(events: List<Pair<String, Int>>): Boolean {
        val last = HashMap<String, Int>()
        for ((activity, type) in events) {
            if (type == ACTIVITY_RESUMED || type == ACTIVITY_PAUSED || type == ACTIVITY_STOPPED || type == ACTIVITY_DESTROYED) {
                last[activity] = type
            }
        }
        return last.values.any { it != ACTIVITY_DESTROYED }
    }
}
