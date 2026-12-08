package pl.hania.sms

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** Ekran rozmowy z Hanią: słucha, odpowiada głosem, pokazuje duży tekst. */
class ListenActivity : Activity(), RecognitionListener {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var speaker: Speaker
    private lateinit var assistant: Assistant
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var ready = false
    private var failures = 0
    private var closing = false

    private lateinit var status: TextView
    private lateinit var heard: TextView
    private lateinit var answer: TextView
    private lateinit var root: LinearLayout
    private lateinit var mic: MicIndicator

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        buildUi()
        ensureAudible()

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            status.text = "Brak zgody na mikrofon"
        }

        speaker = Speaker(this) { ok, problem ->
            if (!ok) {
                status.text = problem ?: "Błąd głosu"
                return@Speaker
            }
            ready = true
            assistant = Assistant(this, speaker)
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                say(Reply("Nie mam zgody na mikrofon. Otwórz aplikację Hania i naciśnij: zezwól na dostęp.", Next.FINISH))
            } else if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                say(Reply("Na tym telefonie nie działa rozpoznawanie mowy. Zainstaluj aplikację Google.", Next.FINISH))
            } else {
                say(Reply("Słucham."))
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Ponowne przytrzymanie klawiszy w trakcie rozmowy: przerwij i słuchaj.
        if (ready) interruptAndListen()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(48, 48, 48, 48)
        }
        fun tv(size: Float, color: Int) = TextView(this).apply {
            textSize = size; setTextColor(color); gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }
        status = tv(40f, Color.YELLOW).apply { text = "Hania" }
        heard = tv(26f, Color.WHITE)
        answer = tv(30f, Color.rgb(140, 220, 255))
        val tip = tv(18f, Color.GRAY).apply { text = "Dotknij ekranu, żeby mówić od nowa" }
        mic = MicIndicator(this)
        root.addView(mic, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (280 * resources.displayMetrics.density).toInt()))
        root.addView(status); root.addView(heard); root.addView(answer); root.addView(tip)
        root.setOnClickListener { if (ready) interruptAndListen() }
        setContentView(root)
    }

    /** Widoczny stan: tło i koło. Zielone = słucham, niebieskie = mówię, szare = myślę. */
    private fun show(state: MicIndicator.State, text: String) {
        mic.state = state
        status.text = text
        root.setBackgroundColor(
            when (state) {
                MicIndicator.State.LISTENING -> Color.rgb(0, 60, 25)
                MicIndicator.State.SPEAKING -> Color.rgb(0, 25, 70)
                else -> Color.BLACK
            }
        )
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) { }
    }

    /** Słabo widząca osoba może mieć ściszone media – podnieś do ~60%, jeśli są bardzo ciche. */
    private fun ensureAudible() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) < max * 4 / 10) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, max * 6 / 10, 0)
        }
    }

    private fun interruptAndListen() {
        speaker.stop()
        recognizer?.cancel()
        listening = false
        handler.removeCallbacksAndMessages(null)
        listen()
    }

    private fun say(reply: Reply) {
        val after = {
            reply.action?.let { a -> try { a() } catch (_: Exception) { } }
            val follow = reply.follow
            when {
                follow != null -> {
                    show(MicIndicator.State.THINKING, "Sprawdzam…")
                    follow { r -> if (!closing && !isFinishing) say(r) }
                }
                reply.next == Next.FINISH -> close()
                else -> handler.postDelayed({ listen() }, 250)
            }
        }
        if (reply.say.isBlank()) { after(); return }
        answer.text = reply.say
        show(MicIndicator.State.SPEAKING, "Mówię…")
        speaker.speak(reply.say) { after() }
    }

    private fun listen() {
        if (closing || isFinishing) return
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(this)
            recognizer = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pl-PL")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pl-PL")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        show(MicIndicator.State.THINKING, "Chwileczkę…")
        listening = true
        r.startListening(intent)
    }

    private fun close() {
        closing = true
        finish()
    }

    // ---------------- RecognitionListener ----------------

    override fun onResults(results: Bundle?) {
        if (!listening) return
        listening = false
        val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        if (list.isEmpty()) { onError(SpeechRecognizer.ERROR_NO_MATCH); return }
        failures = 0
        heard.text = "„${list[0]}”"
        show(MicIndicator.State.THINKING, "Myślę…")
        say(assistant.handle(list))
    }

    override fun onError(error: Int) {
        if (!listening) return
        listening = false
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                failures++
                if (failures >= 2) say(Reply("Kończę. Do usłyszenia.", Next.FINISH))
                else say(Reply("Nie usłyszałam. Powiedz jeszcze raz."))
            }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                recognizer?.destroy(); recognizer = null
                handler.postDelayed({ listen() }, 600)
            }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                say(Reply("Nie mam zgody na mikrofon. Otwórz aplikację Hania i naciśnij: zezwól na dostęp.", Next.FINISH))
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                say(Reply("Brak internetu. Nie mogę rozpoznać mowy.", Next.FINISH))
            else -> say(Reply("Coś poszło nie tak z mikrofonem. Spróbuj jeszcze raz.", Next.FINISH))
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {
        show(MicIndicator.State.LISTENING, "SŁUCHAM – mów teraz")
        buzz()
    }
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) { if (listening) mic.setRms(rmsdB) }
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { show(MicIndicator.State.THINKING, "Myślę…") }
    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        if (::speaker.isInitialized) speaker.shutdown()
        super.onDestroy()
    }
}
