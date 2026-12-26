# Reach Alarm: repository audit

26 December 2026

| Item | Before | Now |
|---|---|---|
| Application ID | com.reachalarm | com.sqube.reachalarm (your decision) |
| Version | 1.1 (2) | 1.2 (3) |
| Minimum / target / compile SDK | 26 / 35 / 35 | 26 / 36 / 36 |
| Language | Java 17 | Java 17 |
| Build | Android Gradle Plugin 8.9.1, Gradle 8.11.1 | Android Gradle Plugin 8.13.2, Gradle 8.14.3 |
| Release signing | debug key | own key, 4096-bit RSA |
| Shrinking (R8) | on | on |

- **Features:** Travel alarm by time or distance, place reminders, timed and repeating reminders, voice typing, own sounds, five maps, time zones
- **Background work:** TripService (foreground, location), RingService (foreground, media playback), geofences by Google Play services
- **Storage:** App-private settings: alarms, reminders, saved and recent places, sound choices. Excluded from backup.
- **Sign-in, server of our own, ads, analytics:** none
- **Libraries:** AndroidX, Material Components 1.12, MapLibre 11.13.5 (native code), Google location 21.3, Google Billing 9.2.1

## Permissions

| Permission | Why |
|---|---|
| INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE | maps, search, roads; the Wi-Fi one comes from the map library |
| ACCESS_FINE/COARSE_LOCATION | distance to the stop |
| ACCESS_BACKGROUND_LOCATION | place reminders while the app is closed |
| FOREGROUND_SERVICE, _LOCATION | follow a journey the user started |
| FOREGROUND_SERVICE_MEDIA_PLAYBACK | play the alarm sound |
| POST_NOTIFICATIONS, USE_FULL_SCREEN_INTENT, VIBRATE | ring |
| USE_EXACT_ALARM (SCHEDULE_EXACT_ALARM up to Android 12L) | ring at the exact time; this is an alarm app |
| RECEIVE_BOOT_COMPLETED | keep alarms after a restart |
| WAKE_LOCK | watch the journey with the screen off |
| BILLING | optional support page |

## Online services

| Service | For | What it receives |
|---|---|---|
| OpenFreeMap | map tiles | map area, IP address |
| Esri World Imagery | satellite map, if chosen | map area, IP address |
| Photon (komoot) | search | typed words, map position rounded to 2 decimals (about 1 km) |
| routing.openstreetmap.de (FOSSGIS) | roads | start and end of the route |
| Android geocoder | addresses | map point or typed address |
| Google Play services | phone location | under the phone's own settings |
| Google Play Billing | optional support page | payment, handled by Google |

## Problems found and fixed

| Problem | Severity | Fix |
|---|---|---|
| Release was signed with the shared debug key | High | New upload key, kept outside the project |
| The background location text did not say "even when the app is closed or not in use" | High | Rewritten to match Google's prominent disclosure rule |
| Asked directly to skip battery saving, which Google Play restricts | Medium | Permission removed; the app opens its own settings page instead |
| Targeted Android 15 | High | Targets Android 16 (API 36) |
| No privacy text in the app | High | About page with the full policy |
| Unencrypted traffic was not forbidden in writing | Low | usesCleartextTraffic="false" |
| Everyday log lines in the release | Low | Removed by R8 |
| No open-source licences page | Low | Added |

## Left as it is

- People who have the old app keep it as a separate app, because the ID changed. Their saved data does not move over.
- The iPhone app has the new ID too. It has no support page: Apple needs its own payment system for that.
- Newer major versions of some libraries exist. They were left out because they bring changes without fixing a known problem here.
