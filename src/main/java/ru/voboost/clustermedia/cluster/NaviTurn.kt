package ru.voboost.clustermedia.cluster

/**
 * Turn-by-turn hint for the cluster (fields of com.qinggan.cluster.info.NaviInfo that the service uses).
 *
 * @property guiding true: show the hint; false: route guidance off (GuideState.ROAM), only [currentRoad] is shown
 * @property iconId raw Baidu maneuver code (turn kind): 1 straight, 3 right, 7 left, 5 U-turn, 24 finish...
 * @property distanceM distance to the maneuver; the service formats it as m/km
 */
data class NaviTurn(
    val guiding: Boolean,
    val iconId: Int = 0,
    val distanceM: Int = 0,
    val turnRoad: String = "",
    val currentRoad: String = "",
) {
    companion object {
        /** Ordinals of com.qinggan.cluster.info.GuideState. */
        const val GUIDE_STATE_GUIDING = 5
        const val GUIDE_STATE_ROAM = 7

        /** Baidu code "no maneuver". */
        const val ICON_NONE = 0
    }
}
