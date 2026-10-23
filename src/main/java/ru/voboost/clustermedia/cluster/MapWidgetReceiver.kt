package ru.voboost.clustermedia.cluster

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Tap on the launcher map card, sent by the voboost-script map-widget agent. By hand:
 *
 *     adb shell am broadcast -a ru.voboost.clustermedia.MAP_WIDGET_TAP -n ru.voboost.clustermedia/.cluster.MapWidgetReceiver
 */
class MapWidgetReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action == ClusterMediaBridge.ACTION_MAP_WIDGET_TAP) ClusterMediaBridge.onMapWidgetTap()
    }
}
