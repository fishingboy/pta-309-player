package io.github.fishingboy.pta309player

import android.os.Environment
import java.io.File
import java.io.IOException
import java.util.Locale

object Storage {

    /** 掛載點底下不是使用者資料的目錄。 */
    private val SKIPPED_MOUNTS = setOf("asec", "obb", "secure", "shell", "self")

    /** 系統回報的外部儲存空間，加上 /mnt 與 /storage 底下的掛載點（隨身碟、SD 卡）。 */
    fun roots(): List<File> {
        @Suppress("DEPRECATION")
        val primary = Environment.getExternalStorageDirectory()
        val mounts = listOf("/mnt", "/storage")
            .map(::File)
            .flatMap { it.listFiles()?.toList() ?: emptyList() }
            .filter { it.isDirectory && it.name.lowercase(Locale.ROOT) !in SKIPPED_MOUNTS }
        // 同一個儲存空間常被掛在好幾個路徑上，用實際路徑去重
        return (listOf(primary) + mounts).filter { it.canRead() }.distinctBy { canonical(it) }
    }

    private fun canonical(file: File): String =
        try {
            file.canonicalPath
        } catch (e: IOException) {
            file.path
        }
}
