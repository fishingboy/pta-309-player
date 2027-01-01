package io.github.fishingboy.pta309player

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PorterDuff
import android.graphics.drawable.LayerDrawable
import android.media.AudioManager
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 手機用藍牙連車機播放時的控制畫面：五顆大按鈕，中間顯示時鐘、目前的曲目與進度。
 */
class MainActivity : Activity() {

    private lateinit var clockView: TextView
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var albumView: TextView
    private lateinit var progressView: ProgressBar
    private lateinit var timeView: TextView
    private lateinit var volumeView: TextView
    private lateinit var volumeBigView: TextView
    private lateinit var playPauseButton: IconButton
    private lateinit var infoText: View
    private val zoneHighlight = FloatArray(2)

    private lateinit var audio: AudioManager

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = renderVolume()
    }

    /** 系統每分鐘整點送一次 TIME_TICK；調時間或換時區也要跟著更新。 */
    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = renderClock()
    }

    private val clockFormat = SimpleDateFormat("HH:mm", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        volumeControlStream = AudioManager.STREAM_MUSIC

        clockView = findViewById(R.id.clock)
        titleView = findViewById(R.id.title)
        artistView = findViewById(R.id.artist)
        albumView = findViewById(R.id.album)
        progressView = findViewById(R.id.progress)
        timeView = findViewById(R.id.time)
        volumeView = findViewById(R.id.volume)
        volumeBigView = findViewById(R.id.volume_big)
        playPauseButton = findViewById(R.id.button_play_pause)
        infoText = findViewById(R.id.info_text)
        // 跑馬燈只在 TextView 被選取時才會動
        titleView.isSelected = true

        findViewById<View>(R.id.button_previous).setOnClickListener { VendorAvrcp.send(VendorAvrcp.CMD_PREVIOUS) }
        findViewById<View>(R.id.button_next).setOnClickListener { VendorAvrcp.send(VendorAvrcp.CMD_NEXT) }
        playPauseButton.setOnClickListener { VendorAvrcp.togglePlayPause() }
        bindVolumeZone(R.id.button_volume_down, AudioManager.ADJUST_LOWER)
        bindVolumeZone(R.id.button_volume_up, AudioManager.ADJUST_RAISE)

        VendorAvrcp.connect(this)
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(volumeReceiver, IntentFilter(VOLUME_CHANGED_ACTION))
        val clockFilter = IntentFilter(Intent.ACTION_TIME_TICK)
        clockFilter.addAction(Intent.ACTION_TIME_CHANGED)
        clockFilter.addAction(Intent.ACTION_TIMEZONE_CHANGED)
        registerReceiver(clockReceiver, clockFilter)
        VendorAvrcp.onChanged = { renderTrack() }
        VendorAvrcp.resume()
        renderClock()
        renderTrack()
        renderVolume()
    }

    override fun onPause() {
        VendorAvrcp.onChanged = null
        VendorAvrcp.pause()
        unregisterReceiver(clockReceiver)
        unregisterReceiver(volumeReceiver)
        super.onPause()
    }

    /**
     * 音量觸控區按下時，喇叭圖示從虛影變成實體，時鐘與曲目文字則退成虛影，
     * 放開後一起恢復。兩區各自記錄強調程度，取較大的那個，連續換邊按也不會閃。
     */
    private fun bindVolumeZone(id: Int, direction: Int) {
        val zone = findViewById<IconButton>(id)
        val index = if (direction > 0) 1 else 0
        zone.setOnClickListener { adjustVolume(direction) }
        zone.onHighlightChanged = { value ->
            zoneHighlight[index] = value
            val dimmed = resources.getInteger(R.integer.info_dimmed_opacity_percent) / 100f
            val highlight = maxOf(zoneHighlight[0], zoneHighlight[1])
            infoText.alpha = 1f - (1f - dimmed) * highlight
            // 目前音量用大字浮在中間，跟喇叭圖示一起出現、一起淡出
            volumeBigView.alpha = highlight
            // 音量數字會疊在強調色塊上，灰字看不清楚，調音量時改用亮色
            // 進度條已播放的那段和色塊同色，疊在一起會看不見，調音量時改成白色
            val played = (progressView.progressDrawable as? LayerDrawable)
                ?.findDrawableByLayerId(android.R.id.progress)
            if (highlight > 0f) {
                played?.setColorFilter(resources.getColor(R.color.text_primary), PorterDuff.Mode.SRC_IN)
            } else {
                played?.clearColorFilter()
            }
            progressView.invalidate()
            volumeView.setTextColor(
                resources.getColor(if (highlight > 0f) R.color.text_primary else R.color.text_secondary)
            )
        }
    }

    private fun adjustVolume(direction: Int) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        renderVolume()
    }

    private fun renderClock() {
        // 換時區後要用新的時區格式化
        clockFormat.timeZone = TimeZone.getDefault()
        clockView.text = clockFormat.format(Date())
    }

    private fun renderTrack() {
        titleView.setTextIfChanged(VendorAvrcp.title.orEmpty())
        artistView.setTextIfChanged(VendorAvrcp.artist.orEmpty())
        albumView.setTextIfChanged(VendorAvrcp.album.orEmpty())

        val length = VendorAvrcp.lengthMs
        // 換歌的瞬間位置可能還是上一首的，不讓它超過總長度
        val position = VendorAvrcp.positionMs.coerceIn(0, maxOf(length, 0))
        progressView.progress = if (length > 0) (position.toLong() * progressView.max / length).toInt() else 0
        timeView.setTextIfChanged(if (length > 0) "${clock(position)} / ${clock(length)}" else "")

        // 播放中按下去是暫停，所以顯示暫停圖示
        playPauseButton.icon = if (VendorAvrcp.playing == true) IconButton.Icon.PAUSE else IconButton.Icon.PLAY
    }

    private fun renderVolume() {
        val level = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        volumeView.text = getString(
            R.string.volume_level,
            level,
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        )
        volumeBigView.text = level.toString()
    }

    /** 文字沒變就不重設，否則每秒一次的進度更新會讓跑馬燈一直從頭開始。 */
    private fun TextView.setTextIfChanged(value: String) {
        if (text.toString() != value) text = value
    }

    private fun clock(ms: Int): String {
        val seconds = ms / 1000
        val minutes = seconds / 60
        return if (minutes >= 60) {
            "%d:%02d:%02d".format(minutes / 60, minutes % 60, seconds % 60)
        } else {
            "%d:%02d".format(minutes, seconds % 60)
        }
    }

    private companion object {
        /** AudioManager 裡的隱藏常數，音量變動時系統會送這個廣播。 */
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
    }
}
