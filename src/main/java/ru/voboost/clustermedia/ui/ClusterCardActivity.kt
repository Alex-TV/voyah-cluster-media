package ru.voboost.clustermedia.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import ru.voboost.clustermedia.R
import ru.voboost.clustermedia.cluster.ClusterMediaBridge
import ru.voboost.clustermedia.media.TrackInfo
import ru.voboost.clustermedia.media.TrackRepository

/**
 * Cover card drawn on the cluster "Cluster-Media-Display" virtual display.
 * Started by com.qinggan.cluster via startClusterActivity (category qg.car.cluster.MEDIA).
 */
class ClusterCardActivity : Activity() {
    companion object {
        private const val PROGRESS_INTERVAL_MS = 1000L
    }

    private lateinit var card: FrameLayout
    private var stockCard: StockCard? = null
    private var track: TrackInfo? = null

    private val handler = Handler(Looper.getMainLooper())

    private val trackListener: (TrackInfo?) -> Unit = {
        track = it
        show()
    }

    private val progressTick =
        object : Runnable {
            override fun run() {
                stockCard?.showProgress(track, SystemClock.elapsedRealtime())
                handler.postDelayed(this, PROGRESS_INTERVAL_MS)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_cluster_card)
        card = findViewById(R.id.card)
        stockCard = StockCard.load(this)
        TrackRepository.addListener(trackListener)
        ClusterMediaBridge.cardWindowListener = {
            handler.post {
                placeCard()
                show()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Cluster theme may have changed while the card was hidden
        placeCard()
        show()
        handler.post(progressTick)
        ClusterMediaBridge.onCardVisible(true)
    }

    override fun onStop() {
        handler.removeCallbacks(progressTick)
        ClusterMediaBridge.onCardVisible(false)
        super.onStop()
    }

    override fun onDestroy() {
        TrackRepository.removeListener(trackListener)
        ClusterMediaBridge.cardWindowListener = null
        ClusterMediaBridge.onCardDestroyed()
        super.onDestroy()
    }

    // Media display density is 160 dpi, so window pixels are used as is
    private fun placeCard() {
        val window = ClusterMediaBridge.cardWindow
        card.layoutParams =
            FrameLayout.LayoutParams(window.width, window.height).apply {
                leftMargin = window.left
                topMargin = window.top
            }
    }

    private fun show() {
        val stock = stockCard
        if (stock != null && stock.show(card, ClusterMediaBridge.cardWindow.style, track)) {
            stock.showProgress(track, SystemClock.elapsedRealtime())
            return
        }
        stockCard = null
        showFallback(track)
    }

    private fun showFallback(track: TrackInfo?) {
        if (card.findViewById<View>(R.id.fallback) == null) {
            card.removeAllViews()
            card.background = null
            layoutInflater.inflate(R.layout.card_fallback, card, true)
        }
        val cover = card.findViewById<ImageView>(R.id.cover)
        val title = card.findViewById<TextView>(R.id.title)
        val artist = card.findViewById<TextView>(R.id.artist)
        if (track?.cover != null) {
            cover.setImageBitmap(track.cover)
        } else {
            cover.setImageResource(R.drawable.ic_cover_placeholder)
        }
        title.text = track?.title.orEmpty()
        artist.text = listOfNotNull(track?.artist, track?.album).joinToString(" - ")
        title.visibility = if (title.text.isEmpty()) View.GONE else View.VISIBLE
        artist.visibility = if (artist.text.isEmpty()) View.GONE else View.VISIBLE
    }
}
