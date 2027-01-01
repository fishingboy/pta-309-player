package io.github.fishingboy.pta309player

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.Locale

/**
 * 找出車機上可播放的音樂檔。
 *
 * MediaStore 和直接掃資料夾兩邊都做再合併：車機的媒體掃描常漏掉 USB 隨身碟，
 * 只靠 MediaStore 會找不到歌；但 MediaStore 有現成的標籤資訊，有的話優先用。
 * 會讀檔案系統，要在背景執行緒呼叫。
 */
object TrackScanner {

    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "ogg", "oga", "wav", "flac")

    /** 掛載點底下不是使用者資料的目錄。 */
    private val SKIPPED_MOUNTS = setOf("asec", "obb", "secure", "shell", "self")

    /** 不往下掃的資料夾：app 私有資料與系統音效。 */
    private val SKIPPED_FOLDERS = setOf(
        "android", "lost.dir", "system volume information",
        "notifications", "ringtones", "alarms",
    )

    private const val MAX_DEPTH = 8

    /** 依路徑排序，同一個資料夾的歌會排在一起。 */
    fun scan(context: Context): List<Track> {
        val byPath = LinkedHashMap<String, Track>()
        for (track in scanFolders()) byPath[canonical(track.path)] = track
        // 後放的會蓋掉先放的，所以 MediaStore 的標籤資訊優先
        for (track in queryMediaStore(context)) byPath[canonical(track.path)] = track
        return byPath.values.sortedBy { it.path.lowercase(Locale.ROOT) }
    }

    /** 可能放音樂的根目錄：系統回報的外部儲存空間，加上 /mnt 與 /storage 底下的掛載點。 */
    fun storageRoots(): List<File> {
        @Suppress("DEPRECATION")
        val primary = Environment.getExternalStorageDirectory()
        val mounts = listOf("/mnt", "/storage")
            .map(::File)
            .flatMap { it.listFiles()?.toList() ?: emptyList() }
            .filter { it.isDirectory && it.name.lowercase(Locale.ROOT) !in SKIPPED_MOUNTS }
        return (listOf(primary) + mounts).filter { it.canRead() }.distinctBy { canonical(it.path) }
    }

    private fun queryMediaStore(context: Context): List<Track> {
        val columns = arrayOf(
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
        )
        val tracks = mutableListOf<Track>()
        try {
            val cursor = context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                columns,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                null,
            ) ?: return tracks
            try {
                while (cursor.moveToNext()) {
                    val path = cursor.getString(0) ?: continue
                    // MediaStore 可能留著已經拔掉的隨身碟上的紀錄
                    if (!File(path).isFile) continue
                    tracks += Track(
                        path = path,
                        title = cursor.getString(1).orEmpty(),
                        artist = cleanTag(cursor.getString(2)),
                        album = cleanTag(cursor.getString(3)),
                        durationMs = cursor.getInt(4),
                    )
                }
            } finally {
                cursor.close()
            }
        } catch (e: RuntimeException) {
            // 有些車機的媒體資料庫壞掉或沒有這個 provider，這時只靠資料夾掃描
        }
        return tracks
    }

    /** MediaStore 對沒有標籤的欄位會填 "<unknown>"。 */
    private fun cleanTag(value: String?): String =
        if (value == null || value == MediaStore.UNKNOWN_STRING) "" else value

    private fun scanFolders(): List<Track> {
        val tracks = mutableListOf<Track>()
        val visited = HashSet<String>()
        for (root in storageRoots()) collect(root, 0, visited, tracks)
        return tracks
    }

    private fun collect(dir: File, depth: Int, visited: MutableSet<String>, out: MutableList<Track>) {
        // 同一個儲存空間常被掛在好幾個路徑上，用實際路徑去重，也避免符號連結繞圈
        if (depth > MAX_DEPTH || !visited.add(canonical(dir.path))) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            val name = child.name
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                if (name.lowercase(Locale.ROOT) !in SKIPPED_FOLDERS) collect(child, depth + 1, visited, out)
            } else if (child.extension.lowercase(Locale.ROOT) in AUDIO_EXTENSIONS) {
                out += Track(path = child.path)
            }
        }
    }

    private fun canonical(path: String): String =
        try {
            File(path).canonicalPath
        } catch (e: java.io.IOException) {
            path
        }
}
