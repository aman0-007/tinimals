//! What the pet wears: a nightcap in bed, something for the festivals, and
//! otherwise what suits the weather.

use crate::clock::{date_from_days, days_from_date};
use crate::{Clock, Weather};

/// In the order of the blocks in clothes.png.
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
}

/// Holi and Diwali follow the moon: (year, month and day of each).
const FESTIVALS: [(i64, (i64, i64), (i64, i64)); 10] = [
    (2026, (3, 4), (11, 8)),
    (2027, (3, 22), (10, 29)),
    (2028, (3, 11), (10, 17)),
    (2029, (3, 1), (11, 5)),
    (2030, (3, 20), (10, 26)),
    (2031, (3, 9), (11, 14)),
    (2032, (3, 27), (11, 2)),
    (2033, (3, 16), (10, 22)),
    (2034, (3, 5), (11, 10)),
    (2035, (3, 24), (10, 30)),
];

pub fn outfit(now: &Clock, is_asleep: bool, weather: Option<&Weather>) -> Option<Outfit> {
    let today = now.day();
    let (year, month, day) = date_from_days(today);
    if is_asleep && !(7..21).contains(&now.hour()) {
        return Some(Outfit::Nightcap);
    }
    if month == 12 && (20..=26).contains(&day) {
        return Some(Outfit::SantaHat);
    }
    festival(year, today).or_else(|| weather.filter(|_| !is_asleep)?.outfit())
}

fn festival(year: i64, today: i64) -> Option<Outfit> {
    let (_, holi, diwali) = FESTIVALS.iter().find(|f| f.0 == year)?;
    // The day before and after too, as calendars differ by a day.
    let is_near = |(m, d): (i64, i64)| days_from_date(year, m, d).is_some_and(|at| (at - today).abs() <= 1);
    if is_near(*holi) {
        Some(Outfit::Colours)
    } else {
        is_near(*diwali).then_some(Outfit::Lamps)
    }
}
