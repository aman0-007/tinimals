//! What the user told the pet to remember: facts about them, rules of their
//! own such as "when I say movie time, open YouTube", and what they usually
//! ask for at this time of the day.

use crate::voice::{norm, spoken_words, tidy, understand_all, Request, VERBS};
use crate::{parse, Clock, Kind, DAY};
use serde::{Deserialize, Serialize};

const MOST_FACTS: usize = 60;
const MOST_RULES: usize = 40;
const MOST_HABITS: usize = 60;
/// A day has eight parts of three hours each.
const PARTS: usize = 8;
/// On so many days it has to be the same before it counts as usual.
const USUAL: u8 = 2;
/// Something for eight o'clock may still happen until so many minutes later,
/// as it waits for the user to pick up the phone.
const LATE: u32 = 180;
/// So long, in seconds, whatever happened while the phone was locked matters.
const FRESH: i64 = 3600;
/// The same words do not set off the same rule again within so many seconds.
const ONCE: i64 = 5;

#[derive(Clone, Debug, PartialEq, Deserialize, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum When {
    Said(String),
    /// Battery at or below so many percent.
    Battery(u8),
    Charging,
    /// The phone joined a Wi-Fi.
    Wifi,
    /// Minutes after midnight.
    Daily(u32),
}

#[derive(Clone, Debug, PartialEq, Deserialize, Serialize)]
pub struct Rule {
    pub when: When,
    /// A request in the user's words.
    pub then: String,
    /// The day it was last carried out, for `Daily`.
    #[serde(default)]
    last: i64,
}

impl Rule {
    pub fn describe(&self) -> String {
        let when = match &self.when {
            When::Said(words) => format!("\"{words}\""),
            When::Battery(percent) => format!("battery at {percent}%"),
            When::Charging => "charging".into(),
            When::Wifi => "joining a Wi-Fi".into(),
            When::Daily(at) => format!("every day at {:02}:{:02}", at / 60, at % 60),
        };
        format!("{when} \u{2192} {}", self.then)
    }
}

/// Something to put into, or take out of, the notebook.
#[derive(Clone, Debug, PartialEq)]
pub enum Note {
    Fact(String),
    Rule(Rule),
    Forget(String),
    ForgetAll,
    /// Say what it knows.
    Recall,
}

#[derive(Clone, Debug, Default, PartialEq, Deserialize, Serialize)]
struct Habit {
    text: String,
    /// On how many days it was asked for in each part of the day.
    days: [u8; PARTS],
    last: (i64, usize),
}

#[derive(Clone, Debug, Default, PartialEq, Deserialize, Serialize)]
#[serde(default)]
pub struct Notebook {
    facts: Vec<String>,
    rules: Vec<Rule>,
    habits: Vec<Habit>,
    /// What rules ask for that was not carried out yet, and since when.
    #[serde(skip)]
    due: Vec<(String, i64)>,
    #[serde(skip)]
    spoken: Option<(String, i64)>,
}

fn key(text: &str) -> String {
    text.split_whitespace().map(norm).filter(|w| !w.is_empty()).collect::<Vec<_>>().join(" ")
}

/// "8", "8:30 am", "eight thirty" at the beginning, as minutes, and how many
/// words that took. `half` is the part of the day if it was named before.
fn time_of_day(raw: &[&str], half: Option<&str>) -> Option<(u32, usize)> {
    (1..=raw.len().min(5)).rev().find_map(|n| {
        let mut said = tidy(&raw[..n].join(" ")).join(" ").replace(" oclock", "").replace(" o clock", "");
        for (words, short) in [(" in the morning", "am"), (" in the evening", "pm"), (" in the afternoon", "pm"), (" at night", "pm")] {
            said = said.replace(words, &format!(" {short}"));
        }
        let is_whole = said.ends_with("am") || said.ends_with("pm");
        if let Some(half) = half.filter(|_| !is_whole) {
            said = format!("{said} {half}");
        }
        // As reminders do it.
        let noon = Clock { unix: 20_000 * DAY, offset: 0 };
        let entry = parse(&format!("x every day at {said}"), &noon).ok()?;
        match entry.kind {
            Kind::Daily { next } if entry.label == "x" => Some(((next.rem_euclid(DAY) / 60) as u32, n)),
            _ => None,
        }
    })
}

/// "when I say movie time, dim the screen and open YouTube", "when the battery
/// is below 20 percent turn on ...", "every morning at 8 tell me about my day".
fn rule(raw: &[&str], apps: &[String], now: &Clock) -> Option<Rule> {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let is = |i: usize, of: &[&str]| words.get(i).is_some_and(|w| of.contains(&w.as_str()));
    let after = |from: usize, ways: &[&str]| {
        let fits = ways.iter().filter(|way| words[from..].iter().map(String::as_str).take(way.split(' ').count()).eq(way.split(' ')));
        fits.map(|way| from + way.split(' ').count()).max()
    };
    let does = |from: usize| understand_all(&raw[from..].join(" "), apps, now).filter(|all| !matches!(all[..], [Request::Answer(_)]));
    let make = |when: When, from: usize| {
        let from = (from..raw.len()).find(|&i| !is(i, &["then", "please", "you", "should", "also", "just"]))?;
        Some(Rule { when, then: raw[from..].join(" "), last: 0 })
    };
    if is(0, &["every", "everyday"]) {
        let at = after(0, &["every day at", "everyday at", "every morning at", "every evening at", "every night at", "every afternoon at"])?;
        let half = if is(1, &["morning"]) { Some("am") } else if is(1, &["evening", "night", "afternoon"]) { Some("pm") } else { None };
        let (minutes, taken) = time_of_day(&raw[at..], half)?;
        let rule = make(When::Daily(minutes), at + taken)?;
        // "every day at nine take vitamins" is a reminder.
        let is_request = understand_all(&rule.then, apps, now).is_some_and(|all| !all.iter().any(|r| matches!(r, Request::Remember(_))));
        return is_request.then_some(rule);
    }
    if !is(0, &["when", "whenever", "if"]) {
        return None;
    }
    if let Some(from) = after(1, &["i say", "i tell you", "i say to you"]) {
        let comma = (from..raw.len() - 1).find(|&i| raw[i].ends_with(',')).map(|i| i + 1);
        let then = (from + 1..raw.len()).find(|&i| is(i, &["then"]));
        let verb = || (from + 1..raw.len()).find(|&i| (VERBS.contains(&words[i].as_str()) || is(i, &["do", "brief"])) && does(i).is_some());
        let split = comma.or(then).or_else(verb)?;
        let phrase = key(&raw[from..split].join(" "));
        let is_taken = ["yes", "no", "stop", "cancel", "send", "ok"].contains(&phrase.as_str()) || matches!(understand_all(&phrase, &[], now).as_deref(), Some([Request::Answer(_) | Request::Stop]));
        let rule = make(When::Said(phrase.clone()), split)?;
        return (phrase.len() > 2 && !is_taken && key(&rule.then) != phrase).then_some(rule);
    }
    if let Some(mut at) = after(1, &["battery", "the battery", "my battery", "phone battery", "my phone battery"]) {
        if let Some(low) = after(at, &["is low", "gets low"]) {
            return make(When::Battery(20), low);
        }
        while is(at, &["is", "gets", "goes", "drops", "falls", "reaches", "comes", "below", "under", "at", "to", "less", "than", "level", "down"]) {
            at += 1;
        }
        let percent = tidy(raw.get(at)?).first()?.parse().ok().filter(|p| (1..100).contains(p))?;
        at += 1 + usize::from(is(at + 1, &["percent"]));
        return make(When::Battery(percent), at);
    }
    let charging = [
        "i charge my phone", "i charge the phone", "i start charging", "i am charging", "the phone is charging", "my phone is charging", "phone is charging",
        "it is charging", "i plug in the charger", "i plug in my phone", "i plug it in", "i connect the charger", "the charger is connected", "charger is connected", "charging starts",
    ];
    if let Some(from) = after(1, &charging) {
        return make(When::Charging, from);
    }
    let wifi = [
        "i reach home", "i get home", "i come home", "i am home", "im home", "i am at home", "i arrive home", "i arrive at home", "i reach my home", "i connect to wifi",
        "i connect to the wifi", "wifi connects", "the wifi connects", "wifi is connected", "the wifi is connected", "i join a wifi", "the phone joins a wifi",
    ];
    after(1, &wifi).and_then(|from| make(When::Wifi, from))
}

/// What there is to note down in a sentence.
pub fn note(text: &str, apps: &[String], now: &Clock) -> Option<Note> {
    let raw = spoken_words(text);
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let rest = |start: &str| {
        let count = start.split(' ').count();
        let fits = words.len() > count && words.iter().map(String::as_str).take(count).eq(start.split(' '));
        fits.then(|| raw[count..].join(" "))
    };
    let said = words.join(" ");
    if ["what do you know about me", "what do you remember", "what do you remember about me", "tell me what you know about me", "what did i tell you to remember", "what are my rules"].contains(&said.as_str()) {
        return Some(Note::Recall);
    }
    if ["forget everything about me", "forget everything you know about me", "forget everything you know", "forget all about me"].contains(&said.as_str()) {
        return Some(Note::ForgetAll);
    }
    if let Some(fact) = ["remember that", "keep in mind that", "note that", "always remember that"].iter().find_map(|s| rest(s)) {
        return Some(Note::Fact(fact));
    }
    if words.first().is_some_and(|w| w == "remember") && words.get(1).is_some_and(|w| ["my", "i", "im"].contains(&w.as_str())) {
        return Some(Note::Fact(raw[1..].join(" ")));
    }
    if let Some(about) = ["forget that", "forget about"].iter().find_map(|s| rest(s)) {
        return Some(Note::Forget(about));
    }
    rule(&raw, apps, now).map(Note::Rule)
}

/// Nothing that opens a door or an account is kept.
fn is_secret(fact: &str) -> bool {
    let words: Vec<String> = fact.split_whitespace().map(norm).collect();
    let has = |of: &[&str]| words.iter().any(|w| of.contains(&w.as_str()));
    let digits = fact.chars().filter(char::is_ascii_digit).count();
    has(&["pin", "password", "passcode", "otp", "cvv", "passwords", "upi", "aadhaar", "aadhar"]) || has(&["card", "account"]) && digits >= 4 || digits >= 12
}

/// Whom "my wife" means, from "my wife is Priya".
fn relative(fact: &str) -> Option<(String, String)> {
    const THEM: [&str; 28] = [
        "mom", "mother", "mum", "dad", "father", "wife", "husband", "brother", "sister", "son", "daughter", "boss", "manager", "friend", "best friend", "girlfriend", "boyfriend",
        "uncle", "aunt", "grandmother", "grandfather", "grandma", "grandpa", "cousin", "doctor", "teacher", "neighbour", "roommate",
    ];
    let raw: Vec<&str> = fact.split_whitespace().collect();
    let verb = raw.iter().position(|w| norm(w) == "is")?;
    let mut name: Vec<&str> = raw[verb + 1..].to_vec();
    if name.first().is_some_and(|w| norm(w) == "called") {
        name.remove(0);
    }
    let who = key(&raw[..verb].join(" ")).strip_prefix("my ")?.trim_end_matches("s name").trim_end_matches(" name").to_owned();
    let is_named = (1..=2).contains(&name.len()) && name.iter().all(|w| w.chars().next().is_some_and(char::is_uppercase));
    (is_named && THEM.contains(&who.as_str())).then(|| (who, name.join(" ").trim_end_matches('.').to_owned()))
}

impl Notebook {
    /// Notes it down, and returns what to say about that.
    pub fn take(&mut self, note: Note, now: &Clock) -> String {
        match note {
            Note::Fact(fact) if is_secret(&fact) => return "Better not. I never keep PINs, passwords or card numbers".into(),
            Note::Fact(fact) => {
                // "My wife is ..." replaces what was known about her.
                let subject = |f: &str| key(f).split_once(" is ").map(|(s, _)| s.to_owned()).filter(|s| s.starts_with("my "));
                self.facts.retain(|old| key(old) != key(&fact) && (subject(old).is_none() || subject(old) != subject(&fact)));
                push(&mut self.facts, fact.clone(), MOST_FACTS);
                return format!("OK, I'll remember: {fact}");
            }
            Note::Rule(mut rule) => {
                let minutes = now.local().rem_euclid(DAY) / 60;
                // Not today any more, if that time is over.
                rule.last = if matches!(rule.when, When::Daily(at) if i64::from(at) > minutes) { now.day() - 1 } else { now.day() };
                self.rules.retain(|old| old.when != rule.when || !matches!(old.when, When::Said(_)));
                let words = rule.describe();
                push(&mut self.rules, rule, MOST_RULES);
                return format!("OK! {words}");
            }
            Note::Forget(about) => {
                let about: Vec<String> = tidy(&about).into_iter().filter(|w| !["my", "the", "that", "i", "is"].contains(&w.as_str())).collect();
                let count = self.facts.len() + self.rules.len();
                let fits = |text: &str| !about.is_empty() && { let words = tidy(text); about.iter().all(|w| words.contains(w)) };
                self.facts.retain(|f| !fits(f));
                self.rules.retain(|r| !fits(&r.describe()));
                return if self.facts.len() + self.rules.len() < count { "OK, forgotten" } else { "I don't know anything like that" }.into();
            }
            Note::ForgetAll => *self = Self::default(),
            Note::Recall => {
                let all = self.describe();
                return if all.is_empty() { "Nothing yet. Say \"remember that my wife is Priya\"".into() } else { all.join("\n") };
            }
        }
        "OK, I forgot everything".into()
    }

    pub fn facts(&self) -> &[String] {
        &self.facts
    }

    /// Facts first, then rules.
    pub fn describe(&self) -> Vec<String> {
        self.facts.iter().cloned().chain(self.rules.iter().map(Rule::describe)).collect()
    }

    /// Forgets one line of `describe`.
    pub fn remove(&mut self, index: usize) {
        if index < self.facts.len() {
            self.facts.remove(index);
        } else if index - self.facts.len() < self.rules.len() {
            self.rules.remove(index - self.facts.len());
        }
    }

    /// `text` with names in place of "my wife" and the like.
    pub fn with_names(&self, text: &str) -> String {
        let mut words: Vec<String> = text.split_whitespace().map(str::to_owned).collect();
        if words.first().is_some_and(|w| ["remember", "forget", "keep", "note", "always", "when", "whenever", "if"].contains(&norm(w).as_str())) {
            return text.to_owned();
        }
        for (who, name) in self.facts.iter().filter_map(|f| relative(f)) {
            let who: Vec<&str> = std::iter::once("my").chain(who.split(' ')).collect();
            // "my wife's chat"
            let is_who = |word: &str, wanted: &str| norm(word) == wanted || norm(word) == format!("{wanted}s") && word.contains(['\'', '\u{2019}']);
            for at in 0..(words.len() + 1).saturating_sub(who.len()) {
                if words.len() >= at + who.len() && words[at..at + who.len()].iter().zip(&who).all(|(word, wanted)| is_who(word, wanted)) {
                    let whose = if norm(&words[at + who.len() - 1]).len() > who[who.len() - 1].len() { "'s" } else { "" };
                    words.splice(at..at + who.len(), [format!("{name}{whose}")]);
                }
            }
        }
        words.join(" ")
    }

    /// What one of `texts` stands for by a rule of the user's.
    pub fn stands_for(&self, texts: &[String], now: &Clock) -> Option<&Rule> {
        let texts: Vec<String> = texts.iter().map(|t| tidy(t).join(" ")).collect();
        let is_said = |rule: &&Rule| matches!(&rule.when, When::Said(words) if texts.contains(&tidy(words).join(" ")));
        let is_echo = |rule: &&Rule| self.spoken.as_ref().is_some_and(|(then, at)| *then == rule.then && now.unix - at < ONCE);
        self.rules.iter().find(is_said).filter(|rule| !is_echo(rule))
    }

    /// Like `stands_for`, to do it now.
    pub fn follow(&mut self, texts: &[String], now: &Clock) -> Option<String> {
        let then = self.stands_for(texts, now)?.then.clone();
        self.spoken = Some((then.clone(), now.unix));
        Some(then)
    }

    pub fn on_battery(&mut self, before: u8, percent: u8, now: &Clock) {
        self.fire(now, |when| matches!(when, When::Battery(at) if percent <= *at && before > *at));
    }

    pub fn on_charging(&mut self, now: &Clock) {
        self.fire(now, |when| *when == When::Charging);
    }

    pub fn on_wifi(&mut self, now: &Clock) {
        self.fire(now, |when| *when == When::Wifi);
    }

    fn fire(&mut self, now: &Clock, is_it: impl Fn(&When) -> bool) {
        let all = self.rules.iter().filter(|r| is_it(&r.when)).map(|r| (r.then.clone(), now.unix));
        self.due.extend(all);
    }

    /// What to do now that the user can see it.
    pub fn take_due(&mut self, now: &Clock) -> Vec<String> {
        let (minutes, day) = ((now.local().rem_euclid(DAY) / 60) as u32, now.day());
        for rule in &mut self.rules {
            let When::Daily(at) = rule.when else { continue };
            if rule.last < day && minutes >= at {
                rule.last = day;
                if minutes < at + LATE {
                    self.due.push((rule.then.clone(), now.unix));
                }
            }
        }
        let due = std::mem::take(&mut self.due);
        due.into_iter().filter(|(_, at)| now.unix - at < FRESH).map(|(then, _)| then).collect()
    }

    /// Seconds until a rule may be due.
    pub fn next_due(&self, now: &Clock) -> Option<u64> {
        if !self.due.is_empty() {
            return Some(0);
        }
        let second = now.local().rem_euclid(DAY);
        let waits = self.rules.iter().filter_map(|rule| match rule.when {
            When::Daily(at) if rule.last < now.day() => Some((i64::from(at) * 60 - second).max(0) as u64),
            _ => None,
        });
        waits.min()
    }

    /// Learns that the user wants `text` at this time.
    pub fn count(&mut self, text: &str, now: &Clock) {
        let part = now.hour() as usize * PARTS / 24;
        let text = tidy(text).join(" ");
        let at = self.habits.iter().position(|h| h.text == text);
        let mut habit = at.map_or_else(|| Habit { text, ..Habit::default() }, |at| self.habits.remove(at));
        if habit.last != (now.day(), part) {
            habit.last = (now.day(), part);
            habit.days[part] = habit.days[part].saturating_add(1);
        }
        // The one that was not asked for the longest goes first.
        push(&mut self.habits, habit, MOST_HABITS);
    }

    pub fn usual(&self, now: &Clock) -> Option<&str> {
        let part = now.hour() as usize * PARTS / 24;
        self.habits.iter().filter(|h| h.days[part] >= USUAL).max_by_key(|h| h.days[part]).map(|h| h.text.as_str())
    }
}

fn push<T>(all: &mut Vec<T>, one: T, most: usize) {
    if all.len() >= most {
        all.remove(0);
    }
    all.push(one);
}
