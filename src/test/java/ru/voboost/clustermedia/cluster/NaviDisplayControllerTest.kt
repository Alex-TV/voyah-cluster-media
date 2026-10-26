package ru.voboost.clustermedia.cluster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.voboost.clustermedia.cluster.NaviDisplayController.Action

class NaviDisplayControllerTest {
    private val controller = NaviDisplayController("ru.yandex.yandexmaps")
    private val open = ClusterCategories.PRESENTATION_OPEN
    private val close = ClusterCategories.PRESENTATION_CLOSE

    @Test
    fun movesToClusterOnOpenAndBackOnClose() {
        assertEquals(Action.MoveToCluster(ClusterCategories.NAVI_FULL), controller.onPresentation(ClusterCategories.NAVI_FULL, open))
        assertEquals(Action.MoveToMain, controller.onPresentation(ClusterCategories.NAVI_FULL, close))
    }

    @Test
    fun switchingWindowsKeepsAppOnCluster() {
        controller.onPresentation(ClusterCategories.NAVI_FULL, open)
        assertEquals(Action.MoveToCluster(ClusterCategories.NAVI_SMALL), controller.onPresentation(ClusterCategories.NAVI_SMALL, open))
        assertNull(controller.onPresentation(ClusterCategories.NAVI_FULL, close))
        assertEquals(Action.MoveToMain, controller.onPresentation(ClusterCategories.NAVI_SMALL, close))
    }

    @Test
    fun closeWithoutOpenDoesNothing() {
        assertNull(controller.onPresentation(ClusterCategories.NAVI_FULL, close))
    }

    @Test
    fun ignoresOtherWindowsAndDisabledApp() {
        assertNull(controller.onPresentation(ClusterCategories.MEDIA_SMALL, open))
        assertNull(NaviDisplayController("").onPresentation(ClusterCategories.NAVI_FULL, open))
    }

    @Test
    fun closesOpenWindowWhenAppIsOnHeadUnitScreen() {
        controller.onPresentation(ClusterCategories.NAVI_FULL, open)
        assertEquals(ClusterCategories.NAVI_FULL, controller.windowToClose("Built-in Screen"))
    }

    @Test
    fun keepsWindowWhileAppIsOnClusterOrNotFound() {
        controller.onPresentation(ClusterCategories.NAVI_SMALL, open)
        assertNull(controller.windowToClose("Cluster-Navi-Display"))
        assertNull(controller.windowToClose(null))
    }

    @Test
    fun nothingToCloseWithoutOpenWindow() {
        assertNull(controller.windowToClose("Built-in Screen"))
        controller.onPresentation(ClusterCategories.NAVI_FULL, open)
        controller.onPresentation(ClusterCategories.NAVI_FULL, close)
        assertNull(controller.windowToClose("Built-in Screen"))
    }

    @Test
    fun closedAppClosesOpenWindowWithoutMoveBack() {
        controller.onPresentation(ClusterCategories.NAVI_SMALL, open)
        assertEquals(ClusterCategories.NAVI_SMALL, controller.onAppClosed())
        assertNull(controller.onPresentation(ClusterCategories.NAVI_SMALL, close))
        assertNull(controller.onAppClosed())
    }
}
