//! Timers, alarms, repeating reminders, date countdowns, stopwatch, Pomodoro, focus mode.

use crate::clock::{format_date, format_span, format_time, Clock, DAY};
use crate::{Focus, Work};
use serde::{Deserialize, Serialize};

/// Rung later than this, an entry is reported as missed.
const LATE: i64 = 120;
const FOCUS: i64 = 25 * 60;
const SHORT_BREAK: i64 = 5 * 60;
const LONG_BREAK: i64 = 15 * 60;
const MAX_ENTRIES: usize = 50;

#[derive(Clone, Debug, PartialEq, Deserialize, Serialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
pub enum Kind {
    /// Rings once at a UTC second.
    Timer { ends: i64 },
    /// Rings once at a local second.
    Alarm { at: i64 },
    /// Rings every `every` seconds; `next` is UTC.
    Repeat { every: i64, next: i64 },
    /// Rings daily; `next` is a local second.
    Daily { next: i64 },
    /// Counts days until a local date; `told` is the last day it was mentioned.
    Countdown { day: i64, told: i64 },
}

impl Kind {
    /// The user picked this exact moment, so it should be hard to miss.
    pub fn is_alarm(&self) -> bool {
        matches!(self, Kind::Timer { .. } | Kind::Alarm { .. } | Kind::Daily { .. })
    }
}

#[derive(Clone, Debug, PartialEq, Deserialize, Serialize)]
pub struct Entry {
    pub label: String,
    #[serde(flatten)]
    pub kind: Kind,
}

impl Entry {
    fn name(&self) -> String {
        if !self.label.is_empty() {
            return self.label.clone();
        }
        match self.kind {
            Kind::Timer { .. } => "Timer",
            Kind::Alarm { .. } | Kind::Daily { .. } => "Alarm",
            Kind::Repeat { .. } => "Reminder",
            Kind::Countdown { .. } => "The day",
        }
        .into()
    }

    /// When it happens, in words: "in 9:32", "17:00 tomorrow".
    pub fn when(&self, now: &Clock) -> String {
        match self.kind {
            Kind::Timer { ends } => format!("in {}", format_span(ends - now.unix)),
            Kind::Alarm { at } => {
                let day = match at.div_euclid(DAY) - now.day() {
                    0 => "today".into(),
                    1 => "tomorrow".into(),
                    _ => format_date(at.div_euclid(DAY)),
                };
                format!("{} {day}", format_time(at))
            }
            Kind::Repeat { every, .. } if every % 3600 == 0 => format!("every {}h", every / 3600),
            Kind::Repeat { every, .. } => format!("every {}m", every / 60),
            Kind::Daily { next } => format!("{} daily", format_time(next)),
            Kind::Countdown { day, .. } => match day - now.day() {
                0 => "today".into(),
                1 => "tomorrow".into(),
                n => format!("in {n} days"),
            },
        }
    }

    pub fn describe(&self, now: &Clock) -> String {
        format!("{} {}", self.name(), self.when(now))
    }

    /// Whether it is still to come today.
    pub fn is_today(&self, now: &Clock) -> bool {
        let due = self.due_unix(now);
        due >= now.unix && (due + now.offset).div_euclid(DAY) == now.day()
    }

    pub(crate) fn due_unix(&self, now: &Clock) -> i64 {
        match self.kind {
            Kind::Timer { ends } => ends,
            Kind::Repeat { next, .. } => next,
            Kind::Alarm { at } => at - now.offset,
            Kind::Daily { next } => next - now.offset,
            Kind::Countdown { day, told } => {
                let next = if told < now.day() { now.day() } else { now.day() + 1 };
                // Mentioned at most once a day, and not in the middle of the night.
                next.min(day + 1) * DAY + 8 * 3600 - now.offset
            }
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Deserialize, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Phase {
    Focus,
    Break,
}

#[derive(Clone, Debug, Deserialize, Serialize)]
struct Pomodoro {
    phase: Phase,
    ends: i64,
    rounds: u32,
}

#[derive(Clone, Debug, PartialEq)]
pub enum Event {
    /// Needs attention until the user reacts.
    Ring(String),
    /// The focus time is over, which should be heard as well.
    Break(String),
    /// Worth a passing mention.
    Say(String),
}

#[derive(Clone, Debug, Default, Deserialize, Serialize)]
#[serde(default)]
pub struct Planner {
    stopwatch: Option<i64>,
    pomodoro: Option<Pomodoro>,
    focus: Option<Focus>,
    entries: Vec<Entry>,
}

impl Planner {
    pub fn entries(&self) -> &[Entry] {
        &self.entries
    }

    pub fn add(&mut self, entry: Entry, now: &Clock) -> Result<(), String> {
        if self.entries.len() >= MAX_ENTRIES {
            return Err("That is a lot to remember! Remove one first".into());
        }
        self.entries.push(entry);
        self.entries.sort_by_key(|e| e.due_unix(now));
        Ok(())
    }

    pub fn add_timer(&mut self, secs: i64, now: &Clock) -> Result<(), String> {
        self.add_labelled_timer("", secs, now)
    }

    pub fn add_labelled_timer(&mut self, label: &str, secs: i64, now: &Clock) -> Result<(), String> {
        self.add(Entry { label: label.into(), kind: Kind::Timer { ends: now.unix + secs } }, now)
    }

    pub fn remove(&mut self, index: usize) -> Option<Entry> {
        (index < self.entries.len()).then(|| self.entries.remove(index))
    }

    /// Removes the timer that is shown, and returns its name.
    pub fn cancel_timer(&mut self) -> Option<String> {
        let ends = self.next_timer()?;
        let index = self.entries.iter().position(|e| e.kind == Kind::Timer { ends })?;
        self.remove(index).map(|e| e.name())
    }

    /// Starts the stopwatch, or stops it and returns the seconds measured.
    pub fn toggle_stopwatch(&mut self, now: &Clock) -> Option<i64> {
        match self.stopwatch.take() {
            Some(start) => Some((now.unix - start).max(0)),
            None => {
                self.stopwatch = Some(now.unix);
                None
            }
        }
    }

    pub fn stopwatch_running(&self) -> bool {
        self.stopwatch.is_some()
    }

    pub fn start_pomodoro(&mut self, now: &Clock) {
        self.focus = None;
        self.pomodoro = Some(Pomodoro { phase: Phase::Focus, ends: now.unix + FOCUS, rounds: 0 });
    }

    pub fn stop_pomodoro(&mut self) {
        self.pomodoro = None;
    }

    pub fn start_focus(&mut self, secs: i64, work: Option<Work>, now: &Clock) -> Result<(), String> {
        self.focus = Some(Focus::new(secs, work, now)?);
        self.pomodoro = None;
        Ok(())
    }

    pub fn end_focus(&mut self) -> Option<Focus> {
        self.focus.take()
    }

    pub fn focus(&self) -> Option<&Focus> {
        self.focus.as_ref()
    }

    pub fn phase(&self) -> Option<Phase> {
        self.pomodoro.as_ref().map(|p| p.phase)
    }

    /// The running clock to float above the pet, if any.
    pub fn ticker(&self, now: &Clock) -> Option<String> {
        if let Some(focus) = &self.focus {
            return Some(focus.ticker(now));
        }
        if let Some(ends) = self.next_timer() {
            return Some(format_span(ends - now.unix));
        }
        if let Some(p) = &self.pomodoro {
            let name = if p.phase == Phase::Focus { "Focus" } else { "Break" };
            return Some(format!("{name} {}", format_span(p.ends - now.unix)));
        }
        self.stopwatch.map(|start| format_span(now.unix - start))
    }

    /// When the first timer ends, which is the one that is shown.
    pub fn next_timer(&self) -> Option<i64> {
        self.entries.iter().filter_map(|e| match e.kind {
            Kind::Timer { ends } => Some(ends),
            _ => None,
        }).min()
    }

    /// Seconds until something is due.
    pub fn next_due(&self, now: &Clock) -> Option<i64> {
        let entries = self.entries.iter().map(|e| e.due_unix(now));
        entries.chain(self.pomodoro.iter().map(|p| p.ends)).chain(self.focus.iter().map(Focus::ends)).min().map(|t| (t - now.unix).max(0))
    }

    /// Whether something due within `secs` is an alarm rather than a nudge.
    pub fn alarm_within(&self, secs: i64, now: &Clock) -> bool {
        self.entries.iter().any(|e| e.kind.is_alarm() && e.due_unix(now) <= now.unix + secs)
    }

    /// Returns everything that became due and moves repeating entries on.
    pub fn poll(&mut self, now: &Clock) -> Vec<Event> {
        let mut events = Vec::new();
        self.entries.retain_mut(|e| {
            let due = e.due_unix(now);
            if now.unix < due {
                return true;
            }
            let late = now.unix - due > LATE;
            let name = e.name();
            let ring = |at: i64| {
                Event::Ring(if late { format!("Missed at {}: {name}", format_time(at)) } else { format!("{name}!") })
            };
            match &mut e.kind {
                Kind::Timer { ends } => {
                    events.push(ring(*ends + now.offset));
                    false
                }
                Kind::Alarm { at } => {
                    events.push(ring(*at));
                    false
                }
                Kind::Repeat { every, next } => {
                    // A repeat missed while the PC was off is not worth a mention.
                    if !late {
                        events.push(ring(0));
                    }
                    *next += ((now.unix - *next) / *every + 1) * *every;
                    true
                }
                Kind::Daily { next } => {
                    events.push(ring(*next));
                    *next += ((now.local() - *next) / DAY + 1) * DAY;
                    true
                }
                Kind::Countdown { day, told } => {
                    *told = now.day();
                    match *day - now.day() {
                        0 => events.push(Event::Ring(format!("Today: {name}!"))),
                        1 => events.push(Event::Say(format!("{name}: tomorrow!"))),
                        n if n > 1 => events.push(Event::Say(format!("{name}: {n} days to go"))),
                        _ => {}
                    }
                    *day > now.day()
                }
            }
        });
        if let Some(focus) = self.focus.take_if(|f| f.is_over(now)) {
            events.push(if focus.is_long_over(now) { Event::Say("The focus time is over".into()) } else { Event::Break(focus.praise()) });
        }
        if let Some(p) = &mut self.pomodoro {
            if now.unix - p.ends > LATE {
                // The PC slept through it, so this session is over.
                self.pomodoro = None;
            } else if now.unix >= p.ends {
                let (phase, secs, text) = match p.phase {
                    Phase::Focus => {
                        p.rounds += 1;
                        let secs = if p.rounds % 4 == 0 { LONG_BREAK } else { SHORT_BREAK };
                        (Phase::Break, secs, format!("Break time! {} minutes", secs / 60))
                    }
                    Phase::Break => (Phase::Focus, FOCUS, "Back to focus!".into()),
                };
                (p.phase, p.ends) = (phase, now.unix + secs);
                events.push(Event::Ring(text));
            }
        }
        events
    }
}
