//! What the pet did today, in half-hour slots.

use crate::Clock;
use serde::{Deserialize, Serialize};

pub const SLOTS: usize = 48;

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Activity {
    Sleep,
    Rest,
    Active,
    Play,
}

const ALL: [(Activity, char); 4] =
    [(Activity::Sleep, 's'), (Activity::Rest, 'r'), (Activity::Active, 'a'), (Activity::Play, 'p')];

impl Activity {
    /// The letter that stands for it in saved files.
    pub fn letter(self) -> char {
        ALL[self as usize].1
    }
}

#[derive(Clone, Debug, Default, Deserialize, Serialize)]
#[serde(default)]
pub struct Diary {
    day: i64,
    /// One letter per finished or current slot; '.' when the pet was not out.
    slots: String,
    pub pets: u32,
    pub naps: u32,
    #[serde(skip)]
    slot: usize,
    /// Seconds spent on each activity in the current slot.
    #[serde(skip)]
    spent: [f32; 4],
}

impl Diary {
    pub fn slot_at(now: &Clock) -> usize {
        (now.local().rem_euclid(crate::DAY) / 1800) as usize
    }

    /// Adds time to the current slot. Returns true when a new slot began,
    /// which is a good moment to save.
    pub fn log(&mut self, now: &Clock, activity: Activity, secs: f32) -> bool {
        if now.day() != self.day || self.slots.len() != SLOTS || !self.slots.is_ascii() {
            *self = Self { day: now.day(), slots: ".".repeat(SLOTS), ..Self::default() };
        }
        let slot = Self::slot_at(now);
        let new = slot != self.slot;
        if new {
            self.slot = slot;
            self.spent = [0.0; 4];
        }
        self.spent[activity as usize] += secs;
        let most = (0..4).max_by(|a, b| self.spent[*a].total_cmp(&self.spent[*b])).unwrap_or(0);
        self.slots.replace_range(slot..=slot, ALL[most].1.encode_utf8(&mut [0; 4]));
        new
    }

    pub fn slot(&self, index: usize) -> Option<Activity> {
        let c = *self.slots.as_bytes().get(index)? as char;
        ALL.iter().find(|a| a.1 == c).map(|a| a.0)
    }
}
