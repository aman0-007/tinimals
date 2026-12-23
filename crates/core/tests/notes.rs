//! What the user told the pet to remember, and rules of their own.

use deskpet_core::{Character, Clock, Companion, Deed, Memory, Touch};

/// Saturday 15 June 2024, 10:00.
const NOW: Clock = Clock { unix: 1_718_445_600, offset: 0 };
const APPS: [&str; 3] = ["YouTube", "Maps", "Spotify"];

fn companion() -> Companion {
    let fox = Character::load(include_str!("../../../characters/fox/character.toml"), include_bytes!("../../../characters/fox/sheet.png")).unwrap();
    Companion::new(fox, Memory::default(), 7, &NOW)
}

fn apps() -> Vec<String> {
    APPS.map(str::to_owned).to_vec()
}

fn say(c: &mut Companion, text: &str, now: &Clock) -> Vec<Deed> {
    assert!(c.is_sure(&[text.to_owned()], &apps(), now), "not sure about: {text}");
    c.obey(&[text.to_owned()], &apps(), now)
}

fn tells(c: &mut Companion, text: &str) -> String {
    assert_eq!(say(c, text, &NOW), vec![], "{text}");
    match c.speech(&NOW) {
        Some(deskpet_core::Speech::Say(says)) => says,
        other => panic!("{text}: {other:?}"),
    }
}

fn later(minutes: i64) -> Clock {
    Clock { unix: NOW.unix + minutes * 60, ..NOW }
}

#[test]
fn remembers_facts_and_forgets_them() {
    let mut c = companion();
    assert!(tells(&mut c, "what do you know about me").starts_with("Nothing yet"));
    assert_eq!(tells(&mut c, "remember that my wife is Priya"), "OK, I'll remember: my wife is Priya");
    tells(&mut c, "remember that I am allergic to peanuts");
    tells(&mut c, "remember that my wife is Asha");
    assert_eq!(tells(&mut c, "what do you know about me"), "I am allergic to peanuts\nmy wife is Asha");
    assert_eq!(tells(&mut c, "forget about peanuts"), "OK, forgotten");
    assert_eq!(tells(&mut c, "forget about elephants"), "I don't know anything like that");
    // It survives a restart.
    let memory = serde_json::to_string(&c.memory(&NOW)).unwrap();
    c = Companion::new(c.character().clone(), serde_json::from_str(&memory).unwrap(), 7, &NOW);
    assert_eq!(c.notes().facts(), ["my wife is Asha"]);
    tells(&mut c, "forget everything you know about me");
    assert!(c.notes().describe().is_empty());
}

#[test]
fn never_keeps_secrets() {
    let mut c = companion();
    for secret in ["my ATM pin is 4821", "my email password is tiger", "my card number is 4111 1111 1111 1111", "my UPI is 4821"] {
        assert!(tells(&mut c, &format!("remember that {secret}")).starts_with("Better not"), "{secret}");
    }
    assert!(c.notes().facts().is_empty());
}

#[test]
fn knows_whom_the_user_means() {
    let mut c = companion();
    tells(&mut c, "remember that my best friend is Rahul Verma");
    let chat = |person: &str| Deed::Touch(Touch::OpenChat { person: person.into() });
    assert_eq!(say(&mut c, "open my best friend's chat", &NOW), vec![chat("Rahul Verma")]);
    assert_eq!(say(&mut c, "message my best friend saying hello", &NOW)[0], chat("Rahul Verma"));
    tells(&mut c, "remember that my brother is coming home");
    assert_eq!(c.notes().with_names("call my brother"), "call my brother", "that is not a name");
}

#[test]
fn does_what_the_user_made_up() {
    let mut c = companion();
    for (rule, words, then) in [
        ("when I say movie time open YouTube", "movie time", "open YouTube"),
        ("when I say good night then turn off the flashlight and lock the phone", "Good night!", "turn off the flashlight and lock the phone"),
        ("whenever I say work mode, open Maps", "work mode", "open Maps"),
        ("when I say feed the cat then tell Asha the cat is fed", "feed the cat", "tell Asha the cat is fed"),
    ] {
        tells(&mut c, rule);
        assert_eq!(say(&mut c, words, &NOW), vec![Deed::Do(then.into())], "{rule}");
    }
    // Neither in circles, nor in place of a yes.
    tells(&mut c, "when I say hop hop open Maps");
    assert_eq!(say(&mut c, "hop hop", &NOW), vec![Deed::Do("open Maps".into())]);
    assert_eq!(c.obey(&["hop hop".into()], &apps(), &NOW), vec![]);
    let count = c.notes().describe().len();
    c.obey(&["when I say yes open YouTube".into()], &apps(), &NOW);
    c.obey(&["when I say stop open YouTube".into()], &apps(), &NOW);
    assert_eq!(c.notes().describe().len(), count);
    c.notes().remove(0);
    assert_eq!(c.notes().describe().len(), count - 1);
}

#[test]
fn acts_when_something_happens() {
    let mut c = companion();
    assert_eq!(tells(&mut c, "when the battery is below 20 percent turn off the flashlight"), "OK! battery at 20% \u{2192} turn off the flashlight");
    tells(&mut c, "when I start charging open Spotify");
    tells(&mut c, "when I reach home play music");
    c.set_battery(25, false, &NOW);
    assert!(c.advance(0.1, &NOW, true).due.is_empty());
    c.set_battery(20, false, &NOW);
    c.set_battery(19, false, &NOW);
    assert!(c.advance(0.1, &NOW, false).due.is_empty(), "nobody sees it");
    assert_eq!(c.advance(0.1, &later(1), true).due, ["turn off the flashlight"]);
    assert!(c.advance(0.1, &later(1), true).due.is_empty(), "once is enough");
    c.set_battery(19, true, &later(2));
    c.join_wifi(&later(2));
    assert_eq!(c.advance(0.1, &later(2), true).due, ["open Spotify", "play music"]);
    c.join_wifi(&later(3));
    assert!(c.advance(0.1, &later(90), true).due.is_empty(), "long over");
}

#[test]
fn keeps_to_the_time_of_day() {
    let mut c = companion();
    assert_eq!(tells(&mut c, "every morning at 8 tell me about my day"), "OK! every day at 08:00 \u{2192} tell me about my day");
    assert_eq!(tells(&mut c, "every day at 10:30 am open Maps"), "OK! every day at 10:30 \u{2192} open Maps");
    assert_eq!(tells(&mut c, "every night at eleven turn off the flashlight"), "OK! every day at 23:00 \u{2192} turn off the flashlight");
    assert!(c.advance(0.1, &NOW, true).due.is_empty(), "eight is over for today");
    assert!(c.next_wake(&later(29), true).as_secs() <= 60);
    assert_eq!(tells(&mut companion(), "every day at 08:00 brief me"), "OK! every day at 08:00 \u{2192} brief me");
    // The phone was locked until ten to eleven.
    assert!(c.advance(0.1, &later(31), false).due.is_empty());
    assert_eq!(c.advance(0.1, &later(50), true).due, ["open Maps"]);
    assert!(c.advance(0.1, &later(51), true).due.is_empty());
    assert_eq!(c.advance(0.1, &later(24 * 60 - 60), true).due, ["tell me about my day"], "09:00 the next day");
    // Still a reminder, not a rule.
    let rules = c.notes().describe().len();
    c.obey(&["remind me to take vitamins every day at 9 am".into()], &apps(), &NOW);
    assert_eq!((c.notes().describe().len(), c.planner.entries().len()), (rules, 1));
}

#[test]
fn learns_what_is_usual() {
    let mut c = companion();
    assert!(tells(&mut c, "do my usual").contains("don't know yet"));
    for day in 0..2 {
        say(&mut c, "open Spotify", &later(day * 24 * 60));
        say(&mut c, "scroll down", &later(day * 24 * 60));
    }
    let now = later(2 * 24 * 60);
    assert_eq!(say(&mut c, "do my usual", &now), vec![Deed::Ask("Shall I do this: open spotify?".into())]);
    assert_eq!(say(&mut c, "yes", &now), vec![Deed::OpenApp(2)]);
    assert_eq!(say(&mut c, "do that again", &now), vec![Deed::Do("open spotify".into())]);
    let evening = later(2 * 24 * 60 + 9 * 60);
    assert_eq!(say(&mut c, "do my usual", &evening), vec![], "not at this time");
}

#[test]
fn passes_on_what_needs_the_phone() {
    let mut c = companion();
    for (text, deed) in [
        ("good morning", Deed::Brief),
        ("what does my day look like", Deed::Brief),
        ("what's on my calendar tomorrow", Deed::Agenda { tomorrow: true }),
        ("do I have any meetings today", Deed::Agenda { tomorrow: false }),
        ("look at this", Deed::LookAt(String::new())),
        ("look through the camera: is this ripe", Deed::LookAt("is this ripe".into())),
        ("look up who won the match", Deed::LookUp("who won the match".into())),
    ] {
        assert_eq!(say(&mut c, text, &NOW), vec![deed], "{text}");
    }
    say(&mut c, "remind me to call the bank at 5 pm", &NOW);
    say(&mut c, "remind me to pack at 5 pm tomorrow", &NOW);
    c.set_battery(22, false, &NOW);
    let briefing = c.briefing(&NOW);
    assert!(briefing.starts_with("Good morning! It's 10:00, 15 Jun\nBattery is only at 22%\n") && briefing.ends_with("call the bank 17:00 today"), "{briefing}");
}
