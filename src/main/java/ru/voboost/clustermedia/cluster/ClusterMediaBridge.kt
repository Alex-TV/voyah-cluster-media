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

    private val thread = HandlerThread("cluster-media").apply { start() }
    private val handler = Handler(thread.looper)

    private var appContext: Context? = null
    private var client: ClusterClient? = null
    private var config = ClusterMediaConfig()
    private var sourceType = MediaSrcType.NetworkMusic
    private var cover = CoverCardController(enabled = false)
    private var naviDisplay = NaviDisplayController("")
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
            client = ClusterClient(context.applicationContext, handler, this).also { it.start() }
            TrackRepository.addListener(trackListener)
            appContext?.registerReceiver(themeReceiver, IntentFilter(HeadUnitTheme.ACTION_CHANGED), null, handler)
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

    private fun watchNaviApp() {
        naviAppCheckFrom = SystemClock.uptimeMillis() + NAVI_APP_CHECK_DELAY_MS
        ScreenNaviService.onWindowsChanged = { handler.post(checkNaviApp) }
        handler.removeCallbacks(checkNaviApp)
        handler.postDelayed(checkNaviApp, NAVI_APP_CHECK_DELAY_MS)
    }

    private fun stopWatchingNaviApp() {
        ScreenNaviService.onWindowsChanged = null
        handler.removeCallbacks(checkNaviApp)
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
        TrackRepository.removeListener(trackListener)
        appContext?.let { context -> runCatching { context.unregisterReceiver(themeReceiver) } }
        client?.stop()
        client = null
        sentTrack = null
        sentOnce = false
        naviGuiding = false
        status = "stopped"
    }
}
