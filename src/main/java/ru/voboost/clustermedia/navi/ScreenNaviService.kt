package ru.voboost.clustermedia.navi

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import ru.voboost.clustermedia.cluster.NaviTurn
import ru.voboost.clustermedia.config.ClusterMediaConfig

/**
 * Reads the maneuver panel of a navigation app while it is open on a screen (its notification has no
 * hint then): texts from the views, the arrow from a screenshot of its image view. Windows of all
 * displays are searched; the display of the found panel is kept with it.
 *
 * Enabled once over adb (see README).
 */
class ScreenNaviService : AccessibilityService() {
    companion object {
        private const val TAG = "ScreenNaviService"
        private const val READ_DELAY_MS = 300L

        /** Arrow is taken again at least this often even if the street did not change. */
        private const val ARROW_REFRESH_MS = 3000L

        @Volatile
        private var instance: ScreenNaviService? = null

        /** Called on the main thread when windows are added, removed or moved between displays. */
        @Volatile
        var onWindowsChanged: (() -> Unit)? = null

        /** True while the service is enabled and connected. */
        val isAvailable: Boolean get() = instance != null

        /** Display with a window of [packageName], null if it has none on any display (minimized). */
        fun displayOf(packageName: String): Int? =
            instance?.run {
                runCatching { allWindows().firstOrNull { (_, w) -> w.root?.packageName?.toString() == packageName }?.first }
                    .getOrNull()
            }
    }

    /** Maneuver panel found on a screen. */
    private data class Panel(
        val app: NaviAppConfig,
        val displayId: Int,
        val distanceM: Int,
        val road: String,
        val arrowBounds: Rect?,
    )

    private val handler = Handler(Looper.getMainLooper())
    private var apps: List<NaviAppConfig> = emptyList()
    private var unknownIcon = ClusterMediaConfig.DEFAULT_NAVI_UNKNOWN_ICON
    private var icon: Int? = null
    private var iconRoad: String? = null
    private var iconTime = 0L
    private var screenshotPending = false
    private var lastPanel: Panel? = null

    private var readPending = false

    private val read =
        Runnable {
            readPending = false
            readScreen()
        }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val config = ClusterMediaConfig.load(this)
        apps = if (config.naviEnabled) config.naviApps.filter { it.screen != null } else emptyList()
        unknownIcon = config.naviUnknownIcon
        Log.i(TAG, "Reading maneuver panels of ${apps.map { it.packageName }}")
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) onWindowsChanged?.invoke()
        if (apps.isEmpty()) return
        val pkg = event.packageName?.toString()
        // Window changes have no package: the app may have been closed or moved
        if (pkg != null && apps.none { it.packageName == pkg }) return
        // Throttle, not debounce: while driving the app changes its views all the time
        if (readPending) return
        readPending = true
        handler.postDelayed(read, READ_DELAY_MS)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        handler.removeCallbacks(read)
        readPending = false
        NaviHub.onScreen(null)
        super.onDestroy()
    }

    private fun readScreen() {
        val panel = findPanel()
        lastPanel = panel
        if (panel == null) {
            NaviHub.onScreen(null)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (panel.road != iconRoad || icon == null || now - iconTime > ARROW_REFRESH_MS) takeArrow(panel)
        // A new maneuver waits for its arrow instead of showing the previous or unknown one
        if (panel.road != iconRoad && screenshotPending) return
        publish(panel)
    }

    private fun publish(panel: Panel) {
        NaviHub.onScreen(
            NaviTurn(
                guiding = true,
                iconId = (if (panel.road == iconRoad) icon else null) ?: unknownIcon,
                distanceM = panel.distanceM,
                turnRoad = panel.road,
            ),
        )
    }

    private fun findPanel(): Panel? {
        for ((displayId, window) in allWindows()) {
            val root = window.root ?: continue
            val app = apps.firstOrNull { it.packageName == root.packageName?.toString() } ?: continue
            val screen = app.screen ?: continue
            val distanceText = text(root, app, screen.distance) ?: continue
            val unitText = if (screen.unit.isEmpty()) "" else text(root, app, screen.unit).orEmpty()
            val distance = DistanceParser.meters(distanceText + unitText) ?: continue
            val arrow =
                node(root, app, screen.maneuverImage)?.let { node ->
                    Rect().also { node.getBoundsInScreen(it) }.takeIf { !it.isEmpty }
                }
            return Panel(app, displayId, distance, text(root, app, screen.road).orEmpty(), arrow)
        }
        return null
    }

    private fun allWindows(): List<Pair<Int, AccessibilityWindowInfo>> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val all = windowsOnAllDisplays
            (0 until all.size()).flatMap { i -> all.valueAt(i).map { all.keyAt(i) to it } }
        } else {
            windows.map { Display.DEFAULT_DISPLAY to it }
        }

    private fun node(
        root: AccessibilityNodeInfo,
        app: NaviAppConfig,
        id: String,
    ): AccessibilityNodeInfo? =
        if (id.isEmpty()) {
            null
        } else {
            root.findAccessibilityNodeInfosByViewId("${app.packageName}:id/$id").firstOrNull { it.isVisibleToUser }
        }

    private fun text(
        root: AccessibilityNodeInfo,
        app: NaviAppConfig,
        id: String,
    ): String? = node(root, app, id)?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    private fun takeArrow(panel: Panel) {
        val bounds = panel.arrowBounds ?: return
        if (screenshotPending || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        screenshotPending = true
        takeScreenshot(
            panel.displayId,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    screenshotPending = false
                    val buffer = screenshot.hardwareBuffer
                    val arrow =
                        runCatching {
                            Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)?.let { full ->
                                val r = Rect(bounds)
                                if (!r.intersect(0, 0, full.width, full.height)) null else Bitmap.createBitmap(full, r.left, r.top, r.width(), r.height())
                            }
                        }.onFailure { Log.w(TAG, "Arrow crop failed", it) }.getOrNull()
                    buffer.close()
                    val matched = arrow?.let { ManeuverMatcher.of(this@ScreenNaviService, panel.app).matchScreen(it) }
                    if (matched == null) Log.w(TAG, "Arrow on screen not recognized")
                    icon = matched
                    iconRoad = panel.road
                    iconTime = SystemClock.elapsedRealtime()
                    // Publish with the new arrow if the panel is still there
                    lastPanel?.let { publish(it) }
                }

                override fun onFailure(errorCode: Int) {
                    screenshotPending = false
                    Log.w(TAG, "Screenshot failed: $errorCode")
                }
            },
        )
    }
}
