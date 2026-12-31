//! What the helper needs of a desktop. One implementation for each system, and a made-up one for tests.

use std::time::{Duration, Instant};

use axp_cu::{A11ySnapshot, ClickButton, RawFrame};
use serde::Serialize;

use crate::belonging::{OwnWindows, Related};
use crate::person::Tell;
use crate::point::{Described, Found, Page};
use crate::protocol::{Code, Refusal};

pub type Answer<T> = Result<T, Refusal>;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Bounds {
    pub x: i32,
    pub y: i32,
    pub width: i32,
    pub height: i32,
}

impl Bounds {
    pub fn contains(&self, x: i32, y: i32) -> bool {
        x >= self.x && y >= self.y && x - self.x < self.width && y - self.y < self.height
    }

    pub fn as_array(&self) -> [i32; 4] {
        [self.x, self.y, self.width, self.height]
    }
}

/// How high a window is, for what a person can point at.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Height {
    /// An ordinary or floating window.
    Ordinary,
    /// Above those: menus, the Dock, and what other apps draw over the screen. It may show nothing at a
    /// place inside it, so `Desktop::covers` has to say.
    Above,
    /// The picture of the pointer itself.
    Pointer,
}

/// A window that is on the screen now.
#[derive(Debug, Clone, PartialEq)]
pub struct Window {
    pub id: u32,
    pub pid: i32,
    pub app: String,
    pub title: String,
    /// As the window server has it: everything it may cover. An alert has a clear margin inside it, and
    /// `Desktop::frame` says where the window is without that.
    pub bounds: Bounds,
    /// Nothing of it can be seen.
    pub invisible: bool,
    /// The system's own layer over the whole screen that lets clicks through, such as the Dock's.
    pub system_overlay: bool,
    pub height: Height,
}

/// Where typed keys go.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Focus {
    pub pid: i32,
    /// None when it cannot be told apart from another window of the same app.
    pub window: Option<u32>,
}

/// The field that has the keyboard.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Field {
    /// It takes a password.
    pub secure: bool,
    pub bounds: Option<Bounds>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Permissions {
    pub screen_recording: bool,
    pub accessibility: bool,
}

/// Something of a window that is not in a reading of it.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum LeftOut {
    /// It is too deep inside the window.
    Depth,
    /// One thing has too many in it.
    Children,
    /// There is too much in all.
    Total,
    /// The app took too long.
    Time,
    /// A part of the text.
    Text,
    /// Controls that the page gives no name.
    Unnamed,
    /// The browser gave no page, or an empty one.
    Page,
}

impl LeftOut {
    /// Whether a control with a name can be missing.
    pub fn hides_controls(self) -> bool {
        !matches!(self, Self::Text | Self::Unnamed)
    }
}

/// Text of a web page that is on no control.
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct Text {
    pub text: String,
    /// Whether it is a row of a table, with its cells and the names of the controls in it.
    #[serde(skip_serializing_if = "std::ops::Not::not")]
    pub row: bool,
}

/// What was read of a window.
#[derive(Debug, Clone)]
pub struct Reading {
    pub tree: A11ySnapshot,
    pub texts: Vec<Text>,
    pub left_out: Vec<LeftOut>,
    /// Whether a password field was seen that may not be among the controls.
    pub password: bool,
}

pub trait Desktop: Send {
    fn platform(&self) -> &'static str;

    /// Asks for nothing and captures nothing.
    fn permissions(&self) -> Permissions;

    /// Every window on the screen at one moment, front to back. Never from a cache.
    fn windows(&self) -> Answer<Vec<Window>>;

    /// When a process started, in milliseconds since 1970. With the pid it names one process for good.
    fn process_start(&self, pid: i32) -> Option<u64>;

    /// What is known of the windows of the target's own process. Unless `all`, those that cannot belong to
    /// it, because they are not in front of it, may be left out.
    fn own_windows(&self, target: &Window, all: bool) -> Answer<OwnWindows>;

    /// The windows that belong to the target: its open menus, sheets, popovers and dialogs. Another
    /// ordinary window of the same app does not. See `Own::judge`.
    fn belonging(&self, target: &Window) -> Answer<Vec<Related>> {
        Ok(self.own_windows(target, false)?.belonging())
    }

    /// Where a listed window is without a clear margin around it, or a refusal when that is not certain.
    /// See `belonging::fit`.
    fn frame(&self, window: &Window) -> Answer<Bounds>;

    /// Never from a cache.
    fn focus(&self, windows: &[Window]) -> Answer<Focus>;

    /// The process that would get a click at a place, or None when the system does not say.
    fn owner_at(&self, x: i32, y: i32) -> Option<i32>;

    fn cursor(&self) -> Option<(i32, i32)>;

    /// How long ago a key was last pressed in any app, or None when the system does not say.
    fn since_key(&self) -> Option<Duration>;

    /// The controls of exactly this window, and the text of a web page in it. Remembers the controls them for `press` and `set_text`.
    fn read(&mut self, window: &Window) -> Answer<Reading>;

    /// Presses a control of the last `read` of this window, or fails. Never looks for it elsewhere.
    fn press(&mut self, window: u32, node: &str) -> Answer<()>;

    /// Like `press`.
    fn set_text(&mut self, window: u32, node: &str, text: &str) -> Answer<()>;

    /// Only this window, whatever is in front of it, with all of its `bounds`.
    fn capture(&mut self, window: u32) -> Answer<RawFrame>;

    fn click(&mut self, x: i32, y: i32, button: ClickButton, double: bool) -> Answer<()>;

    fn scroll(&mut self, x: i32, y: i32, clicks: i32) -> Answer<()>;

    fn type_text(&mut self, text: &str) -> Answer<()>;

    fn hotkey(&mut self, keys: &[String]) -> Answer<()>;

    /// The process that started this one: the app whose windows are ours.
    fn own_app(&self) -> i32;

    /// Also when it cannot be told.
    fn locked(&self) -> bool;

    /// Everything an app is known by, or nothing when that is not known. See `point::is_private_app`.
    fn names(&self, pid: i32) -> Vec<String>;

    /// Whether a window shows something at a place. Asked of its app and not of the system, and yes when
    /// the app does not say.
    fn covers(&self, window: &Window, x: i32, y: i32) -> bool;

    /// The thing at a place in this window, whatever is in front of the window. Asks the window's own app:
    /// the system would answer with our layer. None when the app does not describe what it shows there.
    /// Remembers the thing for `describe` and reads no text but the window's title.
    fn find(&mut self, window: &Window, x: i32, y: i32) -> Answer<Option<Found>>;

    /// The texts of the thing of the last `find`, and of its parents.
    fn describe(&mut self) -> Answer<Described>;

    /// The web page around the thing of the last `find`.
    fn page(&mut self) -> Option<Page>;

    /// Whether an app has a password field in an area, in any of its windows. A refusal when that is not
    /// known by `until`.
    fn has_password_field(&self, pid: i32, area: Bounds, until: Instant) -> Answer<bool>;

    /// The screen at an area with only these windows on it, front to back, over the wallpaper. Every point
    /// is the same whole number of pixels wide and high.
    fn capture_area(&mut self, area: Bounds, windows: &[u32]) -> Answer<RawFrame>;

    /// The app in front, as the system tells it.
    fn front(&self) -> Answer<i32>;

    fn bring_to_front(&mut self, pid: i32) -> Answer<()>;

    /// The title Accessibility gives this window, in the composed form, or a refusal when it is not certain
    /// which one it is.
    fn title(&self, window: &Window) -> Answer<String>;

    /// The field of an app that keys go to, without its text, or a refusal when the app does not say.
    fn field(&self, pid: i32) -> Answer<Field>;

    /// Whether a control of the last `read` of this window takes a password.
    fn is_password(&self, window: u32, node: &str) -> Answer<bool>;

    /// A window that is not on the screen, because it is minimized or its app is hidden.
    fn hidden_window(&self, id: u32) -> Answer<Option<Window>>;

    /// Puts this window in front of all others and gives it the keyboard, also when it is hidden.
    fn raise(&mut self, window: &Window) -> Answer<()>;

    /// Tells what the person does with mouse and keyboard until `unwatch`. Leaves out what this program does,
    /// also for other sessions: `Together::sends` tells of that.
    /// A refusal when the system does not let it.
    fn watch(&mut self, tell: Tell) -> Answer<()>;

    fn unwatch(&mut self);

    /// Lets go of every key and button this program holds.
    fn release(&mut self);
}

/// An error of the library, without the texts it quotes: they can be titles and names on the screen.
pub fn failed(what: &str, error: &dyn std::fmt::Display) -> Refusal {
    let error = error.to_string();
    let mut plain = String::new();
    let mut quoted = false;
    let mut escaped = false;
    for c in error.chars() {
        if c == '"' && !escaped {
            quoted = !quoted;
            if quoted {
                plain.push('…');
            }
        } else if !quoted {
            plain.push(c);
        }
        escaped = c == '\\' && !escaped;
    }
    Refusal::new(Code::Failed, format!("{what} failed: {plain}"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn an_error_loses_the_texts_it_quotes() {
        let error = r#"no window for pid 7 title "My \"secret\" plan" here"#;
        assert_eq!(
            failed("Reading", &error).message,
            "Reading failed: no window for pid 7 title … here"
        );
    }

    #[test]
    fn a_point_on_the_far_edge_is_outside() {
        let bounds = Bounds {
            x: -10,
            y: 5,
            width: 10,
            height: 10,
        };
        assert!(bounds.contains(-10, 5) && bounds.contains(-1, 14));
        assert!(!bounds.contains(0, 5) && !bounds.contains(-1, 15) && !bounds.contains(-11, 5));
    }
}
