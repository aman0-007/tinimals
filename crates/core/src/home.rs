//! The small house in the corner of the screen, and how it is decorated.

use crate::season::Air;
use crate::since::Since;
use crate::{Clock, Festival, Season, Weather};
use std::time::Duration;

/// Cells for each picture, and how long each of them lasts.
const CELLS: usize = 2;
const FRAME: f32 = 0.7;

/// In the order of the rows in home.png.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Decor {
    Plain,
    Snow,
    Christmas,
    Diwali,
    Holi,
    Rain,
}

impl Decor {
    pub fn at(now: &Clock, weather: Option<&Weather>) -> Self {
        match Festival::at(now) {
            Some(Festival::Christmas | Festival::NewYear) => return Decor::Christmas,
            Some(Festival::Diwali) => return Decor::Diwali,
            Some(Festival::Holi) => return Decor::Holi,
            _ => {}
        }
        match Air::at(Season::at(now), weather) {
            Air::Snowy | Air::Cold => Decor::Snow,
            Air::Wet => Decor::Rain,
            Air::Mild | Air::Hot => Decor::Plain,
        }
    }

    fn is_moving(self) -> bool {
        matches!(self, Decor::Christmas | Decor::Diwali | Decor::Rain)
    }
}

#[derive(Default)]
pub(crate) struct Home {
    /// Whether it stays when the pet is not there.
    pub always: bool,
    age: Since,
}

impl Home {
    pub fn advance(&mut self, dt: f32) {
        self.age.advance(dt);
    }

    /// The cell of home.png.
    pub fn cell(&self, decor: Decor) -> usize {
        let frame = if decor.is_moving() { (self.age.secs() / FRAME) as usize % CELLS } else { 0 };
        decor as usize * CELLS + frame
    }

    /// How long that cell lasts, if it changes.
    pub fn frame(decor: Decor) -> Option<Duration> {
        decor.is_moving().then(|| Duration::from_secs_f32(FRAME))
    }
}
