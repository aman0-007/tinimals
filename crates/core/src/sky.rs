//! The weather outside, and the small picture that shows it above the pet.
//! While music plays, notes float there instead, and while the pet is busy with
//! the user, a sign of what it does.

use crate::since::Since;
use crate::Outfit;
use serde::Deserialize;
use std::time::Duration;

/// Older than this it says nothing about now, in seconds.
const STALE: i64 = 3 * 3600;
/// Shows for this long, and again after a while.
const SHOWN: f32 = 12.0;
const HIDDEN: f32 = 600.0;
/// Shows the weather of somewhere else for this long.
pub(crate) const VISIT: f32 = 12.0;
const FRAME: f32 = 0.3;
/// Cells for each picture.
const CELLS: usize = 4;
const HOT: f32 = 33.0;
const COLD: f32 = 15.0;
/// In km/h.
const WINDY: f32 = 38.0;

/// In the order of the rows in sky.png.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Scene {
    Sun,
    Moon,
    Cloud,
    Rain,
    Snow,
    Storm,
    Fog,
    Wind,
    Notes,
    // What the pet does for the user.
    Thinking,
    Working,
}

/// As the forecast tells it. `code` is one of the WMO's weather codes.
#[derive(Clone, Debug, Deserialize, PartialEq)]
pub struct Weather {
    pub code: u32,
    pub is_day: bool,
    pub celsius: f32,
    pub wind: f32,
    pub place: String,
}

impl Weather {
    pub fn scene(&self) -> Scene {
        match self.code {
            95..=99 => Scene::Storm,
            71..=77 | 85 | 86 => Scene::Snow,
            51..=67 | 80..=82 => Scene::Rain,
            45 | 48 => Scene::Fog,
            _ if self.wind >= WINDY => Scene::Wind,
            2 | 3 => Scene::Cloud,
            _ if self.is_day => Scene::Sun,
            _ => Scene::Moon,
        }
    }

    pub(crate) fn is_cold(&self) -> bool {
        self.celsius < COLD
    }

    pub(crate) fn is_hot(&self) -> bool {
        self.celsius >= HOT
    }

    pub fn outfit(&self) -> Option<Outfit> {
        match self.scene() {
            Scene::Rain | Scene::Storm => Some(Outfit::RainHat),
            Scene::Snow => Some(Outfit::Scarf),
            _ if self.is_cold() => Some(Outfit::Scarf),
            Scene::Sun => Some(Outfit::SunHat),
            _ if self.is_day && self.is_hot() => Some(Outfit::SunHat),
            _ => None,
        }
    }

    pub fn describe(&self) -> String {
        let sky = match self.scene() {
            Scene::Storm => "with a thunderstorm",
            Scene::Snow => "and snowing",
            Scene::Rain => "and raining",
            Scene::Fog => "and foggy",
            Scene::Wind => "and windy",
            Scene::Cloud => "and cloudy",
            Scene::Sun => "and sunny",
            _ => "with a clear sky",
        };
        format!("It's {}\u{b0}C {sky} in {}", self.celsius.round(), self.place)
    }

    /// What to know before going out, once it has changed.
    fn warning(&self) -> Option<&'static str> {
        match self.scene() {
            Scene::Storm => Some("Thunder! Better stay inside"),
            Scene::Rain => Some("It's raining! Take an umbrella"),
            Scene::Snow => Some("Look, it's snowing!"),
            _ => None,
        }
    }
}

#[derive(Default)]
pub(crate) struct Sky {
    weather: Option<(Weather, i64)>,
    /// Since the picture was shown or hidden last.
    age: Since,
    is_shown: bool,
    /// The weather somewhere else, and for how many seconds more.
    away: Option<(Weather, f32)>,
    pub has_music: bool,
}

impl Sky {
    /// Returns what is worth saying about the change.
    pub fn set(&mut self, weather: Option<Weather>, now: i64) -> Option<&'static str> {
        let before = self.weather(now).map(Weather::scene);
        self.weather = weather.map(|w| (w, now));
        let weather = self.weather(now)?;
        if before == Some(weather.scene()) {
            return None;
        }
        let warning = weather.warning();
        self.show();
        before.and(warning)
    }

    pub fn show(&mut self) {
        self.is_shown = true;
        self.age = Since::default();
    }

    pub fn weather(&self, now: i64) -> Option<&Weather> {
        self.weather.as_ref().filter(|(_, at)| now - at < STALE).map(|(w, _)| w)
    }

    pub fn visit(&mut self, weather: Weather) {
        self.away = Some((weather, VISIT));
    }

    /// The weather that is in the picture.
    pub fn shown(&self, now: i64) -> Option<&Weather> {
        let home = self.weather(now).filter(|_| self.is_shown && !self.has_music);
        self.away.as_ref().map(|(weather, _)| weather).or(home)
    }

    /// The cell of sky.png to draw now.
    pub fn sprite(&self, now: i64) -> Option<usize> {
        let scene = self.shown(now).map(Weather::scene).or(self.has_music.then_some(Scene::Notes))?;
        Some(self.cell(scene))
    }

    pub fn cell(&self, scene: Scene) -> usize {
        scene as usize * CELLS + (self.age.secs() / FRAME) as usize % CELLS
    }

    pub fn advance(&mut self, dt: f32) {
        self.age.advance(dt);
        if let Some((_, left)) = &mut self.away {
            *left -= dt;
            if *left <= 0.0 {
                self.away = None;
            }
        }
        if self.weather.is_some() && self.age.secs() >= if self.is_shown { SHOWN } else { HIDDEN } {
            self.is_shown = !self.is_shown;
            self.age = Since::default();
        }
    }

    /// How long each picture lasts.
    pub fn frame() -> Duration {
        Duration::from_secs_f32(FRAME)
    }
}
