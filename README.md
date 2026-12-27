# BeingFit Gym — Android App

Native Android WebView app wrapping the live **BeingFit Gym Management System** ([https://beingfitgym.lovestoblog.com/](https://beingfitgym.lovestoblog.com/)) so the app looks and behaves **identically** to the website and updates automatically whenever the website updates.

## Features
- **100% Same as Website:** All roles (`Admin`, `Member`, `Trainer`, `Dietician`), dashboards, plans, attendance, payments, and OTP password reset.
- **Persistent Login Sessions:** Cookies & DOM storage persist across app restarts.
- **Photo / File Uploads:** Supports `<input type="file">` inside the app (`onShowFileChooser`).
- **Branded Dark/Gold UI:** Custom BeingFit launcher icons (`logo.png`), dark `#050505` theme, gold `#FFBF00` progress bar & splash loader.
- **Pull-to-Refresh:** Swipe down at the top of any page to reload.
- **Smart Back Button:** Navigates backward inside the app and prompts double-tap to exit on home.
- **Offline Screen:** Friendly dark/gold retry screen when internet is disconnected.
- **HTTPS Security:** Enforces HTTPS (`usesCleartextTraffic="false"`), opens `tel:` / `mailto:` / `whatsapp:` / external links safely outside the app.

## Download Ready APK (Built Automatically)
1. Go to the **Actions** tab of this repository.
2. Open the latest **Build Android APK** workflow run (green checkmark).
3. Download **`BeingFitGym-APK`** under **Artifacts**.
4. Unzip it on your Android phone and install **`BeingFitGym.apk`** (allow *Install from unknown sources* when prompted).

## Open / Build Locally in Android Studio
1. Open this folder in **Android Studio** (Jellyfish or newer).
2. Let Gradle sync automatically.
3. Click **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Find the APK at `app/build/outputs/apk/debug/app-debug.apk`.
