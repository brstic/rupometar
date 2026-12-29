<p align="center"><img src="docs/slike/naslovna.png" alt="Rupometar: a red car with a cup of coffee on its roof drives towards a pothole" width="820"></p>

<h3 align="center">How many potholes on your way to work? Put the phone away, drive and save the coffee.</h3>

<p align="center"><a href="README.md">Srpski</a> · <a href="https://brstic.github.io/rupometar/privatnost.html#en">Privacy policy</a></p>

Rupometar ("pothole meter") is an Android game that measures how bad the roads are. Press **Kreni** (Start), put the phone away and drive. In the background it feels every pothole and guards a cup of coffee on your dashboard. When you arrive, you see how much is left. The app itself is in Serbian.

<p align="center">
  <img src="docs/slike/voznja.gif" alt="Home screen" width="200"> <img src="docs/slike/mapa.gif" alt="Map" width="200"> <img src="docs/slike/rupodex.gif" alt="Rupodex, the collection of potholes" width="200"> <img src="docs/slike/rezultat.gif" alt="Result of a ride" width="200">
</p>

<sub>The rides in the pictures are simulated, the grades and street names are invented.</sub>

- **Coffee** spills on potholes, hard braking and sharp turns.
- **Rupodex**: every pothole becomes a monster with a name and a rarity.
- **Map**: streets are grey until you drive them, then green to red.
- **Ride log** with speed, altitude, braking and G-forces, export to GPX and CSV.
- Cars, motorcycles (with lean angle), bicycles, scooters and buses.
- Speed and potholes hit **never** earn points.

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
