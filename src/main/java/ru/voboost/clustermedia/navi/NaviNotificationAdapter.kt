package ru.voboost.clustermedia.navi

import android.content.Context
import android.graphics.Bitmap
import android.service.notification.StatusBarNotification
import android.util.Log
import android.widget.FrameLayout
import android.widget.ImageView
import ru.voboost.clustermedia.cluster.NaviTurn
import ru.voboost.clustermedia.notify.ViewTree

/**
 * Turns navigation notifications of the apps in [apps] into cluster hints: distance and street from the
 * extras, maneuver from the arrow image. Reports null when the notification goes away or stops showing
 * a distance (route finished or the app is open on screen).
 *
 * Must be called on the main thread (RemoteViews inflation).
 */
class NaviNotificationAdapter(
    private val context: Context,
    private val apps: List<NaviAppConfig>,
    private val unknownIcon: Int,
    private val send: (NaviTurn?) -> Unit,
) {
    companion object {
        private const val TAG = "NaviNotificationAdapter"
    }

    private var activeKey: String? = null

    fun onPosted(sbn: StatusBarNotification) {
        val app = apps.firstOrNull { it.packageName == sbn.packageName } ?: return
        val extras = sbn.notification.extras
        val distance = DistanceParser.meters(extras.getCharSequence(app.distanceExtra)?.toString())
        if (distance == null) {
            // "Navigator started" without a route
            if (sbn.key == activeKey) stop()
            return
        }
        val image = maneuverImage(sbn, app)
        val icon = image?.let { ManeuverMatcher.of(context, app).match(it) }
        if (icon == null) Log.w(TAG, "Unknown maneuver arrow (image: ${image != null}), using $unknownIcon")
        activeKey = sbn.key
        send(
            NaviTurn(
                guiding = true,
                iconId = icon ?: unknownIcon,
                distanceM = distance,
                turnRoad = extras.getCharSequence(app.roadExtra)?.toString().orEmpty(),
            ),
        )
    }

    fun onRemoved(sbn: StatusBarNotification) {
        if (sbn.key == activeKey) stop()
    }

    private fun stop() {
        activeKey = null
        send(null)
    }

    private fun maneuverImage(
        sbn: StatusBarNotification,
        app: NaviAppConfig,
    ): Bitmap? {
        val views = sbn.notification.contentView ?: sbn.notification.bigContentView ?: return null
        val root =
            runCatching { views.apply(context, FrameLayout(context)) }
                .onFailure { Log.w(TAG, "Notification view not inflated", it) }
                .getOrNull() ?: return null
        val image = ViewTree.find(root, app.maneuverView) as? ImageView ?: return null
        return image.drawable?.let { ViewTree.bitmap(it) }
    }
}
