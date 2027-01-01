package io.github.fishingboy.pta309player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.TextView

/**
 * 探測版的主畫面。五顆按鈕用目前選的方法送出控制指令，
 * 中間顯示方法、最近的紀錄與音訊狀態，用來找出哪種方法控制得了藍牙播放。
 */
class MainActivity : Activity() {

    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var albumView: TextView
    private lateinit var timeView: TextView

    private lateinit var audio: AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var method = MediaKeys.Method.BROADCAST

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        titleView = findViewById(R.id.title)
        artistView = findViewById(R.id.artist)
        albumView = findViewById(R.id.album)
        timeView = findViewById(R.id.time)
        // 跑馬燈只在 TextView 被選取時才會動
        titleView.isSelected = true
        // 探測版沒有封面與進度，空間留給文字
        findViewById<View>(R.id.cover).visibility = View.GONE
        findViewById<View>(R.id.progress).visibility = View.GONE

        bindMediaKey(R.id.button_previous, R.string.button_previous, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        bindMediaKey(R.id.button_play_pause, R.string.button_play_pause, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        bindMediaKey(R.id.button_next, R.string.button_next, KeyEvent.KEYCODE_MEDIA_NEXT)
        bindVolume(R.id.button_volume_down, R.string.button_volume_down, AudioManager.ADJUST_LOWER)
        bindVolume(R.id.button_volume_up, R.string.button_volume_up, AudioManager.ADJUST_RAISE)

        val infoPanel = findViewById<View>(R.id.info_panel)
        infoPanel.setOnClickListener {
            val methods = MediaKeys.Method.values()
            method = methods[(method.ordinal + 1) % methods.size]
            ProbeLog.add("切換到方法 ${method.ordinal + 1}：${method.label}")
        }
        infoPanel.setOnLongClickListener {
            startActivity(Intent(this, ProbeActivity::class.java))
            true
        }

        ProbeLog.start(this)
        ProbeReport.startPackageScan(this)
    }

    override fun onResume() {
        super.onResume()
        ProbeLog.onChanged = { render() }
        render()
    }

    override fun onPause() {
        ProbeLog.onChanged = null
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun bindMediaKey(buttonId: Int, nameId: Int, keyCode: Int) {
        findViewById<View>(buttonId).setOnClickListener {
            logPress(nameId)
            MediaKeys.sendMediaKey(this, method, keyCode)
            logStateLater()
        }
    }

    private fun bindVolume(buttonId: Int, nameId: Int, direction: Int) {
        findViewById<View>(buttonId).setOnClickListener {
            logPress(nameId)
            MediaKeys.adjustVolume(this, method, direction)
            logStateLater()
        }
    }

    private fun logPress(nameId: Int) {
        ProbeLog.add("按下「${getString(nameId)}」，方法 ${method.ordinal + 1}（${method.label}），之前：${audioState()}")
    }

    /** 指令送出後過一下再記一次狀態，看音量或播放狀態有沒有變。 */
    private fun logStateLater() {
        mainHandler.postDelayed({ ProbeLog.add("　之後：${audioState()}") }, STATE_CHECK_DELAY_MS)
    }

    private fun audioState(): String {
        val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return "音量 $volume/$max，Android 有音樂在播：${if (audio.isMusicActive) "是" else "否"}"
    }

    private fun render() {
        val recent = ProbeLog.snapshot().takeLast(2)
        titleView.text = getString(R.string.probe_method, method.ordinal + 1, method.label)
        artistView.text = recent.lastOrNull() ?: getString(R.string.probe_hint_buttons)
        albumView.text = if (recent.size >= 2) recent[0] else getString(R.string.probe_hint_panel)
        timeView.text = audioState()
    }

    private companion object {
        const val STATE_CHECK_DELAY_MS = 800L
    }
}
