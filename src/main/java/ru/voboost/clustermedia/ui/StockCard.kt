package ru.voboost.clustermedia.ui

import android.content.Context
import android.graphics.Typeface
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import ru.voboost.clustermedia.media.TrackInfo
import java.util.Locale

/**
 * Media card in the look of the stock cluster card (com.qinggan.instrumentcard, PanelView).
 * Its layouts, views, images and texts are taken from the installed stock package, so the card
 * matches every cluster theme and follows firmware updates; the track is put into the stock views by id.
 */
class StockCard private constructor(
    private val stock: Context,
) {
    companion object {
        private const val TAG = "StockCard"
        private const val PACKAGE = "com.qinggan.instrumentcard"

        // Stock semibold font (DFP King Gothic GB) has full-width Cyrillic glyphs: wide gaps between letters
        private val CYRILLIC_TYPEFACE by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }

        private const val MS_PER_HOUR = 3_600_000L

        /** Track time like the stock card (Tools.convertMinutes): "mm:ss", "hh:mm:ss" from one hour. */
        fun formatTime(ms: Long): String {
            val seconds = ms / 1000
            return if (ms >= MS_PER_HOUR) {
                String.format(Locale.ENGLISH, "%02d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
            } else {
                String.format(Locale.ENGLISH, "%02d:%02d", seconds / 60, seconds % 60)
            }
        }

        /** True if [text] needs a font other than the stock one. */
        fun hasCyrillic(text: CharSequence): Boolean = text.any { Character.UnicodeBlock.of(it) == Character.UnicodeBlock.CYRILLIC }

        /** Loads the stock package with its code (custom views of the layouts); null if it is not installed. */
        fun load(context: Context): StockCard? =
            runCatching {
                val stock = context.createPackageContext(PACKAGE, Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY)
                stock.setTheme(stock.applicationInfo.theme)
                StockCard(stock)
            }.onFailure { Log.w(TAG, "Stock card not available", it) }.getOrNull()
    }

    private val res = stock.resources
    private var layout: String? = null
    private var root: View? = null

    /** Shows [track] (null: no media) in [card] for cluster theme [style]; false if the stock card can't be used. */
    fun show(
        card: FrameLayout,
        style: String,
        track: TrackInfo?,
    ): Boolean =
        runCatching {
            val name = if (track == null) "layout_panel_no_media_${style}_view" else "layout_panel_media_music_${style}_view"
            if (name != layout || root?.parent !== card) {
                layout = null
                card.removeAllViews()
                card.background = res.getDrawable(id("ic_bg_$style", "mipmap"), stock.theme)
                root = LayoutInflater.from(stock).inflate(id(name, "layout"), card, true)
                layout = name
            }
            if (track == null) bindNoMedia() else bindTrack(track, style)
            true
        }.onFailure { Log.e(TAG, "Stock card failed", it) }.getOrDefault(false)

    /**
     * Updates the progress of [track] at [now] (elapsed realtime): the ring of the simple theme, the bar with
     * play and total time of the other themes. Unknown position hides it like the stock card does.
     */
    fun showProgress(
        track: TrackInfo?,
        now: Long,
    ) {
        val position = track?.position(now)
        val progress = find<View>("music_progress") ?: return
        if (progress is ProgressBar) {
            showBar(progress, position, track?.durationMs ?: 0)
            return
        }
        progress.visibility = if (position == null) View.GONE else View.VISIBLE
        val percent = track?.progress(now) ?: 0f
        runCatching { progress.javaClass.getMethod("setPercent", Float::class.javaPrimitiveType).invoke(progress, percent) }
            .onFailure { Log.w(TAG, "setPercent failed", it) }
    }

    // Same as MusicWhiteView.updateProgress: max is the duration, time texts hidden but keeping their place
    private fun showBar(
        bar: ProgressBar,
        position: Long?,
        durationMs: Long,
    ) {
        val playTime = find<TextView>("music_tv_play_time")
        val totalTime = find<TextView>("music_tv_total_time")
        val known = position != null
        bar.max = if (known) durationMs.toInt() else 0
        bar.progress = position?.toInt() ?: 0
        playTime?.text = position?.let(::formatTime).orEmpty()
        totalTime?.text = if (known) formatTime(durationMs) else ""
        playTime?.visibility = if (known) View.VISIBLE else View.INVISIBLE
        totalTime?.visibility = if (known) View.VISIBLE else View.INVISIBLE
    }

    private fun bindNoMedia() {
        find<TextView>("music_tv_title")?.setText(id("title_music", "string"))
        find<TextView>("music_tv_tips")?.setText(id("open_media_app", "string"))
    }

    // Same as MusicBaseView: centered round cover or the theme default, "Unknown" for missing text,
    // stop icon while paused. Our apps have no stock source icon.
    private fun bindTrack(
        track: TrackInfo,
        style: String,
    ) {
        find<TextView>("music_tv_title")?.setText(id("title_music", "string"))
        setTextOrUnknown(find("music_tv_song_name"), track.title)
        setTextOrUnknown(find("music_tv_artist_name"), track.artist)
        find<ImageView>("music_iv_cover")?.apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            if (track.cover != null) setImageBitmap(track.cover) else setImageResource(id(defaultCover(style), "mipmap"))
        }
        find<View>("music_iv_type")?.visibility = View.GONE
        find<View>("music_iv_stop")?.visibility = if (track.playing) View.GONE else View.VISIBLE
    }

    private fun setTextOrUnknown(
        view: TextView?,
        text: String?,
    ) {
        if (view == null) return
        if (text.isNullOrEmpty()) view.setText(id("unknown", "string")) else view.text = text
        fixCyrillicFont(view)
        // Stock marquee runs only for a selected view
        view.isSelected = true
    }

    // BoldTextView resets its font on every text change and measure unless auto change is off
    private fun fixCyrillicFont(view: TextView) {
        val autoChange =
            runCatching { view.javaClass.getMethod("setAutoChangeTypeFaceByConfig", Boolean::class.javaPrimitiveType) }
                .getOrNull() ?: return
        val cyrillic = hasCyrillic(view.text)
        autoChange.invoke(view, !cyrillic)
        if (cyrillic) view.typeface = CYRILLIC_TYPEFACE
    }

    private fun defaultCover(style: String): String = if (style == "golden") "panel_golden_music_bg" else "icon_music_${style}_bg"

    private fun <T : View> find(name: String): T? = res.getIdentifier(name, "id", PACKAGE).takeIf { it != 0 }?.let { root?.findViewById(it) }

    private fun id(
        name: String,
        type: String,
    ): Int = res.getIdentifier(name, type, PACKAGE).also { require(it != 0) { "No stock $type/$name" } }
}
