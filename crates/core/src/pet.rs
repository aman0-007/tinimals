//! The pet's behaviour and physics. Positions are in screen pixels and refer
//! to the point between the pet's feet (bottom centre of the sprite).

use crate::{Activity, Character, Feeling, Mood, Motion, Move, Vehicle, World};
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
/// Left alone for this many seconds it finds itself something to do, and gets
/// sleepy at its bedtime, which is a bit different every time.
const WAITS: f32 = 60.0;
const BEDTIME: f32 = 180.0;
const MORE: f32 = 60.0;
const MUSIC_KEEPS_UP: f32 = 4.0;
const YAWN: f32 = 2.2;
/// Closer to its bed than this, in body widths, it is there.
const NEAR_WIDTHS: f32 = 0.2;
const ARRIVE: f32 = 0.4;
const YAWNS: u32 = 3;
/// A nap lasts this long, and up to so much longer.
const NAP: f32 = 480.0;
const NAP_MORE: f32 = 720.0;
/// How often it does something for fun when it is busy, how often that is for
/// the season, and how often it follows the music.
const FUN: f32 = 0.7;
const IN_SEASON: f32 = 0.4;
const FUN_WITH_MUSIC: f32 = 0.7;
/// Being swung about wears off in about this many seconds. Further than
/// `ROUGH_RIDE` body widths within that time once in a while upsets its
/// stomach, more likely up to a `WILD_RIDE`. Then it is fine for `RECOVERY` seconds.
const RIDE: f32 = 0.4;
const ROUGH_RIDE: f32 = 6.0;
const WILD_RIDE: f32 = 16.0;
const LEAST_UPSET: f32 = 0.05;
const MOST_UPSET: f32 = 0.4;
const RECOVERY: f32 = 600.0;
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
    /// On the road together with the user.
    Ride(Vehicle),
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
            State::Ride(Vehicle::Foot) => "walk",
            State::Ride(Vehicle::Bicycle) => "bicycle",
            State::Ride(Vehicle::Motorcycle) => "motorcycle",
            State::Ride(Vehicle::Car) => "car",
        }
    }

    pub fn is_moving(self) -> bool {
        matches!(self, State::Walk | State::Run | State::Fall)
    }

    pub fn activity(self) -> Activity {
        match self {
            State::Sleep => Activity::Sleep,
            State::Walk | State::Run | State::Ride(_) => Activity::Active,
            State::Drag | State::Happy | State::Do(_) => Activity::Play,
            _ => Activity::Rest,
        }
    }
}

/// Where the pet lives, if it has a home on the screen.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Bed {
    /// The middle of its cushion.
    pub x: f32,
    /// How it lies there.
    pub facing_left: bool,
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
    /// Seconds since anybody took notice of it, and when that makes it sleepy.
    alone: f32,
    bedtime: f32,
    yawns: u32,
    is_dark: bool,
    /// What it likes to do today, and at this time of the year.
    festive: &'static [Move],
    pastimes: &'static [Move],
    /// What it did last for fun.
    latest: Option<Move>,
    /// How far it was carried just now, in body widths, and the most of it.
    ride: f32,
    roughest: f32,
    is_queasy: bool,
    /// Seconds until it can get sick again.
    settled: f32,
    bed: Option<Bed>,
    /// Where it walks to.
    heading: Option<f32>,
    /// It has been to its bed since it became sleepy.
    went_home: bool,
    /// It was sent to sleep, and is on its way.
    is_sent_to_bed: bool,
    vehicle: Option<Vehicle>,
    pub mood: Mood,
    rng: u64,
}

/// How the time without anybody goes by.
#[derive(Clone, Copy, Debug, PartialEq)]
enum Alone {
    /// Somebody was here just now: it stays close, and waits.
    NotYet,
    Busy,
    Drowsy,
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
            alone: 0.0,
            bedtime: BEDTIME,
            yawns: 0,
            is_dark: false,
            festive: &[],
            pastimes: &[],
            latest: None,
            ride: 0.0,
            roughest: 0.0,
            is_queasy: false,
            settled: 0.0,
            bed: None,
            heading: None,
            went_home: false,
            is_sent_to_bed: false,
            vehicle: None,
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
        self.alone += dt;
        self.settled = (self.settled - dt).max(0.0);
        self.mood.pass(dt, self.state == State::Sleep, self.state.activity() == Activity::Active);
        match self.state {
            State::Walk => self.walk(WALK_WIDTHS, dt.min(0.1), world),
            State::Run => self.walk(RUN_WIDTHS, dt.min(0.1), world),
            State::Ride(_) => {
                if self.left <= 0.0 {
                    self.decide(c);
                } else if self.glide > 0.0 {
                    self.walk(self.glide, dt.min(0.1), world);
                }
            }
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
            State::Drag => {
                self.stride += dt;
                self.ride *= (-dt / RIDE).exp();
            }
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
        if matches!(self.state, State::Ride(_)) && self.glide == 0.0 && self.frame != usize::MAX {
            // The wheels stand still.
            self.frame_left = self.left.max(0.001);
            return;
        }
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
            self.heading = None;
            self.stride = 0.0;
            (self.leaping, self.glide) = (false, 0.0);
            self.restart_animation();
        }
    }

    /// Somebody spoke to it, touched it or needs it: it is wide awake.
    pub fn notice(&mut self) {
        self.stay_up(0.0);
    }

    /// Starts over as if it had been alone for `secs`.
    fn stay_up(&mut self, secs: f32) {
        self.alone = secs;
        self.yawns = 0;
        (self.went_home, self.is_sent_to_bed) = (false, false);
        self.bedtime = BEDTIME + MORE * self.random();
    }

    fn alone(&self) -> Alone {
        let bedtime = if self.music { MUSIC_KEEPS_UP } else { 1.0 } * self.bedtime;
        match self.alone {
            secs if secs < WAITS => Alone::NotYet,
            secs if secs < bedtime && self.mood.feeling() != Feeling::Sleepy => Alone::Busy,
            _ => Alone::Drowsy,
        }
    }

    /// What it is up to, in words.
    pub fn doing(&self) -> &'static str {
        match (self.state, self.alone()) {
            _ if self.vehicle.is_some() => "on the road with you",
            (State::Sleep, _) => "fast asleep",
            (_, Alone::NotYet) => "waiting for you",
            (_, Alone::Busy) => "keeping itself busy",
            (_, Alone::Drowsy) => "getting sleepy",
        }
    }

    /// Picks what to do next from the mood, and how long nobody was there.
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
        if std::mem::take(&mut self.is_sent_to_bed) {
            return self.enter(State::Sleep, f32::INFINITY);
        }
        if std::mem::take(&mut self.is_queasy) && c.animations.contains_key(Move::Sick.name()) {
            self.settled = RECOVERY;
            return self.perform(Move::Sick, c);
        }
        if let Some(vehicle) = self.vehicle {
            return self.travel(vehicle);
        }
        if self.state == State::Sleep {
            // Up again by itself, for another round of play. A good stretch comes first.
            self.stay_up(WAITS);
            return self.enter(State::Stretch, STRETCH);
        }
        let peckish = self.power == Power::Charging && self.random() < 0.2;
        match self.power {
            Power::Low => return self.save_power(),
            Power::Charging if peckish => return self.enter(State::Eat, EAT),
            _ => {}
        }
        let alone = self.alone();
        if alone == Alone::Drowsy {
            return self.doze_off();
        }
        let feeling = self.mood.feeling();
        if feeling == Feeling::Grumpy {
            return self.enter(State::Grumpy, 6.0);
        }
        // Not twice in a row.
        if alone == Alone::Busy && !matches!(self.state, State::Do(_)) && self.random() < FUN {
            if let Some(m) = self.pick(feeling, c) {
                self.facing_left ^= self.random() < 0.3;
                self.latest = Some(m);
                return self.perform(m, c);
            }
        }
        // Chances for: rest, sit, groom, walk, run, stretch.
        let mut odds: [f32; 6] = match alone {
            Alone::NotYet => [5.0, 4.0, 1.5, 2.5, 0.0, 0.5],
            _ => [2.0, 1.5, 1.0, 5.0, 1.5, 0.5],
        };
        match feeling {
            Feeling::Playful => odds[4] += 1.5,
            Feeling::Bored => odds[1] += 3.0,
            _ => {}
        }
        if !self.gravity || self.paused {
            (odds[3], odds[4]) = (0.0, 0.0);
        }
        let mut roll = self.random() * odds.iter().sum::<f32>();
        let pick = odds.iter().position(|o| {
            roll -= o;
            roll < 0.0
        });
        let more = self.random();
        match pick {
            Some(1) => self.enter(State::Sit, 4.0 + 8.0 * more),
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
            _ => self.rest(),
        }
    }

    /// Something for fun: to the music, for the season, or whatever suits the mood.
    fn pick(&mut self, feeling: Feeling, c: &Character) -> Option<Move> {
        if self.music && self.random() < FUN_WITH_MUSIC {
            return Some(if self.random() < 0.5 { Move::Dance } else { Move::Groove });
        }
        let lists = [self.festive, self.pastimes];
        let list = if lists[0].is_empty() || self.random() < 0.5 { lists[1] } else { lists[0] };
        if !list.is_empty() && self.random() < IN_SEASON {
            let m = list[((self.random() * list.len() as f32) as usize).min(list.len() - 1)];
            let is_fit = !(m == Move::Kite && self.is_dark) && c.animations.contains_key(m.name());
            if is_fit && self.latest != Some(m) {
                return Some(m);
            }
        }
        let roll = self.random();
        Move::pick(c, roll, feeling, self.is_dark, self.gravity && !self.paused)
    }

    /// Yawns, blinks, yawns again, and is gone.
    fn doze_off(&mut self) {
        if self.yawns == 0 && !std::mem::replace(&mut self.went_home, true) && self.go_home() {
            return;
        }
        if self.state != State::Yawn {
            self.yawns += 1;
            self.enter(State::Yawn, YAWN);
        } else if self.yawns < YAWNS {
            let secs = 3.0 + 4.0 * self.random();
            self.enter(State::Sit, secs);
        } else {
            self.nap();
        }
    }

    /// Sets off to its bed. Returns false if there is none, or it is there already.
    fn go_home(&mut self) -> bool {
        let Some(bed) = self.bed.filter(|_| self.gravity && !self.paused) else { return false };
        let way = bed.x - self.x;
        if way.abs() < NEAR_WIDTHS * self.w {
            self.facing_left = bed.facing_left;
            return false;
        }
        self.enter(State::Walk, way.abs() / (WALK_WIDTHS * self.w) * 1.5 + 2.0);
        self.facing_left = way < 0.0;
        self.heading = Some(bed.x);
        true
    }

    /// Whether it is in its bed or on the way there.
    pub fn is_at_home(&self) -> bool {
        let is_near = self.bed.is_some_and(|bed| (bed.x - self.x).abs() < self.w / 2.0);
        self.heading.is_some() || is_near && self.vehicle.is_none() && (self.state == State::Sleep || self.alone() == Alone::Drowsy)
    }

    /// Rides for a while, and waits for a while.
    fn travel(&mut self, vehicle: Vehicle) {
        let was_moving = self.state == State::Ride(vehicle) && self.glide > 0.0;
        let secs = if was_moving { 5.0 + 6.0 * self.random() } else { 3.0 + 4.0 * self.random() };
        self.ride(vehicle, secs, !was_moving);
    }

    fn ride(&mut self, vehicle: Vehicle, secs: f32, is_moving: bool) {
        self.enter(State::Ride(vehicle), secs);
        self.stride = 0.0;
        let speed = if vehicle == Vehicle::Foot { WALK_WIDTHS } else { Motion::Ride.speed() };
        self.glide = if is_moving && self.gravity && !self.paused && !self.held { speed } else { 0.0 };
        self.restart_animation();
    }

    /// The user is on the way somewhere, or None once they are there.
    pub fn set_vehicle(&mut self, vehicle: Option<Vehicle>) {
        if vehicle == self.vehicle {
            return;
        }
        self.vehicle = vehicle;
        self.notice();
        if matches!(self.state, State::Drag | State::Fall) {
            return;
        }
        match vehicle {
            Some(vehicle) => self.travel(vehicle),
            None => self.rest(),
        }
    }

    /// Shows where to turn next.
    pub fn turn(&mut self, left: bool) {
        if let (Some(vehicle), State::Ride(_)) = (self.vehicle, self.state) {
            self.facing_left = left;
            self.ride(vehicle, 4.0, true);
        }
    }

    pub fn set_bed(&mut self, bed: Option<Bed>) {
        self.bed = bed;
    }

    /// The whole phone was shaken, for the second time already if it is `again`.
    pub fn shake(&mut self, again: bool, c: &Character) {
        self.notice();
        let is_sick = again && self.settled == 0.0;
        if is_sick {
            self.settled = RECOVERY;
        }
        let m = if is_sick { Move::Sick } else { Move::Dizzy };
        self.perform(m, c);
    }

    /// Looks to where somebody comes from, and waits.
    pub(crate) fn await_guest(&mut self, on_left: bool) {
        let is_free = !matches!(self.state, State::Drag | State::Fall | State::Watch | State::Do(_));
        if is_free {
            self.pose(State::Watch, 2.0);
        }
        if self.state == State::Watch {
            self.facing_left = on_left;
        }
    }

    pub(crate) fn pastimes(&self) -> &'static [Move] {
        self.pastimes
    }

    /// Whether it is up and has nothing better to do than to have a guest.
    pub(crate) fn wants_company(&self) -> bool {
        self.alone() == Alone::Busy && self.gravity && self.vehicle.is_none() && self.power != Power::Low
            && !self.quiet && !self.excited && !matches!(self.state, State::Sleep | State::Peek | State::Drag | State::Fall)
    }

    fn save_power(&mut self) {
        match self.state {
            State::Tired => self.enter(State::Yawn, YAWN),
            State::Yawn if self.alone() == Alone::Drowsy => self.nap(),
            _ => {
                let secs = 15.0 + 20.0 * self.random();
                self.enter(State::Tired, secs);
            }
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
        let secs = NAP + NAP_MORE * self.random();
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
        if let Some(to) = self.heading.filter(|to| (to - self.x) * dir <= 0.0) {
            self.x = to;
            self.enter(State::Idle, ARRIVE);
            self.facing_left = self.bed.is_some_and(|bed| bed.facing_left);
            return;
        }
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
        self.notice();
        self.grab = (self.x - px, self.y - py);
        (self.vx, self.vy) = (0.0, 0.0);
        (self.ride, self.roughest, self.is_queasy) = (0.0, 0.0, false);
        self.enter(State::Drag, f32::INFINITY);
    }

    pub fn drag_to(&mut self, px: f32, py: f32) {
        if self.state == State::Drag {
            let (nx, ny) = (px + self.grab.0, py + self.grab.1);
            self.ride += (nx - self.x).hypot(ny - self.y) / self.w;
            self.roughest = self.roughest.max(self.ride);
            if (nx - self.x).abs() > 2.0 {
                self.facing_left = nx < self.x;
            }
            (self.x, self.y) = (nx, ny);
        }
    }

    /// Lets go, throwing the pet at the given speed in pixels per second.
    /// A quick stroke to the side rolls it over instead.
    pub fn release(&mut self, vx: f32, vy: f32, world: &World, c: &Character) {
        if self.state != State::Drag {
            return;
        }
        self.notice();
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
        let wildness = ((self.roughest - ROUGH_RIDE) / (WILD_RIDE - ROUGH_RIDE)).min(1.0);
        let upset = LEAST_UPSET + (MOST_UPSET - LEAST_UPSET) * wildness;
        self.is_queasy = wildness > 0.0 && self.settled == 0.0 && self.random() < upset;
        if self.gravity {
            self.vx = vx.clamp(-MAX_SPEED, MAX_SPEED);
            self.vy = vy.clamp(-MAX_SPEED, MAX_SPEED);
            self.enter(State::Fall, f32::INFINITY);
        } else {
            self.rest();
            self.decide(c);
        }
    }

    /// A click without dragging. Returns what the pet has to say about it.
    pub fn poke(&mut self) -> Option<&'static str> {
        self.notice();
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
                self.enter(State::Yawn, YAWN);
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
                self.enter(State::Yawn, YAWN);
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

    /// Shows `state` for `secs` to somebody, unless the pet is in the air.
    pub(crate) fn pose(&mut self, state: State, secs: f32) {
        self.notice();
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

    /// What there is to do for the festival, if it is one, and in this season.
    pub(crate) fn set_season(&mut self, festive: &'static [Move], pastimes: &'static [Move]) {
        (self.festive, self.pastimes) = (festive, pastimes);
    }

    pub fn set_dark(&mut self, is_dark: bool) {
        self.is_dark = is_dark;
    }

    /// Sleeps until woken by a click, a drag or `wake`.
    /// If it has a bed, it goes there first.
    pub fn sleep(&mut self, world: &World) {
        if !matches!(self.state, State::Drag | State::Fall | State::Peek) && self.go_home() {
            self.is_sent_to_bed = true;
            return;
        }
        if self.gravity {
            self.y = world.floor(self.x, self.y);
        }
        self.enter(State::Sleep, f32::INFINITY);
        self.left = f32::INFINITY;
    }

    pub fn wake(&mut self) {
        self.notice();
        if self.state == State::Sleep {
            self.enter(State::Stretch, STRETCH);
        }
    }

    pub fn set_paused(&mut self, paused: bool) {
        self.paused = paused;
        self.stop_walking();
    }

    pub fn set_held(&mut self, held: bool) {
        self.notice();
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
