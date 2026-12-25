//! The pet as the Kotlin app sees it: one fast call per animation step, and
//! JSON commands for everything that happens rarely.

use deskpet_core::{
    is_clear, parse, Character, Clock, Companion, Deed, Diary, Memory, Move, News, Phase, Rect, Season, Festival, Vehicle, Bed, Speech, State, Weather, World, SLOTS,
};
use serde::{Deserialize, Serialize};
use std::time::Duration;

/// Where and what to draw, as floats so it fits one reusable Java array:
/// left, top, sprite cell, flipped (0 or 1), milliseconds until the next step,
/// headlamp brightness (0 to 3), coin cell (-1 for none), the coin's height
/// above the pet in sprite pixels, whether it wears the headset (0 or 1),
/// its clothes (0 for none, or their number in clothes*.png), and the cell of
/// sky.png above it (-1 for none), its sweater like its
/// clothes, the cell of home.png in the corner (-1 for none), and its guest:
/// sprite cell (-1 for none), left, top, flipped.
pub type Picture = [f32; 17];

#[derive(Debug, Deserialize)]
#[serde(tag = "do", rename_all = "snake_case")]
pub enum Command {
    /// The part of the screen the pet may use, and screen pixels per sprite pixel.
    Screen { x: f32, y: f32, w: f32, h: f32, scale: f32 },
    Options { paused: bool, stay: bool },
    /// The middle of the pet's bed, or null without a home. `always`: it stays when the pet is not there.
    Home { x: Option<f32>, facing_left: bool, always: bool },
    /// Minutes from one glass of water to the next, or 0.
    Water { minutes: i64 },
    /// What the notification of a map app says; nothing once it is gone.
    Route { lines: Vec<String>, vehicle: Vehicle, aloud: bool, picture: bool },
    /// The phone was shaken.
    Shake,
    /// The screen is as bright as it gets.
    Dazzle,
    GuestLeaves,
    Battery { percent: u8, charging: bool },
    /// Stand still, for example while a menu is open.
    Hold { on: bool },
    Poke,
    Release { vx: f32, vy: f32 },
    Peek,
    ToggleSleep,
    /// Explains what a typed reminder would do, without adding it.
    Preview { text: String },
    Add { text: String },
    Timer { minutes: i64 },
    Remove { index: usize },
    Say { text: String },
    Aim,
    Snap,
    FlipCoin,
    RollDie,
    PlayHands,
    GuessNumber,
    Fortune,
    /// Its own special move.
    Trick,
    /// The user is back.
    Greet,
    Music { on: bool },
    /// The weather outside now; null to forget it.
    Weather { now: Option<Weather> },
    /// The weather somewhere else.
    Visit { now: Weather },
    Flashlight { on: bool },
    /// Words heard so far; null when the microphone is off.
    Listen { words: Option<String> },
    /// The voice stopped; its words are being worked out.
    Think,
    /// Listening to one sentence after the other.
    Session { on: bool },
    /// Versions of a finished sentence, and the names of the apps it may ask for.
    Obey { texts: Vec<String>, apps: Vec<String> },
    /// Whether somebody smarter is being asked.
    Ponder { on: bool },
    /// What the app is busy with, or null once it is done.
    Task { text: Option<String> },
    /// End the timer that is shown, or another clock.
    StopClock,
    /// Whether there are numbers on the screen to choose from.
    Numbers { on: bool },
    /// Whether `text` is a whole request that need not wait for more words.
    IsClear { text: String },
    /// Whether `Obey` would know what to do.
    IsSure { texts: Vec<String>, apps: Vec<String> },
    /// Whether versions of a sentence were understood as `wanted`.
    Means { wanted: String, texts: Vec<String>, apps: Vec<String> },
    /// Take `heard` as `meant` from now on.
    Teach { heard: String, meant: String },
    Unteach { index: usize },
    /// Forget one of the notes.
    Unnote { index: usize },
    /// The phone joined a Wi-Fi.
    Wifi,
    /// What today brings.
    Briefing,
    TogglePomodoro,
    /// The pet reads or codes along, and ignores all but the request to end it.
    Focus { minutes: i64 },
    EndFocus,
    /// Whether `texts` are not for the pet, because the user focuses.
    Ignores { texts: Vec<String> },
    ToggleStopwatch,
    Dismiss,
    Snooze,
    Status,
    Memory,
}

#[derive(Default, Serialize)]
struct Reply {
    #[serde(skip_serializing_if = "Option::is_none")]
    error: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    text: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    status: Option<Status>,
    #[serde(skip_serializing_if = "Vec::is_empty")]
    deeds: Vec<Deed>,
    #[serde(skip_serializing_if = "Option::is_none")]
    yes: Option<bool>,
}

/// Everything the app's screens and menus show.
#[derive(Serialize)]
struct Status {
    feeling: &'static str,
    doing: &'static str,
    season: String,
    energy: f32,
    joy: f32,
    /// One letter per half hour: s(leep), r(est), a(ctive), p(lay) or '.'.
    today: String,
    slot: usize,
    pets: u32,
    naps: u32,
    glasses: u32,
    entries: Vec<String>,
    lessons: Vec<String>,
    /// What the user told it about themselves; the first of the `notes`.
    facts: Vec<String>,
    notes: Vec<String>,
    sleeping: bool,
    pomodoro: Option<&'static str>,
    focusing: bool,
    stopwatch: bool,
    ringing: Option<String>,
    /// UTC seconds of whatever comes next, and whether it is an alarm.
    due: Option<i64>,
    due_alarm: bool,
}

/// Sent along with a step only when something changed.
#[derive(Serialize)]
struct Update {
    speech: Option<Speech>,
    #[serde(flatten)]
    news: News,
}

pub struct Session {
    companion: Companion,
    speech: Option<Speech>,
}

impl Session {
    pub fn new(manifest: &str, sheet: &[u8], memory: &str, seed: u64, now: &Clock) -> Result<Self, String> {
        let character = Character::load(manifest, sheet)?;
        let memory: Memory = if memory.is_empty() {
            Memory::default()
        } else {
            serde_json::from_str(memory).map_err(|e| format!("memory: {e}"))?
        };
        let mut companion = Companion::new(character, memory, seed, now);
        companion.pet.set_edge_peek(true);
        Ok(Self { companion, speech: None })
    }

    pub fn grab(&mut self, x: f32, y: f32) {
        self.companion.pet.grab(x, y);
    }

    pub fn drag(&mut self, x: f32, y: f32) {
        self.companion.pet.drag_to(x, y);
    }

    /// Another animal comes by.
    pub fn receive(&mut self, manifest: &str, sheet: &[u8]) -> Result<(), String> {
        let character = Character::load(manifest, sheet)?;
        let name = character.name.clone();
        self.companion.receive(character, name);
        Ok(())
    }

    /// Becomes another animal.
    pub fn change(&mut self, manifest: &str, sheet: &[u8]) -> Result<(), String> {
        self.companion.set_character(Character::load(manifest, sheet)?);
        Ok(())
    }

    /// Advances the pet and says where to draw it. `millis` is UTC time and
    /// `offset` the seconds to local time. Returns JSON if there is news.
    pub fn step(&mut self, dt: f32, millis: i64, offset: i64, visible: bool, out: &mut Picture) -> Option<String> {
        let now = Clock { unix: millis.div_euclid(1000), offset };
        let news = self.companion.advance(dt, &now, visible);
        let speech = self.companion.speech(&now);
        let pet = &self.companion.pet;
        let mut wait = self.companion.next_wake(&now, visible);
        if visible && matches!(speech, Some(Speech::Ticker(_))) {
            // Lands on whole seconds, so the clock never skips one.
            wait = wait.min(Duration::from_millis(1000 - millis.rem_euclid(1000) as u64));
        }
        let (coin, guest) = (self.companion.coin(), self.companion.guest());
        *out = [
            pet.x - pet.w / 2.0,
            pet.y - pet.h,
            pet.sprite(self.companion.character()) as f32,
            f32::from(u8::from(pet.facing_left)),
            (wait.as_secs_f32() * 1000.0).ceil(),
            f32::from(self.companion.lamp()),
            coin.map_or(-1.0, |c| f32::from(c.sprite)),
            coin.map_or(0.0, |c| c.height),
            f32::from(u8::from(self.companion.wears_headset())),
            self.companion.outfit(&now).map_or(0.0, |o| f32::from(o as u8)),
            self.companion.sky(&now).map_or(-1.0, |cell| cell as f32),
            self.companion.sweater(&now).map_or(0.0, |o| f32::from(o as u8)),
            self.companion.home(&now).map_or(-1.0, |cell| cell as f32),
            guest.map_or(-1.0, |g| g.sprite() as f32),
            guest.map_or(0.0, |g| g.x - g.w / 2.0),
            guest.map_or(0.0, |g| g.y - pet.h),
            guest.map_or(0.0, |g| f32::from(u8::from(g.facing_left))),
        ];
        if speech == self.speech && news == News::default() {
            return None;
        }
        self.speech = speech.clone();
        Some(to_json(&Update { speech, news }))
    }

    pub fn command(&mut self, json: &str, millis: i64, offset: i64) -> String {
        let now = Clock { unix: millis.div_euclid(1000), offset };
        let result = serde_json::from_str(json).map_err(|e| format!("bad command: {e}"));
        let reply = result.and_then(|command| self.run(command, &now));
        to_json(&reply.unwrap_or_else(|error| Reply { error: Some(error), ..Reply::default() }))
    }

    fn run(&mut self, command: Command, now: &Clock) -> Result<Reply, String> {
        let c = &mut self.companion;
        let mut reply = Reply::default();
        match command {
            Command::Screen { x, y, w, h, scale } => {
                c.set_screen(World::new(vec![Rect::new(x, y, w, h)]), scale);
            }
            Command::Options { paused, stay } => {
                c.pet.set_paused(paused);
                if c.pet.gravity() == stay {
                    c.set_gravity(!stay);
                }
            }
            Command::Home { x, facing_left, always } => c.set_home(x.map(|x| Bed { x, facing_left }), always),
            Command::Water { minutes } => c.water.every = minutes * 60,
            Command::Route { lines, vehicle, aloud, picture } => c.set_route(&lines, vehicle, aloud, picture),
            Command::Shake => c.shake(),
            Command::Dazzle => c.dazzle(),
            Command::GuestLeaves => c.send_guest_home(),
            Command::Battery { percent, charging } => c.set_battery(percent, charging, now),
            Command::Hold { on } => c.pet.set_held(on),
            Command::Poke => c.poke(),
            Command::Release { vx, vy } => c.release(vx, vy),
            Command::Peek => c.peek(),
            Command::ToggleSleep => c.toggle_sleep(),
            Command::Preview { text } => reply.text = Some(parse(&text, now)?.describe(now)),
            Command::Add { text } => {
                let entry = parse(&text, now)?;
                reply.text = Some(c.remember(entry, now)?);
            }
            Command::Timer { minutes } => c.planner.add_timer(minutes.clamp(1, 24 * 60) * 60, now)?,
            Command::Remove { index } => {
                c.planner.remove(index);
            }
            Command::Say { text } => c.say(text),
            Command::Aim => c.aim(),
            Command::Snap => c.snap(),
            Command::Trick => c.perform(Move::Signature),
            Command::Greet => c.greet(),
            Command::Music { on } => c.set_music(on),
            Command::Visit { now: weather } => c.visit(weather),
            Command::Weather { now: weather } => c.set_weather(weather, now),
            Command::FlipCoin => c.flip_coin(),
            Command::RollDie => c.roll_die(),
            Command::PlayHands => c.play_hands(now),
            Command::GuessNumber => c.guess_number(now),
            Command::Fortune => c.tell_fortune(),
            Command::Flashlight { on } => c.set_flashlight(on),
            Command::Listen { words } => c.listen(words),
            Command::Think => c.think(),
            Command::Session { on } => c.set_session(on),
            Command::Obey { texts, apps } => reply.deeds = c.obey(&texts, &apps, now),
            Command::Ponder { on } => c.ponder(on),
            Command::Task { text } => c.set_task(text),
            Command::Numbers { on } => c.set_numbers(on),
            Command::IsSure { texts, apps } => reply.yes = Some(c.is_sure(&texts, &apps, now)),
            Command::IsClear { text } => reply.yes = Some(is_clear(&text)),
            Command::Means { wanted, texts, apps } => reply.yes = Some(c.means(&wanted, &texts, &apps, now)),
            Command::Teach { heard, meant } => reply.yes = Some(c.lessons().teach(&heard, &meant)),
            Command::Unteach { index } => c.lessons().forget(index),
            Command::Unnote { index } => c.notes().remove(index),
            Command::Wifi => c.join_wifi(now),
            Command::Briefing => reply.text = Some(c.briefing(now)),
            Command::TogglePomodoro => c.toggle_pomodoro(now),
            Command::Focus { minutes } => c.start_focus(minutes * 60, None, now),
            Command::EndFocus => c.end_focus(now),
            Command::Ignores { texts } => reply.yes = Some(c.ignores(&texts, now)),
            Command::StopClock => {
                c.stop_clock(now);
            }
            Command::ToggleStopwatch => c.toggle_stopwatch(now),
            Command::Dismiss => c.dismiss(),
            Command::Snooze => c.snooze(now)?,
            Command::Status => reply.status = Some(self.status(now)),
            Command::Memory => reply.text = Some(to_json(&c.memory(now))),
        }
        Ok(reply)
    }

    fn status(&mut self, now: &Clock) -> Status {
        let lessons = self.companion.lessons().describe();
        let (facts, notes) = (self.companion.notes().facts().to_vec(), self.companion.notes().describe());
        let c = &self.companion;
        let due = c.planner.next_due(now);
        Status {
            feeling: c.pet.mood.feeling().name(),
            doing: c.pet.doing(),
            season: [Some(Season::at(now).name()), Festival::at(now).map(Festival::name)].into_iter().flatten().collect::<Vec<_>>().join(", "),
            energy: c.pet.mood.energy,
            joy: c.pet.mood.joy,
            today: (0..SLOTS).map(|i| c.diary().slot(i).map_or('.', deskpet_core::Activity::letter)).collect(),
            slot: Diary::slot_at(now),
            pets: c.diary().pets,
            naps: c.diary().naps,
            glasses: c.water.today(now),
            entries: c.planner.entries().iter().map(|e| e.describe(now)).collect(),
            lessons,
            facts,
            notes,
            sleeping: c.pet.state() == State::Sleep,
            pomodoro: c.planner.phase().map(|p| if p == Phase::Focus { "Focus" } else { "Break" }),
            focusing: c.planner.focus().is_some(),
            stopwatch: c.planner.stopwatch_running(),
            ringing: c.ringing().map(|r| r.text.clone()),
            due: due.map(|secs| now.unix + secs),
            due_alarm: due.is_some_and(|secs| c.planner.alarm_within(secs, now)),
        }
    }
}

fn to_json(value: &impl Serialize) -> String {
    serde_json::to_string(value).expect("plain values always serialize")
}
