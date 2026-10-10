package ru.voboost.clustermedia.navi

import android.os.Handler
import android.os.Looper
import ru.voboost.clustermedia.cluster.ClusterMediaBridge
import ru.voboost.clustermedia.cluster.NaviTurn

/**
 * Chooses the hint for the cluster from the sources: the notification while the navigation app is in
 * background, its screen while it is open. Without both the hint is switched off after [OFF_DELAY_MS]:
 * switching between the sources or a redraw of the app must not blink the cluster.
 *
 * Main thread only.
 */
object NaviHub {
    private const val OFF_DELAY_MS = 1500L

    private val handler = Handler(Looper.getMainLooper())
    private var fromNotification: NaviTurn? = null
    private var fromScreen: NaviTurn? = null
    private var offPending = false

    private val off =
        Runnable {
            offPending = false
            ClusterMediaBridge.sendNavi(NaviTurn(guiding = false))
        }

    fun onNotification(turn: NaviTurn?) {
        fromNotification = turn
        publish()
    }

    fun onScreen(turn: NaviTurn?) {
        fromScreen = turn
        publish()
    }

    private fun publish() {
        val turn = fromNotification ?: fromScreen
        if (turn == null) {
            if (!offPending) {
                offPending = true
                handler.postDelayed(off, OFF_DELAY_MS)
            }
            return
        }
        offPending = false
        handler.removeCallbacks(off)
        ClusterMediaBridge.sendNavi(turn)
    }
}
