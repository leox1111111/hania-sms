package pl.hania.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Po włączeniu telefonu przycisk Hani pojawia się sam. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            FloatingButtonService.start(ctx)
        }
    }
}
