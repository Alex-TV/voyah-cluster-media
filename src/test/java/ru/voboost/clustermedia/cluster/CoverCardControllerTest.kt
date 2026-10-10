package ru.voboost.clustermedia.cluster

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.voboost.clustermedia.cluster.CoverCardController.Action

class CoverCardControllerTest {
    private val controller = CoverCardController(enabled = true)

    @Test
    fun startsActivityForMediaDisplay() {
        assertEquals(listOf(Action.START_ACTIVITY), controller.onClusterActivityState(ClusterCategories.MEDIA, false))
        assertEquals(emptyList<Action>(), controller.onClusterActivityState(ClusterCategories.MEDIA, false))
    }

    @Test
    fun bringsActivityToFrontWhenStockCardResumes() {
        controller.onClusterActivityState(ClusterCategories.MEDIA, true)
        assertEquals(listOf(Action.START_ACTIVITY), controller.onClusterActivityState(ClusterCategories.MEDIA, true))
    }

    @Test
    fun ignoresOtherCategories() {
        assertEquals(emptyList<Action>(), controller.onClusterActivityState("qg.car.cluster.NAVI", true))
        assertEquals(emptyList<Action>(), controller.onPresentation("qg.car.cluster.NAVI_FULL", ClusterCategories.PRESENTATION_OPEN))
    }

    @Test
    fun notifiesReadyWhenRequestedAndVisible() {
        controller.onClusterActivityState(ClusterCategories.MEDIA, true)
        assertEquals(
            listOf(Action.START_ACTIVITY),
            controller.onPresentation(ClusterCategories.MEDIA_SMALL, ClusterCategories.PRESENTATION_OPEN),
        )
        assertEquals(listOf(Action.NOTIFY_READY), controller.onCardVisible(true))
    }

    @Test
    fun bringsToFrontAndNotifiesWhenVisibleBeforeRequest() {
        controller.onCardVisible(true)
        assertEquals(
            listOf(Action.START_ACTIVITY, Action.NOTIFY_READY),
            controller.onPresentation(ClusterCategories.MEDIA_SMALL, ClusterCategories.PRESENTATION_OPEN),
        )
    }

    @Test
    fun closeRequestStopsNotifying() {
        controller.onCardVisible(true)
        controller.onPresentation(ClusterCategories.MEDIA_SMALL, ClusterCategories.PRESENTATION_OPEN)
        assertEquals(emptyList<Action>(), controller.onPresentation(ClusterCategories.MEDIA_SMALL, ClusterCategories.PRESENTATION_CLOSE))
        assertEquals(emptyList<Action>(), controller.onCardVisible(true))
    }

    @Test
    fun restartsActivityAfterReconnectOrDestroy() {
        controller.onClusterActivityState(ClusterCategories.MEDIA, false)
        controller.onServiceConnection()
        assertEquals(listOf(Action.START_ACTIVITY), controller.onClusterActivityState(ClusterCategories.MEDIA, false))
        controller.onCardDestroyed()
        assertEquals(listOf(Action.START_ACTIVITY), controller.onClusterActivityState(ClusterCategories.MEDIA, false))
    }

    @Test
    fun disabledDoesNothing() {
        val disabled = CoverCardController(enabled = false)
        assertEquals(emptyList<Action>(), disabled.onClusterActivityState(ClusterCategories.MEDIA, true))
        disabled.onCardVisible(true)
        assertEquals(emptyList<Action>(), disabled.onPresentation(ClusterCategories.MEDIA_SMALL, ClusterCategories.PRESENTATION_OPEN))
    }
}
