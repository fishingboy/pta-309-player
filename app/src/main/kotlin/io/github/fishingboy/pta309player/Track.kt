package io.github.fishingboy.pta309player

import java.io.File

/** 一首曲目。標籤資訊可能是空的，顯示時用 [displayTitle]。 */
data class Track(
    val path: String,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Int = 0,
) {
    /** 沒有標題標籤時用去掉副檔名的檔名。 */
    val displayTitle: String
        get() = if (title.isNotEmpty()) title else File(path).nameWithoutExtension
}
