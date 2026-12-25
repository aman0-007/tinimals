//! Hindi and Hinglish requests, put into the English ones that the rest of
//! the crate understands. Words are compared by how they sound, so it does not
//! matter how they are spelled, nor in which script.

use crate::voice::{norm, spoken_words};

/// English words as Hindi speech recognition writes them.
const BORROWED: [(&str, &str); 61] = [
    ("व्हाट्सएप", "whatsapp"), ("व्हाट्सऐप", "whatsapp"), ("वॉट्सऐप", "whatsapp"), ("वाट्सएप", "whatsapp"), ("व्हाट्सप्प", "whatsapp"),
    ("यूट्यूब", "youtube"), ("इंस्टाग्राम", "instagram"), ("फेसबुक", "facebook"), ("फ़ेसबुक", "facebook"), ("कैमरा", "camera"),
    ("क्रोम", "chrome"), ("गूगल", "google"), ("मैप्स", "maps"), ("मैप", "maps"), ("गैलरी", "gallery"), ("सेटिंग्स", "settings"),
    ("सेटिंग", "settings"), ("फोन", "phone"), ("फ़ोन", "phone"), ("मैसेज", "message"), ("मेसेज", "message"), ("चैट", "chat"),
    ("स्क्रॉल", "scroll"), ("टाइमर", "timer"), ("फोटो", "photo"), ("फ़ोटो", "photo"), ("सेल्फी", "selfie"), ("सेल्फ़ी", "selfie"),
    ("टॉर्च", "torch"), ("टार्च", "torch"), ("फ्लैशलाइट", "flashlight"), ("लाइट", "light"), ("बैटरी", "battery"), ("वॉल्यूम", "volume"),
    ("साउंड", "sound"), ("होम", "home"), ("ओपन", "open"), ("क्लोज", "close"), ("क्लोज़", "close"), ("सेंड", "send"), ("टाइप", "type"),
    ("ऑन", "on"), ("ऑफ", "off"), ("ऑफ़", "off"), ("क्लिक", "click"), ("टैप", "tap"), ("स्क्रीनशॉट", "screenshot"), ("नंबर", "numbers"),
    ("नोटिफिकेशन", "notifications"), ("डिलीट", "delete"), ("म्यूट", "mute"), ("टाइम", "time"), ("मिनट", "minute"), ("ऐप", "app"),
    ("ऐप्स", "apps"), ("डांस", "dance"), ("स्टॉप", "stop"), ("स्क्रीन", "screen"), ("फोकस", "focus"), ("फ़ोकस", "focus"), ("मोड", "mode"),
];

const CONSONANTS: [(char, &str); 34] = [
    ('क', "k"), ('ख', "kh"), ('ग', "g"), ('घ', "gh"), ('ङ', "n"), ('च', "ch"), ('छ', "chh"), ('ज', "j"), ('झ', "jh"), ('ञ', "n"),
    ('ट', "t"), ('ठ', "th"), ('ड', "d"), ('ढ', "dh"), ('ण', "n"), ('त', "t"), ('थ', "th"), ('द', "d"), ('ध', "dh"), ('न', "n"),
    ('प', "p"), ('फ', "ph"), ('ब', "b"), ('भ', "bh"), ('म', "m"), ('य', "y"), ('र', "r"), ('ल', "l"), ('व', "v"), ('श', "sh"),
    ('ष', "sh"), ('स', "s"), ('ह', "h"), ('ळ', "l"),
];

const VOWELS: [(char, &str); 24] = [
    ('अ', "a"), ('आ', "a"), ('इ', "i"), ('ई', "i"), ('उ', "u"), ('ऊ', "u"), ('ऋ', "ri"), ('ए', "e"), ('ऐ', "ai"), ('ओ', "o"),
    ('औ', "au"), ('ऑ', "o"), ('ा', "a"), ('ि', "i"), ('ी', "i"), ('ु', "u"), ('ू', "u"), ('ृ', "ri"), ('े', "e"), ('ै', "ai"),
    ('ो', "o"), ('ौ', "au"), ('ॉ', "o"), ('ॅ', "e"),
];

/// "राहुल" to "rahul". Everything that is not Devanagari stays as it is.
pub(crate) fn romanize(text: &str) -> String {
    let find = |table: &[(char, &'static str)], c: char| table.iter().find(|(from, _)| *from == c).map(|(_, to)| *to);
    let letters: Vec<char> = text.chars().filter(|c| *c != '\u{93c}').collect();
    let mut out = String::new();
    for (i, &c) in letters.iter().enumerate() {
        if let Some(sound) = find(&CONSONANTS, c) {
            out.push_str(sound);
            // An "a" is not written, and not said at the end of a word.
            let next = letters.get(i + 1);
            if next.is_some_and(|n| find(&CONSONANTS, *n).is_some() || "ंँअआइईउऊएऐओऔ".contains(*n)) {
                out.push('a');
            }
        } else if let Some(sound) = find(&VOWELS, c) {
            out.push_str(sound);
        } else {
            match c {
                'ं' | 'ँ' => out.push('n'),
                '्' | '।' => {}
                '०'..='९' => out.push((b'0' + (c as u32 - '०' as u32) as u8) as char),
                c => out.push(c),
            }
        }
    }
    out
}

/// How a word sounds, whether it was written "neeche", "niche" or "नीचे".
pub(crate) fn sound(word: &str) -> String {
    let word = norm(&romanize(word)).replace("ee", "i").replace("oo", "u").replace("ph", "f");
    let mut out = String::new();
    for c in word.chars() {
        let c = match c {
            'w' => 'v',
            'z' => 'j',
            'q' => 'k',
            c => c,
        };
        let last = out.chars().last();
        let is_breath = c == 'h' && last.is_some_and(|l| !"aeiouc".contains(l));
        if last != Some(c) && !is_breath {
            out.push(c);
        }
    }
    out
}

struct Word<'a> {
    raw: &'a str,
    /// In Latin letters.
    latin: String,
    sound: String,
}

impl<'a> Word<'a> {
    fn new(raw: &'a str) -> Self {
        let clean = raw.trim_matches(|c: char| c.is_ascii_punctuation() || c == '।');
        let borrowed = BORROWED.iter().find(|(hindi, _)| *hindi == clean).map(|(_, english)| (*english).to_owned());
        let latin = borrowed.unwrap_or_else(|| romanize(clean));
        Self { raw, sound: sound(&latin), latin }
    }

    fn is(&self, of: &str) -> bool {
        of.split(' ').any(|w| sound(w) == self.sound)
    }
}

/// "to", after a name.
const KO: &str = "ko";
const DO: &str = "karo kar karna kariye kijiye kardo kare karen";
const OPEN: &str = "kholo khol kholna kholiye kholdo";
const SEND: &str = "bhejo bhej bhejna bhejdo bhejiye";
const SPEAK: &str = "bolo bol kaho likho likh batao";
const GO: &str = "jao ja jaao chalo aao jaiye";
const HERE: &str = "ye yeh is ise isko app";
const LIGHT: &str = "torch flashlight light batti lait";
const SOUND: &str = "awaaz awaz volume sound";
const DOWN: &str = "neeche nichey";
const UP: &str = "upar uper oopar";
const HINT: &str = "zara jara please plz jaldi ab abhi mera meri mere";

/// Only words that are surely not English.
const HINDI: &str = "karo karna kariye kijiye kardo kholo khol kholna kholiye kholdo bhejo bhej bhejna bhejdo bhejiye bolo kaho likho \
    batao jao jaao jaiye chalo aao neeche nichey upar uper oopar peeche wapas vapas jalao jalado bujhao band chalu chalao shuru khatam dabao dabaye \
    khincho kheecho khicho kheench nikalo padho sunao suno sunna sunte dikhao mitao hatao badhao badha ghatao ruko rukja chup nacho \
    naacho kudo khao ghumo palto khelo dahado hilao uchalo mausam mosam barish baarish gana gaana gaane bajao baja agla pichla sikka kitne kitni kitna baje samay lagao yaad haan nahi nahin mat rehne bas lo naya naye uthao kaato";

const NUMBERS: [(&str, u32); 19] = [
    ("ek", 1), ("do", 2), ("teen", 3), ("char", 4), ("chaar", 4), ("paanch", 5), ("chhe", 6), ("chah", 6), ("saat", 7), ("aath", 8),
    ("nau", 9), ("das", 10), ("gyarah", 11), ("barah", 12), ("pandrah", 15), ("bees", 20), ("pachees", 25), ("tees", 30), ("chalis", 40),
];

fn number(word: &Word) -> Option<u32> {
    let known = NUMBERS.iter().find(|(name, _)| sound(name) == word.sound).map(|(_, n)| *n);
    known.or_else(|| word.latin.parse().ok())
}

/// The English for a Hindi or mixed sentence, or None if it is not one.
pub fn in_english(text: &str) -> Option<String> {
    let raw = spoken_words(text);
    let words: Vec<Word> = raw.iter().map(|w| Word::new(w)).collect();
    if !words.iter().any(is_hindi) {
        return None;
    }
    // "type main aa raha hoon": what follows is to be written as it is.
    let is_order = words[0].is("type write send tell message text change replace");
    if is_order && !words.get(1).is_some_and(|w| w.is(DO) || w.is(SEND) || w.is("padho sunao dikhao")) {
        return None;
    }
    // The user's own words may well contain an "aur".
    if words.iter().any(|w| w.is(KO) || w.is("likho likh type yaad")) {
        return clause(&words);
    }
    let parts = words.split(|w| w.is("aur phir fir and then")).filter(|part| !part.is_empty());
    let parts = parts.map(|part| {
        let is_english = !part.iter().any(is_hindi);
        if is_english { Some(join(part)) } else { clause(part) }
    });
    parts.collect::<Option<Vec<_>>>().map(|parts| parts.join(", then "))
}

fn is_hindi(word: &Word) -> bool {
    word.is(HINDI) || !word.raw.is_ascii() && word.raw.chars().any(|c| ('\u{900}'..='\u{97f}').contains(&c))
}

fn join(words: &[Word]) -> String {
    words.iter().map(|w| w.latin.as_str()).collect::<Vec<_>>().join(" ")
}

fn as_heard(words: &[Word]) -> String {
    words.iter().map(|w| w.raw).collect::<Vec<_>>().join(" ")
}

/// A name begins with a capital letter, as speech recognition writes it.
fn person(words: &[Word]) -> String {
    let words = if words.len() > 1 && words[0].is("mera meri mere") { &words[1..] } else { words };
    let capital = |w: &Word| w.latin.chars().take(1).flat_map(char::to_uppercase).chain(w.latin.chars().skip(1)).collect::<String>();
    words.iter().map(capital).collect::<Vec<_>>().join(" ")
}

/// One request. The verb comes last in Hindi.
fn clause(words: &[Word]) -> Option<String> {
    let whole = words.iter().map(|w| w.sound.as_str()).collect::<Vec<_>>().join(" ");
    let says = |of: &[&str]| of.iter().any(|p| p.split(' ').map(sound).collect::<Vec<_>>().join(" ") == whole);
    // These can send a message, so only exactly these.
    if says(&["haan", "haan ji", "ji haan", "haan bhejo", "haan bhej do"]) {
        return Some("yes".into());
    }
    if says(&["nahi", "nahin", "ji nahi", "mat bhejo", "nahi bhejo", "nahi mat bhejo", "rehne do"]) {
        return Some("no".into());
    }
    if let Some(message) = message(words) {
        return Some(message);
    }
    if words[0].is("likho") && words.len() > 1 {
        return Some(format!("type {}", as_heard(&words[1..])));
    }
    let polite = words.iter().take_while(|w| w.is(HINT)).count();
    let mut end = words.len();
    while end > polite + 1 && words[end - 1].is("do de dena dijiye na please zara diya") {
        end -= 1;
    }
    let words = &words[polite.min(end - 1)..end];
    let has = |of: &str| words.iter().any(|w| w.is(of));
    let (last, before) = words.split_last()?;
    let (verb, object) = match before.split_last() {
        Some((verb, object)) if last.is(DO) => (verb, object),
        _ => (last, before),
    };
    focus(words).or_else(|| reminder(words)).or_else(|| simple(words, &has)).or_else(|| on_object(verb, object, last.is(DO)))
}

/// Requests told by the words in them, in whatever order.
fn simple(words: &[Word], has: &dyn Fn(&str) -> bool) -> Option<String> {
    let is = |text: &str| Some(text.to_owned());
    let is_off = has("band off mat bas");
    if has("sunna suno sunte") {
        return is(if is_off { "stop listening" } else { "start listening" });
    }
    if has("mausam mosam") || has("barish baarish") && has("ho rahi hai kya") {
        return is("what is the weather");
    }
    if has("gana gaana gaane music song") {
        let named: Vec<&str> = words.iter().filter(|w| !w.is("gana gaana gaane music song ka ke ki wala koi ek bajao baja chalao chalu karo kar lagao sunao play")).map(|w| w.raw).collect();
        return match () {
            () if has("agla agle next") => is("next song"),
            () if has("pichla pichle previous") => is("previous song"),
            () if is_off || has("roko ruko pause stop") => is("pause the music"),
            () if !has("bajao baja chalao chalu lagao sunao play") => None,
            () if named.is_empty() => is("play music"),
            () => Some(format!("play {}", named.join(" "))),
        };
    }
    if has("pasa paasa") {
        return is("roll a dice");
    }
    if has("phone call fon") && has("uthao utha uthaao") {
        return is("answer the call");
    }
    if has("phone call fon") && has("kaato kato kaat kaatdo kat") {
        return is("reject the call");
    }
    if has("naye naya koi") && has("message messages msg") && has("aaya aaye hai hain") {
        return is("any new messages");
    }
    if has("sikka") {
        return is("flip a coin");
    }
    if has(SOUND) {
        return match () {
            () if has("badhao badha tez zyada up upar") => is("volume up"),
            () if has("kam ghatao dheere down neeche") => is("volume down"),
            () if is_off || has("mute") => is("mute"),
            () if has("chalu on wapas") => is("unmute"),
            () => None,
        };
    }
    if has("kitne kitna kya batao") && has("baje time samay") {
        return is("what time is it");
    }
    if has("battery") && has("kitni kitna batao bachi") {
        return is("battery level");
    }
    if has("photo foto tasveer selfie screenshot") && has("khincho kheecho khicho kheench lo le nikalo click karo") {
        return is(if has("selfie") { "take a selfie" } else if has("screenshot") { "take a screenshot" } else { "take a photo" });
    }
    let small = "scroll karo kar jao ja thoda thora sabse ekdum page ko par pe ki taraf side aur swipe";
    if words.iter().all(|w| w.is(DOWN) || w.is(UP) || w.is("left right baaye daaye") || w.is(small)) && !has("wapas") {
        let toward = match () {
            () if has(DOWN) => "down",
            () if has(UP) => "up",
            () if has("left baaye") => "left",
            () if has("right daaye") => "right",
            () => return None,
        };
        let far = match toward {
            _ if has("thoda thora") => " a little",
            "down" if has("sabse ekdum") => " to the bottom",
            "up" if has("sabse ekdum") => " to the top",
            _ => "",
        };
        return Some(format!("scroll {toward}{far}"));
    }
    if words.len() <= 3 && has("ruko rukja ruk chup bas") {
        return is("stop");
    }
    None
}

/// A verb and what it is about, as in "WhatsApp kholo" or "WhatsApp band karo".
fn on_object(verb: &Word, object: &[Word], is_done: bool) -> Option<String> {
    let is = |text: &str| Some(text.to_owned());
    let about = |of: &str| object.iter().any(|w| w.is(of));
    // "Rahul ki", "send par", "WhatsApp ko".
    let named = || {
        let end = object.iter().rposition(|w| !w.is("ko par pe ki ka ke ek wala wali")).map_or(0, |i| i + 1);
        let start = object[..end].iter().take_while(|w| w.is(HINT)).count();
        &object[start..end]
    };
    let is_light = about(LIGHT);
    let starts = is_done && verb.is("open start launch on");
    if verb.is(OPEN) || verb.is("chalu chalao jalao jala jalado dikhao") || starts {
        if is_light {
            return is("turn on the flashlight");
        }
        if about("numbers number") {
            return is("show numbers");
        }
        if about("notifications notification") {
            return is("show notifications");
        }
        if about("trick kartab") {
            return is("do your trick");
        }
        if object.last().is_some_and(|w| w.is("chat")) {
            let end = object.iter().rposition(|w| !w.is("ki ka ke chat")).map(|i| i + 1)?;
            return Some(format!("open {}'s chat", person(&object[..end])));
        }
        return (!named().is_empty() && !verb.is("jalao jala jalado")).then(|| format!("open {}", join(named())));
    }
    if verb.is("band bujhao bujha bandh") || is_done && verb.is("close off") {
        return match () {
            () if is_light => is("turn off the flashlight"),
            () if about("sab sabhi saare sare") => is("close all apps"),
            () if about("notifications notification") => is("close notifications"),
            () if about("screen") => is("lock the phone"),
            () if named().is_empty() => is("stop"),
            () if named().iter().all(|w| w.is(HERE)) => is("close this app"),
            () => Some(format!("close {}", join(named()))),
        };
    }
    if verb.is(GO) || about("peeche wapas") || verb.is("peeche wapas") {
        return match () {
            () if about("app") && about("pichli pichle pichla") => is("previous app"),
            () if about("peeche wapas pichli pichle pichla") || verb.is("peeche wapas") => is("go back"),
            () if about("home ghar") => is("go home"),
            () if about("so sone") => is("go to sleep"),
            () => None,
        };
    }
    if verb.is("dabao dabaye daba") || is_done && verb.is("click tap press") {
        let what = named();
        let label = match what {
            [] => return None,
            [one] => number(one).map_or_else(|| one.latin.clone(), |n| n.to_string()),
            more => join(more),
        };
        return Some(format!("tap {label}"));
    }
    if verb.is("likho likh") || is_done && verb.is("type") {
        return (!object.is_empty()).then(|| format!("type {}", as_heard(object)));
    }
    if (verb.is(SEND) || is_done && verb.is("send")) && object.iter().all(|w| w.is("message msg ye yeh ise isko")) {
        return is("send it");
    }
    if verb.is("padho padh sunao batao") && about("message messages chat") {
        let from = object.iter().position(|w| w.is("ka ke ki")).filter(|&at| at > 0 && !object[0].is("aakhri akhri last"));
        return Some(from.map_or("read the last message".into(), |at| format!("read the last message from {}", person(&object[..at]))));
    }
    if verb.is("mitao mita hatao hata") || is_done && verb.is("delete clear") {
        return is(if about("sab sabkuch pura poora") { "delete everything" } else { "delete that" });
    }
    for (verbs, english) in [
        ("nacho naacho nach dance", "dance"),
        ("kudo kud jump", "jump"),
        ("khao kha", "eat something"),
        ("ghumo palto palti", "roll over"),
        ("khelo khel", "play ball"),
        ("dahado garjo trick kartab", "do your trick"),
        ("hilao namaste", "wave"),
    ] {
        if verb.is(verbs) && object.len() <= 2 {
            return is(english);
        }
    }
    None
}

/// "Rahul ko bolo ki main aa raha hoon", "Mom ko message bhejo", "Mom ko hello bhej do".
fn message(words: &[Word]) -> Option<String> {
    let ko = words.iter().take(4).position(|w| w.is(KO)).filter(|&at| at > 0 && !words[0].is(HERE) && !words[0].is("mujhe"))?;
    let rest = &words[ko + 1..];
    let is_verb = |w: &Word| w.is(SEND) || w.is(SPEAK) || w.is("send");
    let is_noun = |w: &Word| w.is("message msg text whatsapp");
    let to = person(&words[..ko]);
    let noun = rest.iter().take_while(|w| is_noun(w) || w.is("ek")).count();
    let verbs = rest[noun..].iter().take_while(|w| is_verb(w) || w.is("do dena dijiye") || noun > 0 && w.is(DO)).count();
    let write = |text: &[Word]| match text {
        [] => format!("open {to}'s chat"),
        text if text.iter().all(|w| w.is("photo foto tasveer ye yeh wo woh")) && text.iter().any(|w| w.is("photo foto tasveer")) => format!("send the photo to {to}"),
        text => format!("message {to} saying {}", as_heard(text)),
    };
    if verbs > 0 {
        let text = &rest[noun + verbs..];
        return Some(write(if text.first().is_some_and(|w| w.is("ki")) { &text[1..] } else { text }));
    }
    let end = rest.iter().rposition(|w| !w.is("do dena dijiye karo")).map(|i| i + 1)?;
    (is_verb(&rest[end - 1])).then(|| {
        let text = &rest[noun..end - 1];
        write(if text.last().is_some_and(is_noun) { &text[..text.len() - 1] } else { text })
    })
}

/// "10 minute ke liye focus mode chalu karo", "focus mode band karo".
fn focus(words: &[Word]) -> Option<String> {
    let has = |of: &str| words.iter().any(|w| w.is(of));
    if !has("focus") {
        return None;
    }
    if has("band khatam ruko roko off") {
        return Some("stop focus mode".into());
    }
    let time = words.windows(2).find_map(|w| Some((number(&w[0])?, &w[1])).filter(|(_, unit)| unit.is("minute ghante ghanta second")));
    let time = time.map(|(count, unit)| match () {
        () if unit.is("minute") => format!(" for {count} minutes"),
        () if unit.is("second") => format!(" for {count} seconds"),
        () => format!(" for {count} hours"),
    });
    has("chalu shuru lagao chalao karo karna kardo").then(|| format!("start focus mode{}", time.unwrap_or_default()))
}

/// "10 minute ka timer lagao", "5 baje dawai lena yaad dilana".
fn reminder(words: &[Word]) -> Option<String> {
    let has = |of: &str| words.iter().any(|w| w.is(of));
    let is_timer = has("timer");
    if !is_timer && !has("yaad") {
        return None;
    }
    let at = words.windows(2).position(|w| number(&w[0]).is_some() && w[1].is("minute ghante ghanta baje second"))?;
    let (count, unit) = (number(&words[at])?, &words[at + 1]);
    let (unit, is_clock) = match () {
        () if unit.is("minute") => ("minutes", false),
        () if unit.is("second") => ("seconds", false),
        () if unit.is("baje") => ("", true),
        () => ("hours", false),
    };
    if is_timer {
        return (!is_clock).then(|| format!("timer {count} {unit}"));
    }
    let extra = "mujhe yaad dilana dilao dila dena do karana karao mein me baad subah sham shaam raat dopahar ko ki kal";
    let what: Vec<Word> = words.iter().enumerate().filter(|(i, w)| *i != at && *i != at + 1 && !w.is(extra)).map(|(_, w)| Word::new(w.raw)).collect();
    if what.is_empty() {
        return None;
    }
    let when = match () {
        () if !is_clock => format!("in {count} {unit}"),
        () if has("subah") => format!("at {count} am"),
        () if has("sham shaam raat dopahar") => format!("at {count} pm"),
        () => format!("at {count}"),
    };
    Some(format!("remind me to {} {when}{}", join(&what), if has("kal") { " tomorrow" } else { "" }))
}
