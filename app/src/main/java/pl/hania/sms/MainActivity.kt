package pl.hania.sms

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Ekran główny: duży przycisk "Mów do Hani" + konfiguracja (dla osoby pomagającej). */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private val prefs by lazy { getSharedPreferences("hania", Context.MODE_PRIVATE) }

    private val perms: Array<String>
        get() = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_SMS)
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(40, 40, 40, 40)
        }

        col.addView(Button(this).apply {
            text = "MÓW DO HANI"
            textSize = 38f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.YELLOW)
            setOnClickListener { startActivity(Intent(this@MainActivity, ListenActivity::class.java)) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(240)))

        status = TextView(this).apply { textSize = 19f; setTextColor(Color.WHITE); setPadding(0, 36, 0, 24) }
        col.addView(status)

        col.addView(button("1. Zezwól na dostęp") { requestPermissions(perms, 1) })
        col.addView(button("2. Przycisk na boku ekranu – pokaż") {
            prefs.edit().putBoolean("button", true).apply()
            if (Settings.canDrawOverlays(this)) FloatingButtonService.start(this)
            else startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        col.addView(button("Przycisk na boku ekranu – ukryj") {
            prefs.edit().putBoolean("button", false).apply()
            FloatingButtonService.stop(this)
            refresh()
        })
        col.addView(button("3. Pełna jasność ekranu – włącz / wyłącz") {
            if (!Settings.System.canWrite(this)) {
                prefs.edit().putBoolean("maxBrightness", true).apply()
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            } else {
                ScreenBrightness.setAlwaysMax(this, !ScreenBrightness.wanted(this))
                refresh()
            }
        })
        col.addView(button("4. Sterowanie telefonem (blokada, wyłączanie)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(button("Jeśli przełącznik jest zablokowany") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        col.addView(button("5. Nie usypiaj Hani") {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        })
        col.addView(button("6. Ustawienia głosu") {
            try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        })

        col.addView(TextView(this).apply {
            textSize = 18f; setTextColor(Color.LTGRAY); setPadding(0, 32, 0, 0)
            text = INSTRUCTIONS
        })

        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(col) })
    }

    override fun onResume() {
        super.onResume()
        if (prefs.getBoolean("button", true) && Settings.canDrawOverlays(this)) FloatingButtonService.start(this)
        ScreenBrightness.apply(this)
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        val missing = perms.count { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        status.text = listOf(
            "Dostęp: " + if (missing == 0) "OK" else "brakuje $missing – naciśnij 1",
            "Przycisk na boku: " + when {
                !Settings.canDrawOverlays(this) -> "brak zgody – naciśnij 2"
                !prefs.getBoolean("button", true) -> "ukryty"
                else -> "widoczny"
            },
            "Pełna jasność: " + when {
                !ScreenBrightness.wanted(this) -> "wyłączona"
                !Settings.System.canWrite(this) -> "brak zgody – naciśnij 3"
                else -> "włączona"
            },
            "Sterowanie telefonem: " + if (accessibilityOn()) "włączone" else "wyłączone (opcjonalne) – 4",
            "Usypianie: " + if (pm.isIgnoringBatteryOptimizations(packageName)) "wyłączone, OK" else "Samsung może uśpić – naciśnij 5"
        ).joinToString("\n")
    }

    private fun accessibilityOn(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(this, ControlService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 19f
        isAllCaps = false
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val INSTRUCTIONS = """Jak wołać Hanię:
• dotknij żółtego przycisku z mikrofonem przy prawej krawędzi ekranu (przytrzymaj i przesuń, żeby zmienić wysokość),
• albo ikona „Hania – mów”,
• albo podwójne naciśnięcie przycisku bocznego (Ustawienia → Funkcje zaawansowane → Przycisk boczny → Naciśnij dwukrotnie → Otwórz aplikację → Hania – mów).

Przykłady:
„Przeczytaj ostatni SMS” / „Przeczytaj nowe”
„Odpowiedz, że będę o piątej”
„Zadzwoń do Tomka”
„Gdzie jestem” / „Znajdź najbliższą aptekę”
„Prowadź do apteki” / „W którą stronę”
„Zapamiętaj to miejsce jako dom” / „Prowadź do domu”
„Ustaw budzik na siódmą” / „Minutnik na 10 minut”
„Otwórz WhatsApp” / „Zablokuj ekran”
„Podgłoś” / „Wycisz telefon” / „Rozjaśnij ekran”
„Pomoc” – lista wszystkich poleceń
„Koniec” – zakończenie"""
    }
}
