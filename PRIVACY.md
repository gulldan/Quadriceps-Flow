# Quadriceps Flow privacy policy

**English** · [Русский](PRIVACY.ru.md)

Effective 30 December 2026. This policy covers the Android app Quadriceps Flow (`com.gigaflow.voice`), published by [gulldan](https://github.com/gulldan).

**The app does not collect or share your data.** Speech recognition runs on your phone. The app has no internet permission, accounts, ads or analytics, so nothing you say or type is sent to the developer or anyone else.

## What the app uses

| Data | When | Why |
| --- | --- | --- |
| Microphone audio | From the moment you tap the microphone button until you tap ✓ or ✕, turn off the service or reach five minutes | To turn your speech into text |
| The active window and text field | While the accessibility service is on | To show the button when the keyboard opens and hide it in password fields |
| The text and cursor position in that field | When you finish a dictation | To insert your words in the right place |

The app uses Android’s AccessibilityService API only for these tasks. It asks for your consent before you turn the service on. It does not save or share the text it reads from other apps, and it does not press buttons or change settings for you.

## What stays on your phone

- Up to 100 recent transcripts with their date and duration.
- Up to 20 recent recordings, including ones that could not be recognized. Recordings you cancel are not saved.
- The total number of dictations, words and minutes.
- Your settings and your consent to the accessibility disclosure.

This data is in the app’s private storage. It is excluded from Android backups and device transfers.

If a text field does not accept direct input, or you copy a transcript from history, the app puts the text on the system clipboard. Your keyboard or phone may keep or sync the clipboard under its own rules. Text you insert into another app is handled under that app’s privacy policy.

## How to delete data

- Open **More → Delete** next to an entry to delete it with its recording.
- Tap **Clear** above the history to delete all entries and recordings. The totals remain.
- Clear the app’s storage in Android settings or uninstall the app to delete everything.

You can turn off the accessibility service and microphone access in Android settings at any time.

## Changes and contact

Changes to this policy are published on this page, and its [history](https://github.com/gulldan/Quadriceps-Flow/commits/master/PRIVACY.md) is public. For questions, [open an issue on GitHub](https://github.com/gulldan/Quadriceps-Flow/issues). Issues are public, so do not include personal information.
