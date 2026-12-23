//! Things that fly up from the pet's head and come down again: its coin, a die,
//! its hand in a game, and a crystal ball that only glows.

use crate::games::toy;
use crate::since::Since;

/// Cells of the coin sheet from one face to the other and back.
const SPIN: [u8; 12] = [0, 1, 2, 3, 4, 5, 6, 5, 4, 3, 2, 1];
/// The cells of toys.png are counted on from here.
const TOYS: u8 = 7;
const FLIGHT: f32 = 1.3;
const BOUNCE: f32 = 0.28;
const SHOWN: f32 = 4.0;
/// Heights in sprite pixels.
const HIGH: f32 = 44.0;
const LOW: f32 = 4.0;
/// Steps of `SPIN` before it lands.
const STEPS: f32 = 48.0;

/// What to draw: a cell of the coin sheet, or of toys.png after those, this
/// far above the pet's head.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Coin {
    pub sprite: u8,
    pub height: f32,
}

enum Thing {
    Coin { heads: bool },
    /// Shows `spin` on its way, and `end` once it is there.
    Toy { spin: &'static [u8], end: u8 },
}

pub(crate) struct Toss {
    age: Since,
    thing: Thing,
    flight: f32,
    high: f32,
    /// What the pet says once it has landed.
    pub says: String,
}

impl Toss {
    fn new(thing: Thing, flight: f32, high: f32, says: String) -> Self {
        Self { age: Since::default(), thing, flight, high, says }
    }

    pub fn coin(heads: bool) -> Self {
        Self::new(Thing::Coin { heads }, FLIGHT, HIGH, if heads { "Heads!" } else { "Tails!" }.into())
    }

    /// `number` from 1 to 6.
    pub fn die(number: u8, says: String) -> Self {
        Self::new(Thing::Toy { spin: &toy::TUMBLING, end: number - 1 }, FLIGHT, HIGH, says)
    }

    /// Shakes its fist, then shows its hand.
    pub fn hand(end: u8, says: String) -> Self {
        Self::new(Thing::Toy { spin: &[toy::HANDS], end }, 0.8, 10.0, says)
    }

    pub fn orb(says: String) -> Self {
        Self::new(Thing::Toy { spin: &toy::ORB, end: toy::ORB[1] }, 2.2, 0.0, says)
    }

    /// Returns true at the moment it lands.
    pub fn advance(&mut self, dt: f32) -> bool {
        let before = self.age.secs();
        self.age.advance(dt);
        before < self.flight && self.age.secs() >= self.flight
    }

    pub fn is_moving(&self) -> bool {
        self.age.secs() < self.flight + BOUNCE
    }

    fn end(&self) -> f32 {
        self.flight + SHOWN - FLIGHT
    }

    pub fn is_over(&self) -> bool {
        self.age.secs() >= self.end()
    }

    /// Seconds until it is over, for sleeping while it lies still.
    pub fn left(&self) -> f32 {
        (self.end() - self.age.secs()).max(0.0)
    }

    pub fn view(&self) -> Coin {
        let arc = |t: f32, top: f32| 4.0 * top * t * (1.0 - t);
        let flown = (self.age.secs() / self.flight).min(1.0);
        let height = if flown < 1.0 {
            arc(flown, self.high)
        } else {
            arc(((self.age.secs() - self.flight) / BOUNCE).min(1.0), LOW.min(self.high))
        };
        let sprite = match self.thing {
            Thing::Coin { heads } => {
                // Tails is half a turn further.
                let steps = if heads { STEPS } else { STEPS + SPIN.len() as f32 / 2.0 };
                SPIN[(steps * flown).round() as usize % SPIN.len()]
            }
            Thing::Toy { spin, end } => TOYS + if flown < 1.0 { spin[(self.age.secs() * 9.0) as usize % spin.len()] } else { end },
        };
        Coin { sprite, height }
    }
}
