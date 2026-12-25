//! Works out what a spoken sentence asks for. Speech recognition mishears, so
//! everything is compared by similarity rather than letter by letter.

use crate::hindi::{in_english, romanize, sound};
use crate::launch::{self, Launch, Music};
use crate::phrasing::{contradict, lead, plain, times};
use crate::touch::{self, Far, Key, Shot, Touch};
use crate::notes::{note, Note};
use crate::{focus, games, parse, Clock, Entry, Work};

/// Similarity from 0 to 1 that counts as the same words.
pub(crate) const SURE: f32 = 0.8;
/// What only sounds the same counts for a little less.
pub(crate) const ALIKE: f32 = 0.96;
const LIKELY: f32 = 0.66;
/// Close enough to ask "did you mean ...?".
const WORTH_ASKING: f32 = 0.6;

#[derive(Clone, Debug, PartialEq)]
pub enum Request {
    /// On, off, or whichever it is not now.
    Flashlight(Option<bool>),
    /// Index into the list of app names.
    OpenApp(usize),
    /// The same, or whichever is in front.
    CloseApp(Option<usize>),
    Remember(Entry),
    Photo { selfie: bool },
    FlipCoin,
    RollDie,
    /// Rock, paper, scissors.
    PlayHands,
    GuessNumber,
    /// The crystal ball answers.
    Fortune,
    Choose(Vec<String>),
    PickNumber(u32, u32),
    /// Tell what other apps reported, or only what matters.
    Inbox { important: bool },
    /// Answer the message that came last.
    Reply(String),
    /// Pick up the phone, or not.
    Call { pick_up: bool },
    /// Remember or forget something.
    Note(Note),
    /// Whatever the user mostly wants at this time.
    Usual,
    /// The last request once more.
    Again,
    /// Bring another pet to play with.
    Invite,
    /// Stop leading the way.
    EndRoute,
    /// Tell how far it still is, and what comes next.
    TellRoute,
    /// The user had a glass of water.
    Drank,
    TellWater,
    /// Tell what today brings.
    Brief,
    /// What is in the calendar today, or tomorrow.
    Agenda { tomorrow: bool },
    /// Answer this about what the camera sees.
    LookAt(String),
    /// Find the answer to this on the internet.
    LookUp(String),
    Pomodoro,
    /// Read or code along for so long, and listen to nothing else.
    Focus { secs: i64, work: Option<Work> },
    EndFocus,
    Stopwatch,
    Sleep,
    Wake,
    Hide,
    /// Silence whatever is ringing, or end what is being done.
    Stop,
    /// End the timer, and nothing else.
    StopClock,
    TellTime,
    TellBattery,
    TellWeather,
    /// The same, somewhere else.
    WeatherIn(String),
    Music(Music),
    Launch(Launch),
    /// Things to do in the app that is open, in this order.
    Touch(Vec<Touch>),
    /// Start or stop listening to one request after the other.
    Session(bool),
    /// Yes or no, to a question the app asked.
    Answer(bool),
}

/// Said before a request, as in "hey fox, flip a coin".
const PETS: [&str; 17] =
    ["benny", "fox", "foxy", "panda", "lion", "stormy", "ember", "rusty", "gizmo", "hooty", "owl", "tocky", "turtle", "pockets", "clover", "rabbit", "bunny"];

/// Only these exact words, because they can send a message.
const YES: [&str; 7] = ["yes", "yeah", "yep", "yes send it", "yes please", "confirm", "yes send"];
const NO: [&str; 8] = ["no", "nope", "no dont", "dont send", "dont send it", "do not send", "cancel", "cancel it"];

/// A request may follow another one only if it starts with one of these.
pub(crate) const VERBS: &[&str] = &[
    "brief", "look",
    "open", "launch", "scroll", "swipe", "go", "tap", "click", "press", "type", "write", "send", "read", "message", "show",
    "turn", "switch", "flip", "take", "delete", "clear", "erase", "set", "start", "stop", "hit", "chat", "change", "replace",
    "lock", "close", "quit", "exit", "volume", "mute", "unmute", "increase", "reduce",
    "play", "pause", "resume", "skip", "next", "previous", "search", "google", "navigate", "call", "zoom", "copy", "cut", "paste", "select",
    "long", "double", "make", "raise", "lower", "move", "bring", "check", "tell", "say", "remove", "undo", "look", "find", "give", "toss", "ask", "wish", "shut",
    "click", "share", "forward", "pull", "grab", "remind", "wake", "dim", "put", "page", "roll", "throw", "choose", "pick", "reply", "answer", "reject",
];

const OPEN: [&str; 4] = ["open", "launch", "start", "run"];
const CLOSE: [&str; 3] = ["close", "quit", "exit"];
/// Said after those, exactly, for the app in front.
const THIS: [&str; 7] = ["app", "the app", "this app", "current app", "the current app", "this", "it"];

const PHRASES: &[(&str, Request)] = &[
    ("start listening", Request::Session(true)),
    ("keep listening", Request::Session(true)),
    ("listen to me", Request::Session(true)),
    ("start session", Request::Session(true)),
    ("stop listening", Request::Session(false)),
    ("stop session", Request::Session(false)),
    ("end session", Request::Session(false)),
    ("flip a coin", Request::FlipCoin),
    ("toss a coin", Request::FlipCoin),
    ("flip coin", Request::FlipCoin),
    ("heads or tails", Request::FlipCoin),
    ("roll a dice", Request::RollDie),
    ("roll the dice", Request::RollDie),
    ("roll a die", Request::RollDie),
    ("throw a dice", Request::RollDie),
    ("throw the dice", Request::RollDie),
    ("rock paper scissors", Request::PlayHands),
    ("play rock paper scissors", Request::PlayHands),
    ("lets play rock paper scissors", Request::PlayHands),
    ("stone paper scissors", Request::PlayHands),
    ("play stone paper scissors", Request::PlayHands),
    ("guess the number", Request::GuessNumber),
    ("lets guess the number", Request::GuessNumber),
    ("play guess the number", Request::GuessNumber),
    ("number game", Request::GuessNumber),
    ("play the number game", Request::GuessNumber),
    ("tell my fortune", Request::Fortune),
    ("ask the crystal ball", Request::Fortune),
    ("crystal ball", Request::Fortune),
    ("magic ball", Request::Fortune),
    ("will i be lucky today", Request::Fortune),
    ("read my notifications", Request::Inbox { important: false }),
    ("read the notifications", Request::Inbox { important: false }),
    ("read my messages", Request::Inbox { important: false }),
    ("read my new messages", Request::Inbox { important: false }),
    ("any new messages", Request::Inbox { important: false }),
    ("do i have new messages", Request::Inbox { important: false }),
    ("what did i miss", Request::Inbox { important: false }),
    ("whats new", Request::Inbox { important: false }),
    ("anything important", Request::Inbox { important: true }),
    ("is there anything important", Request::Inbox { important: true }),
    ("what is important", Request::Inbox { important: true }),
    ("did i miss anything important", Request::Inbox { important: true }),
    ("summarise my notifications", Request::Inbox { important: true }),
    ("answer the call", Request::Call { pick_up: true }),
    ("answer the phone", Request::Call { pick_up: true }),
    ("pick up the phone", Request::Call { pick_up: true }),
    ("pick up the call", Request::Call { pick_up: true }),
    ("pick up", Request::Call { pick_up: true }),
    ("accept the call", Request::Call { pick_up: true }),
    ("receive the call", Request::Call { pick_up: true }),
    ("reject the call", Request::Call { pick_up: false }),
    ("reject call", Request::Call { pick_up: false }),
    ("decline the call", Request::Call { pick_up: false }),
    ("cut the call", Request::Call { pick_up: false }),
    ("hang up", Request::Call { pick_up: false }),
    ("end the call", Request::Call { pick_up: false }),
    ("start pomodoro", Request::Pomodoro),
    ("stop pomodoro", Request::Pomodoro),
    ("pomodoro", Request::Pomodoro),
    ("start stopwatch", Request::Stopwatch),
    ("stop stopwatch", Request::Stopwatch),
    ("stopwatch", Request::Stopwatch),
    ("go to sleep", Request::Sleep),
    ("sleep", Request::Sleep),
    ("good night", Request::Sleep),
    ("wake up", Request::Wake),
    ("invite a friend", Request::Invite),
    ("invite your friend", Request::Invite),
    ("call your friend", Request::Invite),
    ("bring a friend", Request::Invite),
    ("stop navigation", Request::EndRoute),
    ("stop the navigation", Request::EndRoute),
    ("stop navigating", Request::EndRoute),
    ("end navigation", Request::EndRoute),
    ("end the navigation", Request::EndRoute),
    ("cancel navigation", Request::EndRoute),
    ("cancel the navigation", Request::EndRoute),
    ("exit navigation", Request::EndRoute),
    ("stop directions", Request::EndRoute),
    ("stop the directions", Request::EndRoute),
    ("how far is it", Request::TellRoute),
    ("how far is it now", Request::TellRoute),
    ("how far do we have to go", Request::TellRoute),
    ("how much time is left", Request::TellRoute),
    ("how long will it take", Request::TellRoute),
    ("when will we reach", Request::TellRoute),
    ("when do we arrive", Request::TellRoute),
    ("are we there yet", Request::TellRoute),
    ("what is the next turn", Request::TellRoute),
    ("where do i turn", Request::TellRoute),
    ("where do i have to turn", Request::TellRoute),
    ("where should i turn", Request::TellRoute),
    ("i drank water", Request::Drank),
    ("i drank some water", Request::Drank),
    ("i drank a glass of water", Request::Drank),
    ("i had water", Request::Drank),
    ("i had a glass of water", Request::Drank),
    ("how much water did i drink", Request::TellWater),
    ("how much water did i drink today", Request::TellWater),
    ("how many glasses of water did i drink", Request::TellWater),
    ("how many glasses did i drink today", Request::TellWater),
    ("good morning", Request::Brief),
    ("brief me", Request::Brief),
    ("my briefing", Request::Brief),
    ("give me a briefing", Request::Brief),
    ("morning briefing", Request::Brief),
    ("how is my day", Request::Brief),
    ("how does my day look", Request::Brief),
    ("what does my day look like", Request::Brief),
    ("tell me about my day", Request::Brief),
    ("whats on my calendar", Request::Agenda { tomorrow: false }),
    ("what is on my calendar today", Request::Agenda { tomorrow: false }),
    ("whats on my calendar today", Request::Agenda { tomorrow: false }),
    ("do i have any meetings today", Request::Agenda { tomorrow: false }),
    ("any meetings today", Request::Agenda { tomorrow: false }),
    ("what are my plans today", Request::Agenda { tomorrow: false }),
    ("my agenda", Request::Agenda { tomorrow: false }),
    ("whats on my calendar tomorrow", Request::Agenda { tomorrow: true }),
    ("what is on my calendar tomorrow", Request::Agenda { tomorrow: true }),
    ("do i have any meetings tomorrow", Request::Agenda { tomorrow: true }),
    ("any meetings tomorrow", Request::Agenda { tomorrow: true }),
    ("what are my plans tomorrow", Request::Agenda { tomorrow: true }),
    ("do my usual", Request::Usual),
    ("do the usual", Request::Usual),
    ("the usual", Request::Usual),
    ("my usual", Request::Usual),
    ("do what i usually do", Request::Usual),
    ("repeat that", Request::Again),
    ("look at this", Request::LookAt(String::new())),
    ("what do you see", Request::LookAt(String::new())),
    ("what am i holding", Request::LookAt(String::new())),
    ("what is in front of me", Request::LookAt(String::new())),
    ("what is this in front of me", Request::LookAt(String::new())),
    ("look through the camera", Request::LookAt(String::new())),
    ("use the camera and tell me what this is", Request::LookAt(String::new())),
    ("hide", Request::Hide),
    ("go away", Request::Hide),
    ("stop", Request::Stop),
    ("be quiet", Request::Stop),
    ("stop ringing", Request::Stop),
    ("stop the photo", Request::Stop),
    ("cancel the photo", Request::Stop),
    ("stop the task", Request::Stop),
    ("cancel the task", Request::Stop),
    ("stop the timer", Request::StopClock),
    ("stop timer", Request::StopClock),
    ("cancel the timer", Request::StopClock),
    ("cancel timer", Request::StopClock),
    ("end the timer", Request::StopClock),
    ("stop the countdown", Request::StopClock),
    ("cancel the countdown", Request::StopClock),
    ("what time is it", Request::TellTime),
    ("what is the time", Request::TellTime),
    ("tell me the time", Request::TellTime),
    ("how much battery is left", Request::TellBattery),
    ("how much battery", Request::TellBattery),
    ("battery level", Request::TellBattery),
    ("battery", Request::TellBattery),
    ("weather", Request::TellWeather),
    ("what is the weather", Request::TellWeather),
    ("whats the weather like", Request::TellWeather),
    ("how is the weather", Request::TellWeather),
    ("is it raining", Request::TellWeather),
    ("how hot is it", Request::TellWeather),
    ("how cold is it", Request::TellWeather),
    ("what is the temperature", Request::TellWeather),
    ("temperature", Request::TellWeather),
    ("play music", Request::Music(Music::Play)),
    ("play the music", Request::Music(Music::Play)),
    ("play some music", Request::Music(Music::Play)),
    ("play a song", Request::Music(Music::Play)),
    ("play the song", Request::Music(Music::Play)),
    ("play the video", Request::Music(Music::Play)),
    ("resume", Request::Music(Music::Play)),
    ("resume the music", Request::Music(Music::Play)),
    ("continue the music", Request::Music(Music::Play)),
    ("pause", Request::Music(Music::Pause)),
    ("pause the music", Request::Music(Music::Pause)),
    ("pause the song", Request::Music(Music::Pause)),
    ("pause the video", Request::Music(Music::Pause)),
    ("stop the music", Request::Music(Music::Pause)),
    ("stop music", Request::Music(Music::Pause)),
    ("stop the song", Request::Music(Music::Pause)),
    ("next song", Request::Music(Music::Next)),
    ("next track", Request::Music(Music::Next)),
    ("play the next song", Request::Music(Music::Next)),
    ("play next song", Request::Music(Music::Next)),
    ("skip", Request::Music(Music::Next)),
    ("skip this song", Request::Music(Music::Next)),
    ("change the song", Request::Music(Music::Next)),
    ("previous song", Request::Music(Music::Previous)),
    ("previous track", Request::Music(Music::Previous)),
    ("play the previous song", Request::Music(Music::Previous)),
    ("play the last song", Request::Music(Music::Previous)),
];

/// Everything asked for in one sentence, as in "open WhatsApp, then open
/// Rahul's chat and scroll up". None if any part of it is unclear.
pub fn understand_all(text: &str, apps: &[String], now: &Clock) -> Option<Vec<Request>> {
    if let Some(yes_or_no) = answer(&tidy(text)) {
        return Some(vec![yes_or_no]);
    }
    if let Some(note) = note(text, apps, now) {
        return Some(vec![Request::Note(note)]);
    }
    let raw = name_the_photo(&spoken_words(text));
    if let Some(way) = crate::phrasing::way(&raw) {
        return understand(&way, apps, now).map(|way| vec![way]);
    }
    let parts = clauses(&raw, apps, now);
    let one = |part: &&[&str]| understand_repeated(part, apps, now).or_else(|| run_together(part, apps, now));
    let all = parts.iter().map(one).collect::<Option<Vec<_>>>();
    let mut all = send_in_chat(all.map(|all| all.concat()).or_else(|| run_together(&raw, apps, now))?, apps)?;
    // "Open YouTube and search for cats" means there.
    for i in 1..all.len() {
        let Request::OpenApp(opened) = all[i - 1] else { continue };
        if let Request::Launch(Launch::Search { app: app @ None, .. } | Launch::Play { app: app @ None, .. }) = &mut all[i] {
            *app = Some(opened);
        }
    }
    Some(all)
}

/// "Take a photo and send it to Mom": says "the photo" where "it" means that.
fn name_the_photo<'a>(raw: &[&'a str]) -> Vec<&'a str> {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let is = |i: usize, of: &[&str]| words.get(i).is_some_and(|w| of.contains(&w.as_str()));
    let Some(taken) = (0..raw.len()).find(|&i| is(i, &touch::PICTURES)) else { return raw.to_vec() };
    // Those have words of the user's own.
    if (0..taken).any(|i| is(i, &["type", "write", "message", "text", "saying", "remind", "say", "tell"])) {
        return raw.to_vec();
    }
    let mut named = Vec::new();
    let mut i = 0;
    while i < raw.len() {
        named.push(raw[i]);
        i += 1;
        // "On WhatsApp" is only the way there.
        let is_place = i > 1 && is(i - 2, &["on", "in", "via", "through", "using", "open"]);
        if i <= taken + 1 || is_place || !is(i - 1, &touch::SHARE) {
            continue;
        }
        let is_it = is(i, &["it", "this", "that", "them"]);
        let after = i + usize::from(is_it);
        let has_person = (after..after + 3).any(|at| is(at, &["to", "with"]));
        if has_person && (is_it || is(i, &["to", "with", "on"])) {
            *named.last_mut().expect("just added") = "send";
            named.extend(["the", "photo"]);
            i = after;
        } else if is_it && (after == raw.len() || is(after, &["and", "then"])) {
            // "Open Mom's chat and share it"
            *named.last_mut().expect("just added") = "send";
        }
    }
    named
}

/// A photo goes to its chat at once, so nothing has to be opened before. None
/// if it should go through another app, which takes somebody who looks.
fn send_in_chat(all: Vec<Request>, apps: &[String]) -> Option<Vec<Request>> {
    let mut done: Vec<Request> = Vec::new();
    for request in all {
        let is_shot = |r: &Request| matches!(r, Request::Photo { .. }) || matches!(r, Request::Touch(t) if t[..] == [Touch::Press { key: Key::Screenshot }]);
        let request = match (&request, done.last()) {
            (Request::Touch(now), Some(Request::Touch(before))) if now[..] == [Touch::Send] && done.iter().any(is_shot) => match &before[..] {
                [Touch::OpenChat { person }] => {
                    let send = Request::Touch(vec![Touch::SendPhoto { person: person.clone() }]);
                    done.pop();
                    send
                }
                _ => request,
            },
            _ => request,
        };
        if let (Request::Touch(now), Some(Request::OpenApp(app))) = (&request, done.last()) {
            if matches!(now[..], [Touch::SendPhoto { .. }]) {
                if norm(apps.get(*app)?) != "whatsapp" {
                    return None;
                }
                done.pop();
            }
        }
        done.push(request);
    }
    Some(done)
}

/// Whether doing it several times makes sense, and does no harm.
fn is_repeatable(request: &Request) -> bool {
    use Key::*;
    let is_step = |t: &Touch| match t {
        Touch::Scroll { far, .. } => *far != Far::End,
        Touch::Press { key } => matches!(key, Back | VolumeUp | VolumeDown | BrightnessUp | BrightnessDown),
        Touch::Zoom { .. } => true,
        _ => false,
    };
    match request {
        Request::Touch(touches) => touches.iter().all(is_step),
        Request::Music(music) => matches!(music, Music::Next | Music::Previous),
        _ => false,
    }
}

/// One request, or several of the same as in "go back three times".
fn understand_repeated(raw: &[&str], apps: &[String], now: &Clock) -> Option<Vec<Request>> {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    if let Some((count, said_in)) = times(&words) {
        if let Some(one) = understand(&raw[..raw.len() - said_in].join(" "), apps, now).filter(is_repeatable) {
            return Some(vec![one; count]);
        }
    }
    if let Some((shot, person)) = touch::send_photo(&spoken_words(&plain(raw))) {
        let taking = match shot {
            Shot::Last => None,
            Shot::Photo => Some(Request::Photo { selfie: false }),
            Shot::Selfie => Some(Request::Photo { selfie: true }),
            Shot::Screenshot => Some(Request::Touch(vec![Touch::Press { key: Key::Screenshot }])),
        };
        return Some(taking.into_iter().chain([Request::Touch(vec![Touch::SendPhoto { person }])]).collect());
    }
    understand(&raw.join(" "), apps, now).map(|one| vec![one])
}

/// Requests without a word in between, as in "open WhatsApp scroll down". Only
/// for those without words of the user's own, which could contain anything.
fn run_together(raw: &[&str], apps: &[String], now: &Clock) -> Option<Vec<Request>> {
    let is_simple = |r: &Request| match r {
        Request::Touch(t) => !t.iter().any(|t| matches!(t, Touch::Type { .. } | Touch::Replace { .. } | Touch::Send | Touch::Enter)),
        Request::Launch(_) | Request::Remember(_) | Request::Answer(_) | Request::Hide | Request::LookAt(_) | Request::LookUp(_) | Request::Again | Request::Usual => false,
        _ => true,
    };
    let at = (1..raw.len()).rev().filter(|&i| VERBS.contains(&norm(raw[i]).as_str()));
    at.into_iter().find_map(|i| {
        let end = understand_repeated(&raw[i..], apps, now).filter(|r| r.iter().all(is_simple))?;
        let start = understand_repeated(&raw[..i], apps, now).filter(|r| r.iter().all(is_simple));
        let start = start.or_else(|| run_together(&raw[..i], apps, now))?;
        // The same twice is only said twice, unless it can go further.
        let is_echo = start == end && !end.iter().all(is_repeatable);
        Some(if is_echo { start } else { [start, end].concat() })
    })
}

/// Speech recognition offers several versions of a sentence, the likeliest
/// first. Takes the first that makes sense, but a yes or no only from the top.
pub fn understand_any(texts: &[String], apps: &[String], now: &Clock) -> Option<Vec<Request>> {
    let understood = texts.iter().map(|text| understand_all(text, apps, now)).enumerate();
    let mut understood = understood.filter(|(i, r)| *i == 0 || !matches!(r.as_deref(), Some([Request::Answer(_)]))).filter_map(|(_, r)| r);
    let first = understood.next()?;
    // A name that is on this phone beats a likelier one that is not.
    let is_unknown = |all: &[Request]| matches!(all, [Request::Launch(Launch::Search { app: None, .. } | Launch::Play { app: None, .. })]);
    let named = |all: &Vec<Request>| matches!(&all[..], [Request::OpenApp(_) | Request::Launch(Launch::Search { app: Some(_), .. } | Launch::Play { app: Some(_), .. })]);
    if is_unknown(&first) { Some(understood.find(named).unwrap_or(first)) } else { Some(first) }
}

/// Cuts at "then", "and" and commas, but only where a clear request follows.
fn clauses<'a>(raw: &'a [&'a str], apps: &[String], now: &Clock) -> Vec<&'a [&'a str]> {
    let joins = |w: &str| ["and", "then", "also"].contains(&norm(w).as_str());
    let mut parts = Vec::new();
    let mut end = raw.len();
    let is_reminder = raw.iter().take(4).any(|w| norm(w) == "remind");
    for i in (1..raw.len()).rev().filter(|_| !is_reminder) {
        let before = raw[i - 1];
        if i >= end || joins(raw[i]) || !(joins(before) || before.ends_with([',', '.', ';'])) {
            continue;
        }
        let is_whose = raw[i..end].last().is_some_and(|w| norm(w) == "chat");
        if !is_whose && !VERBS.contains(&norm(raw[i]).as_str()) {
            continue;
        }
        let Some(request) = understand_repeated(&raw[i..end], apps, now).map(|mut all| all.remove(0)) else { continue };
        // Words to type may well contain "and take a photo".
        let dictating = raw[..i].iter().any(|w| ["type", "write", "message", "text", "saying"].contains(&norm(w).as_str()));
        let ends_typing = matches!(&request, Request::Touch(t) if matches!(t[0], Touch::Send | Touch::Enter | Touch::Press { key: Key::Back | Key::Home }));
        if dictating && norm(before) != "then" && !ends_typing {
            continue;
        }
        parts.push(&raw[i..end]);
        end = i;
        while end > 0 && joins(raw[end - 1]) {
            end -= 1;
        }
    }
    if end > 0 {
        parts.push(&raw[..end]);
    }
    parts.reverse();
    parts
}

pub fn understand(text: &str, apps: &[String], now: &Clock) -> Option<Request> {
    // Elsewhere, "again" is only a filler.
    if ["do it again", "do that again", "do the same again", "once more", "one more time"].contains(&tidy(text).join(" ").as_str()) {
        return Some(Request::Again);
    }
    let text = &plain(&spoken_words(text));
    let words = tidy(text);
    if words.is_empty() {
        return None;
    }
    let raw = &spoken_words(text)[..];
    let spoken = words.concat();
    answer(&words)
        .or_else(|| focus::request(text))
        .or_else(|| reply(raw).map(Request::Reply))
        .or_else(|| about(raw))
        .or_else(|| games::choices(raw).map(Request::Choose))
        .or_else(|| games::range(&words).map(|(from, to)| Request::PickNumber(from, to)))
        .or_else(|| touch::dictation(raw).map(Request::Touch))
        .or_else(|| launch::weather_in(raw).map(|place| place.map_or(Request::TellWeather, Request::WeatherIn)))
        .or_else(|| close_app(&words, apps, SURE))
        .or_else(|| phrase(&words, SURE))
        .or_else(|| touch::scroll(&words).map(|t| Request::Touch(vec![t])))
        .or_else(|| photo(&words))
        .or_else(|| flashlight(&words))
        .or_else(|| launch::settings(&words).map(Request::Launch))
        .or_else(|| go_to(&words, apps))
        .or_else(|| launch::launch(raw, apps).map(Request::Launch))
        .or_else(|| open_app(&words, apps, SURE))
        .or_else(|| touch::chat(raw).map(Request::Touch))
        .or_else(|| open_app(&words, apps, 0.7))
        .or_else(|| close_app(&words, apps, 0.7))
        .or_else(|| touch::tap(raw, &words).map(|t| Request::Touch(vec![t])))
        .or_else(|| parse(&reminder(&words), now).ok().filter(|_| !is_story(&words)).map(Request::Remember))
        .or_else(|| launch::call(raw).map(Request::Launch))
        // "I have a meeting tomorrow" does not ask for any.
        .or_else(|| phrase(&words, LIKELY).filter(|r| !matches!(r, Request::Agenda { .. }) || !is_story(&words)))
        // Whatever came before it, a coin is for flipping.
        .or_else(|| spoken.ends_with("coin").then_some(Request::FlipCoin))
}

/// "Reply that I am late", or "tell her that ...": the words after it. With a name, it is a message.
fn reply(raw: &[&str]) -> Option<String> {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let is = |i: usize, of: &[&str]| words.get(i).is_some_and(|w| of.contains(&w.as_str()));
    if !is(0, &["reply", "answer"]) || is(0, &["answer"]) && !is(1, &["that", "with", "saying"]) {
        return None;
    }
    let is_someone = |i| is(i, &["him", "her", "them"]);
    let start = match () {
        () if is(1, &["to"]) && is_someone(2) => 3,
        () if is(1, &["to"]) => return None,
        () => 1 + usize::from(is_someone(1)),
    };
    let start = start + usize::from(is(start, &["that", "with", "saying"]));
    (raw.len() > start).then(|| raw[start..].join(" "))
}

/// "Look up who won the match", "look through the camera: is this ripe".
fn about(raw: &[&str]) -> Option<Request> {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let rest = |start: &[&str]| (words.len() > start.len() && words.iter().zip(start).all(|(w, s)| w == s)).then(|| raw[start.len()..].join(" "));
    // "on YouTube" is a search there.
    let is_somewhere = words.len() > 4 && words[words.len() - 2] == "on";
    let camera = rest(&["look", "through", "the", "camera"]).or_else(|| rest(&["look", "at", "this", "and"]));
    camera.map(Request::LookAt).or_else(|| rest(&["look", "up"]).filter(|_| !is_somewhere).map(Request::LookUp))
}

/// Tells about someone, rather than asking for something.
fn is_story(words: &[String]) -> bool {
    ["i", "im", "he", "hes", "she", "shes", "we", "were", "they", "theyre", "you", "your", "it", "its", "that", "thats", "this", "there", "his", "her", "their", "the", "give", "come", "what", "why", "where", "when"]
        .contains(&words[0].as_str())
}

/// "go to WhatsApp", "show me YouTube", "switch to Chrome".
fn go_to(words: &[String], apps: &[String]) -> Option<Request> {
    let starts: [&[&str]; 6] = [&["go", "to"], &["take", "me", "to"], &["show", "me"], &["show"], &["switch", "to"], &["go", "back", "to"]];
    let rest = starts.iter().find_map(|start| words.strip_prefix(&start.iter().map(|w| (*w).to_owned()).collect::<Vec<_>>()[..]))?;
    let rest = if rest.first().is_some_and(|w| w == "the" || w == "my") { &rest[1..] } else { rest };
    let sure = |name: &[String]| closest_app(name, apps).filter(|(fit, _)| !name.is_empty() && *fit >= SURE).map(|(_, app)| Request::OpenApp(app));
    with_or_without_app(rest, sure)
}

fn phrase(words: &[String], least: f32) -> Option<Request> {
    let spoken = &words.concat();
    let scored = PHRASES.iter().filter(|(p, _)| !contradict(words, p)).map(|(p, r)| (similarity(spoken, &p.replace(' ', "")), r));
    let (score, request) = scored.max_by(|a, b| a.0.total_cmp(&b.0))?;
    let (closer, _, touch) = touch::phrase(words);
    if closer > score && closer >= SURE {
        return Some(Request::Touch(vec![touch]));
    }
    (score >= least).then(|| request.clone())
}

fn answer(words: &[String]) -> Option<Request> {
    let said = words.join(" ");
    let is = |of: &[&str]| of.contains(&said.as_str());
    (is(&YES) || is(&NO)).then(|| Request::Answer(is(&YES)))
}

/// "click a photo", "take my picture", "selfie".
fn photo(words: &[String]) -> Option<Request> {
    let is_any = |word: &str, of: &[&str]| of.iter().any(|o| similarity(word, o) >= 0.75);
    let has = |of: &[&str]| words.iter().any(|w| is_any(w, of));
    let selfie = has(&["selfie", "selfies"]);
    let starts = words.len() == 1 || is_any(&words[0], &["click", "take", "capture", "snap", "shoot"]);
    if !starts || !(selfie || has(&["photo", "picture", "photograph", "pic"])) {
        return None;
    }
    // "Take a photo open WhatsApp" goes on.
    if words.iter().any(|w| ["open", "launch", "send", "share"].contains(&w.as_str())) {
        return None;
    }
    let of_me = words.iter().any(|w| ["me", "my", "us", "myself"].contains(&w.as_str()));
    Some(Request::Photo { selfie: selfie || of_me })
}

fn flashlight(words: &[String]) -> Option<Request> {
    let small = ["turn", "switch", "put", "the", "my", "it", "a", "is"];
    let mut on = None;
    let mut rest = String::new();
    for word in words {
        match word.as_str() {
            "on" => on = Some(true),
            "off" | "of" => on = Some(false),
            w if small.contains(&w) => {}
            w => rest.push_str(w),
        }
    }
    let is_light = |s: &str| ["flashlight", "flash", "torch", "light", "lights", "torchlight"].iter().any(|l| similarity(s, l) >= LIKELY);
    if on.is_some() {
        return is_light(&rest).then_some(Request::Flashlight(on));
    }
    // "torch on" often arrives as one word, such as "torchan".
    match rest.as_str() {
        r if similarity(r, "torchon") >= SURE => Some(Request::Flashlight(Some(true))),
        r if similarity(r, "torchoff") >= SURE => Some(Request::Flashlight(Some(false))),
        r if similarity(r, "flashlight") >= SURE || r == "torch" => Some(Request::Flashlight(None)),
        _ => None,
    }
}

fn open_app(words: &[String], apps: &[String], least: f32) -> Option<Request> {
    with_or_without_app(words, |words| named_app(words, &OPEN, apps).filter(|(fit, _)| *fit >= least).map(|(_, app)| Request::OpenApp(app)))
}

fn close_app(words: &[String], apps: &[String], least: f32) -> Option<Request> {
    let (verb, rest) = words.split_first()?;
    if CLOSE.contains(&verb.as_str()) && THIS.contains(&rest.join(" ").as_str()) {
        return Some(Request::CloseApp(None));
    }
    with_or_without_app(words, |words| named_app(words, &CLOSE, apps).filter(|(fit, _)| *fit >= least).map(|(_, app)| Request::CloseApp(Some(app))))
}

/// "app" may belong to the name, as in "whats app", or not.
fn with_or_without_app(words: &[String], find: impl Fn(&[String]) -> Option<Request>) -> Option<Request> {
    let shorter = words.strip_suffix(&["app".to_owned()]).filter(|w| !w.is_empty());
    find(words).or_else(|| find(shorter?))
}

/// The app closest to the one in "open WhatsApp", if that starts with one of
/// the `verbs`, and how well it fits.
fn named_app(words: &[String], verbs: &[&str], apps: &[String]) -> Option<(f32, usize)> {
    let (verb, name) = words.split_first()?;
    let name = if name.first().is_some_and(|w| w == "the" || w == "my") { &name[1..] } else { name };
    if name.is_empty() || !verbs.iter().any(|v| similarity(verb, v) >= 0.75) {
        return None;
    }
    closest_app(name, apps)
}

pub(crate) fn closest_app(name: &[String], apps: &[String]) -> Option<(f32, usize)> {
    let wanted = name.concat();
    let score = |app: &String| {
        let app = romanize(app).to_lowercase();
        let whole: String = app.chars().filter(|c| c.is_alphanumeric()).collect();
        let mut best = similarity(&wanted, &whole);
        // "maps", "google maps" and "Maps" are all the same app.
        for maker in ["google", "samsung"] {
            for (a, b) in [(wanted.as_str(), whole.as_str()), (whole.as_str(), wanted.as_str())] {
                if let Some(short) = a.strip_prefix(maker).filter(|s| !s.is_empty()) {
                    best = best.max(similarity(short, b) * 0.98);
                }
            }
        }
        if app.split_whitespace().any(|w| w == wanted) {
            best = best.max(0.85);
        }
        // "Vatsap" is spelled quite differently, but sounds the same.
        best.max(similarity(&sound(&wanted), &sound(&whole)) * ALIKE)
    };
    let scored = apps.iter().enumerate().map(|(i, app)| (score(app), i));
    scored.max_by(|a, b| a.0.total_cmp(&b.0).then(b.1.cmp(&a.1)))
}

/// Whether it was understood only because it is somewhat like a request, which
/// a better listener should have a look at.
pub(crate) fn is_vague(texts: &[String], apps: &[String], now: &Clock) -> bool {
    let Some(all) = understand_any(texts, apps, now) else { return true };
    let [request] = &all[..] else { return false };
    let is_exact = |text: &String| {
        let words = tidy(&plain(&spoken_words(text)));
        let ways = |least: f32| [phrase(&words, least), open_app(&words, apps, least), close_app(&words, apps, least)];
        let fits = |least: f32| ways(least).iter().flatten().any(|r| r == request);
        !words.is_empty() && (fits(SURE) || !fits(LIKELY) && !words.concat().ends_with("coin"))
    };
    !texts.iter().any(|text| understand_all(text, apps, now).as_deref() == Some(&all) && is_exact(text))
}

/// Whether it only calls the pet, as in "hey fox".
pub(crate) fn is_name(text: &str) -> bool {
    let words = tidy(text);
    words.last().is_some_and(|w| PETS.contains(&w.as_str())) && words.iter().all(|w| PETS.contains(&w.as_str()) || ["hey", "hi", "hello", "ok"].contains(&w.as_str()))
}

/// The request that something unclear may have meant, in words to ask about.
/// Never one that sends or pays.
pub fn guess(texts: &[String], apps: &[String]) -> Option<String> {
    let ideas = texts.iter().map(|text| tidy(text)).filter(|words| !words.is_empty() && words.len() <= 6).flat_map(|words| {
        let spoken = words.concat();
        let fixed = PHRASES.iter().filter(|(p, _)| !contradict(&words, p)).map(|(p, _)| (similarity(&spoken, &p.replace(' ', "")), (*p).to_owned()));
        let (fit, named, touch) = touch::phrase(&words);
        let touch = (!matches!(touch, Touch::Send | Touch::Enter)).then(|| (fit, named.to_owned()));
        let is_closing = CLOSE.iter().chain(&["clothes", "clause", "clues"]).any(|v| similarity(&words[0], v) >= 0.7);
        let verb = if is_closing { "close" } else { "open" };
        // The verb may be what was misheard, or missing.
        let whole = closest_app(&words, apps);
        let rest = closest_app(&words[1..], apps).filter(|_| words.len() > 1);
        let app = whole.into_iter().chain(rest).max_by(|a, b| a.0.total_cmp(&b.0));
        let app = app.map(|(fit, app)| (fit, format!("{verb} {}", apps[app])));
        fixed.chain(touch).chain(app).collect::<Vec<_>>()
    });
    let (fit, best) = ideas.max_by(|a, b| a.0.total_cmp(&b.0))?;
    (fit >= WORTH_ASKING).then_some(best)
}

/// Whether `text` is already a whole request that does no harm, so that there
/// is no need to wait for more words.
pub fn is_clear(text: &str) -> bool {
    const SCROLLING: [&str; 13] =
        ["scroll", "swipe", "up", "down", "left", "right", "a", "little", "bit", "to", "the", "top", "bottom"];
    const LIGHT: [&str; 9] = ["turn", "switch", "the", "on", "off", "flashlight", "torch", "light", "flash"];
    let english = in_english(text);
    let words = tidy(english.as_deref().unwrap_or(text));
    let all = |of: &[&str]| words.len() > 1 && words.iter().all(|w| of.contains(&w.as_str()));
    let ends = |of: &[&str]| words.last().is_some_and(|w| of.contains(&w.as_str()));
    if all(&SCROLLING) {
        return ["scroll", "swipe"].contains(&words[0].as_str()) && ends(&["up", "down", "left", "right", "little", "bit", "top", "bottom"]);
    }
    if all(&LIGHT) {
        return matches!(flashlight(&words), Some(Request::Flashlight(Some(_))));
    }
    let spoken = words.concat();
    let is = |p: &str| p.replace(' ', "") == spoken;
    let harmless = |r: &Request| {
        matches!(
            r,
            Request::FlipCoin
                | Request::RollDie
                | Request::Call { .. }
                | Request::Stop
                | Request::TellTime
                | Request::TellBattery
                | Request::Session(false)
                | Request::Music(Music::Pause | Music::Next | Music::Previous)
        )
    };
    let (fit, _, touch) = touch::phrase(&words);
    PHRASES.iter().any(|(p, r)| is(p) && harmless(r))
        || focus::request(&words.join(" ")) == Some(Request::EndFocus)
        || fit == 1.0 && (touch == Touch::Numbers || matches!(touch, Touch::Press { key } if !matches!(key, Key::Lock | Key::CloseAll)))
}

/// Lower-case words without politeness, and with numbers as digits.
pub(crate) fn tidy(text: &str) -> Vec<String> {
    let clean: String = text.chars().map(|c| if c.is_alphanumeric() || c == ':' { c } else if c == '\'' { '\0' } else { ' ' }).collect();
    let clean = clean.replace('\0', "").to_lowercase();
    let mut words: Vec<String> = clean.split_whitespace().map(str::to_owned).collect();
    words.drain(..prefix(&words));
    while words.len() > 1 && words.last().is_some_and(|w| w == "please") {
        words.pop();
    }
    numbers(&words)
}

/// Whether a sentence stops where more has to follow, as in "open Rahul's chat
/// and", so that the user only paused.
pub(crate) fn is_unfinished(text: &str) -> bool {
    const MORE: [&str; 10] = ["and", "then", "the", "my", "with", "saying", "for", "to", "of", "a"];
    const ALONE: [&str; 14] =
        ["open", "launch", "close", "call", "tap", "click", "press", "type", "write", "message", "search", "send a message", "play the", "navigate"];
    let words = tidy(&plain(&spoken_words(text)));
    let (Some(first), Some(last)) = (words.first(), words.last()) else { return false };
    // "Tap to" is a two, and what is typed may end in any way.
    let is_whole = ["tap", "type", "write", "press", "click"].contains(&first.as_str());
    ALONE.contains(&words.join(" ").as_str()) || words.len() > 1 && !is_whole && VERBS.contains(&first.as_str()) && MORE.contains(&last.as_str())
}

/// The number said alone, or as "the second one".
pub(crate) fn lone_number(text: &str) -> Option<u32> {
    const PLACES: [&str; 9] = ["first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth"];
    let words = tidy(text);
    let words: Vec<&str> = words.iter().map(String::as_str).filter(|w| !["the", "number"].contains(w)).collect();
    let place = |w: &str| PLACES.iter().position(|p| *p == w).map(|i| i as u32 + 1);
    match words[..] {
        ["to" | "too"] => Some(2),
        ["for"] => Some(4),
        ["won"] => Some(1),
        ["ate"] => Some(8),
        [w] => w.parse().ok().or_else(|| place(w)),
        [w, "one" | "1"] => place(w),
        _ => None,
    }
}

/// How many words at the start only call the pet or are polite.
fn prefix(words: &[String]) -> usize {
    let is_pet = |w: &String| PETS.contains(&w.as_str());
    let mut skip = 0;
    if words.len() > 2 && ["hey", "ok", "hi", "hello"].contains(&words[0].as_str()) && is_pet(&words[1]) {
        skip = 2;
    } else if let Some(at) = words.iter().take(3).position(is_pet) {
        // Its "hey" is often misheard, as in "a fox, open YouTube".
        let goes_on = words.get(at + 1).is_some_and(|w| at == 0 || VERBS.contains(&w.as_str()) || lead(&words[at + 1..]) > 0);
        skip = if goes_on { at + 1 } else { 0 };
    }
    loop {
        match lead(&words[skip..]) {
            0 => return skip,
            // "ok" may also come before the pet's name.
            more => skip += more,
        }
        if words.len() > skip + 1 && is_pet(&words[skip]) {
            skip += 1;
        }
    }
}

/// The words as they were heard, without those that only call the pet.
pub(crate) fn spoken_words(text: &str) -> Vec<&str> {
    let mut raw: Vec<&str> = text.split_whitespace().filter(|w| !norm(w).is_empty()).collect();
    raw.drain(..prefix(&raw.iter().map(|w| norm(w)).collect::<Vec<_>>()));
    raw
}

/// One word in lower case, without punctuation.
pub(crate) fn norm(word: &str) -> String {
    word.chars().filter(|c| c.is_alphanumeric()).collect::<String>().to_lowercase()
}

fn number(word: &str) -> Option<u32> {
    const SMALL: [&str; 20] = [
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    ];
    const TENS: [&str; 8] = ["twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"];
    let small = SMALL.iter().position(|s| *s == word).map(|n| n as u32);
    let tens = || TENS.iter().position(|s| *s == word).map(|n| n as u32 * 10 + 20);
    small.or_else(tens).or_else(|| word.parse().ok().filter(|n| *n < 10_000))
}

/// "twenty five minutes" to "25 minutes", "five thirty p m" to "5:30 pm".
fn numbers(words: &[String]) -> Vec<String> {
    let mut out: Vec<String> = Vec::new();
    let mut i = 0;
    let word = |i: usize| words.get(i).map(String::as_str);
    while let Some(w) = word(i) {
        i += 1;
        if (w == "p" || w == "a") && word(i) == Some("m") {
            out.push(format!("{w}m"));
            i += 1;
            continue;
        }
        let Some(mut n) = number(w) else {
            out.push(w.to_owned());
            continue;
        };
        let unit = |i: usize| word(i).and_then(number).filter(|u| (1..10).contains(u));
        if n >= 20 && n % 10 == 0 && n < 100 {
            if let Some(u) = unit(i) {
                n += u;
                i += 1;
            }
        }
        // Two numbers in a row are a time of day.
        let minutes = word(i).and_then(number).filter(|m| (1..=12).contains(&n) && (10..60).contains(m));
        if let Some(mut m) = minutes {
            i += 1;
            if let Some(u) = unit(i).filter(|_| m >= 20 && m % 10 == 0) {
                m += u;
                i += 1;
            }
            out.push(format!("{n}:{m:02}"));
        } else {
            out.push(n.to_string());
        }
    }
    out
}

/// "timer 25 minutes" is often heard as "time of 25 minutes".
fn reminder(words: &[String]) -> String {
    let mut words = words.to_vec();
    let is_number = |w: Option<&String>| w.is_some_and(|w| w.parse::<u32>().is_ok());
    if words[0].starts_with("timer") || similarity(&words[0], "timer") >= LIKELY {
        words[0] = "timer".into();
        if words.len() > 2 && !is_number(words.get(1)) && is_number(words.get(2)) {
            words.remove(1);
        }
    }
    words.join(" ")
}

/// 1 for equal words, 0 for entirely different ones.
pub(crate) fn similarity(a: &str, b: &str) -> f32 {
    let (a, b): (Vec<char>, Vec<char>) = (a.chars().collect(), b.chars().collect());
    let longest = a.len().max(b.len());
    if longest == 0 {
        return 1.0;
    }
    let mut row: Vec<usize> = (0..=b.len()).collect();
    for (i, x) in a.iter().enumerate() {
        let mut corner = row[0];
        row[0] = i + 1;
        for (j, y) in b.iter().enumerate() {
            let change = corner + usize::from(x != y);
            corner = row[j + 1];
            row[j + 1] = change.min(corner + 1).min(row[j] + 1);
        }
    }
    1.0 - row[b.len()] as f32 / longest as f32
}
