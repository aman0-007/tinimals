//! The whole pet as one object: body, mood, diary, planner and speech.
//! An app calls `advance` whenever `next_wake` says so, shows the pet where
//! `pet` is, and acts on the returned `News`.

use crate::games::{Play, FORTUNES};
use crate::launch::{Launch, Music};
use crate::since::Since;
use crate::sky::{Scene, Sky, Weather, VISIT};
use crate::toss::Toss;
use crate::touch::Touch;
use crate::voice::{guess, is_name, is_unfinished, is_vague, lone_number, tidy, understand, understand_any, Request};
use crate::hindi::{in_english, romanize};
use crate::{format_date, format_time, outfit, season, sweater, Bed, Decor, Route, Vehicle, Work, Festival, Season, Lessons, Outfit, Activity, Coin, Character, Clock, Diary, Event, Mood, Move, Notebook, Pet, Phase, Planner, Power, State, Turn, World};
use crate::guest::{Guest, Visit};
use crate::home::Home;
use crate::water::{self, Water};
use serde::{Deserialize, Serialize};
use std::time::Duration;

/// After about this many seconds on the screen it would like to have a guest.
const LONELY: f32 = 480.0;
const LONELY_MORE: f32 = 720.0;
/// Shaken again within this many seconds, it gets sick.
const SHAKEN_AGAIN: f32 = 8.0;
/// A longer gap means the device or the app was asleep, and so was the pet.
const AWAY: i64 = 90;
const MAX_AWAY: i64 = 2 * crate::DAY;
const SLOT: i64 = 1800;
const SNOOZE: i64 = 5 * 60;
const LOW_BATTERY: u8 = 15;
/// How long a "did you mean ...?" may be answered, in seconds.
const PAUSE: i64 = 8;
const ANSWER: i64 = 60;
const LISTENING: f32 = 20.0;
const AIMING: f32 = 8.0;
const PRINTING: f32 = 7.0;
/// The headlamp glows brighter and dimmer at this pace, in seconds.
const GLOW: f32 = 0.45;
/// Brightness over time: it warms up, then breathes.
const WARM_UP: [u8; 3] = [1, 3, 2];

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
    pub lessons: Lessons,
    pub notes: Notebook,
    pub water: Water,
}

#[derive(Clone, Debug, PartialEq, Serialize)]
#[serde(tag = "kind", content = "text", rename_all = "snake_case")]
pub enum Speech {
    /// Can be tapped away.
    Say(String),
    /// A running clock.
    Ticker(String),
    /// Where to turn next, on the road.
    Way(String),
}

#[derive(Clone, Debug, PartialEq, Serialize)]
pub struct Ring {
    pub text: String,
    /// The user picked this moment, so be loud. Otherwise a nudge is enough.
    pub alarm: bool,
    /// Worth being read out.
    pub aloud: bool,
}

/// What an app has to act on after `advance`.
#[derive(Clone, Debug, Default, PartialEq, Serialize)]
pub struct News {
    pub ring: Option<Ring>,
    /// Said while the pet was out of sight; worth a notification.
    pub unseen: Vec<String>,
    /// The pet just began its own special move, which has a sound.
    pub signature: bool,
    /// The speech is an answer, so it is worth being heard.
    pub aloud: bool,
    /// What the user's own rules ask for now, in their words.
    pub due: Vec<String>,
    /// It would like another pet to come by.
    pub wants_company: bool,
    /// Something changed that must not get lost.
    pub save: bool,
}

/// Something only the app can do, asked for by voice.
#[derive(Clone, Debug, PartialEq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Deed {
    /// Index into the names given to `obey`.
    OpenApp(usize),
    /// The same, or whichever is in front.
    CloseApp(Option<usize>),
    Flashlight(bool),
    TakePhoto { selfie: bool },
    Hide,
    Touch(Touch),
    Music(Music),
    Launch(Launch),
    /// Look up the weather there, and `visit` it.
    Weather(String),
    Session(bool),
    Answer(bool),
    /// Ask this, and pass on the yes or no.
    Ask(String),
    /// Give up whatever is still being done, or else the clock that runs, unless
    /// that was `done` with: a sound or a game has ended already.
    Stop { done: bool },
    Inbox { important: bool },
    Reply(String),
    Call { pick_up: bool },
    /// Obey this, as if the user had said it.
    Do(String),
    Brief,
    Agenda { tomorrow: bool },
    LookAt(String),
    LookUp(String),
    /// Bring another pet.
    Invite,
    /// Stop leading the way.
    EndRoute,
}

/// Worth offering again at the same time of the day.
fn is_habit(request: &Request) -> bool {
    matches!(request, Request::OpenApp(_) | Request::Music(Music::Play) | Request::Launch(_) | Request::Inbox { .. } | Request::Agenda { .. } | Request::Brief)
}

/// Something that was not understood, and what it may have meant.
struct Guess {
    heard: String,
    meant: String,
    asked: i64,
}

pub struct Companion {
    pub pet: Pet,
    pub planner: Planner,
    diary: Diary,
    character: Character,
    world: World,
    said: Option<(String, f32)>,
    ringing: Option<Ring>,
    /// What was heard so far, while the user talks to the pet.
    hearing: Option<String>,
    /// Listens to one request after the other, wearing a headset.
    in_session: bool,
    /// Still doing what was asked, while it listens on.
    task: Option<String>,
    /// The user sent it to sleep, so it may even while it listens.
    may_nap: bool,
    /// The user stopped talking, and the words are being worked out.
    is_thinking: bool,
    /// Somebody smarter is being asked.
    is_pondering: bool,
    /// What it asked "did you mean ...?" about, and when.
    guess: Option<Guess>,
    /// The beginning of a sentence, and when it was heard.
    begun: Option<(String, i64)>,
    /// There are numbers on the screen to choose from.
    has_numbers: bool,
    lessons: Lessons,
    notes: Notebook,
    /// The last request, to do it again.
    latest: Option<String>,
    toss: Option<Toss>,
    game: Option<Play>,
    /// What it says now is an answer, and was not reported yet.
    is_telling: bool,
    /// Seconds since the flashlight went on.
    lamp: Option<Since>,
    battery: Option<(u8, bool)>,
    sky: Sky,
    home: Home,
    guest: Option<Guest>,
    /// Seconds on the screen until it would like to have a guest.
    lonely_in: f32,
    /// The way, while the user follows it.
    route: Option<Route>,
    /// A picture of the turn is shown beside the words.
    has_turn_picture: bool,
    pub water: Water,
    /// Since the phone was shaken last.
    shaken: Option<Since>,
    clock: Clock,
    /// What the pet was doing after the last step.
    shown: State,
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
            lessons: memory.lessons.clone(),
            notes: memory.notes.clone(),
            latest: None,
            task: None,
            may_nap: false,
            is_thinking: false,
            is_pondering: false,
            guess: None,
            begun: None,
            has_numbers: false,
            character,
            world: World::new(Vec::new()),
            said: None,
            ringing: None,
            hearing: None,
            in_session: false,
            toss: None,
            game: None,
            is_telling: false,
            lamp: None,
            battery: None,
            sky: Sky::default(),
            home: Home::default(),
            guest: None,
            lonely_in: LONELY,
            route: None,
            has_turn_picture: false,
            water: memory.water.clone(),
            shaken: None,
            clock: *now,
            shown: State::Idle,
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
            lessons: self.lessons.clone(),
            notes: self.notes.clone(),
            water: self.water.clone(),
        };
        // Not on screen yet, so the old place still counts.
        if let Some(old) = &self.arriving {
            (memory.x, memory.y, memory.peeking) = (old.x, old.y, old.peeking);
        }
        memory
    }

    /// Becomes another animal, with the same memory and in the same place.
    pub fn set_character(&mut self, character: Character) {
        let scale = self.pet.w / self.character.width as f32;
        let (w, h) = (character.width as f32 * scale, character.height as f32 * scale);
        self.character = character;
        self.pet.resize(w, h, &self.world);
        self.pet.pose(State::Happy, 1.5);
    }

    pub fn character(&self) -> &Character {
        &self.character
    }
    pub fn lessons(&mut self) -> &mut Lessons {
        &mut self.lessons
    }
    pub fn notes(&mut self) -> &mut Notebook {
        &mut self.notes
    }

    /// The phone is in a Wi-Fi now, and was not before.
    pub fn join_wifi(&mut self, now: &Clock) {
        self.notes.on_wifi(now);
    }

    /// What today brings, as far as the pet knows.
    pub fn briefing(&self, now: &Clock) -> String {
        let hello = match now.hour() {
            4..=11 => "Good morning!",
            12..=16 => "Good afternoon!",
            _ => "Good evening!",
        };
        let mut all = vec![format!("{hello} It's {}, {}", format_time(now.local()), format_date(now.day()))];
        all.extend(self.sky.weather(now.unix).map(Weather::describe));
        all.extend(self.battery.filter(|(percent, charging)| *percent <= 30 && !charging).map(|(percent, _)| format!("Battery is only at {percent}%")));
        let today = self.planner.entries().iter().filter(|e| e.is_today(now)).map(|e| e.describe(now));
        all.extend(today.take(5));
        all.join("\n")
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
        self.pet.release(vx, vy, &self.world, &self.character);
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
        if self.water.is_shared(&self.clock) {
            self.pet.pose(State::Happy, 1.5);
            return self.count_glass();
        }
        if let Some(text) = self.pet.poke() {
            self.say(text);
        }
    }

    fn count_glass(&mut self) {
        let count = self.water.drink(&self.clock);
        self.say(format!("Cheers! {} today", water::glasses(count)));
    }

    /// Where its bed is, and whether its home is there all the time.
    pub fn set_home(&mut self, bed: Option<Bed>, always: bool) {
        self.pet.set_bed(bed);
        self.home.always = always && bed.is_some();
    }

    /// The cell of home.png to show in the corner.
    pub fn home(&self, now: &Clock) -> Option<usize> {
        (self.home.always || self.pet.is_at_home()).then(|| self.home.cell(self.decor(now)))
    }

    fn decor(&self, now: &Clock) -> Decor {
        Decor::at(now, self.sky.weather(now.unix))
    }

    pub fn guest(&self) -> Option<&Guest> {
        self.guest.as_ref()
    }

    /// Another pet comes by.
    pub fn receive(&mut self, character: Character, name: String) {
        self.pet.wake();
        if self.pet.state() == State::Peek {
            self.pet.pose(State::Happy, 1.0);
        }
        self.guest = Some(Guest::new(character, name, &self.pet, &self.world));
    }

    pub fn send_guest_home(&mut self) {
        if let Some(guest) = &mut self.guest {
            guest.send_home();
        }
    }

    fn advance_guest(&mut self, dt: f32, news: &mut News) {
        let is_free = self.activity().is_none() && self.ringing.is_none() && self.route.is_none() && !self.is_focusing();
        let Some(mut guest) = self.guest.take() else {
            self.lonely_in -= dt;
            if self.lonely_in <= 0.0 && is_free && self.pet.wants_company() {
                self.lonely_in = LONELY + LONELY_MORE * self.pet.random();
                news.wants_company = true;
            }
            return;
        };
        let visit = guest.advance(dt, &mut self.pet, &self.character, &self.world, is_free);
        match visit {
            Some(Visit::Arrived) => self.say(format!("{} is here!", guest.name)),
            Some(Visit::Leaving) => self.say(format!("Bye, {}!", guest.name)),
            _ => {}
        }
        if visit != Some(Visit::Over) {
            self.guest = Some(guest);
        }
    }

    /// The way as a map app tells it, or nothing once that is over. `aloud`:
    /// the pet says the turns.
    pub fn set_route(&mut self, lines: &[String], vehicle: Vehicle, aloud: bool, has_picture: bool) {
        let route = Route::read(lines);
        self.has_turn_picture = has_picture;
        self.pet.set_vehicle(route.as_ref().map(|_| vehicle));
        let before = std::mem::replace(&mut self.route, route);
        let Some(route) = &mut self.route else { return };
        let Some(words) = route.news(before.as_ref(), vehicle.near()) else { return };
        match route.turn {
            Some(Turn::Left) => self.pet.turn(true),
            Some(Turn::Right) => self.pet.turn(false),
            Some(Turn::Arrive) => self.pet.perform(Move::Cheer, &self.character),
            _ => {}
        }
        if aloud {
            self.tell(words);
        }
    }

    pub fn is_on_the_road(&self) -> bool {
        self.route.is_some()
    }

    /// The user shook the phone.
    pub fn shake(&mut self) {
        if self.route.is_some() || self.ringing.is_some() || self.is_focusing() {
            return;
        }
        let again = self.shaken.replace(Since::default()).is_some_and(|age| age.secs() < SHAKEN_AGAIN);
        self.pet.shake(again, &self.character);
        if !again {
            self.say("Whoa! An earthquake?");
        }
    }

    /// The screen became as bright as it gets.
    pub fn dazzle(&mut self) {
        let is_busy = matches!(self.pet.state(), State::Sleep | State::Peek | State::Drag | State::Fall) || self.activity().is_some();
        if !is_busy && self.route.is_none() && self.ringing.is_none() && !self.is_focusing() {
            self.perform(Move::Dazzled);
        }
    }

    /// Offers a glass of water when it is time, unless the user is busy.
    fn offer_water(&mut self, now: &Clock) {
        let is_busy = self.route.is_some() || self.ringing.is_some() || self.activity().is_some() || self.game.is_some() || self.guest.is_some()
            || self.said.is_some() || self.is_focusing() || matches!(self.pet.state(), State::Drag | State::Fall);
        if !is_busy && self.water.is_due(now) {
            self.pet.notice();
            self.pet.perform(Move::Drink, &self.character);
            self.say("Water break! Have a glass with me, then tap me");
        }
    }

    pub fn say(&mut self, text: impl Into<String>) {
        let text = text.into();
        let secs = 2.5 + text.chars().count() as f32 * 0.07;
        self.said = Some((text, secs));
    }

    /// Says something the user has asked for, which should also be heard.
    fn tell(&mut self, text: impl Into<String>) {
        self.say(text);
        self.is_telling = true;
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

    /// Keeps a reminder and says so. Returns what it is.
    pub fn remember(&mut self, entry: crate::Entry, now: &Clock) -> Result<String, String> {
        let words = entry.describe(now);
        let ends = entry.due_unix(now);
        self.planner.add(entry, now)?;
        // The running clock says it all. Words would hide its first seconds.
        if self.planner.next_timer() == Some(ends) {
            self.said = None;
        } else {
            self.say(format!("OK! {words}"));
        }
        Ok(words)
    }

    pub fn toggle_pomodoro(&mut self, now: &Clock) {
        if self.planner.phase().is_some() {
            self.planner.stop_pomodoro();
            self.say("Focus session over");
        } else {
            self.planner.start_pomodoro(now);
            self.said = None;
        }
        self.follow_pomodoro();
    }

    /// The user is not to be disturbed.
    fn is_focusing(&self) -> bool {
        self.planner.focus().is_some() || self.planner.phase() == Some(Phase::Focus)
    }

    /// Reads or codes along for `secs`, soon.
    pub fn start_focus(&mut self, secs: i64, work: Option<Work>, now: &Clock) {
        match self.planner.start_focus(secs, work, now) {
            Ok(()) => {
                // Only the running clock. Words would hide its first seconds.
                self.said = None;
                self.game = None;
                self.send_guest_home();
                self.pet.pose(State::Stretch, 3.0);
            }
            Err(e) => self.say(e),
        }
        self.follow_pomodoro();
    }

    pub fn end_focus(&mut self, now: &Clock) {
        match self.planner.end_focus() {
            Some(focus) => {
                self.tell(focus.farewell(now));
                self.pet.pose(State::Happy, 2.0);
            }
            None => self.say("Focus mode is not on"),
        }
    }

    /// Whether focus mode is on, and none of `texts` asks to end it.
    pub fn ignores(&self, texts: &[String], now: &Clock) -> bool {
        let Some(focus) = self.planner.focus() else { return false };
        let ends = |text: &String| match understand(text, &[], now) {
            Some(Request::EndFocus) => true,
            // It has not begun yet, so there is still time to think again.
            Some(Request::Stop | Request::StopClock | Request::Answer(false)) => !focus.is_ready(now),
            _ => false,
        };
        !self.make_clear(texts).iter().any(ends)
    }

    /// Keeps at its book or laptop as long as the user focuses.
    fn work_along(&mut self, now: &Clock) {
        let Some(pastime) = self.planner.focus().filter(|f| !f.is_over(now)).and_then(|f| f.pastime(now)) else { return };
        let is_needed = self.activity().is_some() || self.ringing.is_some() || self.route.is_some() || self.toss.is_some();
        let is_busy = match self.pet.state() {
            State::Drag | State::Fall | State::Land | State::Peek | State::Happy | State::Aim | State::Snap => true,
            State::Do(m) => matches!(m, Move::Book | Move::Code | Move::Sick),
            _ => false,
        };
        if !is_needed && !is_busy {
            self.pet.perform(pastime, &self.character);
        }
    }

    /// Ends the clock that is shown, or returns false if there is none.
    pub fn stop_clock(&mut self, now: &Clock) -> bool {
        if self.planner.focus().is_some() {
            self.end_focus(now);
        } else if let Some(name) = self.planner.cancel_timer() {
            self.say(format!("OK! {name} cancelled"));
        } else if self.planner.phase().is_some() {
            self.toggle_pomodoro(now);
        } else if self.planner.stopwatch_running() {
            self.toggle_stopwatch(now);
        } else {
            return false;
        }
        true
    }

    pub fn toggle_stopwatch(&mut self, now: &Clock) {
        match self.planner.toggle_stopwatch(now) {
            Some(secs) => self.say(format!("Stopped at {}", crate::format_span(secs))),
            None => self.said = None,
        }
    }

    pub fn flip_coin(&mut self) {
        let heads = self.pet.random() < 0.5;
        self.throw(Toss::coin(heads));
    }

    pub fn roll_die(&mut self) {
        let number = 1 + (self.pet.random() * 6.0).min(5.0) as u8;
        self.throw(Toss::die(number, format!("{number}!")));
    }

    fn throw(&mut self, toss: Toss) {
        self.said = None;
        self.toss = Some(toss);
        self.pet.pose(State::Watch, 3.0);
    }

    pub fn play_hands(&mut self, now: &Clock) {
        let (play, says) = Play::hands(now.unix);
        self.game = Some(play);
        self.tell(says);
    }

    pub fn guess_number(&mut self, now: &Clock) {
        let (play, says) = Play::number(self.pet.random(), now.unix);
        self.game = Some(play);
        self.tell(says);
    }

    pub fn tell_fortune(&mut self) {
        let roll = self.pet.random();
        self.throw(Toss::orb(self.pick(&FORTUNES, roll).to_string()));
    }

    fn pick<'a, T>(&self, from: &'a [T], roll: f32) -> &'a T {
        &from[((roll * from.len() as f32) as usize).min(from.len() - 1)]
    }

    /// Whether `texts` are a move in the game that is on.
    fn is_move(&self, texts: &[String], now: &Clock) -> Option<String> {
        let game = self.game.as_ref().filter(|g| !g.is_over(now.unix))?;
        texts.iter().find(|t| game.takes(t)).cloned()
    }

    fn play_on(&mut self, word: &str, now: &Clock) {
        let roll = self.pet.random();
        let Some(turn) = self.game.as_mut().and_then(|g| g.take(word, roll, now.unix)) else { return };
        if turn.is_over {
            self.game = None;
        }
        match turn.shows {
            Some(hand) => self.throw(Toss::hand(hand, turn.says)),
            None => self.tell(turn.says),
        }
        if turn.user_won && turn.shows.is_none() {
            self.pet.perform(Move::Cheer, &self.character);
        }
    }

    /// The coin in the air or on the pet's head, if there is one.
    pub fn coin(&self) -> Option<Coin> {
        self.toss.as_ref().map(Toss::view)
    }

    /// Holds up the camera while the app counts down.
    pub fn aim(&mut self) {
        // Towards the open side, where there is room for the print.
        let area = self.world.nearest(self.pet.x, self.pet.y);
        self.pet.facing_left = self.pet.x > area.x + area.w / 2.0;
        self.pet.pose(State::Aim, AIMING);
    }

    /// The photo was taken: flashes, then keeps still while the print comes out.
    pub fn snap(&mut self) {
        self.pet.pose(State::Snap, PRINTING);
    }

    /// The device's flashlight went on or off; the pet wears a headlamp.
    pub fn set_flashlight(&mut self, on: bool) {
        if on == self.lamp.is_some() {
            return;
        }
        self.lamp = on.then(Since::default);
        if on && self.pet.state() != State::Peek {
            self.pet.pose(State::Happy, 1.2);
        }
    }

    /// Brightness of the headlamp from 1 to 3, or 0 without one.
    pub fn lamp(&self) -> u8 {
        let Some(age) = self.lamp else { return 0 };
        let step = (age.secs() / GLOW) as usize;
        WARM_UP.get(step).copied().unwrap_or(2 + (step / 2 % 2) as u8)
    }

    /// Shows that the pet is listening, and the words understood so far.
    /// None when the microphone is off again.
    pub fn listen(&mut self, words: Option<String>) {
        if words.is_some() && self.hearing.is_none() && !self.in_session {
            self.said = None;
            self.pet.pose(State::Watch, LISTENING);
        }
        self.is_thinking = false;
        self.hearing = words;
    }

    /// The voice stopped. That is worth a thought only if it said something.
    pub fn think(&mut self) {
        self.is_thinking = self.hearing.as_ref().is_some_and(|words| !words.is_empty());
    }

    pub fn ponder(&mut self, on: bool) {
        self.is_pondering = on;
    }

    /// How it carries itself while it does something for the user.
    fn activity(&self) -> Option<State> {
        if self.is_thinking || self.is_pondering {
            Some(State::Think)
        } else if self.task.is_some() {
            Some(State::Work)
        } else {
            // While it listens all day, it lives its own life until somebody talks to it.
            self.hearing.as_ref().is_some_and(|words| !self.in_session || !words.is_empty()).then_some(State::Watch)
        }
    }

    /// Lets its body show what it is doing for the user.
    fn act_out(&mut self) {
        let state = self.pet.state();
        let Some(wanted) = self.activity() else {
            if matches!(state, State::Think | State::Work) {
                self.pet.pose(State::Happy, 1.0);
            }
            return;
        };
        let is_free = matches!(state, State::Idle | State::Walk | State::Run | State::Sit | State::Watch | State::Think | State::Work)
            || state == State::Sleep && !self.may_nap
            // Whatever it plays can wait while somebody talks to it.
            || matches!(state, State::Do(_)) && wanted != State::Work;
        if is_free && state != wanted {
            self.pet.pose(wanted, LISTENING);
        }
    }

    pub fn set_session(&mut self, on: bool) {
        self.in_session = on;
        self.hearing = None;
        self.is_thinking = false;
        self.pet.pose(if on { State::Watch } else { State::Happy }, if on { 2.0 } else { 1.0 });
    }

    /// What the app is busy with for the user, or None once it is done.
    pub fn set_task(&mut self, task: Option<String>) {
        self.task = task;
    }

    pub fn set_numbers(&mut self, on: bool) {
        self.has_numbers = on;
    }

    /// To hear the user better, or the music.
    pub fn wears_headset(&self) -> bool {
        self.in_session || self.hearing.is_some() || self.hears_music()
    }

    fn hears_music(&self) -> bool {
        self.sky.has_music && !matches!(self.pet.state(), State::Sleep | State::Peek)
    }

    /// Something else on the device plays music, or stopped.
    pub fn set_music(&mut self, on: bool) {
        self.pet.set_music(on);
        self.sky.has_music = on;
        let is_free = matches!(self.pet.state(), State::Idle | State::Walk | State::Run | State::Sit | State::Groom);
        if on && is_free && self.ringing.is_none() {
            self.pet.perform(Move::Groove, &self.character);
        }
    }

    /// The weather now, or None if it should not be shown any more.
    pub fn set_weather(&mut self, weather: Option<Weather>, now: &Clock) {
        if let Some(warning) = self.sky.set(weather, now.unix) {
            self.say(warning);
        }
    }

    /// Shows the weather of somewhere else for a moment, as if the pet was there.
    pub fn visit(&mut self, weather: Weather) {
        self.tell(weather.describe());
        self.sky.visit(weather);
        self.pet.pose(State::Sit, VISIT);
    }

    /// The cell of sky.png to show above the pet.
    pub fn sky(&self, now: &Clock) -> Option<usize> {
        let sign = match self.activity() {
            Some(State::Think) => Some(Scene::Thinking),
            Some(State::Work) => Some(Scene::Working),
            // The headset shows that it listens.
            _ => None,
        };
        if let Some(scene) = sign.filter(|_| self.pet.state() != State::Peek) {
            return Some(self.sky.cell(scene));
        }
        let is_seen = self.pet.state() != State::Peek && (self.hears_music() || !self.sky.has_music);
        self.sky.sprite(now.unix).filter(|_| is_seen)
    }

    /// Whether `obey` will know what to do with `texts`. If not, somebody
    /// smarter may be asked, and this is over for the pet itself.
    pub fn is_sure(&mut self, texts: &[String], apps: &[String], now: &Clock) -> bool {
        let begun = self.begun.clone().filter(|(_, at)| now.unix - at <= PAUSE);
        let clear = self.complete(self.make_clear(texts), begun, apps, now);
        let text = clear.first().map_or("", String::as_str);
        let is_sure = text.trim().is_empty()
            || is_name(text)
            || self.in_session && is_unfinished(text)
            || self.called(&clear).is_some()
            || self.notes.stands_for(&clear, now).is_some()
            || self.is_move(texts, now).is_some()
            || !is_vague(&clear, apps, now);
        if !is_sure {
            self.begun = None;
            self.guess = None;
            self.hearing = None;
            self.is_thinking = false;
        }
        is_sure
    }

    /// Does what was said, and returns what is left for the app to do. `texts`
    /// are versions of the same sentence, the likeliest first.
    pub fn obey(&mut self, texts: &[String], apps: &[String], now: &Clock) -> Vec<Deed> {
        let text = texts.first().map_or("", String::as_str);
        self.may_nap = false;
        self.hearing = None;
        self.is_thinking = false;
        self.pet.pose(State::Happy, 1.0);
        if text.trim().is_empty() {
            self.say("I didn't hear anything");
            return Vec::new();
        }
        if is_name(text) {
            self.say("I'm listening!");
            return Vec::new();
        }
        if let Some(word) = self.is_move(texts, now) {
            self.play_on(&word, now);
            return Vec::new();
        }
        let begun = self.begun.take().filter(|(_, at)| now.unix - at <= PAUSE);
        let clear = self.complete(self.make_clear(texts), begun, apps, now);
        if self.in_session && is_unfinished(&clear[0]) {
            self.say(format!("{}...", clear[0].trim()));
            self.begun = Some((clear[0].clone(), now.unix));
            return Vec::new();
        }
        let guessed = self.guess.take().filter(|g| now.unix - g.asked <= ANSWER);
        let clear = match (guessed, understand_any(&clear, apps, now).as_deref()) {
            (Some(guess), Some([Request::Answer(true)])) => {
                self.lessons.teach(&guess.heard, &guess.meant);
                vec![guess.meant]
            }
            (Some(_), Some([Request::Answer(false)])) => {
                self.say("OK. Say it once more?");
                return Vec::new();
            }
            _ => clear,
        };
        if let Some(then) = self.notes.follow(&clear, now) {
            self.say(format!("\u{2713} {}", clear[0].trim()));
            return vec![Deed::Do(then)];
        }
        if let Some(m) = self.called(&clear) {
            self.perform(m);
            return Vec::new();
        }
        let Some(requests) = understand_any(&clear, apps, now) else {
            self.pet.pose(State::Watch, 2.5);
            self.begun = self.in_session.then(|| (clear[0].clone(), now.unix));
            if let Some(meant) = guess(&clear, apps) {
                let question = format!("Did you mean \"{meant}\"?");
                self.guess = Some(Guess { heard: text.trim().to_owned(), meant, asked: now.unix });
                return vec![Deed::Ask(question)];
            }
            let hint = if self.in_session { "" } else { ". Try \"open camera\"" };
            self.say(format!("I heard \"{}\"{hint}", text.trim()));
            return Vec::new();
        };
        self.said = None;
        if requests.iter().all(is_habit) {
            self.notes.count(&clear[0], now);
        }
        if !matches!(requests[..], [Request::Again | Request::Stop | Request::Answer(_) | Request::Session(_)]) {
            self.latest = Some(clear[0].clone());
        }
        let deeds: Vec<Deed> = requests.into_iter().flat_map(|request| self.carry_out(request, apps, now)).collect();
        // Shows at once what it is going to do.
        if self.said.is_none() && deeds.iter().any(|d| matches!(d, Deed::Touch(_) | Deed::CloseApp(_))) {
            self.say(format!("\u{2713} {}", clear[0].trim()));
        }
        deeds
    }

    /// Puts together what the user said with a pause in between, and what only
    /// makes sense with the numbers on the screen.
    fn complete(&self, texts: Vec<String>, begun: Option<(String, i64)>, apps: &[String], now: &Clock) -> Vec<String> {
        if let Some(number) = texts.iter().find_map(|t| lone_number(t)).filter(|_| self.has_numbers) {
            return vec![format!("tap {number}")];
        }
        let Some((start, _)) = begun else { return texts };
        let alone = understand_any(&texts, apps, now);
        let is_waiting = is_unfinished(&start) && !matches!(alone.as_deref(), Some([Request::Stop | Request::Answer(_) | Request::Session(_)]));
        if alone.is_some() && !is_waiting || self.called(&texts).is_some() {
            return texts;
        }
        let whole: Vec<String> = texts.iter().map(|t| format!("{start} {t}")).collect();
        if understand_any(&whole, apps, now).is_some() { whole } else { texts }
    }

    /// The sentences with what the user has taught it, and in English.
    fn make_clear(&self, texts: &[String]) -> Vec<String> {
        let taught = texts.iter().map(|text| self.lessons.apply(text));
        taught.map(|text| self.notes.with_names(&in_english(&text).unwrap_or(text))).collect()
    }

    fn called(&self, texts: &[String]) -> Option<Move> {
        texts.iter().find_map(|t| Move::called(&self.character, &tidy(&romanize(t)).join(" ")))
    }

    /// Whether `texts`, versions of one sentence, would do the same as `wanted`.
    pub fn means(&self, wanted: &str, texts: &[String], apps: &[String], now: &Clock) -> bool {
        let act = |texts: &[String]| {
            let clear = self.make_clear(texts);
            (self.called(&clear), understand_any(&clear, apps, now))
        };
        let wanted = act(&[wanted.to_owned()]);
        wanted != (None, None) && wanted == act(texts)
    }

    /// Does one of its moves because the user asked for it.
    pub fn perform(&mut self, m: Move) {
        self.pet.perform(m, &self.character);
        if let Some(says) = self.character.animations.get(m.name()).and_then(|a| a.says.clone()) {
            self.say(says);
        }
    }

    /// The user is back, so it waves, unless it has something better to do.
    pub fn greet(&mut self) {
        let is_free = matches!(self.pet.state(), State::Idle | State::Walk | State::Run | State::Sit | State::Groom);
        if is_free && self.ringing.is_none() {
            self.pet.perform(Move::Wave, &self.character);
        }
    }

    pub fn outfit(&self, now: &Clock) -> Option<Outfit> {
        let is_asleep = self.pet.state() == State::Sleep;
        let weather = self.sky.weather(now.unix);
        // While the weather is in the picture, it goes before a festival.
        let is_seen = !is_asleep && self.pet.state() != State::Peek;
        let for_now = self.sky.shown(now.unix).filter(|_| is_seen).and_then(Weather::outfit);
        for_now.or_else(|| outfit(now, is_asleep, weather))
    }

    pub fn sweater(&self, now: &Clock) -> Option<Outfit> {
        sweater(now, self.sky.weather(now.unix))
    }

    fn carry_out(&mut self, request: Request, apps: &[String], now: &Clock) -> Vec<Deed> {
        match request {
            Request::Flashlight(on) => {
                let on = on.unwrap_or(self.lamp.is_none());
                self.say(if on { "Let there be light!" } else { "Lights out!" });
                return vec![Deed::Flashlight(on)];
            }
            Request::OpenApp(index) => {
                self.say(format!("Opening {}!", apps[index]));
                return vec![Deed::OpenApp(index)];
            }
            Request::CloseApp(index) => return vec![Deed::CloseApp(index)],
            Request::Photo { selfie } => return vec![Deed::TakePhoto { selfie }],
            Request::Hide => return vec![Deed::Hide],
            Request::Touch(touches) => return touches.into_iter().map(Deed::Touch).collect(),
            Request::Music(music) => {
                self.say(match music {
                    Music::Play => "\u{266a} Music!",
                    Music::Pause => "Paused",
                    Music::Next => "Next one!",
                    Music::Previous => "The one before!",
                });
                return vec![Deed::Music(music)];
            }
            Request::Launch(launch) => {
                self.say(launch.describe());
                return vec![Deed::Launch(launch)];
            }
            Request::Session(on) => return vec![Deed::Session(on)],
            Request::Answer(yes) => return vec![Deed::Answer(yes)],
            Request::Remember(entry) => {
                if let Err(e) = self.remember(entry, now) {
                    self.say(e);
                }
            }
            Request::FlipCoin => self.flip_coin(),
            Request::RollDie => self.roll_die(),
            Request::PlayHands => self.play_hands(now),
            Request::GuessNumber => self.guess_number(now),
            Request::Fortune => self.tell_fortune(),
            Request::Choose(from) => {
                let roll = self.pet.random();
                let chosen = self.pick(&from, roll).clone();
                self.tell(format!("I say: {chosen}!"));
            }
            Request::PickNumber(from, to) => {
                let number = from + (self.pet.random() * (to - from + 1) as f32) as u32;
                self.tell(format!("{}!", number.min(to)));
            }
            Request::Inbox { important } => return vec![Deed::Inbox { important }],
            Request::Reply(text) => return vec![Deed::Reply(text)],
            Request::Call { pick_up } => return vec![Deed::Call { pick_up }],
            Request::Note(note) => {
                let answer = self.notes.take(note, now);
                self.tell(answer);
            }
            Request::Usual => match self.notes.usual(now).map(str::to_owned) {
                Some(meant) => {
                    let question = format!("Shall I do this: {meant}?");
                    self.guess = Some(Guess { heard: String::new(), meant, asked: now.unix });
                    return vec![Deed::Ask(question)];
                }
                None => self.tell("I don't know yet what you usually do at this time"),
            },
            Request::Again => match self.latest.clone() {
                Some(text) => return vec![Deed::Do(text)],
                None => self.say("Do what again?"),
            },
            Request::Invite => match self.guest.is_some() {
                true => self.say("But we have a guest already!"),
                false => return vec![Deed::Invite],
            },
            Request::EndRoute => return vec![Deed::EndRoute],
            Request::TellRoute => {
                let words = self.route.as_ref().map_or("We are not on the road. Say navigate to, and a place".into(), Route::tell);
                self.tell(words);
            }
            Request::Drank => self.count_glass(),
            Request::TellWater => {
                let count = self.water.today(now);
                self.tell(format!("You had {} of water today", water::glasses(count)));
            }
            Request::Brief => return vec![Deed::Brief],
            Request::Agenda { tomorrow } => return vec![Deed::Agenda { tomorrow }],
            Request::LookAt(question) => return vec![Deed::LookAt(question)],
            Request::LookUp(question) => return vec![Deed::LookUp(question)],
            Request::Pomodoro => self.toggle_pomodoro(now),
            Request::Focus { secs, work } => self.start_focus(secs, work, now),
            Request::EndFocus => self.end_focus(now),
            Request::Stopwatch => self.toggle_stopwatch(now),
            Request::Sleep => {
                self.may_nap = true;
                self.pet.sleep(&self.world);
            }
            Request::Wake => self.say("I'm awake!"),
            Request::Stop => {
                let done = self.game.take().is_some() || self.ringing.is_some();
                self.dismiss();
                return vec![Deed::Stop { done }];
            }
            Request::StopClock => {
                if self.ringing.is_some() {
                    self.dismiss();
                } else if !self.stop_clock(now) {
                    self.say("No timer is running");
                }
            }
            Request::TellTime => self.tell(format!("It's {}", format_time(now.local()))),
            Request::TellBattery => match self.battery {
                Some((percent, _)) => self.tell(format!("Battery is at {percent}%")),
                None => self.say("I can't tell"),
            },
            Request::WeatherIn(place) => return vec![Deed::Weather(place)],
            Request::TellWeather => match self.sky.weather(now.unix).map(Weather::describe) {
                Some(text) => {
                    self.sky.show();
                    self.tell(text);
                }
                None => self.say("I don't know yet. Is your town set in my app?"),
            },
        }
        Vec::new()
    }

    pub fn set_battery(&mut self, percent: u8, charging: bool, now: &Clock) {
        let before = self.battery.replace((percent, charging));
        let low = |(percent, charging): (u8, bool)| percent <= LOW_BATTERY && !charging;
        self.pet.set_power(match charging {
            // A full pet stops eating.
            true if percent < 100 => Power::Charging,
            false if low((percent, charging)) => Power::Low,
            _ => Power::Normal,
        });
        let Some(before) = before else { return };
        if charging && !before.1 {
            self.notes.on_charging(now);
        } else if !charging {
            self.notes.on_battery(before.0, percent, now);
        }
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
        if let Some(words) = self.hearing.as_ref().filter(|w| !w.is_empty()) {
            return Some(Speech::Say(if self.is_thinking { words.clone() } else { format!("{words}...") }));
        }
        if let Some((text, _)) = &self.said {
            return Some(Speech::Say(text.clone()));
        }
        if let Some(task) = &self.task {
            return Some(Speech::Ticker(task.clone()));
        }
        if let Some(route) = &self.route {
            return Some(Speech::Way(route.describe(self.has_turn_picture)));
        }
        self.planner.ticker(now).map(Speech::Ticker)
    }

    /// Moves everything on by `dt` seconds. While the pet is not `visible`,
    /// only the planner runs.
    pub fn advance(&mut self, mut dt: f32, now: &Clock, visible: bool) -> News {
        let mut news = News::default();
        self.pet.set_dark(!(6..21).contains(&now.hour()));
        let festive = Festival::at(now).map_or(&[][..], Festival::moves);
        self.pet.set_season(festive, season::pastimes(Season::at(now), self.sky.weather(now.unix)));
        if now.unix - self.seen_at > AWAY {
            self.catch_up(now);
            // That time is accounted for.
            dt = 0.0;
            news.save = true;
        }
        self.seen_at = now.unix;
        self.clock = *now;
        if visible {
            let before = self.pet.state();
            self.pet.update(dt, &self.world, &self.character);
            self.act_out();
            self.work_along(now);
            let state = self.pet.state();
            let is_signature = |s| s == State::Do(Move::Signature);
            news.signature = is_signature(state) && !is_signature(self.shown);
            if state == State::Do(Move::Sick) && self.shown != state {
                self.say("Bleurgh! Not so fast...");
            }
            self.shown = state;
            if state == State::Sleep && before != state {
                self.diary.naps += 1;
            }
            news.save |= self.diary.log(now, state.activity(), dt);
            if let Some(age) = &mut self.lamp {
                age.advance(dt);
            }
            self.sky.advance(dt);
            self.home.advance(dt);
            if let Some(age) = &mut self.shaken {
                age.advance(dt);
            }
            self.advance_guest(dt, &mut news);
            self.offer_water(now);
            news.save |= std::mem::take(&mut self.water.unsaved);
            news.due = self.notes.take_due(now);
            news.save |= !news.due.is_empty();
            self.advance_toss(dt);
            if let Some((_, left)) = &mut self.said {
                *left -= dt;
                if *left <= 0.0 {
                    self.said = None;
                }
            }
        }
        self.poll_planner(now, visible, &mut news);
        news.aloud = std::mem::take(&mut self.is_telling);
        news
    }

    fn advance_toss(&mut self, dt: f32) {
        let Some(toss) = &mut self.toss else { return };
        let (landed, says) = (toss.advance(dt), toss.says.clone());
        if toss.is_over() {
            self.toss = None;
        }
        if landed {
            self.tell(says);
            self.pet.pose(State::Happy, 2.0);
        }
    }

    fn poll_planner(&mut self, now: &Clock, visible: bool, news: &mut News) {
        let alarm = self.planner.alarm_within(0, now);
        let (mut rings, mut aloud) = (Vec::new(), false);
        for event in self.planner.poll(now) {
            news.save = true;
            match event {
                Event::Ring(text) => rings.push(text),
                Event::Break(text) => {
                    aloud = true;
                    rings.push(text);
                }
                Event::Say(text) if visible => self.say(text),
                Event::Say(text) => news.unseen.push(text),
            }
        }
        self.follow_pomodoro();
        if !rings.is_empty() {
            // Joins whatever is still ringing.
            let old = self.ringing.take();
            rings.splice(0..0, old.iter().map(|r| r.text.clone()));
            let ring = Ring { text: rings.join("\n"), alarm: alarm || old.is_some_and(|r| r.alarm), aloud };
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
        if let Some(secs) = self.notes.next_due(now) {
            wait = wait.min(Duration::from_secs(secs));
        }
        if let Some(toss) = &self.toss {
            let moving = Duration::from_secs_f32(1.0 / 30.0);
            wait = wait.min(if toss.is_moving() { moving } else { Duration::from_secs_f32(toss.left().max(0.001)) });
        }
        if let Some(guest) = &self.guest {
            wait = wait.min(guest.next_update());
        }
        if let Some(frame) = self.home(now).and_then(|_| Home::frame(self.decor(now))) {
            wait = wait.min(frame);
        }
        if self.sky(now).is_some() {
            wait = wait.min(Sky::frame());
        }
        if self.lamp.is_some() {
            wait = wait.min(Duration::from_secs_f32(GLOW));
        }
        if let Some((_, left)) = &self.said {
            wait = wait.min(Duration::from_secs_f32(left.max(0.001)));
        }
        if matches!(self.speech(now), Some(Speech::Ticker(_))) {
            wait = wait.min(Duration::from_secs(1));
        }
        wait
    }
}
