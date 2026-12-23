//! Small games played by voice: rock, paper, scissors, and guessing a number.
//! Also the answers of the crystal ball, and choosing for the user.

use crate::voice::{similarity, tidy};

/// How long it waits for the next word, in seconds.
const PATIENCE: i64 = 25;
const HANDS: [(&str, &[&str]); 3] = [
    ("rock", &["rock", "rocks", "stone", "patthar", "pathar", "fist"]),
    ("paper", &["paper", "papers", "kagaz", "kagaj"]),
    ("scissors", &["scissors", "scissor", "caesars", "kainchi", "kenchi"]),
];

/// A cell of toys.png, see `toys` in tools/make_animals.py.
pub(crate) mod toy {
    pub const TUMBLING: [u8; 4] = [6, 7, 8, 9];
    pub const HANDS: u8 = 10;
    pub const ORB: [u8; 2] = [13, 14];
}

pub(crate) const FORTUNES: [&str; 12] = [
    "Yes, for sure!",
    "All signs say yes",
    "Looks good to me",
    "Very likely",
    "Yes, but not today",
    "Hmm, ask me again later",
    "It's in your own hands",
    "The mist is too thick",
    "Better not",
    "I doubt it",
    "No way!",
    "My tail says no",
];

#[derive(Clone, Debug, PartialEq)]
enum Game {
    Hands { won: u32, lost: u32 },
    Number { secret: u32, tries: u32 },
}

/// What comes of a word of the user's.
#[derive(Debug, PartialEq)]
pub(crate) struct Turn {
    pub says: String,
    /// What the pet shows, as a cell of toys.png.
    pub shows: Option<u8>,
    pub user_won: bool,
    pub is_over: bool,
}

/// The game that is on, which waits for the user until `until`.
#[derive(Clone, Debug, PartialEq)]
pub(crate) struct Play {
    game: Game,
    until: i64,
}

impl Play {
    pub fn hands(now: i64) -> (Self, &'static str) {
        (Self { game: Game::Hands { won: 0, lost: 0 }, until: now + PATIENCE }, "Rock, paper or scissors? Say yours!")
    }

    pub fn number(roll: f32, now: i64) -> (Self, &'static str) {
        let secret = 1 + (roll * 100.0).min(99.0) as u32;
        (Self { game: Game::Number { secret, tries: 0 }, until: now + 2 * PATIENCE }, "I have a number from 1 to 100. Guess it!")
    }

    pub fn is_over(&self, now: i64) -> bool {
        now > self.until
    }

    /// Whether `text` is a move in this game.
    pub fn takes(&self, text: &str) -> bool {
        match self.game {
            Game::Hands { .. } => hand(text).is_some(),
            Game::Number { .. } => number(text).is_some() || gives_up(text),
        }
    }

    /// `roll`, from 0 to 1, decides what the pet shows.
    pub fn take(&mut self, text: &str, roll: f32, now: i64) -> Option<Turn> {
        self.until = now + PATIENCE;
        let turn = |says, shows, user_won, is_over| Some(Turn { says, shows, user_won, is_over });
        match &mut self.game {
            Game::Hands { won, lost } => {
                let theirs = hand(text)?;
                let mine = (roll * 3.0).min(2.0) as usize;
                let shows = Some(toy::HANDS + mine as u8);
                let name = HANDS[mine].0;
                // Each beats the one before it.
                let result = match (3 + theirs - mine) % 3 {
                    0 => return turn(format!("{name} too! Once more?"), shows, false, false),
                    1 => {
                        *won += 1;
                        "you win!"
                    }
                    _ => {
                        *lost += 1;
                        "I win!"
                    }
                };
                turn(format!("I have {name}, {result} You {won}, me {lost}. Again?"), shows, result == "you win!", false)
            }
            Game::Number { secret, .. } if gives_up(text) => turn(format!("It was {secret}!"), None, false, true),
            Game::Number { secret, tries } => {
                let guess = number(text)?;
                *tries += 1;
                self.until = now + 2 * PATIENCE;
                match guess.cmp(secret) {
                    std::cmp::Ordering::Less => turn(format!("Higher than {guess}!"), None, false, false),
                    std::cmp::Ordering::Greater => turn(format!("Lower than {guess}!"), None, false, false),
                    std::cmp::Ordering::Equal if *tries == 1 => turn(format!("Yes, {secret}! At the first try!"), None, true, true),
                    std::cmp::Ordering::Equal => turn(format!("Yes, {secret}! You needed {tries} tries"), None, true, true),
                }
            }
        }
    }
}

fn hand(text: &str) -> Option<usize> {
    let words = tidy(text);
    // A longer sentence is about something else.
    let is = |names: &[&str]| words.iter().any(|w| names.iter().any(|n| similarity(w, n) >= 0.8));
    let mut fits = HANDS.iter().enumerate().filter(|(_, (_, names))| words.len() <= 4 && is(names)).map(|(i, _)| i);
    let first = fits.next()?;
    fits.next().is_none().then_some(first)
}

fn number(text: &str) -> Option<u32> {
    let words = tidy(text);
    let fillers = ["is", "it", "the", "number", "maybe", "try", "guess", "my", "i", "say", "no", "then", "and"];
    let mut found = None;
    for word in words.iter().filter(|w| !fillers.contains(&w.as_str())) {
        found = match (word.parse().ok(), found) {
            (Some(n), None) => Some(n),
            _ => return None,
        };
    }
    found
}

fn gives_up(text: &str) -> bool {
    ["i give up", "give up", "tell me", "tell me the number", "what is it", "what was it"].contains(&tidy(text).join(" ").as_str())
}

/// What to choose from, as in "choose between tea and coffee" or "tea or coffee".
pub(crate) fn choices(raw: &[&str]) -> Option<Vec<String>> {
    let words: Vec<String> = raw.iter().map(|w| w.to_lowercase()).collect();
    let starts: [&[&str]; 9] = [
        &["choose", "between"], &["pick", "between"], &["decide", "between"], &["choose"], &["decide"],
        &["should", "i", "have"], &["should", "i", "take"], &["what", "is", "better"], &["pick"],
    ];
    let start = starts.iter().find(|s| words.len() > s.len() && words.iter().zip(**s).all(|(w, s)| w == s))?;
    let rest = raw[start.len()..].join(" ").replace(", ", " or ").trim_end_matches(['.', '?', '!']).to_owned();
    let has_or = rest.contains(" or ");
    if !has_or && start.last() != Some(&"between") {
        return None;
    }
    let joint = if has_or { " or " } else { " and " };
    let all: Vec<String> = rest.split(joint).map(|c| c.trim_start_matches("or ").trim().to_owned()).filter(|c| !c.is_empty()).collect();
    (all.len() > 1).then_some(all)
}

/// "pick a number between 1 and 10", or from 1 to 6 without more.
pub(crate) fn range(words: &[String]) -> Option<(u32, u32)> {
    let is_asked = ["pick", "choose", "give", "tell", "say", "random"].contains(&words[0].as_str()) && words.iter().any(|w| w == "number");
    let mut numbers = words.iter().filter_map(|w| w.parse().ok());
    match (numbers.next(), numbers.next()) {
        _ if !is_asked => None,
        (Some(a), Some(b)) if a < b => Some((a, b)),
        (None, None) => Some((1, 100)),
        _ => None,
    }
}
