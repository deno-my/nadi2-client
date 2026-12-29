//! The open target and the rules an action has to pass. Nothing here is particular to one system.
//!
//! An action is checked, then what it is based on is compared with the screen as it is now, and then it is
//! checked once more right before the input is sent. A check that cannot be made is a refusal.

use std::collections::VecDeque;
use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{Duration, Instant};

use axp_cu::core::media_encode::encode_resized_jpeg;
use axp_cu::{
    A11yFilter, CompactA11yNode, CompactA11ySnapshot, CoordSpace, PatchVerifyConfig, RawFrame,
    compact_a11y_snapshot, compute_a11y_delta, verify_patch,
};
use base64::Engine;
use serde_json::{Value, json};

use crate::area::{self, Shown};
use crate::belonging::{Kind, Related};
use crate::crop::cut;
use crate::desktop::{Answer, Bounds, Desktop, Height, Window, failed};
use crate::point::{self, Described};
use crate::protocol::{
    Area, Call, Click, Code, Controls, Explain, Fill, Hotkey, Open, Pick, Point, Press, Refusal,
    Screenshot, Scroll, Seen, Type, VERSION,
};

const TREES_KEPT: usize = 8;
/// A picture of a large screen takes 60 MB.
const FRAMES_KEPT: usize = 2;
/// How far the mouse may be from where it was left before that counts as the person moving it.
const DRIFT: f64 = 18.0;
/// How long the system may take to move the mouse to where a click was sent.
const MOVING: Duration = Duration::from_millis(150);
const MENU_WAIT: Duration = Duration::from_secs(2);
const MENU_PAUSE: Duration = Duration::from_millis(40);
/// What the library sends as one key event. The checks are made again before each.
const PIECE_UNITS: usize = 20;
const MAX_TEXT: usize = 100_000;
const MAX_SCROLL: i32 = 100;
/// No screen is this far away, in points.
const FARTHEST: f64 = 1_000_000.0;
/// The app gives up after 5 seconds.
const AREA_TIME: Duration = Duration::from_secs(4);

/// Tells a running action to stop: the number has moved on since the action was asked for.
#[derive(Clone)]
pub struct Stop {
    now: Arc<AtomicU64>,
    asked_at: u64,
}

impl Stop {
    pub fn new(now: Arc<AtomicU64>, asked_at: u64) -> Self {
        Self { now, asked_at }
    }

    fn check(&self) -> Answer<()> {
        if self.now.load(Ordering::SeqCst) == self.asked_at {
            Ok(())
        } else {
            Err(Refusal::new(Code::Cancelled, "It was cancelled"))
        }
    }
}

struct Target {
    number: u64,
    id: u32,
    pid: i32,
    started_ms: u64,
    revision: u64,
    trees: VecDeque<(u64, CompactA11ySnapshot)>,
    frames: VecDeque<Frame>,
    next_frame: u64,
}

struct Frame {
    number: u64,
    window: u32,
    raw: RawFrame,
}

/// Where the mouse was left, to notice that the person moved it.
#[derive(Default)]
struct Mouse {
    left_at: Option<(i32, i32)>,
    /// Where it may still be while the system carries out the last click.
    before: Option<((i32, i32), Instant)>,
}

#[derive(Clone, Copy)]
enum Place {
    /// Press by name: goes to a control of a window, wherever that window is.
    Inside(u32),
    /// The mouse, and the window it must hit. None: any that belongs to the target.
    At(i32, i32, Option<u32>),
    Keyboard,
}

pub struct Session<D> {
    desktop: D,
    target: Option<Target>,
    next_target: u64,
    mouse: Mouse,
    explains: bool,
    /// The app that was in front, with the time it started.
    front: Option<(i32, u64)>,
}

impl<D: Desktop> Session<D> {
    pub fn new(desktop: D) -> Self {
        Self {
            desktop,
            target: None,
            next_target: 1,
            mouse: Mouse::default(),
            explains: false,
            front: None,
        }
    }

    /// Lets `explain` be asked. Only the pilot does, about its own test windows.
    pub fn explaining(mut self, allowed: bool) -> Self {
        self.explains = allowed;
        self
    }

    pub fn release(&mut self) {
        self.desktop.release();
    }

    /// `first` when nothing was running or waiting before it. The mouse may be anywhere then.
    pub fn run(&mut self, call: &Call, stop: &Stop, first: bool) -> Answer<Value> {
        stop.check()?;
        if first && call.acts() {
            self.mouse = Mouse {
                left_at: self.desktop.cursor(),
                before: None,
            };
        }
        match call {
            Call::Status => Ok(self.status()),
            Call::Windows => self.windows(),
            Call::Explain(ask) => self.explain(ask),
            Call::Open(open) => self.open(open),
            Call::Controls(ask) => self.controls(ask),
            Call::Screenshot(ask) => self.screenshot(ask),
            Call::Press(ask) => self.press(ask, stop),
            Call::Fill(ask) => self.fill(ask, stop),
            Call::Pick(ask) => self.pick(ask, stop),
            Call::Click(ask) => self.click(ask, stop),
            Call::Scroll(ask) => self.scroll(ask, stop),
            Call::Type(ask) => self.type_text(ask, stop),
            Call::Hotkey(ask) => self.hotkey(ask, stop),
            Call::Point(ask) => self.point(ask),
            Call::Area(ask) => self.area(ask),
            Call::Front => self.front(),
            Call::Restore => self.restore(),
            Call::Cancel => {
                self.release();
                Ok(json!({}))
            }
            Call::Close => {
                self.release();
                self.target = None;
                Ok(json!({}))
            }
        }
    }

    fn status(&self) -> Value {
        let permissions = self.desktop.permissions();
        json!({
            "protocol": VERSION,
            "helper": env!("CARGO_PKG_VERSION"),
            "platform": self.desktop.platform(),
            "screen_recording": permissions.screen_recording,
            "accessibility": permissions.accessibility,
        })
    }

    fn windows(&self) -> Answer<Value> {
        let windows = self.desktop.windows()?;
        let mut related = Vec::new();
        let mut of_target = None;
        if let Some(target) = &self.target
            && let Ok(window) = self.identified(target, &windows)
        {
            related = self.desktop.belonging(window)?;
            of_target = self.desktop.frame(window).ok().map(|f| (window.id, f));
        }
        let list: Vec<Value> = windows
            .iter()
            .filter(|w| !w.invisible && !w.system_overlay)
            .filter_map(|w| {
                // Without it the window could not be opened.
                let started = self.desktop.process_start(w.pid)?;
                let own = related.iter().find(|r| r.id == w.id);
                let target = of_target.filter(|(id, _)| *id == w.id).map(|(_, f)| f);
                let bounds = own.map(|r| r.frame).or(target).unwrap_or(w.bounds);
                Some(json!({
                    "window": w.id,
                    "pid": w.pid,
                    "started_ms": started,
                    "app": w.app,
                    "title": w.title,
                    "bounds": bounds.as_array(),
                    "belongs_as": own.map(|r| r.kind),
                }))
            })
            .collect();
        Ok(json!({ "windows": list }))
    }

    /// How the windows of the target's process look to the rule in `belonging.rs`, and what it makes of them.
    fn explain(&self, ask: &Explain) -> Answer<Value> {
        if !self.explains {
            return Err(Refusal::new(Code::BadRequest, "There is no such method"));
        }
        let target = self.opened(ask.target)?;
        self.need_accessibility()?;
        let windows = self.desktop.windows()?;
        let window = self.identified(target, &windows)?;
        Ok(self.desktop.own_windows(window, true)?.explained())
    }

    fn open(&mut self, ask: &Open) -> Answer<Value> {
        self.target = None;
        let windows = self.desktop.windows()?;
        let target = Target {
            number: self.next_target,
            id: ask.window,
            pid: ask.pid,
            started_ms: ask.started_ms,
            revision: 0,
            trees: VecDeque::new(),
            frames: VecDeque::new(),
            next_frame: 1,
        };
        self.identified(&target, &windows)?;
        self.next_target += 1;
        let number = target.number;
        self.target = Some(target);
        Ok(json!({ "target": number }))
    }

    fn controls(&mut self, ask: &Controls) -> Answer<Value> {
        self.opened(ask.target)?;
        self.need_accessibility()?;
        let tree = self.read_tree()?;
        let target = self.opened_mut(ask.target)?;
        let known = target.trees.back();
        if known.is_none_or(|(_, last)| !last.content_eq(&tree)) {
            target.revision += 1;
            target.trees.push_back((target.revision, tree));
            if target.trees.len() > TREES_KEPT {
                target.trees.pop_front();
            }
        }
        let Some((revision, now)) = target.trees.back() else {
            return Err(Refusal::new(Code::Failed, "The controls were not kept"));
        };
        let since = ask
            .since
            .and_then(|since| target.trees.iter().find(|(number, _)| *number == since));
        Ok(match since {
            Some((number, before)) => {
                let delta = compute_a11y_delta(Some(before), now, *revision, Some(*number));
                json!({
                    "revision": revision,
                    "full": false,
                    "added": delta.added,
                    "changed": delta.changed,
                    "removed": delta.removed,
                })
            }
            None => json!({
                "revision": revision,
                "full": true,
                "controls": now.nodes,
                "truncated": now.truncated,
            }),
        })
    }

    fn screenshot(&mut self, ask: &Screenshot) -> Answer<Value> {
        self.opened(ask.target)?;
        self.need_screen_recording()?;
        let window = ask.window.unwrap_or(self.opened(ask.target)?.id);
        let raw = self.capture(window)?;

        let target = self.opened_mut(ask.target)?;
        if let Some(since) = ask.since
            && let Some(frame) = target.frames.iter().find(|f| f.number == since)
            && frame.window == window
            && frame.raw == raw
        {
            return Ok(json!({ "frame": since, "window": window, "unchanged": true }));
        }
        let image = encode_resized_jpeg(&raw, ask.max_width, ask.quality)
            .map_err(|e| failed("Packing the screenshot", &e))?;
        let number = target.next_frame;
        target.next_frame += 1;
        target.frames.push_back(Frame {
            number,
            window,
            raw,
        });
        if target.frames.len() > FRAMES_KEPT {
            target.frames.pop_front();
        }
        Ok(json!({
            "frame": number,
            "window": window,
            "unchanged": false,
            "width": image.width,
            "height": image.height,
            "jpeg": base64::engine::general_purpose::STANDARD.encode(&image.bytes),
        }))
    }

    fn press(&mut self, ask: &Press, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        let (window, node) = self.locate(&ask.control)?;
        self.check(Place::Inside(window), stop)?;
        self.desktop.press(window, &node)?;
        Ok(json!({}))
    }

    fn fill(&mut self, ask: &Fill, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        typeable(&ask.text)?;
        let (window, node) = self.locate(&ask.control)?;
        self.check(Place::Inside(window), stop)?;
        self.desktop.set_text(window, &node, &ask.text)?;
        Ok(json!({}))
    }

    /// Opens a menu and presses an item in it. A menu that opened without the item is left open.
    fn pick(&mut self, ask: &Pick, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        let (window, node) = self.locate(&ask.control)?;
        self.check(Place::Inside(window), stop)?;
        // An app is busy with its menu while it is open, so this can be reported as failed and have worked.
        let opened = self.desktop.press(window, &node);
        let start = Instant::now();
        loop {
            stop.check()?;
            // Reading can fail for the same reason.
            let items: Vec<CompactA11yNode> = match self.read_window(window) {
                Ok(tree) => tree
                    .nodes
                    .into_iter()
                    .filter(|n| n.role == "AXMenuItem" && n.name == ask.item)
                    .collect(),
                Err(e) if e.code == Code::Failed => Vec::new(),
                Err(e) => return Err(e),
            };
            match items.as_slice() {
                [item] => {
                    self.check(Place::Inside(window), stop)?;
                    self.desktop.press(window, &item.id)?;
                    return Ok(json!({}));
                }
                [] => {}
                _ => {
                    let message = "The menu has more than one item of that name";
                    return Err(Refusal::new(Code::Ambiguous, message));
                }
            }
            if start.elapsed() >= MENU_WAIT {
                opened?;
                let message = "The menu did not show an item of that name";
                return Err(Refusal::new(Code::NotFound, message));
            }
            std::thread::sleep(MENU_PAUSE);
        }
    }

    fn click(&mut self, ask: &Click, stop: &Stop) -> Answer<Value> {
        self.need_screen_recording()?;
        let target = self.opened(ask.target)?;
        let Some(frame) = target.frames.iter().find(|f| f.number == ask.frame) else {
            let message = "That screenshot is no longer known";
            return Err(Refusal::new(Code::Stale, message));
        };
        let window = frame.window;
        let Some(display) = frame.raw.display else {
            let message = "The screenshot does not say where it was";
            return Err(Refusal::new(Code::Failed, message));
        };
        let (space, size) = match ask.image {
            Some([width, height]) => (CoordSpace::Image, Some((width, height))),
            None => (CoordSpace::Logical, None),
        };
        let (width, height) = (frame.raw.width, frame.raw.height);
        let pixel = display.to_frame_pixel(ask.x, ask.y, space, width, height, size);
        let Some(pixel) = pixel else {
            let message = "That place is not in the window";
            return Err(Refusal::new(Code::OutsideWindow, message));
        };
        let (x, y) = display.to_input_coords(ask.x, ask.y, space, size);

        self.check(Place::At(x, y, Some(window)), stop)?;
        let now = self.capture(window)?;
        let target = self.opened(ask.target)?;
        let frame = target.frames.iter().find(|f| f.number == ask.frame);
        let same = frame.is_some_and(|before| {
            before.raw.display == now.display
                && verify_patch(
                    &before.raw,
                    &now,
                    pixel.0,
                    pixel.1,
                    PatchVerifyConfig::default(),
                )
                .is_ok_and(|patch| patch.unchanged)
        });
        if !same {
            let message = "The window changed there since the screenshot";
            return Err(Refusal::new(Code::Stale, message));
        }
        self.check(Place::At(x, y, Some(window)), stop)?;
        let sent = self.desktop.click(x, y, ask.button.into(), ask.double);
        self.mouse_sent_to(x, y);
        sent.map(|()| json!({}))
    }

    fn scroll(&mut self, ask: &Scroll, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        if !ask.x.is_finite() || !ask.y.is_finite() || ask.clicks.abs() > MAX_SCROLL {
            let message = "The place or the amount to scroll is not usable";
            return Err(Refusal::new(Code::BadRequest, message));
        }
        let (x, y) = (ask.x.round() as i32, ask.y.round() as i32);
        self.check(Place::At(x, y, None), stop)?;
        let sent = self.desktop.scroll(x, y, ask.clicks);
        self.mouse_sent_to(x, y);
        sent.map(|()| json!({}))
    }

    fn type_text(&mut self, ask: &Type, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        typeable(&ask.text)?;
        for piece in pieces(&ask.text) {
            self.check(Place::Keyboard, stop)?;
            self.desktop.type_text(piece)?;
        }
        Ok(json!({}))
    }

    fn hotkey(&mut self, ask: &Hotkey, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        if leaves_the_window(&ask.keys) {
            let message = "The system takes that shortcut, not the window";
            return Err(Refusal::new(Code::BadRequest, message));
        }
        self.check(Place::Keyboard, stop)?;
        self.desktop.hotkey(&ask.keys)?;
        Ok(json!({}))
    }

    /// What is under the pointer, for the app to outline and to ask about. The order of the checks counts:
    /// what a private window or a password field says is not even read.
    fn point(&mut self, ask: &Point) -> Answer<Value> {
        self.need_unlocked()?;
        self.need_accessibility()?;
        let usable = |at: f64| at.is_finite() && at.abs() < FARTHEST;
        if !usable(ask.x) || !usable(ask.y) {
            let message = "The place is not usable";
            return Err(Refusal::new(Code::BadRequest, message));
        }
        let (x, y) = (ask.x.floor() as i32, ask.y.floor() as i32);
        let window = self.under_layers(x, y, &ask.layers)?;
        let names = self.refuse_private(&window)?;

        let found = self.desktop.find(&window, x, y)?;
        point::refuse_unknown_title(&names, found.as_ref())?;
        let (title, described) = match found {
            Some(found) => {
                point::refuse_private_title(&found.title)?;
                point::refuse_secure(&found)?;
                (found.title, point::allowed(self.desktop.describe()?)?)
            }
            // Without Screen Recording the system leaves the title out, and the window could be private.
            None if !self.desktop.permissions().screen_recording => {
                let message = "The app does not say what is there";
                return Err(Refusal::new(Code::Failed, message));
            }
            None => Default::default(),
        };
        let title = if title.is_empty() {
            &window.title
        } else {
            &title
        };
        Ok(json!({
            "window": window.id,
            "pid": window.pid,
            "app": point::title(&window.app)?,
            "title": point::title(title)?,
            "bounds": window.bounds.as_array(),
            "elements": described.elements,
            "page": described.page,
        }))
    }

    /// What is known without reading the window. Gives the names of its app.
    fn refuse_private(&self, window: &Window) -> Answer<Vec<String>> {
        let names = self.desktop.names(window.pid);
        point::refuse_private_app(&names)?;
        point::refuse_private_title(&window.title)?;
        Ok(names)
    }

    /// The picture of an area. One window that may not be read refuses all of it, and the picture has only
    /// windows that were checked.
    fn area(&mut self, ask: &Area) -> Answer<Value> {
        self.need_unlocked()?;
        if let Err(refusal) = self.need_screen_recording() {
            return Err(Refusal::new(Code::NoRecording, refusal.message));
        }
        self.need_accessibility()?;
        let usable = |at: i32| f64::from(at).abs() < FARTHEST;
        let all = [ask.x, ask.y, ask.width, ask.height];
        if !all.into_iter().all(usable) || ask.width < 1 || ask.height < 1 {
            let message = "The area is not usable";
            return Err(Refusal::new(Code::BadRequest, message));
        }
        let area = Bounds {
            x: ask.x,
            y: ask.y,
            width: ask.width,
            height: ask.height,
        };
        let until = Instant::now() + AREA_TIME;
        let shown = self.shown_in(area, &ask.layers)?;
        let Some(first) = shown.first() else {
            let message = "There is no window in that area";
            return Err(Refusal::new(Code::NotFound, message));
        };
        let names = shown
            .iter()
            .map(|one| self.refuse_private(&one.window))
            .collect::<Answer<Vec<_>>>()?;
        let mut about = None;
        for (one, names) in shown.iter().zip(&names) {
            about = Some(self.about(one, names)?);
        }
        let mut apps: Vec<i32> = shown.iter().map(|one| one.window.pid).collect();
        apps.sort_unstable();
        apps.dedup();
        for pid in &apps {
            if self.desktop.has_password_field(*pid, area, until)? {
                let message = "There is a password field in that area";
                return Err(Refusal::new(Code::Protected, message));
            }
        }

        let ids: Vec<u32> = shown.iter().map(|one| one.window.id).collect();
        let raw = self.desktop.capture_area(area, &ids)?;
        self.need_unlocked()?;
        if self.shown_in(area, &ask.layers)? != shown {
            let message = "The windows changed during the capture";
            return Err(Refusal::new(Code::Stale, message));
        }
        let (width, height, png) = area::pack(&raw, area)?;
        // Which window it is can only be said of one.
        let about = about.filter(|_| shown.len() == 1);
        let (title, page) = about.unzip();
        let app = (apps.len() == 1).then(|| point::title(&first.window.app));
        Ok(json!({
            "app": app.transpose()?,
            "pid": (apps.len() == 1).then_some(first.window.pid),
            "title": title,
            "page": page.flatten(),
            "width": width,
            "height": height,
            "png": base64::engine::general_purpose::STANDARD.encode(&png),
        }))
    }

    /// The title of a window and its web page, or a refusal when the window is private.
    fn about(&mut self, shown: &Shown, names: &[String]) -> Answer<(String, Option<point::Page>)> {
        let (x, y) = shown.middle();
        let found = self.desktop.find(&shown.window, x, y)?;
        point::refuse_unknown_title(names, found.as_ref())?;
        let Some(found) = found else {
            return Ok((point::title(&shown.window.title)?, None));
        };
        point::refuse_private_title(&found.title)?;
        point::refuse_secure(&found)?;
        let described = Described {
            page: self.desktop.page(),
            ..Described::default()
        };
        let title = if found.title.is_empty() {
            &shown.window.title
        } else {
            &found.title
        };
        Ok((point::title(title)?, point::allowed(described)?.page))
    }

    /// The windows a person sees in an area, below the app's own `layers`, front to back. One that is wholly
    /// behind others is not seen.
    fn shown_in(&self, area: Bounds, layers: &[u32]) -> Answer<Vec<Shown>> {
        let own = self.desktop.own_app();
        let mut free = vec![area];
        let mut shown = Vec::new();
        for window in self.desktop.windows()? {
            let is_layer = window.pid == own && layers.contains(&window.id);
            if is_layer || window.invisible || window.height == Height::Pointer {
                continue;
            }
            let parts: Vec<Bounds> = free
                .iter()
                .filter_map(|part| area::common(*part, window.bounds))
                .collect();
            if parts.is_empty() {
                continue;
            }
            if window.pid == own {
                let message = "One of the app's own windows is there";
                return Err(Refusal::new(Code::OwnWindow, message));
            }
            if window.height == Height::Above {
                let mut places = parts.iter().copied().flat_map(area::places);
                if places.any(|(x, y)| self.desktop.covers(&window, x, y)) {
                    let message = "Something is over the windows in that area";
                    return Err(Refusal::new(Code::Ambiguous, message));
                }
                continue;
            }
            free = free
                .into_iter()
                .flat_map(|part| area::without(part, window.bounds))
                .collect();
            shown.push(Shown { window, parts });
        }
        Ok(shown)
    }

    /// The window a person sees at a place, below the app's own `layers`.
    fn under_layers(&self, x: i32, y: i32, layers: &[u32]) -> Answer<Window> {
        let own = self.desktop.own_app();
        for window in self.desktop.windows()? {
            let is_layer = window.pid == own && layers.contains(&window.id);
            if is_layer
                || window.invisible
                || window.height == Height::Pointer
                || !window.bounds.contains(x, y)
            {
                continue;
            }
            if window.pid == own {
                let message = "One of the app's own windows is there";
                return Err(Refusal::new(Code::OwnWindow, message));
            }
            if window.height == Height::Above {
                if !self.desktop.covers(&window, x, y) {
                    continue;
                }
                let message = "Something is over the windows at that place";
                return Err(Refusal::new(Code::Ambiguous, message));
            }
            return Ok(window);
        }
        let message = "There is no window at that place";
        Err(Refusal::new(Code::NotFound, message))
    }

    /// Remembers the app in front, before the app opens anything over it.
    fn front(&mut self) -> Answer<Value> {
        self.front = None;
        self.need_unlocked()?;
        self.need_accessibility()?;
        let pid = self.desktop.front()?;
        if pid != self.desktop.own_app() {
            self.front = self.desktop.process_start(pid).map(|at| (pid, at));
        }
        Ok(json!({ "remembered": self.front.is_some() }))
    }

    /// Brings the remembered app back to the front, once, and only from the app itself. When another app is
    /// in front the person chose that one.
    fn restore(&mut self) -> Answer<Value> {
        let remembered = self.front.take();
        self.need_unlocked()?;
        self.need_accessibility()?;
        let mut restored = false;
        if let Some((pid, started)) = remembered
            && self.desktop.process_start(pid) == Some(started)
            && self.desktop.front()? == self.desktop.own_app()
        {
            self.desktop.bring_to_front(pid)?;
            restored = true;
        }
        Ok(json!({ "restored": restored }))
    }

    fn need_unlocked(&self) -> Answer<()> {
        if self.desktop.locked() {
            return Err(Refusal::new(Code::Locked, "The screen is locked"));
        }
        Ok(())
    }

    fn opened(&self, number: u64) -> Answer<&Target> {
        self.target
            .as_ref()
            .filter(|t| t.number == number)
            .ok_or_else(wrong_target)
    }

    fn opened_mut(&mut self, number: u64) -> Answer<&mut Target> {
        self.target
            .as_mut()
            .filter(|t| t.number == number)
            .ok_or_else(wrong_target)
    }

    fn need_accessibility(&self) -> Answer<()> {
        if self.desktop.permissions().accessibility {
            return Ok(());
        }
        let message = "Accessibility is not allowed for this app";
        Err(Refusal::new(Code::NoPermission, message))
    }

    fn need_screen_recording(&self) -> Answer<()> {
        if self.desktop.permissions().screen_recording {
            return Ok(());
        }
        let message = "Screen Recording is not allowed for this app";
        Err(Refusal::new(Code::NoPermission, message))
    }

    /// The target in this list, if it is still the same window of the same process.
    fn identified<'a>(&self, target: &Target, windows: &'a [Window]) -> Answer<&'a Window> {
        let Some(window) = windows.iter().find(|w| w.id == target.id) else {
            let message = "The window is not on the screen any more";
            return Err(Refusal::new(Code::WindowGone, message));
        };
        let started = self.desktop.process_start(window.pid);
        if window.pid != target.pid || started != Some(target.started_ms) {
            let message = "The window now belongs to another process";
            return Err(Refusal::new(Code::WindowChanged, message));
        }
        Ok(window)
    }

    /// A picture of the target or of a window that belongs to it, without a clear margin around it.
    fn capture(&mut self, id: u32) -> Answer<RawFrame> {
        let window = self.check_window(id)?;
        let frame = self.frame_of(&window)?;
        let raw = self.desktop.capture(id)?;
        // The number could have passed to another window meanwhile, or the window could have moved.
        let now = self.check_window(id)?;
        let part = if now.bounds == window.bounds {
            cut(raw, window.bounds, frame)
        } else {
            None
        };
        part.ok_or_else(|| Refusal::new(Code::Stale, "The window moved during the capture"))
    }

    /// Where the target or a window that belongs to it is, without a clear margin around it.
    fn frame_of(&self, window: &Window) -> Answer<Bounds> {
        let target = self.target.as_ref().ok_or_else(wrong_target)?;
        if window.id == target.id {
            return match self.desktop.frame(window) {
                // It can still be looked at: the number says which window it is.
                Err(e) if e.code == Code::Ambiguous => Ok(window.bounds),
                frame => frame,
            };
        }
        let target = self.check_window(target.id)?;
        let related = self.desktop.belonging(&target)?;
        let found = related.iter().find(|r| r.id == window.id);
        found.map(|r| r.frame).ok_or_else(not_ours)
    }

    /// The window of this number, if it is the target or belongs to it, now.
    fn check_window(&self, id: u32) -> Answer<Window> {
        let target = self.target.as_ref().ok_or_else(wrong_target)?;
        let windows = self.desktop.windows()?;
        let window = self.identified(target, &windows)?.clone();
        if id == window.id {
            return Ok(window);
        }
        let related = self.desktop.belonging(&window)?;
        let found = windows.iter().find(|w| w.id == id);
        match found {
            Some(found) if related.iter().any(|r| r.id == id) => Ok(found.clone()),
            Some(_) => Err(not_ours()),
            None => {
                let message = "That window is not on the screen any more";
                Err(Refusal::new(Code::WindowGone, message))
            }
        }
    }

    /// The last thing before input is sent. What can change fastest is looked at last.
    fn check(&self, place: Place, stop: &Stop) -> Answer<()> {
        self.need_accessibility()?;
        let target = self.target.as_ref().ok_or_else(wrong_target)?;
        let windows = self.desktop.windows()?;
        let window = self.identified(target, &windows)?;

        let expected = match place {
            Place::Inside(id) => self.check_window(id)?,
            Place::At(x, y, wanted) => {
                let hit = self.window_at(x, y, window, &windows)?;
                if wanted.is_some_and(|wanted| wanted != hit.id) {
                    return Err(covered_or_outside(x, y, wanted, &windows));
                }
                self.in_front(&windows)?;
                hit
            }
            Place::Keyboard => {
                let focus = self.in_front(&windows)?;
                let related = self.desktop.belonging(window)?;
                let ours = |id: u32| {
                    let takes_keys = |r: &Related| r.id == id && r.kind != Kind::Menu;
                    id == window.id || related.iter().any(takes_keys)
                };
                let focused = focus.filter(|id| ours(*id)).ok_or_else(not_in_front)?;
                self.check_window(focused)?
            }
        };

        self.check_mouse()?;
        let now = self.desktop.windows()?;
        self.identified(target, &now)?;
        let same = now.iter().find(|w| w.id == expected.id);
        if same.is_none_or(|w| w.pid != expected.pid) {
            let message = "The window is not on the screen any more";
            return Err(Refusal::new(Code::WindowGone, message));
        }
        if let Place::At(x, y, _) = place {
            if top_at(x, y, &now).map(|w| w.id) != Some(expected.id) {
                return Err(covered_or_outside(x, y, Some(expected.id), &now));
            }
            // Its frame without the margin was worked out for the place it was in.
            if same.is_none_or(|w| w.bounds != expected.bounds) {
                return Err(Refusal::new(Code::Stale, "The window moved"));
            }
        }
        stop.check()
    }

    /// The app of the target must have the keyboard. Returns the window that has it, if that is known.
    fn in_front(&self, windows: &[Window]) -> Answer<Option<u32>> {
        let target = self.target.as_ref().ok_or_else(wrong_target)?;
        let focus = self.desktop.focus(windows)?;
        if focus.pid == target.pid {
            Ok(focus.window)
        } else {
            Err(not_in_front())
        }
    }

    /// The window a click at this place goes to, if it is the target or belongs to it.
    fn window_at(&self, x: i32, y: i32, target: &Window, windows: &[Window]) -> Answer<Window> {
        let refused = || covered_or_outside(x, y, Some(target.id), windows);
        let hit = top_at(x, y, windows).ok_or_else(refused)?;
        if hit.pid != target.pid {
            return Err(refused());
        }
        // A clear margin belongs to no window, and it is not known who gets a click there.
        if hit.id == target.id {
            if !self.desktop.frame(target)?.contains(x, y) {
                let message = "That place is in the clear margin around the window";
                return Err(Refusal::new(Code::OutsideWindow, message));
            }
        } else {
            let related = self.desktop.belonging(target)?;
            let own = related.iter().find(|r| r.id == hit.id);
            if !own.is_some_and(|r| r.frame.contains(x, y)) {
                return Err(refused());
            }
        }
        // The system's own word on it. It must agree, and must be there when a window was looked through.
        let looked_through = windows
            .iter()
            .take_while(|w| w.id != hit.id)
            .any(|w| w.system_overlay && w.bounds.contains(x, y));
        match self.desktop.owner_at(x, y) {
            Some(pid) if pid == target.pid => Ok(hit.clone()),
            None if !looked_through => Ok(hit.clone()),
            _ => Err(Refusal::new(
                Code::Covered,
                "Something else is over that place",
            )),
        }
    }

    fn check_mouse(&self) -> Answer<()> {
        let (Some(left_at), Some(now)) = (self.mouse.left_at, self.desktop.cursor()) else {
            return Ok(());
        };
        let near = |(x, y): (i32, i32)| {
            f64::hypot(
                f64::from(now.0) - f64::from(x),
                f64::from(now.1) - f64::from(y),
            ) < DRIFT
        };
        let still_moving = self
            .mouse
            .before
            .is_some_and(|(before, sent)| sent.elapsed() < MOVING && near(before));
        if near(left_at) || still_moving {
            return Ok(());
        }
        Err(Refusal::new(Code::UserTookOver, "The mouse was moved"))
    }

    fn mouse_sent_to(&mut self, x: i32, y: i32) {
        let before = self.mouse.left_at.map(|at| (at, Instant::now()));
        self.mouse = Mouse {
            left_at: Some((x, y)),
            before,
        };
    }

    /// The controls of the target and of its dialogs. Its menus, sheets and popovers are in its own tree.
    fn read_tree(&mut self) -> Answer<CompactA11ySnapshot> {
        let target = self.target.as_ref().ok_or_else(wrong_target)?;
        let id = target.id;
        let window = self.check_window(id)?;
        let mut tree = self.read_window(id)?;
        for Related {
            id: other, kind, ..
        } in self.desktop.belonging(&window)?
        {
            if kind != Kind::Dialog {
                continue;
            }
            let more = self.read_window(other)?;
            tree.truncated |= more.truncated;
            tree.nodes
                .extend(more.nodes.into_iter().map(|n| named(other, n)));
        }
        // Each id says which window it is in. The app only hands it back.
        for node in &mut tree.nodes {
            if !node.id.contains('/') {
                node.id = format!("{id}/{}", node.id);
            }
        }
        tree.total_nodes = tree.nodes.len();
        Ok(tree)
    }

    /// Reads one window, with the ids that `Desktop::press` takes.
    fn read_window(&mut self, id: u32) -> Answer<CompactA11ySnapshot> {
        let window = self.check_window(id)?;
        let raw = self.desktop.read(&window)?;
        self.check_window(id)?;
        Ok(compact_a11y_snapshot(&raw, A11yFilter::default()))
    }

    /// Reads the control's window again and finds the control in it, if it is still as the app saw it.
    fn locate(&mut self, seen: &Seen) -> Answer<(u32, String)> {
        self.need_accessibility()?;
        let (window, node) = seen
            .id
            .split_once('/')
            .and_then(|(window, node)| Some((window.parse::<u32>().ok()?, node)))
            .ok_or_else(|| Refusal::new(Code::BadRequest, "The control's id is not one of ours"))?;
        let tree = self.read_window(window)?;
        let same = tree.nodes.iter().any(|now| {
            now.id == node
                && now.role == seen.role
                && now.name == seen.name
                && now.bounds == seen.bounds
        });
        if !same {
            let message = "The control is not there any more, or not as it was";
            return Err(Refusal::new(Code::Stale, message));
        }
        Ok((window, node.to_string()))
    }
}

fn named(window: u32, mut node: CompactA11yNode) -> CompactA11yNode {
    node.id = format!("{window}/{}", node.id);
    node
}

fn wrong_target() -> Refusal {
    Refusal::new(Code::WrongTarget, "That target is not open")
}

fn not_ours() -> Refusal {
    Refusal::new(
        Code::WrongTarget,
        "That window does not belong to the target",
    )
}

fn not_in_front() -> Refusal {
    Refusal::new(Code::NotInFront, "The window is not in front")
}

/// The window in front at a place, without the system's layers that let clicks through.
fn top_at(x: i32, y: i32, windows: &[Window]) -> Option<&Window> {
    windows
        .iter()
        .find(|w| !w.invisible && !w.system_overlay && w.bounds.contains(x, y))
}

fn covered_or_outside(x: i32, y: i32, wanted: Option<u32>, windows: &[Window]) -> Refusal {
    let inside = windows
        .iter()
        .any(|w| Some(w.id) == wanted && w.bounds.contains(x, y));
    if inside {
        Refusal::new(Code::Covered, "Another window is over that place")
    } else {
        Refusal::new(Code::OutsideWindow, "That place is not in the window")
    }
}

fn typeable(text: &str) -> Answer<()> {
    if text.contains('\0') || text.len() > MAX_TEXT {
        let message = "The text is too long or has a NUL in it";
        return Err(Refusal::new(Code::BadRequest, message));
    }
    Ok(())
}

/// `text` in pieces that each fit one key event, never cut inside a character.
fn pieces(text: &str) -> Vec<&str> {
    let mut pieces = Vec::new();
    let (mut start, mut units) = (0, 0);
    for (at, c) in text.char_indices() {
        if units + c.len_utf16() > PIECE_UNITS {
            pieces.push(&text[start..at]);
            (start, units) = (at, 0);
        }
        units += c.len_utf16();
    }
    if start < text.len() {
        pieces.push(&text[start..]);
    }
    pieces
}

/// The Mac's own shortcuts that switch apps, open Spotlight, save a screenshot or lock the screen. A person
/// can set others, so this is no promise; the next action is checked again in any case.
fn leaves_the_window(keys: &[String]) -> bool {
    let mut command = false;
    let mut others = Vec::new();
    for key in keys {
        match key.trim().to_ascii_lowercase().as_str() {
            "cmd" | "command" | "meta" | "super" | "win" | "windows" | "os" | "primary"
            | "super_l" | "meta_l" | "super_r" | "meta_r" | "rcommand" | "rcmd" => command = true,
            other => others.push(other.to_string()),
        }
    }
    let has = |names: &[&str]| others.iter().any(|k| names.contains(&k.as_str()));
    let space = has(&["space", "spacebar"]) || keys.iter().any(|k| k == " ");
    let shift = has(&["shift", "lshift", "shift_l", "rshift", "shift_r"]);
    let option = has(&[
        "alt", "option", "opt", "lalt", "alt_l", "ralt", "alt_r", "roption",
    ]);
    let control = has(&[
        "ctrl",
        "control",
        "lctrl",
        "ctrl_l",
        "control_l",
        "rctrl",
        "ctrl_r",
    ]);
    command
        && (space
            || has(&["tab"])
            || (shift && has(&["3", "4", "5", "6"]))
            || (option && has(&["esc", "escape"]))
            || (control && has(&["q"])))
}

#[cfg(test)]
#[path = "session_tests.rs"]
mod tests;
