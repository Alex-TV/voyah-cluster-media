package ru.voboost.clustermedia.media

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import ru.voboost.clustermedia.cluster.ClusterMediaBridge
import ru.voboost.clustermedia.config.ClusterMediaConfig
import ru.voboost.clustermedia.navi.NaviHub
import ru.voboost.clustermedia.navi.NaviNotificationAdapter
import ru.voboost.clustermedia.notify.NotificationRecorder
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Reads media sessions of other apps through the standard Android API.
 *
 * A notification listener is the only non-system way to get [MediaSessionManager.getActiveSessions].
 * Notifications are recorded for research when `notification_log` is enabled in the config, and
 * navigation notifications are sent to the cluster as turn-by-turn hints when `navi` is enabled.
 * The system binds this service on boot once it is allowed.
 */
class MediaListenerService : NotificationListenerService() {
    companion object {
        private const val TAG = "MediaListenerService"
        private const val COVER_MAX_SIDE = 512
        private const val NETWORK_TIMEOUT_MS = 5000
    }

    private val handler = Handler(Looper.getMainLooper())
    private val coverLoader = Executors.newSingleThreadExecutor()
    private val controllers = LinkedHashMap<String, MediaController>()
    private val callbacks = HashMap<String, MediaController.Callback>()
    private var sessionManager: MediaSessionManager? = null
    private var config = ClusterMediaConfig()
    private var currentPackage: String? = null
    private var recorder: NotificationRecorder? = null
    private var navi: NaviNotificationAdapter? = null

    /** Cover loaded from a URI: key is the URI, kept to avoid reloading for every metadata update. */
    @Volatile
    private var uriCover: Pair<String, Bitmap?>? = null

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { sessions -> onSessionsChanged(sessions.orEmpty()) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        config = ClusterMediaConfig.load(this)
        Log.i(TAG, "Listener connected, config: $config")
        ClusterMediaBridge.start(applicationContext, config)
        startRecorder()
        startNavi()
        val manager = getSystemService(MediaSessionManager::class.java) ?: return
        sessionManager = manager
        val component = ComponentName(this, MediaListenerService::class.java)
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            onSessionsChanged(manager.getActiveSessions(component))
        }.onFailure { Log.e(TAG, "No access to media sessions", it) }
    }

    override fun onListenerDisconnected() {
        Log.i(TAG, "Listener disconnected")
        runCatching { sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener) }
        clearControllers()
        TrackRepository.update(null)
        ClusterMediaBridge.stop()
        recorder?.close()
        recorder = null
        navi = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        recorder?.onPosted(sbn)
        navi?.onPosted(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        recorder?.onRemoved(sbn)
        navi?.onRemoved(sbn)
    }

    private fun startNavi() {
        navi = null
        if (!config.naviEnabled || config.naviApps.isEmpty()) return
        navi =
            NaviNotificationAdapter(this, config.naviApps, config.naviUnknownIcon) { NaviHub.onNotification(it) }.also { adapter ->
                Log.i(TAG, "Navi hints from ${config.naviApps.map { it.packageName }}")
                runCatching { activeNotifications.orEmpty().forEach { adapter.onPosted(it) } }
            }
    }

    private fun startRecorder() {
        recorder?.close()
        recorder = null
        if (!config.notificationLogEnabled) return
        recorder =
            NotificationRecorder(this, config.notificationLogPackages).also { r ->
                Log.i(TAG, "Recording notifications of ${config.notificationLogPackages.ifEmpty { listOf("all apps") }}")
                runCatching { activeNotifications.orEmpty().forEach { r.onPosted(it) } }
            }
    }

    override fun onDestroy() {
        coverLoader.shutdownNow()
        super.onDestroy()
    }

    private fun onSessionsChanged(sessions: List<MediaController>) {
        val allowed = sessions.filter { config.isAllowed(it.packageName) }.distinctBy { it.packageName }
        val keep = allowed.map { it.packageName }.toSet()
        controllers.keys.filter { it !in keep }.forEach { pkg ->
            callbacks.remove(pkg)?.let { controllers[pkg]?.unregisterCallback(it) }
            controllers.remove(pkg)
        }
        allowed.forEach { controller ->
            val pkg = controller.packageName
            if (controllers[pkg]?.sessionToken == controller.sessionToken) return@forEach
            callbacks.remove(pkg)?.let { controllers[pkg]?.unregisterCallback(it) }
            val callback =
                object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()

                    override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()

                    override fun onSessionDestroyed() = refresh()
                }
            controller.registerCallback(callback, handler)
            controllers[pkg] = controller
            callbacks[pkg] = callback
        }
        // Keep MediaSessionManager order (most recent first)
        val ordered = allowed.mapNotNull { controllers[it.packageName] }
        controllers.clear()
        ordered.forEach { controllers[it.packageName] = it }
        refresh()
    }

    private fun clearControllers() {
        callbacks.forEach { (pkg, callback) -> controllers[pkg]?.unregisterCallback(callback) }
        callbacks.clear()
        controllers.clear()
    }

    private fun refresh() {
        val candidates = controllers.values.map { SessionSelector.Candidate(it.packageName, isPlaying(it)) }
        currentPackage = SessionSelector.select(candidates, currentPackage)
        val controller = currentPackage?.let { controllers[it] }
        val metadata = controller?.metadata
        if (controller == null || metadata == null) {
            TrackRepository.update(null)
            return
        }
        val state = controller.playbackState
        TrackRepository.update(
            TrackInfo(
                packageName = controller.packageName,
                title = metadata.text(MediaMetadata.METADATA_KEY_TITLE) ?: metadata.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                artist = metadata.text(MediaMetadata.METADATA_KEY_ARTIST) ?: metadata.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                album = metadata.text(MediaMetadata.METADATA_KEY_ALBUM),
                playing = isPlaying(controller),
                cover = cover(metadata),
                durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION),
                positionMs = state?.position ?: -1,
                positionTime = state?.lastPositionUpdateTime ?: 0,
                speed = state?.playbackSpeed ?: 1f,
            ),
        )
    }

    private fun isPlaying(controller: MediaController): Boolean =
        when (controller.playbackState?.state) {
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_FAST_FORWARDING,
            PlaybackState.STATE_REWINDING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
            PlaybackState.STATE_CONNECTING,
            -> true
            else -> false
        }

    private fun MediaMetadata.text(key: String): String? = getText(key)?.toString()?.takeIf { it.isNotBlank() }

    /** Bitmap from metadata, or one loaded from an art URI (asynchronously, then refresh). */
    private fun cover(metadata: MediaMetadata): Bitmap? {
        listOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            .firstNotNullOfOrNull { metadata.getBitmap(it) }
            ?.let { return it }
        val uri =
            listOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                .firstNotNullOfOrNull { metadata.getString(it)?.takeIf { s -> s.isNotBlank() } }
                ?: return null
        val cached = uriCover
        if (cached?.first == uri) return cached.second
        uriCover = uri to null
        coverLoader.execute {
            val bitmap = runCatching { loadBitmap(uri) }.onFailure { Log.w(TAG, "Cover load failed: $uri", it) }.getOrNull()
            if (uriCover?.first == uri) {
                uriCover = uri to bitmap
                handler.post { refresh() }
            }
        }
        return null
    }

    private fun loadBitmap(uri: String): Bitmap? {
        val parsed = Uri.parse(uri)
        val bytes =
            when (parsed.scheme) {
                "http", "https" -> {
                    val connection = URL(uri).openConnection() as HttpURLConnection
                    connection.connectTimeout = NETWORK_TIMEOUT_MS
                    connection.readTimeout = NETWORK_TIMEOUT_MS
                    try {
                        connection.inputStream.use { it.readBytes() }
                    } finally {
                        connection.disconnect()
                    }
                }
                else -> contentResolver.openInputStream(parsed)?.use { it.readBytes() } ?: return null
            }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= COVER_MAX_SIDE && bounds.outHeight / (sample * 2) >= COVER_MAX_SIDE) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
