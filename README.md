# Dash
Car dashboard and home screen for a Vodafone Smart First 6 (Android 4.4.2). Package `uk.tinker.dash`.

**[Download the newest version](https://github.com/Monkeyman-1/dash/raw/refs/heads/updates/dash.apk)**

- Build: `ANDROID19=android-all-4.4_r1-robolectric-r2.jar KEYSTORE=... KEYPASS=... ./build.sh` (needs are listed in the script).
- Test: `./test.sh` after a build.
- The signing key is not in this repository and must never be. Every version has to use the same one, or phones refuse the update.
- `./publish.sh` puts a new version on the `updates` branch. The phone checks it over any connection and offers to install it.
- Includes [Conscrypt](https://github.com/google/conscrypt) 2.5.3 (Apache 2.0) and Mozilla's root certificates, because the ones in Android 4.4 are too old for GitHub.
- `Obd`, `Elm`, `Car`, `Trip`, `Recorder`, `Drive`, `Model` and `Demo` are plain Java. The rest is Android.
- Set up for a 2001 Ford Fiesta Flight, expected to use SAE J1850 PWM (ELM protocol 1).
- Needs a Bluetooth Classic ELM327 plug that supports J1850 PWM. Bluetooth LE only and Wi-Fi plugs won't connect.
- Warning limits for coolant and battery in `Model` suit a Mk5 Fiesta but are not Ford's own figures.
- `BlackBox` saves each drive in the app's private storage on the phone. Drives are never uploaded.
- The typeface is [Nunito](https://github.com/googlefonts/nunito), cut down to Latin letters (SIL Open Font License, in `assets`).
