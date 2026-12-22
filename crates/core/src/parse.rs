//! Turns typed (later: spoken) text such as "tea 10m", "call mom at 5pm",
//! "drink water every hour" or "exam 31 dec" into a planner entry.

use crate::clock::{date_from_days, days_from_date, month_from_name, Clock, DAY};
use crate::planner::{Entry, Kind};

const HELP: &str = "Try: tea 10m, or call mom at 5pm";
const MAX_LABEL: usize = 60;
const MAX_SPAN: i64 = 366 * DAY;

/// A time of day in seconds. `unsure` when it could be morning or evening.
#[derive(Clone, Copy)]
struct Time {
    secs: i64,
    unsure: bool,
}

pub fn parse(text: &str, now: &Clock) -> Result<Entry, String> {
    let words: Vec<&str> = text.split_whitespace().collect();
    let lower: Vec<String> = words
        .iter()
        .map(|w| w.trim_end_matches([',', '.', '!', '?']).to_ascii_lowercase())
        .collect();

    let (mut span, mut time, mut day) = (None, None, None);
    let (mut every, mut daily) = (None, false);
    let mut label: Vec<&str> = Vec::new();
    let mut i = 0;
    while i < words.len() {
        let rest = &lower[i..];
        if every.is_none() && !daily {
            if let Some((secs, used)) = read_every(rest) {
                if secs == DAY {
                    daily = true;
                } else {
                    every = Some(secs);
                }
                i += used;
                continue;
            }
        }
        // "in", "at", "on" only count when a time follows them.
        let lead = usize::from(rest.len() > 1 && ["in", "at", "on", "by", "for"].contains(&rest[0].as_str()));
        let after = &rest[lead..];
        if day.is_none() {
            if let Some((d, used)) = read_day(after, now) {
                day = Some(d);
                i += lead + used;
                continue;
            }
        }
        if span.is_none() {
            if let Some((secs, used)) = read_span(after) {
                span = Some(secs);
                i += lead + used;
                continue;
            }
        }
        if time.is_none() {
            if let Some((t, used)) = read_time(after, lead == 1 && rest[0] != "for") {
                time = Some(t);
                i += lead + used;
                continue;
            }
        }
        label.push(words[i]);
        i += 1;
    }

    let kind = match (span, every, daily, day, time) {
        (Some(s), None, false, None, None) => Kind::Timer { ends: now.unix + check_span(s, 1)? },
        (None, Some(s), false, None, None) => {
            let every = check_span(s, 60)?;
            Kind::Repeat { every, next: now.unix + every }
        }
        (None, None, true, None, Some(t)) => Kind::Daily { next: next_at(t, now) },
        (None, None, true, None, None) => return Err("Every day at what time?".into()),
        (None, None, false, Some(d), Some(t)) => {
            // On a later day "at 5" means the afternoon, "at 9" the morning.
            let evening = t.unsure && (t.secs < 7 * 3600 || (d == now.day() && d * DAY + t.secs <= now.local()));
            let at = d * DAY + t.secs + if evening { DAY / 2 } else { 0 };
            if at <= now.local() {
                return Err("That time has already passed".into());
            }
            Kind::Alarm { at }
        }
        (None, None, false, None, Some(t)) => Kind::Alarm { at: next_at(t, now) },
        (None, None, false, Some(d), None) if d > now.day() => Kind::Countdown { day: d, told: now.day() },
        (None, None, false, Some(_), None) => return Err("Today at what time?".into()),
        _ => return Err(HELP.into()),
    };
    Ok(Entry { label: tidy(&label), kind })
}

fn check_span(secs: i64, least: i64) -> Result<i64, String> {
    if secs < least {
        return Err("That is too short".into());
    }
    if secs > MAX_SPAN {
        return Err("That is too far away".into());
    }
    Ok(secs)
}

/// Drops the words around the label that only gave the command.
fn tidy(words: &[&str]) -> String {
    let filler = |w: &&str, list: &[&str]| list.contains(&w.to_ascii_lowercase().as_str());
    let first = ["set", "start", "add", "a", "an", "the", "timer", "alarm", "reminder", "countdown", "remind", "me", "to", "for", "of"];
    let last = ["timer", "alarm", "for", "to", "at", "in", "on"];
    let mut w = words;
    while w.first().is_some_and(|x| filler(x, &first)) {
        w = &w[1..];
    }
    while w.last().is_some_and(|x| filler(x, &last)) {
        w = &w[..w.len() - 1];
    }
    w.join(" ").chars().filter(|c| !c.is_control()).take(MAX_LABEL).collect()
}

/// The next time the clock shows `t`; if it could be am or pm, the sooner.
fn next_at(t: Time, now: &Clock) -> i64 {
    let step = if t.unsure { DAY / 2 } else { DAY };
    let mut at = now.day() * DAY + t.secs;
    while at <= now.local() {
        at += step;
    }
    at
}

fn unit(word: &str) -> Option<i64> {
    Some(match word {
        "s" | "sec" | "secs" | "second" | "seconds" => 1,
        "m" | "min" | "mins" | "minute" | "minutes" => 60,
        "h" | "hr" | "hrs" | "hour" | "hours" => 3600,
        "d" | "day" | "days" => DAY,
        _ => return None,
    })
}

/// Reads "10m", "1h30m", "10 minutes" or "1 hour and 30 min".
fn read_span(words: &[String]) -> Option<(i64, usize)> {
    let (mut total, mut used) = (0i64, 0);
    while used < words.len() {
        let skip = usize::from(used > 0 && words[used] == "and");
        let Some(word) = words.get(used + skip) else { break };
        let next = words.get(used + skip + 1).map(String::as_str);
        let (secs, n) = match (word.as_str(), next) {
            ("half", Some("an")) if words.get(used + skip + 2).is_some_and(|w| w == "hour") => (1800, 3),
            ("a" | "an", Some(u)) if unit(u).is_some() => (unit(u)?, 2),
            (w, Some(u)) if number(w).is_some() && unit(u).is_some() => (number(w)?.checked_mul(unit(u)?)?, 2),
            (w, _) => match compact_span(w) {
                Some(secs) => (secs, 1),
                None => break,
            },
        };
        total = total.checked_add(secs)?;
        used += skip + n;
    }
    (used > 0).then_some((total, used))
}

fn number(w: &str) -> Option<i64> {
    let small = [
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve",
    ];
    let digits = !w.is_empty() && w.len() <= 7 && w.bytes().all(|b| b.is_ascii_digit());
    if digits {
        return w.parse().ok();
    }
    match w {
        "fifteen" => Some(15),
        "twenty" => Some(20),
        "thirty" => Some(30),
        "forty" => Some(40),
        "fifty" => Some(50),
        _ => small.iter().position(|s| *s == w).map(|n| n as i64),
    }
}

fn compact_span(w: &str) -> Option<i64> {
    let (mut total, mut rest) = (0i64, w);
    while !rest.is_empty() {
        let digits = rest.bytes().take_while(u8::is_ascii_digit).count();
        let n = number(&rest[..digits]).filter(|_| digits > 0)?;
        rest = &rest[digits..];
        let letters = rest.bytes().take_while(u8::is_ascii_alphabetic).count();
        total = total.checked_add(n.checked_mul(unit(&rest[..letters])?)?)?;
        rest = &rest[letters..];
    }
    (!w.is_empty()).then_some(total)
}

/// Reads "every 2 hours", "every hour", "every day", "daily" or "hourly".
fn read_every(words: &[String]) -> Option<(i64, usize)> {
    match words[0].as_str() {
        "daily" => return Some((DAY, 1)),
        "hourly" => return Some((3600, 1)),
        "every" | "each" => {}
        _ => return None,
    }
    let next = words.get(1)?;
    if let Some(secs) = unit(next) {
        return Some((secs, 2));
    }
    read_span(&words[1..]).map(|(secs, used)| (secs, used + 1))
}

/// Reads "17:00", "5:30pm", "5 pm", "noon", or a bare "5" after "at".
fn read_time(words: &[String], after_at: bool) -> Option<(Time, usize)> {
    let word = words.first()?.as_str();
    let sure = |secs| Time { secs, unsure: false };
    match word {
        "noon" => return Some((sure(DAY / 2), 1)),
        "midnight" => return Some((sure(0), 1)),
        _ => {}
    }
    let (clock, mut half, mut used) = match (word.strip_suffix("am"), word.strip_suffix("pm")) {
        (Some(c), _) => (c, Some(0), 1),
        (_, Some(c)) => (c, Some(12), 1),
        _ => (word, None, 1),
    };
    if half.is_none() {
        half = match words.get(1).map(String::as_str) {
            Some("am") => Some(0),
            Some("pm") => Some(12),
            _ => None,
        };
        used += usize::from(half.is_some());
    }
    let (h, m) = match clock.split_once(':') {
        Some((h, m)) if m.len() == 2 => (h, m.parse::<i64>().ok()?),
        Some(_) => return None,
        None if half.is_some() || after_at => (clock, 0),
        None => return None,
    };
    if h.is_empty() || h.len() > 2 || !h.bytes().all(|b| b.is_ascii_digit()) || !(0..60).contains(&m) {
        return None;
    }
    let hour: i64 = h.parse().ok()?;
    let secs = |hour: i64| hour * 3600 + m * 60;
    match half {
        Some(add) if (1..=12).contains(&hour) => Some((sure(secs(hour % 12 + add)), used)),
        Some(_) => None,
        // "06:30" is written like a 24-hour clock; "6:30" could be either.
        None if (1..=11).contains(&hour) && !h.starts_with('0') => Some((Time { secs: secs(hour), unsure: true }, used)),
        None if (0..24).contains(&hour) => Some((sure(secs(hour)), used)),
        None => None,
    }
}

/// Reads "today", "tomorrow", "2027-01-31", "31 dec" or "december 31".
fn read_day(words: &[String], now: &Clock) -> Option<(i64, usize)> {
    let word = words.first()?.as_str();
    match word {
        "today" => return Some((now.day(), 1)),
        "tomorrow" => return Some((now.day() + 1, 1)),
        _ => {}
    }
    let parts: Vec<&str> = word.split('-').collect();
    if let [y, m, d] = parts[..] {
        return days_from_date(number(y)?, number(m)?, number(d)?).map(|d| (d, 1));
    }
    let day_number = |w: &str| {
        let w = ["st", "nd", "rd", "th"].iter().find_map(|s| w.strip_suffix(s)).unwrap_or(w);
        w.parse::<i64>().ok()
    };
    let next = words.get(1)?.as_str();
    let (m, d) = match month_from_name(word) {
        Some(m) => (m, day_number(next)?),
        None => (month_from_name(next)?, day_number(word)?),
    };
    let (year, _, _) = date_from_days(now.day());
    // 29 Feb may be a few years off.
    let day = (year..year + 9).filter_map(|y| days_from_date(y, m, d)).find(|d| *d >= now.day())?;
    Some((day, 2))
}
