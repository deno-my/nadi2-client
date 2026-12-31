//! The messages: one JSON object on each line, requests on stdin and one answer to each on stdout.
//!
//! `{"v":1,"id":7,"session":2,"method":"press","params":{…}}` is answered by `{"v":1,"id":7,"session":2,"ok":{…}}`
//! or `{"v":1,"id":7,"session":2,"error":{"code":"stale","message":"…"}}`. The README lists the methods.

use axp_cu::ClickButton;
use serde::de::DeserializeOwned;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};

use crate::person::Person;

pub const VERSION: u64 = 1;
pub const MAX_LINE: usize = 1 << 20;

/// Why nothing was done. The app decides by this and never by the message.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Code {
    BadRequest,
    UnsupportedVersion,
    NoPermission,
    /// Only from `area`: Screen Recording is what is missing.
    NoRecording,
    /// No target is open, or the request names an earlier one.
    WrongTarget,
    WindowGone,
    /// The window's number now belongs to another process.
    WindowChanged,
    NotInFront,
    /// Another window is over that place.
    Covered,
    OutsideWindow,
    /// What the action was based on is out of date. Look again.
    Stale,
    NotFound,
    /// Two windows or controls fit and it cannot be told which one is meant.
    Ambiguous,
    UserTookOver,
    Cancelled,
    /// It was waiting behind an action that found the window changed or the user in control.
    Dropped,
    /// One of the app's own windows is at that place.
    OwnWindow,
    /// A password field.
    Protected,
    /// A private browser window, a password manager or a password prompt.
    Private,
    /// Its text looks like a password or a key.
    Secret,
    /// The screen is locked.
    Locked,
    /// A command that would destroy the computer, typed into a terminal.
    Blocked,
    /// Not while a live window is open, or not without one.
    NotAllowed,
    /// Another helper of the same program file takes the pictures. No permission is missing, and all else works.
    Busy,
    Failed,
}

impl Code {
    /// Whether the actions waiting behind this one are dropped too.
    pub fn ends_queue(self) -> bool {
        matches!(
            self,
            Self::WindowGone
                | Self::WindowChanged
                | Self::NotInFront
                | Self::Covered
                | Self::UserTookOver
                | Self::Protected
                | Self::Private
                | Self::Locked
                | Self::Blocked
        )
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct Refusal {
    pub code: Code,
    pub message: String,
}

impl Refusal {
    pub fn new(code: Code, message: impl Into<String>) -> Self {
        Self {
            code,
            message: message.into(),
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct Request {
    pub id: u64,
    pub session: u64,
    pub call: Call,
}

#[derive(Debug, Clone, PartialEq)]
pub enum Call {
    Status,
    Windows,
    Explain(Explain),
    Open(Open),
    Controls(Controls),
    Screenshot(Screenshot),
    Press(Press),
    Fill(Fill),
    Pick(Pick),
    Click(Click),
    Scroll(Scroll),
    Type(Type),
    Hotkey(Hotkey),
    Point(Point),
    Area(Area),
    WindowAt(Point),
    FrontWindow,
    WindowAgain(Chosen),
    Forward(Forward),
    Others,
    Switch(Switch),
    Layers(Layers),
    Front,
    Restore,
    Cancel,
    Close,
    /// Ends the session for good. The others go on.
    End,
}

impl Call {
    pub fn name(&self) -> &'static str {
        match self {
            Self::Status => "status",
            Self::Windows => "windows",
            Self::Explain(_) => "explain",
            Self::Open(_) => "open",
            Self::Controls(_) => "controls",
            Self::Screenshot(_) => "screenshot",
            Self::Press(_) => "press",
            Self::Fill(_) => "fill",
            Self::Pick(_) => "pick",
            Self::Click(_) => "click",
            Self::Scroll(_) => "scroll",
            Self::Type(_) => "type",
            Self::Hotkey(_) => "hotkey",
            Self::Point(_) => "point",
            Self::Area(_) => "area",
            Self::WindowAt(_) => "window_at",
            Self::FrontWindow => "front_window",
            Self::WindowAgain(_) => "window_again",
            Self::Forward(_) => "forward",
            Self::Others => "others",
            Self::Switch(_) => "switch",
            Self::Layers(_) => "layers",
            Self::Front => "front",
            Self::Restore => "restore",
            Self::Cancel => "cancel",
            Self::Close => "close",
            Self::End => "end",
        }
    }

    /// Whether it changes something on the screen.
    pub fn acts(&self) -> bool {
        matches!(
            self,
            Self::Press(_)
                | Self::Fill(_)
                | Self::Pick(_)
                | Self::Click(_)
                | Self::Scroll(_)
                | Self::Type(_)
                | Self::Hotkey(_)
                | Self::Forward(_)
                | Self::Switch(_)
        )
    }
}

/// The window to work on, exactly as `windows`, `window_at` or `front_window` gave it.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Open {
    pub window: u32,
    pub pid: i32,
    pub started_ms: u64,
    /// For Live Assist: this window and nothing else until `close`, under the stricter rules.
    #[serde(default)]
    pub live: bool,
    /// Whether the person also lets it go on in other windows. Nothing changes it until `close`.
    #[serde(default)]
    pub switching: bool,
}

/// Brings the live window to the front.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Forward {
    pub target: u64,
}

/// The app's own windows that let clicks through to what is below them, such as the drawn pointer.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Layers {
    pub layers: Vec<u32>,
}

/// Goes on in another window. Refused unless `open` had `switching`.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Switch {
    pub target: u64,
    pub window: u32,
    pub pid: i32,
    pub started_ms: u64,
}

/// A window that `window_at` or `front_window` gave.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Chosen {
    pub window: u32,
    pub pid: i32,
    pub started_ms: u64,
}

/// Refused unless the helper was started with `--explain`.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Explain {
    pub target: u64,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Controls {
    pub target: u64,
    pub since: Option<u64>,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Screenshot {
    pub target: u64,
    /// One of the windows that belong to the target; the target itself when absent.
    pub window: Option<u32>,
    pub max_width: u32,
    pub quality: u8,
    pub since: Option<u64>,
}

/// A control as the app last saw it. The helper reads it again and refuses when it is not the same.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Seen {
    pub id: String,
    pub role: String,
    pub name: String,
    pub bounds: [i32; 4],
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Press {
    pub target: u64,
    pub control: Seen,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Fill {
    pub target: u64,
    pub control: Seen,
    pub text: String,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Pick {
    pub target: u64,
    /// The control that opens the menu.
    pub control: Seen,
    /// The whole name of the item.
    pub item: String,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Click {
    pub target: u64,
    /// The screenshot the place was chosen on.
    pub frame: u64,
    pub x: f64,
    pub y: f64,
    /// The size of the picture `x` and `y` are pixels of. Absent when they are a place on the screen.
    pub image: Option<[u32; 2]>,
    pub button: Button,
    #[serde(default)]
    pub double: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Button {
    Left,
    Right,
    Middle,
}

impl From<Button> for ClickButton {
    fn from(button: Button) -> Self {
        match button {
            Button::Left => Self::Left,
            Button::Right => Self::Right,
            Button::Middle => Self::Middle,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Scroll {
    pub target: u64,
    pub x: f64,
    pub y: f64,
    /// Above zero is up.
    pub clicks: i32,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Type {
    pub target: u64,
    pub text: String,
}

#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Hotkey {
    pub target: u64,
    pub keys: Vec<String>,
}

/// What a person points at. Needs no open target and changes nothing.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Point {
    pub x: f64,
    pub y: f64,
    /// The app's own clear windows over the screen, to look through. Another app's window is never looked
    /// through, whatever its number.
    #[serde(default)]
    pub layers: Vec<u32>,
}

/// The area a person dragged over, in screen points.
#[derive(Debug, Clone, PartialEq, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Area {
    pub x: i32,
    pub y: i32,
    pub width: i32,
    pub height: i32,
    /// As for `point`. They are not in the picture.
    #[serde(default)]
    pub layers: Vec<u32>,
}

#[derive(Deserialize)]
struct Envelope {
    v: u64,
    method: String,
    #[serde(default)]
    params: Value,
}

/// A line that is no request, with what is known of where the answer goes.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Unread {
    pub id: Option<u64>,
    pub session: Option<u64>,
    pub refusal: Refusal,
}

/// Reads one line. Without a session it is for number 0, but one that is not understood is never taken for that.
pub fn parse(line: &[u8]) -> Result<Request, Unread> {
    // Without the parser's own message: it can quote what was to be typed.
    let unread = |id, session, what: &str| Unread {
        id,
        session,
        refusal: Refusal::new(Code::BadRequest, what),
    };
    let value: Value =
        serde_json::from_slice(line).map_err(|_| unread(None, None, "The line is not JSON"))?;
    let session = value.get("session").map_or(Some(0), Value::as_u64);
    let id = value.get("id").and_then(Value::as_u64);
    let id = id.ok_or_else(|| unread(None, session, "The request has no id"))?;
    let bad = |what: &str| unread(Some(id), session, what);
    let session = session.ok_or_else(|| bad("The session is not a number"))?;
    let envelope: Envelope =
        serde_json::from_value(value).map_err(|_| bad("The request has no version or method"))?;
    if envelope.v != VERSION {
        let message = format!("This helper speaks version {VERSION}");
        return Err(Unread {
            refusal: Refusal::new(Code::UnsupportedVersion, message),
            ..bad("")
        });
    }
    let params = envelope.params;
    let call = match envelope.method.as_str() {
        "status" => Ok(Call::Status),
        "windows" => Ok(Call::Windows),
        "explain" => read(params).map(Call::Explain),
        "open" => read(params).map(Call::Open),
        "controls" => read(params).map(Call::Controls),
        "screenshot" => read(params).map(Call::Screenshot),
        "press" => read(params).map(Call::Press),
        "fill" => read(params).map(Call::Fill),
        "pick" => read(params).map(Call::Pick),
        "click" => read(params).map(Call::Click),
        "scroll" => read(params).map(Call::Scroll),
        "type" => read(params).map(Call::Type),
        "hotkey" => read(params).map(Call::Hotkey),
        "point" => read(params).map(Call::Point),
        "area" => read(params).map(Call::Area),
        "window_at" => read(params).map(Call::WindowAt),
        "front_window" => Ok(Call::FrontWindow),
        "window_again" => read(params).map(Call::WindowAgain),
        "forward" => read(params).map(Call::Forward),
        "others" => Ok(Call::Others),
        "switch" => read(params).map(Call::Switch),
        "layers" => read(params).map(Call::Layers),
        "front" => Ok(Call::Front),
        "restore" => Ok(Call::Restore),
        "cancel" => Ok(Call::Cancel),
        "close" => Ok(Call::Close),
        "end" => Ok(Call::End),
        _ => return Err(bad("There is no such method")),
    };
    match call {
        Ok(call) => Ok(Request { id, session, call }),
        Err(()) => Err(bad("The parameters do not fit the method")),
    }
}

fn read<T: DeserializeOwned>(params: Value) -> Result<T, ()> {
    serde_json::from_value(params).map_err(|_| ())
}

pub fn answer(session: Option<u64>, id: Option<u64>, result: &Result<Value, Refusal>) -> String {
    let (kind, value) = match result {
        Ok(value) => ("ok", value.clone()),
        Err(refusal) => ("error", json!(refusal)),
    };
    json!({"v": VERSION, "session": session, "id": id, kind: value}).to_string()
}

/// Said to a session without being asked, so it has no id.
pub fn noticed(session: u64, person: Person) -> String {
    let (what, by) = match person {
        Person::Press(by) => (json!("press"), Some(by)),
        _ => (json!(person), None),
    };
    let mut event = json!({"v": VERSION, "session": session, "event": "person", "what": what});
    if let Some(by) = by {
        event["by"] = json!(by);
    }
    event.to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_press_says_who_made_it() {
        let told: Value = serde_json::from_str(&noticed(2, Person::Press(77))).unwrap();
        let press = json!({"v": 1, "session": 2, "event": "person", "what": "press", "by": 77});
        assert_eq!(told, press);
    }

    fn code(line: &str) -> (Option<u64>, Code) {
        let unread = parse(line.as_bytes()).unwrap_err();
        (unread.id, unread.refusal.code)
    }

    #[test]
    fn a_request_is_read() {
        let request = parse(br#"{"v":1,"id":7,"method":"type","params":{"target":2,"text":"hi"}}"#);
        let call = Call::Type(Type {
            target: 2,
            text: "hi".into(),
        });
        let (id, session) = (7, 0);
        assert_eq!(request, Ok(Request { id, session, call }));
        let of_session = parse(br#"{"v":1,"id":8,"session":3,"method":"status"}"#);
        assert_eq!(of_session.unwrap().session, 3);
    }

    #[test]
    fn a_request_that_is_not_understood_is_refused_with_its_id() {
        assert_eq!(code("nonsense"), (None, Code::BadRequest));
        assert_eq!(
            code(r#"{"v":1,"method":"status"}"#),
            (None, Code::BadRequest)
        );
        assert_eq!(
            code(r#"{"v":2,"id":1,"method":"status"}"#),
            (Some(1), Code::UnsupportedVersion)
        );
        assert_eq!(
            code(r#"{"v":1,"id":1,"method":"shell"}"#),
            (Some(1), Code::BadRequest)
        );
        // A field that is not known may be one that was meant to limit the action.
        assert_eq!(
            code(r#"{"v":1,"id":1,"method":"type","params":{"target":1,"text":"a","only_if":1}}"#),
            (Some(1), Code::BadRequest)
        );
    }

    #[test]
    fn a_refusal_does_not_repeat_what_was_to_be_typed() {
        let line = br#"{"v":1,"id":1,"method":"type","params":{"target":"hunter2","text":3}}"#;
        let unread = parse(line).unwrap_err();
        let answer = answer(unread.session, unread.id, &Err(unread.refusal));
        assert!(!answer.contains("hunter2"));
    }
}
