# FocusLock

A minimal dark Android app that blocks the apps that steal your attention,
with an unbreakable challenge mode and daily screen-time tracking.

## Features
- Daily block window with chosen days and apps
- 24-hour lock: nothing can be changed or cancelled until it ends
- Challenge mode (up to 60 days): non-stop blocking that ignores phone clock changes
  and locks the app's own Accessibility and uninstall screens
- Daily tracking: unlocks, blocked attempts, screen time, per-app usage
- Daily star rating and a 7-day graph
- Reward messages for every completed challenge day
- Your own motivation photo, chosen once and kept on your phone

## Privacy
FocusLock has no internet permission. All data stays on your device.

## Permissions
- **Accessibility service:** detects when a blocked app opens so it can be covered.
- **Usage access:** reads screen time and app usage for the daily report.

## Install
1. Download the APK from the Releases page.
2. Allow installs from your browser or file manager when asked.
3. Enable FocusLock in Settings → Accessibility.
   If the toggle is greyed out: Settings → Apps → FocusLock → ⋮ → Allow restricted settings.

## Build from source
Open the project in Android Studio and press Run. Requires Android 8.0 (API 26) or newer.

## Limitations
Android always lets the phone's owner disable accessibility services or uninstall apps
(or use safe mode or a factory reset). FocusLock adds friction, not an unbreakable wall.

## License
MIT