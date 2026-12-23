use deskpet_core::{guess, in_english, is_clear, Lessons};

fn apps() -> Vec<String> {
    ["Camera", "Chrome", "Instagram", "Maps", "WhatsApp", "YouTube"].map(String::from).to_vec()
}

#[test]
fn puts_hindi_into_english() {
    let wrong: Vec<_> = [
        ("WhatsApp kholo", "open WhatsApp"),
        ("व्हाट्सएप खोलो", "open whatsapp"),
        ("hey fox YouTube khol do", "open YouTube"),
        ("instagram open karo", "open instagram"),
        ("whatsapp band karo", "close whatsapp"),
        ("व्हाट्सएप को बंद कर दो", "close whatsapp"),
        ("ye app band karo", "close this app"),
        ("sab band karo", "close all apps"),
        ("neeche karo", "scroll down"),
        ("niche jao", "scroll down"),
        ("नीचे स्क्रॉल करो", "scroll down"),
        ("thoda upar karo", "scroll up a little"),
        ("ऊपर करो", "scroll up"),
        ("sabse neeche jao", "scroll down to the bottom"),
        ("peeche jao", "go back"),
        ("वापस जाओ", "go back"),
        ("home par jao", "go home"),
        ("torch jalao", "turn on the flashlight"),
        ("टॉर्च बंद करो", "turn off the flashlight"),
        ("light chalu karo", "turn on the flashlight"),
        ("photo khincho", "take a photo"),
        ("Mom ko photo bhejo", "send the photo to Mom"),
        ("Rahul ko ye photo bhej do", "send the photo to Rahul"),
        ("एक फोटो खींचो", "take a photo"),
        ("selfie lo", "take a selfie"),
        ("awaaz badhao", "volume up"),
        ("आवाज़ कम करो", "volume down"),
        ("paanch dabao", "tap 5"),
        ("search par click karo", "tap search"),
        ("Rahul ki chat kholo", "open Rahul's chat"),
        ("राहुल की चैट खोलो", "open Rahul's chat"),
        ("Rahul ko message bhejo", "open Rahul's chat"),
        ("Rahul ko bolo ki main aa raha hoon", "message Rahul saying main aa raha hoon"),
        ("राहुल को बोलो कि मैं आ रहा हूँ", "message Rahul saying मैं आ रहा हूँ"),
        ("Mom ko message karo I am late", "message Mom saying I am late"),
        ("Mom ko ghar pahunch gaya bhej do", "message Mom saying ghar pahunch gaya"),
        ("main bahar hoon likho", "type main bahar hoon"),
        ("bhej do", "send it"),
        ("message padho", "read the last message"),
        ("haan", "yes"),
        ("हाँ", "yes"),
        ("nahi", "no"),
        ("मत भेजो", "no"),
        ("ruko", "stop"),
        ("sunna band karo", "stop listening"),
        ("kitne baje hain", "what time is it"),
        ("battery kitni hai", "battery level"),
        ("sikka uchalo", "flip a coin"),
        ("nacho", "dance"),
        ("नाचो", "dance"),
        ("kuch khao", "eat something"),
        ("10 minute ka timer lagao", "timer 10 minutes"),
        ("shaam 5 baje dawai lena yaad dilana", "remind me to dawai lena at 5 pm"),
        ("whatsapp kholo aur neeche karo", "open whatsapp, then scroll down"),
    ]
    .into_iter()
    .map(|(hindi, english)| (hindi, english, in_english(hindi)))
    .filter(|(_, english, got)| got.as_deref() != Some(english))
    .collect();
    assert!(wrong.is_empty(), "{wrong:#?}");
}

#[test]
fn leaves_english_alone() {
    for text in [
        "open WhatsApp", "scroll down", "yes", "no", "type main aa raha hoon", "message Rahul main aa raha hoon", "ha ha",
        "remind me to call mom at 5 pm", "tap 2", "do your trick", "go home", "", "what time is it",
    ] {
        assert_eq!(in_english(text), None, "{text:?}");
    }
}

#[test]
fn guesses_only_what_is_close_and_harmless() {
    let ask = |text: &str| guess(&[text.to_owned()], &apps());
    assert_eq!(ask("clothes whatsapp").as_deref(), Some("close WhatsApp"));
    assert_eq!(ask("whatsapp").as_deref(), Some("open WhatsApp"));
    assert_eq!(ask("open insta gum").as_deref(), Some("open Instagram"));
    for text in ["hello there", "i like foxes", "", "sand it", "how are you doing today my friend and all"] {
        let guess = ask(text);
        assert!(guess.as_deref().is_none_or(|g| !g.contains("send")), "{text:?} {guess:?}");
        assert!(text != "hello there" && text != "i like foxes" || guess.is_none(), "{text:?} {guess:?}");
    }
}

#[test]
fn hurries_only_when_nothing_can_go_wrong() {
    for text in ["go back", "scroll down", "scroll up a little", "torch on", "turn off the flashlight", "stop", "neeche karo", "volume up", "रुको"] {
        assert!(is_clear(text), "{text:?}");
    }
    for text in [
        "scroll", "go", "go back and", "send", "send it", "yes", "haan", "bhej do", "open whatsapp", "type go back", "message Mom go back",
        "lock the phone", "close all apps", "delete everything", "turn", "take a photo",
    ] {
        assert!(!is_clear(text), "{text:?}");
    }
}

#[test]
fn learns_what_it_mishears() {
    let mut lessons = Lessons::default();
    assert!(lessons.teach("Wats up", "WhatsApp"));
    assert!(lessons.teach("raul", "Rahul"));
    assert!(!lessons.teach("no", "open maps") && !lessons.teach("hello", "yes") && !lessons.teach("Same", "same"));
    assert_eq!(lessons.apply("open wats up, then open Raul chat"), "open WhatsApp then open Rahul chat");
    assert!(lessons.teach("raul", "Rahul Sharma"));
    assert_eq!(lessons.describe().len(), 2);
    lessons.forget(0);
    lessons.forget(9);
    assert_eq!(lessons.apply("open wats up"), "open wats up");
}

#[test]
fn asks_for_music_and_the_weather() {
    for (hindi, english) in [
        ("mausam kaisa hai", "what is the weather"),
        ("मौसम कैसा है", "what is the weather"),
        ("gana bajao", "play music"),
        ("gana band karo", "pause the music"),
        ("agla gana bajao", "next song"),
        ("pichla gana", "previous song"),
        ("Kesariya gana bajao", "play Kesariya"),
    ] {
        assert_eq!(in_english(hindi).as_deref(), Some(english), "{hindi}");
    }
}
