# Reach Alarm 1.2: test report

26 December 2026. Only what was really run is marked PASS or FAIL.

| Test | Result | Notes |
|---|---|---|
| Unit tests | PASS | Travel time, voice, repeat tests |
| Lint (code check) | PASS | release.py |
| Release bundle and APK build, signature, 16 KB alignment | PASS | release.py |
| Rings by time with the screen off | PASS | journey test |
| Rings by distance, and snoozes | PASS | journey test |
| Rings when the signal is lost | PASS | journey test |
| Safety alarm stays quiet while the signal is fine | PASS | journey test |
| Reminder at a time | PASS | journey test |
| Journey carries on after a restart | PASS | journey test |
| Alarm page opens with the screen off | PASS | journey test |
| Main screens and voice sentences | PASS | journey test |
| Repeating reminders | PASS | journey test |
| Daily reminder rings and is set for tomorrow | PASS | journey test |
| Reminder on arrival | PASS | journey test. It failed while Google Location Accuracy was off, and passed after turning it on. The app tells the user to turn it on. |
| Opens offline, 150% text | PASS | flight mode |
| About page | PASS | Android 16 emulator, 16 KB pages |
| Sideways phone | NOT RUN | the app is set to stay upright on phones |
| A real journey on a bus or train | NOT RUN | the tests use pretended positions |
| Dark mode | NOT RUN | not repeated for this version |
| Release APK on a real phone | NOT RUN | the emulator used the test build, because the release has ARM code only. **Do this before internal testing.** |
| Tablets, foldables, small phones | NOT RUN |  |
| Android 8 to 15 | NOT RUN | only Android 16 was used |
| Update from the older GitHub version | NOT APPLICABLE | the app ID and key are new, so both can be installed |

## Memory

111 MB (total PSS) in the test build, measured once with `dumpsys meminfo` on the emulator. Google measures its own figures on real phones, so treat this as a rough guide.

## Payments

Payments are left out of this version. The payment code is kept for later. With payments turned on, its 16 unit tests passed on 26 December 2026. No real payment was made.

## Still to do by people

- Set a travel alarm on a real bus or train trip and keep the screen off
- Set one by distance (2 km)
- Make a place reminder for home and one for leaving work
- Make a daily reminder and one for chosen weekdays
- Use voice typing for one alarm
- Change the ringtone and the vibration
- Restart the phone with an alarm set
- Ride through an area with a weak signal
- Refuse the location permission, then try to make an alarm
