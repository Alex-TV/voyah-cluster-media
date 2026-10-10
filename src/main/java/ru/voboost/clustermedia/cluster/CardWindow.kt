package ru.voboost.clustermedia.cluster

/**
 * Part of the 1920x720 media display that the cluster actually shows (inside the left dial).
 * Values are the stock media card geometry (com.qinggan.instrumentcard PanelView, H97C platform).
 *
 * @property style cluster theme name used in the stock card resource names
 */
data class CardWindow(
    val style: String,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
) {
    companion object {
        val SIMPLE = CardWindow("simple", 66, 200, 574, 464)
        val CLASSIC = CardWindow("classic", 129, 209, 466, 466)
        val WHITE = CardWindow("white", 65, 154, 477, 506)
        val GOLDEN = CardWindow("golden", 90, 122, 446, 416)

        /** Window for a cluster theme ([ClusterCategories.STATE_THEME_MODE] value); unknown -> [SIMPLE]. */
        fun forTheme(theme: Int): CardWindow =
            when (theme) {
                2 -> CLASSIC
                4 -> WHITE
                5 -> GOLDEN
                else -> SIMPLE
            }
    }
}
