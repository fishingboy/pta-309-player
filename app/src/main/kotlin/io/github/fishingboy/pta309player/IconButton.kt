package io.github.fishingboy.pta309player

import android.animation.ValueAnimator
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
    private var ghost = false

    private val density = resources.displayMetrics.density
    private val normalColor = resources.getColor(R.color.button_normal)
    private val pressedColor = resources.getColor(R.color.button_pressed)
    private val labelColor = resources.getColor(R.color.text_secondary)
    private val ghostAlpha = 255 * resources.getInteger(R.integer.ghost_opacity_percent) / 100
    private val ghostIconSize = resources.getDimension(R.dimen.ghost_icon_size)
    private val ghostIconMargin = resources.getDimension(R.dimen.ghost_icon_margin)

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
    /**
     * 按下的強調程度，0 是平常、1 是按著。放開後不是立刻歸零而是淡出，
     * 否則輕點一下只亮一瞬間，開車時根本看不到有沒有按到。
     */
    private var highlight = 0f

    /** 虛影樣式的強調程度變動時呼叫，讓畫面把資訊文字跟著淡出、淡入。 */
    var onHighlightChanged: ((Float) -> Unit)? = null

    private val fadeOut = ValueAnimator.ofFloat(1f, 0f).apply {
        addUpdateListener { setHighlight(it.animatedValue as Float) }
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
            ghost = a.getBoolean(R.styleable.IconButton_ghost, false)
            a.recycle()
        }
        contentDescription = label
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        fadeOut.cancel()
        if (isPressed) {
            setHighlight(1f)
        } else if (highlight > 0f) {
            fadeOut.setFloatValues(highlight, 0f)
            fadeOut.startDelay = if (ghost) GHOST_HOLD_MS else BUTTON_HOLD_MS
            fadeOut.duration = FADE_MS
            fadeOut.start()
        }
    }

    private fun setHighlight(value: Float) {
        if (highlight == value) return
        highlight = value
        if (ghost) onHighlightChanged?.invoke(value)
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
        fadeOut.cancel()
        removeCallbacks(repeater)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (ghost) {
            drawGhost(canvas)
            return
        }
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        backgroundPaint.color = blend(normalColor, pressedColor, highlight)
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
            // 底色變成強調色時，灰色的字會看不清楚
            labelPaint.color = blend(labelColor, iconPaint.color, highlight)
            canvas.drawText(text, width / 2f, height - labelPaint.textSize * 0.8f, labelPaint)
        }
    }

    /**
     * 虛影樣式：平常只有一個很淡的圖示，靠在外側；按下時圖示變成實體，
     * 並在圖示後面浮出和下排按鈕一樣的圓角強調色塊，放開後一起淡回虛影。
     * 音量加靠右，其餘靠左。
     */
    private fun drawGhost(canvas: Canvas) {
        val alignRight = icon == Icon.VOLUME_UP
        val centerX = ghostIconMargin + ghostIconSize / 2f
        if (highlight > 0f) {
            // 跟下排的按鈕一樣的圓角色塊，圍住圖示；下緣停在進度條上方
            val inset = GHOST_BUTTON_INSET_DP * density
            val buttonWidth = ghostIconMargin * 2 + ghostIconSize - inset * 2
            val left = if (alignRight) width - inset - buttonWidth else inset
            bounds.set(left, inset, left + buttonWidth, height * GHOST_BUTTON_BOTTOM)
            backgroundPaint.color = pressedColor
            backgroundPaint.alpha = (255 * highlight).toInt()
            val radius = 12 * density
            canvas.drawRoundRect(bounds, radius, radius, backgroundPaint)
            backgroundPaint.alpha = 255
        }
        canvas.save()
        // 略高於正中，讓出下方的進度條
        canvas.translate(if (alignRight) width - centerX else centerX, height * GHOST_ICON_CENTER_Y)
        canvas.scale(ghostIconSize, ghostIconSize)
        iconPaint.alpha = (ghostAlpha + (255 - ghostAlpha) * highlight).toInt()
        drawIcon(canvas)
        iconPaint.alpha = 255
        canvas.restore()
    }

    private fun blend(from: Int, to: Int, ratio: Float): Int {
        fun channel(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            return (a + (b - a) * ratio).toInt() shl shift
        }
        return channel(24) or channel(16) or channel(8) or channel(0)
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

        if (!plus) {
            canvas.drawRect(0.12f, -0.05f, 0.5f, 0.05f, iconPaint)
            return
        }
        // 加號畫成一整個十字形。用兩個矩形疊起來的話，半透明時交叉處顏色會比較深
        path.reset()
        path.moveTo(0.26f, -0.19f)
        path.lineTo(0.36f, -0.19f)
        path.lineTo(0.36f, -0.05f)
        path.lineTo(0.5f, -0.05f)
        path.lineTo(0.5f, 0.05f)
        path.lineTo(0.36f, 0.05f)
        path.lineTo(0.36f, 0.19f)
        path.lineTo(0.26f, 0.19f)
        path.lineTo(0.26f, 0.05f)
        path.lineTo(0.12f, 0.05f)
        path.lineTo(0.12f, -0.05f)
        path.lineTo(0.26f, -0.05f)
        path.close()
        canvas.drawPath(path, iconPaint)
    }

    private companion object {
        const val REPEAT_DELAY_MS = 450L
        const val REPEAT_INTERVAL_MS = 150L
        const val GHOST_ICON_CENTER_Y = 0.42f
        const val GHOST_BUTTON_INSET_DP = 10
        const val GHOST_BUTTON_BOTTOM = 0.74f

        // 放開後先停一下再淡出。音量的圖示停久一點，連點時才不會一直閃
        const val BUTTON_HOLD_MS = 120L
        const val GHOST_HOLD_MS = 450L
        const val FADE_MS = 300L
    }
}
