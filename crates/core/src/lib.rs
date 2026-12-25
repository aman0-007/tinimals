//! Everything about the pet that does not depend on an operating system.
//! A platform app feeds in time, pointer input and screen areas, and draws
//! the frame this crate picks at the position it computes.

mod character;
mod clock;
mod companion;
mod diary;
mod focus;
mod games;
mod guest;
mod hindi;
mod home;
mod launch;
mod lessons;
mod mood;
mod moves;
mod notes;
mod parse;
mod pet;
mod phrasing;
mod planner;
mod since;
mod route;
mod season;
mod sky;
mod toss;
mod touch;
mod voice;
mod wardrobe;
mod water;
mod world;

pub use character::{Animation, Character, Frame};
pub use clock::{format_date, format_span, format_time, Clock, DAY};
pub use companion::{Companion, Deed, Memory, News, Ring, Speech};
pub use diary::{Activity, Diary, SLOTS};
pub use focus::{Focus, Work};
pub use hindi::in_english;
pub use launch::{Launch, Music, Page};
pub use lessons::Lessons;
pub use mood::{Feeling, Mood};
pub use moves::{Motion, Move};
pub use notes::{Note, Notebook, Rule, When};
pub use parse::parse;
pub use home::Decor;
pub use route::{Route, Turn, Vehicle};
pub use pet::{Bed, Pet, Power, State};
pub use planner::{Entry, Event, Kind, Phase, Planner};
pub use season::{Festival, Season};
pub use sky::{Scene, Weather};
pub use toss::Coin;
pub use touch::{choose, Edit, Far, Key, Touch, Toward};
pub use voice::{guess, is_clear, understand, understand_all, understand_any, Request};
pub use wardrobe::{outfit, sweater, Outfit};
pub use world::{Rect, World};
