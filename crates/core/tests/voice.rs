use deskpet_core::{understand, Clock, Request};

/// Tuesday 22 Dec 2026, 15:00 local, in India (+5:30).
const NOW: Clock = Clock { unix: 1_797_931_800, offset: 19_800 };
const APPS: [&str; 12] = [
    "Calculator", "Camera", "Chrome", "Clock", "Google Pay", "Instagram", "Maps", "Phone", "Samsung Wallet", "WhatsApp",
    "YouTube", "YouTube Music",
];

fn heard(text: &str) -> String {
    let apps = APPS.map(String::from);
    match understand(text, &apps, &NOW) {
        Some(Request::OpenApp(i)) => format!("open {}", APPS[i]),
        Some(Request::Remember(e)) => e.describe(&NOW),
        Some(other) => format!("{other:?}"),
        None => "?".into(),
    }
}

#[test]
fn does_what_was_said() {
    for (want, sentences) in [
        ("Flashlight(Some(true))", &["Turn on the flashlight.", "torch on", "hey fox, switch on the light please", "flashlight on"][..]),
        ("Flashlight(Some(false))", &["flashlight off", "turn off the torch", "turn the light off"]),
        ("Flashlight(None)", &["flashlight", "torch"]),
        ("open WhatsApp", &["open whatsapp", "open what's app", "launch whats app", "open WhatsApp."]),
        ("open YouTube", &["open youtube", "open you tube", "start YouTube"]),
        ("open YouTube Music", &["open youtube music"]),
        ("open Maps", &["open maps", "open google maps"]),
        ("open Google Pay", &["open google pay"]),
        ("open Samsung Wallet", &["open samsung wallet", "open wallet"]),
        ("open Chrome", &["can you open chrome", "open google chrome"]),
        ("open Camera", &["open camera", "open the camera"]),
        ("FlipCoin", &["flip a coin", "toss a coin", "heads or tails", "fox flip a coin", "hey panda flip a coin", "Hello lion, toss a coin", "stormy flip a coin"]),
        ("Photo { selfie: false }", &["click a photo", "take a picture", "hey foxy take a photo", "click a pic", "Take a photo."]),
        ("Photo { selfie: true }", &["take a selfie", "click a selfie", "selfie", "click my photo", "take a picture of me"]),
        ("take a photo 17:00 today", &["remind me to take a photo at 5 pm"]),
        ("Pomodoro", &["start pomodoro", "stop focus"]),
        ("Stopwatch", &["start stopwatch", "start stop watch"]),
        ("Sleep", &["go to sleep", "good night"]),
        ("Stop", &["stop", "be quiet"]),
        ("TellTime", &["what time is it", "what's the time"]),
        ("TellBattery", &["how much battery", "battery level"]),
        ("Timer in 10:00", &["set a timer for ten minutes", "timer 10 minutes", "10 minutes"]),
        ("Timer in 25:00", &["timer twenty five minutes"]),
        ("Timer in 1:30:00", &["set a timer for one hour thirty minutes", "timer for one hour and thirty minutes"]),
        ("call mom 17:30 today", &["remind me to call mom at five thirty pm", "remind me to call mom at 5:30 p.m."]),
        ("drink water every 1h", &["remind me to drink water every hour"]),
        ("wake me up 06:45 tomorrow", &["wake me up at six forty five am"]),
    ] {
        for sentence in sentences {
            assert_eq!(heard(sentence), want, "{sentence:?}");
        }
    }
}

/// Real output of the speech model for eight different voices.
#[test]
fn forgives_mishearing() {
    for (want, sentences) in [
        ("Flashlight(Some(true))", &["turn on the flushlight", "torchan", "touch on"][..]),
        ("Flashlight(Some(false))", &["flash height off", "flash it off", "flush it off"]),
        ("FlipCoin", &["the paycoin", "flip acorine", "fibe coin"]),
        ("Pomodoro", &["stop pamaduro", "start pomodo", "start pomoduru"]),
        ("Timer in 25:00", &["time of twenty five minutes", "time at twenty five minutes", "timerate twenty five minutes"]),
    ] {
        for sentence in sentences {
            assert_eq!(heard(sentence), want, "{sentence:?}");
        }
    }
}

#[test]
fn does_nothing_when_unsure() {
    for text in ["", "   ", "hello there", "turn off", "open", "open the pod bay doors", "i like foxes", "on", "\u{1f98a}", "one two three"] {
        assert_eq!(heard(text), "?", "{text:?}");
    }
}
