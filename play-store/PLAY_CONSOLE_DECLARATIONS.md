# Reach Alarm: Play Console forms

Under **App content**. You sign these answers, so read them first.

| Form | Answer |
|---|---|
| Privacy policy | https://sqube.in/privacy/reach-alarm/ |
| Ads | No, the app has no ads |
| App access | All functionality is available without special access |
| Content rating | Category: Utility, productivity, communication or other. No violence, sexual content, bad language, drugs or gambling. No contact between users. Location is not shared with other users. **Digital purchases: Yes.** |
| Target audience | 13 and over. Appeal to children: No. **Please confirm.** |
| Data safety | DATA_SAFETY_DECLARATION.md |
| Government app | No |
| Financial features | My app does not provide any financial features. (Buying the optional support item is an in-app purchase, not a financial service.) |
| Health | No health features |
| News | No |
| Advertising ID | No |
| Account deletion | The app has no accounts |
| In-app purchases | Yes. Google shows this on the listing by itself once products are active. |
| Trader status (EU) | **Your decision.** People who earn money from an app regularly are often traders. If you choose trader, Google shows your name, address and contact details to people in the EU. Ask a tax or legal adviser if unsure. |

## Foreground services

**location**

- What it does: Follows a journey the user started, to work out the arrival time and ring before the stop. It ends when the alarm rings or the user stops it.
- If it is delayed or stopped: If delayed or stopped, the user sleeps past the stop.
- Video: Choose a stop, tap Start, lock the phone, show the notification with the distance, then the alarm.

**mediaPlayback**

- What it does: Plays the alarm sound until the user taps Stop.
- If it is delayed or stopped: If delayed or stopped, the alarm is silent.
- Video: Let an alarm ring with the screen off, then tap Stop.

## Background location

- **Main purpose of the app:** An alarm that rings before the user's stop, and reminders that ring when the user reaches or leaves a place.
- **The one feature that needs it:** Reminders at places. The user picks a place, and the app reminds them when they arrive or leave, while the app is closed. It cannot work with location only while in use.
- **Video, 30 seconds or shorter:** open the app, tap New, choose a place reminder, pick a place, show the message "Allow location all the time", tap Continue, choose "Allow all the time", save, close the app, show the reminder ringing. If there is time, also show that tapping Cancel saves nothing and that the message comes back next time. Declare only this one feature; Google rejects forms with more than one.

## Alarms

- **Exact alarm (USE_EXACT_ALARM):** The app is an alarm app.
- **Full-screen intent:** Setting an alarm. The full-screen page appears only when an alarm rings.
