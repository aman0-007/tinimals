use deskpet_core::{format_span, parse, Activity, Clock, Diary, Event, Kind, Phase, Planner, DAY};

/// Tuesday 22 Dec 2026, 15:00 local, in India (+5:30).
const NOW: Clock = Clock { unix: 1_797_931_800, offset: 19_800 };

fn later(secs: i64) -> Clock {
    Clock { unix: NOW.unix + secs, ..NOW }
}

fn said(text: &str) -> String {
    parse(text, &NOW).map_or_else(|e| format!("error: {e}"), |e| e.describe(&NOW))
}

#[test]
fn understands_what_people_type() {
    assert_eq!(NOW.hour(), 15);
    for (text, want) in [
        ("tea 10m", "tea in 10:00"),
        ("10m", "Timer in 10:00"),
        ("set a timer for 10 minutes", "Timer in 10:00"),
        ("timer 1h30m pizza", "pizza in 1:30:00"),
        ("1 hour and 5 min Laundry", "Laundry in 1:05:00"),
        ("stretch in half an hour", "stretch in 30:00"),
        ("Remind me to call Mom in ten minutes", "call Mom in 10:00"),
        ("call mom at 5", "call mom 17:00 today"),
        ("call mom at 5pm", "call mom 17:00 today"),
        ("call mom at 5 pm", "call mom 17:00 today"),
        ("meeting at 9:30 am", "meeting 09:30 tomorrow"),
        ("wake up 06:30", "wake up 06:30 tomorrow"),
        ("standup at 14:00", "standup 14:00 tomorrow"),
        ("lunch at noon", "lunch 12:00 tomorrow"),
        ("gym tomorrow at 7", "gym 07:00 tomorrow"),
        ("tomorrow at 5 dentist", "dentist 17:00 tomorrow"),
        ("report today at 6", "report 18:00 today"),
        ("drink water every hour", "drink water every 1h"),
        ("every 90 minutes stand up", "stand up every 90m"),
        ("hourly stretch", "stretch every 1h"),
        ("vitamins every day at 9am", "vitamins 09:00 daily"),
        ("daily 21:00 journal", "journal 21:00 daily"),
        ("exam 31 dec", "exam in 9 days"),
        ("exam on December 23rd", "exam tomorrow"),
        ("trip 2027-01-05", "trip in 14 days"),
        ("birthday 1 jan at 9am", "birthday 09:00 1 Jan"),
        ("buy 2 eggs in 5 min", "buy 2 eggs in 5:00"),
        ("work on report in 1h", "work on report in 1:00:00"),
    ] {
        assert_eq!(said(text), want, "{text:?}");
    }
}

#[test]
fn refuses_nonsense_politely() {
    for text in [
        "", "   ", "hello", "timer", "every day water", "today", "0m", "every 10s blink", "at 25:00", "13pm",
        "tea 99999999999999m", "9999999d", "31 feb party", "2026-13-40", "today at 09:00", "10m 5pm", "\u{1f98a}\u{1f98a} \u{e9}m",
        "2020-01-01 past",
    ] {
        assert!(said(text).starts_with("error: "), "{text:?} gave {:?}", said(text));
    }
}

#[test]
fn timer_rings_once_and_ticks_down() {
    let mut p = Planner::default();
    p.add(parse("tea 10m", &NOW).unwrap(), &NOW).unwrap();
    assert_eq!(p.ticker(&later(1)).as_deref(), Some("9:59"));
    assert_eq!(p.next_due(&NOW), Some(600));
    assert!(p.poll(&later(599)).is_empty());
    assert_eq!(p.poll(&later(600)), [Event::Ring("tea!".into())]);
    assert!(p.poll(&later(601)).is_empty() && p.entries().is_empty() && p.ticker(&later(601)).is_none());
}

#[test]
fn reports_what_was_missed_while_off() {
    let mut p = Planner::default();
    for t in ["tea 10m", "call mom at 5pm", "water every hour", "pills every day at 6pm"] {
        p.add(parse(t, &NOW).unwrap(), &NOW).unwrap();
    }
    let events = p.poll(&later(2 * DAY));
    let text: Vec<_> = events.iter().map(|e| format!("{e:?}")).collect();
    assert_eq!(text.len(), 3, "{text:?}");
    assert!(text[0].contains("Missed at 15:10: tea") && text[1].contains("Missed at 17:00: call mom"));
    assert_eq!(p.entries().len(), 2);
    assert!(p.next_due(&later(2 * DAY)).unwrap() > 0);
}

#[test]
fn alarms_follow_the_wall_clock_across_dst() {
    let mut p = Planner::default();
    p.add(parse("up 06:30", &NOW).unwrap(), &NOW).unwrap();
    // Clocks go back an hour overnight, so the alarm comes an hour later.
    let shifted = |secs| Clock { unix: NOW.unix + secs, offset: NOW.offset - 3600 };
    let due = 15 * 3600 + 1800;
    assert!(p.poll(&shifted(due)).is_empty());
    assert_eq!(p.poll(&shifted(due + 3600)).len(), 1);
}

#[test]
fn countdown_is_mentioned_daily_and_ends() {
    let mut p = Planner::default();
    p.add(parse("exam 25 dec", &NOW).unwrap(), &NOW).unwrap();
    assert!(p.poll(&later(3600)).is_empty());
    let nine = |days: i64| later(days * DAY - 6 * 3600);
    assert_eq!(p.poll(&nine(1)), [Event::Say("exam: 2 days to go".into())]);
    assert!(p.poll(&later(DAY)).is_empty());
    assert_eq!(p.poll(&nine(2)), [Event::Say("exam: tomorrow!".into())]);
    assert_eq!(p.poll(&nine(3)), [Event::Ring("Today: exam!".into())]);
    assert!(p.entries().is_empty());
}

#[test]
fn pomodoro_cycles_with_a_long_break() {
    let mut p = Planner::default();
    p.start_pomodoro(&NOW);
    assert_eq!(p.ticker(&NOW).as_deref(), Some("Focus 25:00"));
    let (mut t, mut breaks) = (0, vec![]);
    for _ in 0..8 {
        t += p.next_due(&later(t)).unwrap();
        assert_eq!(p.poll(&later(t)).len(), 1);
        if p.phase() == Some(Phase::Break) {
            breaks.push(p.next_due(&later(t)).unwrap() / 60);
        }
    }
    assert_eq!(breaks, [5, 5, 5, 15]);
    // Suspended for hours: the session just ends.
    assert!(p.poll(&later(t + 9 * 3600)).is_empty() && p.phase().is_none());
}

#[test]
fn survives_saving_and_limits_entries() {
    #[derive(serde::Serialize, serde::Deserialize)]
    struct File {
        planner: Planner,
        diary: Diary,
    }
    let mut p = Planner::default();
    p.toggle_stopwatch(&NOW);
    p.start_pomodoro(&NOW);
    for t in ["tea 10m", "a at 5pm", "b every hour", "c every day at 9am", "d 31 dec"] {
        p.add(parse(t, &NOW).unwrap(), &NOW).unwrap();
    }
    let mut diary = Diary::default();
    diary.log(&NOW, Activity::Play, 5.0);
    let text = toml::to_string(&File { planner: p.clone(), diary }).unwrap();
    let back: File = toml::from_str(&text).unwrap();
    assert_eq!(back.planner.entries(), p.entries());
    assert!(back.planner.stopwatch_running() && back.planner.phase().is_some());
    assert_eq!(back.diary.slot(30), Some(Activity::Play));
    assert!((0..60).any(|_| p.add_timer(60, &NOW).is_err()));
    assert!(matches!(p.remove(0).unwrap().kind, Kind::Timer { .. }) && p.remove(999).is_none());
}

#[test]
fn diary_keeps_the_main_activity_and_starts_fresh_each_day() {
    let mut d = Diary::default();
    assert!(d.log(&NOW, Activity::Rest, 10.0));
    assert!(!d.log(&later(60), Activity::Sleep, 60.0));
    assert_eq!((d.slot(29), d.slot(30)), (None, Some(Activity::Sleep)));
    d.pets = 3;
    d.log(&later(DAY), Activity::Active, 1.0);
    assert_eq!((d.pets, d.slot(30)), (0, Some(Activity::Active)));
    assert_eq!(format_span(-5), "0:00");
}
