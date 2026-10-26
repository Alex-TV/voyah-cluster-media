package ru.voboost.clustermedia.cluster

/**
 * Decides when the navigation app goes to the map card of the launcher home screen (virtual display
 * [WIDGET_DISPLAY_NAME], made by the voboost-script map-widget agent):
 *
 * - open on a head unit screen or on the cluster: left there;
 * - running, but not visible on any display (minimized): moved to the card;
 * - tap on the card: moved to the main screen.
 *
 * Pure logic, no Android calls: each event returns the action to perform.
 */
class WidgetDisplayController(
    private val packageName: String,
) {
    /** Action for the caller to perform. */
    sealed class Action {
        object MoveToWidget : Action()

        object MoveToMain : Action()
    }

    /** True while the app is on the card display (or moved there and not seen elsewhere since). */
    var onWidget = false
        private set

    /**
     * Current state of the app: [widgetAvailable] the card display exists, [running] the app has a live
     * activity (null: unknown), [stopped] all its activities are stopped, [displayName] the display with its window
     * (null: none), [onCluster] the cluster navigation owns the app right now.
     */
    fun onCheck(
        widgetAvailable: Boolean,
        running: Boolean?,
        stopped: Boolean,
        displayName: String?,
        onCluster: Boolean,
    ): Action? {
        if (packageName.isEmpty() || !widgetAvailable || onCluster) {
            onWidget = false
            return null
        }
        if (displayName == WIDGET_DISPLAY_NAME) {
            onWidget = true
            return null
        }
        if (displayName != null || running != true) {
            onWidget = false
            return null
        }
        // Windows of the card display may be unseen: the app is taken as still there while it is not stopped
        // (on the card it stays visible). Stopped: it was opened elsewhere (dock, launcher icon) and minimized again
        if (onWidget && !stopped) return null
        onWidget = true
        return Action.MoveToWidget
    }

    /** The app was force-stopped (dock, settings): the card shows its placeholder until the app is opened by hand. */
    fun onClosed() {
        onWidget = false
    }

    /** Tap on the card: the app is opened on the main screen whether it was on the card or not. */
    fun onTap(): Action? {
        if (packageName.isEmpty()) return null
        onWidget = false
        return Action.MoveToMain
    }

    companion object {
        /** Name of the launcher map card display. */
        const val WIDGET_DISPLAY_NAME = "widget"
    }
}
