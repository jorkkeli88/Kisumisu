package fi.neko.cat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.sin

class CatView(context: Context) : View(context) {

    var walking = true
    var facingRight = true
    private var phase = 0f

    private val fur = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2A65A.toInt() }
    private val furDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD9843A.toInt() }
    private val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF222222.toInt() }
    private val nose = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8707A.toInt() }
    private val tailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF2A65A.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val legPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD9843A.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    fun tick() {
        phase += if (walking) 0.35f else 0.08f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val u = w / 100f

        canvas.save()
        if (!facingRight) canvas.scale(-1f, 1f, w / 2, h / 2)

        val groundY = h - 4 * u
        val swing = if (walking) sin(phase) * 8 * u else 0f

        legPaint.strokeWidth = 6 * u
        val bodyBottom = groundY - 14 * u
        // takajalat ja etujalat vuorotellen
        canvas.drawLine(30 * u, bodyBottom, 30 * u + swing, groundY, legPaint)
        canvas.drawLine(40 * u, bodyBottom, 40 * u - swing, groundY, legPaint)
        canvas.drawLine(62 * u, bodyBottom, 62 * u - swing, groundY, legPaint)
        canvas.drawLine(72 * u, bodyBottom, 72 * u + swing, groundY, legPaint)

        // häntä
        tailPaint.strokeWidth = 6 * u
        val tailWag = sin(phase * 0.7f) * 6 * u
        val tail = Path().apply {
            moveTo(24 * u, groundY - 28 * u)
            quadTo(8 * u, groundY - 34 * u, 10 * u + tailWag, groundY - 56 * u)
        }
        canvas.drawPath(tail, tailPaint)

        // vartalo
        canvas.drawOval(RectF(22 * u, groundY - 42 * u, 80 * u, groundY - 12 * u), fur)

        // pää
        val hx = 80 * u
        val hy = groundY - 46 * u
        val r = 15 * u
        val ears = Path().apply {
            moveTo(hx - r * 0.9f, hy - r * 0.2f)
            lineTo(hx - r * 0.6f, hy - r * 1.5f)
            lineTo(hx - r * 0.05f, hy - r * 0.8f)
            close()
            moveTo(hx + r * 0.9f, hy - r * 0.2f)
            lineTo(hx + r * 0.6f, hy - r * 1.5f)
            lineTo(hx + r * 0.05f, hy - r * 0.8f)
            close()
        }
        canvas.drawPath(ears, furDark)
        canvas.drawCircle(hx, hy, r, fur)

        // silmät, nenä
        canvas.drawCircle(hx - r * 0.4f, hy - r * 0.1f, 2 * u, eye)
        canvas.drawCircle(hx + r * 0.4f, hy - r * 0.1f, 2 * u, eye)
        canvas.drawCircle(hx, hy + r * 0.3f, 1.6f * u, nose)

        canvas.restore()
    }
}
