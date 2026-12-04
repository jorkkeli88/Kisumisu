package fi.neko.cat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

class BallView(context: Context) : View(context) {

    var angle = 0f

    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE5384F.toInt() }
    private val band = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
    }
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF }

    override fun onDraw(canvas: Canvas) {
        val r = width / 2f
        canvas.save()
        canvas.rotate(angle, r, r)
        canvas.drawCircle(r, r, r, body)
        band.strokeWidth = r * 0.28f
        canvas.drawLine(r * 0.15f, r, r * 1.85f, r, band)
        canvas.drawLine(r, r * 0.15f, r, r * 1.85f, band)
        canvas.restore()
        canvas.drawCircle(r * 0.65f, r * 0.62f, r * 0.2f, shine)
    }
}
