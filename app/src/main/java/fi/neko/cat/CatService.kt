package fi.neko.cat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import kotlin.math.abs
import kotlin.random.Random

class CatService : Service() {

    companion object {
        const val PREFS = "neko"
        const val KEY_COLOR = "color"
        const val KEY_SIZE = "size" // prosentteina, 60..160
        const val DEFAULT_SIZE = 100
        private const val BASE_W_DP = 120
        private const val BASE_H_DP = 96
    }

    private lateinit var wm: WindowManager
    private lateinit var cat: CatView
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())

    private var density = 1f
    private var speed = 0f
    private var stateUntil = 0L
    private var dragging = false
    private var longPressed = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (!::cat.isInitialized) return@OnSharedPreferenceChangeListener
        when (key) {
            KEY_COLOR -> applyColor()
            KEY_SIZE -> applySize(true)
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
        startForeground(1, buildNotification())

        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        density = resources.displayMetrics.density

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

        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        handler.post(loop)
    }

    private fun applyColor() {
        val i = prefs.getInt(KEY_COLOR, 0).coerceIn(0, CatView.PALETTES.lastIndex)
        cat.palette = CatView.PALETTES[i]
    }

    private fun applySize(update: Boolean) {
        val scale = prefs.getInt(KEY_SIZE, DEFAULT_SIZE).coerceIn(60, 160) / 100f
        params.width = (BASE_W_DP * density * scale).toInt()
        params.height = (BASE_H_DP * density * scale).toInt()
        speed = 2.5f * density * scale.coerceAtLeast(0.8f)
        params.y = resources.displayMetrics.heightPixels - params.height - (24 * density).toInt()
        params.x = params.x.coerceIn(0, (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0))
        if (update) wm.updateViewLayout(cat, params)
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
        setState(CatState.SIT, 2500)
        cat.react(listOf("Miau!", "Prrrr~", "Mrrr!", "Nyaa!").random())
    }

    private fun setState(s: CatState, durationMs: Long) {
        cat.state = s
        stateUntil = System.currentTimeMillis() + durationMs
    }

    private fun nextState() {
        when (Random.nextInt(100)) {
            in 0..29 -> setState(CatState.SIT, Random.nextLong(3000, 6000))
            in 30..49 -> setState(CatState.LICK, Random.nextLong(3000, 5000))
            in 50..64 -> setState(CatState.SLEEP, Random.nextLong(7000, 14000))
            else -> {
                if (Random.nextBoolean()) cat.facingRight = !cat.facingRight
                setState(CatState.WALK, Random.nextLong(4000, 9000))
            }
        }
    }

    private fun step() {
        val now = System.currentTimeMillis()
        val maxX = (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0)

        if (!dragging && now >= stateUntil) {
            if (cat.state == CatState.WALK) nextState()
            else setState(CatState.WALK, Random.nextLong(4000, 9000))
        }

        cat.moving = !dragging
        if (cat.state == CatState.WALK && !dragging) {
            params.x += if (cat.facingRight) speed.toInt() else -speed.toInt()
            if (params.x <= 0) { params.x = 0; cat.facingRight = true }
            if (params.x >= maxX) { params.x = maxX; cat.facingRight = false }
            wm.updateViewLayout(cat, params)
        }
        cat.tick()
    }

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
        handler.removeCallbacksAndMessages(null)
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        if (::cat.isInitialized) wm.removeView(cat)
        super.onDestroy()
    }
}
