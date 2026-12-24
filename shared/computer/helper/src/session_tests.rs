use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};

use serde_json::{Value, json};

use super::*;
use crate::demo::{APP, DECOY, Demo, OTHER_APP, STARTED, TARGET, node, window};
use crate::desktop::{Focus, Permissions};
use crate::protocol::parse;

struct Rig {
    demo: Demo,
    session: Session<Demo>,
    now: Arc<AtomicU64>,
}

impl Rig {
    /// With the target open as number 1.
    fn new() -> Self {
        let demo = Demo::default();
        let session = Session::new(demo.clone());
        let now = Arc::new(AtomicU64::new(0));
        let mut rig = Self { demo, session, now };
        assert_eq!(rig.open(), Ok(json!({"target": 1})));
        rig
    }

    fn open(&mut self) -> Answer<Value> {
        self.call(
            "open",
            json!({"window": TARGET, "pid": APP, "started_ms": STARTED}),
        )
    }

    fn call_after(&mut self, method: &str, params: Value, first: bool) -> Answer<Value> {
        let line = json!({"v": 1, "id": 1, "method": method, "params": params}).to_string();
        let request = parse(line.as_bytes()).expect("a request the helper knows");
        let stop = Stop::new(Arc::clone(&self.now), self.now.load(Ordering::SeqCst));
        self.session.run(&request.call, &stop, first)
    }

    fn call(&mut self, method: &str, params: Value) -> Answer<Value> {
        self.call_after(method, params, true)
    }

    fn refused(&mut self, method: &str, params: Value) -> Code {
        let result = self.call(method, params);
        result.expect_err("it should be refused").code
    }

    fn controls(&mut self) -> Vec<Value> {
        let all = self.call("controls", json!({"target": 1})).unwrap();
        all["controls"].as_array().unwrap().clone()
    }

    /// The control as the app would hand it back.
    fn seen(&mut self, name: &str) -> Value {
        let all = self.controls();
        let found = all.iter().find(|c| c["name"] == name).unwrap();
        json!({"id": found["id"], "role": found["role"], "name": name, "bounds": found["bounds"]})
    }

    fn picture(&mut self) -> Value {
        self.call(
            "screenshot",
            json!({"target": 1, "max_width": 200, "quality": 50}),
        )
        .unwrap()
    }

    fn click_at(&mut self, frame: &Value, x: i32, y: i32) -> Value {
        json!({"target": 1, "frame": frame["frame"], "x": x, "y": y, "button": "left"})
    }

    fn sent(&self) -> Vec<String> {
        self.demo.state().sent.clone()
    }

    fn decoy_in_front(state: &mut crate::demo::State) {
        state.windows.reverse();
        state.focus = Focus {
            pid: OTHER_APP,
            window: Some(DECOY),
        };
        state.owner = Some(OTHER_APP);
    }
}

fn scroll() -> Value {
    json!({"target": 1, "x": 150, "y": 150, "clicks": -3})
}

fn typed(text: &str) -> Value {
    json!({"target": 1, "text": text})
}

fn shortcut(keys: &[&str]) -> Value {
    json!({"target": 1, "keys": keys})
}

#[test]
fn every_action_reaches_the_target() {
    let mut rig = Rig::new();
    let button = rig.seen("Press me");
    rig.call("press", json!({"target": 1, "control": button}))
        .unwrap();
    let field = rig.seen("Name");
    rig.call(
        "fill",
        json!({"target": 1, "control": field, "text": "Aminah"}),
    )
    .unwrap();
    let frame = rig.picture();
    let click = rig.click_at(&frame, 150, 130);
    rig.call("click", click).unwrap();
    rig.call("scroll", scroll()).unwrap();
    rig.call("type", typed("hello")).unwrap();
    rig.call("hotkey", shortcut(&["cmd", "k"])).unwrap();
    let expected = [
        "press 11 Press me",
        "fill 11 Name",
        "click 150,130 Left",
        "scroll 150,150 -3",
        "type hello",
        "hotkey cmd+k",
    ];
    assert_eq!(rig.sent(), expected);
}

#[test]
fn another_app_in_front_refuses_all_input_and_sends_nothing() {
    let mut rig = Rig::new();
    let frame = rig.picture();
    let click = rig.click_at(&frame, 150, 130);
    Rig::decoy_in_front(&mut rig.demo.state());

    assert_eq!(rig.refused("click", click), Code::Covered);
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
    assert_eq!(rig.refused("type", typed("x")), Code::NotInFront);
    assert_eq!(
        rig.refused("hotkey", shortcut(&["cmd", "k"])),
        Code::NotInFront
    );
    assert!(rig.sent().is_empty());
}

#[test]
fn a_press_by_name_from_behind_goes_to_the_target_and_never_to_the_app_in_front() {
    let mut rig = Rig::new();
    let button = rig.seen("Press me");
    Rig::decoy_in_front(&mut rig.demo.state());
    rig.call("press", json!({"target": 1, "control": button}))
        .unwrap();
    assert_eq!(rig.sent(), ["press 11 Press me"]);
}

#[test]
fn the_click_is_refused_when_only_the_keyboard_is_elsewhere() {
    let mut rig = Rig::new();
    let frame = rig.picture();
    let click = rig.click_at(&frame, 150, 130);
    rig.demo.state().focus.pid = OTHER_APP;
    assert_eq!(rig.refused("click", click), Code::NotInFront);
    assert_eq!(rig.refused("scroll", scroll()), Code::NotInFront);
    assert!(rig.sent().is_empty());
}

#[test]
fn a_window_that_comes_over_the_place_at_the_last_moment_stops_the_input() {
    // After the last look at who has the keyboard, and before the last list of windows.
    let mut rig = Rig::new();
    rig.demo.after("focus", |state| state.windows.reverse());
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);

    let mut rig = Rig::new();
    let frame = rig.picture();
    let click = rig.click_at(&frame, 150, 130);
    rig.demo.after("capture", |state| state.windows.reverse());
    assert_eq!(rig.refused("click", click), Code::Covered);
    assert!(rig.sent().is_empty());
}

#[test]
fn a_window_that_closes_at_the_last_moment_stops_the_action() {
    let mut rig = Rig::new();
    let button = rig.seen("Press me");
    rig.demo.after("read", |state| {
        state.windows.remove(0);
    });
    let press = json!({"target": 1, "control": button});
    assert_eq!(rig.refused("press", press), Code::WindowGone);

    let mut rig = Rig::new();
    rig.demo.after("focus", |state| {
        state.windows.remove(0);
    });
    assert_eq!(rig.refused("type", typed("x")), Code::WindowGone);
    assert!(rig.sent().is_empty());
}

#[test]
fn a_number_that_passed_to_another_process_is_not_the_target() {
    let mut rig = Rig::new();
    let button = rig.seen("Press me");
    let press = json!({"target": 1, "control": button});
    rig.demo.state().windows[0].pid = OTHER_APP;
    assert_eq!(rig.refused("press", press.clone()), Code::WindowChanged);

    // The same pid, given to a process that started later.
    rig.demo.state().windows[0].pid = APP;
    rig.demo.state().started[0].1 += 1000;
    assert_eq!(rig.refused("press", press), Code::WindowChanged);
    assert_eq!(rig.refused("scroll", scroll()), Code::WindowChanged);
    let look = json!({"target": 1});
    assert_eq!(rig.refused("controls", look), Code::WindowChanged);
    let look = json!({"target": 1, "max_width": 9, "quality": 50});
    assert_eq!(rig.refused("screenshot", look), Code::WindowChanged);
    assert_eq!(rig.open().unwrap_err().code, Code::WindowChanged);
    assert!(rig.sent().is_empty());
}

#[test]
fn an_earlier_target_is_refused() {
    let mut rig = Rig::new();
    rig.open().unwrap();
    assert_eq!(rig.refused("type", typed("x")), Code::WrongTarget);
    rig.call("close", json!({})).unwrap();
    let look = json!({"target": 2});
    assert_eq!(rig.refused("controls", look), Code::WrongTarget);
    assert_eq!(rig.sent(), ["release"]);
}

#[test]
fn a_control_that_moved_or_changed_its_name_is_stale() {
    let mut rig = Rig::new();
    let button = rig.seen("Press me");
    let press = json!({"target": 1, "control": button});
    // Little enough to keep the library's id, which only knows the place roughly.
    rig.demo.state().nodes[0].1.x += 1;
    assert_eq!(rig.refused("press", press.clone()), Code::Stale);
    rig.demo.state().nodes[0].1 = node("AXButton", "Delete", [120, 120, 80, 30]);
    assert_eq!(rig.refused("press", press), Code::Stale);
    assert!(rig.sent().is_empty());
}

#[test]
fn a_click_on_an_old_picture_is_refused() {
    let mut rig = Rig::new();
    let frame = rig.picture();
    let click = rig.click_at(&frame, 150, 130);
    rig.demo.state().colour = 10;
    assert_eq!(rig.refused("click", click), Code::Stale);

    let frame = rig.picture();
    let click = rig.click_at(&frame, 150, 130);
    rig.demo.state().windows[0].bounds.x += 5;
    assert_eq!(rig.refused("click", click), Code::Stale, "it moved");

    let unknown = json!({"frame": 99});
    let click = rig.click_at(&unknown, 150, 130);
    assert_eq!(rig.refused("click", click), Code::Stale);
    assert!(rig.sent().is_empty());
}

#[test]
fn a_place_outside_the_window_is_refused() {
    let mut rig = Rig::new();
    let frame = rig.picture();
    let click = rig.click_at(&frame, 99, 130);
    assert_eq!(rig.refused("click", click), Code::OutsideWindow);
    let scroll = json!({"target": 1, "x": 500, "y": 150, "clicks": 1});
    assert_eq!(rig.refused("scroll", scroll), Code::OutsideWindow);
    assert!(rig.sent().is_empty());
}

#[test]
fn a_pixel_of_a_smaller_picture_becomes_a_place_on_the_screen() {
    let mut rig = Rig::new();
    let frame = rig.picture();
    assert_eq!(
        (&frame["width"], &frame["height"]),
        (&json!(200), &json!(150))
    );
    let click = json!({
        "target": 1, "frame": frame["frame"], "x": 25, "y": 15, "image": [200, 150],
        "button": "right", "double": true,
    });
    rig.call("click", click).unwrap();
    assert_eq!(rig.sent(), ["click 150,130 Right twice"]);
}

#[test]
fn an_unchanged_picture_is_not_sent_again() {
    let mut rig = Rig::new();
    let first = rig.picture();
    assert!(first["jpeg"].is_string());
    let again = json!({"target": 1, "max_width": 200, "quality": 50, "since": first["frame"]});
    let same = rig.call("screenshot", again.clone()).unwrap();
    assert_eq!(same["unchanged"], true);
    assert!(same.get("jpeg").is_none());
    rig.demo.state().colour = 10;
    let other = rig.call("screenshot", again).unwrap();
    assert_eq!(other["unchanged"], false);
    assert_ne!(other["frame"], first["frame"]);
}

#[test]
fn a_window_that_belongs_to_the_target_can_be_clicked_and_another_of_the_app_cannot() {
    let mut rig = Rig::new();
    rig.demo
        .state()
        .windows
        .insert(0, window(12, APP, [150, 120, 100, 100]));
    let target = rig.picture();
    let click = rig.click_at(&target, 160, 130);
    assert_eq!(rig.refused("click", click.clone()), Code::Covered);
    assert_eq!(
        rig.refused(
            "scroll",
            json!({"target": 1, "x": 160, "y": 130, "clicks": 1})
        ),
        Code::Covered
    );
    let look = json!({"target": 1, "window": 12, "max_width": 0, "quality": 50});
    assert_eq!(rig.refused("screenshot", look.clone()), Code::WrongTarget);

    rig.demo.state().belongs = vec![(12, Kind::Attached)];
    // The place was chosen on a picture without the sheet.
    assert_eq!(rig.refused("click", click), Code::Covered);
    let sheet = rig.call("screenshot", look).unwrap();
    assert_eq!(
        (&sheet["window"], &sheet["width"]),
        (&json!(12), &json!(100))
    );
    let click = rig.click_at(&sheet, 160, 130);
    rig.call("click", click).unwrap();
    assert_eq!(rig.sent(), ["click 160,130 Left"]);
}

#[test]
fn keys_go_to_the_targets_own_dialog_and_not_to_another_window_of_the_app() {
    let mut rig = Rig::new();
    {
        let mut state = rig.demo.state();
        state.windows.insert(0, window(12, APP, [900, 0, 50, 50]));
        state.focus.window = Some(12);
    }
    assert_eq!(rig.refused("type", typed("x")), Code::NotInFront);
    rig.demo.state().belongs = vec![(12, Kind::Dialog)];
    rig.call("type", typed("x")).unwrap();
    rig.demo.state().focus.window = None;
    assert_eq!(rig.refused("type", typed("y")), Code::NotInFront);
    assert_eq!(rig.sent(), ["type x"]);
}

#[test]
fn the_controls_of_a_dialog_are_read_and_pressed_in_the_dialog() {
    let mut rig = Rig::new();
    {
        let mut state = rig.demo.state();
        state
            .windows
            .insert(0, window(12, APP, [100, 100, 200, 200]));
        state.belongs = vec![(12, Kind::Dialog)];
        let same = node("AXButton", "Press me", [120, 120, 80, 30]);
        state.nodes.push((12, same));
    }
    let all = rig.controls();
    let ids: Vec<&str> = all
        .iter()
        .filter(|c| c["name"] == "Press me")
        .filter_map(|c| c["id"].as_str())
        .collect();
    assert_eq!(ids.len(), 2);
    assert!(ids[0].starts_with("11/") && ids[1].starts_with("12/"));
    let control = json!({
        "id": ids[1], "role": "AXButton", "name": "Press me", "bounds": [120, 120, 80, 30],
    });
    let press = json!({"target": 1, "control": control});
    rig.call("press", press.clone()).unwrap();
    assert_eq!(rig.sent(), ["press 12 Press me"]);

    // A window that is not the target's cannot be named to reach another app.
    let mut other = press;
    other["control"]["id"] = json!(ids[1].replace("12/", "22/"));
    assert_eq!(rig.refused("press", other), Code::WrongTarget);
}

#[test]
fn a_menu_item_is_picked_by_its_whole_name() {
    let mut rig = Rig::new();
    let menu = rig.seen("Colour");
    let pick = |item: &str| json!({"target": 1, "control": menu, "item": item});
    rig.call("pick", pick("Green")).unwrap();
    assert_eq!(rig.sent(), ["press 11 Colour", "press 11 Green"]);
    assert_eq!(rig.refused("pick", pick("Gre")), Code::NotFound);
}

#[test]
fn only_what_changed_is_read_again() {
    let mut rig = Rig::new();
    let all = rig.call("controls", json!({"target": 1})).unwrap();
    assert_eq!((&all["revision"], &all["full"]), (&json!(1), &json!(true)));
    let same = json!({"target": 1, "since": 1});
    let nothing = rig.call("controls", same.clone()).unwrap();
    assert_eq!(
        nothing,
        json!({"revision": 1, "full": false, "added": [], "changed": [], "removed": []})
    );
    rig.demo.state().nodes[1].1.text = "Aminah".into();
    rig.demo.state().nodes.remove(0);
    let some = rig.call("controls", same).unwrap();
    assert_eq!(some["changed"][0]["text"], "Aminah");
    assert_eq!(some["removed"].as_array().unwrap().len(), 1);
    let forgotten = json!({"target": 1, "since": 77});
    assert_eq!(rig.call("controls", forgotten).unwrap()["full"], true);
}

#[test]
fn a_mouse_that_the_person_moved_stops_the_actions_after_it() {
    let mut rig = Rig::new();
    rig.call_after("scroll", scroll(), true).unwrap();
    // Where the scroll left it.
    rig.call_after("scroll", scroll(), false).unwrap();
    rig.demo.state().cursor = (400, 300);
    let result = rig.call_after("type", typed("x"), false);
    assert_eq!(result.unwrap_err().code, Code::UserTookOver);
    // Asked for once nothing was waiting: the mouse may be anywhere.
    rig.call_after("type", typed("y"), true).unwrap();
    assert_eq!(rig.sent().last().unwrap(), "type y");
}

#[test]
fn a_long_text_is_checked_piece_by_piece() {
    let text = format!("{}😀{}", "a".repeat(19), "b".repeat(30));
    let parts = pieces(&text);
    assert_eq!(parts.concat(), text);
    assert!(
        parts
            .iter()
            .all(|p| p.encode_utf16().count() <= PIECE_UNITS)
    );
    assert!(pieces("").is_empty());

    let mut rig = Rig::new();
    rig.demo.after("type", Rig::decoy_in_front);
    assert_eq!(rig.refused("type", typed(&text)), Code::NotInFront);
    assert_eq!(rig.sent(), [format!("type {}", parts[0])]);

    let mut rig = Rig::new();
    let now = Arc::clone(&rig.now);
    rig.demo.after("type", move |_| {
        now.fetch_add(1, Ordering::SeqCst);
    });
    assert_eq!(rig.refused("type", typed(&text)), Code::Cancelled);
    assert_eq!(rig.sent().len(), 1);
}

#[test]
fn a_shortcut_that_the_system_takes_is_refused() {
    let mut rig = Rig::new();
    for keys in [
        &["cmd", "tab"][..],
        &["Command", " "],
        &["cmd", "shift", "4"],
        &["ctrl", "cmd", "q"],
    ] {
        assert_eq!(rig.refused("hotkey", shortcut(keys)), Code::BadRequest);
    }
    assert!(rig.sent().is_empty());
    rig.call("hotkey", shortcut(&["cmd", "4"])).unwrap();
}

#[test]
fn a_clear_layer_of_the_system_is_looked_through_only_when_the_system_agrees() {
    let mut rig = Rig::new();
    {
        let mut state = rig.demo.state();
        let mut dock = window(1, 50, [0, 0, 2000, 1000]);
        dock.system_overlay = true;
        state.windows.insert(0, dock);
    }
    rig.call("scroll", scroll()).unwrap();
    rig.demo.state().owner = None;
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
    rig.demo.state().windows.remove(0);
    rig.call("scroll", scroll()).unwrap();
    rig.demo.state().owner = Some(OTHER_APP);
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
}

#[test]
fn without_a_permission_nothing_is_tried() {
    let mut rig = Rig::new();
    let button = rig.seen("Press me");
    rig.demo.state().permissions = Permissions {
        screen_recording: false,
        accessibility: false,
    };
    let press = json!({"target": 1, "control": button});
    assert_eq!(rig.refused("press", press), Code::NoPermission);
    assert_eq!(rig.refused("type", typed("x")), Code::NoPermission);
    let look = json!({"target": 1, "max_width": 9, "quality": 50});
    assert_eq!(rig.refused("screenshot", look), Code::NoPermission);
    let status = rig.call("status", json!({})).unwrap();
    assert_eq!(status["accessibility"], false);
    assert!(rig.sent().is_empty());
}

#[test]
fn windows_are_listed_with_what_open_needs() {
    let mut rig = Rig::new();
    rig.demo.state().windows[1].invisible = true;
    rig.demo
        .state()
        .windows
        .insert(0, window(12, APP, [0, 0, 9, 9]));
    rig.demo.state().belongs = vec![(12, Kind::Menu)];
    let list = rig.call("windows", json!({})).unwrap();
    let list = list["windows"].as_array().unwrap();
    assert_eq!(list.len(), 2);
    assert_eq!(list[0]["belongs_as"], "menu");
    let target = &list[1];
    assert_eq!(target["belongs_as"], Value::Null);
    assert_eq!(
        (&target["window"], &target["pid"], &target["started_ms"]),
        (&json!(TARGET), &json!(APP), &json!(STARTED))
    );
}
