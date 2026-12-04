package fi.neko.cat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val swatches = mutableListOf<View>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(CatService.PREFS, MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        root.addView(TextView(this).apply {
            text = "🐱 Neko Cat"
            textSize = 28f
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "Kissa kävelee, istuu, nukkuu, hyppii, kiipeää reunoilla ja leikkii pallolla.\n" +
                "Napauta: silitä. Raahaa: siirrä. Pitkä painallus: vaihda väri."
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
        })

        root.addView(Button(this).apply {
            text = "Käynnistä kissa"
            setOnClickListener { start() }
        })
        root.addView(Button(this).apply {
            text = "Pysäytä kissa"
            setOnClickListener { stopService(Intent(this@MainActivity, CatService::class.java)) }
        })

        root.addView(TextView(this).apply {
            text = "Väri"
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(8))
        })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        CatView.PALETTES.forEachIndexed { i, p ->
            val v = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                    setMargins(dp(6), 0, dp(6), 0)
                }
                contentDescription = p.name
                setOnClickListener {
                    prefs.edit().putInt(CatService.KEY_COLOR, i).apply()
                    updateSwatches(i)
                }
            }
            swatches.add(v)
            row.addView(v)
        }
        root.addView(row)
        updateSwatches(prefs.getInt(CatService.KEY_COLOR, 0))

        root.addView(TextView(this).apply {
            text = "Koko"
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(8))
        })
        root.addView(SeekBar(this).apply {
            max = 100 // 60..160 %
            progress = prefs.getInt(CatService.KEY_SIZE, CatService.DEFAULT_SIZE) - 60
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) prefs.edit().putInt(CatService.KEY_SIZE, p + 60).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })

        root.addView(toggle(prefs, "Pallo (kissa leikkii, voit heittää sitä)", CatService.KEY_BALL, false))
        root.addView(toggle(prefs, "Näytä ilmoitukset kissan kautta", CatService.KEY_NOTIF, false) { on ->
            if (on && !notificationAccessGranted()) {
                Toast.makeText(this, "Salli Neko Catille ilmoitusten luku", Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        })
        root.addView(toggle(prefs, "Kissa reagoi akun tilaan", CatService.KEY_BATTERY, true))

        setContentView(root)
    }

    private fun toggle(
        prefs: SharedPreferences, label: String, key: String, default: Boolean,
        onChange: (Boolean) -> Unit = {}
    ) = Switch(this).apply {
        text = label
        isChecked = prefs.getBoolean(key, default)
        setPadding(0, dp(12), 0, dp(4))
        setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean(key, on).apply()
            onChange(on)
        }
    }

    private fun notificationAccessGranted(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return enabled?.contains(packageName) == true
    }

    private fun updateSwatches(selected: Int) {
        swatches.forEachIndexed { i, v ->
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(CatView.PALETTES[i].fur)
                setStroke(dp(if (i == selected) 4 else 1), if (i == selected) Color.BLACK else Color.GRAY)
            }
        }
    }

    private fun start() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Salli \"Näytä muiden sovellusten päällä\"", Toast.LENGTH_LONG).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        startForegroundService(Intent(this, CatService::class.java))
    }
}
