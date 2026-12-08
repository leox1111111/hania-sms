package pl.hania.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandParserTest {

    private fun p(s: String) = CommandParser.parse(s)

    @Test fun readLast() {
        assertEquals(Command.ReadLast(null), p("Hania przeczytaj ostatni SMS"))
        assertEquals(Command.ReadLast(null), p("przeczytaj ostatnią wiadomość"))
        assertEquals(Command.ReadLast("Tomka"), p("Hania, przeczytaj ostatni SMS od Tomka"))
        assertEquals(Command.ReadLast("mamy"), p("co napisała mamy"))
        assertEquals(Command.ReadLast("Kasi"), p("przeczytaj wiadomość od Kasi"))
    }

    @Test fun newAndToday() {
        assertEquals(Command.ReadNew, p("przeczytaj nowe wiadomości"))
        assertEquals(Command.ReadNew, p("nieprzeczytane"))
        assertEquals(Command.CountNew, p("ile mam nowych wiadomości"))
        assertEquals(Command.ReadToday, p("przeczytaj SMS-y z dzisiaj"))
        assertEquals(Command.ReadToday, p("dzisiejsze wiadomości"))
    }

    @Test fun navigation() {
        assertEquals(Command.Next, p("następny"))
        assertEquals(Command.Next, p("Hania dalej"))
        assertEquals(Command.Previous, p("poprzedni"))
        assertEquals(Command.Repeat, p("powtórz"))
        assertEquals(Command.WhoWrote, p("kto do mnie pisał"))
    }

    @Test fun calls() {
        assertEquals(Command.Call("do mamy".removePrefix("do ")), p("zadzwoń do mamy"))
        assertEquals(Command.Call("Tomkiem"), p("połącz z Tomkiem"))
        assertEquals(Command.CallBack, p("oddzwoń"))
        assertEquals(Command.CallBack, p("zadzwoń do niego"))
        assertEquals(Command.Calls, p("kto dzwonił"))
        assertEquals(Command.Calls, p("nieodebrane połączenia"))
    }

    @Test fun sending() {
        assertEquals(Command.Reply("będę za godzinę"), p("odpowiedz że będę za godzinę"))
        assertEquals(Command.Reply(null), p("odpisz"))
        assertEquals(Command.SendSms("Tomka że będę o piątej"), p("napisz do Tomka że będę o piątej"))
        assertEquals(Command.SendSms("mamy"), p("wyślij SMS do mamy"))
        assertEquals(Command.SendSms("Tomka że kupiłam latarkę i potrzebuję pomocy"), p("napisz do Tomka że kupiłam latarkę i potrzebuję pomocy"))
        assertEquals(Command.Reply("dziękuję"), p("odpowiedz dziękuję"))
        assertEquals(Command.Yes, p("wyślij"))
        assertEquals(Command.Yes, p("tak"))
        assertEquals(Command.No, p("nie"))
    }

    @Test fun misc() {
        assertEquals(Command.Time, p("która godzina"))
        assertEquals(Command.Date, p("jaki dziś dzień"))
        assertEquals(Command.Battery, p("ile mam baterii"))
        assertEquals(Command.Flashlight(true), p("włącz latarkę"))
        assertEquals(Command.Flashlight(false), p("wyłącz latarkę"))
        assertEquals(Command.Slower, p("mów wolniej"))
        assertEquals(Command.Louder, p("głośniej"))
        assertEquals(Command.ChangeVoice, p("Hania zmień głos"))
        assertEquals(Command.ChangeVoice, p("następny głos"))
        assertEquals(Command.ReadCode, p("przeczytaj kod"))
        assertEquals(Command.Help, p("co umiesz"))
        assertEquals(Command.Stop, p("dziękuję"))
        assertEquals(Command.Stop, p("Hania koniec"))
        assertEquals(Command.Empty, p("Hania"))
        assertEquals(Command.Unknown, p("ugotuj obiad"))
    }

    @Test fun nameMatching() {
        val names = listOf("Tomek", "Mama", "Kasia Nowak", "Stefan", "InPost", "Marek")
        assertEquals("Tomek", CommandParser.bestMatch("Tomka", names) { it })
        assertEquals("Mama", CommandParser.bestMatch("mamy", names) { it })
        assertEquals("Kasia Nowak", CommandParser.bestMatch("Kasi", names) { it })
        assertEquals("Stefan", CommandParser.bestMatch("Stefana", names) { it })
        assertEquals("InPost", CommandParser.bestMatch("inpostu", names) { it })
        assertEquals("Marek", CommandParser.bestMatch("Marka", names) { it })
        assertNull(CommandParser.bestMatch("Zbyszka", names) { it })
    }
}
