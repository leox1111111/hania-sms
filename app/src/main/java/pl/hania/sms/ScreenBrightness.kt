package pl.hania.sms

import android.content.Context
import android.provider.Settings

/** Stała pełna jasność ekranu (wymaga zgody "Modyfikowanie ustawień systemu"). */
object ScreenBrightness {

    fun wanted(ctx: Context) = ctx.getSharedPreferences("hania", Context.MODE_PRIVATE).getBoolean("maxBrightness", false)

    fun setAlwaysMax(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences("hania", Context.MODE_PRIVATE).edit().putBoolean("maxBrightness", on).apply()
        if (on) apply(ctx) else if (Settings.System.canWrite(ctx)) {
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        }
    }

    /** Wyłącza automatyczną jasność i ustawia maksimum. Wywoływane co chwilę przez usługę przycisku. */
    fun apply(ctx: Context) {
        if (!wanted(ctx) || !Settings.System.canWrite(ctx)) return
        try {
            val cr = ctx.contentResolver
            if (Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            if (Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 0) != 255)
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, 255)
        } catch (_: Exception) { }
    }
}
