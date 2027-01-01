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

    class Settings(context: Context) {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val enabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, false)

        /** 從未設定過時是 [UNSET]。 */
        val level: Int get() = prefs.getInt(KEY_LEVEL, UNSET)

        fun save(enabled: Boolean, level: Int) {
            prefs.edit().putBoolean(KEY_ENABLED, enabled).putInt(KEY_LEVEL, level).apply()
        }
    }

    const val UNSET = -1
    private const val PREFS_NAME = "default_volume"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LEVEL = "level"
}
