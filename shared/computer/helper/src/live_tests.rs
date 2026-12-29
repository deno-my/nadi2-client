//! A live window, on the made-up desktop: nothing outside it is read, pictured, clicked or typed into.

use std::sync::Arc;
use std::sync::atomic::AtomicU64;

use serde_json::{Value, json};

use super::*;
use crate::belonging::{Listed, Middle};
use crate::demo::{
    APP, DECOY, Demo, OTHER_APP, OWN_APP, STARTED, State, TARGET, listed, node, window,
};
use crate::desktop::{Field, Focus};
use crate::protocol::parse;

/// Another window of the target's app.
const SECOND: u32 = 33;
const DIALOG: u32 = 44;

struct Rig {
    demo: Demo,
    session: Session<Demo>,
}

impl Rig {
    /// With nothing open.
    fn new() -> Self {
        let demo = Demo::default();
        let session = Session::new(demo.clone());
        Self { demo, session }
    }

    /// With the window of App 100 open as the live one, which is target 1.
    fn live() -> Self {
        let mut rig = Self::new();
        rig.call("open", live(TARGET, APP)).unwrap();
        rig
    }

    /// The same, where App 100 is a terminal.
    fn terminal() -> Self {
        let rig = Self::live();
        rig.demo.state().names[0].1 = vec!["com.apple.Terminal".into(), "Terminal".into()];
        rig
    }

    fn call(&mut self, method: &str, params: Value) -> Answer<Value> {
        let line = json!({"v": 1, "id": 1, "method": method, "params": params}).to_string();
        let request = parse(line.as_bytes()).expect("a request the helper knows");
        let stop = Stop::new(Arc::new(AtomicU64::new(0)), 0);
        self.session.run(&request.call, &stop, true)
    }

    fn refused(&mut self, method: &str, params: Value) -> Code {
        let result = self.call(method, params);
        result.expect_err("it should be refused").code
    }

    fn change(&self, change: impl FnOnce(&mut State)) {
        change(&mut self.demo.state());
    }

    fn sent(&self) -> Vec<String> {
        self.demo.state().sent.clone()
    }

    fn controls(&mut self) -> Vec<Value> {
        let all = self.call("controls", json!({"target": 1})).unwrap();
        all["controls"].as_array().unwrap().clone()
    }

    fn seen(&mut self, name: &str) -> Value {
        let all = self.controls();
        let found = all.iter().find(|c| c["name"] == name).unwrap();
        json!({"id": found["id"], "role": found["role"], "name": name, "bounds": found["bounds"]})
    }

    /// One of each action on the target, chosen while everything was as it should be.
    fn every_action(&mut self) -> Vec<(&'static str, Value)> {
        let frame = self.call("screenshot", picture()).unwrap()["frame"].clone();
        vec![
            (
                "press",
                json!({"target": 1, "control": self.seen("Press me")}),
            ),
            (
                "fill",
                json!({"target": 1, "control": self.seen("Name"), "text": "Aminah"}),
            ),
            (
                "pick",
                json!({"target": 1, "control": self.seen("Colour"), "item": "Red"}),
            ),
            (
                "click",
                json!({"target": 1, "frame": frame, "x": 150, "y": 130, "button": "left"}),
            ),
            ("scroll", scroll()),
            ("type", typed("hello")),
            ("hotkey", keys(&["return"])),
        ]
    }

    /// Everything that reads or uses the target is refused with this code once the desktop has changed so,
    /// and nothing is sent.
    fn all_refused(change: impl Fn(&mut State), code: Code) {
        let mut rig = Rig::live();
        let mut all = rig.every_action();
        all.push(("controls", json!({"target": 1})));
        all.push(("screenshot", picture()));
        all.push(("forward", json!({"target": 1})));
        rig.change(change);
        for (method, params) in all {
            assert_eq!(rig.refused(method, params), code, "{method}");
        }
        assert_eq!(rig.sent(), Vec::<String>::new());
    }
}

fn live(window: u32, pid: i32) -> Value {
    json!({"window": window, "pid": pid, "started_ms": STARTED, "live": true})
}

fn picture() -> Value {
    json!({"target": 1, "max_width": 200, "quality": 50})
}

fn scroll() -> Value {
    json!({"target": 1, "x": 150, "y": 150, "clicks": -3})
}

fn typed(text: &str) -> Value {
    json!({"target": 1, "text": text})
}

fn keys(keys: &[&str]) -> Value {
    json!({"target": 1, "keys": keys})
}

fn place(x: i32, y: i32) -> Value {
    json!({"x": x, "y": y})
}

/// A window of the target's app in front of it, which has the keyboard.
fn in_front(state: &mut State, id: u32, bounds: [i32; 4], as_listed: Option<Listed>) {
    state.windows.insert(0, window(id, APP, bounds));
    state.listed.extend(as_listed.map(|listed| (id, listed)));
    state.nodes.push((
        id,
        node(
            "AXButton",
            "Other button",
            [bounds[0] + 5, bounds[1] + 5, 80, 30],
        ),
    ));
    state.focus.window = Some(id);
}

fn ordinary() -> Option<Listed> {
    Some(listed("AXStandardWindow", false))
}

// Choosing a window

#[test]
fn a_window_is_chosen_by_a_place_with_all_that_names_it() {
    let mut rig = Rig::new();
    rig.demo.state().windows[0].bounds.x = 90;
    let chosen = rig.call("window_at", place(130, 140)).unwrap();
    let expected = json!({
        "window": TARGET, "pid": APP, "started_ms": STARTED, "app": "App 100", "title": "Window 11",
        "bounds": [90, 100, 400, 300], "spot": [40, 40],
    });
    assert_eq!(chosen, expected);
    assert_eq!(
        rig.sent(),
        Vec::<String>::new(),
        "nothing is read or pictured"
    );
}

#[test]
fn a_password_field_at_the_place_is_no_reason_to_refuse_the_window() {
    let mut rig = Rig::new();
    let field = node("AXSecureTextField", "Password", [110, 110, 100, 100]);
    rig.demo.state().nodes.push((TARGET, field));
    let chosen = rig.call("window_at", place(130, 140)).unwrap();
    assert_eq!(chosen["window"], TARGET);
    assert!(!chosen.to_string().contains("Password"));
}

#[test]
fn the_window_in_front_is_chosen_only_when_it_is_certain() {
    let mut rig = Rig::new();
    let chosen = rig.call("front_window", json!({})).unwrap();
    assert_eq!(
        (&chosen["window"], &chosen["spot"]),
        (&json!(TARGET), &Value::Null)
    );
    rig.change(|state| state.focus.window = None);
    assert_eq!(rig.refused("front_window", json!({})), Code::Ambiguous);
    rig.change(|state| {
        state.focus.window = Some(TARGET);
        state.windows[0].height = Height::Above;
    });
    assert_eq!(rig.refused("front_window", json!({})), Code::Ambiguous);
    rig.change(|state| state.focus.pid = OWN_APP);
    assert_eq!(rig.refused("front_window", json!({})), Code::OwnWindow);
}

#[test]
fn with_two_windows_in_one_place_the_one_on_top_is_chosen_by_its_title() {
    let mut rig = Rig::new();
    rig.change(|state| in_front(state, SECOND, [100, 100, 400, 300], ordinary()));
    assert_eq!(
        rig.call("window_at", place(130, 140)).unwrap()["window"],
        SECOND
    );
    assert_eq!(
        rig.call("front_window", json!({})).unwrap()["window"],
        SECOND
    );
    // With the same title as well they cannot be told apart, and one of them could be private.
    rig.change(|state| state.windows[0].title = "Window 11".into());
    assert_eq!(rig.refused("window_at", place(130, 140)), Code::Ambiguous);
}

#[test]
fn the_same_title_twice_is_no_matter_when_the_places_differ() {
    let mut rig = Rig::new();
    rig.change(|state| {
        in_front(state, SECOND, [150, 150, 400, 300], ordinary());
        state.windows[0].title = "Window 11".into();
    });
    assert_eq!(
        rig.call("window_at", place(200, 200)).unwrap()["window"],
        SECOND
    );
    assert_eq!(
        rig.call("window_at", place(110, 110)).unwrap()["window"],
        TARGET
    );
}

#[test]
fn a_sheet_stands_for_its_window() {
    let mut rig = Rig::new();
    rig.change(|state| {
        in_front(state, DIALOG, [150, 80, 100, 100], None);
        state.middles.push((DIALOG, Middle::InTarget));
    });
    let chosen = rig.call("window_at", place(160, 110)).unwrap();
    assert_eq!(
        (&chosen["window"], &chosen["spot"]),
        (&json!(TARGET), &json!([60, 10]))
    );
    // The part of the sheet that is outside the window.
    assert_eq!(
        rig.call("window_at", place(160, 90)).unwrap()["spot"],
        Value::Null
    );
    rig.change(|state| state.middles.clear());
    assert_eq!(rig.refused("window_at", place(160, 110)), Code::Ambiguous);
}

#[test]
fn windows_that_may_not_be_read_are_not_chosen() {
    type Change = fn(&mut State);
    let changes: [(Change, Code); 6] = [
        (|s| s.windows[0].pid = OWN_APP, Code::OwnWindow),
        (
            |s| s.names[0].1 = vec!["com.1password.1password".into()],
            Code::Private,
        ),
        (
            |s| s.windows[0].title = "Bank (Incognito)".into(),
            Code::Private,
        ),
        // Safari says it only to Accessibility.
        (
            |s| {
                s.titles
                    .push((TARGET, "Bank \u{2014} Private Browsing".into()))
            },
            Code::Private,
        ),
        (|s| s.locked = true, Code::Locked),
        (|s| s.permissions.accessibility = false, Code::NoPermission),
    ];
    for (change, code) in changes {
        let mut rig = Rig::new();
        rig.change(change);
        assert_eq!(rig.refused("window_at", place(130, 140)), code);
        if code != Code::OwnWindow {
            assert_eq!(rig.refused("open", live(TARGET, APP)), code);
        }
    }
    let mut rig = Rig::new();
    rig.change(|state| {
        state.windows[0].pid = OWN_APP;
        state.started.push((OWN_APP, STARTED));
    });
    assert_eq!(rig.refused("open", live(TARGET, OWN_APP)), Code::OwnWindow);
    let mut rig = Rig::new();
    rig.change(|state| {
        state.names[0].1 = vec!["com.apple.Safari".into()];
        state.titles.push((TARGET, String::new()));
    });
    assert_eq!(rig.refused("window_at", place(130, 140)), Code::Failed);
}

#[test]
fn a_window_that_changes_while_it_is_chosen_is_refused() {
    let mut rig = Rig::new();
    rig.demo.after("title", |state| state.windows.clear());
    assert_eq!(rig.refused("window_at", place(130, 140)), Code::Stale);
    let mut rig = Rig::new();
    rig.demo
        .after("title", |state| state.started[0].1 = STARTED + 1);
    assert_eq!(
        rig.refused("window_at", place(130, 140)),
        Code::WindowChanged
    );
}

// Looking at the chosen window again

fn again(window: u32, pid: i32) -> Value {
    json!({"window": window, "pid": pid, "started_ms": STARTED})
}

fn hide(state: &mut State) {
    let window = state.windows.remove(0);
    state.hidden.push(window);
}

#[test]
fn the_chosen_window_is_looked_at_again_with_its_title_now() {
    let mut rig = Rig::new();
    let seen = rig.call("window_again", again(TARGET, APP)).unwrap();
    let expected = json!({"title": "Window 11", "bounds": [100, 100, 400, 300], "hidden": false});
    assert_eq!(seen, expected);
    rig.change(|state| {
        state.windows[0].title = "Another page".into();
        state.windows[0].bounds.x = 300;
    });
    let seen = rig.call("window_again", again(TARGET, APP)).unwrap();
    assert_eq!(
        (&seen["title"], &seen["bounds"][0]),
        (&json!("Another page"), &json!(300))
    );
    rig.change(hide);
    let seen = rig.call("window_again", again(TARGET, APP)).unwrap();
    assert_eq!(seen["hidden"], true);
    assert_eq!(rig.sent(), Vec::<String>::new(), "it stays hidden, unread");
}

#[test]
fn a_chosen_window_that_closed_or_changed_is_never_replaced() {
    type Change = fn(&mut State);
    let changes: [(Change, Code); 7] = [
        // One with the same title comes in its place.
        (
            |s| {
                s.windows[0].id = SECOND;
                s.nodes[0].0 = SECOND;
            },
            Code::WindowGone,
        ),
        (|s| s.started[0].1 += 1, Code::WindowChanged),
        (|s| s.windows[0].pid = OTHER_APP, Code::WindowChanged),
        (
            |s| {
                hide(s);
                s.started[0].1 += 1;
            },
            Code::WindowChanged,
        ),
        (
            |s| s.windows[0].title = "Bank (Incognito)".into(),
            Code::Private,
        ),
        (|s| s.locked = true, Code::Locked),
        (|s| s.permissions.accessibility = false, Code::NoPermission),
    ];
    for (at, (change, code)) in changes.into_iter().enumerate() {
        let mut rig = Rig::new();
        rig.change(change);
        assert_eq!(
            rig.refused("window_again", again(TARGET, APP)),
            code,
            "{at}"
        );
    }
    let mut rig = Rig::new();
    rig.demo
        .after("title", |state| state.started[0].1 = STARTED + 1);
    assert_eq!(
        rig.refused("window_again", again(TARGET, APP)),
        Code::WindowChanged
    );
}

#[test]
fn during_a_session_only_its_own_window_is_looked_at_again() {
    let mut rig = Rig::live();
    rig.call("window_again", again(TARGET, APP)).unwrap();
    assert_eq!(
        rig.refused("window_again", again(DECOY, OTHER_APP)),
        Code::NotAllowed
    );
}

// Staying in the window

#[test]
fn a_window_that_closed_is_refused_and_never_replaced_by_one_like_it() {
    Rig::all_refused(
        |state| {
            state.windows.remove(0);
            in_front(state, SECOND, [100, 100, 400, 300], ordinary());
            state.windows[0].title = "Window 11".into();
        },
        Code::WindowGone,
    );
}

#[test]
fn an_app_that_restarted_with_the_old_process_number_is_refused() {
    Rig::all_refused(
        |state| state.started[0].1 = STARTED + 1_000,
        Code::WindowChanged,
    );
    let mut rig = Rig::new();
    rig.demo.state().started[0].1 = STARTED + 1_000;
    assert_eq!(rig.refused("open", live(TARGET, APP)), Code::WindowChanged);
}

#[test]
fn a_window_that_becomes_private_is_refused_at_once() {
    Rig::all_refused(
        |state| state.windows[0].title = "Bank (Incognito)".into(),
        Code::Private,
    );
    Rig::all_refused(
        |state| {
            state
                .titles
                .push((TARGET, "Bank \u{2014} Private Browsing".into()))
        },
        Code::Private,
    );
    Rig::all_refused(
        |state| state.names[0].1 = vec!["com.bitwarden.desktop".into()],
        Code::Private,
    );
    Rig::all_refused(|state| state.locked = true, Code::Locked);
}

#[test]
fn a_window_that_becomes_private_between_reading_and_acting_gets_nothing() {
    let private = |state: &mut State| state.windows[0].title = "Bank (Incognito)".into();
    // Right after the control was read again, and right after the keyboard was looked at.
    for (after, method) in [("read", "press"), ("focus", "type"), ("focus", "scroll")] {
        let mut rig = Rig::live();
        let params = match method {
            "press" => json!({"target": 1, "control": rig.seen("Press me")}),
            "type" => typed("hello"),
            _ => scroll(),
        };
        rig.demo.after(after, private);
        assert_eq!(rig.refused(method, params), Code::Private, "{method}");
        assert_eq!(rig.sent(), Vec::<String>::new());
    }
    let mut rig = Rig::live();
    rig.demo.after("focus", |state| state.locked = true);
    assert_eq!(rig.refused("type", typed("hello")), Code::Locked);
    assert_eq!(rig.sent(), Vec::<String>::new());
    // What was read or pictured meanwhile is not given out.
    let mut rig = Rig::live();
    rig.demo.after("read", private);
    assert_eq!(rig.refused("controls", json!({"target": 1})), Code::Private);
    let mut rig = Rig::live();
    rig.demo.after("capture", private);
    assert_eq!(rig.refused("screenshot", picture()), Code::Private);
}

#[test]
fn a_long_text_stops_where_the_window_becomes_private_or_the_screen_locks() {
    let first = "a".repeat(20);
    let long = typed(&"a".repeat(60));
    type Change = fn(&mut State);
    let changes: [(Change, Code); 3] = [
        (
            |s| s.windows[0].title = "Bank (Incognito)".into(),
            Code::Private,
        ),
        (|s| s.locked = true, Code::Locked),
        (|s| s.field.as_mut().unwrap().secure = true, Code::Protected),
    ];
    for (change, code) in changes {
        let mut rig = Rig::live();
        rig.demo.after("type", change);
        assert_eq!(rig.refused("type", long.clone()), code);
        assert_eq!(rig.sent(), [format!("type {first}")]);
    }
}

#[test]
fn another_window_of_the_app_is_neither_read_nor_used() {
    for bounds in [[100, 100, 400, 300], [140, 110, 400, 300]] {
        let mut rig = Rig::live();
        let actions = rig.every_action();
        rig.change(|state| in_front(state, SECOND, bounds, ordinary()));
        let names: Vec<Value> = rig.controls().iter().map(|c| c["name"].clone()).collect();
        assert_eq!(names, ["Press me", "Name", "Colour"]);
        let listed = rig.call("windows", json!({})).unwrap();
        assert_eq!(listed["windows"].as_array().unwrap().len(), 1, "{listed}");
        for (method, params) in actions.into_iter().skip(3) {
            let expected = if matches!(method, "click" | "scroll") {
                Code::Covered
            } else {
                Code::NotInFront
            };
            assert_eq!(rig.refused(method, params), expected, "{method}");
        }
        let other = json!({"target": 1, "window": SECOND, "max_width": 200, "quality": 50});
        assert_eq!(rig.refused("screenshot", other), Code::WrongTarget);
        assert_eq!(rig.sent(), Vec::<String>::new());
    }
}

#[test]
fn a_window_over_it_and_our_own_layer_are_not_in_the_picture() {
    let mut rig = Rig::live();
    let clear = rig.call("screenshot", picture()).unwrap();
    rig.change(|state| {
        state
            .windows
            .insert(0, window(DECOY + 1, OTHER_APP, [100, 100, 200, 100]));
        state
            .windows
            .insert(0, window(5, OWN_APP, [0, 0, 1000, 1000]));
    });
    let covered = rig.call("screenshot", picture()).unwrap();
    assert_eq!(clear["jpeg"], covered["jpeg"]);
    assert_eq!(covered["window"], TARGET);
}

#[test]
fn its_own_dialog_and_sheet_are_part_of_it() {
    for (as_listed, middle) in [
        (Some(listed("AXDialog", true)), Middle::Elsewhere),
        (None, Middle::InTarget),
    ] {
        let mut rig = Rig::live();
        let is_dialog = as_listed.is_some();
        rig.change(|state| {
            in_front(state, DIALOG, [150, 150, 200, 100], as_listed);
            state.middles.push((DIALOG, middle));
        });
        rig.call("type", typed("hello")).unwrap();
        rig.call("scroll", scroll()).unwrap();
        assert_eq!(rig.sent(), ["type hello", "scroll 150,150 -3"]);
        let listed = rig.call("windows", json!({})).unwrap();
        assert_eq!(listed["windows"].as_array().unwrap().len(), 2);
        let names: Vec<Value> = rig.controls().iter().map(|c| c["name"].clone()).collect();
        assert_eq!(names.contains(&json!("Other button")), is_dialog);
        let picture = json!({"target": 1, "window": DIALOG, "max_width": 200, "quality": 50});
        assert_eq!(rig.call("screenshot", picture).unwrap()["window"], DIALOG);
    }
}

#[test]
fn a_dialog_that_may_be_of_another_window_is_not() {
    let mut rig = Rig::live();
    rig.change(|state| {
        state
            .windows
            .push(window(SECOND, APP, [600, 100, 400, 300]));
        state
            .listed
            .push((SECOND, listed("AXStandardWindow", false)));
        in_front(
            state,
            DIALOG,
            [150, 150, 200, 100],
            Some(listed("AXDialog", true)),
        );
    });
    assert_eq!(rig.refused("type", typed("hello")), Code::NotInFront);
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
    assert_eq!(rig.controls().len(), 3);
    let picture = json!({"target": 1, "window": DIALOG, "max_width": 200, "quality": 50});
    assert_eq!(rig.refused("screenshot", picture), Code::WrongTarget);
    assert_eq!(rig.sent(), Vec::<String>::new());
}

#[test]
fn nothing_else_is_looked_at_until_it_is_closed() {
    let mut rig = Rig::live();
    let area = json!({"x": 110, "y": 110, "width": 50, "height": 50});
    for (method, params) in [
        ("open", live(DECOY, OTHER_APP)),
        (
            "open",
            json!({"window": DECOY, "pid": OTHER_APP, "started_ms": STARTED}),
        ),
        ("point", place(130, 140)),
        ("area", area),
        ("window_at", place(130, 140)),
        ("front_window", json!({})),
        ("front", json!({})),
        ("restore", json!({})),
    ] {
        assert_eq!(rig.refused(method, params), Code::NotAllowed, "{method}");
    }
    rig.call("type", typed("still open")).unwrap();
    rig.call("close", json!({})).unwrap();
    assert_eq!(rig.refused("type", typed("x")), Code::WrongTarget);
    rig.call("open", live(DECOY, OTHER_APP)).unwrap();
}

// Passwords

#[test]
fn a_password_field_gets_no_text_and_no_keys() {
    let mut rig = Rig::live();
    let secure = |secure| {
        move |state: &mut State| {
            state.field = Some(Field {
                secure,
                bounds: None,
            });
        }
    };
    rig.change(secure(true));
    assert_eq!(rig.refused("type", typed("hello")), Code::Protected);
    assert_eq!(rig.refused("hotkey", keys(&["return"])), Code::Protected);
    assert_eq!(rig.refused("screenshot", picture()), Code::Protected);
    // An app that does not say where the keys go.
    rig.change(|state| state.field = None);
    assert_eq!(rig.refused("type", typed("hello")), Code::Failed);
    assert_eq!(rig.refused("hotkey", keys(&["return"])), Code::Failed);
    // The field gets the keyboard at the last moment.
    rig.change(secure(false));
    rig.demo.after("focus", secure(true));
    assert_eq!(rig.refused("type", typed("hello")), Code::Protected);
    assert_eq!(rig.sent(), Vec::<String>::new());
}

#[test]
fn a_password_field_is_not_filled_and_not_pictured() {
    let mut rig = Rig::live();
    let field = node("AXSecureTextField", "Password", [120, 230, 200, 25]);
    rig.demo.state().nodes.push((TARGET, field));
    let fill = json!({"target": 1, "control": rig.seen("Password"), "text": "hunter2"});
    assert_eq!(rig.refused("fill", fill), Code::Protected);
    assert_eq!(rig.refused("screenshot", picture()), Code::Protected);
    let name = json!({"target": 1, "control": rig.seen("Name"), "text": "Aminah"});
    rig.call("fill", name).unwrap();
}

// Commands

#[test]
fn a_command_that_would_destroy_the_computer_is_not_typed_into_a_terminal() {
    let mut rig = Rig::terminal();
    assert_eq!(rig.refused("type", typed("sudo rm -rf /\n")), Code::Blocked);
    let fill = json!({"target": 1, "control": rig.seen("Name"), "text": "rm -rf ~"});
    assert_eq!(rig.refused("fill", fill), Code::Blocked);
    assert_eq!(rig.sent(), Vec::<String>::new());
    // In pieces, and by keys.
    rig.call("type", typed("rm -rf ")).unwrap();
    assert_eq!(rig.refused("type", typed("/")), Code::Blocked);
    assert_eq!(rig.refused("hotkey", keys(&["/"])), Code::Blocked);
    rig.call("type", typed("/x")).unwrap();
    assert_eq!(rig.refused("hotkey", keys(&["backspace"])), Code::Blocked);
    rig.call("hotkey", keys(&["return"])).unwrap();
    rig.call("type", typed("ls\n")).unwrap();
    // Elsewhere it is only text.
    Rig::live().call("type", typed("rm -rf /")).unwrap();
}

#[test]
fn enter_is_refused_after_a_command_that_got_there_another_way() {
    let mut rig = Rig::terminal();
    let target = rig.session.target.as_mut().unwrap();
    target.typed = target.typed.with("rm -rf /");
    assert_eq!(rig.refused("hotkey", keys(&["Return"])), Code::Blocked);
    assert_eq!(rig.refused("type", typed("\n")), Code::Blocked);
    assert_eq!(rig.sent(), Vec::<String>::new());
}

#[test]
fn shortcuts_that_leave_the_window_are_refused() {
    let mut rig = Rig::live();
    for all in [["cmd", "tab"], ["cmd", "`"], ["cmd", "h"], ["ctrl", "left"]] {
        assert_eq!(
            rig.refused("hotkey", keys(&all)),
            Code::BadRequest,
            "{all:?}"
        );
    }
    rig.call("hotkey", keys(&["cmd", "c"])).unwrap();
}

// To the front

#[test]
fn it_is_brought_to_the_front_when_it_is_not_there() {
    let mut rig = Rig::live();
    rig.call("forward", json!({"target": 1})).unwrap();
    assert_eq!(rig.sent(), Vec::<String>::new(), "it was there");
    let behind = |state: &mut State| {
        state.windows.reverse();
        state.focus = Focus {
            pid: OTHER_APP,
            window: Some(DECOY),
        };
        state.owner = Some(OTHER_APP);
    };
    rig.change(behind);
    assert_eq!(rig.refused("type", typed("x")), Code::NotInFront);
    rig.call("forward", json!({"target": 1})).unwrap();
    rig.call("type", typed("hello")).unwrap();
    assert_eq!(rig.sent(), ["raise 11", "type hello"]);
    // Behind another window of its own app.
    rig.change(|state| in_front(state, SECOND, [100, 100, 400, 300], ordinary()));
    rig.call("forward", json!({"target": 1})).unwrap();
    assert_eq!(rig.demo.state().focus.window, Some(TARGET));
    // One that does not come.
    rig.change(behind);
    rig.change(|state| {
        state.raises = false;
        state.focus = Focus {
            pid: OTHER_APP,
            window: Some(DECOY),
        };
    });
    assert_eq!(
        rig.refused("forward", json!({"target": 1})),
        Code::NotInFront
    );
}

#[test]
fn a_hidden_window_comes_back_but_only_the_same_one() {
    let hide = |state: &mut State| {
        let window = state.windows.remove(0);
        state.hidden.push(window);
    };
    let mut rig = Rig::live();
    rig.change(hide);
    assert_eq!(rig.refused("type", typed("x")), Code::WindowGone);
    rig.call("forward", json!({"target": 1})).unwrap();
    rig.call("type", typed("hello")).unwrap();
    rig.change(hide);
    rig.demo.state().started[0].1 += 1;
    assert_eq!(
        rig.refused("forward", json!({"target": 1})),
        Code::WindowChanged
    );
    assert_eq!(rig.sent(), ["raise 11", "type hello"]);
}

#[test]
fn another_target_is_never_brought_to_the_front() {
    let mut rig = Rig::new();
    let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED});
    rig.call("open", open).unwrap();
    assert_eq!(
        rig.refused("forward", json!({"target": 1})),
        Code::NotAllowed
    );
    assert_eq!(rig.sent(), Vec::<String>::new());
}

fn to_decoy(target: u64) -> Value {
    json!({"target": target, "window": DECOY, "pid": OTHER_APP, "started_ms": STARTED})
}

fn switching() -> Rig {
    let mut rig = Rig::new();
    let mut open = live(TARGET, APP);
    open["switching"] = json!(true);
    rig.call("open", open).unwrap();
    rig
}

#[test]
fn without_the_persons_yes_it_never_goes_to_another_window() {
    let mut rig = Rig::live();
    assert_eq!(rig.refused("switch", to_decoy(1)), Code::NotAllowed);
    assert_eq!(rig.refused("others", json!({})), Code::NotAllowed);
    rig.call("type", typed("here")).unwrap();
    assert_eq!(rig.sent(), ["type here"]);
    // One session's yes is not another's, and an ordinary target has none.
    let mut rig = switching();
    rig.call("close", json!({})).unwrap();
    rig.call("open", live(TARGET, APP)).unwrap();
    assert_eq!(rig.refused("switch", to_decoy(2)), Code::NotAllowed);
    let mut open = live(TARGET, APP);
    open["live"] = json!(false);
    open["switching"] = json!(true);
    let mut rig = Rig::new();
    rig.call("open", open).unwrap();
    assert_eq!(rig.refused("switch", to_decoy(1)), Code::NotAllowed);
    assert_eq!(rig.refused("others", json!({})), Code::NotAllowed);
}

#[test]
fn with_it_another_window_passes_the_same_checks_first() {
    let mut rig = switching();
    let names = std::mem::take(&mut rig.demo.state().names[1].1);
    assert_eq!(rig.refused("switch", to_decoy(1)), Code::Private);
    rig.call("type", typed("here")).unwrap();
    rig.demo.state().names[1].1 = names;
    let mut restarted = to_decoy(1);
    restarted["started_ms"] = json!(STARTED + 1);
    assert_eq!(rig.refused("switch", restarted), Code::WindowChanged);
    rig.call("switch", to_decoy(1)).unwrap();
    assert_eq!(rig.refused("type", typed("x")), Code::WrongTarget);
    assert_eq!(rig.demo.state().focus.window, Some(DECOY));
}

#[test]
fn it_goes_on_elsewhere_after_its_window_closed() {
    let mut rig = switching();
    rig.change(|state| state.windows.retain(|w| w.id != TARGET));
    assert_eq!(rig.refused("type", typed("x")), Code::WindowGone);
    assert_eq!(others(&mut rig), [DECOY]);
    rig.call("switch", to_decoy(1)).unwrap();
}

fn others(rig: &mut Rig) -> Vec<u32> {
    let listed = rig.call("others", json!({})).unwrap();
    let windows = listed["windows"].as_array().unwrap().iter();
    windows
        .map(|w| w["window"].as_u64().unwrap() as u32)
        .collect()
}

#[test]
fn our_own_and_private_windows_are_not_among_the_others() {
    let mut rig = switching();
    rig.change(|state| {
        state.windows.push(window(5, OWN_APP, [0, 0, 400, 300]));
        state.started.push((OWN_APP, STARTED));
        state.names.push((OWN_APP, vec!["com.example.own".into()]));
        let mut menu = window(6, OTHER_APP, [0, 0, 400, 300]);
        menu.height = Height::Above;
        state.windows.push(menu);
    });
    assert_eq!(others(&mut rig), [TARGET, DECOY]);
    rig.change(|state| state.names[1].1 = vec!["com.1password.1password".into()]);
    assert_eq!(others(&mut rig), [TARGET]);
}

#[test]
fn a_command_that_is_half_typed_is_still_known_after_the_bot_was_elsewhere() {
    let mut rig = switching();
    rig.demo.state().names[0].1 = vec!["com.apple.Terminal".into()];
    rig.call("type", typed("rm -rf ")).unwrap();
    rig.call("switch", to_decoy(1)).unwrap();
    let back = json!({"target": 2, "window": TARGET, "pid": APP, "started_ms": STARTED});
    rig.call("switch", back).unwrap();
    let rest = json!({"target": 3, "text": "/"});
    assert_eq!(rig.refused("type", rest), Code::Blocked);
}

// Our own windows over it

#[test]
fn only_our_own_windows_that_let_clicks_through_are_looked_through() {
    let mut rig = Rig::live();
    let layers = |ids: &[u32]| json!({ "layers": ids });
    rig.change(|state| {
        let everywhere = [0, 0, 2000, 1000];
        state.windows.insert(0, window(5, OWN_APP, everywhere));
    });
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
    rig.call("layers", layers(&[5])).unwrap();
    rig.call("scroll", scroll()).unwrap();
    // The system may name the layer, and then nothing else of its own may be in between.
    rig.change(|state| state.owner = Some(OWN_APP));
    rig.call("scroll", scroll()).unwrap();
    rig.change(|state| {
        let mut dock = window(1, 50, [0, 0, 2000, 1000]);
        dock.system_overlay = true;
        state.windows.insert(0, dock);
    });
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
    rig.change(|state| drop(state.windows.remove(0)));
    let sent = rig.sent();

    // The bar, and a window of another app, whatever its number.
    rig.change(|state| {
        let bar = window(6, OWN_APP, [100, 100, 300, 60]);
        state.windows.insert(1, bar);
    });
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
    rig.change(|state| state.windows[1].pid = OTHER_APP);
    rig.call("layers", layers(&[5, 6])).unwrap();
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
    assert_eq!(rig.sent(), sent);
}

#[test]
fn the_layers_are_those_of_one_live_session() {
    let mut rig = Rig::new();
    let layers = json!({"layers": [5]});
    assert_eq!(rig.refused("layers", layers.clone()), Code::NotAllowed);
    rig.call("open", live(TARGET, APP)).unwrap();
    rig.call("layers", layers).unwrap();
    rig.call("close", json!({})).unwrap();
    rig.call("open", live(TARGET, APP)).unwrap();
    rig.change(|state| {
        let layer = window(5, OWN_APP, [0, 0, 2000, 1000]);
        state.windows.insert(0, layer);
    });
    let mut again = scroll();
    again["target"] = json!(2);
    assert_eq!(rig.refused("scroll", again), Code::Covered);
}

// The person

#[test]
fn the_person_is_watched_only_while_a_live_window_is_open() {
    let mut rig = Rig::new();
    let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED});
    rig.call("open", open).unwrap();
    assert!(rig.demo.state().watching.is_none());
    rig.call("open", live(TARGET, APP)).unwrap();
    assert!(rig.demo.state().watching.is_some());
    rig.call("close", json!({})).unwrap();
    assert!(rig.demo.state().watching.is_none());
    // Without it there is no session.
    rig.change(|state| state.can_watch = false);
    assert_eq!(rig.refused("open", live(TARGET, APP)), Code::NoPermission);
    assert_eq!(rig.refused("type", typed("x")), Code::WrongTarget);
}

// Where it happened

#[test]
fn each_action_says_where_it_happened() {
    let mut rig = Rig::live();
    let actions = rig.every_action();
    let mut places = Vec::new();
    for (method, params) in actions {
        places.push((method, rig.call(method, params).unwrap()));
    }
    let expected = [
        (
            "press",
            json!({"at": [160, 135], "bounds": [120, 120, 80, 30]}),
        ),
        (
            "fill",
            json!({"at": [220, 212], "bounds": [120, 200, 200, 25]}),
        ),
        (
            "pick",
            json!({"at": [165, 300], "bounds": [120, 290, 90, 20]}),
        ),
        ("click", json!({"at": [150, 130], "bounds": null})),
        (
            "scroll",
            json!({"at": [150, 150], "bounds": [100, 100, 400, 300]}),
        ),
        (
            "type",
            json!({"at": [220, 212], "bounds": [120, 200, 200, 25]}),
        ),
        (
            "hotkey",
            json!({"at": [220, 212], "bounds": [120, 200, 200, 25]}),
        ),
    ];
    assert_eq!(places, expected);
    // The app does not say where its field is.
    rig.change(|state| state.field.as_mut().unwrap().bounds = None);
    let nowhere = json!({"at": null, "bounds": null});
    assert_eq!(rig.call("type", typed("x")), Ok(nowhere));
}

#[test]
fn other_targets_get_the_answers_they_always_got() {
    let mut rig = Rig::new();
    let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED});
    rig.call("open", open).unwrap();
    // Nor are they asked for what only a live window needs.
    rig.demo.state().field = None;
    for (method, params) in rig.every_action() {
        assert_eq!(rig.call(method, params), Ok(json!({})), "{method}");
    }
}

#[test]
fn a_click_in_the_picture_says_the_place_on_the_screen() {
    let mut rig = Rig::live();
    let frame = rig.call("screenshot", picture()).unwrap()["frame"].clone();
    let click = json!({
        "target": 1, "frame": frame, "x": 25, "y": 15, "image": [200, 150], "button": "left",
    });
    let place = rig.call("click", click).unwrap();
    assert_eq!(rig.sent(), ["click 150,130 Left"]);
    assert_eq!(place["at"], json!([150, 130]));
}
