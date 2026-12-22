//! Reads one sentence per line and prints what the pet would do.
//! Handy for trying out the output of a speech model.

use deskpet_core::{understand, Clock};
use std::io::BufRead;

fn main() {
    let apps = ["Camera", "Instagram", "Maps", "WhatsApp", "YouTube"].map(String::from);
    let now = Clock { unix: 1_797_931_800, offset: 19_800 };
    for line in std::io::stdin().lock().lines().map_while(Result::ok) {
        println!("{line} => {:?}", understand(&line, &apps, &now));
    }
}
