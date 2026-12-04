package fi.neko.cat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

enum class CatState { WALK, SIT, LICK, SLEEP, JUMP, CLIMB, PLAY }

enum class Wall { NONE, LEFT, RIGHT }

class CatPalette(val name: String, val fur: Int, val dark: Int, val whisker: Int)

class CatView(context: Context) : View(context) {

    companion object {
        val PALETTES = listOf(
            CatPalette("Oranssi", 0xFFF2A65A.toInt(), 0xFFC96F1F.toInt(), 0xFF444444.toInt()),
            CatPalette("Harmaa", 0xFFA9ABB5.toInt(), 0xFF666875.toInt(), 0xFF333333.toInt()),
            CatPalette("Musta", 0xFF3B3B40.toInt(), 0xFF18181B.toInt(), 0xFFF0F0F0.toInt()),
            CatPalette("Valkoinen", 0xFFF7F7F7.toInt(), 0xFFB9B9C2.toInt(), 0xFF555555.toInt()),
            CatPalette("Ruskea", 0xFFA9744F.toInt(), 0xFF6B4226.toInt(), 0xFF333333.toInt()),
        )
    }

    var state = CatState.WALK
    var moving = true
    var facingRight = true

    // Seinällä kiivetessä kissa piirretään kierrettynä; ikkunan mitat vaihdetaan palvelussa
    var wall = Wall.NONE
    var tired = false

    var palette = PALETTES[0]
        set(value) {
            field = value
            applyColors()
            invalidate()
        }

    private var phase = 0f
    private var bubble: String? = null
    private var bubbleUntil = 0L
    private var heartsUntil = 0L

    private val fur = Paint(Paint.ANTI_ALIAS_FLAG)
    private val furDark = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyeWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF4F7D0.toInt() }
    private val pupil = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1A1A1A.toInt() }
    private val nose = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8707A.toInt() }
    private val tongue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF28B9B.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    init {
        applyColors()
    }

    private fun applyColors() {
        fur.color = palette.fur
        furDark.color = palette.dark
        shade.color = palette.dark
        shade.alpha = 70
    }

    fun react(message: String) {
        val now = System.currentTimeMillis()
        bubble = message
        bubbleUntil = now + 2200
        heartsUntil = now + 2200
    }

    fun tick() {
        phase += when {
            (state == CatState.WALK || state == CatState.PLAY || state == CatState.CLIMB) && moving -> 0.35f
            state == CatState.LICK -> 0.3f
            state == CatState.SLEEP -> 0.05f
            else -> 0.08f
        }
        invalidate()
    }

    private fun stroke(color: Int, width: Float): Paint {
        line.color = color
        line.strokeWidth = width
        return line
    }

    override fun onDraw(canvas: Canvas) {
        val rotated = wall != Wall.NONE
        val lw = (if (rotated) height else width).toFloat()
        val lh = (if (rotated) width else height).toFloat()
        val u = lw / 100f
        val ground = lh - 4 * u

        canvas.save()
        when (wall) {
            Wall.RIGHT -> { canvas.translate(0f, height.toFloat()); canvas.rotate(-90f) }
            Wall.LEFT -> { canvas.translate(width.toFloat(), 0f); canvas.rotate(90f) }
            Wall.NONE -> {}
        }
        if (!facingRight) canvas.scale(-1f, 1f, lw / 2, lh / 2)
        when (state) {
            CatState.WALK, CatState.PLAY, CatState.CLIMB -> drawWalk(canvas, u, ground, false)
            CatState.JUMP -> drawWalk(canvas, u, ground, true)
            CatState.SIT -> drawSit(canvas, u, ground, false)
            CatState.LICK -> drawSit(canvas, u, ground, true)
            CatState.SLEEP -> drawSleep(canvas, u, ground)
        }
        canvas.restore()

        if (!rotated) drawEffects(canvas, u)
    }

    // Raidat selän päälle: pystyviivat ellipsin yläreunasta alaspäin
    private fun backStripes(
        c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float,
        xs: List<Float>, len: Float, u: Float
    ) {
        val p = stroke(palette.dark, 3 * u)
        for (x in xs) {
            val k = (x - cx) / rx
            if (abs(k) >= 1f) continue
            val top = cy - ry * sqrt(1 - k * k)
            c.drawLine(x, top + 1.5f * u, x, top + len, p)
        }
    }

    private fun drawHead(c: Canvas, hx: Float, hy: Float, r: Float, u: Float, sleeping: Boolean) {
        val ears = Path().apply {
            moveTo(hx - r * 0.95f, hy - r * 0.1f)
            lineTo(hx - r * 0.65f, hy - r * 1.5f)
            lineTo(hx - r * 0.05f, hy - r * 0.8f)
            close()
            moveTo(hx + r * 0.95f, hy - r * 0.1f)
            lineTo(hx + r * 0.65f, hy - r * 1.5f)
            lineTo(hx + r * 0.05f, hy - r * 0.8f)
            close()
        }
        c.drawPath(ears, furDark)
        c.drawCircle(hx, hy, r, fur)

        val stripe = stroke(palette.dark, 1.8f * u)
        c.drawLine(hx, hy - r, hx, hy - r * 0.45f, stripe)
        c.drawLine(hx - r * 0.3f, hy - r * 0.97f, hx - r * 0.25f, hy - r * 0.6f, stripe)
        c.drawLine(hx + r * 0.3f, hy - r * 0.97f, hx + r * 0.25f, hy - r * 0.6f, stripe)

        val ey = hy - r * 0.05f
        if (sleeping || tired) {
            val p = stroke(0xFF1A1A1A.toInt(), 1.2f * u)
            c.drawLine(hx - r * 0.6f, ey, hx - r * 0.2f, ey, p)
            c.drawLine(hx + r * 0.2f, ey, hx + r * 0.6f, ey, p)
        } else {
            for (s in listOf(-1f, 1f)) {
                c.drawCircle(hx + s * r * 0.4f, ey, 3f * u, eyeWhite)
                c.drawCircle(hx + s * r * 0.4f, ey, 1.6f * u, pupil)
            }
        }

        val ny = hy + r * 0.28f
        c.drawCircle(hx, ny, 1.5f * u, nose)

        val mouth = Path().apply {
            moveTo(hx, ny + 1.5f * u)
            lineTo(hx, hy + r * 0.52f)
            moveTo(hx, hy + r * 0.52f)
            quadTo(hx - r * 0.2f, hy + r * 0.78f, hx - r * 0.45f, hy + r * 0.52f)
            moveTo(hx, hy + r * 0.52f)
            quadTo(hx + r * 0.2f, hy + r * 0.78f, hx + r * 0.45f, hy + r * 0.52f)
        }
        c.drawPath(mouth, stroke(0xFF4A2A1A.toInt(), 0.9f * u))

        val wp = stroke(palette.whisker, 0.8f * u)
        for (s in listOf(-1f, 1f)) {
            for (k in -1..1) {
                c.drawLine(
                    hx + s * r * 0.45f, hy + r * 0.38f + k * 0.08f * r,
                    hx + s * r * 1.35f, hy + r * 0.25f + k * r * 0.3f, wp
                )
            }
        }
    }

    private fun drawWalk(c: Canvas, u: Float, ground: Float, airborne: Boolean) {
        val bodyBottom = ground - 14 * u
        val leg = stroke(palette.dark, 6 * u)
        if (airborne) {
            // takajalat taakse, etujalat eteen
            c.drawLine(30 * u, bodyBottom, 20 * u, ground - 4 * u, leg)
            c.drawLine(40 * u, bodyBottom, 31 * u, ground - 2 * u, leg)
            c.drawLine(62 * u, bodyBottom, 74 * u, ground - 2 * u, leg)
            c.drawLine(72 * u, bodyBottom, 84 * u, ground - 6 * u, leg)
        } else {
            val swing = if (moving) sin(phase) * 8 * u else 0f
            c.drawLine(30 * u, bodyBottom, 30 * u + swing, ground, leg)
            c.drawLine(40 * u, bodyBottom, 40 * u - swing, ground, leg)
            c.drawLine(62 * u, bodyBottom, 62 * u - swing, ground, leg)
            c.drawLine(72 * u, bodyBottom, 72 * u + swing, ground, leg)
        }

        val wag = if (airborne) 0f else sin(phase * 0.7f) * 6 * u
        val tail = Path().apply {
            moveTo(24 * u, ground - 28 * u)
            quadTo(8 * u, ground - 34 * u, 10 * u + wag, ground - 58 * u)
        }
        c.drawPath(tail, stroke(palette.fur, 6 * u))

        val cx = 51 * u
        val cy = ground - 27 * u
        c.drawOval(RectF(22 * u, cy - 15 * u, 80 * u, cy + 15 * u), fur)
        backStripes(c, cx, cy, 29 * u, 15 * u, listOf(34f, 42f, 50f, 58f, 66f).map { it * u }, 10 * u, u)

        drawHead(c, 76 * u, ground - 46 * u, 15 * u, u, false)
    }

    private fun drawSit(c: Canvas, u: Float, ground: Float, licking: Boolean) {
        val wag = sin(phase * 0.5f) * 3 * u
        val tail = Path().apply {
            moveTo(30 * u, ground - 4 * u)
            quadTo(6 * u, ground + 1 * u, 10 * u + wag, ground - 26 * u)
        }
        c.drawPath(tail, stroke(palette.fur, 6 * u))

        // vartalo ja reisi
        val cx = 48 * u
        val cy = ground - 26 * u
        c.drawOval(RectF(30 * u, cy - 24 * u, 66 * u, cy + 22 * u), fur)
        val p = stroke(palette.dark, 3 * u)
        for (dy in listOf(-18f, -10f, -2f)) {
            val y = cy + dy * u
            val k = (y - cy) / (24 * u)
            val xl = cx - 18 * u * sqrt(1 - k * k)
            c.drawLine(xl + 1.5f * u, y, xl + 9 * u, y, p)
        }
        c.drawOval(RectF(28 * u, ground - 28 * u, 56 * u, ground - 2 * u), shade)

        // takajalka, jonka tassu näkyy eteenpäin
        c.drawOval(RectF(40 * u, ground - 6 * u, 62 * u, ground), furDark)

        val legs = stroke(palette.dark, 5 * u)
        // etujalat, tassut maassa
        c.drawLine(58 * u, ground - 20 * u, 58 * u, ground - 3 * u, legs)
        c.drawOval(RectF(54 * u, ground - 5 * u, 64 * u, ground), furDark)
        if (!licking) {
            c.drawLine(66 * u, ground - 20 * u, 66 * u, ground - 3 * u, legs)
            c.drawOval(RectF(62 * u, ground - 5 * u, 73 * u, ground), furDark)
        }

        val hx = if (licking) 66 * u else 63 * u
        val hy = ground - (if (licking) 46 else 50) * u
        val r = 14 * u
        drawHead(c, hx, hy, r, u, false)

        if (licking) {
            val lift = sin(phase * 3) * 2.5f * u
            val pawY = hy + r * 0.72f + lift
            if (sin(phase * 3) > 0) c.drawOval(RectF(hx - 2 * u, hy + r * 0.62f, hx + 2.5f * u, hy + r * 0.95f), tongue)
            // koukistettu etujalka: olka → kyynärpää → tassu suun luona
            val arm = Path().apply {
                moveTo(66 * u, ground - 24 * u)
                lineTo(77 * u, ground - 20 * u)
                lineTo(hx + 4 * u, pawY)
            }
            c.drawPath(arm, stroke(palette.dark, 5 * u))
            c.drawCircle(hx + 4 * u, pawY, 3.4f * u, furDark)
        }
    }

    private fun drawSleep(c: Canvas, u: Float, ground: Float) {
        val breathe = sin(phase) * 1.2f * u
        val cx = 48 * u
        val cy = ground - 14 * u
        c.drawOval(RectF(16 * u, cy - 14 * u - breathe, 80 * u, ground), fur)
        backStripes(c, cx, cy, 32 * u, 14 * u + breathe, listOf(28f, 38f, 48f, 58f, 68f).map { it * u }, 8 * u, u)

        val tail = Path().apply {
            moveTo(18 * u, ground - 10 * u)
            quadTo(30 * u, ground + 1 * u, 54 * u, ground - 2 * u)
        }
        c.drawPath(tail, stroke(palette.dark, 5 * u))

        drawHead(c, 72 * u, ground - 13 * u, 12 * u, u, true)
    }

    private fun drawEffects(c: Canvas, u: Float) {
        val now = System.currentTimeMillis()
        val ex = if (facingRight) 30 * u else 70 * u

        if (now < bubbleUntil) {
            text.textSize = 12 * u
            text.style = Paint.Style.STROKE
            text.strokeWidth = 3 * u
            text.color = 0xFFFFFFFF.toInt()
            c.drawText(bubble ?: "", ex, 16 * u, text)
            text.style = Paint.Style.FILL
            text.color = 0xFF222222.toInt()
            c.drawText(bubble ?: "", ex, 16 * u, text)
        }
        if (now < heartsUntil) {
            text.style = Paint.Style.FILL
            for (i in 0..2) {
                val t = ((now / 18 + i * 33) % 100) / 100f
                text.textSize = 10 * u
                text.color = 0xFFE5384F.toInt()
                text.alpha = ((1 - t) * 255).toInt()
                c.drawText("♥", ex + (i - 1) * 12 * u + sin(t * 6) * 3 * u, 34 * u - t * 22 * u, text)
            }
        }
        if (state == CatState.SLEEP) {
            text.style = Paint.Style.FILL
            for (i in 0..2) {
                val t = ((now / 40 + i * 33) % 100) / 100f
                text.textSize = (6 + t * 6) * u
                text.color = 0xFF3A5A9A.toInt()
                text.alpha = ((1 - t) * 255).toInt()
                c.drawText("z", ex + t * 8 * u, 34 * u - t * 24 * u, text)
            }
        }
        text.alpha = 255
    }
}
