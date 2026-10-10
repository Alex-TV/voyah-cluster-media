package ru.voboost.clustermedia.notify

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup

/** Helpers for views inflated from notification RemoteViews. */
object ViewTree {
    private const val DEFAULT_DRAWABLE_SIZE = 96

    /** Visits [view] and all its descendants. */
    fun walk(
        view: View,
        visit: (View) -> Unit,
    ) {
        visit(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i), visit)
    }

    /** Resource entry name of the view id (ids of RemoteViews belong to the posting app). */
    fun idName(view: View): String? = if (view.id == View.NO_ID) null else runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull()

    /** First view with id [name]. */
    fun find(
        root: View,
        name: String,
    ): View? {
        var found: View? = null
        walk(root) { if (found == null && idName(it) == name) found = it }
        return found
    }

    /** Bitmap of [d]: its own one or a rendering at the intrinsic size. */
    fun bitmap(d: Drawable): Bitmap {
        if (d is BitmapDrawable && d.bitmap != null) return d.bitmap
        val w = d.intrinsicWidth.takeIf { it > 0 } ?: DEFAULT_DRAWABLE_SIZE
        val h = d.intrinsicHeight.takeIf { it > 0 } ?: DEFAULT_DRAWABLE_SIZE
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, w, h)
        d.draw(Canvas(bitmap))
        return bitmap
    }
}
