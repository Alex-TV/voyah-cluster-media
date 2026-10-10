package ru.voboost.clustermedia.notify

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Research recorder of navigation app notifications: what Yandex Maps / Navigator put into them.
 *
 * Writes `<external files>/notiflog/<session>/log.jsonl` (one JSON per posted/removed notification) and PNG images
 * named by content hash (same arrow icon -> same file): icons, bitmaps from extras, ImageViews of custom layouts and
 * a rendering of each custom layout as it would look in the notification shade.
 *
 * Must be called on the main thread (RemoteViews inflation).
 */
class NotificationRecorder(
    private val context: Context,
    private val packages: List<String>,
) {
    companion object {
        private const val TAG = "NotificationRecorder"
        private const val RENDER_WIDTH = 1080
        private const val RENDER_MAX_HEIGHT = 1600
        private const val TEXT_LIMIT = 2000
    }

    private val writer = Executors.newSingleThreadExecutor()
    private val sessionDir: File? =
        context.getExternalFilesDir(null)?.let {
            File(it, "notiflog/" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())).apply { mkdirs() }
        }
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    /** Last written content per notification key, to skip identical updates. */
    private val lastContent = HashMap<String, String>()

    /** True if notifications of [packageName] are recorded; empty list means all apps. */
    fun accepts(packageName: String): Boolean = packages.isEmpty() || packageName in packages

    fun onPosted(sbn: StatusBarNotification) {
        if (sessionDir == null || !accepts(sbn.packageName)) return
        runCatching { record(sbn) }.onFailure { Log.e(TAG, "Record failed for ${sbn.key}", it) }
    }

    fun onRemoved(sbn: StatusBarNotification) {
        if (sessionDir == null || !accepts(sbn.packageName)) return
        lastContent.remove(sbn.key)
        write(JSONObject().put("time", now()).put("event", "removed").put("key", sbn.key))
    }

    fun close() {
        writer.shutdown()
    }

    private fun record(sbn: StatusBarNotification) {
        val n = sbn.notification
        val content =
            JSONObject()
                .put("package", sbn.packageName)
                .put("id", sbn.id)
                .put("tag", sbn.tag)
                .put("channel", n.channelId)
                .put("category", n.category)
                .put("ongoing", sbn.isOngoing)
                .put("flags", n.flags)
                .put("priority", @Suppress("DEPRECATION") n.priority)
                .put("small_icon", n.smallIcon?.let { image(it) })
                .put("large_icon", n.getLargeIcon()?.let { image(it) })
                .put("extras", bundle(n.extras))
                .put("actions", JSONArray(n.actions.orEmpty().map { it.title?.toString() }))
        @Suppress("DEPRECATION")
        listOf("content_view" to n.contentView, "big_content_view" to n.bigContentView, "heads_up_view" to n.headsUpContentView)
            .forEach { (name, views) -> views?.let { content.put(name, remoteViews(it)) } }
        val text = content.toString()
        if (lastContent[sbn.key] == text) return
        lastContent[sbn.key] = text
        write(JSONObject().put("time", now()).put("event", "posted").put("key", sbn.key).put("content", content))
    }

    private fun bundle(extras: Bundle?): JSONObject {
        val json = JSONObject()
        extras ?: return json
        extras.keySet().sorted().forEach { key ->
            @Suppress("DEPRECATION")
            json.put(key, value(extras.get(key)))
        }
        return json
    }

    private fun value(v: Any?): Any? =
        when (v) {
            null -> JSONObject.NULL
            is CharSequence -> v.toString().take(TEXT_LIMIT)
            is Number, is Boolean -> v
            is Bitmap -> JSONObject().put("bitmap", save(v))
            is Icon -> JSONObject().put("icon", image(v))
            is Bundle -> bundle(v)
            is Array<*> -> JSONArray(v.map { value(it) })
            is IntArray -> JSONArray(v.toList())
            is LongArray -> JSONArray(v.toList())
            is Collection<*> -> JSONArray(v.map { value(it) })
            else -> v.javaClass.name + ": " + v.toString().take(TEXT_LIMIT)
        }

    /** Inflates [views] like SystemUI does, renders it and lists its visible texts and images. */
    private fun remoteViews(views: RemoteViews): JSONObject {
        val json = JSONObject().put("layout_package", views.`package`).put("layout_id", views.layoutId)
        val parent = FrameLayout(context)
        val view =
            runCatching { views.apply(context, parent) }
                .getOrElse { return json.put("error", it.toString()) }
        view.measure(
            View.MeasureSpec.makeMeasureSpec(RENDER_WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(RENDER_MAX_HEIGHT, View.MeasureSpec.AT_MOST),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        if (view.measuredWidth > 0 && view.measuredHeight > 0) {
            val bitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            // Mid grey: both light and dark notification text stay readable
            canvas.drawColor(Color.GRAY)
            view.draw(canvas)
            json.put("render", save(bitmap))
        }
        val items = JSONArray()
        ViewTree.walk(view) { v ->
            if (v.visibility != View.VISIBLE) return@walk
            when (v) {
                is TextView ->
                    if (!v.text.isNullOrEmpty()) {
                        items.put(JSONObject().put("id", ViewTree.idName(v)).put("text", v.text.toString().take(TEXT_LIMIT)))
                    }
                is ImageView -> v.drawable?.let { d -> items.put(JSONObject().put("id", ViewTree.idName(v)).put("image", drawable(d))) }
            }
        }
        return json.put("views", items)
    }

    private fun image(icon: Icon): String? = runCatching { icon.loadDrawable(context)?.let { drawable(it) } }.getOrNull()

    private fun drawable(d: Drawable): String? = save(ViewTree.bitmap(d))

    /** Saves [bitmap] as `<md5>.png` (once per distinct image) and returns the file name. */
    private fun save(bitmap: Bitmap): String? {
        val dir = sessionDir ?: return null
        val bytes = ByteArrayOutputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out); out.toByteArray() }
        val name = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) } + ".png"
        writer.execute {
            val file = File(dir, name)
            if (!file.exists()) runCatching { file.writeBytes(bytes) }
        }
        return name
    }

    private fun write(line: JSONObject) {
        val dir = sessionDir ?: return
        val text = line.toString() + "\n"
        writer.execute { runCatching { File(dir, "log.jsonl").appendText(text) } }
    }

    private fun now(): String = timeFormat.format(Date())
}
