# Reach Alarm

Wakes you before your stop, and reminds you at places. For Android and iPhone. No ads, no account. On Android, optional support payments go through Google Play and unlock nothing except a small badge.

## Download

**[Download for Android](https://github.com/Sqube-Groups/ReachAlarm/raw/main/apk/ReachAlarm-1.1.apk)** (version 1.1, 25 MB, Android 8.0 or later)

There is no iPhone download yet. Apple requires a developer account to share an app, so for now you build it yourself on a Mac (see below).

After installing, allow location and notifications when asked. For reminders at places, choose **Allow all the time** for location. If your phone stops apps to save battery, set Reach Alarm to **Unrestricted**.

## Screenshots

**Android**

| Alarms | Repeat on chosen days | Choose a place | On the way | Ringing |
|---|---|---|---|---|
| ![List of alarms with the next one on top](docs/android-home.png) | ![Reminder set for chosen weekdays](docs/android-repeat.png) | ![Map with an area around Cubbon Park](docs/android-place.png) | ![Time and distance left on a journey](docs/android-journey.png) | ![Full-screen alarm with a Stop button](docs/android-ringing.png) |

**iPhone**

| Alarms | Repeat on chosen days | Choose a place | On the way | Ringing |
|---|---|---|---|---|
| ![List of alarms with the next one on top](docs/iphone-home.png) | ![Reminder set for Monday and Friday](docs/iphone-repeat.png) | ![Map with an area around Cubbon Park](docs/iphone-place.png) | ![Time and distance left on a journey](docs/iphone-journey.png) | ![Full-screen alarm with a Stop button](docs/iphone-ringing.png) |

## What it does

- **Travel alarm:** choose a stop and it rings 10 minutes, or 2 km, before you get there. The time comes from your real speed, stops and traffic included. If the location signal is lost, it still rings by estimate.
- **Reminders at places:** "Buy milk" when you arrive, or "Lock the door" when you leave. Choose how large the area is, and a day and time if you want.
- **Reminders at a time:** once, every day, on chosen weekdays, or every month.
- **Everything in one list:** what rings next is on top, and one tap shows only the repeating ones. Reminders at places can repeat too, every time or on chosen days.
- **Voice typing:** say "Wake me up 10 minutes before Majestic" "Remind me to buy milk when I reach Indiranagar" or "Remind me to drink water every day at 8 am". You check it before it starts.
- **Your sound:** choose a ringtone or a music file, and a vibration pattern.
- **Maps on Android:** roads, satellite with roads, hills, and dark. Small village roads are drawn early and clearly.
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

Needs JDK 17 and the Android SDK (platform 36).

```
cd android
./gradlew assembleRelease
```

From the main folder, `python3 release.py` runs the tests and checks, then writes the signed bundle for Google Play and an APK to `play-store/artifacts`. It never uploads anything.

The signing key and its password stay outside the project, in `~/.android/reach-alarm-signing`. Back them up and never share them: updates need the same key.

From version 1.2 the app has a new ID and signing key, so it installs next to version 1.1. Alarms do not move over.

### Build for iPhone

Needs a Mac with Xcode 16 or later.

```
brew install xcodegen
cd ios
xcodegen
open ReachAlarm.xcodeproj
```

Choose your team under Signing, then run it on your iPhone.

### Tests

Every push builds both apps and runs pretend journeys on a virtual Android phone and a simulated iPhone: ringing by time and by distance, with the screen off or the app in the background, and reminders on arrival. They also add and change repeating reminders. The Android tests also cover a lost signal and a restart. The Android test build installs as a separate app, `com.sqube.reachalarm.dev`, so it can also run on your own phone without touching your alarms.

## Limits

- iPhone apps can't use the phone's built-in ringtones, so the iPhone app has its own four and can add music files.
- On iPhone, a reminder at a time rings for about 30 to 90 seconds unless you open it, and one phone can watch 20 places at once.
- On Android, reminders at places need **Google Location Accuracy** to be on (Settings > Location > Location services).
- The Android map comes from OpenStreetMap, which volunteers make. A small road that is missing there is missing here; the satellite map helps.
- Full sentences by voice are understood in English. In other languages you can speak a place name.
- Don't rely on it alone when missing a stop would be serious.

## Services

Android: OpenFreeMap and OpenStreetMap (map), Photon (search), routing.openstreetmap.de (road distance), Esri (satellite and hills), Google Play services (location). iPhone: Apple Maps. The free servers are for light use; use your own before a large release.

Time zones on Android come from [LatLongToTimezone](https://github.com/drtimcooper/LatLongToTimezone) by Tim Cooper (MIT, see `shared/TimezoneMapper-LICENSE.md`).

## Contributors

Shreenidhi HD

## Licence

[MIT](LICENSE)
