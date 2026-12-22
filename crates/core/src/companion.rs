//! The whole pet as one object: body, mood, diary, planner and speech.
//! An app calls `advance` whenever `next_wake` says so, shows the pet where
//! `pet` is, and acts on the returned `News`.

use crate::{Activity, Character, Clock, Diary, Event, Mood, Pet, Phase, Planner, Power, State, World};
use serde::{Deserialize, Serialize};
use std::time::Duration;

/// A longer gap means the device or the app was asleep, and so was the pet.
const AWAY: i64 = 90;
const MAX_AWAY: i64 = 2 * crate::DAY;
const SLOT: i64 = 1800;
const SNOOZE: i64 = 5 * 60;
const LOW_BATTERY: u8 = 15;

/// What the pet remembers between runs.
#[derive(Clone, Debug, Default, Deserialize, Serialize)]
#[serde(default)]
pub struct Memory {
    /// When this was written, in UTC seconds.
    pub saved: i64,
    pub x: Option<f32>,
    pub y: Option<f32>,
    pub peeking: bool,
    pub mood: Mood,
    pub diary: Diary,
    pub planner: Planner,
}

#[derive(Clone, Debug, PartialEq, Serialize)]
#[serde(tag = "kind", content = "text", rename_all = "snake_case")]
pub enum Speech {
    /// Can be tapped away.
    Say(String),
    /// A running clock.
    Ticker(String),
}

#[derive(Clone, Debug, PartialEq, Serialize)]
pub struct Ring {
    pub text: String,
    /// The user picked this moment, so be loud. Otherwise a nudge is enough.
    pub alarm: bool,
}

/// What an app has to act on after `advance`.
#[derive(Clone, Debug, Default, PartialEq, Serialize)]
pub struct News {
    pub ring: Option<Ring>,
    /// Said while the pet was out of sight; worth a notification.
    pub unseen: Vec<String>,
    /// Something changed that must not get lost.
    pub save: bool,
}

pub struct Companion {
    pub pet: Pet,
    pub planner: Planner,
    diary: Diary,
    character: Character,
    world: World,
    said: Option<(String, f32)>,
    ringing: Option<Ring>,
    battery: Option<(u8, bool)>,
    seen_at: i64,
    /// Where to put the pet once the screen is known.
    arriving: Option<Memory>,
}

impl Companion {
    pub fn new(character: Character, memory: Memory, seed: u64, now: &Clock) -> Self {
        let mut pet = Pet::new(0.0, 0.0, character.width as f32, character.height as f32, seed);
        pet.mood = memory.mood;
        pet.mood.fix();
        Self {
            pet,
            planner: memory.planner.clone(),
            diary: memory.diary.clone(),
            character,
            world: World::new(Vec::new()),
            said: None,
            ringing: None,
            battery: None,
            seen_at: if memory.saved > 0 { memory.saved } else { now.unix },
            arriving: Some(memory),
        }
    }

    pub fn memory(&self, now: &Clock) -> Memory {
        let mut memory = Memory {
            saved: now.unix,
            x: Some(self.pet.x),
            y: Some(self.pet.y),
            peeking: self.pet.state() == State::Peek,
            mood: self.pet.mood,
            diary: self.diary.clone(),
            planner: self.planner.clone(),
        };
        // Not on screen yet, so the old place still counts.
        if let Some(old) = &self.arriving {
            (memory.x, memory.y, memory.peeking) = (old.x, old.y, old.peeking);
        }
        memory
    }

    pub fn character(&self) -> &Character {
        &self.character
    }
    pub fn diary(&self) -> &Diary {
        &self.diary
    }
    pub fn ringing(&self) -> Option<&Ring> {
        self.ringing.as_ref()
    }

    /// The screen or the pet's size changed. `scale` is screen pixels per
    /// sprite pixel.
    pub fn set_screen(&mut self, world: World, scale: f32) {
        self.world = world;
        let (w, h) = (self.character.width as f32 * scale, self.character.height as f32 * scale);
        if let Some(memory) = self.arriving.take() {
            let home = self.world.nearest(0.0, 0.0);
            let or = |v: Option<f32>, other: f32| v.filter(|v| v.is_finite()).unwrap_or(other);
            self.pet.x = or(memory.x, home.x + home.w * 0.8);
            self.pet.y = or(memory.y, home.bottom());
            self.pet.resize(w, h, &self.world);
            if memory.peeking {
                self.pet.peek(&self.world);
            }
        } else {
            self.pet.resize(w, h, &self.world);
        }
    }

    pub fn world(&self) -> &World {
        &self.world
    }

    pub fn set_gravity(&mut self, on: bool) {
        self.pet.set_gravity(on, &self.world);
    }

    pub fn release(&mut self, vx: f32, vy: f32) {
        self.pet.release(vx, vy, &self.world);
    }

    pub fn peek(&mut self) {
        self.pet.peek(&self.world);
    }

    pub fn toggle_sleep(&mut self) {
        if self.pet.state() == State::Sleep {
            self.pet.wake();
        } else {
            self.pet.sleep(&self.world);
        }
    }

    /// A tap: stops what is ringing, or else pets the pet.
    pub fn poke(&mut self) {
        if self.ringing.is_some() {
            return self.stop_ringing();
        }
        self.diary.pets += 1;
        if let Some(text) = self.pet.poke() {
            self.say(text);
        }
    }

    pub fn say(&mut self, text: impl Into<String>) {
        let text = text.into();
        let secs = 2.5 + text.chars().count() as f32 * 0.07;
        self.said = Some((text, secs));
    }

    pub fn dismiss(&mut self) {
        self.said = None;
        self.stop_ringing();
    }

    pub fn stop_ringing(&mut self) {
        self.ringing = None;
        self.pet.set_excited(false);
    }

    pub fn snooze(&mut self, now: &Clock) -> Result<(), String> {
        let Some(ring) = self.ringing.clone() else { return Ok(()) };
        self.planner.add_labelled_timer(ring.text.trim_end_matches('!'), SNOOZE, now)?;
        self.stop_ringing();
        Ok(())
    }

    pub fn toggle_pomodoro(&mut self, now: &Clock) {
        if self.planner.phase().is_some() {
            self.planner.stop_pomodoro();
            self.say("Focus session over");
        } else {
            self.planner.start_pomodoro(now);
            self.say("Focus time! I'll nap");
        }
        self.follow_pomodoro();
    }

    pub fn toggle_stopwatch(&mut self, now: &Clock) {
        match self.planner.toggle_stopwatch(now) {
            Some(secs) => self.say(format!("Stopped at {}", crate::format_span(secs))),
            None => self.say("Go!"),
        }
    }

    pub fn set_battery(&mut self, percent: u8, charging: bool) {
        let before = self.battery.replace((percent, charging));
        let low = |(percent, charging): (u8, bool)| percent <= LOW_BATTERY && !charging;
        self.pet.set_power(match charging {
            // A full pet stops eating.
            true if percent < 100 => Power::Charging,
            false if low((percent, charging)) => Power::Low,
            _ => Power::Normal,
        });
        let Some(before) = before else { return };
        if low((percent, charging)) && !low(before) {
            self.say(format!("Only {percent}% battery left..."));
        } else if charging && percent >= 100 && before.0 < 100 {
            self.say("All full! You can unplug");
        } else if charging && !before.1 {
            self.say("Yum, power!");
        }
    }

    /// What the bubble above the pet should show now.
    pub fn speech(&self, now: &Clock) -> Option<Speech> {
        if let Some(ring) = &self.ringing {
            return Some(Speech::Say(ring.text.clone()));
        }
        if let Some((text, _)) = &self.said {
            return Some(Speech::Say(text.clone()));
        }
        self.planner.ticker(now).map(Speech::Ticker)
    }

    /// Moves everything on by `dt` seconds. While the pet is not `visible`,
    /// only the planner runs.
    pub fn advance(&mut self, mut dt: f32, now: &Clock, visible: bool) -> News {
        let mut news = News::default();
        self.pet.set_hour(now.hour());
        if now.unix - self.seen_at > AWAY {
            self.catch_up(now);
            // That time is accounted for.
            dt = 0.0;
            news.save = true;
        }
        self.seen_at = now.unix;
        if visible {
            let before = self.pet.state();
            self.pet.update(dt, &self.world, &self.character);
            let state = self.pet.state();
            if state == State::Sleep && before != state {
                self.diary.naps += 1;
            }
            news.save |= self.diary.log(now, state.activity(), dt);
            if let Some((_, left)) = &mut self.said {
                *left -= dt;
                if *left <= 0.0 {
                    self.said = None;
                }
            }
        }
        self.poll_planner(now, visible, &mut news);
        news
    }

    fn poll_planner(&mut self, now: &Clock, visible: bool, news: &mut News) {
        let alarm = self.planner.alarm_within(0, now);
        let mut rings = Vec::new();
        for event in self.planner.poll(now) {
            news.save = true;
            match event {
                Event::Ring(text) => rings.push(text),
                Event::Say(text) if visible => self.say(text),
                Event::Say(text) => news.unseen.push(text),
            }
        }
        self.follow_pomodoro();
        if !rings.is_empty() {
            // Joins whatever is still ringing.
            let old = self.ringing.take();
            rings.splice(0..0, old.iter().map(|r| r.text.clone()));
            let ring = Ring { text: rings.join("\n"), alarm: alarm || old.is_some_and(|r| r.alarm) };
            self.ringing = Some(ring.clone());
            self.pet.set_excited(true);
            news.ring = Some(ring);
        }
    }

    fn follow_pomodoro(&mut self) {
        self.pet.set_quiet(self.planner.phase() == Some(Phase::Focus));
    }

    /// The pet slept while nobody was looking.
    fn catch_up(&mut self, now: &Clock) {
        let mut at = self.seen_at.max(now.unix - MAX_AWAY);
        while at < now.unix {
            let step = (SLOT - at.rem_euclid(SLOT)).min(now.unix - at);
            self.diary.log(&Clock { unix: at, ..*now }, Activity::Sleep, step as f32);
            self.pet.mood.pass(step as f32, true, false);
            at += step;
        }
    }

    /// How long until `advance` is needed again.
    pub fn next_wake(&self, now: &Clock, visible: bool) -> Duration {
        let due = self.planner.next_due(now).map(|s| Duration::from_secs(s as u64));
        let due = due.unwrap_or(Duration::from_secs(60));
        if !visible {
            return due;
        }
        let mut wait = self.pet.next_update().min(due);
        if let Some((_, left)) = &self.said {
            wait = wait.min(Duration::from_secs_f32(left.max(0.001)));
        }
        if matches!(self.speech(now), Some(Speech::Ticker(_))) {
            wait = wait.min(Duration::from_secs(1));
        }
        wait
    }
}
