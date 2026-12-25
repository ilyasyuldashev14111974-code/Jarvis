---
name: android-screen-assistant
description: Design and implement user-consented Android screen viewing and guided interaction for AbuZar/Jarvis. Use when the user wants Jarvis or a connected assistant to see the phone screen, explain what is visible, and help navigate settings or app setup.
---

# Android Screen Assistant (AbuZar)

## Goal
Enable a user-controlled workflow in which the Android owner can share the current screen with an authorized assistant, receive guidance about visible controls, and optionally approve specific taps or text entry. This skill is a development and operation guide; it does not itself grant screen access or create remote-control capability.

## Mandatory consent and privacy
- Never capture or transmit the screen until the user explicitly starts a sharing session and Android's system MediaProjection consent is granted.
- Show a persistent in-app indicator while screen sharing or remote interaction is active, with an obvious Stop Sharing control.
- Explain that notifications, messages, account details, passwords, payment screens, and other private content may appear. Pause capture on password, PIN, payment, authentication, and other sensitive screens; never collect or store credentials or one-time codes.
- Do not silently enable Accessibility, MediaProjection, microphone, camera, or notification permissions. Explain each permission and let the user enable it in Android Settings.
- Require a fresh, explicit user approval before each remote tap, swipe, or text-entry action. Do not automate security prompts, permission grants, purchases, financial actions, or account recovery.
- Keep image frames ephemeral by default. Do not save screenshots unless the user explicitly asks.

## Architecture to investigate before coding
1. Inspect the existing Flutter app, Android `MainActivity`, navigation, networking, and permission patterns before editing.
2. Use Android MediaProjection for screen capture. Android must display its system consent dialog; handle foreground-service requirements and lifecycle changes for the target SDK. Create only one VirtualDisplay per MediaProjection session (Android 14+ restriction), keep its ImageReader active, and process frames only after a user-triggered Capture action.
3. For guided interaction, investigate an Android `AccessibilityService` with only the minimum required capabilities. The user must enable it manually in system Accessibility settings. Do not use hidden APIs, root, ADB hacks, or bypass Android safeguards.
4. Prefer a secure, authenticated, local-session transport between the Android app and the AbuZar dashboard. Bind to loopback or an explicitly selected trusted network interface; never expose an unauthenticated screen stream to the public internet.
5. Provide a manual mode first: start a consented MediaProjection session, use a persistent notification with Capture and Stop actions, capture one frame only on request, then open Android's share sheet so the user can choose ChatGPT. A transparent foreground Activity may be used for the share handoff; do not launch a chooser directly from a background service.
6. Keep screen viewing separate from control. A screenshot does not imply permission to tap. Add an approval overlay that names the proposed action and target before executing it.

## Implementation sequence
- Phase 0: Audit existing code and write a short plan; do not replace working voice, localization, or dashboard code.
- Phase 1: Add an explicit Start Screen Share flow using MediaProjection consent, one persistent foreground notification, a single reusable VirtualDisplay, and on-demand single-frame sharing through Android's share sheet. The user selects ChatGPT manually.
- Phase 2: Add secure frame delivery to the authenticated AbuZar dashboard, with session token, short timeout, and no persistent storage.
- Phase 3: Add optional AccessibilityService support for user-approved taps and swipes. Include a visible pending-action confirmation and cancellation.
- Phase 4: Test on the actual Android device: consent denial, app backgrounding, screen lock, rotation, network loss, Stop Sharing, sensitive-screen pause, and revoked permissions.

## Engineering requirements
- Preserve the project identity: AbuZar app, Jarvis assistant. Do not reintroduce Ultron branding or merge duplicate projects.
- Back up every file before editing and keep changes minimal.
- Use Russian user-facing labels and explanations by default. Keep strings localizable.
- Handle Android API-level differences and foreground-service declarations correctly.
- Avoid continuous high-frequency capture by default; use on-demand frames or a low frame rate with explicit user consent.
- Do not claim that ChatGPT can see the screen until an image/frame is actually delivered into the active conversation or supported visual input channel.
- Do not claim remote taps work until a real-device test confirms them.

## Definition of done
- User starts sharing through a clear UI action and Android system consent.
- The foreground service shows a persistent notification; its Capture action opens a transparent foreground handoff Activity, which receives one frame and launches the Android share sheet.
- A single VirtualDisplay is reused for the whole MediaProjection session; frames are discarded unless the user requested one.
- The current screen can be captured and viewed by the user; the assistant receives a frame only through a verified supported channel.
- Sharing can be stopped immediately and terminates capture/transport.
- Remote interaction is optional, visibly indicated, and individually approved by the user.
- Sensitive screens are excluded or paused, and no credentials or screenshots are retained by default.
- Tests and a concise user guide document setup, permissions, limitations, and stopping the session.
