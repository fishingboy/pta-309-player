package io.github.fishingboy.pta309player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * 車機原廠（AutoChips）的藍牙音樂控制。
 *
 * 原廠藍牙程式不走 Android 的媒體按鍵，而是用系統內建的
 * `BluetoothAvrcpCtPlayerManage` 對手機下指令，曲目資訊則用廣播送出來。
 * 這個類別在車機的系統裡、不在 SDK 裡，所以全部用反射呼叫。
 *
 * 原廠程式是編譯過的，只看得出它呼叫「第幾個方法」而看不到名字，
 * 所以這裡照 Dalvik 排方法表的規則把編號對回方法，並且先核對型別再呼叫。
 */
object VendorAvrcp {

    const val CMD_PLAY = 1
    const val CMD_PAUSE = 2
    const val CMD_PREVIOUS = 3
    const val CMD_NEXT = 4

    const val ACTION_MEDIA_DATA = "com.autochips.bluetooth.avrcpct.AvrcpCtPlayerUtility.action.ACTION_MEDIA_DATA_UPDATE"
    const val ACTION_PLAYBACK_DATA = "com.autochips.bluetooth.avrcpct.AvrcpCtPlayerUtility.action.ACTION_PLAYBACK_DATA_UPDATE"
    const val ACTION_COMMAND_RESULT = "com.autochips.bluetooth.avrcpct.AvrcpCtPlayerUtility.action.ACTION_PASSTHROUGH_CMD_CNF"
    const val ACTION_PROFILE_CHANGED = "android.bluetooth.profilemanager.action.PROFILE_CHANGED"

    /** 原廠藍牙音樂畫面開著時才有人收的廣播，只認得上一首與下一首。 */
    const val ACTION_BTMUSIC_KEY = "com.android.btmusic.action_mediabutton"
    const val EXTRA_BTMUSIC_KEY_CODE = "com.android.btmusic.extra.mediabutton.KEY_CODE"

    val ACTIONS = listOf(ACTION_MEDIA_DATA, ACTION_PLAYBACK_DATA, ACTION_COMMAND_RESULT, ACTION_PROFILE_CHANGED)

    private const val CLASS_NAME = "com.autochips.bluetooth.avrcpct.BluetoothAvrcpCtPlayerManage"
    private const val EXTRA_PREFIX = "com.autochips.bluetooth.avrcpct.AvrcpCtPlayerUtility.extra."
    private const val EXTRA_PROFILE = "android.bluetooth.profilemanager.extra.ATCPROFILE"
    private const val EXTRA_PROFILE_STATE = "android.bluetooth.profilemanager.extra.EXTRA_NEW_STATE"
    private const val PROFILE_A2DP_SINK = "Bluetooth_A2DP_SINK"

    /** A2DP 接收端的狀態：15 是正在串流（播放中）。 */
    private const val A2DP_STREAMING = 15

    // 原廠程式呼叫的方法編號。Object 自己的方法佔掉前 11 個。
    private const val OBJECT_METHODS = 11
    private const val SLOT_A2DP_STATE = 17
    private const val SLOT_AVRCP_STATE = 19
    private const val SLOT_RESUME = 29
    private const val SLOT_PAUSE = 30
    private const val SLOT_COMMAND = 37

    private val OBJECT_METHOD_NAMES = setOf("clone", "equals", "finalize", "hashCode", "toString")

    class Track(
        val title: String?,
        val artist: String?,
        val album: String?,
        val lengthMs: Int,
        val positionMs: Int,
    )

    @Volatile
    var track: Track? = null
        private set

    /** 手機是否正在播放。還沒收到任何狀態是 null。 */
    @Volatile
    var playing: Boolean? = null
        private set

    var onChanged: (() -> Unit)? = null

    private var manager: Any? = null
    private var slots: List<Method>? = null
    private var commandMethod: Method? = null
    private var slotsTrusted = false
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            try {
                handle(intent)
            } catch (e: RuntimeException) {
                ProbeLog.add("解讀原廠廣播失敗：${e.javaClass.simpleName}: ${e.message}")
            }
            onChanged?.invoke()
        }
    }

    /** 取得原廠的控制物件並開始收曲目資訊。重複呼叫沒有副作用。 */
    @Synchronized
    fun connect(context: Context) {
        val appContext = context.applicationContext
        if (!receiverRegistered) {
            val filter = IntentFilter()
            for (action in ACTIONS) filter.addAction(action)
            appContext.registerReceiver(receiver, filter)
            receiverRegistered = true
        }
        if (manager != null) return
        try {
            val cls = Class.forName(CLASS_NAME)
            manager = cls.getMethod("getInstance", Context::class.java).invoke(null, appContext)
            val table = virtualMethods(cls)
            slots = table
            val byNumber = slot(SLOT_COMMAND)
            // 其他幾個編號的型別也對得上，才相信整張表的順序是對的
            slotsTrusted = cls.superclass == Any::class.java &&
                byNumber != null && isCommandLike(byNumber) &&
                isGetter(slot(SLOT_A2DP_STATE)) && isGetter(slot(SLOT_AVRCP_STATE)) &&
                isNoArg(slot(SLOT_RESUME)) && isNoArg(slot(SLOT_PAUSE))
            commandMethod = if (slotsTrusted) byNumber else guessCommandMethod(table)
            ProbeLog.add(
                "原廠控制物件：${if (manager == null) "getInstance 回傳 null" else "已取得"}，" +
                    "指令方法：${commandMethod?.let { signature(it) } ?: "找不到"}" +
                    if (slotsTrusted) "（編號核對通過）" else "（編號對不上，改用名稱猜）",
            )
        } catch (e: Throwable) {
            ProbeLog.add("取得原廠控制物件失敗：${describe(e)}")
        }
    }

    fun isAvailable(): Boolean = manager != null && commandMethod != null

    /** 送出 [CMD_PLAY]、[CMD_PAUSE]、[CMD_PREVIOUS]、[CMD_NEXT] 其中之一。 */
    fun send(command: Int): Boolean {
        val target = manager
        val method = commandMethod
        if (target == null || method == null) {
            ProbeLog.add("　原廠藍牙指令 $command：沒有可用的控制物件")
            return false
        }
        return try {
            val result = method.invoke(target, boxed(command, method.parameterTypes[0]))
            ProbeLog.add("　原廠藍牙指令 ${method.name}($command)：已執行，回傳 $result")
            true
        } catch (e: Throwable) {
            ProbeLog.add("　原廠藍牙指令 ${method.name}($command)：失敗，${describe(e)}")
            false
        }
    }

    /** 依目前的播放狀態送出播放或暫停。狀態不明時先當成播放中。 */
    fun togglePlayPause(): Boolean {
        val nowPlaying = queryPlaying() ?: playing ?: true
        val sent = send(if (nowPlaying) CMD_PAUSE else CMD_PLAY)
        // 手機不一定會回報狀態，先照送出的指令記著，下次才會送相反的
        if (sent) playing = !nowPlaying
        return sent
    }

    /** 畫面回到前景時呼叫，原廠畫面在這時要求開始回報曲目資訊。 */
    fun resume() = callLifecycle(SLOT_RESUME)

    /** 畫面離開前景時呼叫。 */
    fun pause() = callLifecycle(SLOT_PAUSE)

    private fun callLifecycle(number: Int) {
        val target = manager ?: return
        if (!slotsTrusted) return
        val method = slot(number) ?: return
        try {
            method.invoke(target)
            ProbeLog.add("呼叫原廠 ${method.name}()：已執行")
        } catch (e: Throwable) {
            ProbeLog.add("呼叫原廠 ${method.name}()：失敗，${describe(e)}")
        }
    }

    private fun queryPlaying(): Boolean? {
        val target = manager ?: return null
        if (!slotsTrusted) return null
        return try {
            (slot(SLOT_A2DP_STATE)?.invoke(target) as? Int)?.let { it == A2DP_STREAMING }
        } catch (e: Throwable) {
            null
        }
    }

    private fun handle(intent: Intent) {
        when (intent.action) {
            ACTION_MEDIA_DATA -> {
                val old = track
                track = Track(
                    title = intent.getStringExtra(EXTRA_PREFIX + "MEDIA_TITLE"),
                    artist = intent.getStringExtra(EXTRA_PREFIX + "MEDIA_ARTIST"),
                    // 原廠程式把 MEDIA 拼成 MEIDA
                    album = intent.getStringExtra(EXTRA_PREFIX + "MEIDA_ALBUM"),
                    lengthMs = old?.lengthMs ?: 0,
                    positionMs = old?.positionMs ?: 0,
                )
            }
            ACTION_PLAYBACK_DATA -> {
                val old = track
                track = Track(
                    title = old?.title,
                    artist = old?.artist,
                    album = old?.album,
                    lengthMs = intent.getIntExtra(EXTRA_PREFIX + "MEDIA_LENGTH", 0),
                    positionMs = intent.getIntExtra(EXTRA_PREFIX + "MEDIA_POSITION", 0),
                )
                // 1 是播放中（原廠畫面以此決定顯示播放還是暫停鈕）
                val status = intent.getByteExtra(EXTRA_PREFIX + "PLAYBACK_STATUS", (-1).toByte()).toInt()
                if (status >= 0) playing = status == 1
            }
            ACTION_PROFILE_CHANGED ->
                if (intent.getStringExtra(EXTRA_PROFILE) == PROFILE_A2DP_SINK) {
                    val extras = intent.extras
                    if (extras != null && extras.containsKey(EXTRA_PROFILE_STATE)) {
                        @Suppress("DEPRECATION")
                        (extras.get(EXTRA_PROFILE_STATE) as? Int)?.let { playing = it == A2DP_STREAMING }
                    }
                }
        }
    }

    /** 寫進報告：控制類別有哪些方法與常數，以及編號對到哪個方法。 */
    fun reportLines(): List<String> {
        val lines = ArrayList<String>()
        val cls = try {
            Class.forName(CLASS_NAME)
        } catch (e: Throwable) {
            return listOf("載入 $CLASS_NAME 失敗：${describe(e)}")
        }
        lines += "類別：${cls.name}，父類別：${cls.superclass?.name}"
        lines += "控制物件：${if (manager != null) "已取得" else "沒有"}，編號核對：${if (slotsTrusted) "通過" else "沒通過"}"
        lines += "使用的指令方法：${commandMethod?.let { signature(it) } ?: "找不到"}"
        lines += "— 方法表（編號是推算的）—"
        virtualMethods(cls).forEachIndexed { index, m -> lines += "  @${index + OBJECT_METHODS} ${signature(m)}" }
        lines += "— 其他方法 —"
        for (m in cls.declaredMethods.filter { !isVirtual(it) }.sortedBy { it.name }) {
            lines += "  ${Modifier.toString(m.modifiers)} ${signature(m)}"
        }
        lines += "— 欄位 —"
        for (f in cls.declaredFields.sortedBy { it.name }) {
            val value = if (Modifier.isStatic(f.modifiers) && Modifier.isFinal(f.modifiers)) {
                try {
                    f.isAccessible = true
                    " = ${f.get(null)}"
                } catch (e: Throwable) {
                    ""
                }
            } else {
                ""
            }
            lines += "  ${Modifier.toString(f.modifiers)} ${f.type.simpleName} ${f.name}$value"
        }
        return lines
    }

    private fun slot(number: Int): Method? = slots?.getOrNull(number - OBJECT_METHODS)

    /** 照 Dalvik 的規則排出方法表：類別自己新增的虛擬方法，依名稱、再依簽章排序。 */
    private fun virtualMethods(cls: Class<*>): List<Method> =
        cls.declaredMethods
            .filter { isVirtual(it) }
            // 覆寫 Object 的方法沿用原本的編號，不佔新位置
            .filterNot { it.name in OBJECT_METHOD_NAMES && it.parameterTypes.size <= 1 }
            .sortedWith(compareBy<Method> { it.name }.thenBy { signature(it) })
            .onEach { it.isAccessible = true }

    private fun isVirtual(m: Method): Boolean =
        !Modifier.isStatic(m.modifiers) && !Modifier.isPrivate(m.modifiers)

    private fun isCommandLike(m: Method): Boolean =
        m.parameterTypes.size == 1 && m.parameterTypes[0] in NUMBER_TYPES

    private fun isNoArg(m: Method?): Boolean = m != null && m.parameterTypes.isEmpty()

    private fun isGetter(m: Method?): Boolean = isNoArg(m) && m!!.returnType == Int::class.javaPrimitiveType

    /** 編號對不上時的退路：找名字像「送指令」、只收一個數字的方法。 */
    private fun guessCommandMethod(table: List<Method>): Method? {
        val words = listOf("cmd", "command", "passthrough", "ctrl", "control", "key")
        return table.filter { isCommandLike(it) }
            .maxByOrNull { m -> words.count { m.name.contains(it, ignoreCase = true) } }
            ?.takeIf { m -> words.any { m.name.contains(it, ignoreCase = true) } }
    }

    private fun boxed(value: Int, type: Class<*>): Any = when (type) {
        Byte::class.javaPrimitiveType -> value.toByte()
        Short::class.javaPrimitiveType -> value.toShort()
        Long::class.javaPrimitiveType -> value.toLong()
        else -> value
    }

    private fun signature(m: Method): String =
        "${m.returnType.simpleName} ${m.name}(${m.parameterTypes.joinToString(", ") { it.simpleName }})"

    private fun describe(e: Throwable): String {
        val cause = (e as? InvocationTargetException)?.targetException ?: e
        return "${cause.javaClass.simpleName}: ${cause.message}"
    }

    private val NUMBER_TYPES = setOf<Class<*>?>(
        Int::class.javaPrimitiveType,
        Byte::class.javaPrimitiveType,
        Short::class.javaPrimitiveType,
    )
}
