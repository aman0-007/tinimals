//! The pet's behaviour and physics. Positions are in screen pixels and refer
//! to the point between the pet's feet (bottom centre of the sprite).

use crate::{Activity, Character, Feeling, Mood, Motion, Move, Routine, World};
use std::time::Duration;

const GRAVITY: f32 = 2400.0;
const MAX_SPEED: f32 = 2600.0;
const BOUNCE_X: f32 = 0.5;
const BOUNCE_Y: f32 = 0.3;
/// Landing slower than this stops the bouncing.
const SETTLE_SPEED: f32 = 420.0;
/// Walking speed in body widths per second, so it suits every size.
const WALK_WIDTHS: f32 = 0.55;
const RUN_WIDTHS: f32 = 1.7;
/// Seconds to get up to walking speed, and to slow down again.
const EASE: f32 = 0.35;
/// Share of full speed at the very start and end of a walk.
const CREEP: f32 = 0.15;
/// Letting go faster than this is a throw.
const ROUGH: f32 = 900.0;
const STRETCH: f32 = 1.88;
const EAT: f32 = 6.0;
/// Dropped with its middle this close to the side, in body widths, it peeks.
const EDGE_WIDTHS: f32 = 0.3;
const HOP_HEIGHTS: f32 = 0.45;
const JUMP_HEIGHTS: f32 = 1.1;
/// Forward speed of a leap, in body widths per second.
const LEAP_WIDTHS: f32 = 2.2;
/// A sideways stroke over the pet that is shorter than this rolls it over.
const STROKE: f32 = 0.25;
const FUN_WITH_MUSIC: f32 = 0.7;
const MOVING_TICK: f32 = 1.0 / 30.0;
/// Physics never advances further than this in one step.
const MAX_STEP: f32 = 1.0 / 60.0;

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum State {
    Idle,
    Walk,
    Run,
    Sit,
    Groom,
    Stretch,
    Yawn,
    Happy,
    Grumpy,
    /// Munching power while the device charges.
    Eat,
    /// The device's battery is low.
    Tired,
    /// Half hidden behind the side of the screen.
    Peek,
    /// Looking up, all ears: at a coin in the air, or listening.
    Watch,
    /// Hand on its chin.
    Think,
    /// On its feet for the user.
    Work,
    /// Holding up a small camera, and the moment it flashes.
    Aim,
    Snap,
    Sleep,
    Drag,
    Fall,
    Land,
    /// Something for fun.
    Do(Move),
}

impl State {
    fn animation(self) -> &'static str {
        match self {
            State::Idle => "idle",
            State::Walk => "walk",
            State::Run => "run",
            State::Sit => "sit",
            State::Groom => "groom",
            State::Stretch => "stretch",
            State::Yawn => "yawn",
            State::Happy => "happy",
            State::Grumpy => "grumpy",
            State::Eat => "eat",
            State::Tired => "tired",
            State::Peek => "peek",
            State::Watch => "watch",
            State::Think => "groom",
            State::Work => "run",
            State::Aim => "aim",
            State::Snap => "snap",
            State::Sleep => "sleep",
            State::Drag => "drag",
            State::Fall => "fall",
            State::Land => "land",
            State::Do(m) => m.name(),
        }
    }

    pub fn is_moving(self) -> bool {
        matches!(self, State::Walk | State::Run | State::Fall)
    }

    pub fn activity(self) -> Activity {
        match self {
            State::Sleep => Activity::Sleep,
            State::Walk | State::Run => Activity::Active,
            State::Drag | State::Happy | State::Do(_) => Activity::Play,
            _ => Activity::Rest,
        }
    }
}

/// How the device is powered, for pets that live on a battery.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub enum Power {
    #[default]
    Normal,
    Low,
    Charging,
}

pub struct Pet {
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub h: f32,
    pub facing_left: bool,
    vx: f32,
    vy: f32,
    state: State,
    /// Seconds until the current state ends. Infinite when only input ends it.
    left: f32,
    /// Seconds since setting off or turning round.
    stride: f32,
    /// Index into the animation, or usize::MAX before its first frame.
    frame: usize,
    frame_left: f32,
    grab: (f32, f32),
    /// The user paused walking.
    paused: bool,
    /// Something (an open menu) needs the pet to stay put for a moment.
    held: bool,
    /// Off: the pet stays in mid-air where it is dropped.
    gravity: bool,
    /// Something is ringing: hop until told to stop.
    excited: bool,
    /// The user is focusing: sleep, and settle again soon after being woken.
    quiet: bool,
    /// Music is playing.
    music: bool,
    /// In the air after a leap, rather than falling.
    leaping: bool,
    /// Speed over the ground of the current move, in body widths per second.
    glide: f32,
    power: Power,
    /// Dropping the pet at the side of the screen makes it peek out from there.
    edge_peek: bool,
    /// How far to step back into view when it stops peeking.
    tucked: f32,
    hour: u32,
    pub mood: Mood,
    rng: u64,
}

/// How often it does something for fun, whenever it looks for something to do.
fn fun(feeling: Feeling, routine: Routine) -> f32 {
    let mood = match feeling {
        Feeling::Playful => 0.6,
        Feeling::Happy | Feeling::Bored => 0.5,
        Feeling::Calm => 0.45,
        Feeling::Sleepy | Feeling::Grumpy => 0.0,
    };
    match routine {
        Routine::Night => mood * 0.3,
        Routine::Nap => mood * 0.6,
        _ => mood,
    }
}

impl Pet {
    pub fn new(x: f32, y: f32, w: f32, h: f32, seed: u64) -> Self {
        Self {
            x,
            y,
            w,
            h,
            facing_left: false,
            vx: 0.0,
            vy: 0.0,
            state: State::Idle,
            left: 2.0,
            stride: 0.0,
            frame: usize::MAX,
            frame_left: 0.0,
            grab: (0.0, 0.0),
            paused: false,
            held: false,
            gravity: true,
            excited: false,
            quiet: false,
            music: false,
            leaping: false,
            glide: 0.0,
            power: Power::Normal,
            edge_peek: false,
            tucked: 0.0,
            hour: 10,
            mood: Mood::default(),
            rng: seed | 1,
        }
    }

    pub fn state(&self) -> State {
        self.state
    }
    pub fn paused(&self) -> bool {
        self.paused
    }
    pub fn gravity(&self) -> bool {
        self.gravity
    }

    fn animation(&self) -> &'static str {
        if self.leaping {
            "leap"
        } else {
            self.state.animation()
        }
    }

    /// The sheet cell to draw now.
    pub fn sprite(&self, c: &Character) -> usize {
        let a = c.animation(self.animation());
        *a.frames.get(self.frame).unwrap_or(&a.frames[0])
    }

    /// How long the app can sleep before calling `update` again.
    pub fn next_update(&self) -> Duration {
        // While moving, frames change on the nearest tick, which costs nothing.
        let secs = match self.state {
            s if s.is_moving() || self.glide > 0.0 => MOVING_TICK,
            _ => self.frame_left.min(self.left),
        };
        Duration::from_secs_f32(secs.clamp(0.001, 60.0))
    }

    pub fn update(&mut self, dt: f32, world: &World, c: &Character) {
        self.animate(dt, c);
        self.left -= dt;
        self.mood.pass(dt, self.state == State::Sleep, self.state.activity() == Activity::Active);
        match self.state {
            State::Walk => self.walk(WALK_WIDTHS, dt.min(0.1), world),
            State::Run => self.walk(RUN_WIDTHS, dt.min(0.1), world),
            State::Do(m) => {
                if self.left <= 0.0 {
                    self.finish(m, c, world);
                } else if self.glide > 0.0 {
                    self.walk(self.glide, dt.min(0.1), world);
                }
            }
            State::Fall => {
                let mut rest = dt.min(0.1);
                while rest > 0.0 && self.state == State::Fall {
                    let step = rest.min(MAX_STEP);
                    self.fall(step, world);
                    rest -= step;
                }
            }
            State::Drag => self.stride += dt,
            _ => {
                if self.left <= 0.0 {
                    self.decide(c);
                }
            }
        }
        // A new state starts on its first frame.
        if self.frame_left <= 0.0 {
            self.animate(0.0, c);
        }
    }

    fn animate(&mut self, dt: f32, c: &Character) {
        let a = c.animation(self.animation());
        if self.frame == usize::MAX {
            self.frame = 0;
            self.frame_left = a.ms[0] as f32 / 1000.0;
            return;
        }
        self.frame_left -= dt;
        if self.frame_left <= 0.0 {
            self.frame = (self.frame + 1) % a.frames.len();
            // Carries the remainder over, so uneven ticks do not slow it down.
            let length = a.ms[self.frame] as f32 / 1000.0;
            self.frame_left = (self.frame_left + length).clamp(0.001, length);
        }
    }

    /// Call after switching character, whose animations may be shorter.
    pub fn restart_animation(&mut self) {
        self.frame = usize::MAX;
        self.frame_left = 0.0;
    }

    fn enter(&mut self, state: State, secs: f32) {
        self.left = secs;
        if self.state != state {
            self.x += std::mem::take(&mut self.tucked);
            self.state = state;
            self.stride = 0.0;
            (self.leaping, self.glide) = (false, 0.0);
            self.restart_animation();
        }
    }

    /// Picks what to do next from the time of day and the mood.
    fn decide(&mut self, c: &Character) {
        if self.held {
            return self.rest();
        }
        if self.excited {
            return self.cheer();
        }
        if self.quiet {
            return self.enter(State::Sleep, f32::INFINITY);
        }
        match self.state {
            State::Yawn => return self.nap(),
            // Waking up is followed by a good stretch.
            State::Sleep => return self.enter(State::Stretch, STRETCH),
            _ => {}
        }
        let peckish = self.power == Power::Charging && self.random() < 0.2;
        match self.power {
            Power::Low if self.state != State::Tired => {
                let secs = 15.0 + 20.0 * self.random();
                return self.enter(State::Tired, secs);
            }
            Power::Low => return self.enter(State::Yawn, 2.2),
            Power::Charging if peckish => return self.enter(State::Eat, EAT),
            _ => {}
        }
        let routine = Routine::at(self.hour);
        let feeling = self.mood.feeling();
        // Not twice in a row, and not when it is late or in a bad mood.
        let is_fit = !matches!(feeling, Feeling::Grumpy | Feeling::Sleepy) && !matches!(self.state, State::Do(_));
        if is_fit && self.music && self.random() < FUN_WITH_MUSIC {
            let m = if self.random() < 0.5 { Move::Dance } else { Move::Groove };
            return self.perform(m, c);
        }
        if is_fit && self.random() < fun(feeling, routine) {
            let is_mealtime = matches!(self.hour, 8 | 13 | 20);
            let roll = self.random();
            if let Some(m) = Move::pick(c, roll, feeling, is_mealtime, routine == Routine::Night, self.gravity && !self.paused) {
                self.facing_left ^= self.random() < 0.3;
                return self.perform(m, c);
            }
        }
        // Chances for: rest, sit, groom, walk, run, stretch, sleep.
        let mut odds: [f32; 7] = match routine {
            Routine::Morning => [4.0, 2.0, 3.0, 5.0, 0.5, 3.0, 0.3],
            Routine::Exploring => [4.0, 2.0, 1.0, 8.0, 1.0, 0.5, 0.2],
            Routine::Nap => [2.0, 4.0, 1.5, 2.0, 0.0, 0.5, 4.0],
            Routine::Playtime => [3.0, 1.5, 1.0, 6.0, 3.0, 0.5, 0.2],
            Routine::Evening => [3.0, 6.0, 3.0, 2.5, 0.2, 0.5, 1.0],
            Routine::Night => [1.0, 2.0, 0.5, 0.5, 0.0, 0.3, 8.0],
        };
        match feeling {
            Feeling::Playful => odds[4] += 3.0,
            Feeling::Sleepy => {
                odds[4] = 0.0;
                odds[6] += 6.0;
            }
            Feeling::Bored => odds[1] += 4.0,
            Feeling::Grumpy => return self.enter(State::Grumpy, 6.0),
            Feeling::Happy | Feeling::Calm => {}
        }
        if !self.gravity || self.paused {
            (odds[3], odds[4]) = (0.0, 0.0);
        }
        // Never sleeps again right after getting up.
        if self.state == State::Stretch {
            odds[6] = 0.0;
        }
        let mut roll = self.random() * odds.iter().sum::<f32>();
        let pick = odds.iter().position(|o| {
            roll -= o;
            roll < 0.0
        });
        let more = self.random();
        match pick {
            Some(1) => self.enter(State::Sit, 6.0 + 14.0 * more),
            Some(2) => self.enter(State::Groom, 2.3 + 3.0 * more),
            Some(3) | Some(4) => {
                self.facing_left = self.random() < 0.5;
                if pick == Some(3) {
                    self.enter(State::Walk, 2.0 + 5.0 * more);
                } else {
                    self.enter(State::Run, 1.0 + 1.5 * more);
                }
            }
            Some(5) => self.enter(State::Stretch, STRETCH),
            Some(6) => self.enter(State::Yawn, 2.2),
            _ => self.rest(),
        }
    }

    /// Does `m` once, if the character knows it and the pet is not in the air.
    pub fn perform(&mut self, m: Move, c: &Character) {
        let Some(a) = c.animations.get(m.name()) else { return };
        if matches!(self.state, State::Drag | State::Fall) {
            return;
        }
        self.enter(State::Do(m), a.secs());
        self.restart_animation();
        self.glide = if self.gravity { a.motion.speed() } else { 0.0 };
    }

    fn finish(&mut self, m: Move, c: &Character, world: &World) {
        let Some(a) = c.animations.get(m.name()) else { return self.rest() };
        if a.motion == Motion::Vanish && self.gravity && !self.paused && !self.held {
            let area = world.nearest(self.x, self.y);
            self.x = area.x + self.w / 2.0 + self.random() * (area.w - self.w).max(0.0);
            self.facing_left = self.random() < 0.5;
        }
        match a.motion {
            Motion::Jump | Motion::Leap if self.gravity => {
                self.hop(JUMP_HEIGHTS);
                if a.motion == Motion::Leap {
                    self.leaping = true;
                    self.vx = if self.facing_left { -LEAP_WIDTHS } else { LEAP_WIDTHS } * self.w;
                }
            }
            _ => match a.follow.as_deref().and_then(Move::named) {
                Some(next) => self.perform(next, c),
                None => self.rest(),
            },
        }
    }

    fn nap(&mut self) {
        let (least, more) = match Routine::at(self.hour) {
            Routine::Night => (900.0, 1800.0),
            Routine::Nap => (240.0, 600.0),
            _ => (40.0, 100.0),
        };
        let secs = least + more * self.random();
        self.enter(State::Sleep, secs);
    }

    fn rest(&mut self) {
        let secs = 3.0 + 7.0 * self.random();
        self.enter(State::Idle, secs);
    }

    /// One hop of celebration, or dancing on the spot when it cannot fall.
    fn cheer(&mut self) {
        if self.gravity && self.state == State::Happy {
            self.hop(HOP_HEIGHTS);
        } else {
            self.enter(State::Happy, 0.5);
            self.left = 0.5;
        }
    }

    fn hop(&mut self, heights: f32) {
        self.vx = 0.0;
        self.vy = -(2.0 * GRAVITY * heights * self.h).sqrt();
        self.enter(State::Fall, f32::INFINITY);
    }

    /// Moves over the ground at `speed`, in body widths per second.
    fn walk(&mut self, speed: f32, dt: f32, world: &World) {
        if self.left <= 0.0 {
            return self.rest();
        }
        let dir = if self.facing_left { -1.0 } else { 1.0 };
        self.stride += dt;
        let ease = (self.stride.min(self.left) / EASE).clamp(CREEP, 1.0);
        let step = dir * speed * ease * self.w * dt;
        if !world.is_open(self.x + step + dir * self.w / 2.0, self.y - 1.0) {
            self.facing_left = !self.facing_left;
            self.stride = 0.0;
            return;
        }
        self.x += step;
        if world.floor(self.x, self.y) > self.y + 1.0 {
            self.vx = dir * speed * self.w;
            self.vy = 0.0;
            self.enter(State::Fall, f32::INFINITY);
        }
    }

    fn fall(&mut self, dt: f32, world: &World) {
        self.vy = (self.vy + GRAVITY * dt).min(MAX_SPEED);
        let nx = self.x + self.vx * dt;
        let edge = nx + self.vx.signum() * self.w / 2.0;
        if self.vx != 0.0 && !world.is_open(edge, self.y - self.h / 2.0) {
            self.vx *= -BOUNCE_X;
        } else {
            self.x = nx;
        }
        if self.vx.abs() > 60.0 {
            self.facing_left = self.vx < 0.0;
        }

        let floor = world.floor(self.x, self.y);
        let top = world.ceiling(self.x, self.y) + self.h;
        self.y += self.vy * dt;
        if self.y < top && self.vy < 0.0 {
            self.y = top;
            self.vy = 0.0;
        }
        if self.y >= floor {
            self.y = floor;
            if self.vy > SETTLE_SPEED {
                self.vy *= -BOUNCE_Y;
                self.vx *= 0.6;
            } else {
                (self.vx, self.vy) = (0.0, 0.0);
                (self.x, self.y) = world.clamp(self.x, self.y, self.w, self.h);
                self.enter(State::Land, 0.25);
            }
        }
    }

    pub fn grab(&mut self, px: f32, py: f32) {
        self.grab = (self.x - px, self.y - py);
        (self.vx, self.vy) = (0.0, 0.0);
        self.enter(State::Drag, f32::INFINITY);
    }

    pub fn drag_to(&mut self, px: f32, py: f32) {
        if self.state == State::Drag {
            let nx = px + self.grab.0;
            if (nx - self.x).abs() > 2.0 {
                self.facing_left = nx < self.x;
            }
            (self.x, self.y) = (nx, py + self.grab.1);
        }
    }

    /// Lets go, throwing the pet at the given speed in pixels per second.
    /// A quick stroke to the side rolls it over instead.
    pub fn release(&mut self, vx: f32, vy: f32, world: &World, c: &Character) {
        if self.state != State::Drag {
            return;
        }
        if self.edge_peek && vx.hypot(vy) < ROUGH && self.is_at_edge(world) {
            return self.peek(world);
        }
        (self.x, self.y) = world.clamp(self.x, self.y, self.w, self.h);
        if self.stride < STROKE && vx.abs() > ROUGH && vx.abs() > 2.0 * vy.abs() && c.animations.contains_key(Move::Roll.name()) {
            self.facing_left = vx < 0.0;
            if self.gravity {
                self.y = world.floor(self.x, self.y);
            }
            self.rest();
            return self.perform(Move::Roll, c);
        }
        if vx.hypot(vy) > ROUGH {
            self.mood.thrown();
        }
        if self.gravity {
            self.vx = vx.clamp(-MAX_SPEED, MAX_SPEED);
            self.vy = vy.clamp(-MAX_SPEED, MAX_SPEED);
            self.enter(State::Fall, f32::INFINITY);
        } else {
            self.rest();
        }
    }

    /// A click without dragging. Returns what the pet has to say about it.
    pub fn poke(&mut self) -> Option<&'static str> {
        if self.state == State::Sleep {
            self.mood.woken();
            self.enter(State::Stretch, STRETCH);
            return Some(if self.mood.feeling() == Feeling::Grumpy { "Hmph. I was asleep" } else { "*yawn* Hi!" });
        }
        self.mood.petted();
        let says = match self.mood.feeling() {
            Feeling::Grumpy => {
                self.enter(State::Grumpy, 4.0);
                return Some("Hmph.");
            }
            Feeling::Sleepy => {
                self.enter(State::Yawn, 2.2);
                return Some("So sleepy...");
            }
            Feeling::Playful => "Let's play!",
            Feeling::Bored => "Finally, you!",
            Feeling::Happy | Feeling::Calm => "Yip!",
        };
        if self.gravity && self.state != State::Fall {
            self.hop(HOP_HEIGHTS);
        } else if !self.gravity {
            self.enter(State::Happy, 1.5);
        }
        // Mostly just hops; talking every time would get old.
        (self.random() < 0.3).then_some(says)
    }

    /// Hops until turned off again, for a ringing timer.
    pub fn set_excited(&mut self, on: bool) {
        if on == self.excited {
            return;
        }
        self.excited = on;
        if on && !matches!(self.state, State::Drag | State::Fall) {
            self.enter(State::Happy, 0.3);
        } else if !on && self.state == State::Happy {
            self.rest();
        }
    }

    /// Naps while the user focuses.
    pub fn set_quiet(&mut self, on: bool) {
        if on != self.quiet {
            self.quiet = on;
            if on && !matches!(self.state, State::Drag | State::Fall | State::Peek) {
                self.enter(State::Yawn, 2.2);
            } else if !on {
                self.wake();
            }
        }
    }

    /// Music makes it dance.
    pub fn set_music(&mut self, on: bool) {
        self.music = on;
    }

    /// Reacts to the charger and the battery.
    pub fn set_power(&mut self, power: Power) {
        if power == self.power {
            return;
        }
        self.power = power;
        let busy = matches!(self.state, State::Drag | State::Fall | State::Peek | State::Sleep);
        match power {
            _ if busy || self.excited || self.quiet => {}
            Power::Charging => self.enter(State::Eat, EAT),
            Power::Low => self.enter(State::Tired, 12.0),
            Power::Normal if matches!(self.state, State::Eat | State::Tired) => self.rest(),
            Power::Normal => {}
        }
    }

    /// Shows `state` for `secs`, unless the pet is in the air.
    pub(crate) fn pose(&mut self, state: State, secs: f32) {
        if !matches!(self.state, State::Drag | State::Fall) {
            self.enter(state, secs);
        }
    }

    pub fn set_edge_peek(&mut self, on: bool) {
        self.edge_peek = on;
    }

    /// Hides half behind the nearest side of the screen until poked or dragged.
    pub fn peek(&mut self, world: &World) {
        let a = world.nearest(self.x, self.y - self.h / 2.0);
        let left = self.x < a.x + a.w / 2.0;
        self.y = world.clamp(self.x, self.y, self.w, self.h).1;
        (self.vx, self.vy) = (0.0, 0.0);
        self.enter(State::Peek, f32::INFINITY);
        self.facing_left = !left;
        self.x = if left { a.x } else { a.right() };
        self.tucked = if left { self.w / 2.0 } else { -self.w / 2.0 };
    }

    fn is_at_edge(&self, world: &World) -> bool {
        let y = self.y - self.h / 2.0;
        let near = EDGE_WIDTHS * self.w;
        !world.is_open(self.x - near, y) || !world.is_open(self.x + near, y)
    }

    pub fn set_hour(&mut self, hour: u32) {
        self.hour = hour;
    }

    /// Sleeps until woken by a click, a drag or `wake`.
    pub fn sleep(&mut self, world: &World) {
        if self.gravity {
            self.y = world.floor(self.x, self.y);
        }
        self.enter(State::Sleep, f32::INFINITY);
        self.left = f32::INFINITY;
    }

    pub fn wake(&mut self) {
        if self.state == State::Sleep {
            self.enter(State::Stretch, STRETCH);
        }
    }

    pub fn set_paused(&mut self, paused: bool) {
        self.paused = paused;
        self.stop_walking();
    }

    pub fn set_held(&mut self, held: bool) {
        self.held = held;
        self.stop_walking();
    }

    fn stop_walking(&mut self) {
        if (self.paused || self.held) && (self.glide > 0.0 || matches!(self.state, State::Walk | State::Run)) {
            self.rest();
        }
    }

    pub fn set_gravity(&mut self, on: bool, world: &World) {
        self.gravity = on;
        if on {
            self.settle(world);
        } else if self.state.is_moving() || self.glide > 0.0 {
            self.rest();
        }
    }

    /// Changes size, keeping the feet in place.
    pub fn resize(&mut self, w: f32, h: f32, world: &World) {
        (self.w, self.h) = (w, h);
        self.settle(world);
    }

    /// Puts the pet back on screen after monitors or panels change, and lets
    /// it fall if the ground moved away.
    pub fn settle(&mut self, world: &World) {
        match self.state {
            State::Drag => return,
            State::Peek => return self.peek(world),
            _ => {}
        }
        (self.x, self.y) = world.clamp(self.x, self.y, self.w, self.h);
        if self.gravity && self.state != State::Fall && world.floor(self.x, self.y) > self.y + 1.0 {
            (self.vx, self.vy) = (0.0, 0.0);
            self.enter(State::Fall, f32::INFINITY);
        }
    }

    /// xorshift64*, plenty for picking what to do next.
    pub(crate) fn random(&mut self) -> f32 {
        self.rng ^= self.rng >> 12;
        self.rng ^= self.rng << 25;
        self.rng ^= self.rng >> 27;
        (self.rng.wrapping_mul(0x2545_F491_4F6C_DD1D) >> 40) as f32 / (1u32 << 24) as f32
    }
}
