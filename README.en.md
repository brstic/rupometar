<p align="center"><img src="docs/slike/naslovna.png" alt="Rupometar: a red car with a cup of coffee on its roof drives towards a pothole" width="820"></p>

<h3 align="center">How many potholes on your way to work? Put the phone away, drive and save the coffee.</h3>

<p align="center"><a href="#try-it-first"><b>Become a tester</b></a> · <a href="README.md">Srpski</a> · <a href="https://brstic.github.io/rupometar/privatnost.html#en">Privacy policy</a></p>

Rupometar ("pothole meter") is an Android game that measures how bad the roads are. Press **Kreni** (Start), put the phone away and drive. In the background it feels every pothole and guards a cup of coffee on your dashboard. When you arrive, you see how much is left. The app itself is in Serbian.

<p align="center">
  <img src="docs/slike/voznja.gif" alt="Home screen" width="170"> <img src="docs/slike/mapa.gif" alt="Map" width="170"> <img src="docs/slike/rupodex.gif" alt="Rupodex, the collection of potholes" width="170"> <img src="docs/slike/rezultat.gif" alt="Result of a ride" width="170">
</p>

<sub>The rides in the pictures are simulated, the grades and street names are invented.</sub>

- **Coffee** spills on potholes, hard braking and sharp turns.
- **Rupodex**: every pothole becomes a monster with a name and a rarity.
- **Map**: streets are grey until you drive them, then green to red.
- **Ride log** with speed, altitude, braking and G-forces, export to GPX and CSV.
- Cars, motorcycles (with lean angle), bicycles, scooters and buses.
- Speed and potholes hit **never** earn points.

## Try it first

A closed test on Google Play is about to open (it is waiting for Google's review). To join you need Android 10 or newer and a Google account from Serbia, Bosnia and Herzegovina, Croatia, Slovenia or North Macedonia.

1. **Sign up:** [send an email to branko@sparkcan.com](mailto:branko@sparkcan.com?subject=Rupometar%20test) with the address of the Google account you use in the Play Store. Do not post it here, issues are public.
2. **Install:** when you hear that you are on the list, open the [test link](https://play.google.com/apps/testing/rs.rupometar.app) with the same account, become a tester and install from Google Play. If you have the app from an APK file, remove it first. That deletes its rides.
3. **Drive:** press **Kreni** before you set off, allow the precise location while using the app, put the phone away, and press **Završi** when you have parked.
4. **Tell us:** what did it miss or invent? Use the [short form](https://github.com/brstic/rupometar/issues/new?template=voznja.yml) or email. Do not attach recordings, GPX files or maps, they can show where you live.

Google wants at least 12 people who stay in the test for 14 days in a row, so please do not leave early. More details, in Serbian: [TESTIRANJE.md](TESTIRANJE.md).

## How it measures
<p align="center"><img src="docs/slike/kako-meri.png" alt="A pothole first drops the phone, then hits. A bump first lifts it, then drops it." width="820"></p>

The accelerometer and gyroscope tell which way is down, so the position of the phone does not matter. Vibration is graded for every 50 metres or so and brought to the same speed. A short hit that starts with a drop is a pothole (*rupa*), one that starts with a lift is a bump (*izbočina*). The grade, 0 to 100, is relative and is not the official IRI. So far it was tuned on a simulator and on less than one kilometre of real road, so it will still change.

## Privacy
Rides stay on the phone. No accounts, ads, analytics or servers of ours. Only the map and street names come from the internet, from [OpenFreeMap](https://openfreemap.org).

## Build
JDK 17 or 21 and the Android SDK:

```sh
./gradlew :app:installDebug                   # to a connected phone
./gradlew :core:test :app:testDebugUnitTest   # tests
```

`core` is plain Kotlin (measuring, game rules, road simulator), `app` is the Android part.

Code: [MIT](LICENSE). Map: OpenFreeMap, OpenMapTiles and OpenStreetMap contributors, shown with MapLibre. Font: Overpass, [SIL OFL](app/src/main/assets/overpass-OFL.txt). **Do not touch the phone while you drive.**
