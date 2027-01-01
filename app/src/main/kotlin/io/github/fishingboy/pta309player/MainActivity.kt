package io.github.fishingboy.pta309player

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView

/** 主畫面：五顆大按鈕加中間的曲目資訊。目前只掃描曲目，還不能播放。 */
class MainActivity : Activity() {

    private lateinit var playPauseButton: IconButton
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var albumView: TextView
    private lateinit var coverView: ImageView
    private lateinit var progressBar: ProgressBar
    private lateinit var timeView: TextView
    private lateinit var statusView: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tracks: List<Track> = emptyList()
    private var scanning = false
    private var rescanRequested = false
    private var destroyed = false

    private val rescan = Runnable { startScan() }

    /** 插拔 USB 隨身碟或 SD 卡時重新掃描。 */
    private val mountReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // 掛載完成到檔案讀得到之間有時間差，而且一次插拔會連發好幾個廣播
            mainHandler.removeCallbacks(rescan)
            mainHandler.postDelayed(rescan, RESCAN_DELAY_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        playPauseButton = findViewById(R.id.button_play_pause)
        titleView = findViewById(R.id.title)
        artistView = findViewById(R.id.artist)
        albumView = findViewById(R.id.album)
        coverView = findViewById(R.id.cover)
        progressBar = findViewById(R.id.progress)
        timeView = findViewById(R.id.time)
        statusView = findViewById(R.id.status)

        // 跑馬燈只在 TextView 被選取時才會動
        titleView.isSelected = true
        coverView.setImageDrawable(
            NoteDrawable(
                resources.getColor(R.color.cover_placeholder),
                resources.getColor(R.color.text_secondary),
            ),
        )

        val infoPanel = findViewById<View>(R.id.info_panel)
        infoPanel.setOnClickListener { if (tracks.isEmpty()) startScan() }
        infoPanel.setOnLongClickListener {
            startActivity(Intent(this, DeviceInfoActivity::class.java))
            true
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addAction(Intent.ACTION_MEDIA_SCANNER_FINISHED)
            // 這幾個廣播的 data 是掛載點的 file:// 網址，不指定 scheme 會收不到
            addDataScheme("file")
        }
        registerReceiver(mountReceiver, filter)

        startScan()
    }

    override fun onDestroy() {
        destroyed = true
        unregisterReceiver(mountReceiver)
        mainHandler.removeCallbacks(rescan)
        super.onDestroy()
    }

    private fun startScan() {
        if (scanning) {
            rescanRequested = true
            return
        }
        scanning = true
        if (tracks.isEmpty()) showMessage(getString(R.string.scanning), "")

        val appContext = applicationContext
        Thread {
            val result = TrackScanner.scan(appContext)
            mainHandler.post {
                scanning = false
                if (destroyed) return@post
                onScanFinished(result)
                if (rescanRequested) {
                    rescanRequested = false
                    startScan()
                }
            }
        }.start()
    }

    private fun onScanFinished(result: List<Track>) {
        tracks = result
        val first = result.firstOrNull()
        if (first == null) {
            showMessage(getString(R.string.no_tracks), getString(R.string.no_tracks_hint))
            return
        }
        titleView.text = first.displayTitle
        artistView.text = first.artist
        albumView.text = first.album
        statusView.text = getString(R.string.track_count, result.size)
    }

    /** 沒有曲目可顯示時，用曲目資訊區顯示訊息。 */
    private fun showMessage(message: String, hint: String) {
        titleView.text = message
        artistView.text = hint
        albumView.text = ""
        timeView.text = ""
        statusView.text = ""
        progressBar.progress = 0
    }

    private companion object {
        const val RESCAN_DELAY_MS = 1500L
    }
}
