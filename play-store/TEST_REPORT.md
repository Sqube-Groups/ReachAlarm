# Reach Alarm 1.2: test report

26 December 2026. Only what was really run is marked PASS or FAIL.

| Test | Result | Notes |
|---|---|---|
| Unit tests | PASS | Travel time, voice, repeat and Support tests |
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
| About and Support pages | PASS | Android 16 emulator, 16 KB pages |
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

| Case | Result | How |
|---|---|---|
| Successful payment | PASS | unit test with a pretend Google Play |
| Cancelled | PASS | unit test with a pretend Google Play |
| Waiting for the bank, then approved | PASS | unit test with a pretend Google Play |
| Waiting, then declined | PASS | unit test with a pretend Google Play |
| Failed | PASS | unit test with a pretend Google Play |
| Same amount paid again | PASS | unit test with a pretend Google Play |
| Network lost while finishing | PASS | unit test with a pretend Google Play |
| App closed during payment | PASS | unit test with a pretend Google Play |
| Same payment reported twice | PASS | unit test with a pretend Google Play |
| Refunded before it was finished | PASS | unit test with a pretend Google Play |
| Fake or foreign payment | PASS | unit test with a pretend Google Play |
| Google Play missing, or no products | PASS | unit test with a pretend Google Play |
| Support page without products | PASS | emulator |
| Real test purchases of all four amounts | PENDING | needs products and a licence tester |
| Refund after the payment was finished | PENDING | the badge stays, see SECURITY_AUDIT.md |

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
