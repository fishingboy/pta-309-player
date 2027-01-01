package io.github.fishingboy.pta309player

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView

/** 主畫面：五顆大按鈕加中間的曲目資訊。目前顯示的是假資料。 */
class MainActivity : Activity() {

    private lateinit var playPauseButton: IconButton
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var albumView: TextView
    private lateinit var coverView: ImageView
    private lateinit var progressBar: ProgressBar
    private lateinit var timeView: TextView
    private lateinit var statusView: TextView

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

        playPauseButton.setOnClickListener {
            playPauseButton.icon =
                if (playPauseButton.icon == IconButton.Icon.PLAY) IconButton.Icon.PAUSE else IconButton.Icon.PLAY
        }

        findViewById<View>(R.id.info_panel).setOnLongClickListener {
            startActivity(Intent(this, DeviceInfoActivity::class.java))
            true
        }

        showPlaceholderTrack()
    }

    private fun showPlaceholderTrack() {
        titleView.text = "這是一首歌名很長、用來確認跑馬燈會不會動的範例歌曲"
        artistView.text = "範例演出者"
        albumView.text = "範例專輯"
        progressBar.progress = 340
        timeView.text = "1:23 / 4:05"
        statusView.text = "3 / 120"
    }
}
