package ru.voboost.clustermedia.cluster

/**
 * Decides when the navigation app goes to the cluster navigation display: the cluster opens a navigation
 * window ([ClusterCategories.NAVI_FULL] or [ClusterCategories.NAVI_SMALL]) -> move the app there and report
 * it ready; the open window is closed -> move the app back to the main display.
 *
 * Pure logic, no Android calls: each event returns the action to perform.
 */
class NaviDisplayController(
    private val packageName: String,
) {
    /** Action for the caller to perform. */
    sealed class Action {
        data class MoveToCluster(
            val category: String,
        ) : Action()

        object MoveToMain : Action()
    }

    /** Navigation window open on the cluster; null if none. */
    var openCategory: String? = null
        private set

    /**
     * The app is seen on display [displayName] (null: not found) while a navigation window is open: if that is a
     * head unit display, the app was opened there (launcher button) and the cluster shows its last frame.
     * Returns the window to close so the cluster goes back to its default view; null to keep it.
     */
    fun windowToClose(displayName: String?): String? =
        openCategory?.takeIf { displayName != null && !displayName.startsWith(CLUSTER_DISPLAY_PREFIX) }

    /**
     * The app was force-stopped while on the cluster: returns the window to close so the cluster goes back to its
     * default view instead of the last frame; null if none is open. Its close request brings no move back.
     */
    fun onAppClosed(): String? = openCategory.also { openCategory = null }

    /** Presentation request from the cluster. */
    fun onPresentation(
        category: String,
        state: Int,
    ): Action? {
        if (packageName.isEmpty() || category !in NAVI_WINDOWS) return null
        return when (state) {
            ClusterCategories.PRESENTATION_OPEN -> {
                openCategory = category
                Action.MoveToCluster(category)
            }
            // Switching full <-> small may open the new window before closing the old one
            ClusterCategories.PRESENTATION_CLOSE ->
                if (category == openCategory) {
                    openCategory = null
                    Action.MoveToMain
                } else {
                    null
                }
            else -> null
        }
    }

    private companion object {
        val NAVI_WINDOWS = setOf(ClusterCategories.NAVI_FULL, ClusterCategories.NAVI_SMALL)
        const val CLUSTER_DISPLAY_PREFIX = "Cluster-"
    }
}
