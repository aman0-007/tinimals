//! What time of the year it is, and what the pet likes to do then. The real
//! weather, once it is known, has more to say than the calendar.

use crate::clock::{date_from_days, days_from_date};
use crate::{Clock, Move, Scene, Weather};

/// The seasons as India knows them.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Season {
    Winter,
    Spring,
    Summer,
    Monsoon,
    Autumn,
}

impl Season {
    pub fn at(now: &Clock) -> Self {
        match date_from_days(now.day()).1 {
            12 | 1 | 2 => Season::Winter,
            3 => Season::Spring,
            4..=6 => Season::Summer,
            7..=9 => Season::Monsoon,
            _ => Season::Autumn,
        }
    }

    pub fn name(self) -> &'static str {
        match self {
            Season::Winter => "Winter",
            Season::Spring => "Spring",
            Season::Summer => "Summer",
            Season::Monsoon => "Monsoon",
            Season::Autumn => "Autumn",
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Festival {
    NewYear,
    /// Makar Sankranti, the day of the kites.
    Sankranti,
    /// Republic Day and Independence Day.
    National,
    Holi,
    Diwali,
    Christmas,
}

/// Holi and Diwali follow the moon: (year, month and day of each).
const BY_THE_MOON: [(i64, (i64, i64), (i64, i64)); 10] = [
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

impl Festival {
    pub fn at(now: &Clock) -> Option<Self> {
        let today = now.day();
        let (year, month, day) = date_from_days(today);
        match (month, day) {
            (12, 20..=26) => return Some(Festival::Christmas),
            (12, 31) | (1, 1) => return Some(Festival::NewYear),
            (1, 14 | 15) => return Some(Festival::Sankranti),
            (1, 26) | (8, 15) => return Some(Festival::National),
            _ => {}
        }
        let (_, holi, diwali) = BY_THE_MOON.iter().find(|f| f.0 == year)?;
        // The day before and after too, as calendars differ by a day.
        let is_near = |(m, d): (i64, i64)| days_from_date(year, m, d).is_some_and(|at| (at - today).abs() <= 1);
        if is_near(*holi) {
            Some(Festival::Holi)
        } else {
            is_near(*diwali).then_some(Festival::Diwali)
        }
    }

    pub fn name(self) -> &'static str {
        match self {
            Festival::NewYear => "New Year",
            Festival::Sankranti => "Makar Sankranti",
            Festival::National => "a national holiday",
            Festival::Holi => "Holi",
            Festival::Diwali => "Diwali",
            Festival::Christmas => "Christmas",
        }
    }

    pub(crate) fn moves(self) -> &'static [Move] {
        match self {
            Festival::NewYear => &[Move::Sparkler, Move::Cheer],
            Festival::Sankranti => &[Move::Kite],
            Festival::National => &[Move::Flag],
            Festival::Holi => &[Move::Powder],
            Festival::Diwali => &[Move::Sparkler, Move::Present],
            Festival::Christmas => &[Move::Present, Move::Snowman],
        }
    }
}

/// How it feels outside.
#[derive(Clone, Copy, Debug, PartialEq)]
pub(crate) enum Air {
    Snowy,
    Cold,
    Mild,
    Hot,
    Wet,
}

impl Air {
    /// By the weather if that is known and clear about it, or else by the season.
    pub fn at(season: Season, weather: Option<&Weather>) -> Self {
        let usual = match season {
            Season::Winter => Air::Cold,
            Season::Summer => Air::Hot,
            Season::Monsoon => Air::Wet,
            Season::Spring | Season::Autumn => Air::Mild,
        };
        let Some(weather) = weather else { return usual };
        match weather.scene() {
            Scene::Snow => Air::Snowy,
            Scene::Rain | Scene::Storm => Air::Wet,
            _ if weather.is_cold() => Air::Cold,
            _ if weather.is_hot() => Air::Hot,
            _ => usual,
        }
    }
}

/// What it likes to do outside now.
pub(crate) fn pastimes(season: Season, weather: Option<&Weather>) -> &'static [Move] {
    match Air::at(season, weather) {
        Air::Snowy => &[Move::Snowball, Move::Snowman, Move::Shiver],
        Air::Cold => &[Move::Snowball, Move::Snowman, Move::Shiver, Move::Cocoa, Move::Sneeze],
        Air::Hot => &[Move::Sweat, Move::Fan, Move::IceCream],
        Air::Wet => &[Move::Puddle, Move::Boat, Move::Sneeze],
        Air::Mild if season == Season::Spring => &[Move::Butterfly, Move::Garden, Move::Kite],
        Air::Mild => &[Move::FallingLeaf, Move::Kite],
    }
}
