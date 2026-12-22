//! Time as the planner sees it, and small calendar helpers.

pub const DAY: i64 = 86_400;
const MONTHS: [&str; 12] =
    ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

/// The current moment. `offset` is what turns UTC into local time right now.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Clock {
    pub unix: i64,
    pub offset: i64,
}

impl Clock {
    /// Seconds since 1970 as read off a wall clock here. Alarms use this, so
    /// they ring at the right wall time across daylight saving changes.
    pub fn local(&self) -> i64 {
        self.unix + self.offset
    }
    pub fn day(&self) -> i64 {
        self.local().div_euclid(DAY)
    }
    pub fn hour(&self) -> u32 {
        (self.local().rem_euclid(DAY) / 3600) as u32
    }
}

/// Days since 1970-01-01, or None if the date does not exist.
pub(crate) fn days_from_date(y: i64, m: i64, d: i64) -> Option<i64> {
    if !(1970..=9999).contains(&y) || !(1..=12).contains(&m) || !(1..=31).contains(&d) {
        return None;
    }
    let shifted = if m <= 2 { y - 1 } else { y };
    let era = shifted.div_euclid(400);
    let yoe = shifted.rem_euclid(400);
    let doy = (153 * ((m + 9) % 12) + 2) / 5 + d - 1;
    let days = era * 146_097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719_468;
    (date_from_days(days) == (y, m, d)).then_some(days)
}

/// (year, month, day) for days since 1970-01-01.
pub(crate) fn date_from_days(days: i64) -> (i64, i64, i64) {
    let z = days + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    (yoe + era * 400 + i64::from(m <= 2), m, d)
}

pub(crate) fn month_from_name(word: &str) -> Option<i64> {
    let word = word.to_ascii_lowercase();
    let full = [
        "january", "february", "march", "april", "may", "june", "july", "august", "september",
        "october", "november", "december",
    ];
    full.iter()
        .position(|m| word == *m || word == m[..3] || (*m == "september" && word == "sept"))
        .map(|i| i as i64 + 1)
}

/// "31 Dec"
pub fn format_date(day: i64) -> String {
    let (_, m, d) = date_from_days(day);
    format!("{d} {}", MONTHS[m as usize - 1])
}

/// "17:05" for a local time in seconds.
pub fn format_time(local: i64) -> String {
    let s = local.rem_euclid(DAY);
    format!("{:02}:{:02}", s / 3600, s / 60 % 60)
}

/// "9:32" or "1:02:05", for countdowns.
pub fn format_span(secs: i64) -> String {
    let s = secs.max(0);
    if s >= 3600 {
        format!("{}:{:02}:{:02}", s / 3600, s / 60 % 60, s % 60)
    } else {
        format!("{}:{:02}", s / 60, s % 60)
    }
}
