// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.widget.ImageButton
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings

/** Draw a level fill inside our existing mic icon without changing its touch bounds. */
class VoiceMeterButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = android.R.attr.imageButtonStyle
) : ImageButton(context, attrs, defStyleAttr) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 55f
        strokeCap = Paint.Cap.ROUND
    }
    private val ringBounds = RectF(36f, 36f, 924f, 924f)
    private val cavity = RectF(440f, 160f, 520f, 480f)
    private val head = Path()
    private var recording = false
    private var level = 0f
    private var processing = false
    private var dictationStarted = 0L

    fun setMeter(active: Boolean, progress: Boolean, rms: Float) {
        val starting = active && !recording
        if ((active || progress) && !recording && !processing) dictationStarted = SystemClock.uptimeMillis()
        recording = active
        processing = progress
        // Smooth the actual reported signal (no simulated volume).
        level = if (!active || progress) 0f else if (starting) rms else level * 0.3f + rms * 0.7f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!recording && !processing) return
        val icon = drawable ?: return
        val bounds = icon.bounds
        if (bounds.isEmpty) return
        canvas.save()
        canvas.translate(paddingLeft.toFloat(), paddingTop.toFloat())
        canvas.concat(imageMatrix)
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 960f, bounds.height() / 960f)
        val colors = Settings.getValues().mColors
        ring.color = colors.get(ColorType.KEY_ICON)
        val rotation = ((SystemClock.uptimeMillis() - dictationStarted) % 850) * (360f / 850f)
        canvas.drawArc(ringBounds, rotation, 100f, false, ring)
        if (recording) {
            head.reset()
            head.addRoundRect(cavity, 40f, 40f, Path.Direction.CW)
            canvas.clipPath(head)
            fill.color = colors.get(ColorType.KEY_ICON)
            fill.alpha = 50
            canvas.drawRect(cavity, fill)
            fill.color = colors.get(ColorType.ACTION_KEY_BACKGROUND)
            fill.alpha = 255
            val height = cavity.height() * level.coerceIn(0f, 1f)
            canvas.drawRect(cavity.left, cavity.bottom - height, cavity.right, cavity.bottom, fill)
        }
        canvas.restore()
        postInvalidateOnAnimation()
    }
}
