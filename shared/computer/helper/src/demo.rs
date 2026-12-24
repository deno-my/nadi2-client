//! A made-up desktop in memory, for tests. It reads no screen and sends no input.

use std::collections::VecDeque;
use std::sync::{Arc, Mutex, MutexGuard};

use axp_cu::{
    A11yNode, A11ySnapshot, ClickButton, CompactA11ySnapshot, DisplayGeometry, InputCoordSpace,
    PixelFormat, RawFrame,
};

use crate::belonging::{Listed, Middle, Own, OwnWindows, of_the_process};
use crate::desktop::{Answer, Bounds, Desktop, Focus, Permissions, Window};
use crate::protocol::{Code, Refusal};

pub const TARGET: u32 = 11;
pub const DECOY: u32 = 22;
pub const APP: i32 = 100;
pub const OTHER_APP: i32 = 200;
pub const STARTED: u64 = 1_700_000_000_000;

type Change = Box<dyn FnOnce(&mut State) + Send>;

pub struct State {
    pub permissions: Permissions,
    /// Front to back.
    pub windows: Vec<Window>,
    /// The windows Accessibility lists, by number. The target is always listed.
    pub listed: Vec<(u32, Listed)>,
    /// What the middle of a window leads to that is not listed.
    pub middles: Vec<(u32, Middle)>,
    pub menus: Vec<u32>,
    pub started: Vec<(i32, u64)>,
    pub focus: Focus,
    pub owner: Option<i32>,
    pub cursor: (i32, i32),
    pub nodes: Vec<(u32, A11yNode)>,
    pub colour: u8,
    /// Everything that was done to it.
    pub sent: Vec<String>,
    /// Happens right after the next call of that name.
    pub after: VecDeque<(&'static str, Change)>,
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
    }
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
            colour: 200,
            sent: Vec::new(),
            after: VecDeque::new(),
        })))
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
        let the_target = Listed {
            is_target: true,
            ..listed("AXStandardWindow", false)
        };
        let on_screen: Vec<Own> = of_the_process(target, &windows)
            .into_iter()
            .map(|(order, window, layer)| Own {
                layer,
                is_menu: state.menus.contains(&window.id),
                order,
                listed: std::iter::once(&(target.id, the_target.clone()))
                    .chain(&state.listed)
                    .filter(|(id, _)| *id == window.id)
                    .map(|(_, listed)| listed.clone())
                    .collect(),
                middle: state
                    .middles
                    .iter()
                    .find(|(id, _)| *id == window.id)
                    .map(|(_, middle)| *middle),
                window: window.clone(),
            })
            .collect();
        let shown = |id: u32| windows.iter().any(|(w, _)| w.id == id);
        let not_on_screen = state
            .listed
            .iter()
            .filter(|(id, _)| !shown(*id))
            .map(|(_, listed)| (None, listed.clone()))
            .collect();
        Ok(OwnWindows {
            on_screen,
            not_on_screen,
        })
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

    fn read(&mut self, window: &Window) -> Answer<A11ySnapshot> {
        let (raw, _) = self.compact(window.id);
        self.done("read");
        Ok(raw)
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
            let (width, height) = (window.bounds.width as u32, window.bounds.height as u32);
            RawFrame {
                width,
                height,
                format: PixelFormat::Rgb8,
                bytes: vec![state.colour; (width * height * 3) as usize],
                display: Some(DisplayGeometry {
                    origin_x: window.bounds.x,
                    origin_y: window.bounds.y,
                    width_pt: width,
                    height_pt: height,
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

    fn release(&mut self) {
        let _ = self.sent("release", "release".into());
    }
}
