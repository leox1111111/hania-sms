package pl.hania.sms

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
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

    private val perms = arrayOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_SMS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_CALL_LOG
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(40, 40, 40, 40)
        }

        val talk = Button(this).apply {
            text = "MÓW DO HANI"
            textSize = 38f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.YELLOW)
            minHeight = dp(260)
            setOnClickListener { startActivity(Intent(this@MainActivity, ListenActivity::class.java)) }
        }
        col.addView(talk, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(260)))

        status = TextView(this).apply {
            textSize = 20f; setTextColor(Color.WHITE); setPadding(0, 40, 0, 24)
        }
        col.addView(status)

        col.addView(button("1. Zezwól na dostęp") { requestPermissions(perms, 1) })
        col.addView(button("2. Włącz klawisze głośności") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(button("Jeśli przełącznik jest zablokowany") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        col.addView(button("3. Ustawienia głosu") {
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
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        val missing = perms.count { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        val keys = accessibilityOn()
        status.text = buildString {
            append(if (missing == 0) "Dostęp: OK\n" else "Dostęp: brakuje $missing zgód – naciśnij 1\n")
            append(if (keys) "Klawisze głośności: włączone" else "Klawisze głośności: wyłączone – naciśnij 2")
        }
    }

    private fun accessibilityOn(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(this, VolumeKeyService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 20f
        isAllCaps = false
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val INSTRUCTIONS = """Jak wołać Hanię:
• przytrzymaj jednocześnie GŁOŚNIEJ i CISZEJ przez 2 sekundy (telefon zawibruje), albo
• naciśnij żółty przycisk.

Przykłady:
„Przeczytaj ostatni SMS”
„Przeczytaj SMS od Tomka”
„Przeczytaj nowe” / „Następny” / „Powtórz”
„Odpowiedz, że będę o piątej”
„Zadzwoń do Tomka” / „Oddzwoń”
„Która godzina” / „Ile baterii”
„Zmień głos” / „Mów wolniej”
„Pomoc” – lista wszystkich poleceń
„Koniec” – zakończenie"""
    }
}
