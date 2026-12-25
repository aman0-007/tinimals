//! Focus mode, from the first word to the break.

use deskpet_core::{understand, Character, Clock, Companion, Memory, Move, Rect, Request, Speech, State, Work, World};

const NOW: Clock = Clock { unix: 1_797_931_800, offset: 19_800 };

fn companion() -> Companion {
    let fox = Character::load(include_str!("../../../characters/fox/character.toml"), include_bytes!("../../../characters/fox/sheet.png"));
    let mut c = Companion::new(fox.unwrap(), Memory::default(), 7, &NOW);
    c.set_screen(World::new(vec![Rect::new(0.0, 80.0, 1080.0, 2200.0)]), 5.0);
    c
}

fn later(secs: i64) -> Clock {
    Clock { unix: NOW.unix + secs, ..NOW }
}

fn say(c: &mut Companion, text: &str, now: &Clock) {
    c.obey(&[text.to_owned()], &[], now);
}

fn bubble(c: &Companion, now: &Clock) -> String {
    match c.speech(now) {
        Some(Speech::Say(text) | Speech::Ticker(text)) => text,
        other => format!("{other:?}"),
    }
}

#[test]
fn understands_how_long_and_what_with() {
    for (text, secs, work) in [
        ("start focus mode", 1500, None),
        ("start the focus mode for 30 minutes", 1800, None),
        ("start focus mode with forty five minutes", 2700, None),
        ("focus mode for 90 seconds", 90, None),
        ("hey fox, start focus mode for one hour thirty minutes", 5400, None),
        ("focus for one hour and 30 minutes please", 5400, None),
        ("turn on focus mode for half an hour", 1800, None),
        ("start focus mode for an hour", 3600, None),
        ("focus for two and a half hours", 9000, None),
        ("start a 20 minute focus session", 1200, None),
        ("start focus mode for 30min", 1800, None),
        ("start locus mode for 10 minutes", 600, None),
        ("let's focus for 40", 2400, None),
        ("code with me for 10 minutes", 600, Some(Work::Code)),
        ("start focus mode for 10 minutes and read a book", 600, Some(Work::Read)),
        ("study with me for one hour", 3600, None),
        ("das minute ke liye focus mode chalu karo", 600, None),
        ("फोकस मोड चालू करो", 1500, None),
    ] {
        let english = deskpet_core::in_english(text).unwrap_or(text.to_owned());
        assert_eq!(understand(&english, &[], &NOW), Some(Request::Focus { secs, work }), "{text}");
    }
    for text in ["stop focus mode", "stop the focus mode", "hey fox stop focus mode", "end focus", "turn off focus mode", "exit focus mode please", "stop focus mod", "focus mode band karo"] {
        let english = deskpet_core::in_english(text).unwrap_or(text.to_owned());
        assert_eq!(understand(&english, &[], &NOW), Some(Request::EndFocus), "{text}");
    }
    for text in ["I can't focus today", "focus on the camera", "don't stop focus mode", "read a book", "the work is over", "type start focus mode"] {
        assert!(!matches!(understand(text, &[], &NOW), Some(Request::Focus { .. } | Request::EndFocus)), "{text}");
    }
}

#[test]
fn counts_down_then_works_along_and_calls_a_break() {
    let c = &mut companion();
    say(c, "start focus mode for 10 minutes", &NOW);
    assert_eq!(bubble(c, &NOW), "Focus starts in 5");
    assert_eq!(bubble(c, &later(4)), "Focus starts in 1");
    assert_eq!(bubble(c, &later(5)), "Focus 10:00");
    let mut seen = Vec::new();
    for i in 0..6040 {
        let news = c.advance(0.1, &later(i / 10), true);
        assert!(news.ring.is_none());
        let state = c.pet.state();
        if i > 60 && !seen.contains(&state) {
            seen.push(state);
        }
    }
    assert!(seen.contains(&State::Do(Move::Book)) && seen.contains(&State::Do(Move::Code)) && seen.len() == 2, "{seen:?}");
    let ring = c.advance(0.1, &later(605), true).ring.unwrap();
    assert!(ring.aloud && !ring.alarm);
    assert!(ring.text.contains("You focused for 10 minutes. Take a break"), "{}", ring.text);
    assert!(c.planner.focus().is_none() && !c.ignores(&["open camera".into()], &later(605)));
}

#[test]
fn listens_only_to_the_end_of_it() {
    let c = &mut companion();
    let ignores = |c: &Companion, text: &str, at: i64| c.ignores(&[text.to_owned()], &later(at));
    assert!(!ignores(c, "open camera", 0));
    say(c, "code with me for 30 minutes", &NOW);
    // There are five seconds to think again.
    assert!(!ignores(c, "stop", 2) && ignores(c, "open camera", 2));
    for text in ["open camera", "stop", "yes", "stop the timer", "hey fox", "what time is it", "start focus mode", "flip a coin"] {
        assert!(ignores(c, text, 60), "{text}");
    }
    assert!(!ignores(c, "stop focus mode", 60) && !ignores(c, "hey fox stop the focus mode please", 60));
    // One of several versions is enough.
    assert!(!c.ignores(&["stop hocus pocus".into(), "stop focus mode".into()], &later(60)));
    c.advance(0.1, &later(725), true);
    say(c, "stop focus mode", &later(725));
    assert_eq!(bubble(c, &later(725)), "Focus mode is off. You did 12 minutes, well done!");
    assert!(!ignores(c, "open camera", 726));
    say(c, "stop focus mode", &later(740));
    assert_eq!(bubble(c, &later(740)), "Focus mode is not on");
}

#[test]
fn is_sensible_about_the_rest() {
    let c = &mut companion();
    say(c, "start focus mode for 2 seconds", &NOW);
    assert!(bubble(c, &NOW).starts_with("I can focus for"));
    say(c, "start pomodoro", &NOW);
    say(c, "start focus mode for 5 minutes", &NOW);
    assert!(c.planner.phase().is_none(), "one of them at a time");
    // It goes on after the app was closed.
    let memory = serde_json::to_string(&c.memory(&NOW)).unwrap();
    assert_eq!(serde_json::from_str::<deskpet_core::Memory>(&memory).unwrap().planner.focus(), c.planner.focus());
    // Still asleep when it ended, long ago.
    assert!(c.advance(0.1, &later(4000), true).ring.is_none() && c.planner.focus().is_none());
}
