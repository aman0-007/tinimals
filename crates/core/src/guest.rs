//! Another pet that comes by: it walks in, they greet and play, and it goes
//! home again. Its positions mean the same as those of the pet.

use crate::{Character, Move, Pet, World};
use std::time::Duration;

/// In body widths per second, and how far they stay apart, in body widths.
const PACE: f32 = 0.8;
const APART: f32 = 1.15;
/// How many things they play together.
const GAMES: usize = 3;
const PAUSE: f32 = 0.6;
const MOVING_TICK: f32 = 1.0 / 30.0;
const TOGETHER: [Move; 5] = [Move::Ball, Move::Dance, Move::Cheer, Move::Butterfly, Move::Shake];

#[derive(Clone, Copy, Debug, PartialEq)]
enum Act {
    Come,
    Greet,
    Play(usize),
    Rest(usize),
    Part,
    Go,
}

/// What just happened, for the pet to talk about.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Visit {
    Arrived,
    Leaving,
    Over,
}

pub struct Guest {
    pub name: String,
    character: Character,
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub facing_left: bool,
    /// Whether it lives to the left.
    from_left: bool,
    act: Act,
    left: f32,
    animation: &'static str,
    frame: usize,
    frame_left: f32,
}

impl Guest {
    /// It comes from the side where there is more room beside `host`.
    pub fn new(character: Character, name: String, host: &Pet, world: &World) -> Self {
        let area = world.nearest(host.x, host.y - 1.0);
        let from_left = host.x > area.x + area.w / 2.0;
        let x = if from_left { area.x - host.w / 2.0 } else { area.right() + host.w / 2.0 };
        Self {
            name,
            character,
            x,
            y: area.bottom(),
            w: host.w,
            facing_left: !from_left,
            from_left,
            act: Act::Come,
            left: 0.0,
            animation: "walk",
            frame: 0,
            frame_left: 0.1,
        }
    }

    pub fn sprite(&self) -> usize {
        self.character.animation(self.animation).frames.get(self.frame).copied().unwrap_or(0)
    }

    pub fn next_update(&self) -> Duration {
        let secs = if self.is_walking() { MOVING_TICK } else { self.frame_left.min(self.left) };
        Duration::from_secs_f32(secs.max(0.001))
    }

    fn is_walking(&self) -> bool {
        matches!(self.act, Act::Come | Act::Go)
    }

    /// The user has something else to do with the pet, or sends the guest home.
    pub fn send_home(&mut self) {
        if self.act != Act::Go {
            self.go();
        }
    }

    fn go(&mut self) {
        self.act = Act::Go;
        self.facing_left = self.from_left;
        self.show("walk", 0.0);
    }

    fn show(&mut self, animation: &'static str, secs: f32) {
        (self.animation, self.left) = (animation, secs);
        (self.frame, self.frame_left) = (0, self.character.animation(animation).ms[0] as f32 / 1000.0);
    }

    /// Both do the same, for as long as the guest needs.
    fn perform(&mut self, m: Move, host: &mut Pet, theirs: &Character) {
        let secs = self.character.animations.get(m.name()).map_or(1.0, |a| a.secs());
        self.show(m.name(), secs);
        host.facing_left = !self.facing_left;
        host.notice();
        host.perform(m, theirs);
    }

    /// `is_free` tells whether the host has time for it.
    pub fn advance(&mut self, dt: f32, host: &mut Pet, theirs: &Character, world: &World, is_free: bool) -> Option<Visit> {
        self.w = host.w;
        let area = world.nearest(host.x, host.y - 1.0);
        self.y = area.bottom();
        self.animate(dt);
        if !is_free {
            self.send_home();
        }
        let step = PACE * self.w * dt.min(0.1);
        match self.act {
            Act::Come => {
                host.await_guest(self.x < host.x);
                let place = host.x + if self.from_left { -APART } else { APART } * self.w;
                let place = place.clamp(area.x + self.w / 2.0, area.right() - self.w / 2.0);
                self.facing_left = place < self.x;
                self.x += (place - self.x).clamp(-step, step);
                if (place - self.x).abs() < 1.0 {
                    self.facing_left = host.x < self.x;
                    self.act = Act::Greet;
                    self.perform(Move::Wave, host, theirs);
                    return Some(Visit::Arrived);
                }
            }
            Act::Go => {
                self.x += if self.from_left { -step } else { step };
                if self.x < area.x - self.w || self.x > area.right() + self.w {
                    return Some(Visit::Over);
                }
            }
            _ => {
                self.left -= dt;
                if self.left <= 0.0 {
                    return self.go_on(host, theirs);
                }
            }
        }
        None
    }

    fn go_on(&mut self, host: &mut Pet, theirs: &Character) -> Option<Visit> {
        self.act = match self.act {
            Act::Greet => Act::Rest(0),
            Act::Play(n) => Act::Rest(n + 1),
            Act::Rest(GAMES) => Act::Part,
            Act::Rest(n) => Act::Play(n),
            Act::Part | Act::Come | Act::Go => {
                self.go();
                return None;
            }
        };
        match self.act {
            Act::Play(_) => {
                let choice = [&TOGETHER[..], host.pastimes()].concat();
                let m = choice[((host.random() * choice.len() as f32) as usize).min(choice.len() - 1)];
                self.perform(m, host, theirs);
            }
            Act::Part => {
                self.perform(Move::Wave, host, theirs);
                return Some(Visit::Leaving);
            }
            _ => self.show("idle", PAUSE),
        }
        None
    }

    fn animate(&mut self, dt: f32) {
        let a = self.character.animation(self.animation);
        self.frame_left -= dt;
        if self.frame_left <= 0.0 {
            self.frame = (self.frame + 1) % a.frames.len();
            let length = a.ms[self.frame] as f32 / 1000.0;
            self.frame_left = (self.frame_left + length).clamp(0.001, length);
        }
    }
}
