package ru.voboost.clustermedia.cluster

/**
 * Decides when to start the cover card activity on the cluster media display and when to
 * tell the cluster it is ready to show. Same handshake as Baidu navi uses for NAVI_FULL:
 *
 * 1. service reports activity state for [ClusterCategories.MEDIA] (the virtual display exists) -> start activity;
 * 2. cluster requests [ClusterCategories.MEDIA_SMALL] open and the activity is visible -> notifyReadyToShow.
 *
 * The stock media card (com.qinggan.instrumentcard) uses the same display and may start later, covering ours.
 * It reports MEDIA visible on resume, so a visible state and an open request bring our activity to front again.
 *
 * Pure logic, no Android calls: each event returns the actions to perform.
 */
class CoverCardController(
    private val enabled: Boolean,
) {
    /** Action for the caller to perform. */
    enum class Action { START_ACTIVITY, NOTIFY_READY }

    private var activityStarted = false
    private var activityVisible = false
    private var presentationRequested = false

    /** Cluster service (re)connected or disconnected: the display and activity must be set up again. */
    fun onServiceConnection(): List<Action> {
        activityStarted = false
        presentationRequested = false
        return emptyList()
    }

    /** Activity state for [category] received from the cluster service; [visible] - some card was resumed there. */
    fun onClusterActivityState(
        category: String,
        visible: Boolean,
    ): List<Action> {
        if (!enabled || category != ClusterCategories.MEDIA) return emptyList()
        // Our card hiding the stock one makes it report invisible: no restart loop
        if (activityStarted && !visible) return emptyList()
        activityStarted = true
        return listOf(Action.START_ACTIVITY)
    }

    /** Presentation request from the cluster. */
    fun onPresentation(
        category: String,
        state: Int,
    ): List<Action> {
        if (!enabled || category != ClusterCategories.MEDIA_SMALL) return emptyList()
        presentationRequested = state == ClusterCategories.PRESENTATION_OPEN
        if (!presentationRequested) return emptyList()
        activityStarted = true
        return listOf(Action.START_ACTIVITY) + readyIfPossible()
    }

    /** Cover card activity became visible or hidden on its display. */
    fun onCardVisible(visible: Boolean): List<Action> {
        activityVisible = visible
        if (visible) activityStarted = true
        return readyIfPossible()
    }

    /** Card activity was destroyed: start it again on the next activity state. */
    fun onCardDestroyed() {
        activityStarted = false
        activityVisible = false
    }

    private fun readyIfPossible(): List<Action> =
        if (enabled && presentationRequested && activityVisible) listOf(Action.NOTIFY_READY) else emptyList()
}
