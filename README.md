# Screen Semantic Scanner

Native Android MVP written in Kotlin + Jetpack Compose. It exposes a floating overlay bubble and scans the current screen only when the user taps `Scan current screen` from that bubble.

## Privacy and Safety Rules

- No continuous screen dumping from `onAccessibilityEvent`.
- `AccessibilityService` reads `rootInActiveWindow` only through explicit overlay scan action.
- No network API, no server upload, no hardcoded API key.
- No auto-click, no text input, no gesture dispatch, no control of other apps.
- Raw screen text is not logged by default.
- Sensitive patterns are redacted before JSON display/copy.
- OTP/password/token/API key/private key/card findings set `privacyLevel = BLOCK_CLOUD`.

## Build

Open this folder in Android Studio, let Gradle sync, then run the `app` configuration.

CLI build when Gradle is available:

```bash
./gradlew :app:assembleDebug
```

If the project is opened outside this machine, update `local.properties` or let Android Studio recreate it with your Android SDK path.

## Permission Flow

1. Launch the app.
2. Accept the Accessibility disclosure.
3. Tap `Open Accessibility Settings`, enable `Screen Semantic Scanner`.
4. Return to the app.
5. Tap `Request Overlay Permission`, grant draw-over-other-apps permission.
6. Start the floating bubble from the app.
7. Move to Messenger, Zalo, Chrome, or another app.
8. Tap the floating `SS` bubble and choose `Scan current screen`.

## Testing

Conversation screen:

- Open a Messenger/Zalo-like thread with visible messages.
- Tap `SS` > `Scan current screen`.
- Return to the app or choose `Copy last JSON` from the bubble.
- Expected: `screenType` should lean toward `CONVERSATION`, blocks should contain left/right message-like groups, and `conversation.messages` should contain up to 20 visible messages.

Web page:

- Open Chrome on a normal article/documentation page.
- Tap `SS` > `Scan current screen`.
- Expected: `screenType` should lean toward `WEB_PAGE`, `webPage.title`, `urlLikeText`, and `mainTexts` should be populated when visible text allows it.

Sensitive text:

- Test with sample text containing an email, Vietnamese phone, OTP phrase, token query parameter, or card-like number.
- Expected: JSON contains placeholders such as `[REDACTED_EMAIL]`, `[REDACTED_OTP]`, or `[REDACTED_SECRET]`; `privacy.findings` contains SHA-256 hashes instead of original sensitive values.

## Main Files

- `ScreenAccessibilityService`: metadata-only event listener, manual scan entrypoint.
- `FloatingBubbleService`: draggable overlay bubble and scan menu.
- `ScannerCommandBus`: in-process command bus, pause/debounce/timeout/last-result state.
- `ScanCurrentScreenUseCase`: collector, filter, grouper, classifier, parser, privacy guard, serializer.
- `SensitiveDataDetector`, `Redactor`, `PrivacyGuard`: local privacy layer.
