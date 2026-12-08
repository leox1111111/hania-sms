package pl.hania.sms

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Duże koło: zielone i pulsujące z głosem = słucham, niebieskie = mówię, szare = myślę. */
class MicIndicator(ctx: Context) : View(ctx) {

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    var state = State.IDLE
        set(v) { field = v; level = 0f; invalidate() }

    private var level = 0f      // 0..1, wygładzony poziom głosu
    private var phase = 0f      // do pulsowania, gdy cisza

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 14f }
    private val mic = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }
    private val micLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 12f; strokeCap = Paint.Cap.ROUND }

    /** rmsdB z SpeechRecognizer: zwykle -2..10. */
    fun setRms(rmsdB: Float) {
        val target = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        level = level * 0.6f + target * 0.4f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val maxR = minOf(width, height) / 2f - 16f
        val base = maxR * 0.55f

        val color = when (state) {
            State.LISTENING -> Color.rgb(0, 200, 83)
            State.SPEAKING -> Color.rgb(41, 121, 255)
            State.THINKING -> Color.rgb(158, 158, 158)
            State.IDLE -> Color.rgb(97, 97, 97)
        }

        if (state == State.LISTENING || state == State.SPEAKING) {
            phase += 0.08f
            val pulse = (kotlin.math.sin(phase.toDouble()).toFloat() + 1f) / 2f
            val extra = if (state == State.LISTENING) maxOf(level, pulse * 0.25f) else pulse * 0.2f
            ring.color = color
            ring.alpha = 140
            canvas.drawCircle(cx, cy, base + (maxR - base) * extra, ring)
            postInvalidateOnAnimation()
        }

        fill.color = color
        canvas.drawCircle(cx, cy, base, fill)

        // Ikona mikrofonu
        val w = base * 0.28f
        val h = base * 0.55f
        canvas.drawRoundRect(RectF(cx - w / 2, cy - h * 0.75f, cx + w / 2, cy + h * 0.15f), w / 2, w / 2, mic)
        canvas.drawArc(RectF(cx - w, cy - h * 0.45f, cx + w, cy + h * 0.35f), 0f, 180f, false, micLine)
        canvas.drawLine(cx, cy + h * 0.35f, cx, cy + h * 0.6f, micLine)
        canvas.drawLine(cx - w * 0.6f, cy + h * 0.6f, cx + w * 0.6f, cy + h * 0.6f, micLine)
    }
}
