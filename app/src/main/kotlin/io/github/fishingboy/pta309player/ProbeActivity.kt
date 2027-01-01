package io.github.fishingboy.pta309player

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView

/**
 * 產生探測報告、存到隨身碟，並在畫面上顯示摘要。
 * 在主畫面長按中間的資訊區開啟，按返回鍵離開。
 */
class ProbeActivity : Activity() {

    private var destroyed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_probe)
        val textView = findViewById<TextView>(R.id.probe_text)
        textView.setText(R.string.probe_generating)

        val appContext = applicationContext
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            val text = try {
                ProbeReport.scanPackages(appContext)
                val saved = ProbeReport.save(appContext, ProbeReport.full(appContext))
                ProbeReport.summary(appContext, saved)
            } catch (e: RuntimeException) {
                "產生報告失敗：${e.javaClass.simpleName}: ${e.message}"
            }
            mainHandler.post { if (!destroyed) textView.text = text }
        }.start()
    }

    override fun onDestroy() {
        destroyed = true
        super.onDestroy()
    }
}
