//! How the pet feels, and how its day is laid out.

use crate::Activity;
use serde::{Deserialize, Serialize};

const HOUR: f32 = 3600.0;

/// The parts of the pet's day.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Routine {
    Morning,
    Exploring,
    Nap,
    Playtime,
    Evening,
    Night,
}

impl Routine {
    pub fn at(hour: u32) -> Self {
        match hour {
            6..=8 => Routine::Morning,
            9..=12 => Routine::Exploring,
            13..=14 => Routine::Nap,
            15..=18 => Routine::Playtime,
            19..=21 => Routine::Evening,
            _ => Routine::Night,
        }
    }

    /// What the pet mostly does in this part of the day.
    pub fn usual(self) -> Activity {
        match self {
            Routine::Night | Routine::Nap => Activity::Sleep,
            Routine::Morning | Routine::Evening => Activity::Rest,
            Routine::Exploring => Activity::Active,
            Routine::Playtime => Activity::Play,
        }
    }

    pub fn name(self) -> &'static str {
        match self {
            Routine::Morning => "Waking up",
            Routine::Exploring => "Exploring",
            Routine::Nap => "Nap time",
            Routine::Playtime => "Playtime",
            Routine::Evening => "Winding down",
            Routine::Night => "Night sleep",
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Feeling {
    Playful,
    Happy,
    Calm,
    Bored,
    Sleepy,
    Grumpy,
}

impl Feeling {
    pub fn name(self) -> &'static str {
        match self {
            Feeling::Playful => "playful",
            Feeling::Happy => "happy",
            Feeling::Calm => "calm",
            Feeling::Bored => "bored",
            Feeling::Sleepy => "sleepy",
            Feeling::Grumpy => "grumpy",
        }
    }
}

/// Every value runs from 0 to 1.
#[derive(Clone, Copy, Debug, Deserialize, Serialize)]
#[serde(default)]
pub struct Mood {
    pub energy: f32,
    pub joy: f32,
    annoyance: f32,
}

impl Default for Mood {
    fn default() -> Self {
        Self { energy: 0.8, joy: 0.65, annoyance: 0.0 }
    }
}

impl Mood {
    pub fn feeling(&self) -> Feeling {
        if self.annoyance > 0.5 {
            Feeling::Grumpy
        } else if self.energy < 0.25 {
            Feeling::Sleepy
        } else if self.joy > 0.8 && self.energy > 0.5 {
            Feeling::Playful
        } else if self.joy > 0.55 {
            Feeling::Happy
        } else if self.joy < 0.25 {
            Feeling::Bored
        } else {
            Feeling::Calm
        }
    }

    pub fn pass(&mut self, secs: f32, asleep: bool, active: bool) {
        self.energy += match (asleep, active) {
            (true, _) => secs / (1.5 * HOUR),
            (_, true) => -secs / (3.0 * HOUR),
            _ => -secs / (9.0 * HOUR),
        };
        if !asleep {
            self.joy -= secs / (6.0 * HOUR);
        }
        self.annoyance -= secs / 180.0;
        self.fix();
    }

    pub fn petted(&mut self) {
        self.joy += 0.08;
        self.annoyance -= 0.1;
        self.fix();
    }

    pub fn thrown(&mut self) {
        // The first throws are a game, then it gets old.
        self.joy += 0.04;
        self.annoyance += 0.22;
        self.fix();
    }

    pub fn woken(&mut self) {
        self.annoyance += (1.0 - self.energy) * 0.7;
        self.fix();
    }

    /// Repairs values from a hand-edited file too.
    pub fn fix(&mut self) {
        for v in [&mut self.energy, &mut self.joy, &mut self.annoyance] {
            *v = if v.is_finite() { v.clamp(0.0, 1.0) } else { 0.5 };
        }
    }
}
