//! People ask for the same thing in many ways. This puts the common ones into
//! the plain wording that the rest of the crate understands.
//!
//! In a pattern, `a/b` is either word and `(a)` may be missing. `*` stands for
//! a name of a few words, `*'s` for whose it is, and `...` for any words. What
//! these found goes to the same signs in the plain wording, as it was heard.

use crate::voice::norm;

/// Said before a request, by habit or politeness.
const LEADS: &[&str] = &[
    "hey", "hi", "hello", "please", "can you", "could you", "would you", "will you", "can we", "i want to", "i want you to", "i would like to", "id like to",
    "i wanna", "um", "uh", "umm", "uhh", "hmm", "ok", "okay", "so", "well", "now", "just", "lets", "let us", "alright", "kindly", "quickly",
];

/// The same after it.
const TAILS: &[&str] = &["please", "for me", "thanks", "thank you"];
/// These can belong to a song or a search.
const MORE_TAILS: &[&str] = &["now", "right now", "once", "quickly", "again", "okay", "ok"];

/// Whatever follows these are the user's own words.
const OWN_WORDS: &[&str] = &["type", "write", "message", "text", "whatsapp", "tell", "ask", "send", "say", "reply", "change", "replace", "correct", "remind"];
const OWN_NAMES: &[&str] = &["play", "search", "google", "find", "look", "open", "navigate"];

/// "Tap OK" is about a button.
const FINGERS: &[&str] = &["tap", "press", "click", "touch", "select", "choose", "long", "double"];

const RULES: &[(&str, &str)] = &[
    // Chats
    ("open/show/go/take/bring (me) (to) (my/the) *'s whatsapp (chat)", "open *'s chat"),
    ("open/show/go/take/bring (me) (to) (my/the) whatsapp chat with/of *", "open chat with *"),
    ("open/show/go/take/bring (me) (up) (to) (my/the) chat/conversation with/of *", "open chat with *"),
    ("open/show/go/take/bring (me) (up) (to) (my/the) *'s chat/conversation", "open *'s chat"),
    ("(my) *'s chat", "open *'s chat"),
    ("open/show (me) (the) *'s chat on/in whatsapp", "open *'s chat"),
    ("wish * a ...", "message * saying ..."),
    ("wish * ...", "message * saying ..."),
    ("what is/was the last message from/of/by *", "read the last message from *"),
    ("whats the last message from/of/by *", "read the last message from *"),
    ("whatsapp open/kholo", "open whatsapp"),
    ("show/go/take/bring (me) (up) (to) (my/the) * chat", "open * chat"),
    ("send (a/an) whatsapp (message) to * saying/that ...", "message * saying ..."),
    ("send * a whatsapp (message) saying/that ...", "message * saying ..."),
    ("say ... to *", "send ... to *"),
    ("reply to him/her/them saying/that ...", "reply that ..."),
    ("write/reply to * saying/that ...", "message * saying ..."),
    ("write to * ...", "message * ..."),
    ("read (me) (out) (the) (last/latest) messages/message from/of/by *", "read the last message from *"),
    ("what did * send/write/text (me)", "what did * say"),
    ("what does it say in the last message", "read the last message"),
    ("what is/was the last message", "read the last message"),
    ("whats the last message", "read the last message"),
    ("read (me) (out) (the/my) last/latest message", "read the last message"),
    // Typing
    ("write down ...", "type ..."),
    ("undo/remove/delete/erase (that/it/this)", "delete that"),
    ("remove/delete/erase the last word/words/sentence", "delete that"),
    ("clear/remove/erase/delete everything/all", "delete everything"),
    ("clear/remove/erase/delete (all) the/of text/message", "delete everything"),
    ("clear/remove/erase/delete all (of) the text", "delete everything"),
    ("clear it (all)", "delete everything"),
    // Tapping
    ("(tap/click/press/select/choose) (on) (the) number *", "tap *"),
    ("tap/click/press/select/choose/touch (on) (the) * button/icon/option", "tap *"),
    ("hit (on) (the) * button/icon/option", "tap *"),
    // Moving about
    ("move/page/go/keep (scroll/scrolling) down (a) (page)", "scroll down"),
    ("move/page/go/keep (scroll/scrolling) up (a) (page)", "scroll up"),
    ("scroll it/this up", "scroll up"),
    ("scroll it/this down", "scroll down"),
    ("move/go/scroll (a) (little/bit) (further) down (a) little/bit", "scroll down a little"),
    ("move/go/scroll (a) (little/bit) (further) up (a) little/bit", "scroll up a little"),
    ("go/take/move (me) (all) (the) (way) to the top/start/beginning (of) (the) (page)", "scroll to the top"),
    ("go/take/move (me) (all) (the) (way) to the bottom/end (of) (the) (page)", "scroll to the bottom"),
    ("go/move all the way up", "scroll to the top"),
    ("go/move all the way down", "scroll to the bottom"),
    ("take/bring me back", "go back"),
    ("one/a step/page/screen back", "go back"),
    ("go (back) to (the) last/previous page/screen", "go back"),
    ("(turn/switch) (the/my) screen off", "lock the phone"),
    ("turn/switch off the/my screen/display", "lock the phone"),
    ("what/any/which (new) notifications (do/did) (i) (have/get) (got)", "open notifications"),
    ("volume/sound high/higher/more/full/plus", "volume up"),
    ("volume/sound low/lower/less/minus", "volume down"),
    ("increase/raise (the/my) screen/display brightness", "brightness up"),
    ("lower/reduce/decrease (the/my) screen/display brightness", "brightness down"),
    ("brightness high/higher/more/full/plus", "brightness up"),
    ("brightness low/lower/less/minus", "brightness down"),
    ("turn/make (the/my) brightness up/higher", "brightness up"),
    ("turn/make (the/my) brightness down/lower", "brightness down"),
    ("return/go/take/bring/show (me) (back) (to) (the) home (screen) (page)", "go home"),
    ("show/open (me) (my/the) recent/recently/running (used) apps", "recent apps"),
    ("show/open/check/see/pull (me) (down) (my/the) notifications/notification", "open notifications"),
    ("show/open/pull (me) (down) (my/the) quick settings", "open quick settings"),
    ("show/give/display (me) (the) numbers", "show numbers"),
    ("paste (the/this/that) (text) (here)", "paste"),
    ("do a coin flip/toss", "flip a coin"),
    ("take/grab/capture (a/the) screen shot", "take a screenshot"),
    ("grab/get/capture (a/the) screenshot", "take a screenshot"),
    // Sound and light
    ("make it/this/that louder", "volume up"),
    ("make it/this/that quieter/softer", "volume down"),
    ("(its/thats) (it) (is) too loud", "volume down"),
    ("(its/thats) (it) (is) too quiet", "volume up"),
    ("put (the/my) phone on mute/silent", "mute"),
    ("raise/increase/up (the) volume/sound", "volume up"),
    ("lower/reduce/decrease (the) volume/sound", "volume down"),
    ("make the volume/sound higher/louder", "volume up"),
    ("make the volume/sound lower/quieter", "volume down"),
    ("turn it/this up", "volume up"),
    ("turn it/this down", "volume down"),
    ("volume/sound up/higher a/little/more (little/bit) (bit/more)", "volume up"),
    ("volume/sound down/lower a/little/more (little/bit) (bit/more)", "volume down"),
    ("make it/this/that brighter", "brightness up"),
    ("make it/this/that darker/dimmer", "brightness down"),
    ("raise/increase (the) brightness", "brightness up"),
    ("lower/reduce/decrease (the) brightness", "brightness down"),
    ("i need the flashlight/torch/light on", "turn on the flashlight"),
    ("i need the/a/some flashlight/torch/light", "turn on the flashlight"),
    // Questions
    ("(tell/do) (me/you) (know) what time it is (now)", "what time is it"),
    ("(tell/do) (me/you) (know) the/what time/times (is) (it) (now)", "what time is it"),
    ("whats/what (is) the time (right) (now)", "what time is it"),
    ("time", "what time is it"),
    ("how much battery/charge is/do (left/i) (have/remaining) (left)", "battery level"),
    ("whats/what/check/tell/show (is) (me) (my/the) battery/charge (percentage/level/status)", "battery level"),
    ("battery percentage/status", "battery level"),
    ("whats/what/hows/how (is) the weather (like) (outside) (today/now)", "what is the weather"),
    ("tell/show/check (me) (about) the weather (today/now)", "what is the weather"),
    ("(tell/show/check) (me) (about) (whats/what/hows/how) (is) (the) (current) weather/temperature (like) (right) (today/now) in/at/of/for (the) * (right) (today/now)", "what is the weather in *"),
    ("(tell) (me) (is) (it) hot/cold/raining/sunny/warm/snowing (right) (today/now) in/at (the) * (right) (today/now)", "what is the weather in *"),
    ("how hot/cold/warm is it (right) (today/now) in/at (the) * (right) (today/now)", "what is the weather in *"),
    ("will it rain (today/now/tonight)", "what is the weather"),
    ("is it hot/cold/raining/sunny/warm (outside) (today/now)", "what is the weather"),
    ("is it/there going to/be (to) rain (today/now/tonight)", "what is the weather"),
    ("do/should i need/take an umbrella (today)", "what is the weather"),
    // Music
    ("start/continue/resume/put (on) (the/some) music/song/songs/playing", "play music"),
    ("keep/continue playing (it)", "play music"),
    ("pause/stop (it) (the/this) (music/song/video) playing", "pause the music"),
    ("pause/stop the/this video/music/song", "pause the music"),
    ("pause it/this/that", "pause the music"),
    ("play/skip/go/change (to) (the) next/another one/song/track/music", "next song"),
    ("play something else", "next song"),
    ("play/go (back) (to) (the) previous/last one/song/track", "previous song"),
    // Opening, calling and looking up
    ("open/launch/start/bring (up) the * app/application", "open *"),
    ("open/launch/start/bring (up) * application", "open *"),
    ("open/bring up *", "open *"),
    ("shut up", "stop"),
    ("get me *", "show me *"),
    ("shut (down) *", "close *"),
    ("* open", "show me *"),
    ("* close", "close *"),
    ("close/quit/exit down *", "close *"),
    ("close/quit/exit the/this app/application", "close this app"),
    ("make/place/give a call to *", "call *"),
    ("give * a call/ring", "call *"),
    ("make a phone call to *", "call *"),
    ("search (on) youtube for ...", "search for ... on youtube"),
    ("search (on) the web/internet/net for ...", "search for ..."),
    ("google search (for) ...", "search for ..."),
    ("look for ...", "search for ..."),
    ("find ... on youtube/google/amazon/flipkart/spotify", "search for ... on +"),
    ("find/search/get/show/tell (me) (for) (the) location/way/route/path/road/direction/directions to/of/for ... and start/begin/do (the) navigating/navigation (to) (it/there/this)", "navigate to ..."),
    ("find/search/locate (me) (for) ... and start/begin (the) navigating/navigation (to) (it/there)", "navigate to ..."),
    ("find/search/locate ... and navigate/take/guide (me) (to) (it/there)", "navigate to ..."),
    ("find/get/show/tell (me) (the) location/way/route/path/road to ...", "navigate to ..."),
    ("start/begin (the) navigating/navigation to/for ...", "navigate to ..."),
    ("lead/bring me to ...", "navigate to ..."),
    ("navigate/direct/guide me to ...", "navigate to ..."),
    ("give/show/get (me) (the) directions/direction/way/route to/for ...", "navigate to ..."),
    ("how to/do/can (i) go/get/reach to ...", "navigate to ..."),
    ("how to/do/can (i) reach ...", "navigate to ..."),
    // Timers
    ("set/start/put/create/make (a/an) * minute/minutes timer", "timer * minutes"),
    ("set/start/put/create/make (a/an) * hour/hours timer", "timer * hours"),
    ("set/start/put/create/make (a/an) * second/seconds timer", "timer * seconds"),
    ("* minute/minutes timer", "timer * minutes"),
    ("set/start/put/create/make (a/the) timer for/of ...", "timer ..."),
    // The pet
    ("thats all/it (for) (now)", "stop listening"),
    ("stop it/that/this", "stop"),
];

/// A name is no longer than this.
const LONGEST_NAME: usize = 4;

type Found = Vec<(&'static str, (usize, usize))>;

/// Where each sign of `pattern` was found in `words`, if it fits as a whole.
fn fit(pattern: &[&'static str], words: &[(&str, String)], at: usize) -> Option<Found> {
    let Some((&part, pattern)) = pattern.split_first() else { return (at == words.len()).then(Vec::new) };
    let left = words.len() - at;
    let most = match part {
        "*" | "*'s" => LONGEST_NAME.min(left),
        "..." => left,
        _ => {
            let maybe = part.strip_prefix('(').and_then(|p| p.strip_suffix(')'));
            let is_here = words.get(at).filter(|(_, w)| maybe.unwrap_or(part).split('/').any(|p| p == w));
            let next = is_here.and_then(|_| fit(pattern, words, at + 1));
            return next.or_else(|| maybe.and_then(|_| fit(pattern, words, at)));
        }
    };
    (1..=most).find_map(|count| {
        let taken = &words[at..at + count];
        let is_joined = part != "..." && taken.iter().any(|(_, w)| w == "and" || w == "then");
        let last = taken[count - 1].0;
        if is_joined || part == "*'s" && !(last.ends_with("'s") || last.ends_with("\u{2019}s")) {
            return None;
        }
        let mut found = fit(pattern, words, at + count)?;
        found.push((part, (at, at + count)));
        Some(found)
    })
}

fn reword(raw: &[&str]) -> Option<String> {
    let words: Vec<(&str, String)> = raw.iter().map(|w| (*w, norm(w))).collect();
    RULES.iter().find_map(|(pattern, plain)| {
        let pattern: Vec<&str> = pattern.split(' ').collect();
        let found = fit(&pattern, &words, 0)?;
        let put = |part: &str| match part {
            "+" => (*raw.last().expect("it fits")).to_owned(),
            part => found.iter().find(|(sign, _)| *sign == part).map_or(part.to_owned(), |(_, (from, to))| raw[*from..*to].join(" ")),
        };
        Some(plain.split(' ').map(put).collect::<Vec<_>>().join(" "))
    })
}

/// How many words at the start are only habit, but never all of them.
pub(crate) fn lead(words: &[String]) -> usize {
    longest(LEADS, |lead| words.len() > lead.len() && lead.iter().zip(words).all(|(a, b)| a == b))
}

fn tail(words: &[String], of: &[&str]) -> usize {
    longest(of, |tail| words.len() > tail.len() && tail.iter().rev().zip(words.iter().rev()).all(|(a, b)| a == b))
}

fn longest(of: &[&str], fits: impl Fn(&[&str]) -> bool) -> usize {
    of.iter().map(|p| p.split(' ').collect::<Vec<_>>()).filter(|p| fits(p)).map(|p| p.len()).max().unwrap_or(0)
}

/// One request in plain wording. `raw` is without the words that call the pet.
pub(crate) fn plain(raw: &[&str]) -> String {
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let first = words.first().map_or("", String::as_str);
    let mut end = words.len();
    let is = |of: &[&str]| of.contains(&first);
    loop {
        // "send it now", but not "type I am coming now".
        let is_own = is(OWN_WORDS) && !(first == "send" && words.get(1).is_some_and(|w| ["it", "this", "that", "now", "please"].contains(&w.as_str())));
        let more = if is(FINGERS) || is(OWN_NAMES) && end > 3 { 0 } else { tail(&words[..end], MORE_TAILS) };
        let cut = if is_own { 0 } else { more.max(tail(&words[..end], TAILS)) };
        if cut == 0 {
            break;
        }
        end -= cut;
    }
    reword(&raw[..end]).unwrap_or_else(|| raw[..end].join(" "))
}

/// "three times" or "twice" at the end: how often, and how many words say so.
pub(crate) fn times(words: &[String]) -> Option<(usize, usize)> {
    const COUNTS: [&str; 11] = ["", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"];
    let count = |w: &String| COUNTS.iter().position(|c| c == w).or_else(|| w.parse().ok()).filter(|n| (1..=10).contains(n));
    match words {
        [.., _, w] if w == "twice" => Some((2, 1)),
        [.., _, n, w] if w == "times" || w == "time" => Some((count(n)?, 2)),
        _ => None,
    }
}

/// "Find India Gate and start navigating" is one request, though it sounds like two.
pub(crate) fn way(raw: &[&str]) -> Option<String> {
    const ENDS: [&str; 6] = ["navigating", "navigation", "navigate", "there", "it", "this"];
    let words: Vec<String> = raw.iter().map(|w| norm(w)).collect();
    let is_one = words.last().is_some_and(|w| ENDS.contains(&w.as_str())) && words.iter().any(|w| w == "and");
    is_one.then(|| plain(raw)).filter(|way| way.starts_with("navigate to ") && !way.contains(" and "))
}

/// Words that turn a request into its opposite.
const OPPOSITES: [(&[&str], &[&str]); 10] = [
    (&["stop", "pause", "dont"], &["play", "start", "resume", "continue"]),
    (&["stop", "end", "cancel", "exit"], &["start", "begin"]),
    (&["on"], &["off"]),
    (&["up", "increase", "raise", "louder", "brighter"], &["down", "decrease", "reduce", "lower", "quieter", "darker"]),
    (&["next"], &["previous", "last"]),
    (&["open", "show", "launch"], &["close", "hide", "quit", "exit"]),
    (&["mute"], &["unmute"]),
    (&["in"], &["out"]),
    (&["volume", "sound"], &["brightness"]),
    (&["sleep"], &["wake"]),
];

/// Whether they ask for opposite things, however alike they sound.
pub(crate) fn contradict(words: &[String], phrase: &str) -> bool {
    let said = |of: &[&str]| words.iter().any(|w| of.contains(&w.as_str()));
    let means = |of: &[&str]| phrase.split(' ').any(|w| of.contains(&w));
    OPPOSITES.iter().any(|(a, b)| said(a) && !said(b) && means(b) && !means(a) || said(b) && !said(a) && means(a) && !means(b))
}
