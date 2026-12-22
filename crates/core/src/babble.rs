//! The pet's voice: a chirp for every letter, half small animal, half robot.

use std::f32::consts::{PI, TAU};

pub const BABBLE_RATE: u32 = 22_050;
/// Longer sentences trail off instead of chattering on.
const MOST_LETTERS: usize = 32;
const CHIRP: f32 = 0.062;
const GAP: f32 = 0.045;
const LAST: f32 = 0.16;
const BASE: f32 = 560.0;
/// Notes that sound well together in any order, in semitones.
const NOTES: [f32; 6] = [0.0, 2.0, 4.0, 7.0, 9.0, 12.0];

/// Mono samples at `BABBLE_RATE`. `height` of 1 is the usual pitch, and 2 an
/// octave higher. The same words always sound the same.
pub fn babble(text: &str, height: f32) -> Vec<i16> {
    let mut out = Vec::new();
    let mut letters = text.chars().filter(|c| c.is_alphanumeric()).count().min(MOST_LETTERS);
    for c in text.trim().chars() {
        if letters == 0 {
            break;
        }
        if !c.is_alphanumeric() {
            out.resize(out.len() + (GAP * BABBLE_RATE as f32) as usize, 0);
            continue;
        }
        letters -= 1;
        let note = NOTES[c.to_ascii_lowercase() as usize % NOTES.len()];
        let pitch = BASE * height * 2f32.powf(note / 12.0);
        if letters == 0 {
            // Up for a question or a cheer, down otherwise.
            let bend = if text.trim_end().ends_with(['!', '?']) { 0.7 } else { -0.25 };
            chirp(&mut out, pitch, bend, LAST);
        } else {
            chirp(&mut out, pitch, 0.0, CHIRP);
        }
    }
    out
}

fn chirp(out: &mut Vec<i16>, pitch: f32, bend: f32, secs: f32) {
    let count = (secs * BABBLE_RATE as f32) as usize;
    let mut turn = 0.0f32;
    for i in 0..count {
        let t = i as f32 / count as f32;
        // A quick rise and fall makes a yip out of a beep.
        turn += pitch * (1.0 + 0.22 * (PI * t).sin() + bend * t) / BABBLE_RATE as f32;
        let tone = (TAU * turn).sin() + 0.35 * (2.0 * TAU * turn).sin() + 0.18 * (3.0 * TAU * turn).sin();
        let robot = 0.8 + 0.2 * (TAU * 75.0 * i as f32 / BABBLE_RATE as f32).sin();
        let loudness = (t * 8.0).min(1.0) * (1.0 - t).powf(0.7);
        out.push((tone * robot * loudness * 0.4 * f32::from(i16::MAX)) as i16);
    }
}
