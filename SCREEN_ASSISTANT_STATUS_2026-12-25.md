# AbuZar screen assistant — 2026-12-25

## Implemented in source

- Added a **Помощь по экрану** entry in the home screen toolbar.
- The page requests Android notification permission, then launches the system MediaProjection consent dialog.
- Added a MediaProjection foreground service with a persistent notification containing **Снимок** and **Остановить** actions.
- The service creates one VirtualDisplay per projection session and only processes a frame after the user presses **Снимок**.
- A transparent foreground activity receives the frame and opens Android's share sheet; the user chooses ChatGPT manually.
- Frames are kept in the app cache temporarily and deleted after 30 minutes. No public stream or automatic upload is created.
- No remote taps or typing were added.

## Important limitations

- This is on-demand screenshot sharing, not continuous live screen streaming.
- ChatGPT receives the image only after the user chooses ChatGPT in Android's share sheet. The image may open in a new ChatGPT conversation.
- The user must avoid password, PIN, payment, and verification-code screens.
- Actual Android device testing is still required, including the MediaProjection prompt, notification actions, share-sheet handoff, and Stop action.

## Validation

- Android manifest and resource XML parsed successfully.
- Static checks confirmed the MediaProjection permission/service type, one VirtualDisplay creation site, notification Capture/Stop actions, and foreground share-sheet activity.
- `git diff --check` passed.
- Flutter, Dart, Kotlin compiler, and Gradle are not installed in the current Termux environment. No APK was built or installed in this step.

## Next step

Build the Android APK using a machine or CI environment with Flutter and Android SDK installed, install it on the phone, and perform real-device validation before relying on the feature.
