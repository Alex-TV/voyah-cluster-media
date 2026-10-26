package ru.voboost.clustermedia.cluster

import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Display
import com.qinggan.cluster.info.MediaSrcType
import ru.voboost.clustermedia.config.ClusterMediaConfig
import ru.voboost.clustermedia.media.TrackInfo
import ru.voboost.clustermedia.media.TrackRepository
import ru.voboost.clustermedia.navi.ScreenNaviService
import ru.voboost.clustermedia.ui.CalibrationActivity
import ru.voboost.clustermedia.ui.ClusterCardActivity

/**
 * Connects the current track to the instrument cluster:
 * text goes to the native media card (updateMediaSrcInfo), the cover is shown by
 * [ClusterCardActivity] on the cluster media display.
 *
 * Runs on its own thread; public methods may be called from any thread.
 */
object ClusterMediaBridge : ClusterClient.Listener {
    private const val TAG = "ClusterMediaBridge"
    private const val APP_READY_DELAY_MS = 1500L
    private const val MOVE_BACK_DELAY_MS = 1000L
    private const val CLUSTER_DISPLAY_PREFIX = "Cluster-"

    // The app needs a moment to move to the cluster display before its display is checked
    private const val NAVI_APP_CHECK_DELAY_MS = 3000L

    // The check runs on window changes; this one only backs up a missed event (remove after real use)
    private const val NAVI_APP_FALLBACK_CHECK_MS = 10_000L
    private val NAVI_WINDOWS = setOf(ClusterCategories.NAVI_FULL, ClusterCategories.NAVI_SMALL)

    /** Tap on the launcher map card (voboost-script map-widget agent). */
    const val ACTION_MAP_WIDGET_TAP = "ru.voboost.clustermedia.MAP_WIDGET_TAP"

    // Tells the map-widget agent whether the navigation app is on the card, so it hides the placeholder
    private const val ACTION_MAP_WIDGET_STATE = "ru.voboost.clustermedia.MAP_WIDGET_STATE"
    private const val EXTRA_ACTIVE = "active"
    private const val LAUNCHER_PACKAGE = "com.qinggan.app.launcher"

    // Right away: the app must reach the card before the system stops it after a minimize (about 0.6 s),
    // a stopped app restarts its map renderer. Checks queued for one burst of window changes collapse into one
    private const val WIDGET_CHECK_DEBOUNCE_MS = 0L

    // After a move the app window needs a moment to show up on its new display
    private const val WIDGET_MOVE_DELAY_MS = 3000L

    // The check runs on window and display changes; this one only backs up a missed event
    private const val WIDGET_FALLBACK_CHECK_MS = 10_000L

    private val thread = HandlerThread("cluster-media").apply { start() }
    private val handler = Handler(thread.looper)

    private var appContext: Context? = null
    private var client: ClusterClient? = null
    private var config = ClusterMediaConfig()
    private var sourceType = MediaSrcType.NetworkMusic
    private var cover = CoverCardController(enabled = false)
    private var naviDisplay = NaviDisplayController("")
    private var widget = WidgetDisplayController("")
    private var track: TrackInfo? = null
    private var sentTrack: TrackInfo? = null
    private var sentOnce = false
    private var navi: NaviTurn? = null
    private var naviGuiding = false

    /** Visible part of the media display for the current cluster theme. */
    @Volatile
    var cardWindow: CardWindow = CardWindow.SIMPLE
        private set

    /** Called on the bridge thread when [cardWindow] changes; set by the visible card. */
    @Volatile
    var cardWindowListener: (() -> Unit)? = null

    /** Status for the settings screen. */
    @Volatile
    var status: String = "stopped"
        private set

    private val trackListener: (TrackInfo?) -> Unit = { newTrack -> handler.post { onTrack(newTrack) } }

    // Sent by the head unit settings after the theme property is written
    private val themeReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                Log.i(TAG, "Head unit theme changed")
                updateNaviTheme()
            }
        }

    // Sent by the system on a force stop (dock close button, app settings); the stopped app reports no
    // "destroyed", so without it the app would be taken as minimized and started again by a move
    private val stopReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                val pkg = intent.data?.schemeSpecificPart ?: return
                onAppStopped(pkg)
            }
        }

    /** Starts mirroring with [config]; restarts if already running. */
    fun start(
        context: Context,
        config: ClusterMediaConfig,
    ) {
        handler.post {
            stopInternal()
            appContext = context.applicationContext
            this.config = config
            sourceType = MediaSrcInfoFactory.sourceType(config.sourceType)
            cover = CoverCardController(config.coverEnabled)
            naviDisplay = NaviDisplayController(config.naviClusterApp)
            widget = WidgetDisplayController(config.widgetApp)
            client = ClusterClient(context.applicationContext, handler, this).also { it.start() }
            TrackRepository.addListener(trackListener)
            appContext?.registerReceiver(themeReceiver, IntentFilter(HeadUnitTheme.ACTION_CHANGED), null, handler)
            val stopFilter = IntentFilter(Intent.ACTION_PACKAGE_RESTARTED).apply { addDataScheme("package") }
            appContext?.registerReceiver(stopReceiver, stopFilter, null, handler)
            ScreenNaviService.onWindowsChanged = { handler.post(onWindowsChanged) }
            appContext?.getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, handler)
            updateWidgetDisplay()
            status = "connecting"
        }
    }

    fun stop() {
        handler.post { stopInternal() }
    }

    /** Called by [ClusterCardActivity] from onStart/onStop. */
    fun onCardVisible(visible: Boolean) {
        handler.post { perform(cover.onCardVisible(visible)) }
    }

    /** Called by [ClusterCardActivity] from onDestroy. */
    fun onCardDestroyed() {
        handler.post { cover.onCardDestroyed() }
    }

    /** Manual request to switch the cluster to the media window (adb testing). */
    fun requestCard(show: Boolean) {
        handler.post {
            val state = if (show) ClusterCategories.PRESENTATION_OPEN else ClusterCategories.PRESENTATION_CLOSE
            client?.requestPresentation(ClusterCategories.MEDIA_SMALL, state)
                ?.onFailure { Log.e(TAG, "requestPresentation failed", it) }
            perform(cover.onPresentation(ClusterCategories.MEDIA_SMALL, state))
        }
    }

    /** Sends a turn-by-turn hint to the cluster (only if it changed). */
    fun sendNavi(turn: NaviTurn) {
        handler.post {
            if (turn == navi) return@post
            navi = turn
            sendNaviInternal()
        }
    }

    /**
     * Starts the launcher activity of [packageName] on the cluster navigation display and tells the cluster
     * that the [category] window is ready.
     */
    fun moveAppToCluster(
        packageName: String,
        category: String,
    ) {
        handler.post {
            val client = client ?: return@post
            val intent = appContext?.packageManager?.getLaunchIntentForPackage(packageName) ?: return@post
            client.startClusterActivity(intent.addCategory(ClusterCategories.NAVI))
                .onSuccess { Log.i(TAG, "$packageName start on cluster requested") }
                .onFailure { Log.e(TAG, "startClusterActivity $packageName failed", it) }
            // No callback when the app is drawn there: give it time like a cold start
            val ready =
                Runnable {
                    naviReady.remove(category)
                    client.notifyReadyToShow(category)
                }
            naviReady.put(category, ready)?.let(handler::removeCallbacks)
            handler.postDelayed(ready, APP_READY_DELAY_MS)
        }
    }

    // A late "ready" switches the cluster back to the navigation surface: after a quick switch to the media
    // window the cover card is replaced by the last navigation frame
    private fun cancelNaviReady(category: String?) {
        if (category != null) {
            naviReady.remove(category)?.let(handler::removeCallbacks)
        } else {
            naviReady.values.forEach(handler::removeCallbacks)
            naviReady.clear()
        }
    }

    /** Shows the measuring ruler on the cluster display of [category] and reports the [window] ready. */
    fun showCalibration(
        category: String,
        window: String,
    ) {
        handler.post {
            val client = client ?: return@post
            val context = appContext ?: return@post
            val intent = Intent().setComponent(ComponentName(context, CalibrationActivity::class.java)).addCategory(category)
            client.startClusterActivity(intent).onFailure { Log.e(TAG, "Calibration start failed", it) }
            handler.postDelayed({ client.notifyReadyToShow(window) }, APP_READY_DELAY_MS)
        }
    }

    /** Moves [packageName] back to the main display. */
    fun moveAppToMain(packageName: String) {
        handler.post { moveAppTo(packageName, Display.DEFAULT_DISPLAY) }
    }

    // A single start moves the existing task to the display (startActivities does not)
    private fun moveAppTo(
        packageName: String,
        displayId: Int,
    ) {
        val context = appContext ?: return
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options.toBundle()) }
            .onSuccess { Log.i(TAG, "$packageName moved to display $displayId") }
            .onFailure { Log.e(TAG, "Moving $packageName to display $displayId failed", it) }
    }

    /** Sends the current track text again. */
    fun resend() {
        handler.post { sendText(force = true) }
    }

    override fun onServiceConnected() {
        status = "connected"
        updateCardWindow()
        updateNaviTheme()
        perform(cover.onServiceConnection())
        sendText(force = true)
        sendNaviInternal()
    }

    override fun onServiceDisconnected() {
        status = "connecting"
        naviGuiding = false
        perform(cover.onServiceConnection())
    }

    override fun onClusterConnect(connected: Boolean) {
        Log.i(TAG, "Cluster link: $connected")
        if (connected) {
            updateNaviTheme()
            sendText(force = true)
            sendNaviInternal()
        }
    }

    override fun onClusterActivityState(
        category: String,
        state: Bundle?,
    ) {
        val visible = state?.getBoolean(ClusterCategories.KEY_VISIBLE) ?: false
        Log.d(TAG, "Activity state $category: visible=$visible")
        perform(cover.onClusterActivityState(category, visible))
    }

    // The head unit settings switch the cluster theme together with the head unit theme (light -> white):
    // the media window moves while the card may be on screen
    override fun onClusterStateChanged(
        stateOrdinal: Int,
        value: Int,
    ) {
        if (stateOrdinal == ClusterCategories.STATE_THEME_MODE) setCardWindow(value)
    }

    override fun onPresentation(
        category: String,
        state: Int,
    ) {
        Log.i(TAG, "Presentation request $category: $state")
        if (state == ClusterCategories.PRESENTATION_OPEN) {
            updateCardWindow()
            if (category in NAVI_WINDOWS) updateNaviTheme() else cancelNaviReady(null)
        } else if (state == ClusterCategories.PRESENTATION_CLOSE) {
            cancelNaviReady(category)
        }
        perform(cover.onPresentation(category, state))
        when (val action = naviDisplay.onPresentation(category, state)) {
            is NaviDisplayController.Action.MoveToCluster -> {
                handler.removeCallbacks(moveNaviAppBack)
                moveNaviAppToCluster(action.category)
                watchNaviApp()
            }
            // Switching the cluster view may reopen a navigation window right away: no back and forth
            NaviDisplayController.Action.MoveToMain -> {
                stopWatchingNaviApp()
                handler.postDelayed(moveNaviAppBack, MOVE_BACK_DELAY_MS)
            }
            null -> {}
        }
    }

    private val moveNaviAppBack =
        Runnable {
            val display = naviAppReturn ?: return@Runnable
            naviAppReturn = null
            moveAppTo(config.naviClusterApp, display)
        }

    // The launcher side panel opens the app on the head unit screen while it is shown on the cluster: the cluster
    // keeps its last frame. Close the navigation window like Baidu does on its "slide back" gesture; the app
    // stays where it was opened
    private val checkNaviApp: Runnable =
        Runnable {
            handler.removeCallbacks(checkNaviApp)
            val context = appContext ?: return@Runnable
            if (naviAppReturn == null || !ScreenNaviService.isAvailable) return@Runnable
            // Right after the move request the app is still on the head unit screen
            if (SystemClock.uptimeMillis() < naviAppCheckFrom) return@Runnable
            val id = ScreenNaviService.displayOf(config.naviClusterApp)
            val name = id?.let { context.getSystemService(DisplayManager::class.java)?.getDisplay(it)?.name }
            val category = naviDisplay.windowToClose(name)
            if (category == null) {
                handler.postDelayed(checkNaviApp, NAVI_APP_FALLBACK_CHECK_MS)
                return@Runnable
            }
            Log.i(TAG, "${config.naviClusterApp} opened on display $id, closing $category")
            stopWatchingNaviApp()
            naviAppReturn = null
            client?.requestPresentation(category, ClusterCategories.PRESENTATION_CLOSE)
                ?.onFailure { Log.e(TAG, "requestPresentation failed", it) }
        }

    private var naviAppCheckFrom = 0L

    private var watchingNaviApp = false

    private fun watchNaviApp() {
        naviAppCheckFrom = SystemClock.uptimeMillis() + NAVI_APP_CHECK_DELAY_MS
        watchingNaviApp = true
        handler.removeCallbacks(checkNaviApp)
        handler.postDelayed(checkNaviApp, NAVI_APP_CHECK_DELAY_MS)
    }

    private fun stopWatchingNaviApp() {
        watchingNaviApp = false
        handler.removeCallbacks(checkNaviApp)
    }

    private val onWindowsChanged =
        Runnable {
            if (watchingNaviApp) checkNaviApp.run()
            scheduleWidgetCheck(WIDGET_CHECK_DEBOUNCE_MS)
        }

    // A closed app is not started again by a move: the card shows its placeholder, the cluster leaves the last
    // frame for its default view. It is back once opened by hand (new activity events)
    private fun onAppStopped(packageName: String) {
        if (packageName != config.widgetApp && packageName != config.naviClusterApp) return
        AppTasks.onForceStopped(packageName, System.currentTimeMillis())
        if (packageName == config.widgetApp && widget.onWidget) {
            Log.i(TAG, "$packageName closed on the map card")
            widget.onClosed()
            sendWidgetState()
        }
        if (packageName == config.naviClusterApp && naviAppReturn != null) {
            handler.removeCallbacks(moveNaviAppBack)
            stopWatchingNaviApp()
            naviAppReturn = null
            val category = naviDisplay.onAppClosed() ?: return
            Log.i(TAG, "$packageName closed on the cluster, closing $category")
            cancelNaviReady(category)
            client?.requestPresentation(category, ClusterCategories.PRESENTATION_CLOSE)
                ?.onFailure { Log.e(TAG, "requestPresentation failed", it) }
        }
    }

    /** Tap on the launcher map card: the navigation app goes to the main screen. */
    fun onMapWidgetTap() {
        handler.post {
            if (widget.onTap() != WidgetDisplayController.Action.MoveToMain) return@post
            Log.i(TAG, "Map card tap, ${config.widgetApp} to the main screen")
            moveWidgetApp(Display.DEFAULT_DISPLAY)
        }
    }

    /** Id of the launcher map card display; null while there is none. */
    private var widgetDisplayId: Int? = null

    /** State last sent to the map-widget agent; null: not sent for the current display. */
    private var widgetSent: Boolean? = null

    private var widgetCheckFrom = 0L

    private val displayListener =
        object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = updateWidgetDisplay()

            override fun onDisplayRemoved(displayId: Int) = updateWidgetDisplay()

            override fun onDisplayChanged(displayId: Int) {}
        }

    // The map-widget agent creates the display once per launcher process
    private fun updateWidgetDisplay() {
        val context = appContext ?: return
        val id =
            context
                .getSystemService(DisplayManager::class.java)
                ?.displays
                ?.firstOrNull { it.name == WidgetDisplayController.WIDGET_DISPLAY_NAME }
                ?.displayId
        if (id == widgetDisplayId) return
        widgetDisplayId = id
        widgetSent = null
        Log.i(TAG, "Map card display: $id")
        scheduleWidgetCheck(0)
    }

    private fun scheduleWidgetCheck(delayMs: Long) {
        handler.removeCallbacks(checkWidget)
        handler.postDelayed(checkWidget, delayMs)
    }

    // The navigation app minimized on a head unit screen goes to the map card; open on a screen or owned by
    // the cluster navigation it is left alone
    private val checkWidget: Runnable =
        Runnable {
            handler.removeCallbacks(checkWidget)
            val context = appContext ?: return@Runnable
            val pkg = config.widgetApp
            if (pkg.isEmpty()) return@Runnable
            val displayId = widgetDisplayId
            if (displayId != null) handler.postDelayed(checkWidget, WIDGET_FALLBACK_CHECK_MS)
            // Without the accessibility service a minimized app cannot be told from an open one
            if (!ScreenNaviService.isAvailable) return@Runnable
            val now = SystemClock.uptimeMillis()
            if (now < widgetCheckFrom) {
                scheduleWidgetCheck(widgetCheckFrom - now)
                return@Runnable
            }
            val id = ScreenNaviService.displayOf(pkg)
            val name = id?.let { context.getSystemService(DisplayManager::class.java)?.getDisplay(it)?.name }
            val onCluster = pkg == config.naviClusterApp && naviAppReturn != null
            val read = displayId != null && name == null && !onCluster
            val running = if (read) AppTasks.isRunning(context, pkg) else null
            val stopped = read && widget.onWidget && AppTasks.isStopped(context, pkg) == true
            val action = widget.onCheck(displayId != null, running, stopped, name, onCluster)
            if (action == WidgetDisplayController.Action.MoveToWidget && displayId != null) {
                Log.i(TAG, "$pkg minimized, moved to the map card")
                moveWidgetApp(displayId)
            }
            sendWidgetState()
        }

    private fun moveWidgetApp(displayId: Int) {
        widgetCheckFrom = SystemClock.uptimeMillis() + WIDGET_MOVE_DELAY_MS
        moveAppTo(config.widgetApp, displayId)
        sendWidgetState()
        scheduleWidgetCheck(WIDGET_MOVE_DELAY_MS)
    }

    private fun sendWidgetState() {
        val context = appContext ?: return
        val active = widget.onWidget
        if (widgetDisplayId == null || active == widgetSent) return
        widgetSent = active
        val intent = Intent(ACTION_MAP_WIDGET_STATE).setPackage(LAUNCHER_PACKAGE).putExtra(EXTRA_ACTIVE, active)
        runCatching { context.sendBroadcast(intent) }
            .onSuccess { Log.i(TAG, "Map card state sent: $active") }
            .onFailure { Log.e(TAG, "Map card state failed", it) }
    }

    /** Pending [ClusterClient.notifyReadyToShow] for navigation windows by category. */
    private val naviReady = mutableMapOf<String, Runnable>()

    /** Display the navigation app was on before we moved it to the cluster; null while it is not there. */
    private var naviAppReturn: Int? = null

    private fun moveNaviAppToCluster(category: String) {
        val context = appContext ?: return
        val pkg = config.naviClusterApp
        if (naviAppReturn == null) {
            if (AppTasks.isRunning(context, pkg) == false) {
                Log.i(TAG, "$pkg is not running, not moved to the cluster")
                return
            }
            naviAppReturn = returnDisplay(context, pkg)
            Log.i(TAG, "$pkg moves to the cluster, will return to display $naviAppReturn")
        }
        moveAppToCluster(pkg, category)
    }

    // The display with the app window; the main one if unknown (no accessibility service),
    // minimized (it comes back open: hiding it again blinks) or a cluster display
    private fun returnDisplay(
        context: Context,
        packageName: String,
    ): Int {
        val id = if (ScreenNaviService.isAvailable) ScreenNaviService.displayOf(packageName) else null
        val name = id?.let { context.getSystemService(DisplayManager::class.java)?.getDisplay(it)?.name }
        return if (id == null || name == null || name.startsWith(CLUSTER_DISPLAY_PREFIX)) Display.DEFAULT_DISPLAY else id
    }

    private fun onTrack(newTrack: TrackInfo?) {
        track = newTrack
        sendText(force = false)
    }

    private fun sendText(force: Boolean) {
        val client = client ?: return
        if (!config.textEnabled || !client.isConnected) return
        val current = track
        if (!force && sentOnce && !textChanged(current)) return
        // Nothing of ours ever played: leave stock sources alone
        if (current == null && !sentOnce) return
        client.updateMediaSrcInfo(MediaSrcInfoFactory.create(current, sourceType))
            .onSuccess {
                sentTrack = current
                sentOnce = true
            }.onFailure { Log.e(TAG, "updateMediaSrcInfo failed", it) }
    }

    // Theme can be changed in the cluster settings at any time: reread before the card is shown
    private fun updateCardWindow() {
        client?.getClusterState(ClusterCategories.STATE_THEME_MODE)
            ?.onSuccess { theme -> setCardWindow(theme) }
            ?.onFailure { Log.e(TAG, "getClusterState failed", it) }
    }

    private fun setCardWindow(theme: Int) {
        val window = CardWindow.forTheme(theme)
        if (window == cardWindow) return
        cardWindow = window
        Log.i(TAG, "Cluster theme $theme: $window")
        cardWindowListener?.invoke()
    }

    // The cluster draws its navigation view in day colors unless told otherwise (stock Baidu sends it on map load):
    // follow the head unit theme, whatever app draws the map
    private fun updateNaviTheme() {
        val theme = HeadUnitTheme.currentNaviTheme() ?: return
        client
            ?.setClusterState(ClusterCategories.STATE_NAVI_THEME, theme)
            ?.onSuccess { Log.i(TAG, "Navi theme $theme") }
            ?.onFailure { Log.e(TAG, "setClusterState failed", it) }
    }

    private fun sendNaviInternal() {
        val turn = navi ?: return
        val client = client ?: return
        if (!client.isConnected) return
        // Off only for our own hint: the stock Baidu navigation may be showing one
        if (!turn.guiding && !naviGuiding) return
        // The service sends only changed fields and keeps them over guidance off: the same hint after
        // an off would never reach the cluster. A different icon first makes it send the full hint.
        if (turn.guiding && !naviGuiding) client.updateNaviInfo(turn.copy(iconId = NaviTurn.ICON_NONE))
        client.updateNaviInfo(turn)
            .onSuccess {
                naviGuiding = turn.guiding
                Log.i(TAG, "Navi sent: $turn")
            }.onFailure { Log.e(TAG, "updateNaviInfo failed", it) }
    }

    private fun textChanged(current: TrackInfo?): Boolean = if (current == null) sentTrack != null else current.textDiffers(sentTrack)

    private fun perform(actions: List<CoverCardController.Action>) {
        val client = client ?: return
        val context = appContext ?: return
        actions.forEach { action ->
            when (action) {
                CoverCardController.Action.START_ACTIVITY -> {
                    val intent =
                        Intent()
                            .addCategory(ClusterCategories.MEDIA)
                            .setComponent(ComponentName(context, ClusterCardActivity::class.java))
                    client.startClusterActivity(intent)
                        .onSuccess { Log.i(TAG, "Cover card start requested") }
                        .onFailure { Log.e(TAG, "startClusterActivity failed", it) }
                }
                CoverCardController.Action.NOTIFY_READY ->
                    client.notifyReadyToShow(ClusterCategories.MEDIA_SMALL)
                        .onFailure { Log.e(TAG, "notifyReadyToShow failed", it) }
            }
        }
    }

    private fun stopInternal() {
        cancelNaviReady(null)
        stopWatchingNaviApp()
        ScreenNaviService.onWindowsChanged = null
        handler.removeCallbacks(checkWidget)
        appContext?.getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
        widgetDisplayId = null
        widgetSent = null
        TrackRepository.removeListener(trackListener)
        appContext?.let { context -> runCatching { context.unregisterReceiver(themeReceiver) } }
        appContext?.let { context -> runCatching { context.unregisterReceiver(stopReceiver) } }
        client?.stop()
        client = null
        sentTrack = null
        sentOnce = false
        naviGuiding = false
        status = "stopped"
    }
}
