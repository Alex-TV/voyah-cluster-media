package ru.voboost.clustermedia.cluster

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import com.qinggan.cluster.info.MediaSrcInfo

/**
 * Minimal binder client of `com.qinggan.cluster` InstrumentClusterService (IInstrumentClusterManagerService).
 *
 * Only safe transactions are implemented on purpose. Never add requestExtractLog (13),
 * requestUpgrade (15), switchToRecoveryMode (16), restoreFactory (17), factoryUpgrade (18)
 * or requestFactoryMode (21).
 *
 * All calls and [Listener] callbacks happen on [handler]'s thread.
 */
class ClusterClient(
    private val context: Context,
    private val handler: Handler,
    private val listener: Listener,
) {
    /** Events from the cluster service. */
    interface Listener {
        fun onServiceConnected()

        fun onServiceDisconnected()

        fun onClusterConnect(connected: Boolean)

        fun onClusterActivityState(
            category: String,
            state: Bundle?,
        )

        fun onPresentation(
            category: String,
            state: Int,
        )

        /** A cluster setting changed; [stateOrdinal] is the ordinal of com.qinggan.cluster.ClusterState. */
        fun onClusterStateChanged(
            stateOrdinal: Int,
            value: Int,
        )
    }

    companion object {
        private const val TAG = "ClusterClient"
        const val SERVICE_PACKAGE = "com.qinggan.cluster"
        const val SERVICE_ACTION = "com.qinggan.cluster.InstrumentClusterService"
        private const val DESCRIPTOR = "com.qinggan.cluster.IInstrumentClusterManagerService"
        private const val CALLBACK_DESCRIPTOR = "com.qinggan.cluster.IInstrumentClusterManagerCallback"
        private const val REBIND_DELAY_MS = 5000L

        private const val TX_START_CLUSTER_ACTIVITY = IBinder.FIRST_CALL_TRANSACTION + 1
        private const val TX_REQUEST_PRESENTATION = IBinder.FIRST_CALL_TRANSACTION + 3
        private const val TX_NOTIFY_READY_TO_SHOW = IBinder.FIRST_CALL_TRANSACTION + 4
        private const val TX_SET_CLUSTER_STATE = IBinder.FIRST_CALL_TRANSACTION + 5
        private const val TX_GET_CLUSTER_STATE = IBinder.FIRST_CALL_TRANSACTION + 6
        private const val TX_UPDATE_MEDIA_SRC_INFO = IBinder.FIRST_CALL_TRANSACTION + 7
        private const val TX_UPDATE_NAVI_INFO = IBinder.FIRST_CALL_TRANSACTION + 10
        private const val TX_REGISTER_CALLBACK = IBinder.FIRST_CALL_TRANSACTION + 18
        private const val TX_UNREGISTER_CALLBACK = IBinder.FIRST_CALL_TRANSACTION + 19

        private const val CB_SET_CLUSTER_CONNECT = IBinder.FIRST_CALL_TRANSACTION
        private const val CB_SET_CLUSTER_ACTIVITY_STATE = IBinder.FIRST_CALL_TRANSACTION + 1
        private const val CB_SET_PRESENTATION_STATE = IBinder.FIRST_CALL_TRANSACTION + 2
        private const val CB_SET_CLUSTER_STATE_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 3
    }

    private var remote: IBinder? = null
    private var bound = false
    private var started = false

    /** True while bound to the cluster service. */
    val isConnected: Boolean get() = remote != null

    private val deathRecipient =
        IBinder.DeathRecipient {
            handler.post {
                // BIND_AUTO_CREATE reconnects by itself when the service restarts
                Log.w(TAG, "Cluster service died")
                onDisconnected()
            }
        }

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName,
                service: IBinder,
            ) {
                handler.post {
                    remote = service
                    runCatching { service.linkToDeath(deathRecipient, 0) }
                    transact(TX_REGISTER_CALLBACK) { it.writeStrongBinder(callback) }
                        .onFailure { Log.e(TAG, "registerCallback failed", it) }
                    Log.i(TAG, "Connected to cluster service")
                    listener.onServiceConnected()
                }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                handler.post { onDisconnected() }
            }
        }

    private val callback =
        object : Binder() {
            override fun onTransact(
                code: Int,
                data: Parcel,
                reply: Parcel?,
                flags: Int,
            ): Boolean {
                if (code == INTERFACE_TRANSACTION) {
                    reply?.writeString(CALLBACK_DESCRIPTOR)
                    return true
                }
                if (code < CB_SET_CLUSTER_CONNECT || code > LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
                data.enforceInterface(CALLBACK_DESCRIPTOR)
                when (code) {
                    CB_SET_CLUSTER_CONNECT -> {
                        val connected = data.readInt() != 0
                        handler.post { listener.onClusterConnect(connected) }
                    }
                    CB_SET_CLUSTER_ACTIVITY_STATE -> {
                        data.readString() // concern
                        val category = data.readString().orEmpty()
                        val state = if (data.readInt() != 0) Bundle.CREATOR.createFromParcel(data) else null
                        handler.post { listener.onClusterActivityState(category, state) }
                    }
                    CB_SET_PRESENTATION_STATE -> {
                        data.readString() // concern
                        val category = data.readString().orEmpty()
                        val state = data.readInt()
                        handler.post { listener.onPresentation(category, state) }
                    }
                    CB_SET_CLUSTER_STATE_CHANGED -> {
                        data.readString() // concern
                        if (data.readInt() != 0) {
                            val stateOrdinal = data.readInt()
                            data.readInt() // value of the enum constant
                            val value = data.readInt()
                            handler.post { listener.onClusterStateChanged(stateOrdinal, value) }
                        }
                    }
                    // key codes, upgrade state: not needed
                }
                return true
            }
        }

    /** Binds to the cluster service and keeps rebinding until [stop]. */
    fun start() {
        started = true
        bind()
    }

    fun stop() {
        started = false
        handler.removeCallbacksAndMessages(connection)
        remote?.let { transact(TX_UNREGISTER_CALLBACK) { p -> p.writeStrongBinder(callback) } }
        if (bound) runCatching { context.unbindService(connection) }
        bound = false
        onDisconnected()
    }

    /** Sends text info for the native cluster media card. */
    fun updateMediaSrcInfo(info: MediaSrcInfo): Result<Unit> =
        transact(TX_UPDATE_MEDIA_SRC_INFO) {
            it.writeInt(1)
            info.writeToParcel(it, 0)
        }

    /** Sends a turn-by-turn hint; written in the com.qinggan.cluster.info.NaviInfo parcel layout. */
    fun updateNaviInfo(turn: NaviTurn): Result<Unit> =
        transact(TX_UPDATE_NAVI_INFO) {
            it.writeInt(1)
            // writeParcelable: creator class name, then the enum ordinal
            it.writeString("com.qinggan.cluster.info.GuideState")
            it.writeInt(if (turn.guiding) NaviTurn.GUIDE_STATE_GUIDING else NaviTurn.GUIDE_STATE_ROAM)
            it.writeString(null) // calcState
            it.writeString(null) // turnByTurnInfo
            it.writeInt(0) // directionId
            it.writeInt(0) // heading
            it.writeInt(0) // destDistance
            it.writeInt(turn.distanceM)
            it.writeInt(0) // remainTime
            it.writeInt(0) // param
            it.writeString(turn.currentRoad)
            it.writeString(turn.turnRoad)
            it.writeInt(1) // display
            it.writeString(null) // roundAboutAngle
            it.writeInt(0) // roundAboutNum
            it.writeInt(0) // roundAboutOut
            it.writeString(null) // destName
            it.writeInt(0) // isStraight
            it.writeInt(turn.iconId)
        }

    /** Starts an activity on the cluster display registered for the intent's category. */
    fun startClusterActivity(intent: Intent): Result<Unit> =
        transact(TX_START_CLUSTER_ACTIVITY) {
            it.writeInt(1)
            intent.writeToParcel(it, 0)
        }

    /** Asks the cluster to switch a presentation on (1) or off (2). */
    fun requestPresentation(
        category: String,
        state: Int,
    ): Result<Unit> =
        transact(TX_REQUEST_PRESENTATION) {
            it.writeString(category)
            it.writeInt(state)
        }

    /** Tells the cluster that our activity is drawn and can be shown. */
    fun notifyReadyToShow(category: String): Result<Unit> = transact(TX_NOTIFY_READY_TO_SHOW) { it.writeString(category) }

    /** Changes a cluster setting; [stateOrdinal] is the ordinal of com.qinggan.cluster.ClusterState. */
    fun setClusterState(
        stateOrdinal: Int,
        value: Int,
    ): Result<Unit> =
        transact(TX_SET_CLUSTER_STATE) {
            it.writeInt(1)
            it.writeInt(stateOrdinal)
            it.writeInt(0) // value of the enum constant, ignored by the service
            it.writeInt(value)
        }

    /** Reads a cluster setting; [stateOrdinal] is the ordinal of com.qinggan.cluster.ClusterState. */
    fun getClusterState(stateOrdinal: Int): Result<Int> =
        transact(TX_GET_CLUSTER_STATE, { it.readInt() }) {
            it.writeInt(1)
            it.writeInt(stateOrdinal)
            it.writeInt(0) // value, ignored by the service
        }

    private fun bind() {
        if (bound || !started) return
        val intent = Intent(SERVICE_ACTION).setPackage(SERVICE_PACKAGE)
        bound = runCatching { context.bindService(intent, connection, Context.BIND_AUTO_CREATE) }
            .onFailure { Log.e(TAG, "bindService failed", it) }
            .getOrDefault(false)
        if (!bound) {
            Log.w(TAG, "Cluster service not available")
            scheduleRebind()
        }
    }

    private fun scheduleRebind() {
        if (!started) return
        if (bound) runCatching { context.unbindService(connection) }
        bound = false
        handler.postAtTime({ bind() }, connection, android.os.SystemClock.uptimeMillis() + REBIND_DELAY_MS)
    }

    private fun onDisconnected() {
        val wasConnected = remote != null
        remote?.let { runCatching { it.unlinkToDeath(deathRecipient, 0) } }
        remote = null
        if (wasConnected) listener.onServiceDisconnected()
    }

    private fun transact(
        code: Int,
        write: (Parcel) -> Unit,
    ): Result<Unit> = transact(code, {}, write)

    private fun <T> transact(
        code: Int,
        read: (Parcel) -> T,
        write: (Parcel) -> Unit,
    ): Result<T> {
        val binder = remote ?: return Result.failure(IllegalStateException("Cluster service not connected"))
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            runCatching {
                data.writeInterfaceToken(DESCRIPTOR)
                write(data)
                binder.transact(code, data, reply, 0)
                reply.readException()
                read(reply)
            }
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}
