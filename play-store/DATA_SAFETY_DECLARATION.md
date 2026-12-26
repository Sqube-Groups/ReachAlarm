# Reach Alarm: Data safety answers

For **App content > Data safety**. Rules: [Data safety form](https://support.google.com/googleplay/android-developer/answer/10787469).

| Data | Leaves the phone? | Evidence |
|---|---|---|
| Approximate location | Yes | Search sends the map position rounded to about 1 km (`Search.java`) |
| Precise location | Yes | The position on a journey and goes to the routing server; addresses are looked up by Android |
| Other actions or search history ("In-app search history") | Yes | Search words go to Photon and the Android geocoder |
| Purchase history | No | Google Play handles it. The app keeps a fingerprint on the phone only. |

## Answers

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | Yes |
| Is all data encrypted in transit? | Yes, HTTPS only |
| Can users ask for their data to be deleted? | No. We hold no data. (Uninstalling deletes what is on the phone.) |
| Collected? | Yes, for the three types above. In this form, data that leaves the phone counts as collected, even if it does not come to us. |
| Shared? | No, under the form's exception for an action the user starts and expects (searching, asking for a route). **Please confirm.** If you prefer the most careful answer, choose Yes: "App functionality". |
| Processed ephemerally? | No. The outside servers may keep logs. |
| Required or optional? | Optional: users can refuse location and still use reminders at a time. |
| Purpose | App functionality only |

## Google's Billing Library

It contains Google's own logging parts (`com.google.android.datatransport`), which can send technical information to Google. Before you send the form, look up `com.android.billingclient:billing` in the [Google Play SDK Index](https://play.google.com/sdks) and add what Google lists there, for example diagnostics. I could not confirm that list.

Everything else in the app was checked in the source: no analytics, no ads, no advertising ID, no contacts, files, camera or microphone (voice typing uses the phone's own speech app).
