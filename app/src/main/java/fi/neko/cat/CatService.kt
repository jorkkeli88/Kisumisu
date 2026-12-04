package fi.neko.cat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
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

    private lateinit var wm: WindowManager
    private lateinit var cat: CatView
    private lateinit var params: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())

    private var speed = 0f
    private var sitUntil = 0L
    private var dragging = false

    private val loop = object : Runnable {
        override fun run() {
            step()
            handler.postDelayed(this, 33)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(1, buildNotification())

        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        speed = 2.5f * density

        cat = CatView(this)
        params = WindowManager.LayoutParams(
            (110 * density).toInt(),
            (80 * density).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = resources.displayMetrics.heightPixels - height - (24 * density).toInt()
        }
        wm.addView(cat, params)
        setupTouch()
        handler.post(loop)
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
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (dragging || abs(dx) + abs(dy) > 20) {
                        dragging = true
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        wm.updateViewLayout(cat, params)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) sit(2500)
                    dragging = false
                }
            }
            true
        }
    }

    private fun sit(ms: Long) {
        sitUntil = System.currentTimeMillis() + ms
    }

    private fun step() {
        val now = System.currentTimeMillis()
        val dm = resources.displayMetrics
        val maxX = dm.widthPixels - params.width

        cat.walking = !dragging && now >= sitUntil
        if (cat.walking) {
            params.x += if (cat.facingRight) speed.toInt() else -speed.toInt()
            if (params.x <= 0) { params.x = 0; cat.facingRight = true }
            if (params.x >= maxX) { params.x = maxX; cat.facingRight = false }

            // satunnaisesti istahtaa tai kääntyy
            if (Random.nextInt(400) == 0) sit(Random.nextLong(1500, 4000))
            if (Random.nextInt(300) == 0) cat.facingRight = !cat.facingRight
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
            .setContentTitle("Kissa kävelee")
            .setContentText("Pysäytä kissa avaamalla sovellus")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::cat.isInitialized) wm.removeView(cat)
        super.onDestroy()
    }
}
