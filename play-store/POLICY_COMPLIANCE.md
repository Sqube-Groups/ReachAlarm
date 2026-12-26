# Reach Alarm: Google Play policies

Checked on 26 December 2026 against Google's pages. PASS is our own reading. Only Google's review can approve the app.

| Policy | Status | Notes |
|---|---|---|
| Target API | PASS | [Target API level](https://support.google.com/googleplay/android-developer/answer/11926878) |
| Payments | PASS | Only Google Play Billing. No other payment links. Called optional support, not a donation. [Payments policy](https://support.google.com/googleplay/android-developer/answer/9858738) |
| Privacy policy | PENDING | In the app and ready for https://sqube.in/privacy/reach-alarm/ |
| User data | PASS | matches DATA_SAFETY_DECLARATION.md |
| Ads | NOT APPLICABLE | none |
| Accounts and account deletion | NOT APPLICABLE | no accounts |
| Families | NOT APPLICABLE | if you choose ages 13 and over |
| Intellectual property | PASS | own icons; map credits shown on the map and in About; library licences in About |
| Health, finance, news, government, AI content | NOT APPLICABLE | none |
| Foreground services | PENDING | form and video needed. [Foreground services](https://support.google.com/googleplay/android-developer/answer/13392821) |
| Exact alarms | PASS | Allowed: its main function is an alarm. [Permissions policy](https://support.google.com/googleplay/android-developer/answer/9888170) |
| Battery saving | PASS | no direct request any more |
| Background location | PENDING | form and video needed. [Background location](https://support.google.com/googleplay/android-developer/answer/9799150) |
| Full-screen alarm | PENDING | allowed for alarm apps; fill in the form |

## Risks

| Risk | What can happen | What to do |
|---|---|---|
| High | Background location is reviewed by hand and is often refused at first. | It is only for place reminders, which the listing names. The disclosure, form text and video steps are ready. |
| Medium | Google removes geofencing as an allowed foreground-service use on 27 January 2027. | Place reminders already use Google's geofence API. The foreground service only follows a journey the user started. Say this in the form. |
| High | The satellite map uses Esri's public tile address without an Esri account. I could not confirm that Esri allows this in a published app. | Get an ArcGIS developer account and key (it has a free tier), or remove the satellite map before production. |
| Medium | The free map servers are for light use. Photon throttles heavy use, and FOSSGIS allows at most one request a second and no heavy use. If they block the app, search or roads stop working. | Watch usage in closed testing. Before a large launch, rent or run your own servers. |
| Medium | It keeps the phone awake during a journey. Google counts more than 2 hours a day in the background. | It lasts only as long as the journey. Watch "Excessive partial wake locks" in Android vitals. |
| Medium | People may rely on it too much. | The listing says not to rely on it alone. |

## Rules that changed or will change

- 31 August 2026: new apps must target API 36. [Target API level](https://support.google.com/googleplay/android-developer/answer/11926878)
- 1 February 2027: updates without 16 KB page support are blocked. [16 KB page sizes](https://developer.android.com/guide/practices/page-sizes)
- 15 February 2027: memory limits, and code shrinking for large apps. [Quality requirements from 15 February 2027](https://support.google.com/googleplay/android-developer/answer/19029379)
- 31 August 2028: Billing Library 9 must be replaced by then. [Billing Library versions](https://developer.android.com/google/play/billing/deprecation-faq)
- 27 January 2027: geofencing is no longer an allowed foreground-service use. [Foreground services](https://support.google.com/googleplay/android-developer/answer/13392821)
