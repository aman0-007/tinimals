use deskpet_core::{Character, Move, Pet, Rect, State, World};

const W: f32 = 108.0;
const H: f32 = 90.0;
const DT: f32 = 1.0 / 30.0;

fn fox() -> Character {
    Character::load(
        include_str!("../../../characters/fox/character.toml"),
        include_bytes!("../../../characters/fox/sheet.png"),
    )
    .unwrap()
}

/// Left 1920x1080, right 1280x1024 placed 200 px lower.
fn two() -> World {
    World::new(vec![Rect::new(0.0, 0.0, 1920.0, 1080.0), Rect::new(1920.0, 200.0, 1280.0, 1024.0)])
}

fn one() -> World {
    World::new(vec![Rect::new(0.0, 0.0, 1920.0, 1080.0)])
}

fn run(pet: &mut Pet, world: &World, secs: f32) {
    let c = fox();
    for _ in 0..(secs / DT) as usize {
        pet.update(DT, world, &c);
    }
}

fn drop_at(world: &World, x: f32, y: f32, vx: f32, vy: f32) -> Pet {
    let mut pet = Pet::new(500.0, 1080.0, W, H, 7);
    pet.set_paused(true);
    pet.grab(500.0, 1040.0);
    pet.drag_to(x, y);
    pet.release(vx, vy, world, &fox());
    pet
}

#[test]
fn falls_to_the_ground() {
    let mut pet = drop_at(&one(), 800.0, 200.0, 0.0, 0.0);
    assert_eq!(pet.state(), State::Fall);
    run(&mut pet, &one(), 5.0);
    assert_eq!((pet.x, pet.y), (800.0, 1080.0));
    assert_ne!(pet.state(), State::Fall);
}

#[test]
fn lands_on_the_monitor_it_was_dropped_on() {
    let mut pet = drop_at(&two(), 2500.0, 400.0, 0.0, 0.0);
    run(&mut pet, &two(), 5.0);
    assert_eq!((pet.x, pet.y), (2500.0, 1224.0));

    let stacked = World::new(vec![Rect::new(0.0, 0.0, 1920.0, 1080.0), Rect::new(0.0, 1080.0, 1920.0, 1080.0)]);
    let mut pet = drop_at(&stacked, 800.0, 300.0, 0.0, 0.0);
    run(&mut pet, &stacked, 5.0);
    assert_eq!(pet.y, 1080.0);
}

#[test]
fn hard_throws_stay_on_screen() {
    for world in [one(), two()] {
        for (vx, vy) in [(9e9, -9e9), (-9e9, -9e9), (9e9, 9e9), (-9e9, 0.0), (0.0, -9e9)] {
            for x in [-500.0, 60.0, 1900.0, 9000.0] {
                let mut pet = drop_at(&world, x, 300.0, vx, vy);
                let c = fox();
                for _ in 0..400 {
                    pet.update(DT, &world, &c);
                    assert!(pet.y >= H - 1.0 && pet.y <= 1224.0, "{x} {vx} {vy}: y {}", pet.y);
                    assert!(world.is_open(pet.x, pet.y - 1.0), "{x} {vx} {vy}: {},{}", pet.x, pet.y);
                }
                assert_ne!(pet.state(), State::Fall);
            }
        }
    }
}

#[test]
fn stays_where_dropped_without_gravity() {
    let mut pet = Pet::new(500.0, 1080.0, W, H, 7);
    pet.set_gravity(false, &one());
    pet.grab(500.0, 1040.0);
    pet.drag_to(900.0, 400.0);
    pet.release(800.0, 0.0, &one(), &fox());
    run(&mut pet, &one(), 300.0);
    assert_eq!((pet.x, pet.y), (900.0, 440.0));
    pet.set_gravity(true, &one());
    pet.set_paused(true);
    run(&mut pet, &one(), 5.0);
    assert_eq!(pet.y, 1080.0);
}

#[test]
fn long_walks_visit_places_and_stay_on_the_ground() {
    for seed in 1..20 {
        let mut pet = Pet::new(1700.0, 1080.0, W, H, seed * 7919);
        let (c, world) = (fox(), two());
        let mut seen = Vec::new();
        for _ in 0..30 * 1200 {
            pet.update(DT, &world, &c);
            if !seen.contains(&pet.state()) {
                seen.push(pet.state());
            }
            assert!(world.is_open(pet.x, pet.y - 1.0));
            if pet.state() != State::Fall {
                assert_eq!(pet.y, world.floor(pet.x, pet.y));
            }
        }
        for state in [State::Walk, State::Idle, State::Sit, State::Groom] {
            assert!(seen.contains(&state), "seed {seed}: no {state:?} in twenty minutes");
        }
    }
}

#[test]
fn paused_pet_does_not_wander() {
    let mut pet = Pet::new(700.0, 1080.0, W, H, 3);
    pet.set_paused(true);
    run(&mut pet, &one(), 600.0);
    assert_eq!((pet.x, pet.y), (700.0, 1080.0));
}

#[test]
fn asked_to_sleep_it_sleeps_until_poked() {
    let mut pet = Pet::new(700.0, 1080.0, W, H, 3);
    pet.sleep(&one());
    run(&mut pet, &one(), 1000.0);
    assert_eq!(pet.state(), State::Sleep);
    pet.poke();
    assert_eq!(pet.state(), State::Stretch);
    run(&mut pet, &one(), 2.5);
    assert_ne!(pet.state(), State::Sleep);
}

/// Share of `hours` spent asleep, starting at `hour`.
fn asleep(hour: u32, hours: usize) -> f32 {
    let (c, world) = (fox(), one());
    let mut total = 0.0;
    for seed in 1..=5 {
        let mut pet = Pet::new(700.0, 1080.0, W, H, seed * 104729);
        let (mut t, mut slept) = (0.0, 0.0);
        while t < hours as f32 * 3600.0 {
            pet.set_hour(hour + (t / 3600.0) as u32);
            let dt = pet.next_update().as_secs_f32();
            slept += if pet.state() == State::Sleep { dt } else { 0.0 };
            pet.update(dt, &world, &c);
            t += dt;
        }
        total += slept / t;
    }
    total / 5.0
}

#[test]
fn follows_a_daily_routine() {
    let (day, nap, night) = (asleep(9, 4), asleep(13, 2), asleep(1, 4));
    assert!(day < 0.35, "asleep {day} of the morning");
    assert!(nap > day && nap < 0.95, "asleep {nap} of nap time");
    assert!(night > 0.85, "asleep {night} of the night");
}

#[test]
fn mood_follows_treatment() {
    use deskpet_core::{Feeling, Mood};
    let mut mood = Mood::default();
    assert_eq!(mood.feeling(), Feeling::Happy);
    (0..3).for_each(|_| mood.petted());
    assert_eq!(mood.feeling(), Feeling::Playful);
    (0..4).for_each(|_| mood.thrown());
    assert_eq!(mood.feeling(), Feeling::Grumpy);
    mood.pass(120.0, false, false);
    assert_ne!(mood.feeling(), Feeling::Grumpy);
    mood.pass(4.0 * 3600.0, false, true);
    assert_eq!(mood.feeling(), Feeling::Sleepy);
    mood.pass(2.0 * 3600.0, true, false);
    assert_eq!(mood.energy, 1.0);
}

#[test]
fn hops_while_ringing_and_naps_while_focusing() {
    let (c, world) = (fox(), one());
    let mut pet = Pet::new(700.0, 1080.0, W, H, 3);
    pet.set_paused(true);
    pet.set_excited(true);
    let mut hops = 0;
    for _ in 0..300 {
        let before = pet.state();
        pet.update(DT, &world, &c);
        hops += usize::from(before != State::Fall && pet.state() == State::Fall);
    }
    assert!(hops >= 5, "{hops} hops in 10 s");
    pet.set_excited(false);
    pet.set_quiet(true);
    run(&mut pet, &world, 600.0);
    assert_eq!(pet.state(), State::Sleep);
    pet.set_quiet(false);
    assert_eq!(pet.state(), State::Stretch);
}

#[test]
fn old_characters_without_new_animations_still_work() {
    let toml = include_str!("../../../characters/fox/character.toml");
    let old = &toml[..toml.find("[animations.sit]").unwrap()].replace("[animations.run]", "[animations.unused]");
    let c = Character::load(old, include_bytes!("../../../characters/fox/sheet.png")).unwrap();
    let mut pet = Pet::new(700.0, 1080.0, W, H, 3);
    for _ in 0..30 * 600 {
        pet.update(DT, &one(), &c);
        pet.sprite(&c);
    }
}

#[test]
fn resting_needs_few_wakeups() {
    let c = fox();
    let mut pet = Pet::new(700.0, 1080.0, W, H, 3);
    pet.sleep(&one());
    let (mut t, mut n) = (0.0, 0);
    while t < 60.0 {
        let dt = pet.next_update().as_secs_f32();
        pet.update(dt, &one(), &c);
        t += dt;
        n += 1;
    }
    assert!(n < 80, "{n} wakeups a minute while asleep");
}

#[test]
fn comes_back_when_its_monitor_goes_away() {
    let mut pet = Pet::new(2800.0, 1224.0, W, H, 3);
    pet.set_paused(true);
    pet.settle(&one());
    run(&mut pet, &one(), 5.0);
    assert_eq!((pet.x, pet.y), (1920.0 - W / 2.0, 1080.0));
}

#[test]
fn bad_characters_are_refused() {
    let (toml, png) = (
        include_str!("../../../characters/fox/character.toml"),
        include_bytes!("../../../characters/fox/sheet.png"),
    );
    assert!(Character::load(toml, b"not a png").is_err());
    assert!(Character::load(&toml.replace("[animations.walk]", "[animations.stroll]"), png).is_err());
    assert!(Character::load(&toml.replace("frames = [28, 29]", "frames = [28, 999]"), png).is_err());
    assert!(Character::load(&toml.replace("ms = [130, 120]", "ms = [130]"), png).is_err());
    let changed = |line: &str, to: &str| {
        let old = toml.lines().find(|l| l.starts_with(line)).unwrap();
        Character::load(&toml.replace(old, to), png)
    };
    assert!(changed("frame_width", "frame_width = 0").is_err());
    assert!(changed("room_beside", "room_beside = 25").is_err(), "nothing left of the frame");
    let fox = Character::load(toml, png).unwrap();
    assert_eq!((fox.width, fox.height), (36, 30), "the room in its cells is not part of its size");
}

#[test]
fn walks_ease_in_and_out_at_any_frame_rate() {
    for fps in [30.0, 60.0, 90.0] {
        let (c, world, dt) = (fox(), one(), 1.0 / fps);
        let mut pet = Pet::new(960.0, 1080.0, W, H, 5);
        let mut speeds = Vec::new();
        for _ in 0..(600.0 * fps) as usize {
            let before = pet.x;
            pet.update(dt, &world, &c);
            if pet.state() == State::Walk {
                speeds.push((pet.x - before).abs() / dt);
            } else if speeds.len() > fps as usize {
                break;
            } else {
                speeds.clear();
            }
        }
        let top = speeds.iter().copied().fold(0.0, f32::max);
        assert!((top - 0.55 * W).abs() < 2.0, "{fps} fps: top speed {top}");
        assert!(speeds[1] < top * 0.4 && speeds[speeds.len() - 1] < top * 0.4, "{fps} fps: abrupt");
    }
}

#[test]
fn a_quick_stroke_rolls_it_over_and_a_throw_still_throws() {
    let c = fox();
    for (held, rolls) in [(0.1, true), (0.6, false)] {
        let mut pet = Pet::new(700.0, 1080.0, W, H, 3);
        pet.grab(700.0, 1040.0);
        run(&mut pet, &one(), held);
        pet.drag_to(760.0, 1030.0);
        pet.release(1800.0, 100.0, &one(), &c);
        assert_eq!(pet.state() == State::Do(Move::Roll), rolls);
        run(&mut pet, &one(), 1.5);
        assert_eq!(pet.y, 1080.0);
        assert!(pet.x > 800.0);
    }
}

#[test]
fn a_leap_goes_up_and_forward() {
    let (c, mut pet) = (fox(), Pet::new(700.0, 1080.0, W, H, 3));
    pet.perform(Move::Signature, &c);
    let mut top = pet.y;
    for _ in 0..120 {
        pet.update(DT, &one(), &c);
        top = top.min(pet.y);
    }
    assert!(top < 1080.0 - H, "only up to {top}");
    assert!((pet.x - 700.0).abs() > W);
    assert_eq!(pet.y, 1080.0);
}

/// Tricks that begin per minute without being asked, and the share of dances
/// and of special moves among them.
fn tricks(hour: u32, joy: f32, music: bool) -> (f32, f32, f32) {
    let c = fox();
    let mut begun = Vec::new();
    for seed in 1..20 {
        let mut pet = Pet::new(700.0, 1080.0, W, H, seed * 7919);
        pet.set_hour(hour);
        pet.set_music(music);
        let mut before = pet.state();
        for _ in 0..30 * 300 {
            pet.mood.joy = joy;
            pet.mood.energy = 0.8;
            pet.update(DT, &one(), &c);
            let state = pet.state();
            if state != before && matches!(state, State::Do(m) if m != Move::Dizzy) {
                begun.push(state);
            }
            before = state;
        }
    }
    let share = |m: Move| begun.iter().filter(|s| **s == State::Do(m)).count() as f32 / begun.len() as f32;
    (begun.len() as f32 / (19.0 * 5.0), share(Move::Dance) + share(Move::Groove), share(Move::Signature))
}

#[test]
fn does_tricks_by_itself_as_its_mood_goes() {
    let (playful, calm, night) = (tricks(16, 0.95, false), tricks(16, 0.5, false), tricks(23, 0.5, false));
    println!("a minute: playful {playful:?}, calm {calm:?}, night {night:?}");
    assert!(calm.0 > 1.5 && playful.0 > calm.0 && playful.0 < 8.0);
    assert!(playful.2 > calm.2, "the special move is for good moods");
    assert!(night.0 < calm.0 / 2.0 && night.2 == 0.0, "quieter at night");
    assert!(tricks(16, 0.5, true).1 > 0.6, "dances to music");
}
