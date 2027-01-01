package io.github.fishingboy.pta309player

/**
 * 猜手機是不是換了播放來源（換了一個 app 在播）。
 *
 * 車機看不到手機上是哪個 app，只看得到播放狀態與曲目。換 app 時原本的 app 會先被暫停，
 * 新的 app 再開始播放，所以用「播放中斷後恢復，而且曲目不一樣了」當訊號。
 * 同一個 app 換下一首通常一直是播放中，不會被算進來。
 */
class SourceSwitchDetector(private val graceMs: Long = 4000L) {

    private var wasPlaying: Boolean? = null

    /** 播放中斷當下的曲目；不在「中斷過、還沒確定有沒有換來源」的期間是 null。 */
    private var trackAtPause: String? = null

    /** 恢復播放的時間；還沒恢復是負數。曲目資訊可能比播放狀態晚到，恢復後再觀察一小段。 */
    private var resumedAt = -1L

    fun reset() {
        wasPlaying = null
        trackAtPause = null
        resumedAt = -1L
    }

    /**
     * 每次播放狀態或曲目有變時呼叫，[now] 是單調遞增的毫秒時間。
     * 回傳這一次是否判定換了播放來源。
     */
    fun update(playing: Boolean?, track: String, now: Long): Boolean {
        if (playing == null) return false
        val before = wasPlaying
        wasPlaying = playing

        if (!playing) {
            // 只在「從播放中變成中斷」的那一刻記下曲目，之後曲目資訊先換掉也不影響
            if (before == true) {
                trackAtPause = track
                resumedAt = -1L
            }
            return false
        }

        val interrupted = trackAtPause ?: return false
        if (before != true) resumedAt = now
        if (resumedAt < 0 || now - resumedAt > graceMs) {
            // 恢復後一直是同一首，之後的換歌就是同一個來源的正常換歌
            trackAtPause = null
            resumedAt = -1L
            return false
        }
        // 曲目是空的表示新來源還沒送出資訊，繼續等
        if (track.isEmpty() || track == interrupted) return false
        trackAtPause = null
        resumedAt = -1L
        return true
    }
}
