# Tinimals

Tiny pixel animals that live on your Android screen. They walk over your other apps, keep your reminders,
answer to their name, take your photos and have moods of their own.

The first one is a **fox**. More animals are planned, and each is just a folder of drawings: see
[Adding an animal](#adding-an-animal).

![The fox flipping a coin, wearing a headlamp, listening, and printing a photo](docs/preview.png)

- **A pet with a day of its own:** it walks, naps, plays and gets tired, and learns your usual day.
- **Reminders, timers and alarms**, a Pomodoro timer and a stopwatch, typed or spoken.
- **Voice control:** open apps, switch the flashlight on, flip a coin, ask the time or battery.
- **Photos by voice**, with the back or front camera, without opening the camera app.
- **Light:** the pet itself is written in Rust and sleeps whenever nothing moves.

[![Build the Android app](https://github.com/aman0-007/tinimals/actions/workflows/build.yml/badge.svg)](https://github.com/aman0-007/tinimals/actions/workflows/build.yml)

## Install

Download the newest APK from the [Releases](https://github.com/aman0-007/tinimals/releases) page, open it on the phone and allow the installation.
It needs Android 12 or newer. The app then lists the permissions it needs, and why.

## What is where

| Folder | What it holds |
|---|---|
| `crates/core` | The pet itself: behaviour, physics, moods, planner, reminder text. No platform code. |
| `crates/android` | A thin bridge that lets the Kotlin app use the core. |
| `android` | The Android app: floating window, alarms and screens. |
| `characters` | One folder per animal, shared by every platform, and the coin. |
| `tools` | Scripts that draw the fox and make the Android icons and chime. |

`Companion` in the core runs everything at once. An app calls `advance` whenever
`next_wake` says so, draws the pet where it is told, and acts on the returned `News`.

## Using it

- **Drag or throw** the fox. **Tap** it to pet it, or to stop an alarm. **Hold** it for the menu.
- **Drop it at the side of the screen** and it peeks out from there. Tap it to call it back.
- **Reminders** are typed the way you say them: `tea 10m`, `call mom at 5pm`,
  `drink water every hour`, `vitamins every day at 9am`, `exam 31 dec`.
- **Double-tap** the fox (or choose *Talk to me*) and speak: "open YouTube", "turn on the flashlight", "flip a coin",
  "set a timer for ten minutes", "remind me to call mom at five thirty pm", "what time is it", "go to sleep", "stop".
- Switch on *Wake up to its name* in the app to say "hey fox" instead of double-tapping. The names can be changed there.
  A small model on the phone waits for them, only while the fox is on the screen. After a restart, double-tap once first.
- "Click a photo" or "take a selfie" counts down from three and saves to the album Pictures/Tinimals,
  with a small fox in the left corner unless that is switched off.
- The fox talks in chirps, as a tiny robot, or not at all.
- While the flashlight is on, however it was switched on, the fox wears a headlamp.
- Timers and alarms repeat until stopped and also ring on the lock screen. Other reminders chime once.

## Adding an animal

An animal is a folder in `characters` with:

| File | What it is |
|---|---|
| `character.toml` | Its name, the size of a cell, and which cells make up each animation. |
| `sheet.png` | All its poses in one picture, in cells of the same size. |
| `lamp.png` | The same cells again with a headlamp, once for each of three brightnesses. |

`idle`, `walk`, `sleep`, `drag`, `fall` and `land` are required. Any other animation falls back to one of those.
The movement, moods, reminders and voice work the same for every animal. The app always shows the fox for now;
a way to choose comes with the second animal.

## Privacy

- The app has no account, no ads and no tracking, and does not use the internet itself.
- What you say after "Listening..." goes to the phone's own speech recognition, which may send it to its maker,
  such as Google.
- With *Wake up to its name* on, the microphone is on while the fox is on the screen. That sound never leaves the
  phone and is not kept. With it off, the microphone is on only while the fox says "Listening...".
- Photos stay in the phone's gallery.

## Build

The first build downloads the wake-word engine and model ([sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)),
about 75 MB, and checks their SHA-256.

Needs JDK 17 or newer, the Android SDK (platform 36, NDK 28.2.13676358) and Rust with:

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi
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

### Automatic builds

Every push to `main` runs all tests and builds the APK ([build.yml](.github/workflows/build.yml)). It is attached to
the run, and published under **Releases** if the repository has your key. Add it under
*Settings → Secrets and variables → Actions*:

| Secret | Value |
|---|---|
| `DESKPET_KEYSTORE` | The keystore as text: `base64 -w0 deskpet.keystore` |
| `DESKPET_PASSWORD` | Its password |

Without them the APK gets a throwaway key, so it cannot update an installed Tinimals.
For a new version, raise `version` in `Cargo.toml` and run `cargo build` to update `Cargo.lock`.

## Code map

Inside the code the project still has its first name, `deskpet`. The app's ID has to stay `app.deskpet`, because
Android would treat anything else as a different app.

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

`cargo test` covers the core and the bridge. `./gradlew test` covers the app on a simulated phone, and leaves pictures of it
in `android/app/build/pictures`.

## License

[MIT](LICENSE). The build also downloads [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) and its wake-word model
(Apache 2.0), which contains [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT).
