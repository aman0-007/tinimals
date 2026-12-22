//! A coin flip: up, spinning, and back down onto the pet's head.

use crate::since::Since;

/// Cells of the coin sheet from one face to the other and back.
const SPIN: [u8; 12] = [0, 1, 2, 3, 4, 5, 6, 5, 4, 3, 2, 1];
const FLIGHT: f32 = 1.3;
const BOUNCE: f32 = 0.28;
const SHOWN: f32 = 4.0;
/// Heights in sprite pixels.
const HIGH: f32 = 44.0;
const LOW: f32 = 4.0;
/// Steps of `SPIN` before it lands.
const STEPS: f32 = 48.0;

/// What to draw: a cell of the coin sheet, this far above the pet's head.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Coin {
    pub sprite: u8,
    pub height: f32,
}

pub(crate) struct Toss {
    age: Since,
    pub heads: bool,
}

impl Toss {
    pub fn new(heads: bool) -> Self {
        Self { age: Since::default(), heads }
    }

    /// Returns true at the moment the coin lands.
    pub fn advance(&mut self, dt: f32) -> bool {
        let before = self.age.secs();
        self.age.advance(dt);
        before < FLIGHT && self.age.secs() >= FLIGHT
    }

    pub fn is_moving(&self) -> bool {
        self.age.secs() < FLIGHT + BOUNCE
    }

    pub fn is_over(&self) -> bool {
        self.age.secs() >= SHOWN
    }

    /// Seconds until it is over, for sleeping while it lies still.
    pub fn left(&self) -> f32 {
        (SHOWN - self.age.secs()).max(0.0)
    }

    pub fn coin(&self) -> Coin {
        let arc = |t: f32, top: f32| 4.0 * top * t * (1.0 - t);
        // Tails is half a turn further.
        let steps = if self.heads { STEPS } else { STEPS + SPIN.len() as f32 / 2.0 };
        let flown = (self.age.secs() / FLIGHT).min(1.0);
        let height = if flown < 1.0 {
            arc(flown, HIGH)
        } else {
            arc(((self.age.secs() - FLIGHT) / BOUNCE).min(1.0), LOW)
        };
        Coin { sprite: SPIN[(steps * flown).round() as usize % SPIN.len()], height }
    }
}
