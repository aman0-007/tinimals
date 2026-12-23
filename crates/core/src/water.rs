//! Breaks to drink some water, together with the pet.

use crate::Clock;
use serde::{Deserialize, Serialize};

/// Nobody should get up for it.
const AWAKE: std::ops::Range<u32> = 8..22;
/// After a night or a long break, it waits for so many seconds.
const SETTLE: i64 = 600;
/// A tap on the pet counts as a glass for so long.
const TOGETHER: i64 = 90;

#[derive(Clone, Debug, Default, Deserialize, Serialize)]
#[serde(default)]
pub struct Water {
    last: i64,
    day: i64,
    glasses: u32,
    /// Seconds from one break to the next, or 0 without any. The app sets it.
    #[serde(skip)]
    pub every: i64,
    /// Waiting for the user to drink too.
    #[serde(skip)]
    offered: bool,
    /// Something changed that must not get lost.
    #[serde(skip)]
    pub unsaved: bool,
}

impl Water {
    /// Whether it is time for a glass. Tells so only once.
    pub fn is_due(&mut self, now: &Clock) -> bool {
        if self.every <= 0 || !AWAKE.contains(&now.hour()) {
            return false;
        }
        let gone = now.unix - self.last;
        if gone < 0 || gone > 2 * self.every {
            self.last = now.unix - self.every + SETTLE.min(self.every);
        } else if gone >= self.every {
            self.last = now.unix;
            (self.offered, self.unsaved) = (true, true);
            return true;
        }
        false
    }

    /// The user touches the pet, which may mean "me too".
    pub fn is_shared(&mut self, now: &Clock) -> bool {
        std::mem::take(&mut self.offered) && now.unix - self.last <= TOGETHER
    }

    /// One more glass. Returns how many there were today.
    pub fn drink(&mut self, now: &Clock) -> u32 {
        self.glasses = self.today(now) + 1;
        (self.day, self.last, self.offered) = (now.day(), now.unix, false);
        self.unsaved = true;
        self.glasses
    }

    pub fn today(&self, now: &Clock) -> u32 {
        if self.day == now.day() { self.glasses } else { 0 }
    }
}

pub(crate) fn glasses(count: u32) -> String {
    if count == 1 { "1 glass".into() } else { format!("{count} glasses") }
}
