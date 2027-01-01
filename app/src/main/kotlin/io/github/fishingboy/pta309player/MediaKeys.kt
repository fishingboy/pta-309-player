package io.github.fishingboy.pta309player

import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.IBinder
import android.os.SystemClock
import android.view.KeyEvent
import java.lang.reflect.InvocationTargetException

/**
 * 對「目前在播放的東西」送出控制指令。
 *
 * Android 4.2.2 沒有公開的 API 可以控制藍牙來源，所以提供幾種方法逐一試，
 * 看車機的藍牙程式會接哪一種。實測標準的三種都沒用，要靠原廠的方法。每次嘗試的結果都寫進 [ProbeLog]。
 */
object MediaKeys {

    enum class Method(val label: String) {
        /** 用原廠藍牙程式自己的控制物件對手機下指令，見 [VendorAvrcp]。 */
        VENDOR("原廠藍牙指令"),

        /** 送原廠藍牙音樂畫面在聽的廣播，畫面沒開就沒人收，也只認得上下一首。 */
        VENDOR_BROADCAST("原廠藍牙音樂廣播"),

        /** 直接廣播 ACTION_MEDIA_BUTTON，所有宣告要收媒體按鍵的程式都會收到。 */
        BROADCAST("媒體按鍵廣播"),

        /** 對自己的視窗注入按鍵，沒人處理時系統會照實體按鍵的流程派送。 */
        INJECT("系統按鍵注入"),

        /** 用反射呼叫 AudioService 的隱藏方法，交給目前登記的媒體按鍵接收者。 */
        AUDIO_SERVICE("AudioService 派送"),
    }

    fun sendMediaKey(context: Context, method: Method, keyCode: Int) {
        when (method) {
            Method.VENDOR -> when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> VendorAvrcp.send(VendorAvrcp.CMD_PREVIOUS)
                KeyEvent.KEYCODE_MEDIA_NEXT -> VendorAvrcp.send(VendorAvrcp.CMD_NEXT)
                else -> VendorAvrcp.togglePlayPause()
            }
            Method.VENDOR_BROADCAST -> attempt("送出 ${VendorAvrcp.ACTION_BTMUSIC_KEY}") {
                context.sendBroadcast(
                    Intent(VendorAvrcp.ACTION_BTMUSIC_KEY).putExtra(VendorAvrcp.EXTRA_BTMUSIC_KEY_CODE, keyCode),
                )
            }
            Method.BROADCAST -> attempt("送出 ACTION_MEDIA_BUTTON 廣播") {
                for (event in downAndUp(keyCode)) {
                    val intent = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, event)
                    context.sendOrderedBroadcast(intent, null)
                }
            }
            Method.INJECT -> inject(keyCode)
            Method.AUDIO_SERVICE -> attempt("呼叫 IAudioService.dispatchMediaKeyEvent") {
                val service = audioService()
                val dispatch = service.javaClass.getMethod("dispatchMediaKeyEvent", KeyEvent::class.java)
                for (event in downAndUp(keyCode)) dispatch.invoke(service, event)
            }
        }
    }

    /** [direction] 是 [AudioManager.ADJUST_RAISE] 或 [AudioManager.ADJUST_LOWER]。 */
    fun adjustVolume(context: Context, method: Method, direction: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (method) {
            Method.VENDOR, Method.VENDOR_BROADCAST, Method.BROADCAST -> attempt("adjustStreamVolume(STREAM_MUSIC)") {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            }
            Method.INJECT -> inject(
                if (direction > 0) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN,
            )
            Method.AUDIO_SERVICE -> attempt("adjustSuggestedStreamVolume") {
                audio.adjustSuggestedStreamVolume(
                    direction,
                    AudioManager.USE_DEFAULT_STREAM_TYPE,
                    AudioManager.FLAG_SHOW_UI,
                )
            }
        }
    }

    private fun downAndUp(keyCode: Int): List<KeyEvent> {
        val now = SystemClock.uptimeMillis()
        return listOf(
            KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0),
            KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0),
        )
    }

    private fun inject(keyCode: Int) {
        // sendKeyDownUpSync 不能在主執行緒呼叫
        Thread {
            attempt("注入按鍵 ${KeyEvent.keyCodeToString(keyCode)}") {
                Instrumentation().sendKeyDownUpSync(keyCode)
            }
        }.start()
    }

    private fun audioService(): Any {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, Context.AUDIO_SERVICE) as IBinder
        return Class.forName("android.media.IAudioService\$Stub")
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, binder)!!
    }

    private fun attempt(what: String, block: () -> Unit) {
        try {
            block()
            ProbeLog.add("　$what：已執行，沒有錯誤")
        } catch (e: Exception) {
            val cause = (e as? InvocationTargetException)?.targetException ?: e
            ProbeLog.add("　$what：失敗，${cause.javaClass.simpleName}: ${cause.message}")
        }
    }
}
