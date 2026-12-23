use deskpet::session::{Picture, Session};
use deskpet_core::Clock;
use serde_json::Value;

const MS: i64 = 1_797_931_800_000;
const OFFSET: i64 = 19_800;

fn session(memory: &str) -> Result<Session, String> {
    let now = Clock { unix: MS / 1000, offset: OFFSET };
    let toml = include_str!("../../../characters/fox/character.toml");
    Session::new(toml, include_bytes!("../../../characters/fox/sheet.png"), memory, 7, &now)
}

fn ask(s: &mut Session, json: &str, ms: i64) -> Value {
    serde_json::from_str(&s.command(json, ms, OFFSET)).unwrap()
}

fn step(s: &mut Session, ms: i64, out: &mut Picture) -> Option<Value> {
    s.step(0.1, ms, OFFSET, true, out).map(|j| serde_json::from_str(&j).unwrap())
}

#[test]
fn a_timer_from_typing_to_snoozing() {
    let mut s = session("").unwrap();
    let mut out = Picture::default();
    assert_eq!(ask(&mut s, r#"{"do":"screen","x":0,"y":80,"w":1080,"h":2200,"scale":5}"#, MS), serde_json::json!({}));
    assert_eq!(ask(&mut s, r#"{"do":"preview","text":"tea 1m"}"#, MS)["text"], "tea in 1:00");
    assert_eq!(ask(&mut s, r#"{"do":"add","text":"tea 1m"}"#, MS)["text"], "tea in 1:00");
    let status = &ask(&mut s, r#"{"do":"status"}"#, MS)["status"];
    assert_eq!((status["due"].as_i64(), &status["due_alarm"]), (Some(MS / 1000 + 60), &Value::Bool(true)));
    assert_eq!(status["today"].as_str().unwrap().len(), 48);
    assert_eq!(status["entries"][0], "tea in 1:00");

    let news = step(&mut s, MS + 100, &mut out).unwrap();
    assert_eq!((&news["speech"]["kind"], &news["speech"]["text"]), (&"ticker".into(), &"1:00".into()), "the clock shows at once");
    assert_eq!(out[..2], [864.0 - 90.0, 2280.0 - 150.0]);
    assert!(out[4] >= 1.0);
    assert!(step(&mut s, MS + 200, &mut out).is_none(), "only speaks up about changes");

    let news = s.step(9.0, MS + 9_000, OFFSET, true, &mut out).unwrap();
    assert!(news.contains(r#""text":"0:51""#), "it goes on: {news}");

    let news = step(&mut s, MS + 60_000, &mut out).unwrap();
    assert_eq!((&news["ring"]["text"], &news["ring"]["alarm"]), (&"tea!".into(), &Value::Bool(true)));
    ask(&mut s, r#"{"do":"snooze"}"#, MS + 61_000);
    let news = step(&mut s, MS + 61_300, &mut out).unwrap();
    assert_eq!(news["speech"]["kind"], "ticker");
    assert!(out[4] <= 700.0, "wakes on the whole second");
}

#[test]
fn memory_survives_a_restart() {
    let mut s = session("").unwrap();
    ask(&mut s, r#"{"do":"add","text":"water every hour"}"#, MS);
    let memory = ask(&mut s, r#"{"do":"memory"}"#, MS)["text"].as_str().unwrap().to_owned();
    let mut s = session(&memory).unwrap();
    assert_eq!(ask(&mut s, r#"{"do":"status"}"#, MS)["status"]["entries"][0], "water every 1h");
}

#[test]
fn bad_input_is_an_error_not_a_crash() {
    assert!(session("{broken").is_err());
    let mut s = session("").unwrap();
    for json in ["", "{}", r#"{"do":"fly"}"#, r#"{"do":"add","text":"hello"}"#, r#"{"do":"battery","percent":999,"charging":true}"#] {
        assert!(ask(&mut s, json, MS)["error"].is_string(), "{json}");
    }
    assert!(ask(&mut s, r#"{"do":"remove","index":99}"#, MS)["error"].is_null());
}
