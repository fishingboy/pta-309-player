package io.github.fishingboy.pta309player

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** 沒有專輯封面時顯示的音符圖。 */
class NoteDrawable(private val backgroundColor: Int, noteColor: Int) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = noteColor }

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawColor(backgroundColor)
        val size = minOf(b.width(), b.height()).toFloat()
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()

        // 符頭
        canvas.drawCircle(cx - size * 0.08f, cy + size * 0.18f, size * 0.12f, paint)
        // 符桿
        canvas.drawRect(cx + size * 0.01f, cy - size * 0.28f, cx + size * 0.06f, cy + size * 0.18f, paint)
        // 符尾
        canvas.drawRect(cx + size * 0.01f, cy - size * 0.28f, cx + size * 0.24f, cy - size * 0.18f, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
