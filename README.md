# Reach Alarm

Wakes you before your stop, and reminds you at places. For Android and iPhone. No ads, no account.

## What it does

- **Travel alarm:** choose a stop and it rings 10 minutes, or 2 km, before you get there. The time comes from your real speed, stops and traffic included. If the location signal is lost, it still rings by estimate.
- **Reminders at places:** "Buy milk" when you arrive, or "Lock the door" when you leave. Choose how large the area is, and a day and time if you want.
- **Reminders at a time:** once or every day.
- **Voice typing:** say "Wake me up 10 minutes before Majestic" or "Remind me to buy milk when I reach Indiranagar". You check it before it starts.
- **Your sound:** choose a ringtone or a music file, and a vibration pattern.
- **Other countries:** arrival times and reminders use the clock at the place, not only your phone's.

Your places, alarms and reminders stay on your phone. Search text and map positions go to the map services listed below.

## Code

| Folder | What is in it |
|---|---|
| `android` | Android app, Java |
| `ios` | iPhone app, Swift |
| `shared` | Voice test sentences used by both apps |

The rule for when to ring is in `Eta.java` and `Eta.swift`. The voice rules are in `Voice.java` and `Voice.swift`. Change both sides together.

### Build for Android

Needs JDK 17 and the Android SDK (platform 35).

```
cd android
./gradlew assembleRelease
```

Release builds are signed with the local debug key. Use your own key before putting the app in a store.

### Build for iPhone

Needs a Mac with Xcode 16 or later.

```
brew install xcodegen
cd ios
xcodegen
open ReachAlarm.xcodeproj
```

Choose your team under Signing, then run it on your iPhone.

## Services

Android: OpenFreeMap and OpenStreetMap (map), Photon (search), routing.openstreetmap.de (road distance), Esri (satellite), Google Play services (location). iPhone: Apple Maps. The free servers are for light use; use your own before a large release.

Time zones on Android come from [LatLongToTimezone](https://github.com/drtimcooper/LatLongToTimezone) by Tim Cooper (MIT, see `shared/TimezoneMapper-LICENSE.md`).

## Contributors

Shreenidhi HD

## Licence

[MIT](LICENSE)
