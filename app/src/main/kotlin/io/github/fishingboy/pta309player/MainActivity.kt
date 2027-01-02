package io.github.fishingboy.pta309player

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PorterDuff
import android.graphics.drawable.LayerDrawable
import android.media.AudioManager
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.ProgressBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 手機用藍牙連車機播放時的控制畫面：五顆大按鈕，中間顯示時鐘、目前的曲目與進度。
 */
class MainActivity : Activity() {

    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var albumView: TextView
    private lateinit var progressView: ProgressBar
    private lateinit var timeView: TextView
    private lateinit var volumeView: TextView
    private lateinit var volumeBigView: TextView
    private lateinit var volumeIcon: SpeakerDrawable
    private lateinit var playPauseButton: IconButton
    private lateinit var infoText: View
    private val zoneHighlight = FloatArray(2)

    /** 預設音量把音量降下來時，大字音量自己顯示一下的程度；和音量觸控區的強調程度取較大值。 */
    private var noticeAlpha = 0f
    private val noticeFade = ValueAnimator.ofFloat(1f, 0f).apply {
        startDelay = NOTICE_HOLD_MS
        duration = NOTICE_FADE_MS
        addUpdateListener {
            noticeAlpha = it.animatedValue as Float
            renderBigVolumeAlpha()
        }
    }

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
        dateView = findViewById(R.id.date)
        titleView = findViewById(R.id.title)
        artistView = findViewById(R.id.artist)
        albumView = findViewById(R.id.album)
        progressView = findViewById(R.id.progress)
        timeView = findViewById(R.id.time)
        volumeView = findViewById(R.id.volume)
        volumeBigView = findViewById(R.id.volume_big)
        // 「音量」兩個字用喇叭圖示代替，大小跟著字級走
        volumeIcon = SpeakerDrawable(Math.round(volumeView.textSize * VOLUME_ICON_HEIGHT_RATIO))
        volumeIcon.color = volumeView.currentTextColor
        volumeIcon.setBounds(0, 0, volumeIcon.intrinsicWidth, volumeIcon.intrinsicHeight)
        volumeView.setCompoundDrawables(volumeIcon, null, null, null)
        volumeView.compoundDrawablePadding = Math.round(volumeView.textSize * VOLUME_ICON_GAP_RATIO)
        playPauseButton = findViewById(R.id.button_play_pause)
        infoText = findViewById(R.id.info_text)
        // 跑馬燈只在 TextView 被選取時才會動
        titleView.isSelected = true

        findViewById<View>(R.id.button_previous).setOnClickListener { VendorAvrcp.send(VendorAvrcp.CMD_PREVIOUS) }
        findViewById<View>(R.id.button_next).setOnClickListener { VendorAvrcp.send(VendorAvrcp.CMD_NEXT) }
        playPauseButton.setOnClickListener { VendorAvrcp.togglePlayPause() }
        bindVolumeZone(R.id.button_volume_down, AudioManager.ADJUST_LOWER)
        bindVolumeZone(R.id.button_volume_up, AudioManager.ADJUST_RAISE)

        findViewById<View>(R.id.volume_settings_target).setOnLongClickListener {
            showDefaultVolumeDialog()
            true
        }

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
        VendorAvrcp.onSourceSwitched = {
            if (DefaultVolume.Settings(this).onSourceSwitch) {
                applyDefaultVolume()
                renderVolume()
            }
        }
        VendorAvrcp.resume()
        applyDefaultVolume()
        renderClock()
        renderTrack()
        renderVolume()
    }

    override fun onPause() {
        noticeFade.cancel()
        noticeAlpha = 0f
        renderBigVolumeAlpha()
        VendorAvrcp.onChanged = null
        VendorAvrcp.onSourceSwitched = null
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
            val highlight = maxOf(zoneHighlight[0], zoneHighlight[1])
            // 目前音量用大字浮在中間，跟喇叭圖示一起出現、一起淡出
            renderBigVolumeAlpha()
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
            val bottomRowColor =
                resources.getColor(if (highlight > 0f) R.color.text_primary else R.color.text_secondary)
            volumeView.setTextColor(bottomRowColor)
            volumeIcon.color = bottomRowColor
            // 日期在正中間，會有一半壓在色塊上
            dateView.setTextColor(bottomRowColor)
        }
    }

    /** 大字音量出現多少，時鐘與曲目文字就退淡多少，兩者疊在一起才讀得出來。 */
    private fun renderBigVolumeAlpha() {
        val shown = maxOf(zoneHighlight[0], zoneHighlight[1], noticeAlpha)
        val dimmed = resources.getInteger(R.integer.info_dimmed_opacity_percent) / 100f
        volumeBigView.alpha = shown
        infoText.alpha = 1f - (1f - dimmed) * shown
    }

    /** 回到前景或手機換了播放來源時，音量比預設音量大就降回來，並用大字顯示一下讓人知道音量被改了。 */
    private fun applyDefaultVolume() {
        val settings = DefaultVolume.Settings(this)
        val target = DefaultVolume.target(
            settings.enabled,
            settings.level,
            audio.getStreamVolume(AudioManager.STREAM_MUSIC),
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        ) ?: return
        // 旗標 0：不叫出系統自己的音量面板
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        noticeFade.cancel()
        noticeAlpha = 1f
        renderBigVolumeAlpha()
        noticeFade.start()
    }

    private fun showDefaultVolumeDialog() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val settings = DefaultVolume.Settings(this)
        // 沒設定過就從目前的音量開始調
        val saved = settings.level
        var level = (if (saved != DefaultVolume.UNSET) saved else audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            .coerceIn(0, max)

        val content = layoutInflater.inflate(R.layout.dialog_default_volume, null)
        val valueView = content.findViewById<TextView>(R.id.default_volume_value)
        val enabledBox = content.findViewById<CheckBox>(R.id.default_volume_enabled)
        enabledBox.isChecked = settings.enabled
        val sourceSwitchBox = content.findViewById<CheckBox>(R.id.default_volume_on_source_switch)
        sourceSwitchBox.isChecked = settings.onSourceSwitch
        valueView.text = level.toString()
        content.findViewById<View>(R.id.default_volume_minus).setOnClickListener {
            level = (level - 1).coerceAtLeast(0)
            valueView.text = level.toString()
        }
        content.findViewById<View>(R.id.default_volume_plus).setOnClickListener {
            level = (level + 1).coerceAtMost(max)
            valueView.text = level.toString()
        }

        // 存檔時不更動目前的音量，下一次回到前景才套用
        AlertDialog.Builder(this)
            .setTitle(R.string.default_volume_title)
            .setView(content)
            .setPositiveButton(R.string.default_volume_save) { _, _ ->
                settings.save(enabledBox.isChecked, level, sourceSwitchBox.isChecked)
                // 音量圖示的聲波數量是和預設音量比出來的，設定改了要重畫
                renderVolume()
            }
            .setNegativeButton(R.string.default_volume_cancel, null)
            .show()
    }

    private fun adjustVolume(direction: Int) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        renderVolume()
    }

    private fun renderClock() {
        // 換時區後要用新的時區格式化
        clockFormat.timeZone = TimeZone.getDefault()
        clockView.text = clockFormat.format(Date())

        // 星期用固定的對照表，車機的系統語言不是中文時也不會變成英文
        val today = Calendar.getInstance()
        val weekday = WEEKDAYS[today.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY]
        dateView.setTextIfChanged(
            "${today.get(Calendar.MONTH) + 1}月${today.get(Calendar.DAY_OF_MONTH)}日 $weekday"
        )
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
        val settings = DefaultVolume.Settings(this)
        volumeIcon.waves = DefaultVolume.waves(
            settings.enabled,
            settings.level,
            level,
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        )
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

        val WEEKDAYS = arrayOf("週日", "週一", "週二", "週三", "週四", "週五", "週六")

        /** 音量圖示的高度與它和數字的間距，都以字級的倍數表示。 */
        const val VOLUME_ICON_HEIGHT_RATIO = 0.9f
        const val VOLUME_ICON_GAP_RATIO = 0.35f

        const val NOTICE_HOLD_MS = 1500L
        const val NOTICE_FADE_MS = 300L
    }
}
