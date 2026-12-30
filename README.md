# MarineGPS

Offline marine navigation for Android 8.0 and later. The Arabic and English interfaces cover GPS fixes, waypoints, routes, TrackBack, track recording, anchor monitoring, and fishing tools.

## 1.1.0 coastal preview 8

The sea cards lead with a short assessment for the selected hour, followed by the measurements. Arabic charts, hour taps and speed units follow right-to-left reading order. Compass arrows keep their geographic direction. The tide card gives shore and baitfish observation tips, early/middle/late stages, approximate times to the next change, and the separate surface current. The pressure and temperature cards can compare your own timed trips when learning is enabled.

**Sea & fishing** shows the selected Aden hour, weekday and Gregorian date with the Umm al-Qura Hijri date underneath. Both calendars match **Sun & moon** offline. Local moon sightings may differ. On tall screens the time stays visible while scrolling. Chart taps and the previous and next buttons change the same hour.

**Tides (الحمل والفساد)** shows a regional fishing calendar alongside the moon's phase, the forecast level curve and surface current. Tap the curve to change the hour. Open **Tide details & Hijri guide** for the rise or fall between consecutive turns and the calendar's origins. The names do not rate boat safety or promise a catch. With only offline astronomy available, the calendar still works.

The light appearance uses muted blue-gray backgrounds, lighter reading cards and dark system icons. Choose **Settings → Appearance → Light** to try it independently of your phone theme. **System** follows Android's day and night setting.

Open **Sea & fishing** on the dashboard or in fishing tools. Select one of 15 fixed public points between Ahwar, Aden and Bab el-Mandeb. The nearest point is matched locally when a GPS fix is available. The preview installs separately from RC7 and has its own private data.

Four fish symbols summarize the selected day's fishing conditions. Major and minor lunar windows show individual grades, with separate boat guidance. Tap **How was this rated?** to inspect the forecast inputs, including available HYCOM current layers. The depth shown is a model level and may differ from fishing depth. A personal catch estimate requires enough eligible fishing records and a successful local comparison. Otherwise the activity label describes astronomical overlap.

The three rows show fishing signals, boat conditions and their overlap. Tap an hour for details in Aden time (AM/PM). Check the travel allowance in **Trip options** and pause suggestions there if a local advisory applies. The display cannot guarantee fish or safe passage. **Forecast models** opens the technical details.

**Catch log → Past trip** lets you select a date, time and area from home. Choose **Yesterday** for a quick date change. Species, depth, tackle and duration are optional. Mark approximate times to exclude them from comparisons. Only the chosen fishing area is used for a delayed trip. Under **Trip options**, **Learn from my log on this phone** is off by default and can be turned off without deleting records. No phone interaction at sea is required.

The app refreshes when brought to the foreground with a validated connection. Change this under **Settings → Refresh marine forecasts on open**. Manual refresh is available on the forecast screen. An offline launch shows the last successful save in Aden time or a first-use message. GNSS, navigation, logs, the sun and moon remain available offline.

Read [coverage, limitations and device tests](COASTAL-FORECAST.md) before using the preview. The public Open-Meteo API is for non-commercial use.

Android Back and in-app Back follow the screens you visited, including the tab that opened a tool. The forecast returns to the dashboard or the fishing form that opened it. Back leaves a destination available for resuming. **Stop navigation** clears it. Selecting Dashboard resets the screen history. Press Back there to confirm exit, or cancel to stay. Closing the app does not send a stop command to an active recording or anchor service.

## Earlier candidate · 1.0.0-RC7

This is a release candidate for field testing. See the [release notes](RELEASE-NOTES.md) and [field checklist](RELEASE-CHECKLIST.md).

- Open **Waypoints** to save, edit, import, or manage locations.
- While navigating, tap **Change destination** to choose a different saved waypoint. Tap its row to switch, or go back to keep the current destination.
- The picker shows distances and true bearings when available. With no fresh fix, it shows the newest points first and leaves distances blank. **Back to nearest** returns to the first match.
- On Android, install the signed APK over the existing installation. Export a backup before updating and keep the original app installed.

For build verification, see [reproducibility](BUILD-REPRODUCIBILITY.md). For limitations and signing, see [security](SECURITY.md).
