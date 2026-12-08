# Hania – głosowa asystentka SMS

Aplikacja na Androida (testowana pod Samsung Galaxy A33) dla osoby słabo widzącej. Czyta SMS-y na głos, odpowiada na nie, dzwoni i mówi, która godzina. Obsługuje się ją głosem.

## Jak zawołać Hanię

- przytrzymaj jednocześnie **GŁOŚNIEJ + CISZEJ przez 2 sekundy** (telefon zawibruje),
- albo naciśnij żółty przycisk **MÓW DO HANI** w aplikacji.

Słowo „Hania” na początku polecenia jest opcjonalne. Rozmowa trwa, dopóki nie powiesz „koniec” albo dwa razy z rzędu nic nie powiesz.

## Polecenia

| Polecenie | Co robi |
|---|---|
| Przeczytaj ostatni SMS | czyta najnowszą wiadomość |
| Przeczytaj SMS od Tomka / Co napisała mama | ostatnia wiadomość od tej osoby (rozumie odmianę: Tomka, mamy, Kasi) |
| Przeczytaj nowe | czyta wiadomości, których Hania jeszcze nie czytała |
| Ile mam nowych wiadomości | podaje liczbę |
| Przeczytaj dzisiejsze | wiadomości z dzisiaj |
| Następny / Poprzedni | przechodzi po liście |
| Powtórz | powtarza ostatnią odpowiedź |
| Kto do mnie pisał | 3 ostatnich nadawców |
| Przeczytaj kod | znajduje kod (4–8 cyfr) i czyta go cyfra po cyfrze, dwa razy |
| Odpowiedz, że będę o piątej | odpowiedź na czytany SMS, z potwierdzeniem „tak/nie” |
| Napisz do Tomka, że dojechałam | nowy SMS, z potwierdzeniem |
| Oddzwoń | dzwoni do nadawcy czytanej wiadomości |
| Zadzwoń do Tomka | dzwoni do kontaktu |
| Kto dzwonił | 3 ostatnie połączenia przychodzące i nieodebrane |
| Która godzina / Jaki dziś dzień | czas i data |
| Ile baterii | stan baterii |
| Włącz latarkę / Wyłącz latarkę | latarka |
| Mów wolniej / szybciej / głośniej / ciszej | ustawienia mowy (zapamiętywane) |
| Zmień głos | przełącza na kolejny polski głos i go zapamiętuje |
| Pomoc | lista poleceń |
| Koniec / Dziękuję | kończy rozmowę |

Przed wysłaniem SMS-a Hania zawsze czyta treść i pyta „Czy wysłać?”.

## Instalacja na telefonie

1. Na telefonie otwórz: https://github.com/leox1111111/hania-sms/releases/download/latest/hania.apk
2. Zezwól przeglądarce na instalowanie aplikacji z nieznanych źródeł i zainstaluj.
3. Otwórz **Hania** → **1. Zezwól na dostęp** → zaakceptuj wszystkie zgody.
4. **2. Włącz klawisze głośności** → Zainstalowane aplikacje → *Hania – klawisze głośności* → włącz.
   - Jeśli przełącznik jest szary („ustawienie ograniczone”): naciśnij w aplikacji **Jeśli przełącznik jest zablokowany** → menu ⋮ w prawym górnym rogu → **Zezwól na ograniczone ustawienia**, potem wróć do kroku 4.
5. **3. Ustawienia głosu** → silnik: **Usługi mowy Google**, język polski, pobierz polski głos (działa wtedy bez internetu).

Nowe wersje instalują się na starą (ten sam link), bez utraty ustawień.

## Ograniczenia

- Klawisze głośności działają przy **włączonym ekranie**, także na ekranie blokady. Przy wygaszonym ekranie Android nie przekazuje klawiszy do aplikacji – najpierw trzeba wybudzić telefon.
- Nie ma ciągłego nasłuchiwania na słowo „Hania” (zużywałoby baterię, a Samsung i tak usypia takie aplikacje).
- Rozpoznawanie mowy używa usługi Google w telefonie – zwykle potrzebuje internetu.
- Hania nie oznacza SMS-ów jako przeczytanych w Wiadomościach (to może tylko domyślna aplikacja SMS); „nowe” liczy od ostatniej wiadomości przeczytanej przez Hanię.
- W ustawieniach Samsunga nie przypisuj skrótu dostępności do klawiszy głośności – koliduje z przytrzymaniem.

## Budowanie

Każdy push na `main` buduje APK w GitHub Actions (testy + build) i podmienia plik w wydaniu `latest`.
Lokalnie: Android Studio → Open → ten folder → Run.
