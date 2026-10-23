package ru.voboost.clustermedia.cluster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.voboost.clustermedia.cluster.WidgetDisplayController.Action

class WidgetDisplayControllerTest {
    private val controller = WidgetDisplayController("ru.yandex.yandexmaps")
    private val widget = WidgetDisplayController.WIDGET_DISPLAY_NAME

    @Test
    fun movesMinimizedAppToWidgetOnce() {
        assertEquals(Action.MoveToWidget, controller.onCheck(true, true, null, false))
        assertTrue(controller.onWidget)
        assertNull(controller.onCheck(true, true, null, false))
    }

    @Test
    fun leavesAppOpenOnAScreen() {
        assertNull(controller.onCheck(true, true, "Built-in Screen", false))
        assertNull(controller.onCheck(true, true, "Cluster-Navi-Display", false))
        assertFalse(controller.onWidget)
    }

    @Test
    fun keepsAppSeenOnWidget() {
        assertNull(controller.onCheck(true, true, widget, false))
        assertTrue(controller.onWidget)
    }

    @Test
    fun movesAgainAfterAppWasOpenedElsewhere() {
        controller.onCheck(true, true, null, false)
        controller.onCheck(true, true, "Built-in Screen", false)
        assertEquals(Action.MoveToWidget, controller.onCheck(true, true, null, false))
    }

    @Test
    fun doesNotStartAppThatIsNotRunning() {
        assertNull(controller.onCheck(true, false, null, false))
        assertNull(controller.onCheck(true, null, null, false))
        assertFalse(controller.onWidget)
    }

    @Test
    fun idleWithoutWidgetDisplayOrWhileOnCluster() {
        assertNull(controller.onCheck(false, true, null, false))
        controller.onCheck(true, true, widget, false)
        assertNull(controller.onCheck(true, true, null, true))
        assertFalse(controller.onWidget)
    }

    @Test
    fun tapOpensAppOnMain() {
        controller.onCheck(true, true, widget, false)
        assertEquals(Action.MoveToMain, controller.onTap())
        assertFalse(controller.onWidget)
    }

    @Test
    fun disabledAppDoesNothing() {
        val disabled = WidgetDisplayController("")
        assertNull(disabled.onCheck(true, true, null, false))
        assertNull(disabled.onTap())
    }
}
