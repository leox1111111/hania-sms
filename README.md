# Hania – głosowa asystentka dla osoby słabo widzącej

Aplikacja na Androida (pod Samsung Galaxy A33). Czyta SMS-y, odpisuje, dzwoni, pomaga znaleźć miejsca i prowadzi do nich, ustawia budzik, otwiera aplikacje. Obsługa głosem.

## Jak zawołać Hanię

- dotknij **żółtego przycisku z mikrofonem** przy prawej krawędzi ekranu (widoczny nad wszystkimi aplikacjami; przytrzymaj i przesuń, żeby zmienić wysokość),
- albo ikona **Hania – mów**,
- albo **podwójne naciśnięcie przycisku bocznego**: Ustawienia → Funkcje zaawansowane → Przycisk boczny → Naciśnij dwukrotnie → Otwórz aplikację → *Hania – mów*.

Pojedynczego naciśnięcia przycisku bocznego nie da się przejąć – Android i Samsung nie pozwalają na to żadnej aplikacji.

Na ekranie: zielone = słucham (koło rośnie, gdy mówisz, telefon krótko wibruje), niebieskie = mówię, szare = myślę.

## Polecenia

| Polecenie | Co robi |
|---|---|
| Przeczytaj ostatni SMS / SMS od Tomka / nowe / dzisiejsze | czyta wiadomości (rozumie odmianę imion) |
| Następny / Poprzedni / Powtórz | nawigacja po liście |
| Ile mam nowych wiadomości / Kto do mnie pisał / Przeczytaj kod | |
| Odpowiedz, że będę o piątej / Napisz do Tomka, że dojechałam | SMS z potwierdzeniem „tak/nie” |
| Zadzwoń do Tomka / Oddzwoń / Kto dzwonił | |
| Gdzie jestem | czyta adres |
| Znajdź najbliższą aptekę / sklep / przystanek / bankomat / pocztę / przychodnię… | najbliższe miejsce: nazwa, adres, odległość, kierunek |
| Gdzie jest Biedronka | szukanie po nazwie |
| Następny | kolejne znalezione miejsce |
| W którą stronę | kierunek do celu względem telefonu (trzymaj płasko przed sobą) |
| Prowadź / Prowadź do apteki | otwiera nawigację pieszą Google Maps (głosowe wskazówki skrętów) |
| Zapamiętaj to miejsce jako dom / Prowadź do domu | zapisane miejsca |
| Wyślij moją lokalizację do Tomka | SMS z adresem i linkiem do mapy, z potwierdzeniem |
| Ustaw budzik na siódmą / na 7:30 / za 20 minut | budzik w aplikacji Zegar |
| Minutnik na 10 minut / na kwadrans | |
| Otwórz WhatsApp / Uruchom aparat | otwiera aplikację po nazwie |
| Zablokuj ekran / Wyłącz telefon | wymaga „Sterowanie telefonem”; wyłącz otwiera menu wyłączania |
| Ekran główny | |
| Podgłoś / Ścisz / Wycisz telefon / Włącz dźwięk | |
| Rozjaśnij ekran / Ciemniej | stała pełna jasność |
| Włącz / wyłącz latarkę, Która godzina, Jaki dziś dzień, Ile baterii | |
| Mów wolniej / szybciej, Zmień głos | |
| Pomoc / Koniec | |

## Instalacja

1. Na telefonie otwórz: https://github.com/leox1111111/hania-sms/releases/download/latest/hania.apk i zainstaluj (zezwól na nieznane źródła).
2. W aplikacji Hania naciskaj po kolei:
   1. **Zezwól na dostęp** – zaakceptuj wszystko (w lokalizacji wybierz „Dokładna”, „Podczas używania aplikacji”).
   2. **Przycisk na boku ekranu – pokaż** → włącz „Wyświetlanie nad innymi aplikacjami”.
   3. **Pełna jasność ekranu** → włącz „Modyfikowanie ustawień systemu”, wróć i naciśnij jeszcze raz.
   4. **Sterowanie telefonem** (opcjonalne, do blokady i wyłączania) → Zainstalowane aplikacje → *Hania – sterowanie telefonem*. Jeśli przełącznik jest szary: **Jeśli przełącznik jest zablokowany** → menu ⋮ → **Zezwól na ograniczone ustawienia**.
   5. **Nie usypiaj Hani** → Zezwól.
   6. **Ustawienia głosu** → Usługi mowy Google, polski, pobierz głos.
3. Do prowadzenia potrzebne są **Mapy Google** z pobranym głosem nawigacji.

## Ograniczenia

- Pełna jasność: przy włączonym **trybie oszczędzania energii** Samsung sam ogranicza jasność. Żeby jasność była pełna także przy niskiej baterii: Ustawienia → Bateria → Oszczędzanie energii → wyłącz „Ogranicz jasność” (lub nie włączaj oszczędzania). Aplikacja nie może obejść tego limitu.
- Przycisk na boku nie pokazuje się na ekranie blokady – Android ukrywa tam nakładki. Wtedy działa podwójne naciśnięcie przycisku bocznego.
- Wyłączyć telefon może tylko system: Hania otwiera menu wyłączania, „Wyłącz” trzeba dotknąć.
- Wyszukiwanie miejsc korzysta z OpenStreetMap (bez opłat i klucza) – w małych miejscowościach może brakować niektórych punktów.
- Kierunek „po lewej / po prawej” jest dokładny, gdy telefon leży płasko w dłoni, z dala od metalu.
- Rozpoznawanie mowy i wyszukiwanie miejsc potrzebują internetu.
- Hania nie oznacza SMS-ów jako przeczytanych w Wiadomościach; „nowe” liczy od ostatniej wiadomości przeczytanej przez Hanię.

## Budowanie

Każdy push na `main` buduje APK w GitHub Actions (testy + build) i podmienia plik w wydaniu `latest`.
Lokalnie: Android Studio → Open → ten folder → Run.
