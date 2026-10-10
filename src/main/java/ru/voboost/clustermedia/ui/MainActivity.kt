package ru.voboost.clustermedia.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import ru.voboost.clustermedia.R
import ru.voboost.clustermedia.cluster.ClusterMediaBridge
import ru.voboost.clustermedia.config.ClusterMediaConfig
import ru.voboost.clustermedia.media.MediaListenerService
import ru.voboost.clustermedia.media.TrackInfo
import ru.voboost.clustermedia.media.TrackRepository

/** Status screen on the head unit: permission, cluster link, current track. */
class MainActivity : Activity() {
    companion object {
        private const val STATUS_REFRESH_MS = 1000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var track: TextView
    private lateinit var cover: ImageView

    private val trackListener: (TrackInfo?) -> Unit = { showTrack(it) }
    private val statusUpdater =
        object : Runnable {
            override fun run() {
                showStatus()
                handler.postDelayed(this, STATUS_REFRESH_MS)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        track = findViewById(R.id.track)
        cover = findViewById(R.id.cover)
        findViewById<Button>(R.id.open_settings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.show_card).setOnClickListener { ClusterMediaBridge.requestCard(show = true) }
        findViewById<Button>(R.id.hide_card).setOnClickListener { ClusterMediaBridge.requestCard(show = false) }
    }

    override fun onStart() {
        super.onStart()
        TrackRepository.addListener(trackListener)
        handler.post(statusUpdater)
    }

    override fun onStop() {
        TrackRepository.removeListener(trackListener)
        handler.removeCallbacks(statusUpdater)
        super.onStop()
    }

    private fun showStatus() {
        val component = ComponentName(this, MediaListenerService::class.java).flattenToString()
        val allowed = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(component) == true
        val configFile = ClusterMediaConfig.externalFile(this)
        status.text =
            getString(
                R.string.status_format,
                getString(if (allowed) R.string.yes else R.string.no),
                ClusterMediaBridge.status,
                configFile?.absolutePath ?: "-",
                getString(if (configFile?.isFile == true) R.string.config_external else R.string.config_bundled),
            )
    }

    private fun showTrack(info: TrackInfo?) {
        track.text =
            if (info == null) {
                getString(R.string.no_track)
            } else {
                listOfNotNull(info.packageName, info.title, info.artist, info.album, getString(if (info.playing) R.string.playing else R.string.paused))
                    .joinToString("\n")
            }
        if (info?.cover != null) cover.setImageBitmap(info.cover) else cover.setImageResource(R.drawable.ic_cover_placeholder)
    }
}
