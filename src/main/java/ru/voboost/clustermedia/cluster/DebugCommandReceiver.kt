package ru.voboost.clustermedia.cluster

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * adb commands for testing in the car:
 *
 *     adb shell am broadcast -a ru.voboost.clustermedia.SHOW_CARD -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
 *     adb shell am broadcast -a ru.voboost.clustermedia.HIDE_CARD -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
 *     adb shell am broadcast -a ru.voboost.clustermedia.RESEND -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
 *
 * Turn-by-turn hint (icon: Baidu maneuver code, distance in meters) and guidance off:
 *
 *     adb shell am broadcast -a ru.voboost.clustermedia.NAVI_TEST --ei icon 3 --ei distance 300 --es road Street
 *         -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
 *     adb shell am broadcast -a ru.voboost.clustermedia.NAVI_OFF -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
 *
 * Navigation app on the cluster navigation display and back (package default: Yandex Maps):
 *
 *     adb shell am broadcast -a ru.voboost.clustermedia.APP_TO_CLUSTER --es package ru.yandex.yandexmaps
 *         --es category qg.car.cluster.NAVI_FULL -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
 *     adb shell am broadcast -a ru.voboost.clustermedia.APP_TO_MAIN -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
 *
 * Measuring ruler on a cluster display (default: navigation display, full window):
 *
 *     adb shell am broadcast -a ru.voboost.clustermedia.CALIBRATE --es category qg.car.cluster.NAVI
 *         --es window qg.car.cluster.NAVI_FULL -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
 */
class DebugCommandReceiver : BroadcastReceiver() {
    companion object {
        private const val DEFAULT_NAVI_APP = "ru.yandex.yandexmaps"
    }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.action) {
            "ru.voboost.clustermedia.SHOW_CARD" -> ClusterMediaBridge.requestCard(show = true)
            "ru.voboost.clustermedia.HIDE_CARD" -> ClusterMediaBridge.requestCard(show = false)
            "ru.voboost.clustermedia.RESEND" -> ClusterMediaBridge.resend()
            "ru.voboost.clustermedia.NAVI_TEST" ->
                ClusterMediaBridge.sendNavi(
                    NaviTurn(
                        guiding = true,
                        iconId = intent.getIntExtra("icon", 3),
                        distanceM = intent.getIntExtra("distance", 300),
                        turnRoad = intent.getStringExtra("road") ?: "Test",
                    ),
                )
            "ru.voboost.clustermedia.NAVI_OFF" -> ClusterMediaBridge.sendNavi(NaviTurn(guiding = false))
            "ru.voboost.clustermedia.APP_TO_CLUSTER" ->
                ClusterMediaBridge.moveAppToCluster(
                    intent.getStringExtra("package") ?: DEFAULT_NAVI_APP,
                    intent.getStringExtra("category") ?: ClusterCategories.NAVI_FULL,
                )
            "ru.voboost.clustermedia.CALIBRATE" ->
                ClusterMediaBridge.showCalibration(
                    intent.getStringExtra("category") ?: ClusterCategories.NAVI,
                    intent.getStringExtra("window") ?: ClusterCategories.NAVI_FULL,
                )
            "ru.voboost.clustermedia.APP_TO_MAIN" -> ClusterMediaBridge.moveAppToMain(intent.getStringExtra("package") ?: DEFAULT_NAVI_APP)
        }
    }
}
