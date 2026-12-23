//! Sentences that open something with words of the user's own: a search, a
//! song, the way to somewhere, a phone number, or one of the settings.

use crate::voice::{closest_app, norm};
use crate::Vehicle;
use serde::Serialize;

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Page {
    Wifi,
    Bluetooth,
    MobileData,
    Hotspot,
    Battery,
    Display,
    Sound,
    Location,
    Airplane,
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Music {
    Play,
    Pause,
    Next,
    Previous,
}

#[derive(Clone, Debug, PartialEq, Serialize)]
#[serde(tag = "what", rename_all = "snake_case")]
pub enum Launch {
    /// On the web, or in the app with this index.
    Search { text: String, app: Option<usize> },
    /// A song or video, in that app if one was named.
    Play { text: String, app: Option<usize> },
    /// By the vehicle that was named, if any. `maps`: with the map app rather than the pet.
    Directions { text: String, by: Option<Vehicle>, maps: bool },
    /// Fills in the number; the user presses call.
    Call { text: String },
    Settings { page: Page },
}

impl Launch {
    pub(crate) fn describe(&self) -> String {
        match self {
            Launch::Search { text, .. } => format!("Looking up {text}"),
            Launch::Play { text, .. } => format!("\u{266a} {text}"),
            Launch::Directions { text, .. } => format!("The way to {text}"),
            Launch::Call { text } => format!("Looking for {text}'s number"),
            Launch::Settings { .. } => "Here you can switch it".into(),
        }
    }
}

const PAGES: [(Page, &[&str]); 9] = [
    (Page::Wifi, &["wifi", "wi fi"]),
    (Page::Bluetooth, &["bluetooth", "blue tooth"]),
    (Page::MobileData, &["mobile data", "data", "internet"]),
    (Page::Hotspot, &["hotspot", "hot spot"]),
    (Page::Battery, &["battery"]),
    (Page::Display, &["display", "screen"]),
    (Page::Sound, &["sound", "sounds"]),
    (Page::Location, &["location", "gps"]),
    (Page::Airplane, &["airplane mode", "aeroplane mode", "flight mode"]),
];

/// "open wifi settings", "turn off bluetooth".
pub(crate) fn settings(words: &[String]) -> Option<Launch> {
    let small = |w: &&String| !["open", "show", "go", "to", "the", "my", "turn", "switch", "on", "off", "settings", "setting"].contains(&w.as_str());
    let has = |of: &[&str]| words.iter().any(|w| of.contains(&w.as_str()));
    let about = words.iter().filter(small).cloned().collect::<Vec<_>>().join(" ");
    let (page, _) = PAGES.iter().find(|(_, names)| names.contains(&about.as_str()))?;
    // "Open sound" could be an app, and "battery" is a question.
    let is_switch = has(&["turn", "switch", "open"]) && !matches!(page, Page::Battery | Page::Display | Page::Sound);
    (has(&["settings", "setting"]) || is_switch).then_some(Launch::Settings { page: *page })
}

/// "India Gate in Google Maps" to "India Gate", and that it is for the map app.
fn in_maps(place: String) -> (String, bool) {
    let words: Vec<&str> = place.split_whitespace().collect();
    let ends = [&["google", "maps"][..], &["google", "map"], &["maps"]];
    let end = ends.iter().find(|end| {
        let rest = words.len().saturating_sub(end.len());
        rest > 1 && words[rest..].iter().zip(**end).all(|(a, b)| norm(a) == *b) && ["on", "in", "with", "using"].contains(&norm(words[rest - 1]).as_str())
    });
    match end {
        Some(end) => (words[..words.len() - end.len() - 1].join(" "), true),
        None => (place, false),
    }
}

/// Requests that carry words of the user's own.
pub(crate) fn launch(raw: &[&str], apps: &[String]) -> Option<Launch> {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let after = |starts: &[&str]| starts.iter().find_map(|start| {
        let count = start.split(' ').count();
        let fits = words.len() > count && start.split(' ').zip(&words).all(|(a, b)| a == b);
        fits.then(|| said(&raw[count..]))
    });
    let directions = ["navigate to", "directions to", "show me the way to", "take me to", "show the way to", "how do i get to", "start navigating to", "start navigation to", "start the navigation to"];
    if let Some(text) = after(&directions) {
        // "to Goa by car in Google Maps", or the other way round.
        let (text, by) = Vehicle::after(&text);
        let (text, maps) = in_maps(text);
        let (text, by) = if by.is_none() { Vehicle::after(&text) } else { (text, by) };
        return Some(Launch::Directions { text, by, maps });
    }
    if let Some(text) = after(&["search for", "search", "google", "look up"]) {
        let (text, app) = inside(&text, apps);
        return Some(Launch::Search { text, app });
    }
    let text = after(&["play the song", "play song", "play the video", "play songs by", "play songs from", "play music by", "play some", "play"])?;
    let (text, app) = inside(&text, apps);
    // These are games to play with the pet.
    (!["ball", "with your ball", "with me", "dead"].contains(&text.to_lowercase().as_str())).then_some(Launch::Play { text, app })
}

/// The place in "what is the weather in Goa", or nothing for where the user is.
pub(crate) fn weather_in(raw: &[&str]) -> Option<Option<String>> {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let start: Vec<&str> = "what is the weather in".split(' ').collect();
    if words.len() <= start.len() || start.iter().zip(&words).any(|(a, b)| a != b) {
        return None;
    }
    let place = &words[start.len()..];
    // It knows only how it is now.
    let is_later = |w: &String| ["tomorrow", "week", "weekend", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "yesterday"].contains(&w.as_str());
    if place.iter().any(is_later) {
        return None;
    }
    let is_here = ["here", "my", "our", "this"].contains(&place[0].as_str());
    Some((!is_here).then(|| said(&raw[start.len()..])))
}

/// "call mom". Not for "call mom at 5 pm", which is a reminder.
pub(crate) fn call(raw: &[&str]) -> Option<Launch> {
    let verb = norm(raw.first()?);
    let start = if raw.get(1).is_some_and(|w| ["my", "to"].contains(&norm(w).as_str())) { 2 } else { 1 };
    let is_call = ["call", "dial", "phone"].contains(&verb.as_str()) && (1..=4).contains(&raw.len().saturating_sub(start));
    let text = is_call.then(|| said(&raw[start..]))?;
    (!["me", "it", "you", "app"].contains(&text.to_lowercase().as_str())).then_some(Launch::Call { text })
}

/// "Perfect on Spotify" to "Perfect", and Spotify.
fn inside(text: &str, apps: &[String]) -> (String, Option<usize>) {
    let words: Vec<&str> = text.split(' ').collect();
    let at = words.iter().rposition(|w| ["on", "in"].contains(&norm(w).as_str())).filter(|&at| at > 0 && at + 1 < words.len());
    let name = |at: usize| words[at + 1..].iter().map(|w| norm(w)).collect::<Vec<_>>();
    match at {
        Some(at) if name(at) == ["google"] => (words[..at].join(" "), None),
        Some(at) => match closest_app(&name(at), apps).filter(|(fit, _)| *fit >= 0.8) {
            Some((_, app)) => (words[..at].join(" "), Some(app)),
            None => (text.to_owned(), None),
        },
        None => (text.to_owned(), None),
    }
}

fn said(raw: &[&str]) -> String {
    raw.join(" ").trim_end_matches([',', '.', '?', '!']).to_owned()
}
