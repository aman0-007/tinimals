//! The way as a map app tells it in its notification, and how the pet passes
//! that on while it rides along.

use serde::{Deserialize, Serialize};

/// The turn is told once more at this many times the distance where it is time
/// to turn, if it was told long before that.
const SOON: f32 = 5.0;
const LONG_BEFORE: f32 = 1.7;

/// What the user, and so the pet, travels by.
#[derive(Clone, Copy, Debug, Default, Deserialize, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Vehicle {
    Foot,
    Bicycle,
    #[default]
    Motorcycle,
    Car,
}

impl Vehicle {
    /// Nearer than this many metres, it is time to turn.
    pub(crate) fn near(self) -> f32 {
        match self {
            Vehicle::Foot => 30.0,
            Vehicle::Bicycle => 45.0,
            Vehicle::Motorcycle | Vehicle::Car => 80.0,
        }
    }

    /// "Goa by car" to "Goa", and the car.
    pub(crate) fn after(place: &str) -> (String, Option<Vehicle>) {
        let words = place.to_lowercase();
        let ways = [
            (Vehicle::Foot, &["on foot", "by foot", "by walk", "by walking", "walking"][..]),
            (Vehicle::Bicycle, &["by bicycle", "by cycle", "on my bicycle", "on my cycle", "on bicycle", "on cycle"]),
            (Vehicle::Motorcycle, &["by motorcycle", "by motorbike", "by bike", "by scooter", "by scooty", "on my bike", "on my scooter", "on bike", "on motorcycle"]),
            (Vehicle::Car, &["by car", "by taxi", "by cab", "in my car", "in the car"]),
        ];
        for (vehicle, ends) in ways {
            // Lower case may be longer in some languages, where none of these words end it.
            let end = ends.iter().find(|end| words.len() == place.len() && words.strip_suffix(*end).is_some_and(|rest| rest.ends_with(' ') && !rest.trim().is_empty()));
            if let Some(end) = end {
                return (place[..place.len() - end.len()].trim().to_string(), Some(vehicle));
            }
        }
        (place.to_string(), None)
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Turn {
    Left,
    Right,
    Straight,
    Back,
    Roundabout,
    Arrive,
}

impl Turn {
    fn read(words: &str) -> Option<Turn> {
        // Streets may be called anything.
        let what = [" onto ", " toward ", " towards ", " on ", ", then "].iter().fold(words, |w, cut| w.split(cut).next().unwrap_or(w));
        let has = |all: &[&str]| all.iter().any(|w| what.split(|c: char| !c.is_alphanumeric() && c != '-').any(|part| part == *w));
        if has(&["arrive", "arrived", "arriving", "destination"]) {
            Some(Turn::Arrive)
        } else if has(&["u-turn", "uturn"]) {
            Some(Turn::Back)
        } else if has(&["roundabout", "circle", "rotary"]) {
            Some(Turn::Roundabout)
        } else if has(&["left"]) {
            Some(Turn::Left)
        } else if has(&["right"]) {
            Some(Turn::Right)
        } else {
            has(&["straight", "continue", "head", "merge", "proceed"]).then_some(Turn::Straight)
        }
    }

    fn arrow(self) -> char {
        match self {
            Turn::Left => '\u{2190}',
            Turn::Right => '\u{2192}',
            Turn::Straight => '\u{2191}',
            Turn::Back => '\u{21a9}',
            Turn::Roundabout => '\u{21bb}',
            Turn::Arrive => '\u{2691}',
        }
    }
}

/// What comes next on the way.
#[derive(Clone, Debug, PartialEq)]
pub struct Route {
    /// As written, and in metres.
    distance: Option<(String, f32)>,
    pub turn: Option<Turn>,
    /// "Turn left onto MG Road", or only the road.
    what: String,
    /// "12 min · 5 km · 10:45 ETA"
    rest: Option<String>,
    /// How far away it was when the pet told it last.
    told: Option<f32>,
}

impl Route {
    /// `lines` are the texts of the notification, in any order. None if they say nothing.
    pub fn read(lines: &[String]) -> Option<Route> {
        let (mut distance, mut what, mut rest) = (None, Vec::new(), None);
        for line in lines.iter().flat_map(|l| l.split('\n')).map(str::trim).filter(|l| !l.is_empty()) {
            if is_rest(line) {
                rest.get_or_insert_with(|| line.to_string());
                continue;
            }
            for part in line.split([' ', '\u{a0}']).collect::<Vec<_>>().join(" ").split(['\u{b7}', '\u{2022}']).flat_map(|p| p.split(" - ")).flat_map(|p| p.split(" \u{2013} ")) {
                let part = part.trim();
                let (found, words) = after_distance(part);
                if distance.is_none() {
                    distance = found;
                }
                if !words.is_empty() && !what.iter().any(|w: &String| w == words) {
                    what.push(words.to_string());
                }
            }
        }
        let what = what.join(" ");
        let turn = Turn::read(&format!("{} ", what.to_lowercase()));
        (!what.is_empty() || distance.is_some()).then_some(Route { distance, turn, what, rest, told: None })
    }

    /// For the bubble. With a `picture` of the turn beside it, it needs no arrow.
    pub fn describe(&self, picture: bool) -> String {
        let arrow = self.turn.filter(|_| !picture).map(|t| t.arrow().to_string());
        let first: Vec<String> = arrow.into_iter().chain(self.distance.as_ref().map(|d| d.0.clone())).collect();
        let lines = [first.join(" "), self.what.clone(), self.rest.clone().unwrap_or_default()];
        lines.into_iter().filter(|l| !l.is_empty()).collect::<Vec<_>>().join("\n")
    }

    /// What is worth saying, now that it was `before`. At `near` metres it is time to turn.
    pub fn news(&mut self, before: Option<&Route>, near: f32) -> Option<String> {
        let metres = self.distance.as_ref().map(|d| d.1);
        // The next turn may have the same words as the last one.
        let last = before.filter(|b| b.what == self.what && b.distance.as_ref().map_or(0.0, |d| d.1) + near > metres.unwrap_or(0.0));
        let told = last.and_then(|l| l.told);
        self.told = told;
        let Some(metres) = metres.filter(|_| !self.what.is_empty()) else {
            // Without a distance it only says that it looks for the way, or that this is the place.
            return (self.turn == Some(Turn::Arrive) && last.is_none()).then(|| ARRIVED.to_string());
        };
        let is_due = told.is_none_or(|told| told > near && metres <= near || told > SOON * near && told > LONG_BEFORE * metres && metres <= SOON * near);
        if !is_due {
            return None;
        }
        self.told = Some(metres);
        if self.turn == Some(Turn::Arrive) && metres <= near {
            return Some(ARRIVED.to_string());
        }
        let what = if self.turn.is_some() { lower_first(&self.what) } else { format!("go toward {}", self.what.trim_start_matches("toward ").trim_start_matches("towards ")) };
        let distance = &self.distance.as_ref()?.0;
        Some(if metres <= near { format!("Now {what}") } else { format!("In {}, {what}", spoken(distance, metres)) })
    }

    /// How far it still is, for a voice.
    pub fn tell(&self) -> String {
        let rest = self.rest.as_deref().map(|rest| {
            rest.split(' ').map(|word| match word {
                "min" => "minutes",
                "km" => "kilometres",
                "h" | "hr" => "hours",
                "m" => "metres",
                "\u{b7}" => "and",
                other => other,
            }).collect::<Vec<_>>().join(" ")
        });
        let next = self.distance.as_ref().map(|(distance, metres)| format!("Next, in {}: {}", spoken(distance, *metres), lower_first(&self.what)));
        [rest.map(|rest| format!("{rest} to go")), next].into_iter().flatten().collect::<Vec<_>>().join(". ")
    }
}

const ARRIVED: &str = "We are there!";

fn lower_first(text: &str) -> String {
    let mut letters = text.chars();
    letters.next().map_or(String::new(), |first| first.to_lowercase().chain(letters).collect())
}

/// The time and distance that are left, rather than the next turn.
fn is_rest(line: &str) -> bool {
    let words = line.to_lowercase();
    let has = |w: &str| words.split(|c: char| !c.is_alphabetic()).any(|part| part == w);
    has("eta") || (has("min") || has("mins") || has("hr") || has("h")) && words.chars().any(|c| c.is_ascii_digit())
}

/// "200 m Turn left" to 200 metres and "Turn left".
fn after_distance(text: &str) -> (Option<(String, f32)>, &str) {
    let bare = text.strip_prefix("In ").or(text.strip_prefix("in ")).unwrap_or(text);
    let digits = bare.len() - bare.trim_start_matches(|c: char| c.is_ascii_digit() || c == '.' || c == ',').len();
    // "1,2 km" in some countries, but "1,200 ft".
    let number = &bare[..digits];
    let number = if number.rsplit(',').next().is_some_and(|last| number.contains(',') && last.len() == 3) { number.replace(',', "") } else { number.replace(',', ".") };
    let Ok(number) = number.parse::<f32>() else { return (None, text) };
    let after = bare[digits..].trim_start();
    let unit: String = after.chars().take_while(|c| c.is_alphabetic()).collect();
    let metres = match unit.to_lowercase().as_str() {
        "m" | "metres" | "meters" | "metre" | "meter" => 1.0,
        "km" | "kilometres" | "kilometers" => 1000.0,
        "ft" | "feet" => 0.3048,
        "yd" | "yards" => 0.9144,
        "mi" | "mile" | "miles" => 1609.0,
        _ => return (None, text),
    };
    let left = after[unit.len()..].trim_start_matches([',', ':', '.', ' ']);
    (Some((bare[..bare.len() - after.len() + unit.len()].to_string(), number * metres)), left)
}

/// "1.2 km" as a voice should say it.
fn spoken(distance: &str, metres: f32) -> String {
    let digits: String = distance.chars().take_while(|c| !c.is_alphabetic()).collect();
    let unit = distance.trim_start_matches(|c: char| !c.is_alphabetic()).to_lowercase();
    let unit = match unit.as_str() {
        "m" => "metres",
        "km" if metres == 1000.0 => "kilometre",
        "km" => "kilometres",
        "ft" => "feet",
        "yd" => "yards",
        "mi" => "miles",
        other => return format!("{} {other}", digits.trim()),
    };
    format!("{} {unit}", digits.trim())
}
