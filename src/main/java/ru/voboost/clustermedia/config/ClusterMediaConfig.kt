package ru.voboost.clustermedia.config

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import ru.voboost.clustermedia.navi.NaviAppConfig
import java.io.File

/**
 * App configuration.
 *
 * Loaded from `<external files dir>/config.json` if present
 * (`/storage/emulated/0/Android/data/ru.voboost.clustermedia/files/config.json`),
 * otherwise from the bundled `assets/config.json`.
 *
 * @property packages media apps to mirror to the cluster; empty list means any app
 * @property textEnabled send title/artist/album to the native cluster media card
 * @property sourceType [com.qinggan.cluster.info.MediaSrcType] name reported to the cluster
 * @property coverEnabled show the cover card activity on the cluster media display
 * @property notificationLogEnabled record notifications of [notificationLogPackages] for research
 * @property notificationLogPackages apps whose notifications are recorded; empty list means all apps
 * @property naviEnabled send turn-by-turn hints from navigation app notifications to the cluster
 * @property naviApps adapters of navigation apps
 * @property naviUnknownIcon Baidu maneuver code for an arrow not found in the adapter icons
 * @property naviClusterApp navigation app moved to the cluster navigation display while the cluster shows
 *   a navigation window; empty: off
 * @property widgetApp navigation app moved to the launcher map card while it is minimized; empty: off
 */
data class ClusterMediaConfig(
    val packages: List<String> = emptyList(),
    val textEnabled: Boolean = true,
    val sourceType: String = DEFAULT_SOURCE_TYPE,
    val coverEnabled: Boolean = true,
    val notificationLogEnabled: Boolean = false,
    val notificationLogPackages: List<String> = emptyList(),
    val naviEnabled: Boolean = false,
    val naviApps: List<NaviAppConfig> = emptyList(),
    val naviUnknownIcon: Int = DEFAULT_NAVI_UNKNOWN_ICON,
    val naviClusterApp: String = "",
    val widgetApp: String = "",
) {
    /** True if media sessions of [packageName] should be mirrored. */
    fun isAllowed(packageName: String): Boolean = packages.isEmpty() || packageName in packages

    companion object {
        private const val TAG = "ClusterMediaConfig"
        const val FILE_NAME = "config.json"
        const val DEFAULT_SOURCE_TYPE = "NetworkMusic"

        /** Baidu code "straight". */
        const val DEFAULT_NAVI_UNKNOWN_ICON = 1

        /** Parses config JSON; missing fields fall back to defaults. */
        fun parse(json: String): Result<ClusterMediaConfig> =
            runCatching {
                val root = JSONObject(json)
                val text = root.optJSONObject("text")
                val cover = root.optJSONObject("cover")
                val notificationLog = root.optJSONObject("notification_log")
                val navi = root.optJSONObject("navi")
                val naviApps = navi?.optJSONArray("apps")
                ClusterMediaConfig(
                    packages = stringList(root.optJSONArray("packages")),
                    textEnabled = text?.optBoolean("enabled", true) ?: true,
                    sourceType = text?.optString("source_type", DEFAULT_SOURCE_TYPE) ?: DEFAULT_SOURCE_TYPE,
                    coverEnabled = cover?.optBoolean("enabled", true) ?: true,
                    notificationLogEnabled = notificationLog?.optBoolean("enabled", false) ?: false,
                    notificationLogPackages = stringList(notificationLog?.optJSONArray("packages")),
                    naviEnabled = navi?.optBoolean("enabled", false) ?: false,
                    naviApps =
                        if (naviApps == null) {
                            emptyList()
                        } else {
                            (0 until naviApps.length()).mapNotNull { i -> naviApps.optJSONObject(i)?.let { NaviAppConfig.parse(it) } }
                        },
                    naviUnknownIcon = navi?.optInt("unknown_icon", DEFAULT_NAVI_UNKNOWN_ICON) ?: DEFAULT_NAVI_UNKNOWN_ICON,
                    naviClusterApp = navi?.optString("cluster_app").orEmpty().trim(),
                    widgetApp = navi?.optString("widget_app").orEmpty().trim(),
                )
            }

        private fun stringList(array: JSONArray?): List<String> =
            if (array == null) {
                emptyList()
            } else {
                (0 until array.length())
                    .map { array.optString(it).trim() }
                    .filter { it.isNotEmpty() }
            }

        /** External override path, if external storage is available. */
        fun externalFile(context: Context): File? = context.getExternalFilesDir(null)?.let { File(it, FILE_NAME) }

        /** Loads the external override, then the bundled asset, then defaults. Never fails. */
        fun load(context: Context): ClusterMediaConfig {
            externalFile(context)?.takeIf { it.isFile }?.let { file ->
                parse(file.readText())
                    .onSuccess { return it }
                    .onFailure { Log.e(TAG, "Invalid ${file.absolutePath}, using bundled config", it) }
            }
            return runCatching { context.assets.open(FILE_NAME).bufferedReader().use { it.readText() } }
                .mapCatching { parse(it).getOrThrow() }
                .onFailure { Log.e(TAG, "Bundled config failed, using defaults", it) }
                .getOrDefault(ClusterMediaConfig())
        }
    }
}
