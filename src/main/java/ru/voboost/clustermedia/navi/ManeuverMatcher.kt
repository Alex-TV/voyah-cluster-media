package ru.voboost.clustermedia.navi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.Log

/**
 * Recognizes the maneuver arrow of a navigation app notification: the arrows listed in the adapter are loaded
 * from the installed app itself, so the references always match its current version.
 */
class ManeuverMatcher private constructor(
    private val context: Context,
    private val app: NaviAppConfig,
) {
    companion object {
        private const val TAG = "ManeuverMatcher"
        private val matchers = HashMap<String, ManeuverMatcher>()

        /** Matcher of [app], shared by the notification and screen sources. Main thread only. */
        fun of(
            context: Context,
            app: NaviAppConfig,
        ): ManeuverMatcher = matchers.getOrPut(app.packageName) { ManeuverMatcher(context.applicationContext, app) }
        private const val RENDER_SIZE = 96

        /** Max differing cells of [IconFingerprint] (out of 576) to accept the closest arrow. */
        private const val MAX_DISTANCE = 90
    }

    private val references: List<Pair<String, IconFingerprint>> by lazy { loadReferences() }

    /** Baidu maneuver code for the arrow [image] drawn on transparent background, null if not recognized. */
    fun match(image: Bitmap): Int? = closest(fingerprint(image, IconFingerprint::ofAlpha))

    /** Same for an arrow cut from a screenshot: white on a colored background. */
    fun matchScreen(image: Bitmap): Int? = closest(fingerprint(image, IconFingerprint::ofBrightness))

    private fun closest(print: IconFingerprint?): Int? {
        print ?: return null
        val best = references.minByOrNull { it.second.distance(print) } ?: return null
        val distance = best.second.distance(print)
        Log.d(TAG, "Closest arrow ${best.first}, distance $distance")
        return if (distance <= MAX_DISTANCE) app.icons[best.first] else null
    }

    private fun loadReferences(): List<Pair<String, IconFingerprint>> {
        val stock =
            runCatching { context.createPackageContext(app.packageName, 0) }
                .onFailure { Log.w(TAG, "${app.packageName} not installed", it) }
                .getOrNull() ?: return emptyList()
        // Vector arrows may use attributes of the app theme
        stock.setTheme(stock.applicationInfo.theme)
        val res = stock.resources
        return app.icons.keys
            .mapNotNull { name ->
                val id = res.getIdentifier(name, "drawable", app.packageName).takeIf { it != 0 } ?: return@mapNotNull null
                runCatching { fingerprint(render(res.getDrawable(id, stock.theme)), IconFingerprint::ofAlpha)?.let { name to it } }
                    .onFailure { Log.w(TAG, "Arrow $name not loaded", it) }
                    .getOrNull()
            }.also { Log.i(TAG, "${app.packageName}: ${it.size} of ${app.icons.size} arrows loaded") }
    }

    private fun render(drawable: Drawable): Bitmap {
        val w = drawable.intrinsicWidth.coerceAtLeast(1)
        val h = drawable.intrinsicHeight.coerceAtLeast(1)
        val scale = RENDER_SIZE.toFloat() / maxOf(w, h)
        val bitmap = Bitmap.createBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, bitmap.width, bitmap.height)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private fun fingerprint(
        image: Bitmap,
        of: (IntArray, Int, Int) -> IconFingerprint?,
    ): IconFingerprint? {
        // Hardware bitmaps (screenshots) can't be read
        val bitmap = if (image.config == Bitmap.Config.HARDWARE) image.copy(Bitmap.Config.ARGB_8888, false) else image
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return of(pixels, bitmap.width, bitmap.height)
    }
}
