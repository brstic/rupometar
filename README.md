<p align="center"><img src="docs/slike/naslovna.png" alt="Rupometar: crveni auto sa šoljom kafe na krovu vozi ka rupi" width="820"></p>

<h3 align="center">Koliko rupa ima do posla? Skloni telefon, vozi i sačuvaj kafu.</h3>

<p align="center">
  <a href="https://github.com/brstic/rupometar/actions/workflows/testovi.yml"><img src="https://github.com/brstic/rupometar/actions/workflows/testovi.yml/badge.svg" alt="Testovi"></a>
  <img src="https://img.shields.io/badge/Android-10%2B-2BD07B" alt="Android 10 i noviji">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-BE62FF" alt="Kotlin, Jetpack Compose">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licenca-MIT-F6B800" alt="Licenca MIT"></a>
  <a href="https://brstic.github.io/rupometar/privatnost.html"><img src="https://img.shields.io/badge/podaci-ostaju%20na%20telefonu-4D94FF" alt="Podaci ostaju na telefonu"></a>
</p>

<p align="center"><a href="TESTIRANJE.md"><b>Postani tester</b></a> · <a href="README.en.md">English</a> · <a href="https://brstic.github.io/rupometar/privatnost.html">Politika privatnosti</a></p>

Rupometar je Android igra koja meri koliko su nam loši putevi. Pritisneš **Kreni**, skloniš telefon i voziš. On u pozadini oseća svaku rupu i čuva šolju kafe na tvojoj tabli. Kad stigneš, vidiš koliko je ostalo.

<table>
  <tr>
    <td align="center"><img src="docs/slike/voznja.gif" alt="Početni ekran: auto vozi noću pored rupa" width="170"></td>
    <td align="center"><img src="docs/slike/mapa.gif" alt="Mapa sa ulicama obojenim po oceni" width="170"></td>
    <td align="center"><img src="docs/slike/rupodex.gif" alt="Rupodex: kartice čudovišta" width="170"></td>
    <td align="center"><img src="docs/slike/rezultat.gif" alt="Rezultat vožnje: zvezdice i ostatak kafe" width="170"></td>
  </tr>
  <tr>
    <td align="center"><b>Vozi</b><br>i ne prospi kafu</td>
    <td align="center"><b>Oboji grad</b><br>od zelene do crvene</td>
    <td align="center"><b>Lovi čudovišta</b><br>svaka rupa je jedno</td>
    <td align="center"><b>Vidi rezultat</b><br>koliko je kafe stiglo</td>
  </tr>
</table>

<sub>Vožnje na slikama su simulirane, a ocene i imena ulica izmišljeni.</sub>

## Probaj pre svih

Rupometar uskoro kreće u zatvoren test na Google Play-u i traže se testeri sa Androidom 10 ili novijim:

1. **Prijavi se** mejlom sa adresom svog Google naloga.
2. **Instaliraj** sa Play-a, preko linka koji dobiješ.
3. **Vozi i javi** šta je pogodio, a šta promašio.

**[Sva uputstva za testere →](TESTIRANJE.md)**

## Šta ume

- ☕ **Kafa** se proliva od rupa, naglog kočenja i oštrih krivina. Cilj je da stigneš sa punom.
- 👾 **Rupodex**: svaka rupa dobija ime i retkost. Najgora u kraju je Boss.
- 🗺️ **Mapa i putevi**: grad je siv dok ga ne provozaš. Posle vidiš najgore i najbolje ulice i kako se menjaju kroz mesece.
- 📒 **Dnevnik vožnji**: put, vreme, brzina, visina, kočenja i G-sile, uz izvoz u GPX i CSV.
- 🏍️ **Auto, motor, bicikl, trotinet i autobus.** Na motoru se beleži i nagib u krivini.
- 🎯 **Misije** za nove ulice i mirnu vožnju. Brzina i pogođene rupe **nikad** ne donose poene.

<p align="center"><img src="docs/slike/retkosti.png" alt="Pet retkosti: Krater, Ambis, Rupčaga, Rupa i Rupica" width="640"></p>

## Kako telefon oseti rupu

<p align="center"><img src="docs/slike/kako-meri.png" alt="Rupa: telefon prvo propadne, pa udari. Izbočina: prvo se podigne, pa spusti." width="820"></p>

1. Akcelerometar i žiroskop kažu gde je „dole“, pa nije važno kako telefon stoji.
2. Truckanje se računa za svakih 50-ak metara i svodi na istu brzinu, da brža vožnja ne izgleda kao gori put.
3. Kratak udar koji počne propadanjem je **rupa**, a onaj koji počne podizanjem je **izbočina**. Ležećeg policajca telefon ne ume da prepozna, pa ga označava čovek.
4. Dok je telefon u ruci, ne računa se.
5. Vozila se međusobno usklade preko ulica kojima su prošla oba.

| 0–19 | 20–39 | 40–59 | 60–79 | 80–100 |
|:---:|:---:|:---:|:---:|:---:|
| 🟢 Kao staklo | 🟢 Pristojno | 🟡 Truckavo | 🟠 Loše | 🔴 Kao na Mesecu |

> [!NOTE]
> Ocena je relativna i služi za poređenje, nije zvanično merenje puta. Pragovi su do sada podešeni na simulatoru i na manje od jednog kilometra pravog puta, pa će se još menjati.

## Privatnost

Vožnje ostaju na telefonu. Nema naloga, reklama, analitike ni našeg servera. Sa interneta se preuzimaju samo mapa i imena ulica, sa servisa [OpenFreeMap](https://openfreemap.org), koji pri tome vidi IP adresu i okvirno područje. Cela [politika privatnosti](https://brstic.github.io/rupometar/privatnost.html) je na srpskom i engleskom.

## Kako se pravi

Treba ti JDK 17 ili 21 i Android SDK.

```sh
git clone https://github.com/brstic/rupometar.git
cd rupometar
./gradlew :app:installDebug                   # na priključen telefon
./gradlew :core:test :app:testDebugUnitTest   # testovi
```

| Modul | Šta je u njemu |
|---|---|
| [`core`](core) | Čist Kotlin bez Androida: ocena puta, rupe, kafa, pravila igre, snimci, izvoz i simulator puta |
| [`app`](app) | Servis za merenje, baza, mapa i ekrani |

<details>
<summary><b>Probaj bez vožnje</b></summary>

Debug verzija ume da odvozi simulirani put. Stoji pored prave aplikacije kao „Rupometar dev“.

```sh
D="adb shell am start -n rs.rupometar.app.dev/rs.rupometar.app.DemoActivity --es do"
$D history   # nekoliko nedelja simuliranih vožnji
$D live      # sledeće „Kreni“ vozi po simuliranom putu
$D real      # nazad na senzore telefona
```
</details>

<details>
<summary><b>Podesi merenje na pravom putu</b></summary>

1. U aplikaciji otvori vožnju, pa u meniju „Sačuvaj sirov snimak“. Fajl `.rupo` stiže u Preuzimanja.
2. Stavi ga u folder `rides/`. Taj folder nije u gitu, jer snimak pokazuje gde živiš. **Ne kači ga javno.**
3. `./gradlew :core:test --tests '*ReplayTest'` ispisuje pauze, ocene i svaki udar.

Pragovi su u [`HitDetector.kt`](core/src/main/kotlin/rs/rupometar/core/HitDetector.kt) i [`Roughness.kt`](core/src/main/kotlin/rs/rupometar/core/Roughness.kt). Kad promena utiče na rezultate, povećaj `RideEngine.VERSION`, pa aplikacija sama ponovo izmeri stare vožnje.
</details>

<details>
<summary><b>Potpisana verzija i slike</b></summary>

Napravi `keystore.properties` u korenu sa `storeFile`, `storePassword`, `keyAlias` i `keyPassword`, pa `./gradlew :app:assembleRelease :app:bundleRelease`. Bez tog fajla se napravi nepotpisana verzija.

Slike prave skripte u [`docs`](docs): `ikona.py`, `slike.py` i `crtez.py`. Politiku privatnosti pravi `privacy.py` iz teksta koji je u aplikaciji.
</details>

## Pomozi

Najviše znači vožnja: [postani tester](TESTIRANJE.md), pa u [kratkom formularu](https://github.com/brstic/rupometar/issues/new?template=voznja.yml) reci šta je Rupometar propustio ili izmislio. Kod je takođe dobrodošao.

## Zahvalnice

Mapa: [OpenFreeMap](https://openfreemap.org), [OpenMapTiles](https://openmaptiles.org) i [OpenStreetMap](https://www.openstreetmap.org/copyright) saradnici, prikaz [MapLibre](https://maplibre.org). Slova: [Overpass](https://github.com/RedHatOfficial/Overpass), licenca [SIL OFL](app/src/main/assets/overpass-OFL.txt).

Kod je pod licencom [MIT](LICENSE). **Telefon ne diraj dok voziš.**
