# Aden coastal forecasts · field preview

## Coverage and time

The 15 sites follow the [coastal study](https://github.com/KhaledAhmed90/MarineGPS-Magellan/tree/research/aden-coastal-forecast/research/coastal-forecast). They represent model cells, not routes or fishing destinations. The network queries contain the entire fixed list. On the device, the GPS shortcut compares straight-line distances and shows how far the nearest site is.

The dashboard opens a bilingual forecast with hour selection, a 72-hour wind and wave chart, model comparisons, swell, currents, sea surface temperature and hourly modeled water levels. UTC timestamps are joined by hour and shown in Aden time (UTC+3). Wind and waves come **from** the displayed bearing. The current flows **towards** its bearing. App speed units apply to wind and current.

The last update is the time of the successful local download. Both responses must pass the site, time, unit and primary series checks before atomic replacement of the cache. An all-zero primary wave series fails validation. Missing secondary values show a dash. Refresh failure leaves the previous timestamp intact. Forecasts older than six hours carry a freshness notice. Expired hours do not roll over into the next day.

## Interpreting the display

- IFS and GFS are wind forecasts. MFWAM and ECMWF WAM give significant wave height. Agreement does not establish measurement accuracy.
- [Open-Meteo Marine](https://open-meteo.com/en/docs/marine-weather-api) reports modeled level relative to global mean sea level. A turning point is a local extremum of three consecutive hourly samples. The screen shows only events inside the cached period. Never treat this as channel depth or use it to time a passage. Consult the [Port of Aden tide table](https://www.portofaden.net/ar/tides) for that port and official local guidance elsewhere.
- [Astronomy Engine 2.1.19](https://github.com/cosinekitty/astronomy) computes rise and set at sea level, moon phase and illumination at local noon. Some dates have no moonset or moonrise. Its MIT license is included in the APK.
- For the selected date the app compares complete two-hour daylight windows still ahead. Each window is ranked by its highest modeled wind, significant wave height and current speed. Wind and wave comparisons use the higher of the paired models. Lowest summed rank wins, with the earlier window winning ties. The result identifies relatively calmer conditions only. It does not estimate fish activity or safe departure.
- Local catch per hour uses geotagged records within 25 km in the same three-hour band of Aden recording time. Total count is divided by total recorded effort. Enter minutes once per trip, including zero-catch trips. Entries without effort are preserved and excluded from the rate. Records combine seasons, species and methods. Older app versions may reject backups containing zero-catch entries.

Data from [Open-Meteo](https://open-meteo.com/en/licence), ECMWF, NOAA/NCEP, Météo-France and Copernicus Marine. The app converts times and units and derives turning points and relative rankings. Check [terms](https://open-meteo.com/en/terms) and weighted request limits before wider rollout. Public endpoints are for non-commercial use.

## Preview checks

Build with JDK 17, Gradle 8.9, Android SDK 35 and Build Tools 35.0.0 using `gradle :app:testReleaseUnitTest :app:assembleDebug`. The preview uses a separate app ID and debug certificate.

1. Start with airplane mode and empty storage. Check the offline warning, absence of invented times, offline astronomy and GPS tools.
2. Connect while visible. Confirm a refresh and the Aden date and time. Use each point, including both ends of the coast. Compare the current and final hours and change the speed unit.
3. Force-stop, disconnect and reopen. Confirm the exact saved timestamp, forecast and selected site survive. Confirm no new date is assigned on a failed request.
4. Check the no-connection message after returning from the background, network recovery, a captive portal, an unavailable service and disabled automatic refresh. Check that absence of GPS permission does not block forecasts.
5. After the cached horizon passes, confirm the warning and absence of stale current readings. Check the four local astronomy dates.
6. Check Arabic and English, dark mode, narrow screens and returning to an unfinished catch. Log positive and zero catches with effort and test a backup round trip on the preview only.
7. Field-check the forecasts against independent observations before operational use, particularly in shallow water and the strait.
