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

    @Test fun location() {
        assertEquals(Command.WhereAmI, p("Hania gdzie jestem"))
        assertEquals(Command.Find("aptekę"), p("znajdź najbliższą aptekę"))
        assertEquals(Command.Find("przystanek"), p("gdzie jest najbliższy przystanek"))
        assertEquals(Command.Find("Biedronka"), p("czy jest gdzieś w pobliżu Biedronka".replace("czy jest gdzieś ", "")))
        assertEquals(Command.Navigate("domu"), p("prowadź do domu"))
        assertEquals(Command.Navigate(null), p("prowadź"))
        assertEquals(Command.Navigate("apteki"), p("jak dojść do apteki"))
        assertEquals(Command.Direction, p("w którą stronę"))
        assertEquals(Command.SavePlace("dom"), p("zapamiętaj to miejsce jako dom"))
        assertEquals(Command.ShareLocation("Tomka"), p("wyślij moją lokalizację do Tomka"))
    }

    @Test fun phoneControl() {
        assertEquals(Command.SetAlarm(7, 30, null), p("ustaw budzik na 7:30"))
        assertEquals(Command.SetAlarm(7, 0, null), p("ustaw budzik na siódmą"))
        assertEquals(Command.SetAlarm(6, 45, null), p("obudź mnie o szóstej czterdzieści pięć"))
        assertEquals(Command.SetAlarm(20, 0, null), p("budzik na ósmą wieczorem"))
        assertEquals(Command.SetAlarm(21, 15, null), p("budzik na dwudziestą pierwszą piętnaście"))
        assertEquals(Command.SetAlarm(null, 0, 20), p("ustaw alarm za 20 minut"))
        assertEquals(Command.Timer(600), p("ustaw minutnik na 10 minut"))
        assertEquals(Command.Timer(900), p("minutnik na kwadrans"))
        assertEquals(Command.Timer(1800), p("odliczaj pół godziny"))
        assertEquals(Command.OpenApp("WhatsApp"), p("otwórz WhatsApp"))
        assertEquals(Command.OpenApp("aparat"), p("uruchom aparat"))
        assertEquals(Command.LockScreen, p("zablokuj ekran"))
        assertEquals(Command.PowerMenu, p("wyłącz telefon"))
        assertEquals(Command.Louder, p("podgłoś"))
        assertEquals(Command.Quieter, p("ścisz"))
        assertEquals(Command.Silent, p("wycisz telefon"))
        assertEquals(Command.SoundOn, p("włącz dźwięk"))
        assertEquals(Command.Brightness(true), p("rozjaśnij ekran"))
        assertEquals(Command.Brightness(false), p("ciemniej"))
        assertEquals(Command.Flashlight(true), p("włącz latarkę"))
        assertEquals(Command.Home, p("ekran główny"))
    }
}
