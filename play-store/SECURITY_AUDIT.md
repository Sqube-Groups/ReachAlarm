# Reach Alarm: security audit

26 December 2026. Source and release build checked against the OWASP MASVS areas that apply. This was a review by an AI assistant, not an independent penetration test.

| Area | Result | Notes |
|---|---|---|
| Parts open to other apps | PASS | MainActivity only (launcher, and text shared from other apps). The alarm page, services and receiver are private. |
| Shared text from other apps | PASS | Only put into the search box. Links are opened over HTTPS, and only Google addresses are followed. |
| Web pages inside the app | NOT APPLICABLE | none |
| Network | PASS | HTTPS only. Unencrypted traffic is off. |
| Storage | PASS | App-private settings: alarms, reminders, saved and recent places, sound choices. Excluded from backup. |
| Secrets in the code | PASS | None found. |
| Signing files | PASS | Outside the project. Git ignores key files. |
| Logs | PASS | No positions, names or searches in the release logs. |
| Debugging | PASS | off in the release |
| Pending intents | PASS | Fixed, except the one that Google must fill in for geofences. |
| Library holes | PASS | osv.dev, checked by release.py on 26 December 2026 |
| Payments | NOT APPLICABLE | left out of this version |

## Remaining risks

| Risk | Severity | Note |
|---|---|---|
| Saved places could be read on a rooted or unlocked phone | Low | normal for Android apps; protected by the phone's lock |
