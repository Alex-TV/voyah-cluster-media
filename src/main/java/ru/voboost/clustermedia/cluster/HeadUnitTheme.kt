package ru.voboost.clustermedia.cluster

import android.annotation.SuppressLint
import android.util.Log

/** Theme selected on the head unit, the way the stock Baidu navigation maps it to the cluster navigation view. */
object HeadUnitTheme {
    private const val TAG = "HeadUnitTheme"

    /** System property with the head unit theme: "default" (dark), "simple" (light), "golden"... */
    private const val PROPERTY = "persist.sys.qg.currenttheme"
    private const val LIGHT_THEME = "simple"

    /** Broadcast of the head unit settings (com.qinggan.theme.ThemeManager) after the theme is changed. */
    const val ACTION_CHANGED = "action.qg.theme.changed"

    /** [ClusterCategories.STATE_NAVI_THEME] value for head unit theme [theme]; null if the theme is unknown. */
    fun naviThemeFor(theme: String?): Int? =
        when {
            theme.isNullOrEmpty() -> null
            theme == LIGHT_THEME -> ClusterCategories.NAVI_THEME_DAY
            else -> ClusterCategories.NAVI_THEME_NIGHT
        }

    /** Navigation view theme for the current head unit theme; null if the property can't be read. */
    fun currentNaviTheme(): Int? = naviThemeFor(read())

    @SuppressLint("PrivateApi")
    private fun read(): String? =
        runCatching {
            Class
                .forName("android.os.SystemProperties")
                .getMethod("get", String::class.java)
                .invoke(null, PROPERTY) as String
        }.onFailure { Log.e(TAG, "Can't read $PROPERTY", it) }
            .getOrNull()
}
