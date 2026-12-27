# MarineGPS

Offline marine navigation for Android 8.0 and later. The Arabic and English interfaces cover GPS fixes, waypoints, routes, TrackBack, track recording, anchor monitoring, and fishing tools.

## 1.1.0 coastal preview 3

Open **Sea & fishing** on the dashboard or in fishing tools. Select one of 15 fixed public points between Ahwar, Aden and Bab el-Mandeb. The nearest point is matched locally when a GPS fix is available. The preview installs separately from RC7 and has its own private data.

Start with the daily chart. Tap a bar or a highlighted time to see a full hour in Aden time (AM/PM). Compare your nearby catches under similar pressure, check wind and current in knots and km/h, set a target depth for a trial jig weight, and review wave risk and water temperature. Arrows point in the direction of travel. **Models & tides** opens the technical details. Highlighted times describe relative fishing conditions. They cannot predict feeding or guarantee a safe trip.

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
