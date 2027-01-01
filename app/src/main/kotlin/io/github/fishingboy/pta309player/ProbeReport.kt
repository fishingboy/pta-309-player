package io.github.fishingboy.pta309player

import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 探測報告：車機的音訊與藍牙狀態、哪些程式會收媒體按鍵、各程式對外的介面，
 * 加上操作與廣播的紀錄。完整版存成檔案帶回電腦看，畫面上只顯示摘要。
 */
object ProbeReport {

    private const val FOLDER = "pta309-probe"
    private const val MAX_APK_BYTES = 25L * 1024 * 1024
    private const val MAX_EXPORT_BYTES = 80L * 1024 * 1024
    private val FRAMEWORK = File("/system/framework")
    private val FRAMEWORK_KEYWORDS = listOf("bluetooth", "autochips", "atc", "asuka", "avrcp", "bt")

    private val scanStarted = AtomicBoolean(false)

    /** 各程式 manifest 的分析結果，還沒分析完是 null。 */
    @Volatile
    var packages: List<PackageReport>? = null
        private set

    /** 在背景分析所有程式的 manifest，只會跑一次。 */
    fun startPackageScan(context: Context) {
        if (!scanStarted.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        Thread { scanPackages(appContext) }.start()
    }

    /** 同步分析，給已經在背景執行緒的呼叫端用。 */
    @Synchronized
    fun scanPackages(context: Context): List<PackageReport> {
        packages?.let { return it }
        scanStarted.set(true)
        val result = try {
            ManifestScanner.scan(context)
        } catch (e: RuntimeException) {
            ProbeLog.add("分析程式清單失敗：${e.javaClass.simpleName}: ${e.message}")
            emptyList()
        }
        packages = result

        // 車機廠商的程式之間常用自訂廣播傳曲目資訊（例如藍牙程式通知桌面的小工具），
        // 把 manifest 裡看起來相關的 action 都聽起來，播放時就能看到內容
        val actions = result
            .flatMap { it.components.orEmpty() }
            .flatMap { it.actions }
            .filter { ManifestScanner.isRelated(it) }
            .toSet()
        ProbeLog.listenTo(context, actions)
        ProbeLog.add("已分析 ${result.size} 個程式，追加監聽 ${actions.size} 種廣播")
        return result
    }

    /** 給畫面看的摘要。[saved] 是存檔的結果。 */
    fun summary(context: Context, saved: List<String>): String {
        val out = StringBuilder()
        section(out, "報告存檔", saved)
        section(out, "裝置", deviceLines(context))
        section(out, "音訊狀態", audioLines(context))
        section(out, "藍牙", bluetoothLines())
        section(out, "會收媒體按鍵的程式", mediaButtonReceiverLines(context))
        section(
            out,
            "可能相關的程式",
            packages.orEmpty().filter { it.isRelated }.map { "${it.packageName}　${it.label}" },
        )
        section(out, "最近的紀錄（完整內容在檔案裡）", ProbeLog.snapshot().takeLast(40))
        return out.toString()
    }

    /** 存成檔案的完整報告。 */
    fun full(context: Context): String {
        val all = packages.orEmpty()
        val out = StringBuilder()
        section(out, "裝置", deviceLines(context))
        section(out, "音訊狀態", audioLines(context))
        section(out, "藍牙", bluetoothLines())
        section(out, "會收媒體按鍵的程式", mediaButtonReceiverLines(context))
        section(out, "原廠藍牙控制類別", VendorAvrcp.reportLines())
        section(out, "操作與廣播紀錄", ProbeLog.snapshot())
        section(out, "系統函式庫", frameworkLines())
        section(out, "執行中的服務", runningServiceLines(context))
        section(out, "相關程式的元件與 intent filter", componentLines(all))
        section(
            out,
            "所有程式",
            all.map { p ->
                val kind = if (p.isSystem) "系統" else "使用者"
                "${p.packageName} | ${p.label} | $kind | ${p.versionName} | ${p.sourceDir}" +
                    (p.error?.let { " | manifest 解析失敗：$it" } ?: "")
            },
        )
        return out.toString()
    }

    /** 把報告和藍牙相關程式的 APK 存到每個可寫入的儲存空間，回傳每個位置的結果。 */
    fun save(context: Context, report: String): List<String> {
        val exports = exportCandidates(context)
        val results = ArrayList<String>()
        for (root in Storage.roots()) {
            val folder = File(root, FOLDER)
            try {
                if (!folder.isDirectory && !folder.mkdirs()) throw IOException("無法建立資料夾")
                File(folder, "report.txt").writeText(report, Charsets.UTF_8)
                val copied = copyApks(exports, File(folder, "apk")) +
                    copyApks(frameworkCandidates(), File(folder, "framework"))
                results += "已存到 ${folder.path}（報告，加上 $copied 個程式檔）"
            } catch (e: IOException) {
                results += "無法寫入 ${root.path}：${e.message}"
            } catch (e: SecurityException) {
                results += "無法寫入 ${root.path}：${e.message}"
            }
        }
        if (results.isEmpty()) results += "找不到可用的儲存空間"
        return results
    }

    /** 系統函式庫的清單。原廠的藍牙控制類別就在其中一個檔案裡。 */
    private fun frameworkLines(): List<String> {
        val lines = ArrayList<String>()
        lines += "BOOTCLASSPATH：${System.getenv("BOOTCLASSPATH")}"
        for (file in FRAMEWORK.listFiles().orEmpty().sortedBy { it.name }) {
            lines += "${file.name}　${file.length()} bytes"
        }
        return lines
    }

    /** 名稱看起來跟藍牙或車機廠商有關的系統函式庫，複製出來備查。 */
    private fun frameworkCandidates(): List<File> =
        FRAMEWORK.listFiles().orEmpty()
            .filter { f -> FRAMEWORK_KEYWORDS.any { f.name.contains(it, ignoreCase = true) } }
            .filter { it.isFile && it.canRead() && it.length() <= MAX_APK_BYTES }
            .sortedBy { it.length() }

    /** 要複製出來分析的檔案：藍牙程式，以及會收媒體按鍵的程式。 */
    private fun exportCandidates(context: Context): List<File> {
        val receiverPackages = mediaButtonReceivers(context).map { it.first }.toSet()
        return packages.orEmpty()
            .filter { it.packageName != context.packageName }
            .filter { it.isBluetooth || it.packageName in receiverPackages }
            .flatMap { p ->
                val apk = File(p.sourceDir)
                // 系統程式的程式碼常另外放在同名的 .odex
                listOf(apk, File(apk.path.removeSuffix(".apk") + ".odex"))
            }
            .filter { it.isFile && it.canRead() && it.length() <= MAX_APK_BYTES }
    }

    private fun copyApks(files: List<File>, folder: File): Int {
        if (files.isEmpty()) return 0
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("無法建立 ${folder.name} 資料夾")
        var total = 0L
        var count = 0
        for (file in files) {
            if (total + file.length() > MAX_EXPORT_BYTES) break
            FileInputStream(file).use { input ->
                FileOutputStream(File(folder, file.name)).use { output -> input.copyTo(output) }
            }
            total += file.length()
            count++
        }
        return count
    }

    private fun section(out: StringBuilder, title: String, lines: List<String>) {
        out.append("== ").append(title).append(" ==\n")
        if (lines.isEmpty()) out.append("（沒有）\n")
        for (line in lines) out.append(line).append('\n')
        out.append('\n')
    }

    private fun deviceLines(context: Context): List<String> {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        return listOf(
            "探測版：${BuildConfig.VERSION_NAME}",
            "Android：${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）",
            "裝置：${Build.MANUFACTURER} ${Build.MODEL}",
            "硬體：${Build.HARDWARE}，主機板 ${Build.BOARD}",
            "系統版本：${Build.DISPLAY}",
            "螢幕：${metrics.widthPixels}×${metrics.heightPixels}，密度 ${metrics.density}（${metrics.densityDpi} dpi）",
        )
    }

    fun audioLines(context: Context): List<String> {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streams = (0..9).mapNotNull { stream ->
            try {
                "$stream=${audio.getStreamVolume(stream)}/${audio.getStreamMaxVolume(stream)}"
            } catch (e: RuntimeException) {
                null
            }
        }
        @Suppress("DEPRECATION")
        return listOf(
            "音樂音量：${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}",
            // 藍牙播放中如果這裡是 false，表示聲音沒有經過 Android
            "Android 是否有音樂在播放（isMusicActive）：${audio.isMusicActive}",
            "isBluetoothA2dpOn：${audio.isBluetoothA2dpOn}，isBluetoothScoOn：${audio.isBluetoothScoOn}",
            "音訊模式：${audio.mode}，鈴聲模式：${audio.ringerMode}",
            "各音訊串流的音量：${streams.joinToString(" ")}",
        )
    }

    private fun bluetoothLines(): List<String> {
        val adapter = try {
            @Suppress("DEPRECATION")
            BluetoothAdapter.getDefaultAdapter()
        } catch (e: RuntimeException) {
            return listOf("取得藍牙介面失敗：${e.javaClass.simpleName}: ${e.message}")
        }
            ?: return listOf("Android 沒有藍牙介面（getDefaultAdapter 回傳 null），車機的藍牙可能不走 Android 的標準架構")

        val lines = ArrayList<String>()
        try {
            lines += "已開啟：${adapter.isEnabled}，狀態代碼：${adapter.state}"
            // 不記錄藍牙位址，只記裝置名稱與類別
            val bonded = adapter.bondedDevices.orEmpty()
            lines += "已配對裝置 ${bonded.size} 個：" +
                bonded.joinToString("、") { "${it.name}（類別 ${it.bluetoothClass?.majorDeviceClass}）" }
            // 1 是耳機、2 是 A2DP；後面的編號在新版 Android 才有定義（11 是 A2DP 接收端、12 是 AVRCP 控制端）
            val states = (1..12).map { profile ->
                try {
                    "$profile=${adapter.getProfileConnectionState(profile)}"
                } catch (e: RuntimeException) {
                    "$profile=錯誤"
                }
            }
            lines += "各 profile 的連線狀態（2 表示已連線）：${states.joinToString(" ")}"
        } catch (e: RuntimeException) {
            lines += "讀取藍牙狀態失敗：${e.javaClass.simpleName}: ${e.message}"
        }
        return lines
    }

    /** 回傳（套件名稱, 類別名稱, 優先度）。 */
    private fun mediaButtonReceivers(context: Context): List<Triple<String, String, Int>> =
        try {
            context.packageManager
                .queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON), 0)
                .mapNotNull { info ->
                    info.activityInfo?.let { Triple(it.packageName, it.name, info.priority) }
                }
        } catch (e: RuntimeException) {
            emptyList()
        }

    private fun mediaButtonReceiverLines(context: Context): List<String> =
        mediaButtonReceivers(context).map { (pkg, cls, priority) -> "$pkg / $cls（優先度 $priority）" }

    private fun runningServiceLines(context: Context): List<String> =
        try {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
                .getRunningServices(300)
                .map { s ->
                    "${s.service.flattenToShortString()} [${s.process}]" + if (s.foreground) " 前景" else ""
                }
                .sorted()
        } catch (e: RuntimeException) {
            listOf("讀取失敗：${e.javaClass.simpleName}: ${e.message}")
        }

    /** 相關程式列出全部有 intent filter 的元件；其他程式只列 action 看起來相關的元件。 */
    private fun componentLines(all: List<PackageReport>): List<String> {
        val lines = ArrayList<String>()
        for (p in all) {
            val components = p.components.orEmpty().filter { c ->
                if (p.isRelated) c.actions.isNotEmpty() || c.type == "service" || c.type == "provider"
                else c.actions.any { ManifestScanner.isRelated(it) }
            }
            if (components.isEmpty()) continue
            lines += "▶ ${p.packageName}（${p.label}）"
            for (c in components) {
                val flags = listOfNotNull(
                    c.exported?.let { "exported=$it" },
                    c.permission?.let { "permission=$it" },
                ).joinToString(" ")
                lines += "  ${c.type} ${c.name} $flags".trimEnd()
                for (action in c.actions) lines += "      $action"
            }
        }
        return lines
    }
}
