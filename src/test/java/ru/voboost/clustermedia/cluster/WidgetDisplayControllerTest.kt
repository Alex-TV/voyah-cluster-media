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
        assertEquals(Action.MoveToWidget, controller.onCheck(true, true, false, null, false))
        assertTrue(controller.onWidget)
        assertNull(controller.onCheck(true, true, false, null, false))
    }

    @Test
    fun leavesAppOpenOnAScreen() {
        assertNull(controller.onCheck(true, true, false, "Built-in Screen", false))
        assertNull(controller.onCheck(true, true, false, "Cluster-Navi-Display", false))
        assertFalse(controller.onWidget)
    }

    @Test
    fun keepsAppSeenOnWidget() {
        assertNull(controller.onCheck(true, true, false, widget, false))
        assertTrue(controller.onWidget)
    }

    @Test
    fun movesAgainAfterAppWasOpenedElsewhere() {
        controller.onCheck(true, true, false, null, false)
        controller.onCheck(true, true, false, "Built-in Screen", false)
        assertEquals(Action.MoveToWidget, controller.onCheck(true, true, false, null, false))
    }

    @Test
    fun doesNotStartAppThatIsNotRunning() {
        assertNull(controller.onCheck(true, false, false, null, false))
        assertNull(controller.onCheck(true, null, false, null, false))
        assertFalse(controller.onWidget)
    }

    @Test
    fun idleWithoutWidgetDisplayOrWhileOnCluster() {
        assertNull(controller.onCheck(false, true, false, null, false))
        controller.onCheck(true, true, false, widget, false)
        assertNull(controller.onCheck(true, true, false, null, true))
        assertFalse(controller.onWidget)
    }

    @Test
    fun movesAgainWhenStoppedWithoutBeingSeenElsewhere() {
        controller.onCheck(true, true, false, null, false)
        assertNull(controller.onCheck(true, true, false, null, false))
        assertEquals(Action.MoveToWidget, controller.onCheck(true, true, true, null, false))
    }

    @Test
    fun tapOpensAppOnMain() {
        controller.onCheck(true, true, false, widget, false)
        assertEquals(Action.MoveToMain, controller.onTap())
        assertFalse(controller.onWidget)
    }

    @Test
    fun closedAppStaysOffTheCard() {
        controller.onCheck(true, true, false, widget, false)
        controller.onClosed()
        assertFalse(controller.onWidget)
        // Its activities before the stop are ignored: not running, nothing to move
        assertNull(controller.onCheck(true, false, false, null, false))
        assertFalse(controller.onWidget)
    }

    @Test
    fun disabledAppDoesNothing() {
        val disabled = WidgetDisplayController("")
        assertNull(disabled.onCheck(true, true, false, null, false))
        assertNull(disabled.onTap())
    }
}
