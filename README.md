# Tinimals

Tiny pixel animals that live on your Android screen. They walk over your other apps, keep your reminders,
answer to their name, take your photos and have moods of their own.

Choose a **fox**, a **panda**, a **lion**, **Stormy** the spark squirrel, **Ember** the baby dragon, **Rusty** the robot puppy, **Gizmo** the
inventor owl, **Tocky** the time-travelling turtle, **Pockets** the magician raccoon,
**Benny**, a child who explores the world, or **Clover** the rabbit, who keeps a garden. Each has every animation,
a coin, a sound and a name of its own. You can also [add an animal](#adding-an-animal).

![All eleven pets doing their tricks](docs/tricks.png)

- **A pet with a day of its own:** left alone for a minute it finds something to do, then it yawns and falls asleep until you or a new idea wakes it. It dresses and plays for the season, the weather and the festivals, and being swung about too fast upsets its stomach.
- **Tricks of their own:** the fox pounces, the panda rolls, the lion roars, Stormy sparks, Ember breathes fire, Rusty bounces
  on springs, Gizmo tries out gadgets, Tocky vanishes and turns up elsewhere, Pockets does magic, Benny rides a skateboard, plays the guitar and drinks chai, and Clover twists in the air, pulls carrots and hides in her burrow. They also snack, play, jump, and dance when music plays,
  all by themselves, more often in a good mood and seldom at night.
- **Dressed for the season:** a nightcap at night, a Santa hat at Christmas, colours for Holi and lamps for Diwali.
- **Knows the weather:** a small sun, moon, cloud, rain, snow, storm, fog or wind above its head now and then, with a rain hat,
  a scarf or sunglasses to match. Type your town in the app. Only the town is sent, and only to
  [Open-Meteo](https://open-meteo.com), which needs no account.
- **Loves music:** it puts on a headset, nods and dances with notes above its head, and plays, pauses and skips songs for you.
- **Leads the way by itself:** it finds the place, tells you each turn and looks for a new way if you miss one, without a map app. It rides a bicycle, a motorcycle or a car, or walks along, also while Google Maps leads the way.
- **A home and friends:** a small house in the corner, decorated for the season, where it goes to sleep, and other pets that come over to play.
- **Water breaks:** every hour or so it drinks a glass, asks you to join in, and counts yours.
- **Feels the phone:** shaking makes it dizzy, and a very bright screen makes it cover its eyes.
- **Reminders, timers and alarms**, a Pomodoro timer and a stopwatch, typed or spoken.
- **Focus mode:** say "start focus mode for 30 minutes" and put the phone down. After five seconds your pet reads or codes along with
  you, keeps new messages for later, and listens to nothing but "stop focus mode". When the time is over it tells you to take a break.
- **Voice control:** open apps, switch the flashlight on, flip a coin, ask the time or battery.
- **Messages and calls:** it tells you who wrote or is calling, reads it out, and answers for you.
- **Remembers you:** facts, people, and rules of your own such as "when I reach home, play music". It learns what you usually ask for.
- **Your day:** say "good morning" for the time, weather, reminders, calendar and waiting messages.
- **Answers:** with your Gemini key it searches the internet for you, or looks through the camera and says what something is.
- **Games:** a die, rock paper scissors, guess the number and a crystal ball. It also decides between two things for you.
- **Uses your apps for you:** scrolls, taps and types in any app, and writes WhatsApp messages, all by voice.
- **Finds its own way:** with your Gemini key and your permission, it looks at the screen, taps, reads and looks again until
  what you asked for is done, in any app.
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
| `characters` | One folder per animal, shared by every platform. |
| `tools` | Scripts that draw the animals and make the Android icons and chime. |

`Companion` in the core runs everything at once. An app calls `advance` whenever
`next_wake` says so, draws the pet where it is told, and acts on the returned `News`.

## Using it

- **Choose your pet** in the app. Your reminders and settings stay when you change it.
- **Drag or throw** the pet. **Tap** it to pet it, or to stop an alarm. **Hold** it for the menu.
- **Drop it at the side of the screen** and it peeks out from there. Tap it to call it back.
- **Tricks:** choose *Do your trick* in the menu, or say "do your trick", "jump", "roll over", "dance", "eat something",
  "play ball" or "wave". A quick swipe across the pet rolls it over. The sounds can be switched off.
- **Reminders** are typed the way you say them: `tea 10m`, `call mom at 5pm`,
  `drink water every hour`, `vitamins every day at 9am`, `exam 31 dec`.
- **Double-tap** the pet (or choose *Talk to me*) and speak: "open YouTube", "turn on the flashlight", "flip a coin",
  "set a timer for ten minutes", "remind me to call mom at five thirty pm", "what time is it", "go to sleep", "stop".
- Switch on *Wake up to its name* in the app to say "hey fox", "hey panda", "hey lion", "hey stormy", "hey ember", "hey rusty", "hey hooty" (Gizmo),
  "hello turtle" (Tocky), "hey pockets", "hey benny" or "hey rabbit" (Clover) instead of
  double-tapping when it does not listen. The names can be changed there, for each animal. "Hey lion" is the hardest to hear, and "hey line"
  also wakes it.
  A small model on the phone waits for them, only while the pet is on the screen. After a restart, double-tap once first.
- **Music:** "play music", "pause", "next song", "play Morning Raga on Spotify", or the buttons in the menu.
- **Looking things up:** "what's the weather", "search for pasta recipes", "navigate to India Gate", "open wifi settings". "Call Mom"
  finds the number, and you press call.
- **On the road:** say "find the way to India Gate and start navigating", "navigate to India Gate by car", "by bike", "by bicycle" or
  "on foot", or "navigate to the nearest petrol pump". Allow the exact location the first time. "How far is it" and "stop navigation" work on the way.
  It knows nothing about traffic jams. Look at the road, not at the pet.
- **With Google Maps:** say "navigate to India Gate in Google Maps". To ride along there, the pet needs *Know my notifications*.
- **Home and friends:** choose the corner of its house in the app. Another pet comes by on its own now and then, and "invite a friend" brings one at once; hold or push that one to say bye.
- **Water:** tap the pet in a water break, or say "I drank water". "How much water did I drink" tells how many glasses it was today.
- **It listens from the start** until you say "stop listening". A tap does not end it, and it goes on after a call or a locked screen.
  Switch *Listen all the time* off if you do not want that. When you have not talked to it for a minute, it ignores what does not
  sound like it is for your pet.
- **Messages and calls:** allow *Know my notifications*, then say "any new messages", "reply that I am on my way", "anything important",
  "pick up the phone" or "reject the call".
- **Memory:** "remember that my wife is Priya", then "message my wife saying I'm late". "What do you know about me", "forget about Priya".
- **Rules:** "when I say movie time, open YouTube", "when the battery is below 20 percent, turn off the flashlight", "when I start charging ...",
  "when I reach home ..." (when the phone joins any Wi-Fi after ten minutes without one), "every morning at 8 tell me about my day".
  If the phone is locked, a rule waits until you use it, for an hour, or three hours for a time of the day.
- **Habits:** "do my usual" offers what you mostly ask for at this time. "Do that again" repeats the last request.
- **Calendar, answers, camera:** "what's on my calendar tomorrow", "look up who won the match", "look at this".
- **Games:** "roll a dice", "rock paper scissors", "guess the number", "crystal ball", "choose between tea and coffee".
- **A smart mind, if you like:** with your own free Gemini key, it also understands "it is so dark in here", plans several steps and
  answers questions. Only what it does not understand by itself is sent to Google, as text; with a free key, Google may use that to
  improve its products. The key stays on your phone.
- **Pictures instead of words:** a headset while it listens, a cloud of thought while it thinks, and a gear while it works. The text
  above its head is for your timer, or for what it is doing.
- **The weather anywhere:** "what's the weather in the Amazon rainforest" puts it there for a moment, under a pouring cloud if it rains.
- **In your own words:** "can you please open YouTube for me" works like "open YouTube". Pause in the middle, and it waits for the rest.
  Say "scroll down three times" to repeat something, or just "three" while it shows numbers.
- **Several things in a row:** say "start listening" (or hold the pet and choose it). The pet puts on a headset and takes one
  request after the other until you say "stop listening". You can also join requests:
  "open WhatsApp, then open Rahul's chat, then type I'm on my way".
- "Click a photo" or "take a selfie" counts down from three and saves to the album Pictures/Tinimals,
  with your pet in the left corner unless that is switched off.
- **Photos to friends:** "take a picture, open WhatsApp and share it with Mom", or with a phone number. It waits until the photo is
  saved, gets it ready in WhatsApp, and sends it after five seconds in which you can say "stop". "Take a screenshot and send it to
  Mom" and "send the last photo to Mom" work too.
- **See how far it is:** with several things to do, it shows "Step 2 of 3" above its head, and what it is doing.
- **Keep talking while it works:** it listens on during a task and does what you ask in order.
- **"Stop"** ends what is going on: a sound, the countdown for a photo or a message, or a task. If there is nothing of that, it
  cancels the timer that runs. "Cancel the timer" always means the timer.
- **Hindi and Hinglish:** "WhatsApp kholo", "neeche karo", "torch band karo", "Rahul ko bolo ki main aa raha hoon". Choose
  Hindi under *I speak* if you mostly speak it.
- **When it is unsure** it asks "Did you mean ...?", and remembers your yes. You can also teach it words it mishears, and
  *Test how well I hear you* has you read 20 sentences and shows how each was understood.
- The pet talks with a natural voice, such as a calm butler, or not at all. The voices are those of Google's speech on the
  phone, work without internet, and are chosen under *Talking* in the app.
- While the flashlight is on, however it was switched on, the pet wears a headlamp.
- Timers and alarms repeat until stopped and also ring on the lock screen. Other reminders chime once.

## Using other apps by voice

Allow *See and touch other apps* in the app first. On Android 13 and newer, an app that was installed from a file needs one
more step before that: App info → ⋮ → *Allow restricted settings*. *Find people in my contacts* is optional, and makes
opening chats more reliable.

| Say | What happens |
|---|---|
| "scroll up a little", "scroll down", "scroll to the top" | Scrolls. |
| "go back" or "previous screen", "go home", "recent apps", "last app" | Moves between screens and apps. |
| "close WhatsApp", "close this app", "close all apps" | Closes them, also in the recent apps. |
| "open notifications", "close notifications", "open quick settings" | Opens and closes the panel at the top. |
| "volume up", "volume down", "mute", "unmute" | For music and videos. |
| "take a screenshot", "lock the phone" | Just that. |
| "tap search" | Taps what has that label. |
| "show numbers", then "tap 5" | For things without a name. |
| "type I'm on my way", "delete that", "press enter" | Types into the open field. |
| "change texting to testing" | Corrects a misheard word. |
| "open Rahul's chat", "read the last message" | In WhatsApp. |
| "send", or "message Rahul saying I'm late" | Shows "Please check it" and counts down five seconds, then sends. |

- Before it sends, say "no" or "stop", ask for anything else, or tap "Don't send", and it won't. It waits while you speak, sends only
  if the chat and the words are still the same, and never with the screen off.
- If two people fit a name, it asks for the full name.
- It does nothing in payment apps, banks and Android's permission questions, or while a password field is on the screen, and
  presses no button that pays. It recognises these by name, so stay careful with apps it may not know.
- Some bank apps refuse to open while any app has this permission. Switch it off for them.
- Between two sentences there can be a short gap or a beep, which comes from the phone's speech recognition.

## Adding an animal

An animal is a folder in `characters` with:

| File | What it is |
|---|---|
| `character.toml` | Its name, the size of a cell and of the spare room in it for hats and tails, and which cells make up each animation. |
| `sheet.png` | All its poses in one picture, in cells of the same size. |
| `lamp.png` | The same cells again with a headlamp, once for each of three brightnesses. |
| `headset.png` | The same cells again with a headset. |
| `clothes1.png` ... | The same cells again with each outfit: nightcap, Santa hat, Holi colours, Diwali lamps, rain hat, scarf, sun hat, sweater. |
| `signature.wav` | The sound of its special move, made by `tools/make_sounds.py`. |
| `coin.png` | Its coin in seven cells, turning from heads over the edge to tails. |

`idle`, `walk`, `sleep`, `drag`, `fall` and `land` are required. Any other animation falls back to one of those.
The movement, moods, reminders and voice work the same for every animal.

`tools/make_animals.py` draws all of this, and `tools/make_home.py` the house. The poses are shared, so a new animal is a small class with its colours, tail,
ears and markings, plus a coin, its food and its own tricks. Then run `tools/make_android_assets.py` for its notification icon, and add a line to
`Animal.kt`, which the app's picker is made from.

## Privacy

- The app has no account, no ads and no tracking. It uses the internet only for the weather, for leading the way when you ask, and, with your own key, for Gemini.
- What you say after "Listening..." goes to the phone's own speech recognition, which may send it to its maker,
  such as Google.
- With *Wake up to its name* on, the microphone is on while the pet is on the screen. That sound never leaves the
  phone and is not kept. With it off, the microphone is on only while the pet says
  "Listening..." or wears its headset.
- With *See and touch other apps* on, the pet looks at the screen only when you ask for something there. Nothing of it is
  kept. It is sent nowhere, unless you switch on *Let Gemini see the screen*: then the text on it, and a picture if needed,
  goes to Google while the pet does what you asked. Banks, payment apps and pages with a password are always left out. Your contacts are only searched for the name you say.
- While the pet wears its headset, the phone's speech recognition hears everything that is said near it.
- With *Know my notifications* on, the pet reads notifications on the phone itself, except those of banks and payment apps, and hides
  one-time codes. They are forgotten when they are gone. Only *Let Gemini tell what is important* sends them to Google, when you ask.
- The pet knows where you are only while it leads the way. The place you look for and an area of about 50 km around you go to
  nominatim.openstreetmap.org, and your exact position to routing.openstreetmap.de, again if you leave the way.
- What Google Maps shows about your way is read from its notification, on the phone, and is not kept.
- What you tell it to remember and your habits stay on the phone. Facts go to Google only with *Let Gemini know it too*. It refuses PINs,
  passwords and card numbers. The calendar never leaves the phone.
- "Look at this" sends one photo to Google, after asking you the first time, and does not keep it.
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
| `voice` | Waiting for the pet's name, listening to a sentence with the phone's speech recognition, and talking. What it means is decided in `crates/core/src/voice.rs`, and Hindi is put into English in `hindi.rs`. |
| `camera` | Taking a photo without the camera app. |
| `hands` | Using other apps: reading the screen, tapping, typing, WhatsApp, and what is off limits. What a sentence means is decided in `crates/core/src/touch.rs`. |
| `inbox` | What other apps report: messages to read out and answer, calls, and the way in Google Maps. |
| `road` | Leading the way: finding a place and a route, and following them. |
| `mind` | Asks Gemini about what the pet does not understand by itself. |
| `device` | The flashlight, the installed apps, music keys, the weather, shaking and brightness, and opening things in other apps. |
| `alarm` | Waking the phone, ringing, notifications and the lock-screen alarm. |
| `ui` | The app's own screens, made from the small building blocks in `Widgets.kt`. |

## Tests

`cargo test` covers the core and the bridge. `./gradlew test` covers the app on a simulated phone, and leaves pictures of it
in `android/app/build/pictures`.

## License

Weather data by [Open-Meteo.com](https://open-meteo.com) (CC BY 4.0). Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) (ODbL), searched with
[Nominatim](https://nominatim.org), with routes by [OSRM](https://project-osrm.org) on the servers of [FOSSGIS](https://routing.openstreetmap.de/about.html).

[MIT](LICENSE). The build also downloads [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) and its wake-word model
(Apache 2.0), which contains [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT).
