//! What the pet does for fun: tricks, snacks and play. A character defines
//! them as animations with these names, and may leave any of them out.

use crate::Character;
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
}

impl Motion {
    /// Speed over the ground in body widths per second.
    pub fn speed(self) -> f32 {
        match self {
            Motion::Stay | Motion::Jump | Motion::Leap => 0.0,
            Motion::Roll => 1.4,
            Motion::Dash => 2.6,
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
    // Only follows another one.
    Dizzy = "dizzy", 0.0;
}

impl Move {
    pub(crate) fn named(name: &str) -> Option<Move> {
        Move::ALL.iter().copied().find(|m| m.name() == name)
    }

    /// Picks one by `roll`, from 0 to 1. Meals make it hungry.
    pub(crate) fn pick(c: &Character, roll: f32, is_mealtime: bool, may_move: bool) -> Option<Move> {
        let odds = |m: Move| match c.animations.get(m.name()) {
            None => 0.0,
            Some(a) if a.motion != Motion::Stay && !may_move => 0.0,
            Some(_) if m == Move::Snack && is_mealtime => 8.0,
            Some(_) => m.odds(),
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
