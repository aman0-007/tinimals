use deskpet_core::{Character, Clock, Companion, Deed, Launch, Memory, Move, Rect, Route, Speech, State, Turn, Vehicle, World, Bed, DAY};

/// A Tuesday in June, at 10:30.
const NOW: Clock = Clock { unix: 1_781_586_000, offset: 19_800 };

fn load(id: &str) -> Character {
    let folder = format!("{}/../../characters/{id}", env!("CARGO_MANIFEST_DIR"));
    let toml = std::fs::read_to_string(format!("{folder}/character.toml")).unwrap();
    Character::load(&toml, &std::fs::read(format!("{folder}/sheet.png")).unwrap()).unwrap()
}

fn companion() -> Companion {
    let mut c = Companion::new(load("fox"), Memory::default(), 7, &NOW);
    c.set_screen(World::new(vec![Rect::new(0.0, 80.0, 1080.0, 2200.0)]), 5.0);
    c
}

fn later(secs: i64) -> Clock {
    Clock { unix: NOW.unix + secs, ..NOW }
}

fn run(c: &mut Companion, from: i64, to: i64, mut each: impl FnMut(&mut Companion)) {
    for i in from * 20..to * 20 {
        c.advance(0.05, &later(i / 20), true);
        each(c);
    }
}

fn lines(all: &[&str]) -> Vec<String> {
    all.iter().map(|l| l.to_string()).collect()
}

#[test]
fn reads_the_way_however_it_is_written() {
    for (text, turn, shown, said) in [
        (&["200 m \u{b7} Turn right", "toward MG Road", "12 min \u{b7} 5 km \u{b7} 10:45 am ETA"][..], Some(Turn::Right),
            "\u{2192} 200 m\nTurn right toward MG Road\n12 min \u{b7} 5 km \u{b7} 10:45 am ETA", "In 200 metres, turn right toward MG Road"),
        (&["Turn left onto Right Street", "1.2 km"], Some(Turn::Left), "\u{2190} 1.2 km\nTurn left onto Right Street", "In 1.2 kilometres, turn left onto Right Street"),
        (&["350 m", "NH 48"], None, "350 m\nNH 48", "In 350 metres, go toward NH 48"),
        (&["1,200 ft - Make a U-turn"], Some(Turn::Back), "\u{21a9} 1,200 ft\nMake a U-turn", "In 1,200 feet, make a U-turn"),
        (&["40 m", "At the roundabout, take the 2nd exit"], Some(Turn::Roundabout), "\u{21bb} 40 m\nAt the roundabout, take the 2nd exit", "Now at the roundabout, take the 2nd exit"),
    ] {
        let mut route = Route::read(&lines(text)).unwrap();
        assert_eq!((route.turn, route.describe(false).as_str(), route.news(None, 60.0).as_deref()), (turn, shown, Some(said)));
    }
    assert_eq!(Route::read(&[]), None);
    assert_eq!(Route::read(&lines(&["Searching for GPS..."])).unwrap().news(None, 60.0), None);
    assert_eq!(Route::read(&lines(&["You have arrived"])).unwrap().news(None, 60.0).as_deref(), Some("We are there!"));
}

/// What it says at each of these distances to the same turn.
fn said(what: &str, distances: &[&str]) -> Vec<String> {
    let mut before = None;
    distances.iter().filter_map(|far| {
        let mut route = Route::read(&lines(&[far, what])).unwrap();
        let news = route.news(before.as_ref(), 60.0);
        before = Some(route);
        news
    }).collect()
}

#[test]
fn tells_each_turn_early_and_when_it_is_there() {
    let left = "Turn left onto MG Road";
    assert_eq!(said(left, &["2 km", "800 m", "300 m", "200 m", "90 m", "50 m", "20 m"]),
        ["In 2 kilometres, turn left onto MG Road", "In 300 metres, turn left onto MG Road", "Now turn left onto MG Road"]);
    assert_eq!(said(left, &["250 m", "200 m", "90 m", "50 m"]).len(), 2, "not again right away");
    assert_eq!(said("Turn left", &["40 m", "10 m", "150 m", "50 m"]), ["Now turn left", "In 150 metres, turn left", "Now turn left"], "two alike");
    assert_eq!(said("Arrive at India Gate", &["200 m", "50 m", "10 m"]), ["In 200 metres, arrive at India Gate", "We are there!"]);
    let mut route = Route::read(&lines(&["100 m", "Turn right, then turn left"])).unwrap();
    assert_eq!(route.turn, Some(Turn::Right));
    route = Route::read(&lines(&["1.2 km", "Turn left", "9 min \u{b7} 3 km"])).unwrap();
    assert_eq!(route.tell(), "9 minutes and 3 kilometres to go. Next, in 1.2 kilometres: turn left");
}

#[test]
fn rides_along_and_stops_with_the_user() {
    let c = &mut companion();
    let way = lines(&["300 m", "Turn left onto MG Road", "9 min \u{b7} 3 km"]);
    c.set_route(&way, Vehicle::Motorcycle, true, true);
    assert_eq!(c.speech(&NOW), Some(Speech::Say("In 300 metres, turn left onto MG Road".into())));
    assert!(c.pet.facing_left, "it shows where to turn");
    let (mut least, mut most, mut waited) = (f32::MAX, 0.0_f32, false);
    // Far past the time when it would go to sleep.
    run(c, 0, 600, |c| {
        assert_eq!(c.pet.state(), State::Ride(Vehicle::Motorcycle));
        (least, most) = (least.min(c.pet.x), most.max(c.pet.x));
        waited |= c.next_wake(&NOW, true).as_secs_f32() > 0.5;
    });
    assert!(most - least > 300.0 && waited, "rides and waits: {least} to {most}");
    assert_eq!(c.speech(&later(600)), Some(Speech::Way("300 m\nTurn left onto MG Road\n9 min \u{b7} 3 km".into())));
    c.set_route(&way, Vehicle::Car, true, true);
    assert_eq!(c.pet.state(), State::Ride(Vehicle::Car));
    c.set_route(&[], Vehicle::Car, true, false);
    run(c, 600, 610, |c| assert!(!matches!(c.pet.state(), State::Ride(_))));
    assert_eq!(c.speech(&later(610)), None);
}

#[test]
fn understands_how_to_travel() {
    let go = |words: &str| {
        let deeds = companion().obey(&[words.to_string()], &[], &NOW);
        let [Deed::Launch(Launch::Directions { text, by, maps: false })] = deeds.as_slice() else { panic!("{words}: {deeds:?}") };
        (text.clone(), *by)
    };
    assert_eq!(go("navigate to India Gate by car"), ("India Gate".into(), Some(Vehicle::Car)));
    assert_eq!(go("navigate to Goa by bike"), ("Goa".into(), Some(Vehicle::Motorcycle)));
    assert_eq!(go("take me to the station on foot"), ("the station".into(), Some(Vehicle::Foot)));
    assert_eq!(go("navigate to the station by cycle"), ("the station".into(), Some(Vehicle::Bicycle)));
    assert_eq!(go("navigate to India Gate"), ("India Gate".into(), None));
}

#[test]
fn goes_home_to_sleep() {
    let c = &mut companion();
    c.set_home(Some(Bed { x: 210.0, facing_left: false }), false);
    c.pet.poke();
    run(c, 0, 5, |_| {});
    assert_eq!(c.home(&later(5)), None, "it is there only when it is needed");
    let mut seen = false;
    run(c, 5, 330, |c| seen |= c.pet.state() == State::Walk && c.home(&NOW).is_some());
    assert_eq!((c.pet.state(), seen), (State::Sleep, true));
    assert!((c.pet.x - 210.0).abs() < 0.21 * c.pet.w, "at {}", c.pet.x);
    c.pet.poke();
    run(c, 330, 340, |_| {});
    assert_eq!(c.home(&later(340)), None);
    // Sent there, it goes at once, and stays.
    c.pet.x = 900.0;
    c.obey(&["go to sleep".to_string()], &[], &later(340));
    assert_eq!(c.pet.state(), State::Walk);
    run(c, 340, 2400, |_| {});
    assert_eq!((c.pet.state(), c.pet.x), (State::Sleep, 210.0));
    c.set_home(None, true);
    assert_eq!(c.home(&NOW), None);
}

#[test]
fn a_friend_comes_plays_and_leaves() {
    let c = &mut companion();
    c.receive(load("panda"), "Panda".into());
    let (mut said, mut together, mut closest) = (Vec::new(), 0, f32::MAX);
    run(c, 0, 90, |c| {
        if let Some(Speech::Say(text)) = c.speech(&NOW) {
            if !said.contains(&text) {
                said.push(text);
            }
        }
        if let Some(guest) = c.guest() {
            closest = closest.min((guest.x - c.pet.x).abs() / c.pet.w);
            together += usize::from(matches!(c.pet.state(), State::Do(_)));
        }
    });
    assert_eq!(said, ["Panda is here!", "Bye, Panda!"]);
    assert!(c.guest().is_none() && together > 100 && closest > 0.9, "{together} steps, {closest} apart");
    // It does not stay in the way.
    c.receive(load("lion"), "Lion".into());
    run(c, 90, 92, |_| {});
    c.set_route(&lines(&["300 m", "Turn left"]), Vehicle::Car, true, false);
    run(c, 92, 97, |_| {});
    assert!(c.guest().is_none());
}

#[test]
fn asks_for_company_now_and_then() {
    let c = &mut companion();
    let mut asked = 0;
    for i in 0..4 * 3600 * 10 {
        asked += usize::from(c.advance(0.1, &later(i / 10), true).wants_company);
    }
    assert!((6..=30).contains(&asked), "{asked} times in four hours");
    assert_eq!(companion().obey(&["invite a friend".to_string()], &[], &NOW), vec![Deed::Invite]);
}

#[test]
fn takes_water_breaks() {
    let c = &mut companion();
    c.water.every = 3600;
    let breaks = |c: &mut Companion, from: i64, to: i64| {
        let mut all = Vec::new();
        for i in from..to {
            let before = c.pet.state();
            c.advance(1.0, &later(i), true);
            if c.pet.state() == State::Do(Move::Drink) && before != c.pet.state() && matches!(c.speech(&later(i)), Some(Speech::Say(s)) if s.starts_with("Water break")) {
                all.push(i);
            }
        }
        all
    };
    let all = breaks(c, 0, 2 * 3600);
    assert_eq!(all.len(), 2, "{all:?}");
    assert!((3590..3700).contains(&(all[1] - all[0])));
    let mut c = companion();
    c.water.every = 3600;
    let first = breaks(&mut c, 0, 660)[0];
    assert_eq!(first, 600, "not right at the start");
    c.poke();
    assert_eq!(c.speech(&later(660)), Some(Speech::Say("Cheers! 1 glass today".into())));
    c.obey(&["I drank a glass of water".to_string()], &[], &later(700));
    c.poke();
    assert!(c.advance(0.1, &later(700), true).save);
    assert_eq!(c.water.today(&later(700)), 2, "a tap counts only in a break");
    c.obey(&["how much water did I drink today".to_string()], &[], &later(701));
    assert_eq!(c.speech(&later(701)), Some(Speech::Say("You had 2 glasses of water today".into())));
    assert_eq!(c.water.today(&later(DAY)), 0);
    assert_eq!(c.memory(&later(701)).water.today(&later(701)), 2, "it is remembered");
}

#[test]
fn a_new_timer_shows_its_clock_at_once() {
    let c = &mut companion();
    c.say("Something else");
    c.obey(&["set a timer for 10 seconds".to_string()], &[], &NOW);
    for secs in 0..3 {
        assert_eq!(c.speech(&later(secs)), Some(Speech::Ticker(format!("0:{:02}", 10 - secs))));
        c.advance(1.0, &later(secs), true);
    }
    c.obey(&["set a timer for 5 minutes".to_string()], &[], &later(3));
    assert_eq!(c.speech(&later(3)), Some(Speech::Say("OK! Timer in 5:00".into())), "its clock comes later");
    let c = &mut companion();
    c.toggle_stopwatch(&NOW);
    assert_eq!(c.speech(&later(1)), Some(Speech::Ticker("0:01".into())));
}

#[test]
fn feels_the_phone() {
    let c = &mut companion();
    c.shake();
    assert_eq!(c.pet.state(), State::Do(Move::Dizzy));
    run(c, 0, 4, |_| {});
    c.shake();
    assert_eq!(c.pet.state(), State::Do(Move::Sick));
    run(c, 4, 30, |_| {});
    c.shake();
    assert_eq!(c.pet.state(), State::Do(Move::Dizzy), "not again so soon");
    run(c, 30, 40, |_| {});
    c.dazzle();
    assert_eq!(c.pet.state(), State::Do(Move::Dazzled));
    c.set_route(&lines(&["300 m", "Turn left"]), Vehicle::Bicycle, true, false);
    c.shake();
    assert_eq!(c.pet.state(), State::Ride(Vehicle::Bicycle), "roads are bumpy");
}
