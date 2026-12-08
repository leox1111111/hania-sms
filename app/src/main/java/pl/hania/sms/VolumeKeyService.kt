package pl.hania.sms

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Przytrzymanie GŁOŚNIEJ + CISZEJ przez 2 sekundy uruchamia Hanię.
 * Pojedyncze klawisze działają normalnie (zmiana głośności).
 */
class VolumeKeyService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var upHeld = false
    private var downHeld = false
    private var timerRunning = false
    private var fired = false

    private val trigger = Runnable {
        timerRunning = false
        fired = true
        vibrate()
        startActivity(
            Intent(this, ListenActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        val pressed = event.action == KeyEvent.ACTION_DOWN
        if (code == KeyEvent.KEYCODE_VOLUME_UP) upHeld = pressed else downHeld = pressed

        if (upHeld && downHeld) {
            if (!timerRunning && !fired) {
                timerRunning = true
                handler.postDelayed(trigger, HOLD_MS)
            }
            return true // oba wciśnięte: nie zmieniaj głośności
        }

        if (timerRunning) {
            handler.removeCallbacks(trigger)
            timerRunning = false
        }
        val consume = fired
        if (!upHeld && !downHeld) fired = false
        return consume
    }

    private fun vibrate() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) { }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        const val HOLD_MS = 2000L
    }
}
