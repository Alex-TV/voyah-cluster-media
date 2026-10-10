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

    private var openCategory: String? = null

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
    }
}
