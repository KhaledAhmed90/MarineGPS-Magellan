# Aden coastal forecasts · field preview

## Coverage and time

The 15 sites follow the [coastal study](https://github.com/KhaledAhmed90/MarineGPS-Magellan/tree/research/aden-coastal-forecast/research/coastal-forecast). They represent model cells, not routes or fishing destinations. The network queries contain the entire fixed list. On the device, the GPS shortcut compares straight-line distances and shows how far the nearest site is.

The dashboard opens the Arabic or English daily report. Tap a bar, a highlighted window or the previous/next buttons to see one hour. The timeline always runs from midnight on the left to the end of the day on the right. UTC data are joined by hour and displayed in Aden time (UTC+3, AM/PM). Arrows point in the direction of travel with north up. Wind and wave bearings in the details describe the origin, so the app rotates these arrows by 180°. Current bearings already describe the destination.

The report shows both knots and km/h (1 kn = 1.852 km/h). Expand **Models & tides** to compare forecasts, inspect the remaining 72-hour trends, see swell and modeled water levels and read speeds in your preferred units.

The last update is the time of the successful local download. Both responses must pass the site, time, unit and primary series checks before atomic replacement of the cache. An all-zero primary wave series fails validation. Missing secondary values show a dash. Refresh failure leaves the previous timestamp intact. Forecasts older than six hours carry a freshness notice. Expired hours do not roll over into the next day.

## Reading the daily report

**Three linked rows.** The first row runs all day, including nights and offline dates. Blue-to-violet height represents the overlap with a local astronomical event, or a relative personal rate for supported hours when learning is active. The second grades modeled boat conditions using calmer water, caution and high risk. The third keeps only eligible signals and marks the selected periods with a short line. Amber requires caution. Gray indicates an unrated or excluded interval. These scales express relative guidance and never a probability of catching fish.

**Astronomical periods.** Astronomy Engine searches both upper and lower lunar transits independently. Each spans an hour either side of transit. Rise and set windows span half an hour either side. Events across midnight are included. A sunrise or sunset within a window increases its visual prominence. Exact event times are computed locally at the fixed site. Conditions are hourly estimates. The [reef fish evidence](https://repository.library.noaa.gov/view/noaa/59593) does not support a universal feeding prediction.

**Overlap.** A candidate must still be ahead, fit entirely in daylight, and pass screening every overlapping hour including the chosen travel allowance on both sides. Missing wind, gust, wave, visibility, period or current information blocks suggestions. A local warning switch, the channel site or a download at least six hours old also suspends recommendations. The switch is manual and persists until cleared. The app does not fetch official marine warnings. After the lower risk tier takes priority, compare eligible personal rates when all candidates have support. Otherwise prefer solar overlap, then major periods, then relatively calmer conditions. Show up to two periods at least 30 minutes apart. A separate two-hour calmer alternative compares the worst wind, waves and current across daylight windows. Any amber alternative remains cautionary.

**Boat conditions.** This initial screen assumes a small open boat. The app uses the larger wind and wave values from the paired models. High risk takes precedence at waves ≥2 m, wind ≥20 kn, gusts ≥25 kn or waves >1 m with wind ≥15 kn. Visibility below 1 km also triggers high risk. Caution begins at waves ≥1 m, wind or gusts ≥15 kn, current ≥2 kn, or waves ≥0.7 m with periods ≤4 s. These extra conservative filters are app choices. Check [official fog guidance](https://www.weather.gov/safety/fog-boating). Incomplete data cannot produce a lower-risk rating. These are screening choices informed by [South Australian guidance](https://www.marinesafety.sa.gov.au/your-safety-and-operations/weather) and [Western Australian boating guidance](https://www.transport.wa.gov.au/marine/recreational-boating/weather). They have no local validation for Aden. Individual waves can be larger. Check official warnings, visibility, wave period, tide, breaking seas, opposing currents, crew and vessel limits separately. Never use this forecast to plan a strait crossing.

**Pressure and catch history.** The middle band of 1010–1016 hPa is an app convention around [standard sea-level pressure](https://www.weather.gov/crp/weather_education). Values below and above it are labeled low and high. The trend compares the selected hour to exactly three hours earlier when available. Changes under 0.5 hPa in magnitude read as nearly steady. No pressure band is assigned a feeding probability. For example, [a small yellow perch study](https://pines.bemidjistate.edu/j-earth-life-sci/50/) cannot establish species-specific predictions for this coast.

**Retrospective records.** No recording or registration is required on the boat. Use the actual fishing time, or mark it approximate. Area entries are labeled approximate locations. Live GPS entries use the nearest public point within 25 km. A historical entry never uses the current phone position. Changing the time or place recomputes the context. Editing unrelated details preserves the snapshot. The log saves model download time, wind, waves, current, modeled water level and trend, temperature, pressure changes, rise/set times, moon phase, illumination and lunar events when available. Model estimates are not observations. GPS positions outside the supported coast may lack linked data.

A refresh requests 48 past hours as well as the forecast from each fixed endpoint. The latest forecast remains compatible with the previous three-hour history format. The private archive keeps available hours from earlier downloads for up to 35 days, including historical model updates. There is no guarantee of continuous coverage. Entries with astronomy only can acquire missing sea data on a later refresh that covers the fishing time. No current-hour substitution is made. JSON backups retain saved context even after archived hours expire.

**Personal comparisons are optional.** They start disabled. Enabling shows the pressure and time-band summaries. Catch rates divide total fish by total hours, including timed trips with no catch. Do not enter the same duration twice. The personal ranking separates site, species, method and depth band. It excludes unknown species, approximate times, missing effort, sessions over two hours and missing key conditions. Surface-current direction, speed, water-level change, lunar window, illumination, time of day, pressure anomaly and surface temperature are compared locally. Pressure changes over three and six hours and surface temperature use the median of at least seven preceding days at the same hour within 14 days. Missing baselines are neutral. The 24-hour temperature change uses the exact prior hour-of-day.

For each group, at most 360 recent records enter a transparent nearest-neighbor comparison. At least 12 distinct fishing dates are required. Up to 12 close records spanning three or more days inform a rate. The last four complete date groups in the sample are held out. The comparison must predict their counts at recorded effort with lower total absolute error than the earlier group's overall rate. Supported hours above the user's usual rate can enter the candidate pool outside lunar periods. These thresholds, similarity scales and time windows are experimental. The comparison is sensitive to where and when the user fishes and has no local field validation. Disabling it preserves the log.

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

## Additional preview 4 checks

- After a successful refresh, reopen offline and log a catch for yesterday at another point. Confirm the chosen location and fishing time, original model download time and lunar events after editing notes and restoring a backup.
- Log a zero catch with no effort and an approximate-time trip. Both remain visible and are excluded from learning.
- Verify all three rows on a narrow screen. Select a moon event near midnight, an amber period and a blocked hour. Check the travel allowance and toggle the local warning. Confirm a first-use offline launch shows only astronomical guidance.
