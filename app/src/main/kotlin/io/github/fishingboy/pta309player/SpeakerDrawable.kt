package io.github.fishingboy.pta309player

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * 音量數字前面的小圖示：喇叭加上零到兩道聲波，聲波的數量表示音量的大小。
 * 喇叭本體和音量觸控區的虛影是同一組座標，兩個圖示看起來才是同一套。
 * 用 Canvas 畫是因為 API 17 沒有向量圖，顏色也要能跟著數字換。
 */
class SpeakerDrawable(height: Int) : Drawable() {

    private val heightPx = height
    private val widthPx = Math.round(height * WIDTH / HEIGHT)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val cone = Path()
    private val arc = RectF()

    var color: Int
        get() = fill.color
        set(value) {
            if (fill.color != value) {
                fill.color = value
                stroke.color = value
                invalidateSelf()
            }
        }

    /** 要畫幾道聲波，0 到 2。不管幾道，圖示佔的寬度都不變，數字才不會跟著移動。 */
    var waves = WAVES.size
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    override fun getIntrinsicWidth() = widthPx

    override fun getIntrinsicHeight() = heightPx

    /**
     * 直接用像素座標畫，不縮放畫布：舊版硬體加速會先把 Path 以原始大小畫成貼圖再放大，
     * 以 1 為單位的圖形放大後會糊掉或整個不見。
     */
    override fun draw(canvas: Canvas) {
        val bounds = bounds
        val scale = bounds.height() / HEIGHT
        // 圖示座標的原點在喇叭的垂直中線上，左緣是 x = -0.5
        val originX = bounds.left + 0.5f * scale
        val originY = bounds.exactCenterY()
        fun x(value: Float) = originX + value * scale
        fun y(value: Float) = originY + value * scale

        canvas.drawRect(x(-0.5f), y(-0.15f), x(-0.3f), y(0.15f), fill)
        cone.reset()
        cone.moveTo(x(-0.3f), y(-0.15f))
        cone.lineTo(x(-0.05f), y(-0.4f))
        cone.lineTo(x(-0.05f), y(0.4f))
        cone.lineTo(x(-0.3f), y(0.15f))
        cone.close()
        canvas.drawPath(cone, fill)

        stroke.strokeWidth = WAVE_WIDTH * scale
        for (i in 0 until waves.coerceIn(0, WAVES.size)) {
            val (radius, halfAngle) = WAVES[i]
            // 圓心在喇叭口後面一點的圓弧，開口朝右，上下各張開 halfAngle 度
            arc.set(x(WAVE_CENTER_X - radius), y(-radius), x(WAVE_CENTER_X + radius), y(radius))
            canvas.drawArc(arc, -halfAngle, halfAngle * 2, false, stroke)
        }
    }

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
        stroke.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
        stroke.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        // 圖示佔的範圍：x 從 -0.5 到 0.45，y 從 -0.4 到 0.4
        const val WIDTH = 0.95f
        const val HEIGHT = 0.8f
        const val WAVE_CENTER_X = -0.07f
        const val WAVE_WIDTH = 0.09f

        /** 兩道聲波各自的半徑與張開的角度，由內到外。 */
        val WAVES = arrayOf(0.22f to 47f, 0.42f to 50f)
    }
}
