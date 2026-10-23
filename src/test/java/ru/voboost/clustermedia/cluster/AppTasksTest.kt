package ru.voboost.clustermedia.cluster

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTasksTest {
    @Test
    fun openOrMinimizedIsRunning() {
        assertTrue(AppTasks.hasLiveActivity(listOf("Map" to AppTasks.ACTIVITY_RESUMED)))
        assertTrue(AppTasks.hasLiveActivity(listOf("Map" to AppTasks.ACTIVITY_RESUMED, "Map" to AppTasks.ACTIVITY_STOPPED)))
    }

    @Test
    fun destroyedIsNotRunning() {
        val events = listOf("Map" to AppTasks.ACTIVITY_RESUMED, "Map" to AppTasks.ACTIVITY_STOPPED, "Map" to AppTasks.ACTIVITY_DESTROYED)
        assertFalse(AppTasks.hasLiveActivity(events))
        assertFalse(AppTasks.hasLiveActivity(emptyList()))
    }

    @Test
    fun anyLiveActivityCounts() {
        val events = listOf("Splash" to AppTasks.ACTIVITY_DESTROYED, "Map" to AppTasks.ACTIVITY_PAUSED, "Other" to 7)
        assertTrue(AppTasks.hasLiveActivity(events))
    }

    @Test
    fun stoppedOnlyWhenAllLiveActivitiesAreStopped() {
        assertTrue(AppTasks.allStopped(listOf("Map" to AppTasks.ACTIVITY_RESUMED, "Map" to AppTasks.ACTIVITY_STOPPED)))
        assertFalse(AppTasks.allStopped(listOf("Map" to AppTasks.ACTIVITY_STOPPED, "Map" to AppTasks.ACTIVITY_RESUMED)))
        assertFalse(AppTasks.allStopped(listOf("Map" to AppTasks.ACTIVITY_STOPPED, "Dialog" to AppTasks.ACTIVITY_PAUSED)))
        assertFalse(AppTasks.allStopped(listOf("Map" to AppTasks.ACTIVITY_DESTROYED)))
    }
}
