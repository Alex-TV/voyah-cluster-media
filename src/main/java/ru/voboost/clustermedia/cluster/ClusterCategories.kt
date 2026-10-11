package ru.voboost.clustermedia.cluster

/** Cluster presentation categories and states used by com.qinggan.cluster. */
object ClusterCategories {
    /** Category of the "Cluster-Media-Display" virtual display (activity launch). */
    const val MEDIA = "qg.car.cluster.MEDIA"

    /** Presentation category the cluster requests (socket cmd 0x81) to show the media window. */
    const val MEDIA_SMALL = "qg.car.cluster.MEDIA_SMALL"

    /** Category of the "Cluster-Navi-Display" virtual display (activity launch). */
    const val NAVI = "qg.car.cluster.NAVI"

    /** Navigation windows the cluster requests: whole screen and small one. */
    const val NAVI_FULL = "qg.car.cluster.NAVI_FULL"
    const val NAVI_SMALL = "qg.car.cluster.NAVI_SMALL"

    const val PRESENTATION_OPEN = 1
    const val PRESENTATION_CLOSE = 2

    /** Ordinal of ClusterState.THEM_MODE: cluster theme (1 simple, 2 classic, 4 white, 5 golden). */
    const val STATE_THEME_MODE = 8

    /** Ordinal of ClusterState.NAVI_SHOW_THEM: colors of the cluster navigation view ([NAVI_THEME_DAY] or [NAVI_THEME_NIGHT]). */
    const val STATE_NAVI_THEME = 15

    /** [STATE_NAVI_THEME] values, as the stock Baidu navigation sends them. */
    const val NAVI_THEME_DAY = 1
    const val NAVI_THEME_NIGHT = 2

    /** Bundle key of [com.qinggan.cluster.ClusterActivityState]: launch options are set, display exists. */
    const val KEY_VISIBLE = "com.qg:activityState.visible"
}
