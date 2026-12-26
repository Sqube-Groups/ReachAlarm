# Reach Alarm: security audit

26 December 2026. Source and release build checked against the OWASP MASVS areas that apply. This was a review by an AI assistant, not an independent penetration test.

| Area | Result | Notes |
|---|---|---|
| Parts open to other apps | PASS | MainActivity only (launcher, and text shared from other apps). The alarm page, services and receiver are private. |
| Shared text from other apps | PASS | Only put into the search box. Links are opened over HTTPS, and only Google addresses are followed. |
| Web pages inside the app | NOT APPLICABLE | none |
| Network | PASS | HTTPS only. Unencrypted traffic is off. |
| Storage | PASS | App-private settings: alarms, reminders, saved and recent places, sound choices. Excluded from backup. |
| Secrets in the code | PASS | None found. The Play licence key is public by design. |
| Signing files | PASS | Outside the project. Git ignores key files. |
| Logs | PASS | No positions, names or searches in the release logs. |
| Debugging | PASS | off in the release |
| Pending intents | PASS | Fixed, except the one that Google must fill in for geofences. |
| Library holes | PASS | osv.dev, checked by release.py on 26 December 2026 |
| Payments | PASS | see below |

## Payments

- Google Play shows the payment page. The app never sees card or bank details.
- Every payment is checked with Google's signature before the badge is given. Without the licence key, the app offers no payments at all.
- Each payment is counted once. Only a SHA-256 fingerprint of it is kept.
- Payments that are waiting, cancelled or failed give nothing.

**Why there is no server:** Google recommends checking payments on a server. Here a payment only unlocks a badge, so someone who tricks the app on their own phone gains nothing of value. A server would add cost, a login and personal data. If payments ever unlock something real, add a server that uses `purchases.productsv2.getproductpurchasev2` and `purchases.products.consume` first.

## Remaining risks

| Risk | Severity | Note |
|---|---|---|
| Someone changes the app on their own phone to show the badge | Low | harmless |
| After a refund the badge stays | Low | Removing it needs a server. The money is still returned. |
| Saved places could be read on a rooted or unlocked phone | Low | normal for Android apps; protected by the phone's lock |
