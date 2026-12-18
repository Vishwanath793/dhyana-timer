# Dhyana Timer (ಧ್ಯಾನ) – Android meditation timer

A battery-friendly meditation timer. When the time is up it rings a bell and says, in Kannada:

> ನಿಮ್ಮ ಏಕಾಗ್ರತೆಯ ಪ್ರಯತ್ನ ತುಂಬಾ ಚೆನ್ನಾಗಿ ಮಾಡಿದಿರಿ. ಈಗ ನಿಮ್ಮ **{min}** ನಿಮಿಷಗಳ ದೀರ್ಘವಾದ ಏಕಾಗ್ರತೆ ಮುಕ್ತಾಯಗೊಳಿಸಬಹುದು.

`{min}` is spoken as the session length in Kannada words (5 → ಐದು, 20 → ಇಪ್ಪತ್ತು, 30 → ಮೂವತ್ತು, 45 → ನಲವತ್ತೈದು …).

## Features
- Quick buttons (5, 10, 15, 20, 30 min by default): tap **+** to add your own, press and hold to remove; plus −/+ and a custom time from 1 to 180 min
- **Several timers at once**: while one is running, tap **Add another timer** to start another (up to 5). Each counts down, rings and can be paused or ended on its own
- End sound: Bell + Kannada voice · Kannada voice only · Beep + voice · **your own recorded voice** · Bell only · Beep only
- Kannada voice from the phone's text-to-speech (offline voice preferred), with voice picker, speed and pitch
- Editable announcement text; say it once, twice or three times
- Bell tones (singing bowl, temple bell, soft chime, digital beep), 1–3 strikes, volume
- Rings even on silent (alarm channel), optional vibration
- Preparation countdown, start bell, interval bells (every 1–15 min)
- **Focus notes**: short Kannada reminders spoken during the timer to pull the mind back to focus. By default every 33% (a 30 min timer hears one at 10 min and one at 20 min), only for timers longer than 5 min. Choose every 50/33/25/20%, the minimum length, in-turn or random order and a soft bell before each note. Edit, add or delete notes; `{left}` speaks the minutes still to go. The marks show as dots on the timer ring
- Optional Do Not Disturb during the session (restored afterwards)
- Pause, resume and end each timer from the app or from its own notification
- Today / streak / total statistics
- Themes: Night (AMOLED black), Midnight blue, Forest, Dawn (light)

## Battery design
- No background service ticks. However many timers run, one system alarm (`setAlarmClock`) is pending for the next bell of any of them; it fires even in Doze.
- When a bell is due, a short-lived service plays it (a few seconds, short wake lock), then stops.
- The on-screen countdown updates once per second only while visible; the notification countdown is drawn by Android.
- Bells are synthesised in code, so the app ships no audio files.

## Kannada voice on the phone
The app uses the phone's text-to-speech. If the settings screen says the Kannada voice is missing, tap
**Download Kannada voice** (Google Speech Services → Kannada), once, on Wi-Fi. It then works offline.

## Build
Requires JDK 17 and the Android SDK (platform 35).

```
gradlew assembleRelease
```
The APK is written to `app/build/outputs/apk/release/app-release.apk`. Copy it to the phone and open it to install
(allow "Install unknown apps" for your file manager).
