# Deskpet

A small pixel fox that lives on your screen, keeps your reminders and has moods of its own.

| Folder | What it holds |
|---|---|
| `crates/core` | The pet itself: behaviour, physics, moods, planner, reminder text. No platform code. |
| `crates/android` | A thin bridge that lets the Kotlin app use the core. |
| `android` | The Android app: floating window, alarms and screens. |
| `characters/fox` | The fox: a sprite sheet and its animation list, shared by every platform. |
| `tools` | Scripts that draw the fox and make the Android icons and chime. |

`Companion` in the core runs everything at once. An app calls `advance` whenever
`next_wake` says so, draws the pet where it is told, and acts on the returned `News`.

## Android app

Needs Android 12 or newer.

- **Drag or throw** the fox. **Tap** it to pet it, or to stop an alarm. **Hold** it for the menu.
- **Drop it at the side of the screen** and it peeks out from there. Tap it to call it back.
- **Reminders** are typed the way you say them: `tea 10m`, `call mom at 5pm`,
  `drink water every hour`, `vitamins every day at 9am`, `exam 31 dec`.
- **Double-tap** the fox (or choose *Talk to me*) and speak: "open YouTube", "turn on the flashlight", "flip a coin",
  "set a timer for ten minutes", "remind me to call mom at five thirty pm", "what time is it", "go to sleep", "stop".
  This uses the phone's own speech recognition, which may send the sound to its maker, such as Google.
  The microphone is on only while the fox says "Listening...".
- Switch on *Wake up to its name* in the app to say "hey fox" instead of double-tapping. The names can be changed there.
  A small model on the phone waits for them, only while the fox is on the screen. After a restart, double-tap once first.
- "Click a photo" or "take a selfie" counts down from three and saves to the album Pictures/Deskpet,
  with a small fox in the left corner unless that is switched off.
- The fox talks in chirps, as a tiny robot, or not at all.
- While the flashlight is on, however it was switched on, the fox wears a headlamp.
- Timers and alarms repeat until stopped and also ring on the lock screen. Other reminders chime once.

### Build

The first build downloads the wake-word engine and model ([sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)),
about 75 MB, and checks their SHA-256.

Needs JDK 17 or newer, the Android SDK (platform 36, NDK 28.2.13676358) and Rust with:

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
```

Then, in `android`:

```bash
./gradlew test             # Kotlin and Rust together, on this computer
./gradlew assembleRelease  # app/build/outputs/apk/release
```

A release is signed with your own key. Create it once, keep it safe, and never commit it:
Android only installs an update if it has the same key as the version before.

```bash
keytool -genkeypair -keystore ~/deskpet.keystore -alias deskpet -keyalg RSA -keysize 3072 -validity 20000
```

Then add `deskpet.keystore=/path/to/deskpet.keystore` and `deskpet.password=...` to `~/.gradle/gradle.properties`.

### Code map

| Package | Job |
|---|---|
| `core` | `Engine` wraps the Rust pet. `Brain` is the one shared pet that everything else uses. |
| `pet` | The floating window, bubble and menu. `PetService` decides when they show. |
| `voice` | Waiting for the pet's name, listening to a sentence with the phone's speech recognition, and talking. What it means is decided in `crates/core/src/voice.rs`. |
| `camera` | Taking a photo without the camera app. |
| `device` | The flashlight and the installed apps. |
| `alarm` | Waking the phone, ringing, notifications and the lock-screen alarm. |
| `ui` | The app's own screens, made from the small building blocks in `Widgets.kt`. |

## Tests

`cargo test` covers the core and the bridge.
