//! What may be read of the thing a person points at. The rules are here and know no system; a desktop only
//! says what it sees.
//!
//! A refusal carries no text of the screen. A private window is refused before any of its text is read.

use serde::Serialize;

use crate::desktop::{Answer, Bounds};
use crate::protocol::{Code, Refusal};

/// The thing itself and up to 8 parents.
pub const MAX_ELEMENTS: usize = 9;
const MAX_TEXT: usize = 4_000;
const MAX_TITLE: usize = 200;
const MAX_ADDRESS: usize = 2_048;
/// How much further a text is looked at for a key that begins before the cut.
const PAST_THE_CUT: usize = 512;

/// What is at a place, before any text of it but the window's title was read.
#[derive(Debug, Clone, PartialEq, Eq, Default)]
pub struct Found {
    /// The title Accessibility gives the window.
    pub title: String,
    /// It is a password field, or is inside one.
    pub secure: bool,
    /// It is in a web page.
    pub page: bool,
}

/// One thing on the screen, as Accessibility describes it.
#[derive(Debug, Clone, PartialEq, Eq, Default, Serialize)]
pub struct Element {
    pub role: String,
    pub name: String,
    pub value: String,
    pub description: String,
    pub bounds: Option<[i32; 4]>,
}

impl Element {
    pub fn new(role: &str, bounds: Option<Bounds>) -> Self {
        Self {
            role: role.into(),
            bounds: bounds.map(|b| b.as_array()),
            ..Self::default()
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Default, Serialize)]
pub struct Page {
    pub title: String,
    pub url: String,
}

/// The thing first, then its parents outwards, without the window.
#[derive(Debug, Clone, PartialEq, Eq, Default)]
pub struct Described {
    pub elements: Vec<Element>,
    pub page: Option<Page>,
}

pub fn is_secure(role: &str, subrole: &str) -> bool {
    role == "AXSecureTextField" || subrole == "AXSecureTextField"
}

/// Password managers and the Mac's own password prompts, by a part of the name.
const PRIVATE_APPS: [&str; 11] = [
    "1password",
    "bitwarden",
    "keepass",
    "lastpass",
    "dashlane",
    "enpass",
    "protonpass",
    "keeper",
    "pinentry",
    "com.apple.coreservices.uiagent",
    "com.apple.localauthentication",
];
/// The same, by the whole name.
const PRIVATE_APP_IDS: [&str; 5] = [
    "com.apple.keychainaccess",
    "com.apple.loginwindow",
    "com.apple.securityagent",
    "com.apple.systemuiserver.passwords",
    "com.apple.passwords",
];
/// Browsers, by a part of the name. An app that is wrongly taken for one is only refused when its window has
/// no title.
const BROWSERS: [&str; 15] = [
    "browser",
    "safari",
    "chrome",
    "chromium",
    "firefox",
    "edgemac",
    "operasoftware",
    "vivaldi",
    "kagimacos",
    "duckduckgo",
    "librewolf",
    "waterfox",
    "floorp",
    "perplexity.comet",
    "openai.atlas",
];
/// Browsers name a private window in its title, in the language they are used in.
const PRIVATE_TITLES: [&str; 21] = [
    "التصفح الخاص",
    "privater modus",
    "navegación privada",
    "navigation privée",
    "גלישה פרטית",
    "meramban privat",
    "penjelajahan pribadi",
    "navigazione anonima",
    "プライベートブラウジング",
    "사생활 보호 모드",
    "privénavigatie",
    "tryb prywatny",
    "navegação privativa",
    "приватный просмотр",
    "การเรียกดูแบบส่วนตัว",
    "การท่องเว็บแบบส่วนตัว",
    "gizli gezinti",
    "приватний перегляд",
    "duyệt web riêng tư",
    "隐私浏览",
    "隱私瀏覽",
];
/// What Safari 27.3 adds to the title of a private window, in its other languages. It adds this only to the
/// title Accessibility gives, not to the one the window server has.
const PRIVATE_IN_SAFARI: [&str; 28] = [
    "privates surfen",
    "ιδιωτική περιήγηση",
    "プライベートブラウズ",
    "无痕浏览",
    "私密瀏覽",
    "zasebno brskanje",
    "privat browser",
    "navigazione privata",
    "anonymné prezeranie",
    "navegação privada",
    "pelayaran peribadi",
    "privat surfning",
    "anonymní procházení",
    "개인정보 보호 브라우징",
    "privat nettlesing",
    "privát böngészés",
    "özel dolaşma",
    "przeglądanie prywatne",
    "duyệt riêng tư",
    "частный доступ",
    "yksityinen selaus",
    "penelusuran pribadi",
    "privémodus",
    "ท่องเว็บแบบส่วนตัว",
    "navigare privată",
    "privatno pretraživanje",
    "गोपनीय ब्राउज़िंग",
    "navegació privada",
];
/// These are ordinary words as well, so they count only when they stand alone in brackets.
const PRIVATE_IN_BRACKETS: [&str; 16] = [
    "التصفح المتخفي",
    "anonym",
    "incógnito",
    "גלישה בסתר",
    "गुप्त",
    "samaran",
    "シークレット モード",
    "시크릿 모드",
    "modo anônimo",
    "инкогнито",
    "โหมดไม่ระบุตัวตน",
    "gizli mod",
    "анонімний перегляд",
    "ẩn danh",
    "无痕",
    "無痕模式",
];
const PRIVATE_WORDS: [&str; 4] = [
    "private browsing",
    "private window",
    "incognito",
    "inprivate",
];

/// `names` is everything the app is known by: its bundle id, its program, the apps it is inside of. One
/// without a name cannot be judged, so it counts as private.
pub fn is_private_app(names: &[String]) -> bool {
    let mut names = names
        .iter()
        .map(|name| name.to_lowercase().replace(char::is_whitespace, ""))
        .filter(|name| !name.is_empty())
        .peekable();
    names.peek().is_none()
        || names.any(|name| {
            PRIVATE_APP_IDS.contains(&name.as_str())
                || PRIVATE_APPS.iter().any(|part| name.contains(part))
        })
}

/// `title` has to be in the composed form (NFC), and whole: the words are at its end.
pub fn is_private_title(title: &str) -> bool {
    let title = title.to_lowercase();
    let mut anywhere = PRIVATE_TITLES.iter().chain(&PRIVATE_IN_SAFARI);
    anywhere.any(|words| title.contains(words))
        || PRIVATE_WORDS.iter().any(|words| has_words(&title, words))
        || PRIVATE_IN_BRACKETS.iter().any(|words| {
            title.match_indices(words).any(|(at, _)| {
                title[..at].ends_with(['(', '（'])
                    && title[at + words.len()..].starts_with([')', '）'])
            })
        })
}

/// Whether a title says that the window is private can only be judged when there is one. A browser has to give
/// it to Accessibility: Safari says it nowhere else. An app that is not known as a browser counts as one where
/// it shows a web page. Other apps may have windows without a title.
pub fn refuse_unknown_title(names: &[String], found: Option<&Found>) -> Answer<()> {
    let may_be_private = found.is_some_and(|found| found.page) || is_browser(names);
    let is_known = found.is_some_and(|found| !found.title.trim().is_empty());
    if may_be_private && !is_known {
        let message = "It cannot be known whether the window is private";
        return Err(Refusal::new(Code::Failed, message));
    }
    Ok(())
}

pub fn is_browser(names: &[String]) -> bool {
    let mut names = names
        .iter()
        .map(|name| name.to_lowercase().replace(char::is_whitespace, ""));
    names.any(|name| BROWSERS.iter().any(|part| name.contains(part)))
}

fn has_words(text: &str, words: &str) -> bool {
    let part_of_word = |c: char| c.is_ascii_alphanumeric() || c == '_';
    text.match_indices(words).any(|(at, _)| {
        !text[..at].ends_with(part_of_word) && !text[at + words.len()..].starts_with(part_of_word)
    })
}

fn private() -> Refusal {
    Refusal::new(Code::Private, "The window is private")
}

pub fn refuse_private_app(names: &[String]) -> Answer<()> {
    if is_private_app(names) {
        return Err(private());
    }
    Ok(())
}

pub fn refuse_private_title(title: &str) -> Answer<()> {
    if is_private_title(title) {
        return Err(private());
    }
    Ok(())
}

pub fn refuse_secure(found: &Found) -> Answer<()> {
    if found.secure {
        return Err(Refusal::new(Code::Protected, "It is a password field"));
    }
    Ok(())
}

/// The texts at the length the app may have them, or a refusal when any of them looks like a key.
pub fn allowed(described: Described) -> Answer<Described> {
    let elements = described
        .elements
        .into_iter()
        .take(MAX_ELEMENTS)
        .map(|element| {
            Ok(Element {
                role: cut(&element.role, MAX_TITLE).into(),
                name: text(&element.name, MAX_TEXT)?,
                value: text(&element.value, MAX_TEXT)?,
                description: text(&element.description, MAX_TEXT)?,
                bounds: element.bounds,
            })
        })
        .collect::<Answer<Vec<Element>>>()?;
    let page = described
        .page
        .map(|page| {
            // Also what is left out of the address: a key in it says what kind of page this is.
            refuse_secret(&page.url)?;
            Ok(Page {
                title: title(&page.title)?,
                url: address(&page.url).unwrap_or_default(),
            })
        })
        .transpose()?;
    Ok(Described { elements, page })
}

pub fn title(title: &str) -> Answer<String> {
    text(title, MAX_TITLE)
}

fn text(whole: &str, most: usize) -> Answer<String> {
    refuse_secret(cut(whole, most + PAST_THE_CUT))?;
    Ok(cut(whole, most).into())
}

/// The start of a text, at most so many UTF-16 units of it, as the server counts them.
fn cut(text: &str, most: usize) -> &str {
    let mut units = 0;
    for (at, c) in text.char_indices() {
        units += c.len_utf16();
        if units > most {
            return &text[..at];
        }
    }
    text
}

/// A web address without what comes after the page: the query and the fragment often hold keys.
fn address(url: &str) -> Option<String> {
    const SECURE: &str = "https://";
    let is_secure = url
        .get(..SECURE.len())
        .is_some_and(|start| start.eq_ignore_ascii_case(SECURE));
    let page = url.split(['?', '#']).next().unwrap_or_default();
    let host = page.get(SECURE.len()..)?.split('/').next()?;
    let usable = is_secure && !host.is_empty() && !host.contains('@') && page.len() <= MAX_ADDRESS;
    usable.then(|| page.to_string())
}

fn refuse_secret(text: &str) -> Answer<()> {
    if looks_like_a_key(text) {
        return Err(Refusal::new(
            Code::Secret,
            "It looks like a password or a key",
        ));
    }
    Ok(())
}

/// The characters a key is made of, beside letters and digits.
struct Shape {
    start: &'static str,
    more: &'static str,
    least: usize,
    /// It must also have letters, digits and enough different characters, or it is a placeholder.
    random: bool,
}

const fn shape(start: &'static str, more: &'static str, least: usize) -> Shape {
    Shape {
        start,
        more,
        least,
        random: false,
    }
}

const SHAPES: [Shape; 19] = [
    Shape {
        start: "sk-",
        more: "-_",
        least: 20,
        random: true,
    },
    shape("ghp_", "", 36),
    shape("gho_", "", 36),
    shape("ghu_", "", 36),
    shape("ghs_", "", 36),
    shape("ghr_", "", 36),
    shape("github_pat_", "_", 22),
    shape("xoxa-", "-", 10),
    shape("xoxb-", "-", 10),
    shape("xoxp-", "-", 10),
    shape("xoxo-", "-", 10),
    shape("xoxs-", "-", 10),
    shape("xoxr-", "-", 10),
    shape("AKIA", "", 16),
    shape("ASIA", "", 16),
    shape("AIza", "-_", 35),
    shape("glpat-", "-_", 20),
    shape("hf_", "", 30),
    // Also the restricted ones, `rk_live_`.
    shape("k_live_", "", 20),
];

/// The shapes of well-known keys, as the server knows them. It checks again.
pub fn looks_like_a_key(text: &str) -> bool {
    SHAPES.iter().any(|shape| {
        text.match_indices(shape.start).any(|(at, _)| {
            let rest = &text[at + shape.start.len()..];
            let value = run(rest, |c| shape.more.contains(c));
            let begins = match shape.start {
                "k_live_" => text[..at].ends_with(['s', 'r']),
                "sk-" => !text[..at].ends_with(|c| is_word(c) || c == '-'),
                _ => !text[..at].ends_with(is_word),
            };
            // An AWS key has exactly this length. A longer word in capitals is only a word.
            let is_aws = matches!(shape.start, "AKIA" | "ASIA");
            let fits = !is_aws
                || value.len() == shape.least && !value.contains(|c: char| c.is_ascii_lowercase());
            begins && fits && value.len() >= shape.least && (!shape.random || is_random(value))
        })
    }) || has_private_key(text)
        || has_labelled_key(text)
}

fn is_word(c: char) -> bool {
    c.is_ascii_alphanumeric() || c == '_'
}

/// The letters, digits and `more` that a text starts with.
fn run(text: &str, more: impl Fn(char) -> bool) -> &str {
    let end = text.find(|c: char| !c.is_ascii_alphanumeric() && !more(c));
    &text[..end.unwrap_or(text.len())]
}

fn is_random(value: &str) -> bool {
    let different: std::collections::HashSet<char> = value.chars().collect();
    value.contains(|c: char| c.is_ascii_alphabetic())
        && value.contains(|c: char| c.is_ascii_digit())
        && different.len() > 4
}

fn has_private_key(text: &str) -> bool {
    text.match_indices("-----BEGIN ").any(|(at, start)| {
        let rest = &text[at + start.len()..];
        rest.split("-----")
            .next()
            .is_some_and(|kind| kind.ends_with("PRIVATE KEY") && !kind.contains('\n'))
    })
}

/// `Bearer …` and `api-key: …`, whatever the key itself looks like.
fn has_labelled_key(text: &str) -> bool {
    let lower = text.to_ascii_lowercase();
    let after = |label: &'static str| {
        lower
            .match_indices(label)
            .map(move |(at, _)| (&text[..at], &text[at + label.len()..]))
    };
    let is_key = |rest: &str| {
        let value = run(rest, |c| "._~+/-".contains(c));
        value.len() >= 24 && is_random(value)
    };
    let bearer = after("bearer").any(|(before, rest)| {
        !before.ends_with(is_word)
            && rest.starts_with(char::is_whitespace)
            && is_key(rest.trim_start())
    });
    let labels = ["apikey", "api-key", "api_key"];
    bearer
        || labels.into_iter().flat_map(after).any(|(before, rest)| {
            let quote = ['"', '\'', '`'];
            let value = rest
                .trim_start_matches(quote)
                .trim_start_matches([' ', '\t'])
                .strip_prefix(':');
            !before.ends_with(|c: char| c.is_ascii_alphanumeric())
                && value.is_some_and(|value| is_key(value.trim_start().trim_start_matches(quote)))
        })
}

#[cfg(test)]
#[path = "point_tests.rs"]
mod tests;
