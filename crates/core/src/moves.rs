//! What the pet does for fun: tricks, snacks and play. A character defines
//! them as animations with these names, and may leave any of them out.

use crate::{Character, Feeling};
use serde::Deserialize;

/// How a move carries the pet along.
#[derive(Clone, Copy, Debug, Default, Deserialize, PartialEq)]
#[serde(rename_all = "snake_case")]
pub enum Motion {
    #[default]
    Stay,
    /// Straight up once the animation is over.
    Jump,
    /// The same, but forwards.
    Leap,
    Roll,
    Dash,
    Creep,
    /// Gone at the end of it, and back somewhere else.
    Vanish,
    /// On wheels, at an easy pace.
    Ride,
}

impl Motion {
    /// Speed over the ground in body widths per second.
    pub fn speed(self) -> f32 {
        match self {
            Motion::Stay | Motion::Jump | Motion::Leap | Motion::Vanish => 0.0,
            Motion::Roll => 1.4,
            Motion::Dash => 2.6,
            Motion::Ride => 1.5,
            Motion::Creep => 0.25,
        }
    }
}

macro_rules! moves {
    ($($name:ident = $text:literal, $odds:literal;)*) => {
        #[derive(Clone, Copy, Debug, PartialEq)]
        pub enum Move { $($name),* }

        impl Move {
            pub const ALL: &'static [Move] = &[$(Move::$name),*];

            /// Its animation in the character.
            pub fn name(self) -> &'static str {
                match self { $(Move::$name => $text),* }
            }

            /// How often the pet picks it by itself, compared to the others.
            fn odds(self) -> f32 {
                match self { $(Move::$name => $odds),* }
            }
        }
    };
}

moves! {
    Signature = "signature", 2.0;
    Snack = "snack", 2.0;
    Trick1 = "trick1", 1.5;
    Trick2 = "trick2", 1.5;
    Trick3 = "trick3", 1.5;
    Trick4 = "trick4", 1.5;
    Book = "book", 1.0;
    Code = "code", 0.8;
    Gum = "gum", 0.8;
    Kite = "kite", 0.8;
    Garden = "garden", 0.8;
    Stargaze = "stargaze", 0.5;
    Cheer = "cheer", 0.2;
    Pounce = "pounce", 0.5;
    Jump = "jump", 1.0;
    Roll = "roll", 0.7;
    Dance = "dance", 0.4;
    Ball = "ball", 1.0;
    Butterfly = "butterfly", 1.0;
    Sneeze = "sneeze", 0.6;
    Scratch = "scratch", 1.0;
    Shake = "shake", 0.7;
    Wave = "wave", 0.3;
    Bicycle = "bicycle", 0.4;
    Motorcycle = "motorcycle", 0.4;
    Car = "car", 0.4;
    Drink = "drink", 0.5;
    // When something blinds it.
    Dazzled = "dazzled", 0.0;
    // In their season, or for a festival.
    Snowball = "snowball", 0.0;
    Snowman = "snowman", 0.0;
    Shiver = "shiver", 0.0;
    Cocoa = "cocoa", 0.0;
    Sweat = "sweat", 0.0;
    Fan = "fan", 0.0;
    IceCream = "ice_cream", 0.0;
    Puddle = "puddle", 0.0;
    Boat = "boat", 0.0;
    FallingLeaf = "falling_leaf", 0.0;
    Present = "present", 0.0;
    Sparkler = "sparkler", 0.0;
    Powder = "powder", 0.0;
    Flag = "flag", 0.0;
    // After being swung about.
    Sick = "sick", 0.0;
    // Only while music plays.
    Groove = "groove", 0.0;
    // Only follow another one.
    Dizzy = "dizzy", 0.0;
    Appear = "appear", 0.0;
}

impl Move {
    pub(crate) fn named(name: &str) -> Option<Move> {
        Move::ALL.iter().copied().find(|m| m.name() == name)
    }

    /// How much more it likes this one in that mood.
    fn suits(self, feeling: Feeling) -> f32 {
        let favourites: &[Move] = match feeling {
            Feeling::Playful => &[Move::Signature, Move::Pounce, Move::Jump, Move::Roll, Move::Ball],
            Feeling::Happy => &[Move::Signature, Move::Dance, Move::Jump, Move::Wave],
            Feeling::Calm => &[Move::Snack, Move::Butterfly, Move::Scratch, Move::Trick3, Move::Book, Move::Code, Move::Garden],
            Feeling::Bored => &[Move::Trick1, Move::Trick2, Move::Trick4, Move::Ball, Move::Butterfly, Move::Gum, Move::Kite],
            Feeling::Sleepy | Feeling::Grumpy => &[],
        };
        if favourites.contains(&self) { 3.0 } else { 1.0 }
    }

    /// Picks one by `roll`, from 0 to 1, to suit the mood. In the dark
    /// it leaves out its loud special move.
    pub(crate) fn pick(c: &Character, roll: f32, feeling: Feeling, is_dark: bool, may_move: bool) -> Option<Move> {
        let odds = |m: Move| match c.animations.get(m.name()) {
            None => 0.0,
            Some(a) if a.motion != Motion::Stay && !may_move => 0.0,
            Some(_) if m == Move::Signature && is_dark => 0.0,
            // Nobody sees stars by day, nor a kite at night.
            Some(_) if m == Move::Stargaze => if is_dark { 6.0 } else { 0.0 },
            Some(_) if m == Move::Kite && is_dark => 0.0,
            Some(_) => m.odds() * m.suits(feeling),
        };
        let mut left = roll * Move::ALL.iter().map(|&m| odds(m)).sum::<f32>();
        Move::ALL.iter().copied().find(|&m| {
            left -= odds(m);
            left < 0.0
        })
    }

    /// The move asked for by these words, such as "roll over".
    pub(crate) fn called(c: &Character, words: &str) -> Option<Move> {
        let words = words.replace(' ', "");
        let fit = |m: Move| {
            let called = c.animations.get(m.name()).map_or(&[][..], |a| &a.called);
            called.iter().map(|p| crate::voice::similarity(&words, &p.replace(' ', ""))).fold(0.0, f32::max)
        };
        let (best, m) = Move::ALL.iter().map(|&m| (fit(m), m)).max_by(|a, b| a.0.total_cmp(&b.0))?;
        (best >= 0.85).then_some(m)
    }
}
