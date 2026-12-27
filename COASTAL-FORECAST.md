# Aden coastal forecasts · field preview

## Coverage and time

The 15 sites follow the [coastal study](https://github.com/KhaledAhmed90/MarineGPS-Magellan/tree/research/aden-coastal-forecast/research/coastal-forecast). They represent model cells, not routes or fishing destinations. The network queries contain the entire fixed list. On the device, the GPS shortcut compares straight-line distances and shows how far the nearest site is.

The dashboard opens the Arabic or English daily report. Tap a bar, a highlighted window or the previous/next buttons to see one hour. The timeline always runs from midnight on the left to the end of the day on the right. UTC data are joined by hour and displayed in Aden time (UTC+3, AM/PM). Arrows point in the direction of travel with north up. Wind and wave bearings in the details describe the origin, so the app rotates these arrows by 180°. Current bearings already describe the destination.

The report shows both knots and km/h (1 kn = 1.852 km/h). Expand **Models & tides** to compare forecasts, inspect the remaining 72-hour trends, see swell and modeled water levels and read speeds in your preferred units.

The last update is the time of the successful local download. Both responses must pass the site, time, unit and primary series checks before atomic replacement of the cache. An all-zero primary wave series fails validation. Missing secondary values show a dash. Refresh failure leaves the previous timestamp intact. Forecasts older than six hours carry a freshness notice. Expired hours do not roll over into the next day.

## Reading the daily report

**Daylight chart.** Taller blue-to-green bars indicate relatively calmer daylight hours. Amber flags caution, red flags high risk, gray marks nights or insufficient information, and short ticks mark unavailable or elapsed hours. Nighttime hazards still show amber or red. After six hours the saved readings remain selectable within coverage, but ratings and suggested windows are suspended.

**Peak windows.** The app compares at least two complete two-hour windows still ahead between sunrise and sunset. Each window uses its strongest wind, highest significant wave height and fastest current. For each variable the app counts windows with a lower value and adds the three counts. It prioritizes the lower risk category, then the lowest total and earlier start, with up to two suggestions in the same category at least three hours apart. High risk, missing inputs and the Bab el-Mandeb channel cannot produce a suggested window. Amber windows still require caution. The chart describes fishing conditions. It cannot predict when fish will bite.

Sunrise and sunset set the eligible daylight hours. The ranking uses modeled current speed directly. It does not use modeled tide heights or turning points, moon phase, moonrise, moonset, pressure level, pressure trend or catch history. Those are shown separately for comparison.

**Boat conditions.** This initial screen assumes a small open boat. The app uses the larger wind and wave values from the paired models. High risk takes precedence at waves ≥2 m, wind ≥20 kn, gusts ≥25 kn or waves >1 m with wind ≥15 kn. Caution begins at waves ≥1 m or wind or gusts ≥15 kn. Incomplete data cannot produce a lower-risk rating. These are screening choices informed by [South Australian guidance](https://www.marinesafety.sa.gov.au/your-safety-and-operations/weather) and [Western Australian boating guidance](https://www.transport.wa.gov.au/marine/recreational-boating/weather). They have no local validation for Aden. Individual waves can be larger. Check official warnings, visibility, wave period, tide, breaking seas, opposing currents, crew and vessel limits separately. Never use this forecast to plan a strait crossing.

**Pressure and catch history.** The middle band of 1010–1016 hPa is an app convention around [standard sea-level pressure](https://www.weather.gov/crp/weather_education). Values below and above it are labeled low and high. The trend compares the selected hour to exactly three hours earlier when available. Changes under 0.5 hPa in magnitude read as nearly steady. No pressure band is assigned a feeding probability. For example, [a small yellow perch study](https://pines.bemidjistate.edu/j-earth-life-sci/50/) cannot establish species-specific predictions for this coast.

On a new geotagged log entry the app saves the modeled pressure at recording time if a fixed point is within 25 km and the forecast is less than six hours old. Edits preserve this optional value. It stays on the device unless you export or share your records. The pressure card compares nearby trips across all three bands at any time of day and highlights the selected band. A dash means there are no eligible trips. A measured zero means effort was logged without a catch. The separate time card uses nearby trips recorded in the same three-hour Aden time band, including those without pressure. Both use a 25 km radius and divide fish by total hours fished. Enter minutes once per trip, including trips with no catch. Trips without effort stay in the log but do not affect rates. Species, methods and seasons are pooled. Older app versions may reject backups containing zero-catch entries.

**Trial jig weight.** Select a target depth (5–80 m, saved per site). The initial 20 m is an example. For vertical metal jigs the app uses 1 g per foot for speed jigging or 1.4 g per foot for slow pitch, based on [Shimano's selection guide](https://fish.shimano.com/en-US/news/news-listing/jig-selection-benny-ortiz.html). It rounds to 5 g and adds a trial increment of 10 g for surface current from 1 to under 2 kn, or 20 g at 2 kn and above. Those increments are app estimates. Surface current cannot measure drift, line drag or flow at depth. Adjust for tackle and line angle within the rod rating. This guidance does not cover sinkers or all techniques.

## Forecast details

- IFS and GFS are wind forecasts. MFWAM and ECMWF WAM give significant wave height. Agreement does not establish measurement accuracy.
- [Open-Meteo Marine](https://open-meteo.com/en/docs/marine-weather-api) reports modeled level relative to global mean sea level. A turning point is a local extremum of three consecutive hourly samples. The screen shows only events inside the cached period. Never treat this as channel depth or use it to time a passage. Consult the [Port of Aden tide table](https://www.portofaden.net/ar/tides) for that port and official local guidance elsewhere.
- [Astronomy Engine 2.1.19](https://github.com/cosinekitty/astronomy) computes rise and set at sea level, moon phase and illumination at local noon. Some dates have no moonset or moonrise. Its MIT license is included in the APK.

Data from [Open-Meteo](https://open-meteo.com/en/licence), ECMWF, NOAA/NCEP, Météo-France and Copernicus Marine. The app converts times and units and derives turning points and relative rankings. Check [terms](https://open-meteo.com/en/terms) and weighted request limits before wider rollout. Public endpoints are for non-commercial use.

## Preview checks

Build with JDK 17, Gradle 8.9, Android SDK 35 and Build Tools 35.0.0 using `gradle :app:testReleaseUnitTest :app:assembleDebug`. The preview uses a separate app ID and debug certificate.

1. Start with airplane mode and empty storage. Check the offline warning, absence of invented times, offline astronomy and GPS tools.
2. Connect while visible. Confirm a refresh and the Aden date and time. Use each point, including both ends of the coast. Compare the current and final hours and change the speed unit.
3. Force-stop, disconnect and reopen. Confirm the exact saved timestamp, forecast and selected site survive. Confirm no new date is assigned on a failed request.
4. Check the no-connection message after returning from the background, network recovery, a captive portal, an unavailable service and disabled automatic refresh. Check that absence of GPS permission does not block forecasts.
5. After the cached horizon passes, confirm the warning and absence of stale current readings. Check the four local astronomy dates.
6. Check Arabic and English, dark mode, narrow screens and returning to an unfinished catch. Log positive and zero catches with effort and test a backup round trip on the preview only.
7. Tap a bar and change the depth, method, day and site. Check that the chosen hour stays fixed across the hour boundary, that the depth is remembered per site, and that noon and midnight use the correct AM/PM labels.
8. Field-check the forecasts against independent observations before operational use, particularly in shallow water and the strait.
