//! Sentences that are about whatever is on the screen: scrolling, tapping,
//! typing and chats. What to type is kept exactly as it was heard.

use crate::hindi::{romanize, sound};
use crate::phrasing::contradict;
use crate::voice::{norm, similarity, ALIKE, SURE};
use serde::Serialize;

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Toward {
    Up,
    Down,
    Left,
    Right,
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Far {
    Little,
    Page,
    End,
}

/// The phone's own buttons, on every screen.
#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Key {
    Back,
    Home,
    Recents,
    /// The app that was open before this one.
    LastApp,
    Notifications,
    QuickSettings,
    CloseShade,
    CloseAll,
    Lock,
    Screenshot,
    VolumeUp,
    VolumeDown,
    Mute,
    Unmute,
    BrightnessUp,
    BrightnessDown,
    SplitScreen,
    /// Shows the choice to restart or switch off.
    PowerMenu,
    AllApps,
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Edit {
    SelectAll,
    Copy,
    Cut,
    Paste,
}

/// One thing to do in the app that is open.
#[derive(Clone, Debug, PartialEq, Serialize)]
#[serde(tag = "do", rename_all = "snake_case")]
pub enum Touch {
    Scroll { toward: Toward, far: Far },
    Press { key: Key },
    /// A label, or a number shown by `Numbers`.
    Tap { name: String },
    /// The same, but twice, or for longer.
    DoubleTap { name: String },
    Hold { name: String },
    /// With two fingers.
    Zoom { closer: bool },
    Edit { how: Edit },
    /// Put a number on everything that can be tapped.
    Numbers,
    Type { text: String },
    /// Correct words that are already there.
    Replace { old: String, new: String },
    /// The words typed last, or everything.
    Erase { all: bool },
    Enter,
    Send,
    OpenChat { person: String },
    /// The photo or screenshot that was taken last.
    SendPhoto { person: String },
    ReadLast,
    /// Everything that is visible.
    ReadScreen,
    /// Which app is open.
    NameApp,
}

const PAGE_DOWN: Touch = Touch::Scroll { toward: Toward::Down, far: Far::Page };
const PAGE_UP: Touch = Touch::Scroll { toward: Toward::Up, far: Far::Page };

const PHRASES: &[(&str, Touch)] = &[
    // Close to "send the message", so it has to be known exactly.
    ("read the message", Touch::ReadLast),
    ("read message", Touch::ReadLast),
    ("show numbers", Touch::Numbers),
    ("show the numbers", Touch::Numbers),
    ("numbers", Touch::Numbers),
    ("delete that", Touch::Erase { all: false }),
    ("undo that", Touch::Erase { all: false }),
    ("erase that", Touch::Erase { all: false }),
    ("delete everything", Touch::Erase { all: true }),
    ("delete all", Touch::Erase { all: true }),
    ("clear the text", Touch::Erase { all: true }),
    ("clear text", Touch::Erase { all: true }),
    ("press enter", Touch::Enter),
    ("hit enter", Touch::Enter),
    ("enter", Touch::Enter),
    ("send", Touch::Send),
    ("send it", Touch::Send),
    ("send message", Touch::Send),
    ("send the message", Touch::Send),
    ("send this", Touch::Send),
    ("press send", Touch::Send),
    ("click send", Touch::Send),
    ("read the screen", Touch::ReadScreen),
    ("read this page", Touch::ReadScreen),
    ("read this", Touch::ReadScreen),
    ("read it to me", Touch::ReadScreen),
    ("what is on the screen", Touch::ReadScreen),
    ("which app is this", Touch::NameApp),
    ("what app is this", Touch::NameApp),
    ("what is this app", Touch::NameApp),
    ("which app is open", Touch::NameApp),
    ("what app is open", Touch::NameApp),
    ("which app is open now", Touch::NameApp),
    ("which app is running", Touch::NameApp),
    ("which app am i in", Touch::NameApp),
    ("which app am i using", Touch::NameApp),
    ("which is the current app", Touch::NameApp),
    ("which is current app", Touch::NameApp),
    ("what is the current app", Touch::NameApp),
    ("tell me the current app", Touch::NameApp),
    ("name of this app", Touch::NameApp),
    ("what is the name of this app", Touch::NameApp),
    ("zoom in", Touch::Zoom { closer: true }),
    ("zoom out", Touch::Zoom { closer: false }),
    ("select all", Touch::Edit { how: Edit::SelectAll }),
    ("select everything", Touch::Edit { how: Edit::SelectAll }),
    ("copy", Touch::Edit { how: Edit::Copy }),
    ("copy that", Touch::Edit { how: Edit::Copy }),
    ("copy the text", Touch::Edit { how: Edit::Copy }),
    ("cut the text", Touch::Edit { how: Edit::Cut }),
    ("cut that", Touch::Edit { how: Edit::Cut }),
    ("paste", Touch::Edit { how: Edit::Paste }),
    ("paste it", Touch::Edit { how: Edit::Paste }),
    ("paste it here", Touch::Edit { how: Edit::Paste }),
    ("next video", PAGE_DOWN),
    ("next reel", PAGE_DOWN),
    ("next short", PAGE_DOWN),
    ("previous video", PAGE_UP),
    ("previous reel", PAGE_UP),
    ("previous short", PAGE_UP),
];

const KEYS: [(Key, &[&str]); 19] = [
    (Key::Back, &[
        "go back", "back", "press back", "previous screen", "previous page", "last screen", "go to previous screen",
        "go to the previous screen", "go to previous page", "go to the previous page", "go to last screen", "go to the last screen",
        "go back to the previous screen", "go one step back",
    ]),
    (Key::Home, &["go home", "home screen", "go to home screen", "go to home", "press home"]),
    (Key::Recents, &["recent apps", "open recent apps", "show recent apps", "open recents", "show open apps"]),
    (Key::LastApp, &[
        "previous app", "last app", "go to previous app", "go to the previous app", "go to last app", "go to the last app",
        "open previous app", "open last app", "open the last app", "switch app", "switch apps", "switch to last app",
        "switch to the last app", "switch to previous app", "go back to the last app",
    ]),
    (Key::Notifications, &["open notifications", "show notifications"]),
    (Key::QuickSettings, &["open quick settings", "show quick settings", "quick settings"]),
    (Key::CloseShade, &["close notifications", "hide notifications", "close quick settings"]),
    (Key::CloseAll, &["close all", "close all apps", "close all the apps", "close everything", "close recent apps"]),
    (Key::Lock, &["lock the phone", "lock my phone", "lock phone", "lock the screen", "lock screen", "screen off"]),
    (Key::Screenshot, &["take a screenshot", "take screenshot", "screenshot", "capture the screen"]),
    (Key::VolumeUp, &["volume up", "increase the volume", "increase volume", "turn up the volume", "turn the volume up", "louder"]),
    (Key::VolumeDown, &[
        "volume down", "decrease the volume", "decrease volume", "reduce the volume", "reduce volume", "turn down the volume",
        "turn the volume down", "lower the volume", "quieter",
    ]),
    (Key::Mute, &["mute", "mute the phone", "mute the sound", "mute the volume"]),
    (Key::Unmute, &["unmute", "unmute the phone", "unmute the sound", "unmute the volume"]),
    (Key::BrightnessUp, &[
        "brightness up", "increase the brightness", "increase brightness", "turn up the brightness", "make the screen brighter", "brighter",
    ]),
    (Key::BrightnessDown, &[
        "brightness down", "decrease the brightness", "decrease brightness", "reduce the brightness", "reduce brightness", "lower the brightness",
        "turn down the brightness", "make the screen darker", "dim the screen",
    ]),
    (Key::SplitScreen, &["split screen", "split the screen", "open split screen"]),
    (Key::PowerMenu, &["power menu", "open power menu", "show power menu", "restart the phone", "switch off the phone", "turn off the phone"]),
    (Key::AllApps, &["show all apps", "open app drawer", "app drawer"]),
];

const TYPE: [&str; 2] = ["type", "write"];
const TAP: [&str; 7] = ["tap", "tab", "press", "click", "touch", "select", "choose"];
const SAYING: [&str; 3] = ["saying", "that", "says"];
const SMALL: [&str; 6] = ["the", "my", "me", "a", "out", "on"];

/// Said before a label, and what to do with it.
const FINGERS: [(&str, fn(String) -> Touch); 5] = [
    ("long press", |name| Touch::Hold { name }),
    ("press and hold", |name| Touch::Hold { name }),
    ("tap and hold", |name| Touch::Hold { name }),
    ("double tap", |name| Touch::DoubleTap { name }),
    ("double click", |name| Touch::DoubleTap { name }),
];

/// How well the words fit one of the fixed phrases, which, and what it asks for.
pub(crate) fn phrase(words: &[String]) -> (f32, &'static str, Touch) {
    let spoken = &words.concat();
    let fit = |p: &str| if contradict(words, p) { 0.0 } else { similarity(spoken, &p.replace(' ', "")) };
    let touches = PHRASES.iter().map(|(p, t)| (fit(p), *p, t.clone()));
    let keys = KEYS.iter().flat_map(|(key, phrases)| phrases.iter().map(move |p| (fit(p), *p, Touch::Press { key: *key })));
    touches.chain(keys).max_by(|a, b| a.0.total_cmp(&b.0)).expect("there are phrases")
}

/// Sentences that carry words of the user's own. These come first, because
/// those words could look like any other request.
pub(crate) fn dictation(raw: &[&str]) -> Option<Vec<Touch>> {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let word = |i: usize| words.get(i).map_or("", String::as_str);
    if TYPE.contains(&word(0)) && raw.len() > 1 {
        return Some(vec![Touch::Type { text: said(&raw[1..]) }]);
    }
    // "change texting to testing"
    if ["change", "replace", "correct"].contains(&word(0)) {
        let to = words.iter().rposition(|w| ["to", "with"].contains(&w.as_str())).filter(|&to| to > 1 && to + 1 < raw.len())?;
        return Some(vec![Touch::Replace { old: said(&raw[1..to]), new: said(&raw[to + 1..]) }]);
    }
    let message = |w: &str| ["message", "text", "msg"].contains(&w);
    match word(0) {
        "message" | "text" | "whatsapp" => {
            let to = if word(1) == "to" { 2 } else { 1 };
            to_person(&raw[to.min(raw.len())..], &words[to.min(raw.len())..])
        }
        "tell" | "ask" if !["me", "him", "her", "them", "us"].contains(&word(1)) && raw.len() > 2 => {
            let with_name = to_person(&raw[1..], &words[1..])?;
            // "tell Mom to call me"
            Some(with_name.into_iter().map(without_to).collect())
        }
        "send" => {
            // "send a message to Rahul saying hello"
            let what = words.iter().take(4).position(|w| message(w));
            if let Some(at) = what.filter(|&at| word(at + 1) == "to") {
                return to_person(&raw[at + 2..], &words[at + 2..]);
            }
            // "send Rahul a message saying hello"
            if let Some(at) = what.filter(|&at| at > 1 && SAYING.contains(&word(at + 1))) {
                let end = if word(at - 1) == "a" { at - 1 } else { at };
                return write_to(name(&raw[1..end]), said(&raw[at + 2..]));
            }
            // "send hello to Rahul"
            let to = words.iter().rposition(|w| w == "to").filter(|&to| to > 1 && raw.len() - to <= 4);
            // "send Rahul hello"
            let Some(to) = to else {
                let is_named = raw.len() > 2 && raw[1].starts_with(char::is_uppercase) && what.is_none();
                return is_named.then(|| to_person(&raw[1..], &words[1..]))?;
            };
            if what.is_some() || word(1) == "the" || (to == 2 && ["it", "this", "that"].contains(&word(1))) {
                return None;
            }
            write_to(name(&raw[to + 1..]), said(&raw[1..to]))
        }
        _ => None,
    }
}

/// What to send: a picture that is there already, or one that has to be taken first.
#[derive(Clone, Copy, PartialEq)]
pub(crate) enum Shot {
    Last,
    Photo,
    Selfie,
    Screenshot,
}

pub(crate) const PICTURES: [&str; 13] =
    ["photo", "photos", "picture", "pictures", "photograph", "pic", "pics", "image", "images", "selfie", "selfies", "screenshot", "screenshots"];
pub(crate) const SHARE: [&str; 4] = ["send", "share", "forward", "whatsapp"];

/// "send the photo to Rahul", "share this picture on WhatsApp with 98765 43210", "send Mom a selfie".
pub(crate) fn send_photo(raw: &[&str]) -> Option<(Shot, String)> {
    let is_way = |i: usize| ["on", "in", "via", "through", "using"].contains(&norm(raw[i]).as_str()) && raw.get(i + 1).is_some_and(|w| norm(w) == "whatsapp");
    // Pictures go through WhatsApp in any case.
    let raw: Vec<&str> = (0..raw.len()).filter(|&i| !is_way(i) && !(i > 0 && is_way(i - 1))).map(|i| raw[i]).collect();
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    if !words.first().is_some_and(|w| SHARE.contains(&w.as_str())) {
        return None;
    }
    let small = |w: &String| ["the", "this", "that", "my", "last", "latest", "same", "a", "an", "new"].contains(&w.as_str());
    let at = words.iter().position(|w| PICTURES.contains(&w.as_str()))?;
    let start = words[..at].iter().rposition(|w| !small(w)).map_or(0, |i| i + 1);
    let person = if start == 1 {
        raw.get(at + 1).filter(|w| ["to", "with"].contains(&norm(w).as_str())).map(|_| &raw[at + 2..])?
    } else {
        // "send Mom the photo", where nothing may follow.
        (start < at && at + 1 == raw.len()).then(|| &raw[1..start])?
    };
    let person = name(person);
    let is_someone = !person.is_empty() && person != "me" && !person.split(' ').any(|w| ["on", "saying", "to", "with", "and"].contains(&norm(w).as_str()));
    let is_new = words[start..at].iter().any(|w| ["a", "an", "new"].contains(&w.as_str()));
    let shot = match words[at].as_str() {
        _ if !is_new => Shot::Last,
        "selfie" => Shot::Selfie,
        "screenshot" => Shot::Screenshot,
        _ => Shot::Photo,
    };
    is_someone.then_some((shot, person))
}

fn without_to(touch: Touch) -> Touch {
    match touch {
        Touch::Type { text } => Touch::Type { text: text.strip_prefix("to ").map(str::to_owned).unwrap_or(text) },
        other => other,
    }
}

fn write_to(person: String, text: String) -> Option<Vec<Touch>> {
    if person.is_empty() || ["me", "whatsapp"].contains(&norm(&person).as_str()) {
        return None;
    }
    let open = Touch::OpenChat { person };
    Some(if text.is_empty() { vec![open] } else { vec![open, Touch::Type { text }, Touch::Send] })
}

/// "Rahul saying I'm late", or "Rahul Sharma I'm late": without a word in
/// between, only capital letters tell where the name ends.
fn to_person(raw: &[&str], words: &[String]) -> Option<Vec<Touch>> {
    if let Some(at) = words.iter().take(5).position(|w| SAYING.contains(&w.as_str())).filter(|&at| at > 0) {
        return write_to(name(&raw[..at]), said(&raw[at + 1..]));
    }
    let is_name = |w: &&str| w.starts_with(char::is_uppercase) && !["i", "im", "ill", "ive", "id"].contains(&norm(w).as_str());
    let end = if raw.len() > 2 && is_name(&raw[0]) && is_name(&raw[1]) { 2 } else { 1 };
    write_to(name(raw.get(..end)?), said(&raw[end..]))
}

pub(crate) fn scroll(words: &[String]) -> Option<Touch> {
    let is_scroll = |w: &String| ["scroll", "swipe"].iter().any(|s| similarity(w, s) >= 0.75);
    let at = words.iter().take(2).position(is_scroll)?;
    let has = |of: &[&str]| words[at + 1..].iter().any(|w| of.contains(&w.as_str()));
    let toward = match () {
        () if has(&["up", "top"]) => Toward::Up,
        () if has(&["left"]) => Toward::Left,
        () if has(&["right"]) => Toward::Right,
        () => Toward::Down,
    };
    let far = match () {
        () if has(&["little", "bit", "slightly"]) => Far::Little,
        () if has(&["top", "bottom", "end", "way"]) => Far::End,
        () => Far::Page,
    };
    Some(Touch::Scroll { toward, far })
}

/// "open Rahul's chat", "chat with Rahul", "read the last message from Rahul".
pub(crate) fn chat(raw: &[&str]) -> Option<Vec<Touch>> {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let word = |i: usize| words.get(i).map_or("", String::as_str);
    let open = |person: String| (!person.is_empty()).then_some(Touch::OpenChat { person });
    if word(0) == "read" {
        let last = words.iter().position(|w| ["last", "latest", "message", "messages", "chat"].contains(&w.as_str()))?;
        let from = words.iter().rposition(|w| ["from", "by", "of"].contains(&w.as_str()));
        let person = name(from.filter(|&f| f > last).map_or(&raw[1..last], |f| &raw[f + 1..]));
        return Some(open(person).into_iter().chain([Touch::ReadLast]).collect());
    }
    if word(0) == "what" && word(1) == "did" && raw.len() > 3 && word(raw.len() - 1) == "say" {
        return Some(vec![open(name(&raw[2..raw.len() - 1]))?, Touch::ReadLast]);
    }
    let start = usize::from(["open", "show", "start"].contains(&word(0)));
    let rest = &words[start..];
    if let Some(at) = rest.windows(2).position(|w| w[0] == "chat" && ["with", "of"].contains(&w[1].as_str())).filter(|&at| at < 2) {
        return Some(vec![open(name(&raw[start + at + 2..]))?]);
    }
    if start == 1 && raw.len() > 2 {
        let end = raw.len();
        if ["chat", "chats", "conversation"].contains(&word(end - 1)) {
            return Some(vec![open(name(&raw[1..end - 1])).filter(|_| word(1) != "whatsapp")?]);
        }
        if word(end - 2) == "on" && word(end - 1) == "whatsapp" {
            return Some(vec![open(name(&raw[1..end]))?]);
        }
    }
    None
}

pub(crate) fn tap(raw: &[&str], words: &[String]) -> Option<Touch> {
    let whole = words.join(" ");
    let finger = FINGERS.iter().find_map(|(verb, touch)| Some((verb.split(' ').count(), touch, whole.strip_prefix(verb)?)));
    let (verb, touch) = match finger {
        Some((count, touch, rest)) if rest.starts_with(' ') => (count, *touch),
        _ if raw.len() > 1 && TAP.contains(&norm(raw[0]).as_str()) => (1, (|name| Touch::Tap { name }) as fn(String) -> Touch),
        _ => return None,
    };
    let words = &words[verb - 1..];
    // Lone numbers are often heard as the word that sounds the same.
    let skip = usize::from(words.len() > 2 && ["on", "number"].contains(&words[1].as_str()));
    let label = words[1 + skip..].join(" ");
    let label = match label.as_str() {
        "to" | "too" => "2",
        "for" => "4",
        "won" => "1",
        "ate" => "8",
        l => l.strip_prefix("the ").unwrap_or(l),
    };
    Some(touch(label.to_owned()))
}

fn said(raw: &[&str]) -> String {
    raw.join(" ").trim_end_matches([',', ';']).to_owned()
}

/// "my mom's" to "mom".
fn name(raw: &[&str]) -> String {
    let small = raw.iter().take_while(|w| SMALL.contains(&norm(w).as_str())).count();
    let words = &raw[small..];
    let end = words.windows(2).position(|w| norm(w[0]) == "on" && norm(w[1]) == "whatsapp").unwrap_or(words.len());
    if let Some(number) = phone_number(&words[..end]) {
        return number;
    }
    let name = words[..end].join(" ");
    let name = name.trim_matches(|c: char| !c.is_alphanumeric());
    ["'s", "\u{2019}s"].iter().find_map(|s| name.strip_suffix(s)).unwrap_or(name).to_owned()
}

/// "the number 98765 43210" in one piece, if it is a phone number and nothing else.
fn phone_number(words: &[&str]) -> Option<String> {
    let is_around = |w: &&&str| ["number", "no", "contact", "phone", "mobile", "specific", "this", "the", "a"].contains(&norm(w).as_str());
    let said: String = words.iter().filter(|w| !is_around(w)).copied().collect();
    let digits: String = said.chars().filter(char::is_ascii_digit).collect();
    let is_number = (7..=15).contains(&digits.len()) && said.chars().all(|c| c.is_ascii_digit() || "+-().,".contains(c));
    is_number.then(|| if said.starts_with('+') { format!("+{digits}") } else { digits })
}

/// Which of `names` was meant by `wanted`: none, one, or several that fit
/// equally well, so the user has to choose.
pub fn choose(wanted: &str, names: &[&str]) -> Vec<usize> {
    let words = |s: &str| romanize(s).split_whitespace().map(norm).filter(|w| !w.is_empty()).collect::<Vec<_>>();
    let wanted = words(wanted);
    let whole = wanted.concat();
    if whole.is_empty() {
        return Vec::new();
    }
    let score = |name: &&str| {
        let name = words(name);
        let all = name.concat();
        let share = whole.len() as f32 / all.len().max(whole.len()) as f32;
        let part = name.windows(wanted.len()).map(|w| similarity(&w.concat(), &whole)).fold(0.0, f32::max);
        // A part of a long text says less than a short label.
        let part = if part >= SURE { part * (0.9 + 0.05 * share) } else { 0.0 };
        let alike = similarity(&sound(&all), &sound(&whole)).max(name.windows(wanted.len()).map(|w| similarity(&sound(&w.concat()), &sound(&whole))).fold(0.0, f32::max) * 0.95);
        // "Preeya" and "Priya" sound the same.
        similarity(&all, &whole).max(part).max(if alike >= 0.9 { alike * ALIKE } else { 0.0 })
    };
    let scores: Vec<f32> = names.iter().map(score).collect();
    let best = scores.iter().copied().fold(0.0, f32::max);
    if best < 0.7 {
        return Vec::new();
    }
    (0..names.len()).filter(|&i| scores[i] >= best - 0.02).collect()
}
