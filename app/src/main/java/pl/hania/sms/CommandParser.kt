package pl.hania.sms

/** Polecenie rozpoznane z wypowiedzi. Parser nie zna kontaktów – zwraca surową frazę. */
sealed class Command {
    object Empty : Command()
    object Unknown : Command()
    object Help : Command()
    object Stop : Command()
    object Yes : Command()
    object No : Command()
    object Repeat : Command()
    object Time : Command()
    object Date : Command()
    object Battery : Command()
    data class Flashlight(val on: Boolean) : Command()
    object ChangeVoice : Command()
    object Slower : Command()
    object Faster : Command()
    object Louder : Command()
    object Quieter : Command()
    data class ReadLast(val from: String?) : Command()
    object ReadNew : Command()
    object CountNew : Command()
    object ReadToday : Command()
    object Next : Command()
    object Previous : Command()
    object WhoWrote : Command()
    object ReadCode : Command()
    object Calls : Command()
    object CallBack : Command()
    data class Call(val who: String?) : Command()
    data class Reply(val text: String?) : Command()
    /** rest = wszystko po "do": kontakt + ewentualnie treść. */
    data class SendSms(val rest: String?) : Command()

    // Lokalizacja
    object WhereAmI : Command()
    data class Find(val what: String?) : Command()
    data class Navigate(val where: String?) : Command()
    object Direction : Command()
    data class SavePlace(val name: String?) : Command()
    data class ShareLocation(val rest: String?) : Command()

    // Sterowanie telefonem
    /** Godzina budzika albo "za ile minut". */
    data class SetAlarm(val hour: Int?, val minute: Int, val inMinutes: Int?) : Command()
    data class Timer(val seconds: Int?) : Command()
    data class OpenApp(val name: String?) : Command()
    object LockScreen : Command()
    object PowerMenu : Command()
    object Home : Command()
    object Silent : Command()
    object SoundOn : Command()
    data class Brightness(val max: Boolean) : Command()
}

data class Token(val n: String, val orig: String)

object CommandParser {

    private val WAKE = setOf("hania", "haniu", "hanka", "hanko", "hani", "hanna", "ania", "aniu")
    private val SMS_WORDS = setOf(
        "sms", "smsa", "smsy", "smsow", "smsie", "esemes", "esemesa", "esemesy", "esemesow",
        "wiadomosc", "wiadomosci", "wiadomosca", "ostatni", "ostatnia", "ostatnie", "ostatnio",
        "mi", "do", "mnie", "przyszla", "przyszedl", "przeczytaj", "jaki", "jaka", "ten", "ta"
    )
    private val YES = setOf("tak", "wyslij", "potwierdzam", "zgadza", "jasne", "ok", "okej", "dobrze", "pewnie")
    private val NO = setOf("nie", "anuluj", "odwolaj", "rezygnuje")

    fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s.lowercase()) {
            sb.append(
                when (c) {
                    'ą' -> 'a'; 'ć' -> 'c'; 'ę' -> 'e'; 'ł' -> 'l'; 'ń' -> 'n'
                    'ó' -> 'o'; 'ś' -> 's'; 'ź' -> 'z'; 'ż' -> 'z'
                    else -> if (c.isLetterOrDigit()) c else ' '
                }
            )
        }
        return sb.toString()
    }

    fun tokenize(text: String): List<Token> =
        text.split(Regex("\\s+"))
            .map { it.trim(',', '.', '!', '?', ':', ';', '"', '„', '”', '\'') }
            .filter { it.isNotEmpty() }
            .mapNotNull { o ->
                val n = normalize(o).replace(" ", "")
                if (n.isEmpty() && o != ":") null else Token(n, o)
            }

    /** Usuwa "Hania" z początku i zwraca oryginalny tekst. */
    fun stripWake(text: String): String {
        var t = tokenize(text)
        while (t.isNotEmpty() && t[0].n in WAKE) t = t.drop(1)
        return t.joinToString(" ") { it.orig }
    }

    fun parse(text: String): Command {
        var t = tokenize(text)
        while (t.isNotEmpty() && t[0].n in WAKE) t = t.drop(1)
        if (t.isEmpty()) return Command.Empty
        val n = t.map { it.n }
        val joined = " " + n.joinToString(" ") + " "

        fun has(vararg w: String) = w.any { it in n }
        fun pre(vararg p: String) = n.any { tok -> p.any { tok.startsWith(it) } }
        fun phrase(vararg p: String) = p.any { joined.contains(" $it ") || joined.contains(" $it") }
        fun idx(pred: (String) -> Boolean) = n.indexOfFirst(pred)
        fun origAfter(i: Int, skip: Set<String> = emptySet()): String? {
            if (i < 0) return null
            val rest = t.drop(i + 1).dropWhile { it.n in skip }
            return rest.joinToString(" ") { it.orig }.ifBlank { null }
        }

        // Treść wiadomości może zawierać dowolne słowa, więc wysyłanie sprawdzamy najpierw.
        if (n.size == 1 && n[0].startsWith("wysl")) return Command.Yes
        run {
            val i = idx { it.startsWith("odpowiedz") || it.startsWith("odpisz") }
            if (i >= 0) return Command.Reply(origAfter(i, setOf("mu", "jej", "im", "ze", "na", "to", "tej", "temu", "osobie")))
        }
        run {
            val i = idx { it.startsWith("wysl") || it == "napisz" }
            if (i >= 0) {
                val d = n.indexOf("do")
                val rest = if (d > i) origAfter(d) else null
                if (pre("lokalizac", "lokacj", "polozeni") || phrase("gdzie jestem", "gdzie jestes"))
                    return Command.ShareLocation(rest)
                return Command.SendSms(rest)
            }
        }

        // Koniec
        if (n.size <= 4 && has("koniec", "stop", "zakoncz", "wyjdz", "pa", "dosc", "zamknij", "dziekuje", "dzieki", "wystarczy", "starczy")
            && !pre("przeczyt", "czyt", "zadzwon", "wysl", "napisz")
        ) return Command.Stop

        // Tak / Nie (krótkie odpowiedzi)
        if (n.size <= 3 && n[0] in YES && !has("do")) return Command.Yes
        if (n.size <= 3 && n[0] in NO) return Command.No

        // Pomoc
        if (has("pomoc", "pomocy", "pomoz") || phrase("co umiesz", "jakie komendy", "jakie polecenia", "co moge powiedziec", "co potrafisz"))
            return Command.Help

        // Budzik i minutnik (przed "godzina", bo "budzik na godzinę 7")
        if (pre("budzik", "alarm") || phrase("obudz mnie", "obudz")) {
            val raw = t.joinToString(" ") { it.orig }
            return parseAlarm(n, raw)
        }
        if (pre("minutnik", "stoper", "timer", "odlicz"))
            return Command.Timer(parseDuration(n))

        // Lokalizacja
        if (phrase("gdzie jestem", "gdzie teraz jestem", "jaki to adres", "jaki jest adres", "jaki tu jest adres", "na jakiej ulicy", "jaka to ulica", "jaka ulica", "moja lokalizacja", "moje polozenie"))
            return Command.WhereAmI
        if (pre("zapamietaj", "zapisz") && pre("miejsc", "tu", "tutaj", "adres", "lokalizac")) {
            val j = n.indexOf("jako")
            val name = if (j >= 0) origAfter(j) else if (has("dom")) "dom" else null
            return Command.SavePlace(name)
        }
        if (phrase("w ktora strone", "w jaka strone", "ktoredy", "jaki kierunek", "gdzie mam isc", "dokad mam isc") || has("kierunek"))
            return Command.Direction
        run {
            val i = idx { it.startsWith("prowadz") || it.startsWith("zaprowadz") || it.startsWith("doprowadz") || it.startsWith("nawiguj") || it.startsWith("nawigacj") }
            if (i >= 0) return Command.Navigate(placePhrase(t.drop(i + 1)))
            if (phrase("jak dojsc", "jak dojde", "jak trafic", "jak sie dostac", "chce isc", "chce dojsc", "chce pojsc"))
                return Command.Navigate(placePhrase(t))
        }
        if (pre("znajdz", "szukaj", "wyszukaj", "poszukaj", "najbliz") || phrase("gdzie jest", "gdzie sa", "gdzie znajde", "jak daleko", "w poblizu", "w okolicy", "niedaleko"))
            return Command.Find(placePhrase(t))

        // Godzina, data, bateria
        if (phrase("ktora godzina", "ktora jest", "jaka godzina") || (has("godzina", "godzine") && n.size <= 3)) return Command.Time
        if (phrase("jaki dzis", "jaki dzisiaj", "jaki jest dzis", "jaki jest dzisiaj", "jaka data", "jaka jest data", "ktorego", "dzien tygodnia", "jaki mamy dzien", "jaki dzien") || has("data", "date"))
            return Command.Date
        if (pre("bateri", "akumulator", "naladowan")) return Command.Battery

        // Latarka
        if (pre("latark", "swiatl")) return Command.Flashlight(on = !pre("wylacz", "zgas"))

        // Jasność ekranu
        if (pre("jasn", "rozjasn") || phrase("ekran na maksa", "jasny ekran")) return Command.Brightness(max = !pre("przyciemn"))
        if (has("ciemniej") || pre("przyciemn", "sciemn")) return Command.Brightness(max = false)

        // Dźwięk telefonu
        if (phrase("wlacz dzwiek", "wylacz wyciszenie", "glosny tryb", "tryb normalny", "odcisz")) return Command.SoundOn
        if (pre("wycisz") || phrase("tryb cichy", "wylacz dzwiek", "bez dzwieku")) return Command.Silent

        // Głos
        if (has("glos", "glosu", "glosem") && pre("zmien", "inny", "inna", "nastepny", "kolejny", "zmiana", "zmieniaj"))
            return Command.ChangeVoice
        if (has("wolniej")) return Command.Slower
        if (has("szybciej")) return Command.Faster
        if (has("glosniej") || pre("podglos", "poglosn")) return Command.Louder
        if (has("ciszej") || pre("scisz", "przycisz")) return Command.Quieter

        // Ekran i zasilanie
        if (pre("zablokuj") || phrase("blokada ekranu", "zgas ekran", "wylacz ekran")) return Command.LockScreen
        if (phrase("wylacz telefon", "wylacz komorke", "wylacz sie", "zrestartuj", "uruchom ponownie", "restart")) return Command.PowerMenu
        if (phrase("ekran glowny", "pulpit", "wroc do poczatku", "strona glowna")) return Command.Home

        if (pre("powtorz") || phrase("jeszcze raz")) return Command.Repeat

        // Połączenia
        if (pre("nieodebran", "polaczen") || phrase("kto dzwonil", "kto do mnie dzwonil", "kto dzwonila"))
            return Command.Calls
        if (pre("oddzwon") || (pre("zadzwon") && has("niego", "niej", "nadawcy", "nadawca", "tej", "tego")))
            return Command.CallBack
        run {
            val i = idx { it.startsWith("zadzwon") || it == "polacz" || it == "dzwon" }
            if (i >= 0) return Command.Call(origAfter(i, setOf("do", "z", "ze")))
        }

        run {
            val i = idx { it.startsWith("otworz") || it.startsWith("uruchom") || it == "odpal" || it == "wlacz" || it == "pokaz" }
            if (i >= 0) return Command.OpenApp(t.drop(i + 1).filter { it.n !in setOf("aplikacje", "aplikacja", "aplikacji", "program", "mi") }
                .joinToString(" ") { it.orig }.ifBlank { null })
        }

        if (pre("kod")) return Command.ReadCode

        if (has("ile") && (pre("wiadomo", "sms", "esemes") || has("nowych", "nowe")))
            return Command.CountNew

        if (phrase("kto pisal", "kto napisal", "kto pisala", "kto napisala", "od kogo", "kto przyslal", "kto wyslal", "kto do mnie pisal"))
            return Command.WhoWrote

        if (has("nastepny", "nastepna", "nastepne", "nastepnego", "kolejny", "kolejna", "kolejne", "dalej", "starszy", "starsza", "wczesniejszy", "wczesniejsza"))
            return Command.Next
        if (has("poprzedni", "poprzednia", "poprzednie", "nowszy", "nowsza", "wstecz", "cofnij"))
            return Command.Previous

        val smsContext = pre("przeczyt", "czyt", "sms", "esemes", "wiadomo", "ostatni", "napisal", "pisal", "przyslal")

        if (pre("dzisiejs") || (smsContext && has("dzisiaj", "dzis")))
            return Command.ReadToday

        if (pre("nieprzeczyt") || (smsContext && has("nowe", "nowych", "nowa", "nowy", "nowej")))
            return Command.ReadNew

        if (smsContext) {
            var from: String? = null
            val od = n.indexOf("od")
            if (od >= 0) {
                from = t.drop(od + 1).filter { it.n !in SMS_WORDS }.joinToString(" ") { it.orig }.ifBlank { null }
            } else {
                val v = idx { it.startsWith("napisal") || it.startsWith("pisal") || it.startsWith("przyslal") || it.startsWith("wyslal") }
                if (v >= 0) from = t.drop(v + 1).filter { it.n !in SMS_WORDS }.joinToString(" ") { it.orig }.ifBlank { null }
            }
            return Command.ReadLast(from)
        }

        return Command.Unknown
    }

    // ---------- miejsca ----------

    private val PLACE_FILLER = setOf(
        "gdzie", "jest", "sa", "znajdz", "szukaj", "wyszukaj", "poszukaj", "mi", "mnie", "jak", "daleko", "do", "w", "we", "na",
        "poblizu", "okolicy", "niedaleko", "tu", "tutaj", "jakas", "jakis", "jakies", "jakiegos", "jakiejs", "dojsc", "dojde", "trafic",
        "sie", "dostac", "chce", "isc", "pojsc", "stad", "od", "znajde", "mnie", "tam", "prosze", "moge", "ktora", "ktory"
    )

    private fun placePhrase(tokens: List<Token>): String? =
        tokens.filter { it.n !in PLACE_FILLER && !it.n.startsWith("najbliz") && !it.n.startsWith("prowadz") && !it.n.startsWith("zaprowadz") && !it.n.startsWith("nawig") }
            .joinToString(" ") { it.orig }.ifBlank { null }

    // ---------- liczby i czas ----------

    private val UNITS = mapOf(
        "zero" to 0, "jeden" to 1, "jedna" to 1, "jedno" to 1, "dwa" to 2, "dwie" to 2, "trzy" to 3, "cztery" to 4, "piec" to 5,
        "szesc" to 6, "siedem" to 7, "osiem" to 8, "dziewiec" to 9, "dziesiec" to 10, "jedenascie" to 11, "dwanascie" to 12,
        "trzynascie" to 13, "czternascie" to 14, "pietnascie" to 15, "szesnascie" to 16, "siedemnascie" to 17,
        "osiemnascie" to 18, "dziewietnascie" to 19
    )
    private val TENS = mapOf("dwadziescia" to 20, "trzydziesci" to 30, "czterdziesci" to 40, "piecdziesiat" to 50)
    private val HOURS_BASE = mapOf(
        "pierwsza" to 1, "druga" to 2, "trzecia" to 3, "czwarta" to 4, "piata" to 5, "szosta" to 6, "siodma" to 7,
        "osma" to 8, "dziewiata" to 9, "dziesiata" to 10, "jedenasta" to 11, "dwunasta" to 12, "trzynasta" to 13,
        "czternasta" to 14, "pietnasta" to 15, "szesnasta" to 16, "siedemnasta" to 17, "osiemnasta" to 18,
        "dziewietnasta" to 19, "dwudziesta" to 20, "polnoc" to 0, "poludnie" to 12
    )
    /** Też formy "o szóstej", "o drugiej". */
    private val HOURS: Map<String, Int> = HOURS_BASE + HOURS_BASE.filterKeys { it.endsWith("a") && it != "druga" }
        .mapKeys { it.key.dropLast(1) + "ej" } + mapOf("drugiej" to 2, "polnocy" to 0, "poludniu" to 12)

    /** Liczba na pozycji i (cyfry albo słowa). Zwraca (wartość, ile tokenów zużyto). */
    private fun numberAt(n: List<String>, i: Int): Pair<Int, Int>? {
        if (i !in n.indices) return null
        n[i].toIntOrNull()?.let { return it to 1 }
        TENS[n[i]]?.let { tens ->
            val u = n.getOrNull(i + 1)?.let { UNITS[it] }
            return if (u != null && u in 1..9) (tens + u) to 2 else tens to 1
        }
        UNITS[n[i]]?.let { return it to 1 }
        return null
    }

    private fun hourAt(n: List<String>, i: Int): Pair<Int, Int>? {
        if (i !in n.indices) return null
        HOURS[n[i]]?.let { h ->
            if (h == 20) {
                val u = n.getOrNull(i + 1)?.let { HOURS[it] }
                if (u != null && u in 1..3) return (20 + u) to 2
            }
            return h to 1
        }
        return numberAt(n, i)?.takeIf { it.first in 0..23 }
    }

    fun parseAlarm(n: List<String>, raw: String): Command {
        // "za 20 minut", "za godzinę", "za pół godziny"
        val za = n.indexOf("za")
        if (za >= 0) {
            parseDuration(n.drop(za + 1))?.let { return Command.SetAlarm(null, 0, it / 60) }
        }
        var hour: Int? = null
        var minute = 0
        Regex("(\\d{1,2})[:.](\\d{2})").find(raw)?.let {
            hour = it.groupValues[1].toInt(); minute = it.groupValues[2].toInt()
        }
        if (hour == null) {
            val start = n.indexOfFirst { it == "na" || it == "o" || it == "godzine" || it == "godzina" }
            val from = if (start >= 0) start + 1 else 0
            for (i in from until n.size) {
                val h = hourAt(n, i) ?: continue
                hour = h.first
                numberAt(n, i + h.second)?.let { m -> if (m.first in 0..59) minute = m.first }
                break
            }
        }
        val h = hour ?: return Command.SetAlarm(null, 0, null)
        var hh = h
        if (hh < 12 && (n.contains("wieczorem") || n.contains("wieczor") || (n.contains("po") && n.contains("poludniu")))) hh += 12
        if (hh == 12 && n.contains("w") && n.contains("nocy")) hh = 0
        return Command.SetAlarm(hh.coerceIn(0, 23), minute.coerceIn(0, 59), null)
    }

    /** "10 minut", "pół godziny", "kwadrans", "półtorej godziny", "30 sekund" -> sekundy. */
    fun parseDuration(n: List<String>): Int? {
        if (n.any { it.startsWith("kwadrans") }) return 15 * 60
        if (n.contains("poltorej")) return 90 * 60
        if (n.contains("pol") && n.any { it.startsWith("godzin") }) return 30 * 60
        if (n.contains("pol") && n.any { it.startsWith("minut") }) return 30
        for (i in n.indices) {
            val num = numberAt(n, i) ?: continue
            val unit = n.getOrNull(i + num.second) ?: continue
            return when {
                unit.startsWith("sekund") -> num.first
                unit.startsWith("minut") -> num.first * 60
                unit.startsWith("godzin") -> num.first * 3600
                else -> continue
            }
        }
        if (n.any { it == "godzine" || it == "godzina" }) return 3600
        if (n.any { it == "minute" || it == "minuta" }) return 60
        return null
    }

    // ---------- dopasowanie imion z odmianą (Tomka -> Tomek, mamy -> Mama) ----------

    private fun commonPrefix(a: String, b: String): Int {
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        return i
    }

    private fun lev(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]; dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }

    /** Wynik dopasowania jednego słowa wypowiedzi do jednego słowa nazwy. 0 = brak. */
    fun wordScore(spoken: String, name: String): Int {
        if (spoken.isEmpty() || name.isEmpty()) return 0
        if (spoken == name) return 100
        val cp = commonPrefix(spoken, name)
        val minLen = minOf(spoken.length, name.length)
        val required = when {
            minLen <= 3 -> 2
            minLen <= 5 -> 3
            else -> minLen - 2
        }
        if (cp < required) return 0
        return cp * 10 - lev(spoken, name)
    }

    /** Wynik dopasowania całej frazy (np. "Tomka Kowalskiego") do nazwy kontaktu. */
    fun nameScore(phrase: String, name: String): Int {
        val p = normalize(phrase).split(' ').filter { it.isNotEmpty() }
        val w = normalize(name).split(' ').filter { it.isNotEmpty() }
        if (p.isEmpty() || w.isEmpty()) return 0
        var total = 0
        for (s in p) total += w.maxOf { wordScore(s, it) }
        return total
    }

    fun <T> bestMatch(phrase: String, items: List<T>, nameOf: (T) -> String): T? =
        items.map { it to nameScore(phrase, nameOf(it)) }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
}
