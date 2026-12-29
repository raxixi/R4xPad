package id.raxixi.r4xpad

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

class JoystickView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onMove: ((dx: Float, dy: Float, active: Boolean) -> Unit)? = null

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#161F2E")
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2E3E58")
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        style = Paint.Style.FILL
    }

    private var knobX = 0f
    private var knobY = 0f
    private var active = false

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val outerR = min(cx, cy) - 8f
        val knobR = outerR * 0.36f

        canvas.drawCircle(cx, cy, outerR, basePaint)
        canvas.drawCircle(cx, cy, outerR, ringPaint)

        val drawX = if (active) cx + knobX else cx
        val drawY = if (active) cy + knobY else cy
        canvas.drawCircle(drawX, drawY, knobR, knobPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val cx = width / 2f
        val cy = height / 2f
        val maxR = (min(cx, cy) - 16f) * 0.68f
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                var dx = event.x - cx
                var dy = event.y - cy
                val dist = hypot(dx, dy)
                if (dist > maxR && maxR > 0f) {
                    dx = dx / dist * maxR
                    dy = dy / dist * maxR
                }
                knobX = dx
                knobY = dy
                active = true
                invalidate()
                if (maxR > 0f) {
                    onMove?.invoke(dx / maxR, dy / maxR, true)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                knobX = 0f
                knobY = 0f
                active = false
                invalidate()
                onMove?.invoke(0f, 0f, false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
