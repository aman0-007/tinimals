//! Focus mode: a few seconds to get ready, then the pet reads or codes along
//! until the time is over, and calls a break. Meanwhile it obeys nothing but
//! the request to end it.

use crate::clock::{format_span, Clock};
use crate::moves::Move;
use crate::voice::{similarity, tidy, Request};
use serde::{Deserialize, Serialize};

/// To put the phone down.
const READY: i64 = 5;
const USUAL: i64 = 25 * 60;
const SHORTEST: i64 = 10;
const LONGEST: i64 = 8 * 3600;
/// Unless the user chose one, it changes from the book to the laptop and back.
const TURNS: i64 = 3 * 60;
/// Over for longer than this, the break needs no bell any more.
const LATE: i64 = 120;

/// What the pet does beside the user.
#[derive(Clone, Copy, Debug, PartialEq, Deserialize, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Work {
    Read,
    Code,
}

#[derive(Clone, Debug, PartialEq, Deserialize, Serialize)]
pub struct Focus {
    starts: i64,
    ends: i64,
    work: Option<Work>,
}

impl Focus {
    pub fn new(secs: i64, work: Option<Work>, now: &Clock) -> Result<Self, String> {
        if !(SHORTEST..=LONGEST).contains(&secs) {
            return Err("I can focus for 10 seconds up to 8 hours".into());
        }
        let starts = now.unix + READY;
        Ok(Self { starts, ends: starts + secs, work })
    }

    pub fn ends(&self) -> i64 {
        self.ends
    }

    pub fn is_ready(&self, now: &Clock) -> bool {
        now.unix >= self.starts
    }

    pub fn is_over(&self, now: &Clock) -> bool {
        now.unix >= self.ends
    }

    pub fn is_long_over(&self, now: &Clock) -> bool {
        now.unix > self.ends + LATE
    }

    /// What to show above the pet.
    pub fn ticker(&self, now: &Clock) -> String {
        if self.is_ready(now) { format!("Focus {}", format_span(self.ends - now.unix)) } else { format!("Focus starts in {}", self.starts - now.unix) }
    }

    /// What the pet does now, once it has begun.
    pub(crate) fn pastime(&self, now: &Clock) -> Option<Move> {
        let turn = if (self.starts + (now.unix - self.starts) / TURNS) % 2 == 0 { Work::Read } else { Work::Code };
        self.is_ready(now).then(|| match self.work.unwrap_or(turn) {
            Work::Read => Move::Book,
            Work::Code => Move::Code,
        })
    }

    /// Said when the time is over.
    pub fn praise(&self) -> String {
        format!("Time's up! You focused for {}. Take a break: stretch, and drink some water", in_words(self.ends - self.starts))
    }

    /// Said when the user ends it before.
    pub fn farewell(&self, now: &Clock) -> String {
        match now.unix - self.starts {
            done if done >= 60 => format!("Focus mode is off. You did {}, well done!", in_words(done)),
            _ => "Focus mode is off".into(),
        }
    }
}

/// "1 hour 30 minutes".
fn in_words(secs: i64) -> String {
    let count = |n: i64, unit: &str| (n > 0).then(|| format!("{n} {unit}{}", if n == 1 { "" } else { "s" }));
    let secs_left = if secs < 600 { secs % 60 } else { 0 };
    [count(secs / 3600, "hour"), count(secs / 60 % 60, "minute"), count(secs_left, "second")].into_iter().flatten().collect::<Vec<_>>().join(" ")
}

/// "start focus mode for 30 minutes", "code with me for half an hour" or "stop focus mode".
pub(crate) fn request(text: &str) -> Option<Request> {
    const NOT: [&str; 6] = ["dont", "never", "not", "cant", "cannot", "mat"];
    const END: [&str; 11] = ["stop", "end", "exit", "cancel", "quit", "close", "finish", "leave", "off", "band", "over"];
    const LONGEST_END: usize = 8;
    let words = split_units(&tidy(text));
    let has = |of: &[&str]| words.iter().any(|w| of.contains(&w.as_str()));
    let focus = (0..words.len()).find(|&i| is_focus(&words[i], words.get(i + 1)));
    if has(&NOT) {
        return None;
    }
    if focus.is_some() && has(&END) {
        return (words.len() <= LONGEST_END).then_some(Request::EndFocus);
    }
    let work = if has(&["code", "coding", "programming"]) {
        Some(Work::Code)
    } else {
        has(&["read", "reading", "book", "books"]).then_some(Work::Read)
    };
    let is_together = has(&["study", "studying", "work", "working"]) || work.is_some();
    if focus.is_none() && !(is_together && (has(&["together"]) || words.windows(2).any(|w| w == ["with", "me"]))) {
        return None;
    }
    // Anything else in it makes it a sentence about something else.
    let is_known = |i: usize, w: &str| Some(i) == focus || KNOWN.contains(&w) || w.parse::<i64>().is_ok() || unit(w).is_some();
    if !words.iter().enumerate().all(|(i, w)| is_known(i, w) || Some(i) == focus.map(|f| f + 1) && similarity(w, "mode") >= 0.5) {
        return None;
    }
    Some(Request::Focus { secs: span(&words).unwrap_or(USUAL), work })
}

/// Whatever else may be said around it.
const KNOWN: &[&str] = &[
    "start", "begin", "turn", "switch", "on", "set", "enter", "go", "into", "put", "the", "a", "an", "my", "mode", "timer", "session", "time",
    "with", "for", "of", "to", "in", "and", "half", "me", "lets", "let", "us", "study", "studying", "read", "reading", "book", "books", "code",
    "coding", "programming", "together", "please", "now", "work", "working", "keep", "want", "i", "next", "along", "some",
    // Hinglish
    "karo", "kar", "do", "ke", "ki", "ka", "liye", "tak", "chalu", "shuru", "lagao",
];

/// Often misheard, but then "mode" follows.
fn is_focus(word: &str, next: Option<&String>) -> bool {
    let fit = similarity(word, "focus");
    fit >= 0.8 || ["focused", "focusing", "focussing"].contains(&word) || fit >= 0.6 && next.is_some_and(|n| similarity(n, "mode") >= 0.75)
}

fn unit(word: &str) -> Option<i64> {
    match word {
        "second" | "seconds" | "sec" | "secs" | "s" => Some(1),
        "minute" | "minutes" | "min" | "mins" | "m" => Some(60),
        "hour" | "hours" | "hr" | "hrs" | "h" | "ghanta" | "ghante" => Some(3600),
        _ => None,
    }
}

/// "30min" to "30 min".
fn split_units(words: &[String]) -> Vec<String> {
    let split = |w: &String| match w.find(|c: char| !c.is_ascii_digit()) {
        Some(at) if at > 0 && unit(&w[at..]).is_some() => vec![w[..at].to_owned(), w[at..].to_owned()],
        _ => vec![w.clone()],
    };
    words.iter().flat_map(split).collect()
}

/// The seconds in "1 hour 30 minutes", "half an hour", "2 and a half hours" or just "45".
fn span(words: &[String]) -> Option<i64> {
    let (mut total, mut count, mut half) = (0, None, false);
    let mut latest = None;
    for word in words {
        if let Ok(n) = word.parse::<i64>() {
            count = Some(n);
        } else if word == "half" {
            half = true;
        } else if let Some(unit) = unit(word) {
            // "an hour" is one, but not "half an hour".
            total += count.take().unwrap_or(i64::from(!half)) * unit + if std::mem::take(&mut half) { unit / 2 } else { 0 };
            latest = Some(unit);
        }
    }
    // "1 hour and a half"
    if let Some(unit) = latest.filter(|_| half) {
        total += unit / 2;
    }
    // Minutes go without saying.
    total += count.unwrap_or(0) * 60;
    (latest.is_some() || count.is_some()).then_some(total)
}
