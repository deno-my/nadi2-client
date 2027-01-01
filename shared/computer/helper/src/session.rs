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
use crate::desktop::{Answer, Bounds, Desktop, Height, LeftOut, Text, Window, failed};
use crate::person::{DRIFT, Person, Tell};
use crate::point::{self, Described, Found};
use crate::protocol::{
    Area, Call, Chosen, Click, Code, Controls, Explain, Fill, Forward, Hotkey, Layers, Open, Pick,
    Point, Press, Refusal, Screenshot, Scroll, Seen, Switch, Type, VERSION,
};
use crate::shell::{self, Typed};
use crate::together::Together;

const TREES_KEPT: usize = 8;
/// A picture of a large screen takes 60 MB.
const FRAMES_KEPT: usize = 2;
/// How long the system may take to move the mouse to where a click was sent.
const MOVING: Duration = Duration::from_millis(150);
const MENU_WAIT: Duration = Duration::from_secs(2);
const MENU_PAUSE: Duration = Duration::from_millis(40);
/// How long a window may take to come to the front.
const RAISE_WAIT: Duration = Duration::from_secs(1);
/// Longer than between two letters. No window takes the keyboard from a person who types.
const TYPING: Duration = Duration::from_secs(1);
/// How long a pause in that is waited for.
const TYPING_WAIT: Duration = Duration::from_secs(3);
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
    /// Opened for Live Assist, with what was typed into it when it is a terminal.
    live: bool,
    typed: Typed,
    revision: u64,
    trees: VecDeque<(u64, Tree)>,
    frames: VecDeque<Frame>,
}

/// What was read of a window, with the ids that the app gets.
struct Tree {
    controls: CompactA11ySnapshot,
    texts: Vec<Text>,
    left_out: Vec<LeftOut>,
    password: bool,
}

impl Tree {
    fn is_like(&self, other: &Self) -> bool {
        self.controls.content_eq(&other.controls)
            && self.texts == other.texts
            && self.left_out == other.left_out
    }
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
    /// Which of the helper's sessions it is.
    number: u64,
    together: Arc<Together>,
    mouse: Mouse,
    explains: bool,
    /// The app that was in front, with the time it started.
    front: Option<(i32, u64)>,
    tell: Tell,
    /// Whether the live session may go on in another window, as it was opened.
    switches: bool,
    /// The app's own windows that let clicks through, for a live session.
    layers: Vec<u32>,
    /// What was typed into the terminals this live session was in before, by their window and process.
    typed: Vec<((u32, i32), Typed)>,
}

impl<D: Desktop> Session<D> {
    pub fn new(desktop: D) -> Self {
        Self {
            desktop,
            target: None,
            number: 0,
            together: Arc::new(Together::new(None)),
            mouse: Mouse::default(),
            explains: false,
            front: None,
            tell: Arc::new(|_| {}),
            switches: false,
            layers: Vec::new(),
            typed: Vec::new(),
        }
    }

    /// One of several sessions of a helper.
    pub fn joining(mut self, together: Arc<Together>, number: u64) -> Self {
        self.together = together;
        self.number = number;
        self
    }

    /// Who hears of the person at the mouse and keyboard while a live window is open.
    pub fn telling(mut self, tell: Tell) -> Self {
        self.tell = tell;
        self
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
        let result = self.run_call(call, stop, first);
        // A picture that was refused before anything was captured keeps nobody else from taking one.
        self.together.let_go_unless_used();
        result
    }

    fn run_call(&mut self, call: &Call, stop: &Stop, first: bool) -> Answer<Value> {
        stop.check()?;
        if first && call.acts() {
            self.mouse = Mouse {
                left_at: self.desktop.cursor(),
                before: None,
            };
        }
        let looks_elsewhere = matches!(
            call,
            Call::Open(_)
                | Call::Point(_)
                | Call::Area(_)
                | Call::WindowAt(_)
                | Call::FrontWindow
                | Call::Front
                | Call::Restore
        );
        if looks_elsewhere && self.is_live() {
            let message = "Only the live window is used until it is closed";
            return Err(Refusal::new(Code::NotAllowed, message));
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
            Call::WindowAt(ask) => self.window_there(ask),
            Call::FrontWindow => self.front_window(),
            Call::WindowAgain(ask) => self.window_again(ask),
            Call::Forward(ask) => self.forward(ask, stop),
            Call::Others => self.others(),
            Call::Switch(ask) => self.switch(ask, stop),
            Call::Layers(ask) => self.look_through(ask),
            Call::Front => self.front(),
            Call::Restore => self.restore(),
            Call::Cancel => {
                self.release();
                Ok(json!({}))
            }
            Call::Close | Call::End => {
                self.release();
                self.desktop.unwatch();
                self.together.unhear(self.number);
                self.target = None;
                self.forget();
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
        let mut windows = self.desktop.windows()?;
        let mut related = Vec::new();
        let mut of_target = None;
        if let Some(target) = &self.target
            && let Ok(window) = self.identified(target, &windows)
        {
            related = self.related(window)?;
            of_target = self.desktop.frame(window).ok().map(|f| (window.id, f));
        }
        if let Some(target) = self.target.as_ref().filter(|target| target.live) {
            self.identified(target, &windows)?;
            windows.retain(|w| w.id == target.id || related.iter().any(|r| r.id == w.id));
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
        self.forget();
        let opened = self.enter(ask)?;
        if ask.live {
            self.together.hear(self.number, Arc::clone(&self.tell));
            if let Err(refusal) = self.desktop.watch(Arc::clone(&self.tell)) {
                self.together.unhear(self.number);
                self.target = None;
                return Err(refusal);
            }
        }
        self.switches = ask.live && ask.switching;
        Ok(opened)
    }

    /// What only a live session has.
    fn forget(&mut self) {
        self.switches = false;
        self.layers.clear();
        self.typed.clear();
    }

    fn look_through(&mut self, ask: &Layers) -> Answer<Value> {
        if !self.is_live() {
            let message = "Only a live session looks through them";
            return Err(Refusal::new(Code::NotAllowed, message));
        }
        self.layers.clone_from(&ask.layers);
        Ok(json!({}))
    }

    /// Whether clicks go through this window, as the app says of its own.
    fn is_layer(&self, window: &Window) -> bool {
        window.pid == self.desktop.own_app() && self.layers.contains(&window.id)
    }

    /// The window in front at a place, without the system's layers and ours that let clicks through.
    fn top_at<'a>(&self, x: i32, y: i32, windows: &'a [Window]) -> Option<&'a Window> {
        let passes = |w: &Window| w.invisible || w.system_overlay || self.is_layer(w);
        let mut there = windows.iter().filter(|w| w.bounds.contains(x, y));
        there.find(|w| !passes(w))
    }

    fn enter(&mut self, ask: &Open) -> Answer<Value> {
        self.target = None;
        let windows = self.desktop.windows()?;
        let target = Target {
            number: self.together.next_target(),
            id: ask.window,
            pid: ask.pid,
            started_ms: ask.started_ms,
            live: ask.live,
            typed: Typed::default(),
            revision: 0,
            trees: VecDeque::new(),
            frames: VecDeque::new(),
        };
        let window = self.identified(&target, &windows)?;
        if target.live {
            self.need_readable(window)?;
        }
        let number = target.number;
        self.target = Some(target);
        Ok(json!({ "target": number }))
    }

    fn controls(&mut self, ask: &Controls) -> Answer<Value> {
        self.opened(ask.target)?;
        self.need_accessibility()?;
        self.need_live()?;
        let tree = self.read_tree()?;
        self.need_live()?;
        let target = self.opened_mut(ask.target)?;
        let known = target.trees.back();
        if known.is_none_or(|(_, last)| !last.is_like(&tree)) {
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
        let mut answer = match since {
            Some((number, before)) => {
                let delta = compute_a11y_delta(
                    Some(&before.controls),
                    &now.controls,
                    *revision,
                    Some(*number),
                );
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
                "controls": now.controls.nodes,
                "truncated": now.controls.truncated,
            }),
        };
        if !now.texts.is_empty() {
            answer["texts"] = json!(now.texts);
        }
        if !now.left_out.is_empty() {
            answer["left_out"] = json!(now.left_out);
        }
        Ok(answer)
    }

    fn screenshot(&mut self, ask: &Screenshot) -> Answer<Value> {
        self.opened(ask.target)?;
        self.need_screen_recording()?;
        // Before the checks, as it can take a moment and they are about the window as it is now.
        self.together.need_camera()?;
        let window = ask.window.unwrap_or(self.opened(ask.target)?.id);
        self.need_no_password(window)?;
        let raw = self.capture(window)?;
        self.need_live()?;

        let together = Arc::clone(&self.together);
        let target = self.opened_mut(ask.target)?;
        if let Some(since) = ask.since
            && let Some(frame) = target.frames.iter().find(|f| f.number == since)
            && frame.window == window
            && frame.raw == raw
        {
            return Ok(json!({ "frame": since, "window": window, "unchanged": true }));
        }
        let number = together.next_frame();
        let image = encode_resized_jpeg(&raw, ask.max_width, ask.quality)
            .map_err(|e| failed("Packing the screenshot", &e))?;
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
        Ok(self.acted(None, Some(ask.control.bounds)))
    }

    fn fill(&mut self, ask: &Fill, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        typeable(&ask.text)?;
        self.need_harmless(|typed| typed.with(&ask.text))?;
        let (window, node) = self.locate(&ask.control)?;
        if self.is_live() && self.desktop.is_password(window, &node)? {
            return Err(protected());
        }
        self.check(Place::Inside(window), stop)?;
        self.desktop.set_text(window, &node, &ask.text)?;
        Ok(self.acted(None, Some(ask.control.bounds)))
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
                    .controls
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
                    return Ok(self.acted(None, Some(item.bounds)));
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
        self.together.sends(self.number, Person::Click);
        let sent = self.desktop.click(x, y, ask.button.into(), ask.double);
        self.mouse_sent_to(x, y);
        sent.map(|()| self.acted(Some((x, y)), None))
    }

    fn scroll(&mut self, ask: &Scroll, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        if !ask.x.is_finite() || !ask.y.is_finite() || ask.clicks.abs() > MAX_SCROLL {
            let message = "The place or the amount to scroll is not usable";
            return Err(Refusal::new(Code::BadRequest, message));
        }
        let (x, y) = (ask.x.round() as i32, ask.y.round() as i32);
        let area = self.check(Place::At(x, y, None), stop)?;
        self.together.sends(self.number, Person::Scroll);
        let sent = self.desktop.scroll(x, y, ask.clicks);
        self.mouse_sent_to(x, y);
        sent.map(|()| self.acted(Some((x, y)), area.map(|area| area.as_array())))
    }

    fn type_text(&mut self, ask: &Type, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        typeable(&ask.text)?;
        self.need_harmless(|typed| typed.with(&ask.text))?;
        let mut field = None;
        for piece in pieces(&ask.text) {
            field = self.check(Place::Keyboard, stop)?;
            self.remember(|typed| typed.with(piece));
            self.together.sends(self.number, Person::Key);
            self.desktop.type_text(piece)?;
        }
        Ok(self.acted(None, field.map(|field| field.as_array())))
    }

    fn hotkey(&mut self, ask: &Hotkey, stop: &Stop) -> Answer<Value> {
        self.opened(ask.target)?;
        if leaves_the_window(&ask.keys) || self.is_live() && leaves_for_another(&ask.keys) {
            let message = "The system takes that shortcut, not the window";
            return Err(Refusal::new(Code::BadRequest, message));
        }
        self.need_harmless(|typed| typed.with_keys(&ask.keys))?;
        let field = self.check(Place::Keyboard, stop)?;
        self.remember(|typed| typed.with_keys(&ask.keys));
        self.together.sends(self.number, Person::Key);
        self.desktop.hotkey(&ask.keys)?;
        Ok(self.acted(None, field.map(|field| field.as_array())))
    }

    /// The window at a place, for a person to choose it. Reads nothing of it but its title.
    fn window_there(&mut self, ask: &Point) -> Answer<Value> {
        self.need_unlocked()?;
        self.need_accessibility()?;
        let (x, y) = usable(ask)?;
        let window = self.under_layers(x, y, &ask.layers)?;
        self.chosen(window, Some((x, y)))
    }

    /// The window that has the keyboard, for a person to choose it. Never a guess.
    fn front_window(&mut self) -> Answer<Value> {
        self.need_unlocked()?;
        self.need_accessibility()?;
        let windows = self.desktop.windows()?;
        let focus = self.desktop.focus(&windows)?;
        if focus.pid == self.desktop.own_app() {
            let message = "One of the app's own windows is in front";
            return Err(Refusal::new(Code::OwnWindow, message));
        }
        let front = windows.into_iter().find(|w| Some(w.id) == focus.window);
        let certain =
            front.filter(|w| w.pid == focus.pid && !w.invisible && w.height == Height::Ordinary);
        let window = certain.ok_or_else(|| {
            let message = "It cannot be told which window is in front";
            Refusal::new(Code::Ambiguous, message)
        })?;
        self.chosen(window, None)
    }

    /// The same window once more, while the person reads what they are about to allow and during the session.
    /// It is found by its numbers alone. Changes nothing on the screen.
    fn window_again(&self, ask: &Chosen) -> Answer<Value> {
        self.need_unlocked()?;
        self.need_accessibility()?;
        let live = self.target.as_ref().filter(|target| target.live);
        if live
            .is_some_and(|t| (t.id, t.pid, t.started_ms) != (ask.window, ask.pid, ask.started_ms))
        {
            let message = "Only the live window is used until it is closed";
            return Err(Refusal::new(Code::NotAllowed, message));
        }
        let shown = self
            .desktop
            .windows()?
            .into_iter()
            .find(|w| w.id == ask.window);
        let hidden = shown.is_none();
        let found = match shown {
            Some(window) => Some(window),
            None => self.desktop.hidden_window(ask.window)?,
        };
        let window = found
            .ok_or_else(|| Refusal::new(Code::WindowGone, "The window is not there any more"))?;
        self.same_process(&window, ask.pid, ask.started_ms)?;
        let title = self.need_readable(&window)?;
        // An app that quit meanwhile has its number given away.
        self.same_process(&window, ask.pid, ask.started_ms)?;
        let bounds = match self.desktop.frame(&window) {
            Err(e) if hidden || e.code == Code::Ambiguous => window.bounds,
            frame => frame?,
        };
        Ok(json!({
            "title": point::title(&title)?,
            "bounds": bounds.as_array(),
            "hidden": hidden,
        }))
    }

    fn same_process(&self, window: &Window, pid: i32, started_ms: u64) -> Answer<()> {
        if window.pid != pid || self.desktop.process_start(window.pid) != Some(started_ms) {
            let message = "The window now belongs to another process";
            return Err(Refusal::new(Code::WindowChanged, message));
        }
        Ok(())
    }

    /// What `open` needs of a window, read at one moment, and what the person is shown of it.
    fn chosen(&self, window: Window, at: Option<(i32, i32)>) -> Answer<Value> {
        let started = self.desktop.process_start(window.pid);
        self.refuse_private(&window)?;
        let window = self.owner(window)?;
        let title = self.need_readable(&window)?;
        let now = self.desktop.windows()?;
        let same = now.iter().any(|w| w.id == window.id && w.pid == window.pid);
        let Some(started) = started.filter(|_| same) else {
            let message = "The window changed while it was looked at";
            return Err(Refusal::new(Code::Stale, message));
        };
        if self.desktop.process_start(window.pid) != Some(started) {
            let message = "The window now belongs to another process";
            return Err(Refusal::new(Code::WindowChanged, message));
        }
        let bounds = self.desktop.frame(&window)?;
        let spot = at.filter(|(x, y)| bounds.contains(*x, *y));
        Ok(json!({
            "window": window.id,
            "pid": window.pid,
            "started_ms": started,
            "app": point::title(&window.app)?,
            "title": point::title(&title)?,
            "bounds": bounds.as_array(),
            "spot": spot.map(|(x, y)| [x - bounds.x, y - bounds.y]),
        }))
    }

    /// The window that a sheet or dialog belongs to, when there is exactly one. Otherwise the window itself.
    fn owner(&self, window: Window) -> Answer<Window> {
        let windows = self.desktop.windows()?;
        let of_app = windows
            .into_iter()
            .filter(|w| w.pid == window.pid && w.id != window.id && !w.invisible);
        let mut owners = of_app.filter(|w| {
            // One that cannot be judged is not taken for the owner.
            let related = self.desktop.belonging(w).unwrap_or_default();
            related.iter().any(|r| r.id == window.id)
        });
        Ok(match (owners.next(), owners.next()) {
            (Some(owner), None) => owner,
            _ => window,
        })
    }

    /// Brings the target to the front, unless it is there already. Only a live window also when it is hidden.
    fn forward(&mut self, ask: &Forward, stop: &Stop) -> Answer<Value> {
        let target = self.opened(ask.target)?;
        let live = target.live;
        self.need_accessibility()?;
        let windows = self.desktop.windows()?;
        let window = match self.identified(target, &windows) {
            Err(gone) if live && gone.code == Code::WindowGone => {
                let hidden = self.desktop.hidden_window(target.id)?;
                let hidden: Vec<Window> = hidden.into_iter().collect();
                if hidden.is_empty() {
                    return Err(gone);
                }
                self.identified(target, &hidden)?.clone()
            }
            found => found?.clone(),
        };
        if live {
            self.need_readable(&window)?;
        }
        stop.check()?;
        if self.is_forward(&windows, live).is_ok() {
            return Ok(json!({}));
        }
        if !live {
            self.need_pause(stop)?;
        }
        self.desktop.raise(&window)?;
        let start = Instant::now();
        loop {
            stop.check()?;
            let windows = self.desktop.windows()?;
            let there = self.is_forward(&windows, live);
            if there.is_ok() || start.elapsed() >= RAISE_WAIT {
                return there.map(|()| json!({}));
            }
            std::thread::sleep(MENU_PAUSE);
        }
    }

    /// Whether the target needs no raising. A live window has to have the keyboard. For another it is enough
    /// that its app has it, with the target or what belongs to it in front of the app's other windows, as an
    /// app may not say which window has it. What the action itself needs is checked with the action.
    fn is_forward(&self, windows: &[Window], live: bool) -> Answer<()> {
        let there = self.with_keyboard(windows).map(|_| ());
        if live || there.is_ok() {
            return there;
        }
        self.in_front(windows)?;
        let target = self.target.as_ref().ok_or_else(wrong_target)?;
        let window = self.identified(target, windows)?;
        let first = windows.iter().find(|w| w.pid == target.pid && !w.invisible);
        let is_first = match first {
            Some(first) if first.id == window.id => true,
            Some(first) => self.related(window)?.iter().any(|r| r.id == first.id),
            None => false,
        };
        if is_first { Ok(()) } else { there }
    }

    /// Waits until the person does not type, wherever that is: the next letters would go to the raised window.
    fn need_pause(&self, stop: &Stop) -> Answer<()> {
        let start = Instant::now();
        while self.desktop.since_key().is_some_and(|since| since < TYPING) {
            stop.check()?;
            if start.elapsed() >= TYPING_WAIT {
                return Err(Refusal::new(Code::UserTookOver, "The person is typing"));
            }
            std::thread::sleep(MENU_PAUSE);
        }
        Ok(())
    }

    /// The windows a live session may go to, front to back, without those that are never used.
    fn others(&self) -> Answer<Value> {
        if !self.is_live() || !self.switches {
            return Err(stays());
        }
        self.need_unlocked()?;
        let own = self.desktop.own_app();
        let windows = self.desktop.windows()?;
        let list: Vec<Value> = windows
            .iter()
            .filter(|w| w.pid != own && !w.invisible && w.height == Height::Ordinary)
            .filter(|w| self.refuse_private(w).is_ok())
            .filter_map(|w| {
                Some(json!({
                    "window": w.id,
                    "pid": w.pid,
                    "started_ms": self.desktop.process_start(w.pid)?,
                    "app": w.app,
                    "title": w.title,
                    "bounds": w.bounds.as_array(),
                }))
            })
            .collect();
        Ok(json!({ "windows": list }))
    }

    /// Goes on in another window, which is opened and brought to the front as the first one was.
    fn switch(&mut self, ask: &Switch, stop: &Stop) -> Answer<Value> {
        let live = self.opened(ask.target)?.live;
        if !live || !self.switches {
            return Err(stays());
        }
        let before = self.target.take();
        let open = Open {
            window: ask.window,
            pid: ask.pid,
            started_ms: ask.started_ms,
            live,
            switching: true,
        };
        let there = self.enter(&open).and_then(|opened| {
            let target = self.target.as_ref().ok_or_else(wrong_target)?.number;
            self.forward(&Forward { target }, stop)?;
            Ok(opened)
        });
        if there.is_err() {
            self.target = before;
            return there;
        }
        // A command that is half typed in one terminal is still there when the bot comes back to it.
        let of = |target: &Target| (target.id, target.pid);
        if let Some(before) = before {
            self.typed.retain(|(window, _)| *window != of(&before));
            self.typed.push((of(&before), before.typed));
        }
        if let Some(now) = &mut self.target
            && let Some((_, typed)) = self.typed.iter().find(|(window, _)| *window == of(now))
        {
            now.typed = typed.clone();
        }
        there
    }

    fn is_live(&self) -> bool {
        self.target.as_ref().is_some_and(|target| target.live)
    }

    /// What a live window has to pass before it is read or used, and again after it was read. Nothing for
    /// other targets.
    fn need_live(&self) -> Answer<()> {
        let Some(target) = self.target.as_ref().filter(|target| target.live) else {
            return Ok(());
        };
        let windows = self.desktop.windows()?;
        self.need_readable(self.identified(target, &windows)?)
            .map(drop)
    }

    /// Whether a window may be read at all, by its app and by both of its titles. Gives the title.
    fn need_readable(&self, window: &Window) -> Answer<String> {
        self.need_unlocked()?;
        self.need_accessibility()?;
        if window.pid == self.desktop.own_app() {
            let message = "It is one of the app's own windows";
            return Err(Refusal::new(Code::OwnWindow, message));
        }
        let names = self.refuse_private(window)?;
        let found = Found {
            title: self.desktop.title(window)?,
            ..Found::default()
        };
        point::refuse_unknown_title(&names, Some(&found))?;
        point::refuse_private_title(&found.title)?;
        Ok(if found.title.is_empty() {
            window.title.clone()
        } else {
            found.title
        })
    }

    /// No picture is taken of a live window that shows a password field.
    fn need_no_password(&mut self, id: u32) -> Answer<()> {
        let Some(target) = self.target.as_ref().filter(|target| target.live) else {
            return Ok(());
        };
        let (target, pid) = (target.id, target.pid);
        self.need_live()?;
        let window = self.check_window(target)?;
        // What a sheet shows is in the target's own tree.
        let is_dialog = |r: &Related| r.id == id && r.kind == Kind::Dialog;
        let is_listed = id == target || self.related(&window)?.iter().any(is_dialog);
        let id = if is_listed { id } else { target };
        let tree = self.read_window(id)?;
        if tree.password {
            return Err(protected());
        }
        for node in &tree.controls.nodes {
            let takes_text = node.editable || point::is_secure(&node.role, "");
            if takes_text && self.desktop.is_password(id, &node.id)? {
                return Err(protected());
            }
        }
        // One that is too deep for the reading. When the app does not say, the reading has to do.
        if self.desktop.field(pid).is_ok_and(|field| field.secure) {
            return Err(protected());
        }
        Ok(())
    }

    /// Refuses a command that would destroy the computer, when the live window is a terminal.
    fn need_harmless(&self, after: impl Fn(&Typed) -> Typed) -> Answer<()> {
        let Some(target) = self.target.as_ref().filter(|target| target.live) else {
            return Ok(());
        };
        let is_terminal = shell::is_terminal(&self.desktop.names(target.pid));
        if is_terminal && after(&target.typed).is_blocked() {
            let message = "That command would destroy the computer";
            return Err(Refusal::new(Code::Blocked, message));
        }
        Ok(())
    }

    /// Keeps what is typed into a live window that is a terminal.
    fn remember(&mut self, after: impl Fn(&Typed) -> Typed) {
        if let Some(target) = self.target.as_mut().filter(|target| target.live)
            && shell::is_terminal(&self.desktop.names(target.pid))
        {
            target.typed = after(&target.typed);
        }
    }

    /// The answer to an action. For a live window it has the real place of it, for the app to show.
    fn acted(&self, at: Option<(i32, i32)>, bounds: Option<[i32; 4]>) -> Value {
        if !self.is_live() {
            return json!({});
        }
        let middle = |[x, y, width, height]: [i32; 4]| (x + width / 2, y + height / 2);
        json!({ "at": at.or(bounds.map(middle)), "bounds": bounds })
    }

    /// What is under the pointer, for the app to outline and to ask about. The order of the checks counts:
    /// what a private window or a password field says is not even read.
    fn point(&mut self, ask: &Point) -> Answer<Value> {
        self.need_unlocked()?;
        self.need_accessibility()?;
        let (x, y) = usable(ask)?;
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
        // First, as in `screenshot`.
        self.together.need_camera()?;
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
        let raw = self
            .together
            .picture(|| self.desktop.capture_area(area, &ids))?;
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
        self.same_process(window, target.pid, target.started_ms)?;
        Ok(window)
    }

    /// A picture of the target or of a window that belongs to it, without a clear margin around it.
    fn capture(&mut self, id: u32) -> Answer<RawFrame> {
        let window = self.check_window(id)?;
        let frame = self.frame_of(&window)?;
        let raw = self.together.picture(|| self.desktop.capture(id))?;
        // The number could have passed to another window meanwhile, or the window could have moved.
        let now = self.check_window(id)?;
        let moved = || Refusal::new(Code::Stale, "The window moved during the capture");
        if now.bounds != window.bounds {
            return Err(moved());
        }
        // Not stale, as another look would give the same. The app goes on without a picture then.
        let raw = measured(raw, window.bounds)
            .ok_or_else(|| Refusal::new(Code::Failed, "The picture is not of the whole window"))?;
        cut(raw, window.bounds, frame).ok_or_else(moved)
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
        let related = self.related(&target)?;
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
        let related = self.related(&window)?;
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

    /// The windows that belong to the target. Any dialog of the app counts as one of the target, but for a live
    /// window it has to be certain, so not while the app has another window.
    fn related(&self, target: &Window) -> Answer<Vec<Related>> {
        let mut related = self.desktop.belonging(target)?;
        if self.is_live()
            && related.iter().any(|r| r.kind == Kind::Dialog)
            && self.desktop.own_windows(target, true)?.has_others()
        {
            related.retain(|r| r.kind != Kind::Dialog);
        }
        Ok(related)
    }

    /// The last thing before input is sent. What can change fastest is looked at last. For a live window it
    /// gives the field the keys go to, or the frame of the window the mouse is over.
    fn check(&self, place: Place, stop: &Stop) -> Answer<Option<Bounds>> {
        self.need_accessibility()?;
        self.need_live()?;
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
            Place::Keyboard => self.check_window(self.with_keyboard(&windows)?)?,
        };
        let about = match place {
            _ if !target.live => None,
            Place::Inside(_) => None,
            Place::At(..) => Some(self.frame_of(&expected)?),
            Place::Keyboard => {
                let field = self.desktop.field(target.pid)?;
                if field.secure {
                    return Err(protected());
                }
                field.bounds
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
            if self.top_at(x, y, &now).map(|w| w.id) != Some(expected.id) {
                return Err(covered_or_outside(x, y, Some(expected.id), &now));
            }
            // Its frame without the margin was worked out for the place it was in.
            if same.is_none_or(|w| w.bounds != expected.bounds) {
                return Err(Refusal::new(Code::Stale, "The window moved"));
            }
        }
        if target.live {
            self.need_unlocked()?;
            for window in now.iter().filter(|w| w.id == target.id) {
                point::refuse_private_title(&window.title)?;
            }
        }
        stop.check()?;
        Ok(about)
    }

    /// The window that has the keyboard, if it is the target or belongs to it.
    fn with_keyboard(&self, windows: &[Window]) -> Answer<u32> {
        let target = self.target.as_ref().ok_or_else(wrong_target)?;
        let window = self.identified(target, windows)?;
        let focus = self.in_front(windows)?;
        let related = self.related(window)?;
        let ours = |id: u32| {
            let takes_keys = |r: &Related| r.id == id && r.kind != Kind::Menu;
            id == window.id || related.iter().any(takes_keys)
        };
        focus.filter(|id| ours(*id)).ok_or_else(not_in_front)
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
        let hit = self.top_at(x, y, windows).ok_or_else(refused)?;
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
            let related = self.related(target)?;
            let own = related.iter().find(|r| r.id == hit.id);
            if !own.is_some_and(|r| r.frame.contains(x, y)) {
                return Err(refused());
            }
        }
        // The system's own word on it. It must agree, and must be there when a window was looked through. It
        // may name our layer, which is then the only thing that was.
        let mut above = windows.iter().take_while(|w| w.id != hit.id);
        let looked_through = above
            .clone()
            .any(|w| w.system_overlay && w.bounds.contains(x, y));
        let is_layered = above.any(|w| self.is_layer(w) && w.bounds.contains(x, y));
        match self.desktop.owner_at(x, y) {
            Some(pid) if pid == target.pid => Ok(hit.clone()),
            Some(pid) if pid == self.desktop.own_app() && is_layered && !looked_through => {
                Ok(hit.clone())
            }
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
    fn read_tree(&mut self) -> Answer<Tree> {
        let target = self.target.as_ref().ok_or_else(wrong_target)?;
        let id = target.id;
        let window = self.check_window(id)?;
        let mut tree = self.read_window(id)?;
        for Related {
            id: other, kind, ..
        } in self.related(&window)?
        {
            if kind != Kind::Dialog {
                continue;
            }
            let more = self.read_window(other)?;
            tree.controls.truncated |= more.controls.truncated;
            let controls = more.controls.nodes.into_iter();
            tree.controls
                .nodes
                .extend(controls.map(|n| named(other, n)));
            tree.texts.extend(more.texts);
            for what in more.left_out {
                if !tree.left_out.contains(&what) {
                    tree.left_out.push(what);
                }
            }
        }
        // Each id says which window it is in. The app only hands it back.
        for node in &mut tree.controls.nodes {
            if !node.id.contains('/') {
                node.id = format!("{id}/{}", node.id);
            }
        }
        tree.controls.total_nodes = tree.controls.nodes.len();
        Ok(tree)
    }

    /// Reads one window, with the ids that `Desktop::press` takes.
    fn read_window(&mut self, id: u32) -> Answer<Tree> {
        let window = self.check_window(id)?;
        let mut read = self.desktop.read(&window)?;
        self.check_window(id)?;
        read.tree.truncated |= read.left_out.iter().any(|what| what.hides_controls());
        Ok(Tree {
            controls: compact_a11y_snapshot(&read.tree, A11yFilter::default()),
            texts: read.texts,
            left_out: read.left_out,
            password: read.password,
        })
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
        let same = tree.controls.nodes.iter().any(|now| {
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

/// The picture with its scale worked out from its own size. axp-cu gives that of the first screen the window
/// touches, which is wrong for one on two screens. None when the picture has not the shape of the window.
fn measured(mut raw: RawFrame, of: Bounds) -> Option<RawFrame> {
    let (width, height) = (
        u32::try_from(of.width).ok()?,
        u32::try_from(of.height).ok()?,
    );
    let scale = (f64::from(raw.width) / f64::from(width.max(1))).round() as u32;
    // The window server's half points are cut off in one list and rounded in the other.
    let fits = |pixels: u32, points: u32| pixels.abs_diff(points * scale) <= 2 * scale;
    if scale == 0 || !fits(raw.width, width) || !fits(raw.height, height) {
        return None;
    }
    if let Some(display) = &mut raw.display {
        display.scale_factor = scale as f32;
        display.width_pt = (raw.width / scale).max(1);
        display.height_pt = (raw.height / scale).max(1);
        display.physical_origin_x = display.origin_x * scale as i32;
        display.physical_origin_y = display.origin_y * scale as i32;
    }
    Some(raw)
}

fn named(window: u32, mut node: CompactA11yNode) -> CompactA11yNode {
    node.id = format!("{window}/{}", node.id);
    node
}

/// The place of a person's pointer, in whole points.
fn usable(ask: &Point) -> Answer<(i32, i32)> {
    let usable = |at: f64| at.is_finite() && at.abs() < FARTHEST;
    if !usable(ask.x) || !usable(ask.y) {
        let message = "The place is not usable";
        return Err(Refusal::new(Code::BadRequest, message));
    }
    Ok((ask.x.floor() as i32, ask.y.floor() as i32))
}

fn protected() -> Refusal {
    Refusal::new(Code::Protected, "It is a password field")
}

fn stays() -> Refusal {
    Refusal::new(Code::NotAllowed, "This session stays in its window")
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
    let held = Held::of(keys);
    held.command
        && (held.has(&["space", "spacebar"])
            || keys.iter().any(|key| key == " ")
            || held.has(&["tab"])
            || (held.shift && held.has(&["3", "4", "5", "6"]))
            || (held.option && held.has(&["esc", "escape"]))
            || (held.control && held.has(&["q"])))
}

/// Those that go to another window of the app, hide this one, or show other spaces. A live session stays in
/// its window.
fn leaves_for_another(keys: &[String]) -> bool {
    let held = Held::of(keys);
    let arrows = [
        "left",
        "right",
        "up",
        "down",
        "arrowleft",
        "arrowright",
        "arrowup",
        "arrowdown",
    ];
    held.command && held.has(&["`", "grave", "backquote", "h", "m"])
        || held.control && !held.command && held.has(&arrows)
        || held.has(&["f3", "f11"])
}

/// Keys pressed together, by what they are called for `hotkey`.
struct Held {
    command: bool,
    shift: bool,
    option: bool,
    control: bool,
    /// All of them.
    keys: Vec<String>,
}

impl Held {
    fn of(keys: &[String]) -> Self {
        let keys: Vec<String> = keys
            .iter()
            .map(|key| key.trim().to_ascii_lowercase())
            .collect();
        let has = |names: &[&str]| keys.iter().any(|key| names.contains(&key.as_str()));
        Self {
            command: has(&[
                "cmd", "command", "meta", "super", "win", "windows", "os", "primary", "super_l",
                "meta_l", "super_r", "meta_r", "rcommand", "rcmd",
            ]),
            shift: has(&["shift", "lshift", "shift_l", "rshift", "shift_r"]),
            option: has(&[
                "alt", "option", "opt", "lalt", "alt_l", "ralt", "alt_r", "roption",
            ]),
            control: has(&[
                "ctrl",
                "control",
                "lctrl",
                "ctrl_l",
                "control_l",
                "rctrl",
                "ctrl_r",
            ]),
            keys,
        }
    }

    fn has(&self, names: &[&str]) -> bool {
        self.keys.iter().any(|key| names.contains(&key.as_str()))
    }
}

#[cfg(test)]
#[path = "session_tests.rs"]
mod tests;

#[cfg(test)]
#[path = "live_tests.rs"]
mod live_tests;
