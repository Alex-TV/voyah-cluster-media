package ru.voboost.clustermedia.navi

import org.json.JSONObject

/**
 * Adapter of one navigation app: where its notification keeps the hint.
 *
 * @property packageName navigation app
 * @property maneuverView id name of the ImageView with the maneuver arrow in the notification custom view
 * @property distanceExtra notification extra with the distance text ("310 м")
 * @property roadExtra notification extra with the street name
 * @property icons drawable name in the app -> Baidu maneuver code shown by the cluster
 * @property screen view ids of the maneuver panel on the app screen, null: no screen source
 */
data class NaviAppConfig(
    val packageName: String,
    val maneuverView: String,
    val distanceExtra: String = "android.title",
    val roadExtra: String = "android.text",
    val icons: Map<String, Int> = emptyMap(),
    val screen: NaviScreenConfig? = null,
) {
    companion object {
        /** Parses one entry of `navi.apps`; null without a package. */
        fun parse(json: JSONObject): NaviAppConfig? {
            val packageName = json.optString("package").trim().ifEmpty { return null }
            val icons = json.optJSONObject("icons")
            return NaviAppConfig(
                packageName = packageName,
                maneuverView = json.optString("maneuver_view"),
                distanceExtra = json.optString("distance", "android.title"),
                roadExtra = json.optString("road", "android.text"),
                icons = icons?.keys()?.asSequence()?.associateWith { icons.optInt(it) }.orEmpty(),
                screen = json.optJSONObject("screen")?.let { NaviScreenConfig.parse(it) },
            )
        }
    }
}

/**
 * Maneuver panel of the app screen, read while the app is open (its notification has no hint then).
 * Values are view id names.
 *
 * @property maneuverImage arrow image, cut from a screenshot
 * @property distance distance number ("310")
 * @property unit distance unit (" м"), may be empty if [distance] holds the unit
 * @property road street of the maneuver
 */
data class NaviScreenConfig(
    val maneuverImage: String,
    val distance: String,
    val unit: String = "",
    val road: String = "",
) {
    companion object {
        /** Parses `screen` of an adapter; null without the distance view. */
        fun parse(json: JSONObject): NaviScreenConfig? {
            val distance = json.optString("distance").ifEmpty { return null }
            return NaviScreenConfig(
                maneuverImage = json.optString("maneuver_image"),
                distance = distance,
                unit = json.optString("unit"),
                road = json.optString("road"),
            )
        }
    }
}
