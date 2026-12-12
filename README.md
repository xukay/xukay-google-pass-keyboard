# Pass Keyboard

An Android keyboard (Android 11+) that puts your Google Password Manager logins in the keyboard.

## How it works

- **Suggestion chips (the main way).** Android lets the autofill service send saved logins to the
  keyboard ("inline suggestions"). With Google as the autofill service, your saved logins for the
  current app or site show as chips at the top of this keyboard. Tap one and Google fills the
  username and password itself. The password never passes through this keyboard.
- **🔑** opens Google Password Manager. Copy a password there, come back, and tap **📋**.
  Google publishes no way to open it, so the keyboard looks for its screen in Google Play
  services on your phone. If 🔑 opens the wrong thing, **long-press 🔑** to try the next option
  (Password Manager screens, then Passwords & accounts settings, then passwords.google.com).
  Your last choice is remembered.
- **📋** pastes the clipboard into the field, then clears the clipboard.
- **🌐** switches back to your normal keyboard.

## Why it can't just ask Google for any password

Android doesn't let ordinary apps read Google Password Manager. Credential Manager only gives an app
the passwords saved for that app. Only privileged browsers may ask for a website's passwords, and an
autofill service only fills fields, it doesn't give passwords to the keyboard. That's why the
keyboard works through chips, plus copy and paste as a backup.

## Build

- **Android Studio:** open this folder, then Run (or Build › Build APK).
- **Command line** (Android SDK installed, `ANDROID_HOME` set): `./gradlew assembleDebug` creates
  `app/build/outputs/apk/debug/app-debug.apk`.
- **GitHub:** push this folder to a repository. The *Build APK* workflow uploads the APK as an artifact.

## Setup on the phone

1. Install the APK and open **Pass Keyboard**.
2. Turn on the keyboard (Settings › System › Keyboard › On-screen keyboard), then switch to it.
3. Set the autofill service to **Google** (Settings › Passwords, passkeys & accounts › Preferred
   service, or System › Languages & input › Autofill service on older versions).
