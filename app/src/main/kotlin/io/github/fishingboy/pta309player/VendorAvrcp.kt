package io.github.fishingboy.pta309player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import java.lang.reflect.InvocationTargetException

/**
 * 車機原廠（AutoChips）的藍牙音樂控制。
 *
 * 這台車機的藍牙音樂不走 Android 的媒體按鍵，原廠程式是用系統內建的
 * `BluetoothAvrcpCtPlayerManage` 對手機下指令，曲目資訊與播放進度則用廣播送出來。
 * 這個類別在車機的系統裡、不在 SDK 裡，所以用反射呼叫。
 */
object VendorAvrcp {

    const val CMD_PLAY = 1
    const val CMD_PAUSE = 2
    const val CMD_PREVIOUS = 3
    const val CMD_NEXT = 4

    private const val TAG = "VendorAvrcp"
    private const val CLASS_NAME = "com.autochips.bluetooth.avrcpct.BluetoothAvrcpCtPlayerManage"

    private const val PREFIX = "com.autochips.bluetooth.avrcpct.AvrcpCtPlayerUtility."
    private const val ACTION_MEDIA_DATA = PREFIX + "action.ACTION_MEDIA_DATA_UPDATE"
    private const val ACTION_PLAYBACK_DATA = PREFIX + "action.ACTION_PLAYBACK_DATA_UPDATE"
    private const val EXTRA_TITLE = PREFIX + "extra.MEDIA_TITLE"
    private const val EXTRA_ARTIST = PREFIX + "extra.MEDIA_ARTIST"

    // 原廠程式把 MEDIA 拼成 MEIDA
    private const val EXTRA_ALBUM = PREFIX + "extra.MEIDA_ALBUM"
    private const val EXTRA_LENGTH = PREFIX + "extra.MEDIA_LENGTH"
    private const val EXTRA_POSITION = PREFIX + "extra.MEDIA_POSITION"
    private const val EXTRA_STATUS = PREFIX + "extra.PLAYBACK_STATUS"
    private const val STATUS_PLAYING = 1

    private const val ACTION_PROFILE_CHANGED = "android.bluetooth.profilemanager.action.PROFILE_CHANGED"
    private const val EXTRA_PROFILE = "android.bluetooth.profilemanager.extra.ATCPROFILE"
    private const val EXTRA_PROFILE_STATE = "android.bluetooth.profilemanager.extra.EXTRA_NEW_STATE"
    private const val PROFILE_A2DP_SINK = "Bluetooth_A2DP_SINK"

    /** A2DP 接收端的狀態：15 是正在串流（播放中）。 */
    private const val A2DP_STREAMING = 15

    var title: String? = null
        private set
    var artist: String? = null
        private set
    var album: String? = null
        private set

    /** 曲目總長度與目前位置，單位毫秒；不知道時是 0。 */
    var lengthMs = 0
        private set
    var positionMs = 0
        private set

    /** 手機是否正在播放。還沒收到任何狀態是 null。 */
    var playing: Boolean? = null
        private set

    /** 曲目資訊、進度或播放狀態有變時在主執行緒呼叫。 */
    var onChanged: (() -> Unit)? = null

    /** 判定手機換了播放來源時在主執行緒呼叫。這是用猜的，見 [SourceSwitchDetector]。 */
    var onSourceSwitched: (() -> Unit)? = null

    private val sourceSwitch = SourceSwitchDetector()

    private var manager: Any? = null
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_MEDIA_DATA -> {
                    title = intent.getStringExtra(EXTRA_TITLE)
                    artist = intent.getStringExtra(EXTRA_ARTIST)
                    album = intent.getStringExtra(EXTRA_ALBUM)
                }
                ACTION_PLAYBACK_DATA -> {
                    lengthMs = intent.getIntExtra(EXTRA_LENGTH, 0)
                    positionMs = intent.getIntExtra(EXTRA_POSITION, 0)
                    val status = intent.getByteExtra(EXTRA_STATUS, (-1).toByte()).toInt()
                    if (status >= 0) playing = status == STATUS_PLAYING
                }
                ACTION_PROFILE_CHANGED ->
                    if (intent.getStringExtra(EXTRA_PROFILE) == PROFILE_A2DP_SINK &&
                        intent.hasExtra(EXTRA_PROFILE_STATE)
                    ) {
                        playing = intent.getIntExtra(EXTRA_PROFILE_STATE, 0) == A2DP_STREAMING
                    }
            }
            notifyChanged()
        }
    }

    private fun notifyChanged() {
        onChanged?.invoke()
        // 三個欄位都沒有時當成沒有曲目資訊
        val parts = listOf(title, artist, album).map { it.orEmpty() }
        val track = if (parts.all { it.isEmpty() }) "" else parts.joinToString("\u0000")
        if (sourceSwitch.update(playing, track, SystemClock.elapsedRealtime())) onSourceSwitched?.invoke()
    }

    /** 取得原廠的控制物件並開始收曲目資訊。重複呼叫沒有副作用。 */
    fun connect(context: Context) {
        val appContext = context.applicationContext
        if (!receiverRegistered) {
            val filter = IntentFilter()
            filter.addAction(ACTION_MEDIA_DATA)
            filter.addAction(ACTION_PLAYBACK_DATA)
            filter.addAction(ACTION_PROFILE_CHANGED)
            appContext.registerReceiver(receiver, filter)
            receiverRegistered = true
        }
        if (manager != null) return
        try {
            manager = Class.forName(CLASS_NAME)
                .getMethod("getInstance", Context::class.java)
                .invoke(null, appContext)
        } catch (e: Throwable) {
            Log.w(TAG, "取得原廠控制物件失敗", unwrap(e))
        }
    }

    /** 送出 [CMD_PLAY]、[CMD_PAUSE]、[CMD_PREVIOUS]、[CMD_NEXT] 其中之一。 */
    fun send(command: Int): Boolean =
        call("sendAvrcpCommand", arrayOf(Int::class.javaPrimitiveType!!), command) != FAILED

    /** 依目前的播放狀態送出播放或暫停。狀態不明時先當成播放中。 */
    fun togglePlayPause() {
        val nowPlaying = playing ?: true
        if (send(if (nowPlaying) CMD_PAUSE else CMD_PLAY)) {
            // 先照送出的指令更新，畫面不必等手機回報；手機回報後會再校正
            playing = !nowPlaying
            notifyChanged()
        }
    }

    /** 畫面回到前景時呼叫，車機從這時開始回報曲目資訊與進度。 */
    fun resume() {
        // 離開期間車機不回報，不拿離開前的狀態來比
        sourceSwitch.reset()
        call("notifyResume", emptyArray())
        val state = call("getA2dpSinkStateValue", emptyArray())
        if (state is Int) playing = state == A2DP_STREAMING
    }

    /** 畫面離開前景時呼叫。 */
    fun pause() {
        call("notifyRevoke", emptyArray())
    }

    private val FAILED = Any()

    private fun call(name: String, types: Array<Class<*>>, vararg args: Any): Any? {
        val target = manager ?: return FAILED
        return try {
            target.javaClass.getMethod(name, *types).invoke(target, *args)
        } catch (e: Throwable) {
            Log.w(TAG, "呼叫 $name 失敗", unwrap(e))
            FAILED
        }
    }

    private fun unwrap(e: Throwable): Throwable = (e as? InvocationTargetException)?.targetException ?: e
}
