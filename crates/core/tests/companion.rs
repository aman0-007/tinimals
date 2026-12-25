use deskpet_core::{sweater, Festival, Season, Music, Scene, Touch, Weather, Character, Clock, Companion, DAY, Deed, Memory, Move, Outfit, Rect, Speech, State, World, outfit, parse};

/// Tuesday 22 Dec 2026, 15:00 local, in India (+5:30).
const NOW: Clock = Clock { unix: 1_797_931_800, offset: 19_800 };

fn later(secs: i64) -> Clock {
    Clock { unix: NOW.unix + secs, ..NOW }
}

fn fox() -> Character {
    Character::load(
        include_str!("../../../characters/fox/character.toml"),
        include_bytes!("../../../characters/fox/sheet.png"),
    )
    .unwrap()
}

/// A Galaxy A23 screen between its status and navigation bars.
fn phone() -> World {
    World::new(vec![Rect::new(0.0, 80.0, 1080.0, 2200.0)])
}

fn companion() -> Companion {
    let mut c = Companion::new(fox(), Memory::default(), 7, &NOW);
    c.set_screen(phone(), 5.0);
    c.pet.set_edge_peek(true);
    c
}

/// Runs in real time steps, from second `from` to second `to`.
fn run(c: &mut Companion, from: i64, to: i64) {
    for i in 0..(to - from) * 10 {
        c.advance(0.1, &later(from + i / 10), true);
    }
}

fn drop_at(c: &mut Companion, x: f32, y: f32) {
    c.pet.grab(c.pet.x, c.pet.y);
    c.pet.drag_to(x, y);
    c.release(0.0, 0.0);
}

#[test]
fn starts_on_the_ground_and_remembers_its_place() {
    let mut c = companion();
    assert_eq!((c.pet.x, c.pet.y), (864.0, 2280.0));
    c.pet.set_paused(true);
    drop_at(&mut c, 300.0, 900.0);
    run(&mut c, 0, 5);
    let json = serde_json::to_string(&c.memory(&later(5))).unwrap();
    let mut back = Companion::new(fox(), serde_json::from_str(&json).unwrap(), 7, &later(6));
    // Saving before the screen is known must not lose the place.
    assert_eq!(back.memory(&later(6)).x, Some(300.0));
    back.set_screen(phone(), 5.0);
    assert_eq!((back.pet.x, back.pet.y), (300.0, 2280.0));
}

#[test]
fn peeks_from_both_sides_until_poked() {
    for (x, side, left) in [(20.0, 0.0, false), (1070.0, 1080.0, true)] {
        let mut c = companion();
        drop_at(&mut c, x, 900.0);
        run(&mut c, 0, 300);
        assert_eq!((c.pet.state(), c.pet.x, c.pet.y), (State::Peek, side, 900.0));
        assert_eq!(c.pet.facing_left, left);
        // Survives a restart and a size change.
        let mut back = Companion::new(fox(), c.memory(&later(300)), 7, &later(300));
        back.set_screen(phone(), 7.0);
        assert_eq!((back.pet.state(), back.pet.x, back.pet.y), (State::Peek, side, 900.0));
        back.pet.set_paused(true);
        back.poke();
        run(&mut back, 300, 310);
        assert!(back.pet.x >= back.pet.w / 2.0 && back.pet.x <= 1080.0 - back.pet.w / 2.0);
        assert_eq!(back.pet.y, 2280.0);
    }
}

#[test]
fn dropped_elsewhere_or_thrown_it_does_not_peek() {
    let mut c = companion();
    drop_at(&mut c, 200.0, 900.0);
    assert_eq!(c.pet.state(), State::Fall);
    c.pet.grab(c.pet.x, c.pet.y);
    c.pet.drag_to(20.0, 900.0);
    // Held for a moment; anything quicker is a stroke that rolls it over.
    c.advance(0.5, &NOW, true);
    c.release(-3000.0, 0.0);
    assert_eq!(c.pet.state(), State::Fall);
}

#[test]
fn an_alarm_rings_until_tapped_and_can_snooze() {
    let mut c = companion();
    c.planner.add(parse("tea 1m", &NOW).unwrap(), &NOW).unwrap();
    run(&mut c, 0, 2);
    assert_eq!(c.speech(&later(2)), Some(Speech::Ticker("0:58".into())));
    let news = c.advance(0.1, &later(60), true);
    let ring = news.ring.unwrap();
    assert!(ring.alarm && ring.text == "tea!" && news.save);
    assert!(c.advance(0.1, &later(61), true).ring.is_none());
    assert_eq!(c.speech(&later(61)), Some(Speech::Say("tea!".into())));
    c.snooze(&later(61)).unwrap();
    assert!(c.ringing().is_none());
    assert_eq!(c.planner.entries()[0].describe(&later(61)), "tea in 5:00");
    assert_eq!(c.advance(0.1, &later(361), true).ring.unwrap().text, "tea!");
    c.poke();
    assert!(c.ringing().is_none() && c.speech(&later(362)).is_none());
}

#[test]
fn repeating_reminders_only_nudge_and_work_while_hidden() {
    let mut c = companion();
    for text in ["water every hour", "exam 31 dec"] {
        c.planner.add(parse(text, &NOW).unwrap(), &NOW).unwrap();
    }
    assert_eq!(c.next_wake(&NOW, false).as_secs(), 3600);
    let ring = c.advance(0.0, &later(3600), false).ring.unwrap();
    assert!(!ring.alarm && ring.text == "water!");
    c.dismiss();
    let news = c.advance(0.0, &later(18 * 3600), false);
    assert_eq!(news.unseen, ["exam: 8 days to go"]);
}

#[test]
fn rings_that_overlap_are_shown_together() {
    let mut c = companion();
    for text in ["tea every 1m", "eggs 1m", "rice 2m"] {
        c.planner.add(parse(text, &NOW).unwrap(), &NOW).unwrap();
    }
    let ring = c.advance(0.1, &later(60), true).ring.unwrap();
    assert!(ring.alarm && ring.text.lines().count() == 2);
    let ring = c.advance(0.1, &later(120), true).ring.unwrap();
    assert_eq!(ring.text.lines().count(), 4);
}

#[test]
fn reacts_to_the_battery() {
    let mut c = companion();
    c.pet.set_paused(true);
    c.set_battery(60, false, &NOW);
    assert!(c.speech(&NOW).is_none());
    c.set_battery(60, true, &NOW);
    assert_eq!((c.pet.state(), c.speech(&NOW)), (State::Eat, Some(Speech::Say("Yum, power!".into()))));
    c.set_battery(100, true, &NOW);
    assert_eq!(c.speech(&NOW), Some(Speech::Say("All full! You can unplug".into())));
    assert_ne!(c.pet.state(), State::Eat);
    c.set_battery(15, false, &NOW);
    assert_eq!(c.speech(&NOW), Some(Speech::Say("Only 15% battery left...".into())));
    let mut tired = 0;
    for i in 0..6000 {
        c.advance(0.1, &later(i / 10), true);
        tired += usize::from(c.pet.state() == State::Tired);
    }
    assert!(tired > 500, "tired for {} s of 600", tired / 10);
    c.set_battery(14, false, &NOW);
    assert!(c.speech(&NOW).is_none(), "says it once, not at every percent");
}

#[test]
fn sleeps_while_the_screen_is_off() {
    let mut c = companion();
    c.pet.mood.energy = 0.1;
    c.advance(0.1, &NOW, true);
    let news = c.advance(4.0 * 3600.0, &later(4 * 3600), true);
    assert!(news.save && c.pet.mood.energy > 0.9);
    assert_eq!(c.diary().slot(33), Some(deskpet_core::Activity::Sleep));
    // Years away, or a clock that went backwards, are no problem.
    c.advance(0.1, &later(4000 * DAY), true);
    c.advance(0.1, &NOW, true);
}

#[test]
fn naps_through_focus_time() {
    let mut c = companion();
    c.toggle_pomodoro(&NOW);
    run(&mut c, 0, 120);
    assert_eq!(c.pet.state(), State::Sleep);
    let ring = c.advance(0.1, &later(1500), true).ring.unwrap();
    assert!(!ring.alarm && ring.text.starts_with("Break time!"));
}

#[test]
fn a_coin_flies_lands_and_is_fair() {
    let (mut heads, mut c) = (0, companion());
    c.pet.set_paused(true);
    for round in 0..400 {
        let start = round * 10;
        c.flip_coin();
        let (mut highest, mut last) = (0f32, None);
        for i in 0..100 {
            c.advance(0.05, &later(start + i / 20), true);
            let Some(coin) = c.coin() else { break };
            assert!(coin.height >= 0.0 && coin.sprite < 7);
            highest = highest.max(coin.height);
            if let Some(Speech::Say(text)) = c.speech(&later(start)) {
                assert_eq!(text, if coin.sprite == 0 { "Heads!" } else { "Tails!" });
                last = Some(coin.sprite);
            }
        }
        assert!(highest > 40.0 && c.coin().is_none());
        assert!(last == Some(0) || last == Some(6));
        heads += usize::from(last == Some(0));
    }
    assert!((160..240).contains(&heads), "{heads} heads of 400");
}

#[test]
fn wears_a_lamp_while_the_flashlight_is_on() {
    let mut c = companion();
    assert_eq!(c.lamp(), 0);
    c.set_flashlight(true);
    let mut seen = std::collections::BTreeSet::new();
    for i in 0..100 {
        seen.insert(c.lamp());
        c.advance(0.1, &later(i / 10), true);
        assert!(c.next_wake(&later(i / 10), true).as_millis() <= 450);
    }
    assert_eq!(seen.into_iter().collect::<Vec<_>>(), [1, 2, 3]);
    c.set_flashlight(false);
    assert_eq!(c.lamp(), 0);
}

#[test]
fn listens_then_obeys() {
    let mut c = companion();
    let apps = ["Camera".to_string(), "WhatsApp".to_string()];
    c.listen(Some(String::new()));
    assert_eq!((c.pet.state(), c.speech(&NOW)), (State::Watch, None));
    assert_eq!((sign(&c), c.wears_headset()), (None, true));
    c.listen(Some("open what".into()));
    assert_eq!(c.speech(&NOW), Some(Speech::Say("open what...".into())));
    assert_eq!(c.obey(&["open whats app".to_string()], &apps, &NOW), vec![Deed::OpenApp(1)]);
    assert_eq!(c.speech(&NOW), Some(Speech::Say("Opening WhatsApp!".into())));
    assert_eq!(c.obey(&["flashlight".to_string()], &apps, &NOW), vec![Deed::Flashlight(true)]);
    c.set_flashlight(true);
    assert_eq!(c.obey(&["flashlight".to_string()], &apps, &NOW), vec![Deed::Flashlight(false)]);
    assert_eq!(c.obey(&["timer ten minutes".to_string()], &apps, &NOW), vec![]);
    assert_eq!(c.planner.entries().len(), 1);
    assert_eq!(c.obey(&["bla bla".to_string()], &apps, &NOW), vec![]);
}

#[test]
fn time_spent_resting_does_not_count_for_the_coin_or_lamp() {
    let mut c = companion();
    c.flip_coin();
    c.set_flashlight(true);
    c.advance(5.0, &later(5), true);
    assert_eq!(c.lamp(), 1);
    c.advance(0.3, &later(5), true);
    assert!(c.coin().unwrap().height > 20.0);
}

#[test]
fn poses_with_a_camera_for_a_photo() {
    let mut c = companion();
    assert_eq!(c.obey(&["click a selfie".to_string()], &[], &NOW), vec![Deed::TakePhoto { selfie: true }]);
    c.aim();
    c.say("3");
    c.advance(1.0, &later(1), true);
    assert_eq!(c.pet.state(), State::Aim);
    c.snap();
    assert_eq!(c.pet.state(), State::Snap);
    let (x, y) = (c.pet.x, c.pet.y);
    c.advance(0.7, &later(2), true);
    c.advance(5.0, &later(7), true);
    assert_eq!((c.pet.state(), c.pet.x, c.pet.y), (State::Snap, x, y));
}

/// Every animal can do everything the fox can.
#[test]
fn all_animals_have_every_animation() {
    let load = |id: &str| {
        let folder = format!("{}/../../characters/{id}", env!("CARGO_MANIFEST_DIR"));
        let toml = std::fs::read_to_string(format!("{folder}/character.toml")).unwrap();
        (Character::load(&toml, &std::fs::read(format!("{folder}/sheet.png")).unwrap()).unwrap(), toml)
    };
    let (fox, toml) = load("fox");
    let names: Vec<&str> = toml.lines().filter_map(|l| l.strip_prefix("[animations.")?.strip_suffix(']')).collect();
    assert_eq!(names.len(), 65);
    for id in ["panda", "lion", "stormy", "ember", "rusty", "gizmo", "tocky", "pockets", "benny", "clover"] {
        let (animal, toml) = load(id);
        assert_eq!((animal.width, animal.height), (fox.width, fox.height));
        for name in names.iter().filter(|n| !["trick3", "trick4"].contains(n)) {
            assert!(toml.contains(&format!("[animations.{name}]")), "{id} cannot {name}");
            for &cell in &animal.animation(name).frames {
                assert!(animal.frames[cell].rgba.iter().any(|&b| b > 0), "{id}: {name} is empty");
                assert!(fox.frames.iter().all(|f| f.rgba != animal.frames[cell].rgba), "{id}: {name} is still a fox");
            }
        }
    }
}

#[test]
fn becomes_another_animal_and_keeps_everything() {
    let mut c = companion();
    assert_eq!(c.obey(&["timer ten minutes".to_string()], &[], &NOW), vec![]);
    let (x, bottom, w) = (c.pet.x, c.pet.y, c.pet.w);
    c.set_character(fox());
    assert_eq!((c.pet.x, c.pet.y, c.pet.w), (x, bottom, w));
    assert_eq!((c.pet.state(), c.planner.entries().len()), (State::Happy, 1));
    c.advance(0.5, &later(1), true);
}

#[test]
fn a_session_goes_on_until_it_is_stopped() {
    let mut c = companion();
    assert_eq!(c.obey(&["start listening".to_string()], &[], &NOW), vec![Deed::Session(true)]);
    c.set_session(true);
    assert_eq!((c.speech(&NOW), sign(&c)), (None, None));
    assert_eq!(c.obey(&["scroll down and go back".to_string()], &[], &NOW).len(), 2);
    c.obey(&["bla bla".to_string()], &[], &NOW);
    assert_eq!(c.speech(&NOW), Some(Speech::Say("I heard \"bla bla\"".into())));
    for i in 0..400 {
        c.advance(0.1, &later(i / 10), true);
    }
    assert_eq!((c.speech(&NOW), sign(&c)), (None, None));
    assert_ne!(c.pet.state(), State::Watch, "lives its own life meanwhile");
    c.listen(Some("open".into()));
    c.advance(0.1, &later(41), true);
    assert_eq!(c.pet.state(), State::Watch, "but looks up when somebody talks");
    assert_eq!(c.obey(&["stop listening".to_string()], &[], &NOW), vec![Deed::Session(false)]);
}

#[test]
fn does_the_move_it_is_asked_for() {
    for (text, wanted) in [
        ("roll over", Move::Roll),
        ("hey foxy, do your trick", Move::Signature),
        ("please dance", Move::Dance),
        ("eat something", Move::Snack),
        ("chase your tail", Move::Trick1),
        ("say hi", Move::Wave),
    ] {
        let mut c = companion();
        assert_eq!(c.obey(&[text.to_string()], &[], &NOW), vec![]);
        assert_eq!(c.pet.state(), State::Do(wanted), "{text}");
    }
    let mut c = companion();
    c.obey(&["scroll down".to_string()], &[], &NOW);
    assert_eq!(c.pet.state(), State::Happy, "other requests are no moves");
}

#[test]
fn tells_once_when_the_special_move_begins() {
    let mut c = companion();
    c.perform(Move::Signature);
    let begins = (0..40).filter(|_| c.advance(0.02, &NOW, true).signature).count();
    assert_eq!(begins, 1);
}

#[test]
fn waves_only_when_it_is_free() {
    let mut c = companion();
    c.toggle_sleep();
    c.greet();
    assert_eq!(c.pet.state(), State::Sleep);
    c.set_session(true);
    c.greet();
    assert_eq!(c.pet.state(), State::Watch);
}

#[test]
fn dresses_for_the_season() {
    let at = |days: i64, hour: i64| Clock { unix: days * 86_400 + hour * 3600 - 19_800, offset: 19_800 };
    // 22 December 2026 is day 20809.
    let xmas = 20_809;
    assert_eq!(outfit(&at(xmas, 12), false, None), Some(Outfit::SantaHat));
    assert_eq!(outfit(&at(xmas, 23), true, None), Some(Outfit::Nightcap));
    assert_eq!(outfit(&at(xmas + 10, 12), false, None), None);
    assert_eq!(outfit(&at(xmas - 44, 12), false, None), Some(Outfit::Lamps), "8 November, Diwali");
    assert_eq!(outfit(&at(xmas + 90, 12), false, None), Some(Outfit::Colours), "22 March, Holi");
}

#[test]
fn knows_the_seasons_and_their_festivals() {
    let at = |days: i64| Clock { unix: days * DAY + 12 * 3600, offset: 0 };
    let xmas = 20_809;
    let year = [(0, Season::Winter, Some(Festival::Christmas)), (10, Season::Winter, Some(Festival::NewYear)),
        (23, Season::Winter, Some(Festival::Sankranti)), (35, Season::Winter, Some(Festival::National)),
        (60, Season::Winter, None), (90, Season::Spring, Some(Festival::Holi)), (150, Season::Summer, None),
        (220, Season::Monsoon, None), (311, Season::Autumn, Some(Festival::Diwali))];
    for (days, season, festival) in year {
        let now = at(xmas + days);
        assert_eq!((Season::at(&now), Festival::at(&now)), (season, festival), "{days} days on");
    }
    // Clothes for some of the hours only.
    let hours = |day: i64, weather: Option<Weather>| {
        (0..72).filter(|h| sweater(&Clock { unix: day * DAY + h * 3600, offset: 0 }, weather.as_ref()).is_some()).count()
    };
    assert!((30..60).contains(&hours(xmas, None)));
    assert_eq!((hours(xmas + 150, None), hours(xmas, weather(0, true, 34.0))), (0, 0), "too hot");
    assert!(hours(xmas + 150, weather(3, true, 8.0)) > 30, "cold in June");
}

/// What it plays by itself from a minute on, over many tries.
fn plays(now: &Clock, weather: Option<Weather>) -> Vec<Move> {
    let mut played = Vec::new();
    let mut c = companion();
    c.set_weather(weather.clone(), now);
    let mut before = c.pet.state();
    for i in 0..10 * 60 * 60 {
        if i % (10 * 170) == 0 {
            c.pet.poke();
            c.set_weather(weather.clone(), now);
        }
        c.pet.mood = Default::default();
        c.advance(0.1, now, true);
        let state = c.pet.state();
        if let State::Do(m) = state {
            if state != before {
                played.push(m);
            }
        }
        before = state;
    }
    played
}

#[test]
fn plays_what_the_season_brings() {
    let summer = Clock { unix: NOW.unix + 150 * DAY, ..NOW };
    let winter = plays(&NOW, None);
    let count = |all: &[Move], wanted: &[Move]| all.iter().filter(|m| wanted.contains(m)).count() as f32 / all.len() as f32;
    let (snow, heat, rain) = ([Move::Snowball, Move::Snowman, Move::Shiver, Move::Cocoa], [Move::Sweat, Move::Fan, Move::IceCream], [Move::Puddle, Move::Boat]);
    assert!((0.1..0.6).contains(&count(&winter, &snow)), "now and then: {}", count(&winter, &snow));
    assert!(winter.contains(&Move::Present), "it is Christmas");
    assert_eq!((count(&winter, &heat), count(&winter, &rain)), (0.0, 0.0));
    assert!(count(&plays(&summer, None), &heat) > 0.1);
    let wet = plays(&summer, weather(63, true, 26.0));
    assert!(count(&wet, &rain) > 0.1 && count(&wet, &heat) == 0.0, "the weather knows better");
}

#[test]
fn asks_what_was_meant_and_remembers_it() {
    let mut c = companion();
    let apps = ["WhatsApp".to_owned(), "Maps".to_owned()];
    let say = |c: &mut Companion, text: &str, now: &Clock| c.obey(&[text.to_owned()], &apps, now);
    let ask = vec![Deed::Ask("Did you mean \"close WhatsApp\"?".into())];
    assert_eq!(say(&mut c, "clothes whatsapp", &NOW), ask);
    assert_eq!(say(&mut c, "no", &NOW), vec![]);
    assert_eq!(say(&mut c, "clothes whatsapp", &NOW), ask);
    // Too late: this yes is about something else.
    let later = Clock { unix: NOW.unix + 61, ..NOW };
    assert_eq!(say(&mut c, "yes", &later), vec![Deed::Answer(true)]);
    assert_eq!(say(&mut c, "clothes whatsapp", &NOW), ask);
    assert_eq!(say(&mut c, "haan", &NOW), vec![Deed::CloseApp(Some(0))]);
    assert_eq!(say(&mut c, "clothes whatsapp", &NOW), vec![Deed::CloseApp(Some(0))], "learnt");
    let memory = serde_json::to_string(&c.memory(&NOW)).unwrap();
    assert!(memory.contains("clothes whatsapp"));
}

#[test]
fn listens_on_while_it_works() {
    let mut c = companion();
    c.set_session(true);
    c.set_task(Some("Opening Maps".into()));
    assert_eq!((c.speech(&NOW), sign(&c)), (Some(Speech::Ticker("Opening Maps".into())), Some(Scene::Working)));
    c.listen(Some("scroll".into()));
    assert_eq!(c.speech(&NOW), Some(Speech::Say("scroll...".into())), "words come first");
    let maps = ["Maps".to_owned()];
    assert!(c.means("scroll down", &["neeche karo".into()], &maps, &NOW));
    assert!(!c.means("scroll down", &["scroll up".into()], &maps, &NOW));
    assert!(!c.means("blah", &["blah".into()], &maps, &NOW));
}

#[test]
fn the_turtle_vanishes_and_comes_back_elsewhere() {
    let folder = concat!(env!("CARGO_MANIFEST_DIR"), "/../../characters/tocky");
    let toml = std::fs::read_to_string(format!("{folder}/character.toml")).unwrap();
    let turtle = Character::load(&toml, &std::fs::read(format!("{folder}/sheet.png")).unwrap()).unwrap();
    let mut c = companion();
    c.set_character(turtle);
    let (mut places, mut appeared) = (Vec::new(), false);
    for _ in 0..8 {
        assert_eq!(c.obey(&["hey tocky time travel".to_string()], &[], &NOW), vec![]);
        for _ in 0..40 {
            c.advance(0.1, &NOW, true);
            appeared |= c.pet.state() == State::Do(Move::Appear);
        }
        let area = c.world().nearest(c.pet.x, c.pet.y);
        assert!(c.pet.x >= area.x && c.pet.x <= area.x + area.w, "still on the screen");
        places.push(c.pet.x as i32);
        c.pet.set_paused(true);
        c.pet.set_paused(false);
    }
    places.dedup();
    assert!(appeared && places.len() > 5, "{places:?}");
}

fn weather(code: u32, is_day: bool, celsius: f32) -> Option<Weather> {
    Some(Weather { code, is_day, celsius, wind: 9.0, place: "Delhi".into() })
}

#[test]
fn shows_the_weather_and_dresses_for_it() {
    // In June, away from every festival.
    let now = Clock { unix: NOW.unix - 180 * DAY, ..NOW };
    let mut c = companion();
    assert_eq!((c.sky(&now), c.outfit(&now)), (None, None));
    for (code, is_day, celsius, scene, wears) in [
        (0, true, 31.0, Scene::Sun, Some(Outfit::SunHat)),
        (1, false, 25.0, Scene::Moon, None),
        (3, true, 24.0, Scene::Cloud, None),
        (63, true, 26.0, Scene::Rain, Some(Outfit::RainHat)),
        (75, true, -2.0, Scene::Snow, Some(Outfit::Scarf)),
        (95, false, 24.0, Scene::Storm, Some(Outfit::RainHat)),
        (45, true, 9.0, Scene::Fog, Some(Outfit::Scarf)),
    ] {
        c.set_weather(weather(code, is_day, celsius), &now);
        assert_eq!((c.sky(&now), c.outfit(&now)), (Some(scene as usize * 4), wears), "{code}");
    }
    c.set_weather(weather(0, true, 31.4), &now);
    c.obey(&["what's the weather".to_string()], &[], &now);
    assert_eq!(c.speech(&now), Some(Speech::Say("It's 31\u{b0}C and sunny in Delhi".into())));
    for _ in 0..200 {
        c.advance(0.1, &now, true);
    }
    assert_eq!(c.sky(&now), None, "only for a while");
    c.set_weather(weather(61, true, 25.0), &now);
    assert_eq!(c.speech(&now), Some(Speech::Say("It's raining! Take an umbrella".into())));
    let christmas = &mut companion();
    christmas.set_weather(weather(61, true, 25.0), &NOW);
    assert_eq!(christmas.outfit(&NOW), Some(Outfit::RainHat));
    run(christmas, 0, 20);
    assert_eq!(christmas.outfit(&later(20)), Some(Outfit::SantaHat));
    let later = Clock { unix: now.unix + 4 * 3600, ..now };
    assert_eq!((c.sky(&later), c.outfit(&later)), (None, None), "that was hours ago");
}

#[test]
fn listens_to_music_with_a_headset() {
    let mut c = companion();
    assert!(!c.wears_headset());
    c.set_music(true);
    assert_eq!(c.pet.state(), State::Do(Move::Groove));
    assert!(c.wears_headset());
    assert!(c.sky(&NOW).is_some_and(|cell| cell / 4 == Scene::Notes as usize));
    c.toggle_sleep();
    assert_eq!(c.pet.state(), State::Sleep);
    assert!(!c.wears_headset() && c.sky(&NOW).is_none(), "takes it off to sleep");
    c.toggle_sleep();
    c.set_music(false);
    assert!(!c.wears_headset());
    assert_eq!(c.obey(&["next song".to_string()], &[], &NOW), vec![Deed::Music(Music::Next)]);
}

/// What the companion does about each sentence, said some seconds apart.
fn in_a_row(c: &mut Companion, sentences: &[(i64, &str)]) -> Vec<Vec<Deed>> {
    let apps = ["WhatsApp".to_owned(), "YouTube".to_owned()];
    sentences.iter().map(|(at, text)| c.obey(&[(*text).to_owned()], &apps, &later(*at))).collect()
}

#[test]
fn waits_for_the_rest_after_a_pause() {
    let c = &mut companion();
    c.set_session(true);
    let deeds = in_a_row(c, &[(0, "please open"), (3, "whatsapp"), (10, "message Rahul saying"), (12, "scroll down")]);
    assert_eq!(deeds[..2], [vec![], vec![Deed::OpenApp(0)]]);
    let say = Deed::Touch(Touch::Type { text: "scroll down".into() });
    assert!(deeds[2].is_empty() && deeds[3].contains(&say), "{deeds:?}");
    // Too late, or something else.
    let deeds = in_a_row(c, &[(20, "open"), (40, "whatsapp"), (60, "open Rahul's chat and"), (62, "stop"), (64, "open"), (66, "scroll down")]);
    assert!(deeds[1] != vec![Deed::OpenApp(0)], "{deeds:?}");
    assert_eq!(deeds[3], [Deed::Stop { done: false }]);
    assert_eq!(deeds[5].len(), 1);
}

#[test]
fn a_number_alone_taps_only_while_numbers_are_shown() {
    let c = &mut companion();
    c.set_session(true);
    let tap = |n: &str| vec![Deed::Touch(Touch::Tap { name: n.into() })];
    assert!(!in_a_row(c, &[(0, "three")]).contains(&tap("3")));
    c.set_numbers(true);
    assert_eq!(in_a_row(c, &[(20, "three"), (21, "the second one"), (22, "for")]), [tap("3"), tap("2"), tap("4")]);
}

/// Everything that Gemini is told it may ask for, but what needs a look at the screen, which the app does.
#[test]
fn knows_every_command_of_the_advisor() {
    let text = include_str!("../../../android/app/src/main/assets/advisor.txt");
    let forms = text.split("own words.").nth(1).unwrap().split("Rules:").next().unwrap();
    let apps = ["WhatsApp".to_owned(), "YouTube".to_owned()];
    let c = &mut companion();
    for form in forms.lines().flat_map(|line| line.split(" / ")).filter(|f| !f.trim().is_empty() && !f.starts_with("on the screen:")) {
        let mut said = form.trim().to_owned();
        for (sign, words) in [("APP", "WhatsApp"), ("LABEL", "Settings"), ("OLD", "tea"), ("NEW", "milk"), ("PERSON", "Rahul"), ("PLACE", "India Gate"),
            ("SONG", "Morning Raga"), ("TIME", "09:00"), ("TEXT", "buy fruit"), ("N", "8")] {
            said = said.split(' ').map(|w| if w == sign { words.to_owned() } else { w.replace(&format!("{sign}'s"), &format!("{words}'s")) }).collect::<Vec<_>>().join(" ");
        }
        assert!(c.is_sure(&[said.clone()], &apps, &NOW), "{said:?}");
        let deeds = c.obey(&[said.clone()], &apps, &NOW);
        assert!(!deeds.iter().any(|d| matches!(d, Deed::Ask(_) | Deed::Answer(_))), "{said:?} -> {deeds:?}");
    }
}

#[test]
fn knows_what_it_does_not_know() {
    let apps = ["WhatsApp".to_owned(), "YouTube".to_owned()];
    let c = &mut companion();
    c.set_session(true);
    for (sure, text) in [(true, "open whatsapp"), (true, "hey fox"), (true, "message Rahul saying"), (true, "scroll down three times"), (true, "yes"),
        (false, "it is so dark in here"), (false, "tell me the wider"), (false, "what is the capital of Australia"), (false, "open watt sap up")] {
        assert_eq!(c.is_sure(&[text.to_owned()], &apps, &NOW), sure, "{text:?}");
    }
    assert!(c.obey(&["hey fox".to_owned()], &apps, &NOW).is_empty());
}

/// The picture above the pet.
fn sign(c: &Companion) -> Option<Scene> {
    let row = c.sky(&NOW)? / 4;
    [Scene::Notes, Scene::Thinking, Scene::Working].into_iter().find(|s| *s as usize == row)
}

#[test]
fn shows_what_it_does_in_pictures_and_keeps_the_bubble_for_the_timer() {
    let c = &mut companion();
    c.set_session(true);
    c.obey(&["set a timer for 5 minutes".to_owned()], &[], &NOW);
    run(c, 0, 10);
    let is_timer = |c: &Companion| matches!(c.speech(&later(10)), Some(Speech::Ticker(t)) if t.starts_with("4:"));
    assert!(is_timer(c), "{:?}", c.speech(&later(10)));
    assert_eq!(sign(c), None);
    c.think();
    assert_eq!(sign(c), None, "a noise is nothing to think about");
    c.listen(Some("it is dark".into()));
    c.think();
    assert_eq!(c.speech(&later(10)), Some(Speech::Say("it is dark".into())));
    run(c, 10, 11);
    assert_eq!((sign(c), c.pet.state()), (Some(Scene::Thinking), State::Think));
    c.listen(Some(String::new()));
    assert!(is_timer(c), "nothing is left of words that came to nothing");
    c.ponder(true);
    assert_eq!(sign(c), Some(Scene::Thinking));
    c.ponder(false);
    c.set_task(Some("Writing".into()));
    run(c, 11, 12);
    assert_eq!((c.speech(&later(12)), c.pet.state()), (Some(Speech::Ticker("Writing".into())), State::Work));
    c.set_task(None);
    c.set_session(false);
    run(c, 12, 15);
    assert_eq!(sign(c), None);
    assert!(!matches!(c.pet.state(), State::Work | State::Think | State::Watch));
}

#[test]
fn wakes_up_at_night_when_somebody_talks_to_it() {
    let night = Clock { unix: NOW.unix + 10 * 3600, ..NOW };
    let mut c = Companion::new(fox(), Memory::default(), 7, &night);
    c.set_screen(phone(), 5.0);
    let pass = |c: &mut Companion| (0..300).for_each(|_| { c.advance(0.1, &night, true); });
    c.set_session(true);
    c.obey(&["what time is it".to_owned()], &[], &night);
    (0..11).for_each(|_| pass(&mut c));
    assert_eq!(c.pet.state(), State::Sleep, "nobody talks to it");
    c.listen(Some("what".into()));
    c.advance(0.1, &night, true);
    assert_eq!(c.pet.state(), State::Watch);
    c.obey(&["go to sleep".to_owned()], &[], &night);
    pass(&mut c);
    assert_eq!(c.pet.state(), State::Sleep);
}

#[test]
fn visits_the_weather_of_other_places() {
    let c = &mut companion();
    c.set_session(true);
    assert_eq!(c.obey(&["what's the weather in the Amazon rainforest".to_owned()], &[], &NOW), vec![Deed::Weather("Amazon rainforest".into())]);
    let rain = Weather { place: "Amazon rainforest".into(), ..weather(63, true, 27.0).unwrap() };
    c.visit(rain);
    run(c, 0, 1);
    assert_eq!(c.speech(&NOW), Some(Speech::Say("It's 27\u{b0}C and raining in Amazon rainforest".into())));
    assert_eq!((c.sky(&NOW).map(|cell| cell / 4), c.outfit(&NOW)), (Some(Scene::Rain as usize), Some(Outfit::RainHat)));
    run(c, 1, 14);
    assert_eq!((sign(c), c.outfit(&NOW)), (None, Some(Outfit::SantaHat)), "back home");
}

fn says(c: &mut Companion, text: &str) -> String {
    assert_eq!(c.obey(&[text.to_string()], &[], &NOW), vec![], "{text}");
    for _ in 0..60 {
        if c.advance(0.05, &NOW, true).aloud {
            break;
        }
    }
    match c.speech(&NOW) {
        Some(Speech::Say(text)) => text,
        other => panic!("{text}: {other:?}"),
    }
}

#[test]
fn rolls_a_die_and_shows_what_it_says() {
    for _ in 0..20 {
        let mut c = companion();
        let said = says(&mut c, "roll a dice");
        let number: u8 = said.trim_end_matches('!').parse().unwrap();
        assert!((1..=6).contains(&number));
        assert_eq!(c.coin().unwrap().sprite, 7 + number - 1);
    }
}

#[test]
fn plays_rock_paper_scissors_and_keeps_the_score() {
    let mut c = companion();
    assert_eq!(says(&mut c, "let's play rock paper scissors"), "Rock, paper or scissors? Say yours!");
    let (mut won, mut lost) = (0, 0);
    for _ in 0..12 {
        assert!(c.is_sure(&["scissors".to_string()], &[], &NOW));
        let said = says(&mut c, "scissors");
        let hand = c.coin().unwrap().sprite - 17;
        match hand {
            0 => lost += 1,
            1 => won += 1,
            _ => assert_eq!(said, "scissors too! Once more?"),
        }
        assert!(hand == 2 || said.contains(&format!("You {won}, me {lost}.")), "{said}");
    }
    assert!(!c.is_sure(&["scissors".to_string()], &[], &later(60)), "the game is over by then");
}

#[test]
fn the_number_game_leads_to_the_number() {
    let mut c = companion();
    says(&mut c, "guess the number");
    let (mut low, mut high) = (1, 100);
    loop {
        let guess = (low + high) / 2;
        let said = says(&mut c, &format!("is it {guess}"));
        match said.split(' ').next().unwrap() {
            "Higher" => low = guess + 1,
            "Lower" => high = guess - 1,
            _ => break assert!(said.starts_with(&format!("Yes, {guess}!")), "{said}"),
        }
        assert!(low <= high);
    }
    assert_eq!(c.pet.state(), State::Do(Move::Cheer));
}

#[test]
fn decides_for_the_user() {
    let mut c = companion();
    for _ in 0..10 {
        assert!(["I say: masala tea!", "I say: coffee!"].contains(&says(&mut c, "choose between masala tea and coffee").as_str()));
        assert!(["I say: pizza!", "I say: a burger!", "I say: dosa!"].contains(&says(&mut c, "should I have pizza, a burger or dosa?").as_str()));
        let number: u32 = says(&mut c, "pick a number between 3 and 5").trim_end_matches('!').parse().unwrap();
        assert!((3..=5).contains(&number));
        assert!(!says(&mut c, "crystal ball").is_empty());
    }
}

#[test]
fn passes_on_what_is_about_messages_and_calls() {
    for (text, wanted) in [
        ("read my notifications", Deed::Inbox { important: false }),
        ("did I miss anything important", Deed::Inbox { important: true }),
        ("koi naya message aaya hai", Deed::Inbox { important: false }),
        ("reply that I am on my way", Deed::Reply("I am on my way".into())),
        ("reply okay see you", Deed::Reply("okay see you".into())),
        ("reply to her that I am late", Deed::Reply("I am late".into())),
        ("pick up the phone", Deed::Call { pick_up: true }),
        ("phone uthao", Deed::Call { pick_up: true }),
        ("reject the call", Deed::Call { pick_up: false }),
    ] {
        let mut c = companion();
        assert!(c.is_sure(&[text.to_string()], &[], &NOW), "{text}");
        assert_eq!(c.obey(&[text.to_string()], &[], &NOW), vec![wanted], "{text}");
    }
    let to_someone = companion().obey(&["reply to Rahul saying hello".to_string()], &[], &NOW);
    assert!(!matches!(to_someone[..], [Deed::Reply(_)]));
}

#[test]
fn stop_ends_what_is_in_front() {
    let say = |c: &mut Companion, text: &str| c.obey(&[text.to_owned()], &[], &NOW);
    let words = |c: &Companion| match c.speech(&NOW) {
        Some(Speech::Say(text) | Speech::Ticker(text)) => text,
        other => format!("{other:?}"),
    };
    let c = &mut companion();
    say(c, "tea 5m");
    say(c, "timer 10 minutes");
    // The app knows whether it is busy with something else, so it decides.
    assert_eq!(say(c, "stop"), [Deed::Stop { done: false }]);
    assert_eq!(c.planner.entries().len(), 2);
    assert!(c.stop_clock(&NOW));
    assert!(words(c).to_lowercase().contains("tea cancelled"), "{}", words(c));
    assert_eq!(say(c, "cancel the timer"), []);
    assert_eq!(words(c), "OK! Timer cancelled");
    assert!(c.planner.entries().is_empty());
    say(c, "stop the timer");
    assert_eq!(words(c), "No timer is running");
    say(c, "start stopwatch");
    assert!(c.stop_clock(&NOW) && !c.planner.stopwatch_running());
    say(c, "start pomodoro");
    assert!(c.stop_clock(&NOW) && c.planner.phase().is_none() && !c.stop_clock(&NOW));
    // A sound comes first, and the other timer runs on.
    say(c, "timer 1 minute");
    say(c, "timer 10 minutes");
    c.advance(0.1, &Clock { unix: NOW.unix + 61, ..NOW }, true);
    assert!(c.ringing().is_some());
    assert_eq!(say(c, "stop"), [Deed::Stop { done: true }]);
    assert!(c.ringing().is_none());
    assert_eq!(c.planner.entries().len(), 1);
}
