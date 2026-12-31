//! A made-up desktop in memory, for tests. It reads no screen and sends no input.

use std::collections::VecDeque;
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::Duration;
use std::time::Instant;

use axp_cu::{
    A11yNode, A11ySnapshot, ClickButton, CompactA11ySnapshot, DisplayGeometry, InputCoordSpace,
    PixelFormat, RawFrame,
};

use crate::area::common;
use crate::belonging::{
    self, Fit, Listed, Middle, Own, OwnWindows, Shown, fit, not_on_screen, of_the_process,
};
use crate::desktop::{
    Answer, Bounds, Desktop, Field, Focus, Height, LeftOut, Permissions, Reading, Text, Window,
};
use crate::person::Tell;
use crate::point::{Described, Element, Found, Page, is_secure};
use crate::protocol::{Code, Refusal};

pub const TARGET: u32 = 11;
pub const DECOY: u32 = 22;
pub const APP: i32 = 100;
pub const OTHER_APP: i32 = 200;
/// The app that started the helper.
pub const OWN_APP: i32 = 300;
pub const STARTED: u64 = 1_700_000_000_000;

type Change = Box<dyn FnOnce(&mut State) + Send>;

pub struct State {
    pub permissions: Permissions,
    /// Front to back.
    pub windows: Vec<Window>,
    /// The windows Accessibility lists, by number and in the same place as on the screen.
    pub listed: Vec<(u32, Listed)>,
    /// Those it lists in a place of their own.
    pub placed: Vec<Shown>,
    /// Where Accessibility lists the target, when that is not the same place.
    pub target_place: Option<Bounds>,
    /// What the middle of a window leads to that is not listed.
    pub middles: Vec<(u32, Middle)>,
    pub menus: Vec<u32>,
    pub started: Vec<(i32, u64)>,
    pub focus: Focus,
    pub owner: Option<i32>,
    pub cursor: (i32, i32),
    pub nodes: Vec<(u32, A11yNode)>,
    /// The text of the web page in the target, and what is said to be missing.
    pub texts: Vec<Text>,
    pub left_out: Vec<LeftOut>,
    /// Whether it has a password field that is not among its controls.
    pub password: bool,
    pub colour: u8,
    /// The main one first, as the system lists them.
    pub screens: Vec<Screen>,
    /// How many pixels wider and higher than the window its picture is.
    pub off: [i32; 2],
    pub locked: bool,
    pub names: Vec<(i32, Vec<String>)>,
    /// The windows above others that show nothing where the pointer is.
    pub clear: Vec<u32>,
    /// The titles Accessibility gives windows, when they are not those of the window server.
    pub titles: Vec<(u32, String)>,
    /// The apps that say nothing of what they show.
    pub silent: Vec<i32>,
    pub page: Option<Page>,
    /// The field with the keyboard. None when the app does not say.
    pub field: Option<Field>,
    /// Minimized windows and those of hidden apps.
    pub hidden: Vec<Window>,
    /// Whether a window that is raised comes to the front.
    pub raises: bool,
    /// How long ago the person pressed a key.
    pub since_key: Option<Duration>,
    /// Whether the system lets the person be noticed.
    pub can_watch: bool,
    /// Who hears of the person, while someone does.
    pub watching: Option<Tell>,
    /// What `find` found, from the inside outwards.
    pub found: Vec<A11yNode>,
    /// Everything that was done to it.
    pub sent: Vec<String>,
    /// Happens right after the next call of that name.
    pub after: VecDeque<(&'static str, Change)>,
}

#[derive(Clone, Copy)]
pub struct Screen {
    pub bounds: Bounds,
    /// How many pixels a point is wide and high.
    pub scale: u32,
}

#[derive(Clone)]
pub struct Demo(Arc<Mutex<State>>);

pub fn window(id: u32, pid: i32, bounds: [i32; 4]) -> Window {
    let [x, y, width, height] = bounds;
    Window {
        id,
        pid,
        app: format!("App {pid}"),
        title: format!("Window {id}"),
        bounds: Bounds {
            x,
            y,
            width,
            height,
        },
        invisible: false,
        system_overlay: false,
        height: Height::Ordinary,
    }
}

pub fn screen(bounds: [i32; 4], scale: u32) -> Screen {
    let [x, y, width, height] = bounds;
    let bounds = Bounds {
        x,
        y,
        width,
        height,
    };
    Screen { bounds, scale }
}

pub fn listed(subrole: &str, modal: bool) -> Listed {
    Listed {
        role: "AXWindow".into(),
        subrole: subrole.into(),
        modal,
        is_target: false,
    }
}

pub fn node(role: &str, name: &str, bounds: [i32; 4]) -> A11yNode {
    let [x, y, w, h] = bounds;
    A11yNode {
        role: role.into(),
        name: name.into(),
        text: String::new(),
        x,
        y,
        w,
        h,
        editable: role == "AXTextField",
        focused: false,
    }
}

impl Default for Demo {
    /// A target in front of another app with the same button in the same place.
    fn default() -> Self {
        let button = [120, 120, 80, 30];
        Self(Arc::new(Mutex::new(State {
            permissions: Permissions {
                screen_recording: true,
                accessibility: true,
            },
            windows: vec![
                window(TARGET, APP, [100, 100, 400, 300]),
                window(DECOY, OTHER_APP, [100, 100, 400, 300]),
            ],
            listed: Vec::new(),
            placed: Vec::new(),
            target_place: None,
            middles: Vec::new(),
            menus: Vec::new(),
            started: vec![(APP, STARTED), (OTHER_APP, STARTED)],
            focus: Focus {
                pid: APP,
                window: Some(TARGET),
            },
            owner: Some(APP),
            cursor: (0, 0),
            nodes: vec![
                (TARGET, node("AXButton", "Press me", button)),
                (TARGET, node("AXTextField", "Name", [120, 200, 200, 25])),
                (TARGET, node("AXPopUpButton", "Colour", [120, 260, 90, 25])),
                (DECOY, node("AXButton", "Press me", button)),
            ],
            texts: Vec::new(),
            left_out: Vec::new(),
            password: false,
            colour: 200,
            screens: vec![screen([-5000, -5000, 10_000, 10_000], 1)],
            off: [0, 0],
            locked: false,
            names: vec![
                (APP, vec!["com.example.app".into()]),
                (OTHER_APP, vec!["com.example.other".into()]),
            ],
            clear: Vec::new(),
            titles: Vec::new(),
            silent: Vec::new(),
            page: None,
            field: Some(Field {
                secure: false,
                bounds: Some(Bounds {
                    x: 120,
                    y: 200,
                    width: 200,
                    height: 25,
                }),
            }),
            hidden: Vec::new(),
            raises: true,
            since_key: None,
            can_watch: true,
            watching: None,
            found: Vec::new(),
            sent: Vec::new(),
            after: VecDeque::new(),
        })))
    }
}

impl State {
    /// How sharp a picture of this place is: as sharp as the sharpest screen it is on. What macOS does with one
    /// that is on two screens was not seen yet.
    fn sharpness(&self, place: Bounds) -> u32 {
        let on = self
            .screens
            .iter()
            .filter(|s| common(s.bounds, place).is_some());
        on.map(|s| s.scale).max().unwrap_or(1)
    }

    /// The scale that axp-cu gives with the picture of a window: that of the first screen the window touches.
    fn said_scale(&self, place: Bounds) -> u32 {
        let mut screens = self.screens.iter();
        let first = screens.find(|s| common(s.bounds, place).is_some());
        first.or(self.screens.first()).map_or(1, |s| s.scale)
    }

    /// What Accessibility lists of one app.
    fn shown(&self, pid: i32) -> Vec<Shown> {
        let main = if pid == APP { TARGET } else { DECOY };
        let main = (main, listed("AXStandardWindow", false));
        let mut all: Vec<Shown> = std::iter::once(&main)
            .chain(&self.listed)
            .map(|(id, listed)| {
                let window = self.windows.iter().find(|w| w.id == *id);
                Shown {
                    place: window.map(|w| w.bounds),
                    title: window.map(|w| w.title.clone()).unwrap_or_default(),
                    listed: listed.clone(),
                }
            })
            .collect();
        if pid == APP && self.target_place.is_some() {
            all[0].place = self.target_place;
        }
        if pid == APP {
            all.extend(self.placed.iter().cloned());
        }
        all
    }
}

impl Demo {
    pub fn state(&self) -> MutexGuard<'_, State> {
        self.0.lock().unwrap_or_else(|e| e.into_inner())
    }

    #[cfg(test)]
    pub fn after(&self, call: &'static str, change: impl FnOnce(&mut State) + Send + 'static) {
        self.state().after.push_back((call, Box::new(change)));
    }

    fn done(&self, call: &str) {
        let mut state = self.state();
        if state.after.front().is_some_and(|(name, _)| *name == call)
            && let Some((_, change)) = state.after.pop_front()
        {
            change(&mut state);
        }
    }

    fn sent(&self, call: &str, what: String) -> Answer<()> {
        self.state().sent.push(what);
        self.done(call);
        Ok(())
    }

    fn compact(&self, window: u32) -> (A11ySnapshot, CompactA11ySnapshot) {
        let state = self.state();
        let of_window = state.nodes.iter().filter(|(id, _)| *id == window);
        let raw = A11ySnapshot {
            nodes: of_window.map(|(_, node)| node.clone()).collect(),
            truncated: false,
        };
        let compact = axp_cu::compact_a11y_snapshot(&raw, axp_cu::A11yFilter::default());
        (raw, compact)
    }

    fn name_of(&self, window: u32, id: &str) -> Answer<String> {
        let (_, tree) = self.compact(window);
        let found = tree.nodes.into_iter().find(|n| n.id == id);
        found
            .map(|n| n.name)
            .ok_or_else(|| Refusal::new(Code::Stale, "no such control"))
    }
}

impl Desktop for Demo {
    fn platform(&self) -> &'static str {
        "demo"
    }

    fn permissions(&self) -> Permissions {
        self.state().permissions
    }

    fn windows(&self) -> Answer<Vec<Window>> {
        let windows = self.state().windows.clone();
        self.done("windows");
        Ok(windows)
    }

    fn process_start(&self, pid: i32) -> Option<u64> {
        let state = self.state();
        state.started.iter().find(|(p, _)| *p == pid).map(|p| p.1)
    }

    fn own_windows(&self, target: &Window, _all: bool) -> Answer<OwnWindows> {
        let state = self.state();
        let windows: Vec<(Window, i32)> = state.windows.iter().map(|w| (w.clone(), 0)).collect();
        let own = of_the_process(target, &windows);
        let own_windows: Vec<&Window> = own.iter().map(|(_, window, _)| *window).collect();
        let mut shown = state.shown(target.pid);
        shown[0].listed.is_target = match fit(target, &own_windows, &shown) {
            Fit::Same(at) => at.contains(&0),
            Fit::Margin(i) => i == 0,
            Fit::Nothing | Fit::Unclear(_) => false,
        };
        let on_screen: Vec<Own> = own
            .into_iter()
            .map(|(order, window, layer)| {
                let middle = state.middles.iter().find(|(id, _)| *id == window.id);
                Own::new(
                    (order, window, layer),
                    state.menus.contains(&window.id),
                    &own_windows,
                    &shown,
                    || middle.map_or(Middle::Elsewhere, |(_, middle)| *middle),
                )
            })
            .collect();
        Ok(OwnWindows {
            on_screen,
            not_on_screen: not_on_screen(&own_windows, shown),
        })
    }

    fn frame(&self, window: &Window) -> Answer<Bounds> {
        let state = self.state();
        let own: Vec<&Window> = state
            .windows
            .iter()
            .filter(|w| w.pid == window.pid)
            .collect();
        belonging::frame(window, &own, &state.shown(window.pid))
    }

    fn focus(&self, _windows: &[Window]) -> Answer<Focus> {
        let focus = self.state().focus;
        self.done("focus");
        Ok(focus)
    }

    fn owner_at(&self, _x: i32, _y: i32) -> Option<i32> {
        self.state().owner
    }

    fn cursor(&self) -> Option<(i32, i32)> {
        Some(self.state().cursor)
    }

    fn since_key(&self) -> Option<Duration> {
        let since = self.state().since_key;
        self.done("since_key");
        since
    }

    fn read(&mut self, window: &Window) -> Answer<Reading> {
        let (tree, _) = self.compact(window.id);
        let (texts, left_out, password) = if window.id == TARGET {
            let state = self.state();
            (state.texts.clone(), state.left_out.clone(), state.password)
        } else {
            Default::default()
        };
        self.done("read");
        Ok(Reading {
            tree,
            texts,
            left_out,
            password,
        })
    }

    fn press(&mut self, window: u32, node: &str) -> Answer<()> {
        let name = self.name_of(window, node)?;
        let items = ["Red", "Green", "Blue"];
        {
            let mut state = self.state();
            if name == "Colour" {
                for (row, item) in (0..).zip(items) {
                    let bounds = [120, 290 + row * 70, 90, 20];
                    state
                        .nodes
                        .push((window, self::node("AXMenuItem", item, bounds)));
                }
            } else if items.contains(&name.as_str()) {
                state.nodes.retain(|(_, n)| n.role != "AXMenuItem");
            }
        }
        self.sent("press", format!("press {window} {name}"))
    }

    fn set_text(&mut self, window: u32, node: &str, text: &str) -> Answer<()> {
        let name = self.name_of(window, node)?;
        for (id, node) in &mut self.state().nodes {
            if *id == window && node.name == name {
                node.text = text.into();
            }
        }
        self.sent("set_text", format!("fill {window} {name}"))
    }

    fn capture(&mut self, window: u32) -> Answer<RawFrame> {
        let frame = {
            let state = self.state();
            let Some(window) = state.windows.iter().find(|w| w.id == window) else {
                return Err(Refusal::new(Code::WindowGone, "no such window"));
            };
            let (sharp, said) = (
                state.sharpness(window.bounds),
                state.said_scale(window.bounds),
            );
            let pixels = |points: i32, off: i32| (points * sharp as i32 + off) as u32;
            let width = pixels(window.bounds.width, state.off[0]);
            let height = pixels(window.bounds.height, state.off[1]);
            RawFrame {
                width,
                height,
                format: PixelFormat::Rgb8,
                bytes: vec![state.colour; (width * height * 3) as usize],
                display: Some(DisplayGeometry {
                    origin_x: window.bounds.x,
                    origin_y: window.bounds.y,
                    width_pt: width / said,
                    height_pt: height / said,
                    scale_factor: said as f32,
                    physical_origin_x: window.bounds.x * said as i32,
                    physical_origin_y: window.bounds.y * said as i32,
                    input_space: InputCoordSpace::LogicalPoints,
                    ..DisplayGeometry::from_dimensions(width, height)
                }),
            }
        };
        self.done("capture");
        Ok(frame)
    }

    fn click(&mut self, x: i32, y: i32, button: ClickButton, double: bool) -> Answer<()> {
        self.state().cursor = (x, y);
        let twice = if double { " twice" } else { "" };
        self.sent("click", format!("click {x},{y} {button:?}{twice}"))
    }

    fn scroll(&mut self, x: i32, y: i32, clicks: i32) -> Answer<()> {
        self.state().cursor = (x, y);
        self.sent("scroll", format!("scroll {x},{y} {clicks}"))
    }

    fn type_text(&mut self, text: &str) -> Answer<()> {
        self.sent("type", format!("type {text}"))
    }

    fn hotkey(&mut self, keys: &[String]) -> Answer<()> {
        self.sent("hotkey", format!("hotkey {}", keys.join("+")))
    }

    fn own_app(&self) -> i32 {
        OWN_APP
    }

    fn locked(&self) -> bool {
        self.state().locked
    }

    fn names(&self, pid: i32) -> Vec<String> {
        let state = self.state();
        let known = state.names.iter().find(|(p, _)| *p == pid);
        known.map(|(_, names)| names.clone()).unwrap_or_default()
    }

    fn covers(&self, window: &Window, _x: i32, _y: i32) -> bool {
        !self.state().clear.contains(&window.id)
    }

    fn find(&mut self, window: &Window, x: i32, y: i32) -> Answer<Option<Found>> {
        let mut state = self.state();
        if state.silent.contains(&window.pid) {
            return Ok(None);
        }
        let mut found: Vec<A11yNode> = state
            .nodes
            .iter()
            .filter(|(id, _)| *id == window.id)
            .map(|(_, node)| node.clone())
            .filter(|n| x >= n.x && y >= n.y && x < n.x + n.w && y < n.y + n.h)
            .collect();
        found.sort_by_key(|n| i64::from(n.w) * i64::from(n.h));
        let title = state.titles.iter().find(|(id, _)| *id == window.id);
        let title = title.map_or(window.title.clone(), |(_, title)| title.clone());
        let secure = found.iter().any(|n| is_secure(&n.role, ""));
        let page = state.page.is_some();
        state.found = found;
        Ok(Some(Found {
            title,
            secure,
            page,
        }))
    }

    fn describe(&mut self) -> Answer<Described> {
        let (elements, page) = {
            let state = self.state();
            let elements = state.found.iter().map(|n| Element {
                role: n.role.clone(),
                name: n.name.clone(),
                value: n.text.clone(),
                description: String::new(),
                bounds: Some([n.x, n.y, n.w, n.h]),
            });
            (elements.collect(), state.page.clone())
        };
        self.sent("describe", "describe".into())?;
        Ok(Described { elements, page })
    }

    fn page(&mut self) -> Option<Page> {
        self.state().page.clone()
    }

    fn has_password_field(&self, pid: i32, area: Bounds, _until: Instant) -> Answer<bool> {
        let state = self.state();
        let of_app = |id: &u32| state.windows.iter().any(|w| w.id == *id && w.pid == pid);
        Ok(state.nodes.iter().any(|(id, n)| {
            let place = Bounds {
                x: n.x,
                y: n.y,
                width: n.w,
                height: n.h,
            };
            of_app(id) && is_secure(&n.role, "") && common(place, area).is_some()
        }))
    }

    /// Each window in a colour of its own, its number, and the place of the pixel in the other two.
    fn capture_area(&mut self, area: Bounds, windows: &[u32]) -> Answer<RawFrame> {
        let (width, height, bytes) = {
            let state = self.state();
            let scale = state.sharpness(area) as i32;
            let (width, height) = (area.width * scale, area.height * scale);
            let mut bytes = Vec::new();
            for (across, down) in (0..height).flat_map(|y| (0..width).map(move |x| (x, y))) {
                let (x, y) = (area.x + across / scale, area.y + down / scale);
                let seen = windows.iter().find(|id| {
                    let mut all = state.windows.iter();
                    all.any(|w| w.id == **id && w.bounds.contains(x, y))
                });
                bytes.extend([seen.map_or(0, |id| *id as u8), x as u8, y as u8]);
            }
            (width as u32, height as u32, bytes)
        };
        self.sent("capture_area", format!("capture {windows:?}"))?;
        Ok(RawFrame {
            width,
            height,
            format: PixelFormat::Rgb8,
            bytes,
            display: None,
        })
    }

    fn front(&self) -> Answer<i32> {
        Ok(self.state().focus.pid)
    }

    fn bring_to_front(&mut self, pid: i32) -> Answer<()> {
        self.state().focus = Focus { pid, window: None };
        self.sent("front", format!("front {pid}"))
    }

    fn title(&self, window: &Window) -> Answer<String> {
        let title = {
            let state = self.state();
            let windows = state.windows.iter().chain(&state.hidden);
            let own: Vec<&Window> = windows.filter(|w| w.pid == window.pid).collect();
            let certain = match fit(window, &own, &state.shown(window.pid)) {
                Fit::Same(at) => at.len() == 1,
                Fit::Margin(_) => true,
                Fit::Nothing | Fit::Unclear(_) => state.hidden.contains(window),
            };
            if !certain {
                return Err(Refusal::new(Code::Ambiguous, "not one window"));
            }
            let title = state.titles.iter().find(|(id, _)| *id == window.id);
            title.map_or(window.title.clone(), |(_, title)| title.clone())
        };
        self.done("title");
        Ok(title)
    }

    fn field(&self, _pid: i32) -> Answer<Field> {
        let field = self.state().field;
        self.done("field");
        field.ok_or_else(|| Refusal::new(Code::Failed, "the app does not say"))
    }

    fn is_password(&self, window: u32, node: &str) -> Answer<bool> {
        let (_, tree) = self.compact(window);
        let found = tree.nodes.iter().find(|n| n.id == node);
        Ok(found.is_some_and(|n| is_secure(&n.role, "")))
    }

    fn hidden_window(&self, id: u32) -> Answer<Option<Window>> {
        let state = self.state();
        Ok(state.hidden.iter().find(|w| w.id == id).cloned())
    }

    fn raise(&mut self, window: &Window) -> Answer<()> {
        {
            let mut state = self.state();
            if state.raises {
                state.windows.retain(|w| w.id != window.id);
                state.hidden.retain(|w| w.id != window.id);
                state.windows.insert(0, window.clone());
                state.owner = Some(window.pid);
                state.focus = Focus {
                    pid: window.pid,
                    window: Some(window.id),
                };
            }
        }
        self.sent("raise", format!("raise {}", window.id))
    }

    fn watch(&mut self, tell: Tell) -> Answer<()> {
        let mut state = self.state();
        if !state.can_watch {
            return Err(Refusal::new(Code::NoPermission, "not allowed"));
        }
        state.watching = Some(tell);
        Ok(())
    }

    fn unwatch(&mut self) {
        self.state().watching = None;
    }

    fn release(&mut self) {
        let _ = self.sent("release", "release".into());
    }
}
