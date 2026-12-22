# Flighty-Lite — $0/Month Personal Setup Guide

This guide walks through setting up both `/backend-poller` (GitHub Actions + AirLabs + `adsb.lol` + FCM) and `/android-app` (sideloaded Android APK) for **$0/month** with **no credit card required**.

---

## 1. Get a Free AirLabs API Key (1,000 req/mo, No Card)

1. Sign up at [AirLabs](https://airlabs.co/) (email only — no credit card required).
2. Copy your free API key from the AirLabs dashboard. You will use it as:
   - `AIRLABS_API_KEY` in GitHub Secrets (for automated background polling)
   - *(Optional)* In the Android app's **Settings** screen for on-demand manual refresh.
3. Live aircraft/inbound telemetry via **`adsb.lol`** is enabled automatically with no API key required.

---

## 2. Create a Free Firebase Project & Download `google-services.json`

1. Go to the [Firebase Console](https://console.firebase.google.com/) and create a new project (Spark / free plan; Google Analytics not required).
2. Add an **Android app** to the project:
   - **Android package name:** `com.flightylite.app`
   - Click **Register app**, then download `google-services.json`.
3. Place the downloaded file at:
   ```text
   android-app/app/google-services.json
   ```
   *(See `android-app/app/google-services.json.example` for the expected path and structure.)*
4. Generate a **Firebase Service Account** key for the backend poller (FCM HTTP v1 API):
   - In Firebase Console, open **Project Settings -> Service accounts**.
   - Click **Generate new private key** and download the JSON file.
   - Keep the full JSON contents ready for the `FCM_SERVICE_ACCOUNT_JSON` GitHub Secret.

---

## 3. Build & Sideload the Debug APK via `adb install`

1. Open `android-app/` in **Android Studio** (or build from the command line with Gradle / JDK 17+):
   ```bash
   cd android-app
   ./gradlew assembleDebug
   ```
   *(On Windows PowerShell: `.\gradlew.bat assembleDebug` or build via Android Studio -> **Build -> Build APK(s)**.)*
2. Enable **Developer Options** and **USB Debugging** on your Android phone, then connect it via USB.
3. Sideload the APK:
   ```bash
   adb install -r android-app/app/build/outputs/apk/debug/app-debug.apk
   ```
4. Launch **Flighty-Lite** on your phone and grant notification permission when prompted.

---

## 4. Wire the FCM Token into GitHub Secrets

1. In the **Flighty-Lite** Android app, open **Settings**.
2. Tap **Copy** next to your **FCM Registration Token**.
3. Push this repository to GitHub (make it **public** if you want GitHub Free's built-in 10-minute `schedule` cron; if **private**, trigger `workflow_dispatch` via a free service like [cron-job.org](https://cron-job.org/)).
4. In your GitHub repo, go to **Settings -> Secrets and variables -> Actions -> New repository secret** and add:

| Secret Name | Value |
| --- | --- |
| `AIRLABS_API_KEY` | Your free AirLabs API key from Step 1 |
| `FCM_SERVICE_ACCOUNT_JSON` | Full contents of the Firebase service account JSON from Step 2 |
| `FCM_DEVICE_TOKEN` | The FCM token copied from the Android app's Settings screen |

5. Add your upcoming flights to `backend-poller/flights.json` (e.g., `[{"ident": "AI101", "date": "2026-12-24", "active": true}]`) and push.
6. Test end-to-end by running **Actions -> Poll Flights -> Run workflow** in GitHub.
