package io.github.fishingboy.pta309player

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.util.DisplayMetrics
import android.widget.TextView
import java.io.File

/**
 * 專案骨架階段的畫面：顯示車機的裝置資訊與儲存路徑，
 * 用來確認 APK 裝得上車機，並查出音樂檔可能放在哪裡。
 * 之後會換成播放畫面。
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<TextView>(R.id.device_info).text = buildDeviceInfo()
    }

    private fun buildDeviceInfo(): String {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)

        val lines = mutableListOf(
            "版本：${BuildConfig.VERSION_NAME}",
            "Android：${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）",
            "裝置：${Build.MANUFACTURER} ${Build.MODEL}",
            "螢幕：${metrics.widthPixels}×${metrics.heightPixels}，密度 ${metrics.density}（${metrics.densityDpi} dpi）",
            "",
            "儲存路徑：",
        )
        lines += storageCandidates().map { dir ->
            val state = when {
                !dir.exists() -> "不存在"
                !dir.canRead() -> "無法讀取"
                else -> "可讀，${dir.list()?.size ?: 0} 個項目"
            }
            "  ${dir.path}　$state"
        }
        return lines.joinToString("\n")
    }

    /** 系統回報的外部儲存空間，加上車機常見的 USB 與 SD 卡掛載點。 */
    private fun storageCandidates(): List<File> {
        @Suppress("DEPRECATION")
        val primary = Environment.getExternalStorageDirectory()
        val mountRoots = listOf("/mnt", "/storage")
            .map(::File)
            .flatMap { it.listFiles()?.filter(File::isDirectory) ?: emptyList() }
        return (listOf(primary) + mountRoots).distinctBy { it.path }.sortedBy { it.path }
    }
}
