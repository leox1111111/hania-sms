package pl.hania.sms

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.Settings
import org.json.JSONObject
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.CallLog
import android.telephony.SmsManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class Next { LISTEN, FINISH }

/**
 * say – co powiedzieć; action – co zrobić po powiedzeniu;
 * follow – praca w tle (GPS, internet), której wynik zostanie powiedziany jako kolejna odpowiedź.
 */
data class Reply(
    val say: String,
    val next: Next = Next.LISTEN,
    val action: (() -> Unit)? = null,
    val follow: (((Reply) -> Unit) -> Unit)? = null
)

/** Logika rozmowy: zamienia polecenie na odpowiedź głosową i akcję. */
class Assistant(private val act: Activity, private val speaker: Speaker) {

    private val data = PhoneData(act)
    private val prefs = act.getSharedPreferences("hania", Context.MODE_PRIVATE)
    private val pl = Locale("pl", "PL")

    private var list: List<Sms> = emptyList()
    private var idx = -1
    private var lastSay = ""
    private var pending: Pending? = null
    private val main = Handler(Looper.getMainLooper())
    private val locator = Locator(act)

    private enum class Mode { SMS, PLACES }
    private var mode = Mode.SMS
    private var places: List<Place> = emptyList()
    private var placeIdx = -1
    private var placeLabel = ""

    private sealed class Pending {
        data class NeedText(val name: String, val number: String) : Pending()
        data class Confirm(val name: String, val number: String, val text: String, val spoken: String = text) : Pending()
    }

    fun handle(candidates: List<String>): Reply {
        val raw = candidates.firstOrNull().orEmpty()
        val cmd = candidates.asSequence().map { CommandParser.parse(it) }
            .firstOrNull { it !is Command.Unknown } ?: CommandParser.parse(raw)
        val p = pending
        val r = if (p != null) handlePending(p, cmd, raw) else execute(cmd)
        if (cmd !is Command.Repeat) lastSay = r.say
        return r
    }

    // ---------------- potwierdzanie wysyłki ----------------

    private fun handlePending(p: Pending, cmd: Command, raw: String): Reply = when (p) {
        is Pending.NeedText -> when (cmd) {
            Command.Stop, Command.No -> { pending = null; Reply("Dobrze, nie wysyłam.") }
            Command.Empty -> Reply("Co mam napisać do ${p.name}?")
            else -> {
                val text = CommandParser.stripWake(raw)
                pending = Pending.Confirm(p.name, p.number, text)
                Reply(confirmText(p.name, text))
            }
        }
        is Pending.Confirm -> when (cmd) {
            Command.Yes -> { pending = null; send(p.number, p.name, p.text) }
            Command.No, Command.Stop -> { pending = null; Reply("Dobrze, nie wysłałam.") }
            Command.Repeat -> Reply(confirmText(p.name, p.spoken))
            else -> Reply("Powiedz tak, żeby wysłać, albo nie, żeby anulować.")
        }
    }

    private fun confirmText(name: String, text: String) =
        "Wiadomość do $name: $text. Czy wysłać? Powiedz tak albo nie."

    // ---------------- polecenia ----------------

    private fun execute(cmd: Command): Reply = when (cmd) {
        Command.Empty -> Reply("Słucham. Co mam zrobić?")
        Command.Unknown -> Reply("Nie zrozumiałam. Powiedz: pomoc, żeby usłyszeć, co umiem.")
        Command.Help -> Reply(HELP)
        Command.Stop -> Reply("Do usłyszenia.", Next.FINISH)
        Command.Yes, Command.No -> Reply("Nie mam nic do potwierdzenia. Co mam zrobić?")
        Command.Repeat -> Reply(lastSay.ifBlank { "Jeszcze nic nie mówiłam." })

        Command.Time -> Reply("Jest godzina " + SimpleDateFormat("H:mm", pl).format(Date()) + ".")
        Command.Date -> Reply("Dzisiaj jest " + SimpleDateFormat("EEEE, d MMMM yyyy", pl).format(Date()) + " roku.")
        Command.Battery -> battery()
        is Command.Flashlight -> flashlight(cmd.on)

        Command.ChangeVoice -> speaker.nextVoice()?.let { (i, n) ->
            Reply("To jest głos numer $i z $n. Jeśli ten pasuje, zostanie zapamiętany. Powiedz: zmień głos, żeby usłyszeć następny.")
        } ?: Reply("Na tym telefonie jest tylko jeden polski głos. Więcej można pobrać w ustawieniach głosu.")
        Command.Slower -> { speaker.rate = speaker.rate - 0.15f; Reply("Dobrze, mówię wolniej.") }
        Command.Faster -> { speaker.rate = speaker.rate + 0.15f; Reply("Dobrze, mówię szybciej.") }
        Command.Louder -> { volume(AudioManager.ADJUST_RAISE); Reply("Głośniej.") }
        Command.Quieter -> { volume(AudioManager.ADJUST_LOWER); Reply("Ciszej.") }

        is Command.ReadLast -> readLast(cmd.from)
        Command.ReadNew -> readNew()
        Command.CountNew -> countNew()
        Command.ReadToday -> readToday()
        Command.Next -> if (mode == Mode.PLACES) movePlace(+1) else move(+1)
        Command.Previous -> if (mode == Mode.PLACES) movePlace(-1) else move(-1)
        Command.WhoWrote -> whoWrote()
        Command.ReadCode -> readCode()

        Command.Calls -> calls()
        Command.CallBack -> callBack()
        is Command.Call -> call(cmd.who)
        is Command.Reply -> reply(cmd.text)
        is Command.SendSms -> sendSms(cmd.rest)

        Command.WhereAmI -> whereAmI()
        is Command.Find -> find(cmd.what)
        is Command.Navigate -> navigate(cmd.where)
        Command.Direction -> direction()
        is Command.SavePlace -> savePlace(cmd.name)
        is Command.ShareLocation -> shareLocation(cmd.rest)

        is Command.SetAlarm -> setAlarm(cmd)
        is Command.Timer -> timer(cmd.seconds)
        is Command.OpenApp -> openApp(cmd.name)
        Command.LockScreen -> globalAction(ControlService.LOCK, "Blokuję ekran.")
        Command.PowerMenu -> globalAction(ControlService.POWER, "Otwieram menu wyłączania. Wyłącz jest na górze ekranu.")
        Command.Home -> Reply("Ekran główny.", Next.FINISH) {
            act.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        Command.Silent -> ringer(AudioManager.RINGER_MODE_VIBRATE, "Wyciszyłam telefon. Będzie tylko wibrował.")
        Command.SoundOn -> ringer(AudioManager.RINGER_MODE_NORMAL, "Włączyłam dźwięk dzwonka.")
        is Command.Brightness -> brightness(cmd.max)
    }

    // ---------------- SMS ----------------

    private fun needSms(): Reply? =
        if (!data.granted(Manifest.permission.READ_SMS)) Reply(NO_PERMISSION) else null

    private var lastHeard: Long
        get() = prefs.getLong("lastHeard", 0L)
        set(v) = prefs.edit().putLong("lastHeard", v).apply()

    private fun newMessages() = data.inbox(100).filter { !it.read && it.date > lastHeard }

    private fun readLast(from: String?): Reply {
        needSms()?.let { return it }
        if (from == null) {
            list = data.inbox(50)
            if (list.isEmpty()) return Reply("Nie masz żadnych wiadomości.")
            idx = 0
            return Reply(readCurrent(hint = true))
        }
        val senders = senderCandidates()
        val best = CommandParser.bestMatch(from, senders) { it.first }
            ?: return Reply("Nie znalazłam nikogo o imieniu $from.")
        val keys = best.second
        list = data.inbox(400).filter { s -> PhoneData.key(s.address) in keys || s.address.equals(best.first, true) }
        if (list.isEmpty()) return Reply("Nie ma wiadomości od ${best.first}.")
        idx = 0
        return Reply(readCurrent(hint = true))
    }

    /** Kontakty + nadawcy tekstowi (np. InPost, Orange). Para: nazwa -> klucze numerów. */
    private fun senderCandidates(): List<Pair<String, Set<String>>> {
        val fromContacts = data.contacts().map { c -> c.name to c.numbers.map { PhoneData.key(it) }.toSet() }
        val textSenders = data.inbox(200).map { it.address }.filter { it.any { ch -> ch.isLetter() } }
            .distinct().map { it to emptySet<String>() }
        return fromContacts + textSenders
    }

    private fun readNew(): Reply {
        needSms()?.let { return it }
        list = newMessages()
        if (list.isEmpty()) return Reply("Nie ma nowych wiadomości.")
        idx = 0
        val n = list.size
        val intro = if (n == 1) "Masz jedną nową wiadomość. " else "Masz $n ${plural(n, "nową wiadomość", "nowe wiadomości", "nowych wiadomości")}. "
        return Reply(intro + readCurrent(hint = true))
    }

    private fun countNew(): Reply {
        needSms()?.let { return it }
        val n = newMessages().size
        return Reply(
            if (n == 0) "Nie masz nowych wiadomości."
            else if (n == 1) "Masz jedną nową wiadomość. Powiedz: przeczytaj nowe."
            else "Masz $n ${plural(n, "nową wiadomość", "nowe wiadomości", "nowych wiadomości")}. Powiedz: przeczytaj nowe."
        )
    }

    private fun readToday(): Reply {
        needSms()?.let { return it }
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        list = data.inbox(200).filter { it.date >= start }
        if (list.isEmpty()) return Reply("Dzisiaj nie było żadnych wiadomości.")
        idx = 0
        val n = list.size
        val intro = if (n == 1) "Dzisiaj była jedna wiadomość. " else "Dzisiaj było $n ${plural(n, "wiadomość", "wiadomości", "wiadomości")}. "
        return Reply(intro + readCurrent(hint = true))
    }

    private fun move(step: Int): Reply {
        if (list.isEmpty()) return Reply("Najpierw powiedz na przykład: przeczytaj ostatni SMS.")
        val ni = idx + step
        if (ni >= list.size) return Reply("To była ostatnia wiadomość na liście.")
        if (ni < 0) return Reply("To jest najnowsza wiadomość.")
        idx = ni
        return Reply(readCurrent(hint = false))
    }

    private fun readCurrent(hint: Boolean): String {
        mode = Mode.SMS
        val s = list[idx]
        if (s.date > lastHeard) lastHeard = s.date
        val sb = StringBuilder()
        sb.append("Od ").append(data.nameFor(s.address)).append(", ").append(whenSpoken(s.date)).append(". ")
        sb.append(cleanBody(s.body))
        if (hint && list.size > 1) sb.append(". Powiedz: następny, żeby usłyszeć kolejną.")
        return sb.toString()
    }

    private fun whoWrote(): Reply {
        needSms()?.let { return it }
        val recent = data.inbox(30)
        if (recent.isEmpty()) return Reply("Nie masz żadnych wiadomości.")
        val seen = LinkedHashMap<String, Long>()
        for (s in recent) {
            val name = data.nameFor(s.address)
            if (name !in seen) seen[name] = s.date
            if (seen.size == 3) break
        }
        list = recent; idx = 0
        return Reply("Ostatnio pisali: " + seen.entries.joinToString("; ") { "${it.key}, ${whenSpoken(it.value)}" } + ".")
    }

    private fun readCode(): Reply {
        needSms()?.let { return it }
        val re = Regex("(?<!\\d)\\d{4,8}(?!\\d)")
        val s = data.inbox(10).firstOrNull { re.containsMatchIn(it.body) }
            ?: return Reply("Nie znalazłam kodu w ostatnich wiadomościach.")
        val code = re.find(s.body)!!.value.toCharArray().joinToString(", ")
        return Reply("Kod od ${data.nameFor(s.address)}: $code. Powtarzam: $code.")
    }

    // ---------------- telefon ----------------

    private fun calls(): Reply {
        if (!data.granted(Manifest.permission.READ_CALL_LOG)) return Reply(NO_PERMISSION)
        val c = data.recentCalls(3)
        if (c.isEmpty()) return Reply("Nikt ostatnio nie dzwonił.")
        return Reply(c.joinToString(". ") { e ->
            val who = e.cachedName?.takeIf { it.isNotBlank() } ?: data.nameFor(e.number)
            val kind = if (e.type == CallLog.Calls.INCOMING_TYPE) "Odebrane" else "Nieodebrane"
            "$kind od $who, ${whenSpoken(e.date)}"
        } + ".")
    }

    private fun currentOrLatest(): Sms? =
        if (list.isNotEmpty() && idx in list.indices) list[idx] else data.inbox(1).firstOrNull()

    private fun callBack(): Reply {
        needSms()?.let { return it }
        val s = currentOrLatest() ?: return Reply("Nie mam do kogo oddzwonić.")
        val name = data.nameFor(s.address)
        if (!PhoneData.isDialable(s.address)) return Reply("Do nadawcy $name nie da się zadzwonić.")
        return dial(s.address, name)
    }

    private fun call(who: String?): Reply {
        if (who == null) return Reply("Do kogo zadzwonić? Powiedz na przykład: zadzwoń do Tomka.")
        val c = CommandParser.bestMatch(who, data.contacts()) { it.name }
            ?: return Reply(if (data.granted(Manifest.permission.READ_CONTACTS)) "Nie znalazłam kontaktu $who." else NO_PERMISSION)
        return dial(c.numbers.first(), c.name)
    }

    private fun dial(number: String, name: String): Reply {
        if (!data.granted(Manifest.permission.CALL_PHONE)) return Reply(NO_PERMISSION)
        return Reply("Dzwonię do $name.", Next.FINISH) {
            act.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun reply(text: String?): Reply {
        needSms()?.let { return it }
        val s = currentOrLatest() ?: return Reply("Nie ma wiadomości, na którą mogę odpowiedzieć.")
        val name = data.nameFor(s.address)
        if (!PhoneData.isDialable(s.address)) return Reply("Na wiadomość od $name nie da się odpowiedzieć.")
        return askOrConfirm(name, s.address, text)
    }

    private fun sendSms(rest: String?): Reply {
        if (rest == null) return Reply("Do kogo napisać? Powiedz na przykład: napisz do Tomka, że będę o piątej.")
        val words = CommandParser.tokenize(rest)
        if (words.isEmpty()) return Reply("Do kogo napisać?")
        val contacts = data.contacts()
        if (contacts.isEmpty()) return Reply(if (data.granted(Manifest.permission.READ_CONTACTS)) "Nie masz zapisanych kontaktów." else NO_PERMISSION)
        // Imię może mieć 1 albo 2 słowa ("Tomka", "Kasi Nowak"). Reszta to treść.
        val one = CommandParser.bestMatch(words[0].orig, contacts) { it.name }
            ?: return Reply("Nie znalazłam kontaktu ${words[0].orig}.")
        var used = 1
        if (words.size >= 2) {
            val two = CommandParser.bestMatch(words[0].orig + " " + words[1].orig, contacts) { it.name }
            if (two == one && CommandParser.nameScore(words[1].orig, one.name) > 0) used = 2
        }
        val skip = setOf("ze", "o", "tresci", "tresc", "sms", "smsa", "wiadomosc", "piszac", "")
        val text = words.drop(used).dropWhile { it.n in skip }.joinToString(" ") { it.orig }
        return askOrConfirm(one.name, one.numbers.first(), text.ifBlank { null })
    }

    private fun askOrConfirm(name: String, number: String, text: String?): Reply {
        if (!data.granted(Manifest.permission.SEND_SMS)) return Reply(NO_PERMISSION)
        return if (text.isNullOrBlank()) {
            pending = Pending.NeedText(name, number)
            Reply("Co mam napisać do $name?")
        } else {
            pending = Pending.Confirm(name, number, text)
            Reply(confirmText(name, text))
        }
    }

    // ---------------- lokalizacja ----------------

    /** Praca w tle; wynik wraca na wątek główny i zapisuje się jako "ostatnio powiedziane". */
    private fun async(intro: String, work: () -> Reply): Reply = Reply(intro, follow = { done ->
        Thread {
            val r = try { work() } catch (e: Exception) { Reply("Coś poszło nie tak. Sprawdź internet i spróbuj jeszcze raz.") }
            main.post { lastSay = r.say; done(r) }
        }.start()
    })

    private fun locationProblem(): Reply? = when {
        !locator.granted() -> Reply(NO_PERMISSION)
        !locator.enabled() -> Reply("Lokalizacja jest wyłączona. Włącz ją w ustawieniach telefonu.")
        else -> null
    }

    private fun here() = locator.current()

    private fun whereAmI(): Reply {
        locationProblem()?.let { return it }
        return async("Sprawdzam, gdzie jesteś.") {
            val loc = here() ?: return@async Reply(NO_FIX)
            val addr = locator.address(loc.latitude, loc.longitude)
            if (addr == null) Reply("Nie znalazłam adresu. Dokładność około ${loc.accuracy.toInt()} metrów.")
            else Reply("Jesteś przy: $addr.")
        }
    }

    private fun savedPlaces(): JSONObject = try { JSONObject(prefs.getString("places", "{}")!!) } catch (_: Exception) { JSONObject() }

    private fun savedMatch(query: String): Place? {
        val o = savedPlaces()
        val names = o.keys().asSequence().toList()
        val best = CommandParser.bestMatch(query, names) { it } ?: return null
        val p = o.getJSONObject(best)
        return Place(best, p.getDouble("lat"), p.getDouble("lon"), null)
    }

    /** Zapisane miejsce > kategoria (apteka, przystanek…) > nazwa (Biedronka) > adres. */
    private fun resolve(query: String, lat: Double, lon: Double): Pair<String, List<Place>> {
        savedMatch(query)?.let { return it.name to listOf(it) }
        Places.category(query)?.let { (filters, label) ->
            val r = Places.nearby(filters, lat, lon)
            if (r.isNotEmpty()) return label to r
        }
        return "" to Places.byName(query, lat, lon)
    }

    private fun describe(p: Place, lat: Double, lon: Double, heading: Float?, label: String): String {
        val (dist, bearing) = Places.distance(lat, lon, p.lat, p.lon)
        val what = listOf(label, p.name).filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "Miejsce" }
        val where = listOfNotNull(p.address?.takeIf { it.isNotBlank() && it != p.name }).joinToString()
        val dir = heading?.let { Places.relative(bearing, it) + ", " } ?: ""
        return "$what" + (if (where.isNotEmpty()) ", $where" else "") + ". " +
            Places.spokenDistance(dist).replaceFirstChar { it.uppercase() } + ", " + dir + Places.cardinal(bearing) + "."
    }

    private fun find(what: String?): Reply {
        if (what == null) return Reply("Czego szukać? Powiedz na przykład: znajdź najbliższą aptekę.")
        locationProblem()?.let { return it }
        return async("Szukam: $what.") {
            val loc = here() ?: return@async Reply(NO_FIX)
            val (label, found) = resolve(what, loc.latitude, loc.longitude)
            if (found.isEmpty()) return@async Reply("Nie znalazłam w pobliżu: $what.")
            val heading = Compass.azimuth(act)
            main.post { places = found; placeIdx = 0; placeLabel = label; mode = Mode.PLACES }
            val more = if (found.size > 1) " Powiedz: następny, żeby usłyszeć inne, albo prowadź, żeby tam iść." else " Powiedz: prowadź, żeby tam iść."
            Reply("Najbliżej: " + describe(found[0], loc.latitude, loc.longitude, heading, label) + more)
        }
    }

    private fun movePlace(step: Int): Reply {
        val ni = placeIdx + step
        if (ni !in places.indices) return Reply(if (step > 0) "To było ostatnie znalezione miejsce." else "To jest najbliższe miejsce.")
        placeIdx = ni
        val p = places[ni]
        return async("") {
            val loc = here() ?: return@async Reply(NO_FIX)
            Reply(describe(p, loc.latitude, loc.longitude, Compass.azimuth(act), placeLabel))
        }
    }

    private fun direction(): Reply {
        val p = places.getOrNull(placeIdx) ?: return Reply("Najpierw powiedz, czego szukasz. Na przykład: znajdź przystanek.")
        locationProblem()?.let { return it }
        return async("Sprawdzam kierunek. Trzymaj telefon płasko przed sobą.") {
            val loc = here() ?: return@async Reply(NO_FIX)
            val (dist, bearing) = Places.distance(loc.latitude, loc.longitude, p.lat, p.lon)
            if (dist < 25) return@async Reply("Jesteś na miejscu.")
            val heading = Compass.azimuth(act)
            val dir = heading?.let { Places.relative(bearing, it) } ?: Places.cardinal(bearing)
            Reply("Jeszcze ${Places.spokenDistance(dist)}, $dir.")
        }
    }

    private fun navigate(where: String?): Reply {
        locationProblem()?.let { return it }
        if (where == null) {
            val p = places.getOrNull(placeIdx) ?: return Reply("Dokąd mam prowadzić? Powiedz na przykład: prowadź do apteki.")
            return startNavigation(p, placeLabel)
        }
        return async("Szukam drogi do: $where.") {
            val loc = here() ?: return@async Reply(NO_FIX)
            val (label, found) = resolve(where, loc.latitude, loc.longitude)
            val p = found.firstOrNull() ?: return@async Reply("Nie znalazłam: $where.")
            main.post { places = found; placeIdx = 0; placeLabel = label; mode = Mode.PLACES }
            startNavigation(p, label)
        }
    }

    private fun startNavigation(p: Place, label: String): Reply {
        val name = listOf(label, p.name).filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "celu" }
        return Reply("Prowadzę: $name. Otwieram mapy, one powiedzą, gdzie skręcić.", Next.FINISH) {
            val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${p.lat},${p.lon}&mode=w"))
                .setPackage("com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { act.startActivity(nav) } catch (_: Exception) {
                act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode(name)})"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun savePlace(name: String?): Reply {
        locationProblem()?.let { return it }
        val label = name ?: "zapisane miejsce"
        return async("Zapamiętuję to miejsce.") {
            val loc = here() ?: return@async Reply(NO_FIX)
            val o = savedPlaces()
            o.put(label, JSONObject().put("lat", loc.latitude).put("lon", loc.longitude))
            prefs.edit().putString("places", o.toString()).apply()
            Reply("Zapamiętałam to miejsce jako: $label. Potem powiedz: prowadź do $label.")
        }
    }

    private fun shareLocation(rest: String?): Reply {
        if (rest == null) return Reply("Komu wysłać? Powiedz na przykład: wyślij moją lokalizację do Tomka.")
        if (!data.granted(Manifest.permission.SEND_SMS)) return Reply(NO_PERMISSION)
        locationProblem()?.let { return it }
        val c = CommandParser.bestMatch(rest, data.contacts()) { it.name } ?: return Reply("Nie znalazłam kontaktu $rest.")
        return async("Sprawdzam, gdzie jesteś.") {
            val loc = here() ?: return@async Reply(NO_FIX)
            val addr = locator.address(loc.latitude, loc.longitude)
            val link = "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
            val text = "Jestem tutaj: " + (addr?.let { "$it. " } ?: "") + link
            val spoken = "moje położenie" + (addr?.let { ", $it" } ?: "")
            main.post { pending = Pending.Confirm(c.name, c.numbers.first(), text, spoken) }
            Reply(confirmText(c.name, spoken))
        }
    }

    // ---------------- sterowanie telefonem ----------------

    private fun setAlarm(a: Command.SetAlarm): Reply {
        val (h, m) = when {
            a.inMinutes != null -> Calendar.getInstance().apply { add(Calendar.MINUTE, a.inMinutes) }
                .let { it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE) }
            a.hour != null -> a.hour to a.minute
            else -> return Reply("Na którą godzinę? Powiedz na przykład: ustaw budzik na siódmą.")
        }
        val time = String.format(Locale.ROOT, "%d:%02d", h, m)
        return Reply("Ustawiłam budzik na $time.") {
            act.startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "Hania").putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun timer(seconds: Int?): Reply {
        if (seconds == null || seconds <= 0) return Reply("Na ile? Powiedz na przykład: minutnik na 10 minut.")
        val spoken = when {
            seconds % 3600 == 0 -> "${seconds / 3600} ${plural(seconds / 3600, "godzinę", "godziny", "godzin")}"
            seconds % 60 == 0 -> "${seconds / 60} ${plural(seconds / 60, "minutę", "minuty", "minut")}"
            else -> "$seconds ${plural(seconds, "sekundę", "sekundy", "sekund")}"
        }
        return Reply("Minutnik na $spoken.") {
            act.startActivity(Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_MESSAGE, "Hania")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun openApp(name: String?): Reply {
        if (name == null) return Reply("Którą aplikację otworzyć?")
        val pm = act.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .filter { it.second != act.packageName }
        val best = CommandParser.bestMatch(name, apps) { it.first } ?: return Reply("Nie znalazłam aplikacji $name.")
        val launch = pm.getLaunchIntentForPackage(best.second) ?: return Reply("Nie da się otworzyć ${best.first}.")
        return Reply("Otwieram ${best.first}.", Next.FINISH) { act.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun globalAction(action: Int, say: String): Reply {
        val svc = ControlService.instance
            ?: return Reply("Do tego potrzebuję włączonego sterowania telefonem. Otwórz aplikację Hania i naciśnij: sterowanie telefonem.")
        return Reply(say, Next.FINISH) { svc.run(action) }
    }

    private fun ringer(mode: Int, say: String): Reply = try {
        (act.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode = mode
        Reply(say)
    } catch (e: Exception) {
        Reply("Nie mogę zmienić dźwięku, bo włączony jest tryb nie przeszkadzać.")
    }

    private fun brightness(max: Boolean): Reply {
        if (!Settings.System.canWrite(act)) return Reply("Najpierw zezwól na zmianę jasności. Otwórz aplikację Hania i naciśnij: pełna jasność ekranu.")
        ScreenBrightness.setAlwaysMax(act, max)
        return Reply(if (max) "Ekran na pełnej jasności. Tak zostanie." else "Przyciemniłam ekran.")
    }

    private fun send(number: String, name: String, text: String): Reply = try {
        @Suppress("DEPRECATION")
        val sm: SmsManager = if (android.os.Build.VERSION.SDK_INT >= 31) act.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
        val parts = sm.divideMessage(text)
        sm.sendMultipartTextMessage(number, null, parts, null, null)
        Reply("Wysłałam wiadomość do $name.")
    } catch (e: Exception) {
        Reply("Nie udało się wysłać wiadomości.")
    }

    // ---------------- inne ----------------

    private fun battery(): Reply {
        val bm = act.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = bm.isCharging
        return Reply("Bateria jest naładowana w $pct procentach." + if (charging) " Telefon się ładuje." else "")
    }

    private fun flashlight(on: Boolean): Reply = try {
        val cm = act.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        cm.setTorchMode(id, on)
        Reply(if (on) "Włączyłam latarkę." else "Wyłączyłam latarkę.")
    } catch (e: Exception) {
        Reply("Nie udało się obsłużyć latarki.")
    }

    private fun volume(dir: Int) {
        val am = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        repeat(2) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0) }
    }

    private fun whenSpoken(t: Long): String {
        val now = Calendar.getInstance()
        val c = Calendar.getInstance().apply { timeInMillis = t }
        val hm = SimpleDateFormat("H:mm", pl).format(Date(t))
        val dayDiff = daysBetween(c, now)
        return when {
            dayDiff == 0 -> "dzisiaj o $hm"
            dayDiff == 1 -> "wczoraj o $hm"
            dayDiff in 2..6 -> SimpleDateFormat("EEEE", pl).format(Date(t)) + " o $hm"
            else -> SimpleDateFormat("d MMMM", pl).format(Date(t)) + " o $hm"
        }
    }

    private fun daysBetween(a: Calendar, b: Calendar): Int {
        fun start(c: Calendar) = (c.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return ((start(b) - start(a)) / 86_400_000L).toInt()
    }

    private fun cleanBody(body: String): String =
        body.replace(Regex("https?://\\S+|www\\.\\S+"), " link ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "Wiadomość bez treści" }

    private fun plural(n: Int, one: String, few: String, many: String): String = when {
        n == 1 -> one
        n % 10 in 2..4 && n % 100 !in 12..14 -> few
        else -> many
    }

    companion object {
        const val NO_FIX = "Nie mogę ustalić, gdzie jesteś. Wyjdź bliżej okna albo na zewnątrz i spróbuj jeszcze raz."
        const val NO_PERMISSION = "Brakuje mi zgody na to. Otwórz aplikację Hania i naciśnij przycisk: zezwól na dostęp."
        val HELP = listOf(
            "Oto co umiem.",
            "Przeczytaj ostatni SMS. Przeczytaj SMS od Tomka. Przeczytaj nowe. Ile mam nowych wiadomości. Przeczytaj dzisiejsze.",
            "Następny, poprzedni, powtórz. Kto do mnie pisał. Przeczytaj kod.",
            "Odpowiedz, że będę o piątej. Napisz do Tomka, że dojechałam. Oddzwoń. Zadzwoń do Tomka. Kto dzwonił.",
            "Gdzie jestem. Znajdź najbliższą aptekę, sklep albo przystanek. Prowadź do apteki. W którą stronę. Zapamiętaj to miejsce jako dom. Prowadź do domu. Wyślij moją lokalizację do Tomka.",
            "Ustaw budzik na siódmą. Minutnik na 10 minut. Otwórz WhatsApp. Zablokuj ekran. Wyłącz telefon. Wycisz telefon. Włącz dźwięk. Rozjaśnij ekran.",
            "Która godzina. Jaki dziś dzień. Ile baterii. Włącz latarkę. Wyłącz latarkę.",
            "Mów wolniej, mów szybciej, podgłoś, ścisz, zmień głos.",
            "Na koniec powiedz: koniec, albo dziękuję."
        ).joinToString(" ")
    }
}
