# Google Play

## Gde je stiglo
Aplikacija je napravljena u Play Console-u (nalog DMSoft Apps). Politika privatnosti: https://brstic.github.io/rupometar/privatnost.html

Nalog je lični i nov, pa Google traži zatvoren test sa najmanje 12 testera prijavljenih 14 dana bez prekida, pa tek onda javnu objavu.

**Uzrast:** kategorija „All Other App Types“. Sadržaj sa interneta: da (mapa), sve ostalo: ne. Rezultat: PEGI 3. Ikonica i naslovna slika su prijavljene kao AI.

Fajl za slanje: `./gradlew :app:bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`

## Tekst u prodavnici
**Naziv:** Rupometar

**Kratak opis:** Koliko rupa ima do posla? Skloni telefon, vozi i sačuvaj kafu.

**Ceo opis:**

Pritisni Kreni, skloni telefon i vozi. Rupometar oseća svaku rupu i čuva šolju kafe na tvojoj tabli. Kad stigneš, vidiš koliko je ostalo.

• Kafa: proliva se od rupa, naglog kočenja i oštrih krivina. Cilj je da stigneš sa punom.
• Mapa: grad je siv dok ga ne provozaš, a onda ulice dobijaju boju od zelene do crvene.
• Rupodex: svaka rupa dobija ime i retkost, od Rupice do Kratera. Najgora u kraju je Boss.
• Putevi: najgore i najbolje ulice i kako se ista ulica menja kroz mesece.
• Dnevnik vožnji: put, vreme, brzina, visina, kočenja i G-sile, sa izvozom u GPX i CSV.
• Za auto, motor, bicikl, trotinet i autobus. Na motoru se beleži i nagib u krivini.
• Misije za nove ulice i mirnu vožnju. Brzina i pogođene rupe nikad ne donose poene.

Vožnje ostaju na tvom telefonu. Nema naloga, reklama ni praćenja. Mapu možeš da razmeniš sa društvom kao fajl, bez početka i kraja vožnji.

Telefon ne diraj dok voziš. Ocena puta je relativna, služi za poređenje i nije zvanično merenje.

**Kategorija:** Auto i vozila. **Ikona, slike i naslovna slika:** `docs/play/`

**Slike ekrana** pravi `docs/slike.py` od običnih snimaka ekrana sa simuliranim vožnjama. Imena ulica su izmišljena, a na slikama sa ocenama piše da su primer. Snimke stvarnih vožnji ne stavljati, jer pokazuju gde neko živi.

## Data safety (predlog odgovora)
| Pitanje | Odgovor | Zašto |
|---|---|---|
| Da li aplikacija prikuplja podatke? | Da | Po Google-u je „prikupljanje“ svako slanje sa telefona, i kad ide trećoj strani |
| Koje? | Lokacija: približna i tačna | Mapa i imena ulica se traže od OpenFreeMap po kvadratima. Najmanji je oko 1,7 × 1,7 km, a Google-ova granica između približne i tačne lokacije je 3 km². Kvadrat je baš na toj granici, pa je sigurnije prijaviti obe |
| Svrha | Funkcionalnost aplikacije | Prikaz mape i imena ulica |
| Obavezno ili po izboru? | Obavezno | Imena ulica se traže posle svake vožnje |
| Privremena obrada (ephemeral)? | Ne | Ne znamo koliko dugo OpenFreeMap čuva zapise |
| Da li se podaci dele? | Ne | Izvoz i deljenje pokreće korisnik i sam bira kome |
| Šifrovan prenos? | Da | Samo https |
| Brisanje podataka | U aplikaciji: Podešavanja, „Obriši sve podatke“ | |

Google-ova stranica ne pominje izričito zahteve za delove mape. Ovo je opreznije tumačenje.

## Prijava servisa u prvom planu (tip `location`)
**Čemu služi:** The user presses "Kreni" (Start) and puts the phone away for the drive. The service records GPS and motion sensors to grade the road surface and log the ride, with an ongoing notification that has a "Završi" (Finish) button. It stops when the user finishes, or by itself after 10 minutes without movement.

**Šta se kvari ako se prekine ili odloži:** The ride is lost from that point on: the road is not graded and the log has a gap. Android gives no motion sensor events to a background app without a foreground service.

**Izabrano u konzoli:** Background location updates → Other, sa linkom na snimak: https://brstic.github.io/rupometar/play/servis.mp4

**Snimak:** `docs/play/servis.mp4`. Pokazuje otvaranje aplikacije, dodir na Kreni, objašnjenje i dozvolu za lokaciju, ekran vožnje, gašenje ekrana, notifikaciju tokom vožnje, Završi i rezultat.

U manifestu stoji i tip `shortService`. Koristi se samo na tren, kad Android ne da servisu da počne merenje, pa servis mora uredno da se ugasi. Google-ova stranica o prijavi ga ne pominje.

**Dozvola „lokacija uvek“ se ne traži**, pa posebna prijava za nju nije potrebna.
