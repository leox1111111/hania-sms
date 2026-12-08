package pl.hania.sms

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Synteza mowy po polsku. Preferuje silnik Google (najlepsze polskie głosy offline). */
class Speaker(ctx: Context, private val onReady: (ok: Boolean, problem: String?) -> Unit) : TextToSpeech.OnInitListener {

    private val main = Handler(Looper.getMainLooper())
    private val pending = ConcurrentHashMap<String, () -> Unit>()
    private var counter = 0
    private val prefs = ctx.getSharedPreferences("hania", Context.MODE_PRIVATE)
    private val tts: TextToSpeech

    init {
        val google = "com.google.android.tts"
        val hasGoogle = try { ctx.packageManager.getPackageInfo(google, 0); true } catch (e: Exception) { false }
        tts = if (hasGoogle) TextToSpeech(ctx.applicationContext, this, google) else TextToSpeech(ctx.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            main.post { onReady(false, "Nie działa synteza mowy.") }
            return
        }
        val pl = Locale("pl", "PL")
        val r = tts.setLanguage(pl)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            main.post { onReady(false, "Brak polskiego głosu. Zainstaluj go w ustawieniach głosu.") }
            return
        }
        pickBestVoice()
        tts.setSpeechRate(rate)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { finish(id) }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { finish(id) }
            override fun onError(id: String?, errorCode: Int) { finish(id) }
            override fun onStop(id: String?, interrupted: Boolean) { if (id != null) pending.remove(id) }
        })
        main.post { onReady(true, null) }
    }

    /** Polskie głosy dostępne offline, w stałej kolejności. */
    private fun polishVoices(): List<Voice> = try {
        tts.voices.orEmpty()
            .filter { it.locale.language == "pl" && !it.isNetworkConnectionRequired && !it.features.contains("notInstalled") }
            .sortedBy { it.name }
    } catch (_: Exception) { emptyList() }

    /**
     * Wybór głosu: zapamiętany przez "zmień głos" > kobiecy głos Google > najlepsza jakość.
     * Nazwy kobiecych głosów Google pl-PL nie są nigdzie oficjalnie oznaczone płcią;
     * jeśli trafi męski, komenda "Hania, zmień głos" przełącza i zapamiętuje wybór.
     */
    private fun pickBestVoice() {
        val voices = polishVoices()
        if (voices.isEmpty()) return
        val saved = prefs.getString("voice", null)
        val chosen = voices.firstOrNull { it.name == saved }
            ?: FEMALE_HINTS.firstNotNullOfOrNull { hint -> voices.firstOrNull { it.name.contains(hint) } }
            ?: voices.maxByOrNull { it.quality }
        try { if (chosen != null) tts.voice = chosen } catch (_: Exception) { }
    }

    /** Przełącza na kolejny polski głos i zapamiętuje go. Zwraca (numer, ile wszystkich). */
    fun nextVoice(): Pair<Int, Int>? {
        val voices = polishVoices()
        if (voices.size < 2) return null
        val cur = voices.indexOfFirst { it.name == tts.voice?.name }
        val next = (cur + 1) % voices.size
        return try {
            tts.voice = voices[next]
            tts.setSpeechRate(rate)
            prefs.edit().putString("voice", voices[next].name).apply()
            (next + 1) to voices.size
        } catch (_: Exception) { null }
    }

    private fun finish(id: String?) {
        if (id == null) return
        pending.remove(id)?.let { main.post(it) }
    }

    var rate: Float
        get() = prefs.getFloat("rate", 0.9f)
        set(v) {
            val c = v.coerceIn(0.5f, 1.6f)
            prefs.edit().putFloat("rate", c).apply()
            tts.setSpeechRate(c)
        }

    val isSpeaking get() = tts.isSpeaking

    fun speak(text: String, done: () -> Unit = {}) {
        val id = "u${counter++}"
        pending[id] = done
        val clean = text.take(3900)
        val res = tts.speak(clean, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
        if (res == TextToSpeech.ERROR) finish(id)
    }

    fun stop() {
        pending.clear()
        tts.stop()
    }

    fun shutdown() {
        pending.clear()
        tts.stop()
        tts.shutdown()
    }

    companion object {
        // Kobiece głosy Google TTS pl-PL (kolejność preferencji).
        val FEMALE_HINTS = listOf("pl-pl-x-oda", "pl-pl-x-afb", "pl-pl-x-zfg", "pl-PL-Standard-A", "pl-PL-Wavenet-A")
    }
}
