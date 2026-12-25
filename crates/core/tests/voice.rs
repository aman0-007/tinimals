use deskpet_core::{choose, understand, understand_all, understand_any, Clock, Request, Touch};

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
        ("Pomodoro", &["start pomodoro", "stop pomodoro"]),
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

/// Each request in a sentence, in short.
fn steps(text: &str) -> Vec<String> {
    let apps = APPS.map(String::from);
    let short = |touch: Touch| match touch {
        Touch::Scroll { toward, far } => format!("{toward:?} {far:?}"),
        Touch::Press { key } => format!("{key:?}"),
        Touch::Tap { name } => format!("tap {name}"),
        Touch::Type { text } => format!("type {text}"),
        Touch::Replace { old, new } => format!("{old} -> {new}"),
        Touch::Erase { all } => format!("erase {}", if all { "all" } else { "last" }),
        Touch::OpenChat { person } => format!("chat {person}"),
        Touch::SendPhoto { person } => format!("photo to {person}"),
        other => format!("{other:?}"),
    };
    let one = |request| match request {
        Request::OpenApp(i) => vec![format!("open {}", APPS[i])],
        Request::Touch(touches) => touches.into_iter().map(short).collect(),
        Request::Remember(e) => vec![e.describe(&NOW)],
        other => vec![format!("{other:?}")],
    };
    understand_all(text, &apps, &NOW).map_or(vec!["?".into()], |all| all.into_iter().flat_map(one).collect())
}

#[test]
fn acts_on_the_screen() {
    for (want, sentences) in [
        ("Up Little", &["scroll the screen little up", "scroll up a little", "Scroll up a bit"][..]),
        ("Down Page", &["scroll down", "scroll", "hey fox scroll down please"]),
        ("Down End", &["scroll to the bottom", "scroll all the way down"]),
        ("Up End", &["scroll to the top"]),
        ("Left Page", &["swipe left"]),
        ("Back", &["go back", "press back", "go to the previous screen", "go to last screen", "previous page"]),
        ("Home", &["go home", "go to the home screen"]),
        ("Recents", &["open recent apps"]),
        ("LastApp", &["go to the last app", "switch to previous app", "open the previous app"]),
        ("QuickSettings", &["open quick settings"]),
        ("CloseShade", &["close notifications"]),
        ("CloseAll", &["close all apps", "close all"]),
        ("Lock", &["lock the phone", "lock screen"]),
        ("Screenshot", &["take a screenshot", "take screenshot"]),
        ("VolumeUp", &["volume up", "increase the volume", "turn the volume up"]),
        ("VolumeDown", &["volume down", "turn down the volume"]),
        ("Mute", &["mute"]),
        ("Unmute", &["unmute"]),
        ("Notifications", &["open notifications", "show notifications"]),
        ("Numbers", &["show numbers"]),
        ("tap search", &["tap search", "click on search", "press the search"]),
        ("tap 5", &["tap 5", "tap five", "tap number five"]),
        ("tap 2", &["tap to", "tap two"]),
        ("type I'm on my way, OK?", &["type I'm on my way, OK?", "hey fox write I'm on my way, OK?"]),
        ("texting -> testing", &["change texting to testing", "replace texting with testing"]),
        ("erase last", &["delete that"]),
        ("erase all", &["delete everything", "clear the text"]),
        ("Enter", &["press enter", "enter"]),
        ("Send", &["send", "send it", "press send"]),
        ("chat Rahul", &["open Rahul's chat", "open chat with Rahul", "chat with Rahul", "open Rahul on WhatsApp", "open the chat of Rahul"]),
        ("chat Rahul Sharma", &["open Rahul Sharma's chat"]),
        ("ReadLast", &["read the last message", "read last message", "read the message"]),
        ("chat mom|ReadLast", &["read mom's last message", "read the last message from my mom", "what did mom say"]),
        ("chat Rahul|type I'm late|Send", &[
            "message Rahul I'm late", "text Rahul I'm late", "whatsapp Rahul I'm late", "send a message to Rahul saying I'm late",
            "send Rahul a message saying I'm late", "tell Rahul that I'm late", "send I'm late to Rahul",
        ]),
        ("chat Rahul Sharma|type Hello|Send", &["message Rahul Sharma saying Hello", "send Hello to Rahul Sharma"]),
        ("Session(true)", &["start listening", "keep listening"]),
        ("Session(false)", &["stop listening", "end session"]),
        ("Answer(true)", &["yes", "Yes, send it."]),
        ("Answer(false)", &["no", "don't send it", "cancel"]),
    ] {
        for sentence in sentences {
            assert_eq!(steps(sentence).join("|"), want, "{sentence:?}");
        }
    }
}

#[test]
fn does_several_things_in_a_row() {
    for (sentence, want) in [
        ("open WhatsApp then open Rahul's chat then type I'm on my way", "open WhatsApp|chat Rahul|type I'm on my way"),
        ("open WhatsApp, scroll down a little, open Rahul's chat and read the last message", "open WhatsApp|Down Little|chat Rahul|ReadLast"),
        ("open whatsapp and open rahul's chat and type hello and send", "open WhatsApp|chat rahul|type hello|Send"),
        ("type hello then scroll up and then go back", "type hello|Up Page|Back"),
        ("set a timer for ten minutes and open YouTube", "Timer in 10:00|open YouTube"),
        ("open YouTube then volume up then lock the phone", "open YouTube|VolumeUp|Lock"),
        ("Hey foxy, open YouTube, then scroll down", "open YouTube|Down Page"),
        // The user's own words stay whole.
        ("type I will come and take a photo", "type I will come and take a photo"),
        ("type first this and then that", "type first this and then that"),
        ("message Rahul open the door and call me", "chat Rahul|type open the door and call me|Send"),
        ("remind me to call mom at 5 pm and open the door", "call mom and open the door 17:00 today"),
        // One unclear part, and nothing happens.
        ("fly to the moon then open YouTube", "?"),
    ] {
        assert_eq!(steps(sentence).join("|"), want, "{sentence:?}");
    }
}

#[test]
fn chooses_only_what_is_clear() {
    let names = ["Rahul Sharma", "Mom", "Rahul Verma", "Search", "Search or start a new chat", "Priya"];
    for (wanted, want) in [
        ("rahul", &[0, 2][..]), ("Rahul Verma", &[2]), ("rahool verma", &[2]), ("mom", &[1]), ("search", &[3]),
        ("new chat", &[4]), ("Pria", &[5]), ("Amit", &[]), ("", &[]),
    ] {
        assert_eq!(choose(wanted, &names), want, "{wanted:?}");
    }
}

#[test]
fn takes_the_first_version_that_makes_sense() {
    let any = |texts: &[&str]| understand_any(&texts.iter().map(|t| t.to_string()).collect::<Vec<_>>(), &[], &NOW);
    assert_eq!(any(&["krol down", "scroll down"]), understand_all("scroll down", &[], &NOW));
    assert_eq!(any(&["type hello", "scroll down"]), understand_all("type hello", &[], &NOW));
    assert_eq!(any(&["yes"]), Some(vec![Request::Answer(true)]));
    assert_eq!(any(&["yet", "yes"]), None, "a guess must not agree to anything");
}

#[test]
fn closes_apps() {
    let apps = ["Maps", "WhatsApp", "WhatsApp Business", "YouTube"].map(str::to_owned);
    let one = |text: &str| understand_all(text, &apps, &NOW);
    for text in ["close WhatsApp", "please close the WhatsApp", "quit whats app", "exit WhatsApp", "close WhatsApp app", "hey foxy close whatsapp"] {
        assert_eq!(one(text), Some(vec![Request::CloseApp(Some(1))]), "{text}");
    }
    for text in ["close app", "close this app", "close the app", "close it"] {
        assert_eq!(one(text), Some(vec![Request::CloseApp(None)]), "{text}");
    }
    assert_eq!(one("close WhatsApp and open YouTube"), Some(vec![Request::CloseApp(Some(1)), Request::OpenApp(3)]));
    for text in ["close the door", "close the tab", "close Instagram"] {
        assert_eq!(one(text), None, "{text}");
    }
}

#[test]
fn plays_searches_and_finds_the_way() {
    use deskpet_core::{Edit, Launch, Music, Page, Touch};
    let apps: Vec<String> = ["Spotify", "YouTube", "Play Store", "Chrome", "Settings", "Phone"].map(String::from).to_vec();
    let now = Clock { unix: 1_797_931_800, offset: 19_800 };
    let one = |text: &str| understand_all(text, &apps, &now).unwrap_or_else(|| panic!("{text}"));
    let launch = |text: &str| match &one(text)[..] {
        [Request::Launch(launch)] => launch.clone(),
        other => panic!("{text}: {other:?}"),
    };
    for (text, music) in [
        ("play music", Music::Play),
        ("pause", Music::Pause),
        ("stop the music", Music::Pause),
        ("next song", Music::Next),
        ("play the previous song", Music::Previous),
    ] {
        assert_eq!(one(text), vec![Request::Music(music)], "{text}");
    }
    assert_eq!(launch("play Morning Raga on Spotify"), Launch::Play { text: "Morning Raga".into(), app: Some(0) });
    assert_eq!(launch("play Morning Raga"), Launch::Play { text: "Morning Raga".into(), app: None });
    assert_eq!(launch("search for pasta recipes on YouTube"), Launch::Search { text: "pasta recipes".into(), app: Some(1) });
    assert_eq!(launch("google how tall is a giraffe"), Launch::Search { text: "how tall is a giraffe".into(), app: None });
    assert_eq!(launch("navigate to India Gate"), Launch::Directions { text: "India Gate".into(), by: None, maps: false });
    assert_eq!(launch("call Mom"), Launch::Call { text: "Mom".into() });
    assert_eq!(launch("turn off bluetooth"), Launch::Settings { page: Page::Bluetooth });
    assert_eq!(launch("open wifi settings"), Launch::Settings { page: Page::Wifi });
    // What these meant before.
    assert!(matches!(one("remind me to call mom at 5 pm")[..], [Request::Remember(_)]));
    assert!(matches!(one("call mom at 5 pm")[..], [Request::Remember(_)]));
    assert_eq!(one("open play store"), vec![Request::OpenApp(2)]);
    assert_eq!(one("open settings"), vec![Request::OpenApp(4)]);
    assert_eq!(one("battery"), vec![Request::TellBattery]);
    assert_eq!(one("turn on the flashlight"), vec![Request::Flashlight(Some(true))]);
    assert_eq!(one("stop"), vec![Request::Stop]);
    assert_eq!(one("is it raining"), vec![Request::TellWeather]);
    for (text, touch) in [
        ("long press photos", Touch::Hold { name: "photos".into() }),
        ("press and hold number 3", Touch::Hold { name: "3".into() }),
        ("double tap the picture", Touch::DoubleTap { name: "picture".into() }),
        ("tap photos", Touch::Tap { name: "photos".into() }),
        ("press number 3", Touch::Tap { name: "3".into() }),
        ("zoom in", Touch::Zoom { closer: true }),
        ("select all", Touch::Edit { how: Edit::SelectAll }),
        ("paste it here", Touch::Edit { how: Edit::Paste }),
        ("read the screen", Touch::ReadScreen),
        ("which is current app", Touch::NameApp),
        ("which app is this", Touch::NameApp),
        ("what's the current app", Touch::NameApp),
        ("what is on the screen", Touch::ReadScreen),
    ] {
        assert_eq!(one(text), vec![Request::Touch(vec![touch])], "{text}");
    }
    assert_eq!(one("select all, copy that and go back").len(), 3);
    assert_eq!(one("message Mom call me later and play the song").len(), 1, "her words are not requests");
}

/// What people really say, and everyday talk that must not do anything ("?").
#[test]
fn understands_natural_sentences() {
    let mut wrong = Vec::new();
    for line in include_str!("sentences.txt").lines() {
        let (want, sentence) = line.rsplit_once(" | ").unwrap();
        let got = steps(sentence).join("|");
        if !got.eq_ignore_ascii_case(want) {
            wrong.push(format!("{sentence:?} -> {got}, not {want}"));
        }
    }
    assert!(wrong.is_empty(), "{}", wrong.join("\n"));
}

#[test]
fn never_does_the_opposite() {
    for (text, never) in [("stop the videos", "Music(Play)"), ("volume dawn", "VolumeUp"), ("switch of the lights", "Flashlight(Some(true))"), ("un mute", "Mute")] {
        assert_ne!(steps(text).join("|"), never, "{text:?}");
    }
}

#[test]
fn finds_names_that_sound_the_same() {
    let people = ["Puja Singh", "Vikas", "Deepak", "Mom"];
    for (wanted, index) in [("Pooja", 0), ("Wikas", 1), ("Dipak", 2)] {
        assert_eq!(choose(wanted, &people), [index], "{wanted}");
    }
    assert!(choose("Suresh", &people).is_empty());
}

#[test]
fn asks_for_the_weather_elsewhere() {
    let one = |text: &str| understand_all(text, &[], &NOW).unwrap_or_default();
    let place = |text: &str| match &one(text)[..] {
        [Request::WeatherIn(place)] => place.clone(),
        other => panic!("{text}: {other:?}"),
    };
    assert_eq!(place("what's the weather in Amazon rainforest"), "Amazon rainforest");
    assert_eq!(place("what is the weather in the Amazon rainforest right now"), "Amazon rainforest");
    assert_eq!(place("hey fox how's the weather in Goa today"), "Goa");
    assert_eq!(place("tell me the weather of New York"), "New York");
    assert_eq!(place("weather in Pune"), "Pune");
    assert_eq!(place("what's the temperature in Delhi"), "Delhi");
    assert_eq!(place("is it raining in Mumbai"), "Mumbai");
    assert_eq!(place("how hot is it in Dubai right now"), "Dubai");
    assert_eq!(one("what's the weather in my town"), vec![Request::TellWeather]);
    // It knows only how it is now.
    assert!(!matches!(&one("what's the weather in Delhi tomorrow")[..], [Request::WeatherIn(_)]));
    assert!(matches!(&one("search for the weather in Delhi")[..], [Request::Launch(_)]));
}

#[test]
fn sends_the_photo_it_just_took() {
    let (photo, screenshot) = ("Photo { selfie: false }", "Screenshot");
    for (first, person, sentences) in [
        (Some(photo), "Rahul", &["take a photo and send it to Rahul", "take a picture, open WhatsApp and share it to Rahul", "click a photo then open whatsapp then share it with Rahul",
            "take a picture open WhatsApp and share it to Rahul", "take a photo and share it on WhatsApp with Rahul", "take a picture and send to Rahul on WhatsApp",
            "take a photo, open Rahul's chat and send it", "take a photo and open WhatsApp and open Rahul's chat and share it", "send a photo to Rahul"][..]),
        (Some(photo), "9876543210", &["take a picture, open WhatsApp and share it to 98765 43210", "take a photo and send it to the number 9876543210",
            "take a picture open whatsapp share it to contact number 98765-43210"]),
        (Some(photo), "+919876543210", &["take a photo and WhatsApp it to +91 98765 43210"]),
        (Some("Photo { selfie: true }"), "Mom", &["take a selfie and send it to Mom", "send a selfie to Mom", "send Mom a selfie"]),
        (Some(screenshot), "Mom", &["take a screenshot and send it to my Mom", "send a screenshot to Mom"]),
        (None, "Mom", &["send the photo to Mom", "share this picture with Mom on WhatsApp", "send Mom the photo", "please send the last picture to Mom", "open WhatsApp and share the photo with Mom"]),
    ] {
        let want: Vec<String> = first.map(str::to_owned).into_iter().chain([format!("photo to {person}")]).collect();
        for sentence in sentences {
            assert_eq!(steps(sentence), want, "{sentence:?}");
        }
    }
    // Other apps have no such short way.
    assert_eq!(steps("take a photo, open Instagram and share it with Mom"), ["?"]);
    assert_eq!(steps("take a photo open WhatsApp"), [photo, "open WhatsApp"]);
    assert_eq!(steps("message Mom I took a photo and will send it to Dad"), ["chat Mom", "type I took a photo and will send it to Dad", "Send"]);
    assert_eq!(steps("message 98765 43210 saying hello"), ["chat 9876543210", "type hello", "Send"]);
}
