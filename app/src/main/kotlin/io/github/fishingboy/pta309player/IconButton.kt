package io.github.fishingboy.pta309player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * 特大按鈕。圖示用 Canvas 直接畫：API 17 沒有向量圖，
 * 系統字型也沒有上一首、下一首這類符號。
 */
class IconButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    enum class Icon { PREVIOUS, NEXT, PLAY, PAUSE, VOLUME_DOWN, VOLUME_UP }

    var icon: Icon = Icon.PLAY
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private var label: String? = null
    private var repeatOnHold = false

    private val density = resources.displayMetrics.density
    private val normalColor = resources.getColor(R.color.button_normal)
    private val pressedColor = resources.getColor(R.color.button_pressed)

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = resources.getColor(R.color.text_primary)
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = resources.getColor(R.color.text_secondary)
        textAlign = Paint.Align.CENTER
        textSize = 20 * resources.displayMetrics.scaledDensity
    }
    private val bounds = RectF()
    private val path = Path()

    private val repeater = object : Runnable {
        override fun run() {
            if (isPressed) {
                performClick()
                postDelayed(this, REPEAT_INTERVAL_MS)
            }
        }
    }

    init {
        isClickable = true
        isFocusable = true
        // 舊版硬體加速會先把 Path 以原始大小（這裡只有 1px）畫成貼圖再放大，
        // 結果三角形整個不見，所以改用軟體繪圖。
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        if (attrs != null) {
            val a = context.obtainStyledAttributes(attrs, R.styleable.IconButton)
            icon = Icon.values()[a.getInt(R.styleable.IconButton_icon, Icon.PLAY.ordinal)]
            label = a.getString(R.styleable.IconButton_label)
            repeatOnHold = a.getBoolean(R.styleable.IconButton_repeatOnHold, false)
            a.recycle()
        }
        contentDescription = label
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!repeatOnHold) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                performClick()
                postDelayed(repeater, REPEAT_DELAY_MS)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                removeCallbacks(repeater)
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(repeater)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        backgroundPaint.color = if (isPressed) pressedColor else normalColor
        val radius = 12 * density
        canvas.drawRoundRect(bounds, radius, radius, backgroundPaint)

        val text = label
        val labelHeight = if (text != null) labelPaint.textSize * 1.8f else 0f
        val iconSize = minOf(width.toFloat(), height - labelHeight) * 0.5f

        // 圖示以 (0,0) 為中心、邊長 1 的座標來畫，再整體放大
        canvas.save()
        canvas.translate(width / 2f, (height - labelHeight) / 2f)
        canvas.scale(iconSize, iconSize)
        drawIcon(canvas)
        canvas.restore()

        if (text != null) {
            canvas.drawText(text, width / 2f, height - labelPaint.textSize * 0.8f, labelPaint)
        }
    }

    private fun drawIcon(canvas: Canvas) {
        when (icon) {
            Icon.PLAY -> triangle(canvas, -0.35f, 0.45f, 0.45f)
            Icon.PAUSE -> {
                canvas.drawRect(-0.38f, -0.45f, -0.10f, 0.45f, iconPaint)
                canvas.drawRect(0.10f, -0.45f, 0.38f, 0.45f, iconPaint)
            }
            Icon.NEXT -> drawSkip(canvas)
            Icon.PREVIOUS -> {
                canvas.scale(-1f, 1f)
                drawSkip(canvas)
            }
            Icon.VOLUME_DOWN -> drawVolume(canvas, plus = false)
            Icon.VOLUME_UP -> drawVolume(canvas, plus = true)
        }
    }

    /** 尖端朝右的三角形：左邊在 [left]，尖端在 [tip]，高度的一半是 [halfHeight]。 */
    private fun triangle(canvas: Canvas, left: Float, tip: Float, halfHeight: Float) {
        path.reset()
        path.moveTo(left, -halfHeight)
        path.lineTo(left, halfHeight)
        path.lineTo(tip, 0f)
        path.close()
        canvas.drawPath(path, iconPaint)
    }

    /** 下一首：兩個三角形加一條直線。上一首是它的左右鏡像。 */
    private fun drawSkip(canvas: Canvas) {
        triangle(canvas, -0.5f, -0.05f, 0.4f)
        triangle(canvas, -0.05f, 0.4f, 0.4f)
        canvas.drawRect(0.4f, -0.4f, 0.5f, 0.4f, iconPaint)
    }

    /** 喇叭加上減號或加號。 */
    private fun drawVolume(canvas: Canvas, plus: Boolean) {
        canvas.drawRect(-0.5f, -0.15f, -0.3f, 0.15f, iconPaint)
        path.reset()
        path.moveTo(-0.3f, -0.15f)
        path.lineTo(-0.05f, -0.4f)
        path.lineTo(-0.05f, 0.4f)
        path.lineTo(-0.3f, 0.15f)
        path.close()
        canvas.drawPath(path, iconPaint)

        canvas.drawRect(0.12f, -0.05f, 0.5f, 0.05f, iconPaint)
        if (plus) canvas.drawRect(0.26f, -0.19f, 0.36f, 0.19f, iconPaint)
    }

    private companion object {
        const val REPEAT_DELAY_MS = 450L
        const val REPEAT_INTERVAL_MS = 150L
    }
}
