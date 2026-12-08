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
                return Command.SendSms(if (d > i) origAfter(d) else null)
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

        // Godzina, data, bateria
        if (phrase("ktora godzina", "ktora jest", "jaka godzina") || (has("godzina", "godzine") && n.size <= 3)) return Command.Time
        if (phrase("jaki dzis", "jaki dzisiaj", "jaki jest dzis", "jaki jest dzisiaj", "jaka data", "jaka jest data", "ktorego", "dzien tygodnia", "jaki mamy dzien", "jaki dzien") || has("data", "date"))
            return Command.Date
        if (pre("bateri", "akumulator", "naladowan")) return Command.Battery

        // Latarka
        if (pre("latark", "swiatl")) return Command.Flashlight(on = !pre("wylacz", "zgas"))

        // Głos
        if (has("glos", "glosu", "glosem") && pre("zmien", "inny", "inna", "nastepny", "kolejny", "zmiana", "zmieniaj"))
            return Command.ChangeVoice
        if (has("wolniej")) return Command.Slower
        if (has("szybciej")) return Command.Faster
        if (has("glosniej")) return Command.Louder
        if (has("ciszej")) return Command.Quieter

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
