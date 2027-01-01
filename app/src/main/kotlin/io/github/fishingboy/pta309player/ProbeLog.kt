package io.github.fishingboy.pta309player

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 探測用的紀錄：按了什麼、結果如何、期間收到哪些廣播。
 * 存在記憶體裡，產生報告時一起寫進檔案。
 */
object ProbeLog {

    private const val MAX_LINES = 600
    private const val MAX_VALUE_LENGTH = 160

    /** 先知道名字的廣播。車機廠商自訂的要等分析完各程式的 manifest 才知道，見 [listenTo]。 */
    private val KNOWN_ACTIONS = listOf(
        // 許多播放器沿用 AOSP 音樂 app 的廣播來通知曲目資訊
        "com.android.music.metachanged",
        "com.android.music.playstatechanged",
        "com.android.music.playbackcomplete",
        "com.android.music.queuechanged",
        "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED",
        "android.bluetooth.a2dp.profile.action.PLAYING_STATE_CHANGED",
        "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED",
        "android.bluetooth.a2dp-sink.profile.action.PLAYING_STATE_CHANGED",
        "android.bluetooth.a2dp-sink.profile.action.AUDIO_CONFIG_CHANGED",
        "android.bluetooth.avrcp-controller.profile.action.CONNECTION_STATE_CHANGED",
        "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT",
        "android.bluetooth.avrcp-controller.profile.action.PLAYER_SETTING",
        "android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED",
        "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED",
        "android.bluetooth.device.action.ACL_CONNECTED",
        "android.bluetooth.device.action.ACL_DISCONNECTED",
        "android.bluetooth.adapter.action.STATE_CHANGED",
        "android.bluetooth.adapter.action.CONNECTION_STATE_CHANGED",
        "android.media.VOLUME_CHANGED_ACTION",
        "android.media.MASTER_VOLUME_CHANGED_ACTION",
        "android.media.MASTER_MUTE_CHANGED_ACTION",
        "android.media.AUDIO_BECOMING_NOISY",
        Intent.ACTION_MEDIA_BUTTON,
    ) + VendorAvrcp.ACTIONS

    private val MAC_ADDRESS = Regex("(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")

    private val lines = ArrayList<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listenedActions = HashSet<String>()

    /** 有新紀錄時在主執行緒呼叫。 */
    var onChanged: (() -> Unit)? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            add("收到廣播 ${describe(intent)}")
        }
    }

    fun add(message: String) {
        synchronized(lines) {
            lines += "${timeFormat.format(Date())} $message"
            if (lines.size > MAX_LINES) lines.removeAt(0)
        }
        mainHandler.post { onChanged?.invoke() }
    }

    fun snapshot(): List<String> = synchronized(lines) { ArrayList(lines) }

    fun listenedActionCount(): Int = synchronized(listenedActions) { listenedActions.size }

    /** 開始監聽已知的廣播。重複呼叫不會重複註冊。 */
    fun start(context: Context) = listenTo(context, KNOWN_ACTIONS)

    /** 追加要監聽的廣播，已經在聽的會略過。 */
    fun listenTo(context: Context, actions: Collection<String>) {
        val added = synchronized(listenedActions) { actions.filter { listenedActions.add(it) } }
        if (added.isEmpty()) return
        val filter = IntentFilter()
        for (action in added) filter.addAction(action)
        context.applicationContext.registerReceiver(receiver, filter)
    }

    private fun describe(intent: Intent): String {
        val extras = try {
            val bundle = intent.extras
            bundle?.keySet()?.sorted()?.joinToString(", ") { key ->
                @Suppress("DEPRECATION")
                "$key=${valueToString(bundle.get(key))}"
            }
        } catch (e: RuntimeException) {
            // extras 裡有這個 app 沒有的類別時會解不開
            "（extras 無法解析：${e.javaClass.simpleName}）"
        }
        return if (extras.isNullOrEmpty()) "${intent.action}" else "${intent.action} {$extras}"
    }

    private fun valueToString(value: Any?): String {
        val text = when (value) {
            null -> "null"
            // 不記錄藍牙位址，只記裝置名稱
            is BluetoothDevice -> "BluetoothDevice(${safeName(value)})"
            is ByteArray -> "byte[${value.size}]"
            is IntArray -> value.joinToString(prefix = "[", postfix = "]")
            is LongArray -> value.joinToString(prefix = "[", postfix = "]")
            is Array<*> -> value.joinToString(prefix = "[", postfix = "]")
            else -> value.toString()
        }.let { MAC_ADDRESS.replace(it, "（藍牙位址）") }
        return if (text.length > MAX_VALUE_LENGTH) text.substring(0, MAX_VALUE_LENGTH) + "…" else text
    }

    private fun safeName(device: BluetoothDevice): String =
        try {
            device.name ?: "?"
        } catch (e: SecurityException) {
            "?"
        }
}
