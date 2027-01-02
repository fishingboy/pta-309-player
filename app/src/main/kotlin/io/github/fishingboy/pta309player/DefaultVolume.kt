package io.github.fishingboy.pta309player

import android.content.Context

/**
 * 預設音量：切回這個 app 時，媒體音量如果比設定的值大，就降回來。
 * 只往下調，不會把音量調大。沒設定過時功能是關閉的。
 */
object DefaultVolume {

    /**
     * 回傳該把音量降到多少；不需要更動時回傳 null。
     * [level] 是儲存的預設音量，[current] 與 [max] 是目前的媒體音量與上限。
     */
    fun target(enabled: Boolean, level: Int, current: Int, max: Int): Int? {
        if (!enabled || level < 0) return null
        // 儲存的值可能來自音量上限不同的環境，先夾到目前的範圍內
        val limit = level.coerceIn(0, max)
        return if (current > limit) limit else null
    }

    /**
     * 音量圖示要畫幾道聲波：靜音 0 道，不超過預設音量 1 道，超過預設音量 2 道。
     * 預設音量沒開或沒設定過時沒有基準可以比，只要有聲音就是 2 道。
     */
    fun waves(enabled: Boolean, level: Int, current: Int, max: Int): Int = when {
        current <= 0 -> 0
        !enabled || level < 0 -> 2
        current <= level.coerceIn(0, max) -> 1
        else -> 2
    }

    class Settings(context: Context) {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val enabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, false)

        /** 從未設定過時是 [UNSET]。 */
        val level: Int get() = prefs.getInt(KEY_LEVEL, UNSET)

        /** 手機換播放來源時也套用。只在 [enabled] 時有作用。 */
        val onSourceSwitch: Boolean get() = prefs.getBoolean(KEY_ON_SOURCE_SWITCH, true)

        fun save(enabled: Boolean, level: Int, onSourceSwitch: Boolean) {
            prefs.edit()
                .putBoolean(KEY_ENABLED, enabled)
                .putInt(KEY_LEVEL, level)
                .putBoolean(KEY_ON_SOURCE_SWITCH, onSourceSwitch)
                .apply()
        }
    }

    const val UNSET = -1
    private const val PREFS_NAME = "default_volume"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LEVEL = "level"
    private const val KEY_ON_SOURCE_SWITCH = "on_source_switch"
}
