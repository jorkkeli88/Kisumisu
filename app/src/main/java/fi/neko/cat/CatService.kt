package fi.neko.cat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

class CatService : Service() {

    companion object {
        const val PREFS = "neko"
        const val KEY_COLOR = "color"
        const val KEY_SIZE = "size" // prosentteina, 60..160
        const val KEY_BALL = "ball"
        const val KEY_NOTIF = "notif"
        const val KEY_BATTERY = "battery"
        const val DEFAULT_SIZE = 100
        private const val BASE_W_DP = 120
        private const val BASE_H_DP = 96

        @Volatile
        var instance: CatService? = null
    }

    private lateinit var wm: WindowManager
    private lateinit var cat: CatView
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())

    private var density = 1f
    private var screenW = 0
    private var screenH = 0
    private var baseW = 0
    private var baseH = 0
    private var speed = 0f
    private val gravity get() = 0.9f * density
    private val margin get() = (24 * density).toInt()

    private var stateUntil = 0L
    private var dragging = false
    private var longPressed = false

    // hyppy
    private var vx = 0f
    private var vy = 0f
    private var afterJump = CatState.WALK

    // kiipeäminen
    private var climbTargetY = 0
    private var climbRestUntil = 0L

    // pallo
    private var ballView: BallView? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var ballSize = 0
    private var ballX = 0f
    private var ballY = 0f
    private var bvx = 0f
    private var bvy = 0f
    private var ballHeld = false
    private var nextKick = 0L

    // ilmoituskupla
    private var bubbleView: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleUntil = 0L

    // akku
    private var batLevel = -1
    private var batCharging = false
    private var warned20 = false
    private var warned10 = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onBattery(intent)
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (!::cat.isInitialized) return@OnSharedPreferenceChangeListener
        when (key) {
            KEY_COLOR -> applyColor()
            KEY_SIZE -> applySize(true)
            KEY_BALL -> syncBall()
            KEY_BATTERY -> updateTired()
        }
    }

    private val loop = object : Runnable {
        override fun run() {
            step()
            handler.postDelayed(this, 33)
        }
    }

    private val longPress = Runnable {
        longPressed = true
        val next = (prefs.getInt(KEY_COLOR, 0) + 1) % CatView.PALETTES.size
        prefs.edit().putInt(KEY_COLOR, next).apply()
        cat.react(CatView.PALETTES[next].name)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        startForeground(1, buildNotification())

        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        density = resources.displayMetrics.density
        screenW = resources.displayMetrics.widthPixels
        screenH = resources.displayMetrics.heightPixels
        ballSize = (28 * density).toInt()

        cat = CatView(this)
        params = WindowManager.LayoutParams(
            0, 0,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }

        applyColor()
        applySize(false)
        wm.addView(cat, params)
        setupTouch()
        syncBall()

        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(batteryReceiver, filter)
        }

        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        handler.post(loop)
    }

    // ---------- asetukset ----------

    private fun groundY() = screenH - baseH - margin

    private fun applyColor() {
        val i = prefs.getInt(KEY_COLOR, 0).coerceIn(0, CatView.PALETTES.lastIndex)
        cat.palette = CatView.PALETTES[i]
    }

    private fun applySize(update: Boolean) {
        val scale = prefs.getInt(KEY_SIZE, DEFAULT_SIZE).coerceIn(60, 160) / 100f
        cat.wall = Wall.NONE
        baseW = (BASE_W_DP * density * scale).toInt()
        baseH = (BASE_H_DP * density * scale).toInt()
        params.width = baseW
        params.height = baseH
        speed = 2.5f * density * scale.coerceAtLeast(0.8f)
        params.y = groundY()
        params.x = params.x.coerceIn(0, (screenW - baseW).coerceAtLeast(0))
        if (cat.state == CatState.CLIMB || cat.state == CatState.JUMP) setState(CatState.WALK, 3000)
        if (update) wm.updateViewLayout(cat, params)
    }

    // ---------- kosketus ----------

    private fun normalizeWall() {
        if (cat.wall != Wall.NONE) {
            cat.wall = Wall.NONE
            params.width = baseW
            params.height = baseH
        }
    }

    private fun setupTouch() {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        cat.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = params.x; startY = params.y
                    dragging = false
                    longPressed = false
                    handler.postDelayed(longPress, 700)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (dragging || abs(dx) + abs(dy) > 20) {
                        if (!dragging) {
                            handler.removeCallbacks(longPress)
                            normalizeWall()
                            setState(CatState.WALK, 2000)
                        }
                        dragging = true
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        wm.updateViewLayout(cat, params)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    if (!dragging && !longPressed && e.action == MotionEvent.ACTION_UP) pet()
                    dragging = false
                }
            }
            true
        }
    }

    private fun pet() {
        when (cat.state) {
            CatState.JUMP -> {}
            CatState.CLIMB -> leap()
            else -> {
                setState(CatState.SIT, 2500)
                cat.react(listOf("Miau!", "Prrrr~", "Mrrr!", "Nyaa!").random())
            }
        }
    }

    // ---------- tilat ----------

    private fun setState(s: CatState, durationMs: Long) {
        cat.state = s
        cat.moving = true
        stateUntil = System.currentTimeMillis() + durationMs
    }

    private fun nextState() {
        val r = Random.nextInt(100)
        val sleepLimit = if (cat.tired) 60 else 90
        when {
            ballView != null && r < 50 -> setState(CatState.PLAY, Random.nextLong(8000, 15000))
            r < 30 -> setState(CatState.SIT, Random.nextLong(3000, 6000))
            r < 45 -> setState(CatState.LICK, Random.nextLong(3000, 5000))
            r < sleepLimit -> setState(CatState.SLEEP, Random.nextLong(7000, 14000))
            else -> {
                if (Random.nextBoolean()) cat.facingRight = !cat.facingRight
                setState(CatState.WALK, Random.nextLong(4000, 9000))
            }
        }
    }

    private fun startJump(vxPx: Float, vyUpPx: Float, after: CatState) {
        vx = vxPx
        vy = -vyUpPx
        afterJump = after
        cat.state = CatState.JUMP
        cat.moving = false
    }

    private fun startClimb(side: Wall) {
        cat.wall = side
        params.width = baseH
        params.height = baseW
        params.x = if (side == Wall.LEFT) 0 else screenW - baseH
        params.y = screenH - baseW - margin
        cat.facingRight = side == Wall.RIGHT
        climbTargetY = Random.nextInt((screenH * 0.2f).toInt(), (screenH * 0.55f).toInt())
        climbRestUntil = 0L
        cat.state = CatState.CLIMB
        cat.moving = true
        wm.updateViewLayout(cat, params)
    }

    // Hyppy seinältä pois
    private fun leap() {
        val side = cat.wall
        if (side == Wall.NONE) return
        cat.wall = Wall.NONE
        params.width = baseW
        params.height = baseH
        params.x = if (side == Wall.LEFT) 0 else screenW - baseW
        cat.facingRight = side == Wall.LEFT
        startJump(if (side == Wall.LEFT) 7 * density else -7 * density, 5 * density, CatState.WALK)
        wm.updateViewLayout(cat, params)
    }

    private fun step() {
        val now = System.currentTimeMillis()
        screenW = resources.displayMetrics.widthPixels
        screenH = resources.displayMetrics.heightPixels
        if (!dragging) stepCat(now)
        stepBall()
        stepBubble(now)
        cat.tick()
    }

    private fun stepCat(now: Long) {
        val maxX = (screenW - params.width).coerceAtLeast(0)

        when (cat.state) {
            CatState.JUMP -> {
                vy += gravity
                params.x = (params.x + vx.roundToInt()).coerceIn(0, maxX)
                params.y += vy.roundToInt()
                if (params.y < 0) { params.y = 0; if (vy < 0) vy = 0f }
                if (vy > 0 && params.y >= groundY()) {
                    params.y = groundY()
                    vx = 0f
                    cat.state = afterJump
                    cat.moving = true
                    if (afterJump == CatState.WALK) stateUntil = now + Random.nextLong(3000, 7000)
                }
                wm.updateViewLayout(cat, params)
                return
            }
            CatState.CLIMB -> {
                if (climbRestUntil == 0L) {
                    params.y -= speed.roundToInt().coerceAtLeast(1)
                    if (params.y <= climbTargetY) {
                        climbRestUntil = now + 1500
                        cat.moving = false
                    }
                    wm.updateViewLayout(cat, params)
                } else if (now >= climbRestUntil) {
                    leap()
                }
                return
            }
            else -> {}
        }

        // Pudotus alas, jos kissa on irti ilmassa (esim. raahauksen jälkeen)
        if (params.y < groundY() - 3) {
            startJump(0f, 0f, if (cat.state == CatState.PLAY) CatState.PLAY else CatState.WALK)
            return
        }
        if (params.y != groundY()) {
            params.y = groundY()
            wm.updateViewLayout(cat, params)
        }

        val sp = (speed * (if (cat.tired) 0.6f else 1f)).roundToInt().coerceAtLeast(1)
        when (cat.state) {
            CatState.WALK -> {
                if (now >= stateUntil) { nextState(); return }
                val dir = if (cat.facingRight) 1 else -1
                params.x += dir * sp
                if (params.x <= 0) {
                    params.x = 0
                    if (Random.nextInt(100) < 45) { startClimb(Wall.LEFT); return }
                    cat.facingRight = true
                }
                if (params.x >= maxX) {
                    params.x = maxX
                    if (Random.nextInt(100) < 45) { startClimb(Wall.RIGHT); return }
                    cat.facingRight = false
                }
                if (Random.nextInt(300) == 0) startJump(dir * sp * 1.2f, 11 * density, CatState.WALK)
                wm.updateViewLayout(cat, params)
            }
            CatState.PLAY -> stepPlay(now, sp, maxX)
            else -> {
                if (now >= stateUntil) setState(CatState.WALK, Random.nextLong(4000, 9000))
            }
        }
    }

    private fun stepPlay(now: Long, sp: Int, maxX: Int) {
        if (ballView == null || now >= stateUntil) {
            setState(CatState.WALK, Random.nextLong(3000, 7000))
            return
        }
        val ballCx = ballX + ballSize / 2f
        val catCx = params.x + params.width / 2f
        val dir = if (ballCx > catCx) 1 else -1
        cat.facingRight = dir > 0
        val frontX = params.x + params.width * (if (dir > 0) 0.92f else 0.08f)
        val dx = abs(ballCx - frontX)
        val ballLow = ballY + ballSize > params.y + params.height * 0.4f

        if (dx > ballSize * 0.6f) {
            params.x = (params.x + dir * (sp * 1.8f).roundToInt()).coerceIn(0, maxX)
            cat.moving = true
            wm.updateViewLayout(cat, params)
        } else {
            cat.moving = false
            if (ballLow && !ballHeld && now >= nextKick) {
                bvx = dir * Random.nextFloat().let { 7 + it * 6 } * density
                bvy = -(6 + Random.nextFloat() * 4) * density
                nextKick = now + 600
            } else if (!ballLow && Random.nextInt(40) == 0) {
                startJump(0f, 14 * density, CatState.PLAY)
            }
        }
    }

    // ---------- pallo ----------

    private fun syncBall() {
        val enabled = prefs.getBoolean(KEY_BALL, false)
        if (enabled && ballView == null) createBall()
        if (!enabled && ballView != null) removeBall()
    }

    private fun createBall() {
        val v = BallView(this)
        val lp = WindowManager.LayoutParams(
            ballSize, ballSize,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        ballX = screenW / 2f
        ballY = screenH * 0.3f
        bvx = 0f
        bvy = 0f
        lp.x = ballX.toInt()
        lp.y = ballY.toInt()

        var lastX = 0f
        var lastY = 0f
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    ballHeld = true
                    bvx = 0f; bvy = 0f
                    lastX = e.rawX; lastY = e.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    bvx = 0.6f * bvx + 0.4f * (e.rawX - lastX)
                    bvy = 0.6f * bvy + 0.4f * (e.rawY - lastY)
                    lastX = e.rawX; lastY = e.rawY
                    ballX = e.rawX - ballSize / 2f
                    ballY = e.rawY - ballSize / 2f
                    placeBall()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ballHeld = false
                    val maxV = 40 * density
                    bvx = bvx.coerceIn(-maxV, maxV)
                    bvy = bvy.coerceIn(-maxV, maxV)
                    val s = cat.state
                    if (!dragging && (s == CatState.WALK || s == CatState.SIT || s == CatState.LICK || s == CatState.SLEEP)) {
                        setState(CatState.PLAY, 12000)
                    }
                }
            }
            true
        }
        wm.addView(v, lp)
        ballView = v
        ballParams = lp
    }

    private fun removeBall() {
        ballView?.let { wm.removeView(it) }
        ballView = null
        ballParams = null
        if (cat.state == CatState.PLAY) setState(CatState.WALK, 3000)
    }

    private fun placeBall() {
        val lp = ballParams ?: return
        val x = ballX.toInt()
        val y = ballY.toInt()
        if (lp.x != x || lp.y != y) {
            lp.x = x
            lp.y = y
            ballView?.let { wm.updateViewLayout(it, lp) }
        }
    }

    private fun stepBall() {
        val v = ballView ?: return
        if (ballHeld) return
        val floor = screenH - margin - 4 * (baseW / 100f) - ballSize
        bvy += gravity
        ballX += bvx
        ballY += bvy
        val onFloor = ballY >= floor
        if (onFloor) {
            ballY = floor
            bvy = if (abs(bvy) > 3 * density) -bvy * 0.55f else 0f
            bvx *= 0.97f
            if (abs(bvx) < 0.1f) bvx = 0f
        }
        if (ballX < 0) { ballX = 0f; bvx = abs(bvx) * 0.8f }
        if (ballX > screenW - ballSize) { ballX = (screenW - ballSize).toFloat(); bvx = -abs(bvx) * 0.8f }
        if (ballY < 0) { ballY = 0f; bvy = abs(bvy) * 0.5f }
        v.angle += bvx / (ballSize / 2f) * 57.3f
        v.invalidate()
        placeBall()
    }

    // ---------- ilmoitukset ----------

    fun onNotification(app: String, title: String, body: String) {
        if (!prefs.getBoolean(KEY_NOTIF, false)) return
        val text = listOf(title, body).filter { it.isNotBlank() }.joinToString(": ").take(160)
        showBubble(app, text)
        alertCat()
    }

    private fun alertCat() {
        if (dragging) return
        when (cat.state) {
            CatState.JUMP, CatState.CLIMB -> {}
            else -> startJump(0f, 11 * density, CatState.WALK)
        }
    }

    private fun showBubble(title: String, body: String) {
        removeBubble()
        val full = if (body.isBlank()) title else "$title\n$body"
        val pad = (10 * density).toInt()
        val maxW = (screenW * 0.75f).toInt()
        val tv = TextView(this).apply {
            text = SpannableString(full).apply {
                setSpan(StyleSpan(Typeface.BOLD), 0, title.length, 0)
            }
            setTextColor(0xFF222222.toInt())
            textSize = 13f
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = maxW
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(0xFFFFFFFF.toInt())
                cornerRadius = 16 * density
                setStroke((1.5f * density).toInt(), 0xFFBBBBBB.toInt())
            }
        }
        tv.measure(
            View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        wm.addView(tv, lp)
        bubbleView = tv
        bubbleParams = lp
        bubbleUntil = System.currentTimeMillis() + 6000
        stepBubble(System.currentTimeMillis())
    }

    private fun removeBubble() {
        bubbleView?.let { wm.removeView(it) }
        bubbleView = null
        bubbleParams = null
    }

    private fun stepBubble(now: Long) {
        val b = bubbleView ?: return
        val lp = bubbleParams ?: return
        if (now >= bubbleUntil) { removeBubble(); return }
        val bw = b.measuredWidth
        val bh = b.measuredHeight
        val x = (params.x + params.width / 2 - bw / 2).coerceIn(0, (screenW - bw).coerceAtLeast(0))
        var y = params.y - bh + (params.height * 0.15f).toInt()
        if (y < 0) y = params.y + params.height
        if (lp.x != x || lp.y != y) {
            lp.x = x
            lp.y = y
            wm.updateViewLayout(b, lp)
        }
    }

    // ---------- akku ----------

    private fun updateTired() {
        cat.tired = prefs.getBoolean(KEY_BATTERY, true) && batLevel in 0..15 && !batCharging
    }

    private fun onBattery(intent: Intent) {
        if (!::cat.isInitialized) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level < 0) return
        val pct = level * 100 / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val first = batLevel < 0
        val prevLevel = batLevel
        val wasCharging = batCharging
        batLevel = pct
        batCharging = charging
        updateTired()

        if (first || !prefs.getBoolean(KEY_BATTERY, true)) return

        if (pct > 25) { warned20 = false; warned10 = false }

        if (charging && !wasCharging) {
            cat.react("Prrr~")
            if (cat.state != CatState.CLIMB && cat.state != CatState.JUMP) setState(CatState.SIT, 4000)
        } else if (charging && pct >= 100 && prevLevel < 100) {
            showBubble("Akku täynnä", "Kissa on tyytyväinen. 100 %")
            alertCat()
        } else if (!charging && pct <= 10 && !warned10) {
            warned10 = true
            warned20 = true
            showBubble("Akku kriittinen", "Vain $pct % jäljellä! Kissaa väsyttää...")
        } else if (!charging && pct <= 20 && !warned20) {
            warned20 = true
            showBubble("Akku vähissä", "$pct % jäljellä. Laitetaanko lataukseen?")
            alertCat()
        }
    }

    // ---------- elinkaari ----------

    private fun buildNotification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("cat", "Neko Cat", NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(this, "cat")
            .setContentTitle("Kissa on kotona")
            .setContentText("Pysäytä kissa avaamalla sovellus")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        removeBubble()
        removeBall()
        if (::cat.isInitialized) wm.removeView(cat)
        super.onDestroy()
    }
}
