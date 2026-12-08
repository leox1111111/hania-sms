package pl.hania.sms

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Usługa dostępności tylko do poleceń, których zwykła aplikacja nie może wykonać:
 * blokada ekranu i menu wyłączania. Nie czyta ekranu i nie przechwytuje klawiszy.
 */
class ControlService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun run(action: Int) {
        performGlobalAction(action)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        @Volatile var instance: ControlService? = null
        const val LOCK = AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
        const val POWER = AccessibilityService.GLOBAL_ACTION_POWER_DIALOG
    }
}
