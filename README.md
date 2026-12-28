# WiFi Data Counter (Android APK)

A lightweight, simple Android app that tracks **live Daily & Monthly MB/GB usage on a specific Wi-Fi (SSID)**, shows **remaining balance** based on your limits, includes a **draggable compact Floating Overlay icon** with an **ON/OFF toggle**, and supports a **Home Screen Widget**.

## Features
- **Specific Wi-Fi Tracking**: Track only your chosen Wi-Fi SSID (or leave blank to track any Wi-Fi). Auto-detects the currently connected Wi-Fi with one tap.
- **Live Daily & Monthly Usage**: Real-time MB/GB tracking with live speed (`KB/s` / `MB/s`) and progress bars.
- **Limits & Remaining Balance**: Set your Daily and Monthly limits in MB and immediately see how much data is left (color-coded green / amber / red).
- **Compact Floating Overlay Icon**: Small draggable overlay pill showing **Today's Usage (`T:`)** and **Monthly Remaining (`L:`)** over any app, with an **ON/OFF switch** in the app and in the persistent notification.
- **Home Screen Widget**: Add from your phone's widget picker or tap **Add Widget to Home Screen** directly inside the app.
- **Manual Adjustment & Reset**: Adjust already-used MB or reset Today / Month anytime.
- **Auto-start after Reboot**: Keeps tracking automatically after restarting your phone.

## Download APK
Go to the **Releases** page of this repository to download the latest built APK (`WiFiDataCounter-v1.0.0.apk`).

## First-time Setup on Phone
1. Install `WiFiDataCounter-v1.0.0.apk` (allow *Install unknown apps* if prompted).
2. Open **WiFi Data Counter**.
3. Grant **Location** permission (required by Android to read the Wi-Fi SSID name) and ensure Location toggle is ON.
4. Enter or tap **Use Current** to pick your Wi-Fi, set Daily & Monthly limits, and tap **Save Settings**.
5. Turn ON **Floating Screen Overlay** (grant *Display over other apps* when prompted).
6. Tap **Add Widget to Home Screen** to pin the live widget.

## Build Automatically via GitHub Actions
Every push to `main` builds the APK automatically using `.github/workflows/build-apk.yml` and publishes it to the GitHub Release page.
