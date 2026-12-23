//! What the pet wears: a nightcap in bed, something for the festivals, and
//! otherwise what suits the weather and the season.

use crate::season::Air;
use crate::{Clock, Festival, Season, Weather};

/// The number of its sheet in the folder of each character, such as clothes1.png.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Outfit {
    Nightcap = 1,
    SantaHat,
    /// Holi.
    Colours,
    /// Diwali.
    Lamps,
    RainHat,
    /// With a warm cap.
    Scarf,
    /// With sunglasses.
    SunHat,
    /// Goes with any of the others.
    Sweater,
}

/// What it has on, besides a sweater.
pub fn outfit(now: &Clock, is_asleep: bool, weather: Option<&Weather>) -> Option<Outfit> {
    if is_asleep && !(7..21).contains(&now.hour()) {
        return Some(Outfit::Nightcap);
    }
    match Festival::at(now) {
        Some(Festival::Christmas) => return Some(Outfit::SantaHat),
        Some(Festival::Holi) => return Some(Outfit::Colours),
        Some(Festival::Diwali) => return Some(Outfit::Lamps),
        _ if is_asleep => return None,
        _ => {}
    }
    let is_sunny = weather.is_none() && Season::at(now) == Season::Summer && (10..17).contains(&now.hour());
    weather.map_or_else(|| (is_sunny && feels_like_it(now)).then_some(Outfit::SunHat), Weather::outfit)
}

/// Whether it wears a sweater, which it does on some of the cold days' hours.
pub fn sweater(now: &Clock, weather: Option<&Weather>) -> Option<Outfit> {
    let is_cold = matches!(Air::at(Season::at(now), weather), Air::Cold | Air::Snowy);
    (is_cold && feels_like_it(now)).then_some(Outfit::Sweater)
}

/// It changes its clothes every few hours, two times out of three into these.
fn feels_like_it(now: &Clock) -> bool {
    (now.day() + i64::from(now.hour() / 3)).rem_euclid(3) != 0
}
