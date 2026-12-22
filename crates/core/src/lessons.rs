//! What the user has taught the pet: words it keeps mishearing, and what they
//! mean.

use crate::hindi::romanize;
use crate::voice::norm;
use serde::{Deserialize, Serialize};

const MOST: usize = 100;

#[derive(Clone, Debug, Default, PartialEq, Deserialize, Serialize)]
#[serde(transparent)]
pub struct Lessons(Vec<(String, String)>);

fn key(text: &str) -> Vec<String> {
    text.split_whitespace().map(|w| norm(&romanize(w))).filter(|w| !w.is_empty()).collect()
}

impl Lessons {
    /// Returns false if there is nothing to learn from it.
    pub fn teach(&mut self, heard: &str, meant: &str) -> bool {
        let (heard, meant) = (key(heard).join(" "), meant.trim());
        // A yes or no must never be turned around, nor become something else.
        let is_answer = |w: &str| ["yes", "yeah", "yep", "no", "nope", "confirm", "cancel", "haan", "nahi"].contains(&w);
        if heard.len() < 3 || meant.is_empty() || heard == key(meant).join(" ") || is_answer(&heard) || is_answer(&key(meant).join(" ")) {
            return false;
        }
        self.0.retain(|(h, _)| *h != heard);
        if self.0.len() >= MOST {
            self.0.remove(0);
        }
        self.0.push((heard, meant.to_owned()));
        true
    }

    pub fn forget(&mut self, index: usize) {
        if index < self.0.len() {
            self.0.remove(index);
        }
    }

    pub fn describe(&self) -> Vec<String> {
        self.0.iter().map(|(heard, meant)| format!("{heard} \u{2192} {meant}")).collect()
    }

    /// `text` with everything known to be misheard put right. Long ones go first.
    pub fn apply(&self, text: &str) -> String {
        let mut words: Vec<String> = text.split_whitespace().map(str::to_owned).collect();
        let mut lessons: Vec<(Vec<String>, &String)> = self.0.iter().map(|(h, m)| (key(h), m)).collect();
        lessons.sort_by_key(|(heard, _)| std::cmp::Reverse(heard.len()));
        for (heard, meant) in lessons {
            let mut at = 0;
            while at + heard.len() <= words.len() {
                if words[at..at + heard.len()].iter().zip(&heard).all(|(w, h)| norm(&romanize(w)) == *h) {
                    words.splice(at..at + heard.len(), [meant.clone()]);
                }
                at += 1;
            }
        }
        words.join(" ")
    }
}
