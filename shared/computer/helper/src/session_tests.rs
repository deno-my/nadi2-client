use std::sync::Arc;
use std::sync::atomic::{AtomicU64, Ordering};

use serde_json::{Value, json};

use super::*;
use crate::belonging::{Listed, Middle, Shown};
use crate::demo::{
    APP, DECOY, Demo, OTHER_APP, OWN_APP, STARTED, State, TARGET, listed, node, screen, window,
};
use crate::desktop::{Bounds, Focus, Height, Permissions};
use crate::point::Page;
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

/// A panel of the app itself does not activate the app. The target's window stays the first ordinary one, and
/// still the panel has the keyboard, lies over the place, or both.
#[test]
fn a_panel_of_our_own_is_in_the_way_until_it_leaves() {
    const PANEL: u32 = 90;
    let away = [600, 600, 560, 464];
    let over = [50, 50, 560, 464];
    for (bounds, has_keyboard, code) in [
        (away, true, Code::NotInFront),
        (over, false, Code::Covered),
        (over, true, Code::Covered),
    ] {
        let mut rig = Rig::new();
        let frame = rig.picture();
        let click = rig.click_at(&frame, 150, 130);
        let before = rig.demo.state().focus;
        {
            let mut state = rig.demo.state();
            state.windows.insert(0, window(PANEL, OWN_APP, bounds));
            if has_keyboard {
                state.focus = Focus {
                    pid: OWN_APP,
                    window: Some(PANEL),
                };
            }
        }
        assert_eq!(rig.refused("click", click.clone()), code);
        assert_eq!(rig.refused("scroll", scroll()), code);
        if has_keyboard {
            assert_eq!(rig.refused("type", typed("x")), Code::NotInFront);
        }
        assert!(rig.sent().is_empty());

        {
            let mut state = rig.demo.state();
            state.windows.remove(0);
            state.focus = before;
        }
        rig.call("click", click).unwrap();
        rig.call("scroll", scroll()).unwrap();
        rig.call("type", typed("x")).unwrap();
        assert_eq!(
            rig.sent(),
            ["click 150,130 Left", "scroll 150,150 -3", "type x"]
        );
    }
}

/// Our panel gave the keyboard back and left. What another app has there refuses the click as before.
#[test]
fn another_app_is_still_in_the_way_after_our_panel_left() {
    let mut rig = Rig::new();
    let frame = rig.picture();
    let click = rig.click_at(&frame, 150, 130);
    let foreign = window(DECOY + 1, OTHER_APP, [100, 100, 200, 100]);
    rig.demo.state().windows.insert(0, foreign);
    assert_eq!(rig.refused("click", click.clone()), Code::Covered);
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);

    let mut state = rig.demo.state();
    state.windows.remove(0);
    state.focus = Focus {
        pid: OTHER_APP,
        window: Some(DECOY),
    };
    drop(state);
    assert_eq!(rig.refused("click", click), Code::NotInFront);
    assert_eq!(rig.refused("scroll", scroll()), Code::NotInFront);
    assert!(rig.sent().is_empty());
}

fn forward() -> Value {
    json!({"target": 1})
}

#[test]
fn the_target_comes_to_the_front_before_it_is_clicked() {
    let mut rig = Rig::new();
    let frame = rig.picture();
    let click = rig.click_at(&frame, 150, 130);
    rig.call("forward", forward()).unwrap();
    assert!(rig.sent().is_empty(), "it was there");
    Rig::decoy_in_front(&mut rig.demo.state());
    rig.call("forward", forward()).unwrap();
    rig.call("click", click).unwrap();
    assert_eq!(rig.sent(), ["raise 11", "click 150,130 Left"]);
}

#[test]
fn an_app_in_front_that_does_not_say_which_window_has_the_keyboard_is_not_raised() {
    let mut rig = Rig::new();
    rig.demo.state().focus.window = None;
    rig.call("forward", forward()).unwrap();
    assert!(rig.sent().is_empty());
    // Behind another window of its own app it is.
    let other = window(12, APP, [100, 100, 400, 300]);
    rig.demo.state().windows.insert(0, other);
    rig.call("forward", forward()).unwrap();
    assert_eq!(rig.sent(), ["raise 11"]);
}

#[test]
fn a_target_that_does_not_come_to_the_front_is_refused() {
    let mut rig = Rig::new();
    Rig::decoy_in_front(&mut rig.demo.state());
    rig.demo.state().raises = false;
    assert_eq!(rig.refused("forward", forward()), Code::NotInFront);
    assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
    assert_eq!(rig.sent(), ["raise 11"]);
}

/// Only a live session brings back what the person put away.
#[test]
fn a_hidden_target_stays_hidden() {
    let mut rig = Rig::new();
    {
        let mut state = rig.demo.state();
        let window = state.windows.remove(0);
        state.hidden.push(window);
    }
    assert_eq!(rig.refused("forward", forward()), Code::WindowGone);
    assert!(rig.sent().is_empty());
}

#[test]
fn nothing_is_raised_while_the_person_types() {
    let mut rig = Rig::new();
    Rig::decoy_in_front(&mut rig.demo.state());
    rig.demo.state().since_key = Some(Duration::from_millis(100));
    assert_eq!(rig.refused("forward", forward()), Code::UserTookOver);
    assert!(rig.sent().is_empty());
    // It goes on after a pause.
    rig.demo.after("since_key", |state| {
        state.since_key = Some(Duration::from_secs(2));
    });
    rig.call("forward", forward()).unwrap();
    assert_eq!(rig.sent(), ["raise 11"]);
}

/// Raising the target is no way around a window that floats over it, ours or another's.
#[test]
fn what_floats_over_the_place_still_stops_the_click_after_raising() {
    for pid in [OWN_APP, OTHER_APP] {
        let mut rig = Rig::new();
        let frame = rig.picture();
        let click = rig.click_at(&frame, 150, 130);
        Rig::decoy_in_front(&mut rig.demo.state());
        rig.demo.after("raise", move |state| {
            state.windows.insert(0, window(90, pid, [50, 50, 560, 464]));
        });
        rig.call("forward", forward()).unwrap();
        assert_eq!(rig.refused("click", click), Code::Covered);
        assert_eq!(rig.refused("scroll", scroll()), Code::Covered);
        assert_eq!(rig.sent(), ["raise 11"]);
    }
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

/// A main screen with one point for each pixel, and a sharp one beside, above or below it.
const MAIN: [i32; 4] = [0, 0, 1920, 1080];
const SHARP: [[i32; 4]; 4] = [
    [1920, 200, 1470, 956],
    [-1470, 0, 1470, 956],
    [200, -956, 1470, 956],
    [-300, 1080, 1470, 956],
];

/// With the target in a corner of a screen and not on any other.
fn on_two_screens(sharp: [i32; 4], [x, y, ..]: [i32; 4]) -> Rig {
    let rig = Rig::new();
    let mut state = rig.demo.state();
    state.screens = vec![screen(MAIN, 1), screen(sharp, 2)];
    state.windows[0].bounds.x = x + 60;
    state.windows[0].bounds.y = y + 50;
    drop(state);
    rig
}

/// The corner of the target, and a click 50 points right and 30 below it by each way to say so.
fn clicks_in(rig: &mut Rig) -> [Value; 2] {
    let frame = rig.picture();
    let at = rig.demo.state().windows[0].bounds;
    let by_pixel = json!({
        "target": 1, "frame": frame["frame"], "x": 25, "y": 15,
        "image": [frame["width"], frame["height"]], "button": "left",
    });
    [rig.click_at(&frame, at.x + 50, at.y + 30), by_pixel]
}

#[test]
fn a_click_goes_to_the_same_place_on_either_of_two_screens() {
    for sharp in SHARP {
        for on in [MAIN, sharp] {
            let mut rig = on_two_screens(sharp, on);
            let at = rig.demo.state().windows[0].bounds;
            for click in clicks_in(&mut rig) {
                rig.call("click", click).unwrap();
            }
            let click = format!("click {},{} Left", at.x + 50, at.y + 30);
            assert_eq!(rig.sent(), [click.clone(), click], "{on:?} with {sharp:?}");
        }
    }
}

#[test]
fn the_part_of_a_window_without_its_margin_is_cut_right_on_either_screen() {
    for sharp in SHARP {
        for (on, scale) in [(MAIN, 1), (sharp, 2)] {
            let mut rig = on_two_screens(sharp, on);
            let whole = rig.demo.state().windows[0].bounds;
            let part = Bounds {
                x: whole.x + 20,
                y: whole.y + 20,
                width: 360,
                height: 260,
            };
            rig.demo.state().target_place = Some(part);
            let look = json!({"target": 1, "max_width": 0, "quality": 50});
            let picture = rig.call("screenshot", look).unwrap();
            let size = (&picture["width"], &picture["height"]);
            assert_eq!(size, (&json!(360 * scale), &json!(260 * scale)), "{on:?}");
            let click = json!({
                "target": 1, "frame": picture["frame"], "x": 90 * scale, "y": 30 * scale,
                "image": [360 * scale, 260 * scale], "button": "left",
            });
            rig.call("click", click).unwrap();
            let click = format!("click {},{} Left", part.x + 90, part.y + 30);
            assert_eq!(rig.sent(), [click]);
        }
    }
}

/// axp-cu gives the scale of the first screen a window touches, also when its picture has another.
#[test]
fn a_click_goes_to_the_same_place_in_a_window_that_is_on_both_screens() {
    let mut rig = on_two_screens(SHARP[0], SHARP[0]);
    // A tenth of it is on the main screen, and its picture is sharp.
    rig.demo.state().windows[0].bounds.x = 1920 - 40;
    for click in clicks_in(&mut rig) {
        rig.call("click", click).unwrap();
    }
    let click = format!("click {},{} Left", 1920 - 40 + 50, 250 + 30);
    assert_eq!(rig.sent(), [click.clone(), click]);
}

/// By the scale of the main screen it would be a quarter of the window.
#[test]
fn a_window_with_a_margin_that_is_on_both_screens_is_shown_whole() {
    let mut rig = on_two_screens(SHARP[0], SHARP[0]);
    rig.demo.state().windows[0].bounds.x = 1920 - 40;
    rig.demo.state().target_place = Some(Bounds {
        x: 1920 - 20,
        y: 270,
        width: 360,
        height: 260,
    });
    let look = json!({"target": 1, "max_width": 0, "quality": 50});
    let picture = rig.call("screenshot", look).unwrap();
    assert_eq!(
        (&picture["width"], &picture["height"]),
        (&json!(720), &json!(520))
    );
}

/// Up to two points more or less on either side, also halves of one on a sharp screen.
fn a_little_off(scale: i32) -> Vec<[i32; 2]> {
    let most = 2 * scale;
    (-most..=most)
        .flat_map(|by| [[by, 0], [0, by], [by, by], [by, -by]])
        .collect()
}

/// The window server rounds, so the picture of an ordinary window need not have its size to the pixel.
#[test]
fn a_picture_that_is_a_point_or_two_off_is_shown_and_clicked_in() {
    for (on, scale) in [(MAIN, 1), (SHARP[0], 2)] {
        for off in a_little_off(scale) {
            for margin in [0, 20] {
                let mut rig = on_two_screens(SHARP[0], on);
                let whole = rig.demo.state().windows[0].bounds;
                rig.demo.state().off = off;
                if margin > 0 {
                    rig.demo.state().target_place = Some(Bounds {
                        x: whole.x + margin,
                        y: whole.y + margin,
                        width: whole.width - 2 * margin,
                        height: whole.height - 2 * margin,
                    });
                }
                for mut click in clicks_in(&mut rig) {
                    if margin > 0 && click.get("image").is_some() {
                        // The same place as without the margin, in the picture that has none.
                        let size = click["image"].clone();
                        let in_picture = |at: i32, side: usize, of: i32| {
                            f64::from(at - margin) * size[side].as_f64().unwrap() / f64::from(of)
                        };
                        click["x"] = json!(in_picture(50, 0, 360));
                        click["y"] = json!(in_picture(30, 1, 260));
                    }
                    let done = rig.call("click", click);
                    assert!(done.is_ok(), "{off:?} at {scale}, {margin}: {done:?}");
                }
                let click = format!("click {},{} Left", whole.x + 50, whole.y + 30);
                assert_eq!(rig.sent(), [click.clone(), click], "{off:?} at {scale}");
            }
        }
    }
}

#[test]
fn a_small_window_whose_picture_is_a_point_or_two_off_is_shown() {
    for (on, scale) in [(MAIN, 1), (SHARP[0], 2)] {
        for [width, height] in [[10, 10], [60, 60], [900, 12], [12, 700]] {
            for off in a_little_off(scale) {
                let mut rig = on_two_screens(SHARP[0], on);
                {
                    let mut state = rig.demo.state();
                    state.windows[0].bounds.width = width;
                    state.windows[0].bounds.height = height;
                    state.off = off;
                }
                let look = json!({"target": 1, "max_width": 0, "quality": 50});
                let seen = rig.call("screenshot", look);
                assert!(seen.is_ok(), "{width}x{height}, {off:?} at {scale}");
            }
        }
    }
}

/// No click by it, and the rest goes on by number.
#[test]
fn a_picture_of_only_a_part_of_the_window_is_a_failed_one() {
    for (on, scale) in [(MAIN, 1), (SHARP[0], 2)] {
        for off in [[3 * scale, 0], [0, 3 * scale], [0, -150 * scale]] {
            let mut rig = on_two_screens(SHARP[0], on);
            let clicks = clicks_in(&mut rig);
            let button = rig.seen("Press me");
            rig.demo.state().off = off;
            let look = json!({"target": 1, "max_width": 200, "quality": 50});
            assert_eq!(rig.refused("screenshot", look), Code::Failed, "{off:?}");
            for click in clicks {
                assert_eq!(rig.refused("click", click), Code::Failed, "{off:?}");
            }
            rig.call("press", json!({"target": 1, "control": button}))
                .unwrap();
            assert_eq!(rig.sent(), ["press 11 Press me"]);
        }
    }
}

#[test]
fn a_window_that_got_another_size_during_the_capture_is_stale_and_not_only_without_a_picture() {
    let mut rig = Rig::new();
    rig.demo.state().off = [50, 0];
    rig.demo
        .after("capture", |state| state.windows[0].bounds.width += 50);
    let look = json!({"target": 1, "max_width": 200, "quality": 50});
    assert_eq!(rig.refused("screenshot", look), Code::Stale);
}

#[test]
fn a_window_that_went_to_the_other_screen_after_the_look_is_not_clicked() {
    for sharp in SHARP {
        for (from, to) in [(MAIN, sharp), (sharp, MAIN)] {
            let mut rig = on_two_screens(sharp, from);
            let clicks = clicks_in(&mut rig);
            let button = rig.seen("Press me");
            {
                let mut state = rig.demo.state();
                let across = [to[0] - from[0], to[1] - from[1]];
                state.windows[0].bounds.x += across[0];
                state.windows[0].bounds.y += across[1];
                // What Accessibility says of its controls moves along.
                for (_, node) in state.nodes.iter_mut().filter(|(id, _)| *id == TARGET) {
                    node.x += across[0];
                    node.y += across[1];
                }
            }
            for click in clicks {
                assert_eq!(rig.refused("click", click), Code::OutsideWindow);
            }
            let press = json!({"target": 1, "control": button});
            assert_eq!(rig.refused("press", press), Code::Stale);
            assert!(rig.sent().is_empty());

            // And after another look it is.
            for click in clicks_in(&mut rig) {
                rig.call("click", click).unwrap();
            }
            assert_eq!(rig.sent().len(), 2);
        }
    }
}

#[test]
fn a_window_that_goes_to_the_other_screen_during_the_click_is_not_clicked() {
    let mut rig = on_two_screens(SHARP[1], MAIN);
    let [click, _] = clicks_in(&mut rig);
    rig.demo
        .after("capture", |state| state.windows[0].bounds.x -= 1470);
    assert_eq!(rig.refused("click", click), Code::Stale);
    assert!(rig.sent().is_empty());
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

    rig.demo.state().middles = vec![(12, Middle::InTarget)];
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
    rig.demo.state().listed = vec![(12, listed("AXDialog", false))];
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
        state.listed = vec![(12, listed("AXStandardWindow", true))];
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
    rig.demo.state().menus = vec![12];
    rig.demo.state().middles = vec![(12, Middle::InAppOfFocusedTarget)];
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

/// What the rule makes of window 12 of the app, once `change` has set the scene.
fn judged(change: impl FnOnce(&mut State)) -> (Value, Value) {
    let mut rig = Rig::new();
    rig.session.explains = true;
    {
        let mut state = rig.demo.state();
        state.windows.insert(0, window(12, APP, [200, 200, 50, 50]));
        change(&mut state);
    }
    let related = rig.call("windows", json!({})).unwrap();
    let related = related["windows"].as_array().unwrap();
    let as_listed = related.iter().find(|w| w["window"] == 12);
    let as_listed = as_listed.map_or(Value::Null, |w| w["belongs_as"].clone());
    let all = rig.call("explain", json!({"target": 1})).unwrap();
    let own = all["on_screen"].as_array().unwrap();
    let own = own.iter().find(|w| w["window"] == 12).unwrap();
    assert_eq!(own["counted_as"], as_listed, "both must say the same");
    (own["counted_as"].clone(), own["why_not"].clone())
}

fn counted(change: impl FnOnce(&mut State)) -> Value {
    let (kind, why) = judged(change);
    assert_eq!(why, Value::Null);
    kind
}

fn not_counted(change: impl FnOnce(&mut State)) -> Value {
    let (kind, why) = judged(change);
    assert_eq!(kind, Value::Null);
    why
}

#[test]
fn a_dialog_counts_when_it_is_modal_or_says_it_is_a_dialog() {
    let modal = |s: &mut State| s.listed = vec![(12, listed("AXStandardWindow", true))];
    assert_eq!(counted(modal), "dialog");
    // An alert, or a panel without a title bar.
    assert_eq!(
        counted(|s| s.listed = vec![(12, listed("AXUnknown", true))]),
        "dialog"
    );
    assert_eq!(
        counted(|s| s.listed = vec![(12, listed("AXDialog", false))]),
        "dialog"
    );
}

/// What the pilot's dialog was on 24 December: modal, and put below its full-screen window by the system.
#[test]
fn a_modal_window_behind_the_target_does_not_count_and_is_explained() {
    let why = not_counted(|s| {
        s.windows.swap(0, 1);
        s.listed = vec![(12, listed("AXDialog", true))];
    });
    assert_eq!(why, "behind_target");
}

#[test]
fn an_ordinary_second_window_does_not_count() {
    let ordinary = || listed("AXStandardWindow", false);
    assert_eq!(
        not_counted(|s| s.listed = vec![(12, ordinary())]),
        "ordinary_window"
    );
    // Not even when something in its middle seems to be the target's.
    let why = not_counted(|s| {
        s.listed = vec![(12, ordinary())];
        s.middles = vec![(12, Middle::InTarget)];
    });
    assert_eq!(why, "ordinary_window");
    assert_eq!(not_counted(|s| s.windows[0].invisible = true), "invisible");
}

#[test]
fn a_window_that_may_be_an_ordinary_one_or_the_target_does_not_count() {
    let dialog = || (12, listed("AXDialog", true));
    let why = not_counted(|s| s.listed = vec![(12, listed("AXStandardWindow", false)), dialog()]);
    assert_eq!(why, "ambiguous");
    let target = Listed {
        is_target: true,
        ..listed("AXStandardWindow", false)
    };
    assert_eq!(
        not_counted(|s| s.listed = vec![dialog(), (12, target)]),
        "ambiguous"
    );
}

#[test]
fn a_window_accessibility_does_not_list_counts_only_by_what_is_in_it() {
    assert_eq!(not_counted(|_| {}), "leads_elsewhere");
    assert_eq!(
        not_counted(|s| s.middles = vec![(12, Middle::Elsewhere)]),
        "leads_elsewhere"
    );
    assert_eq!(
        counted(|s| s.middles = vec![(12, Middle::InTarget)]),
        "attached"
    );
    let menu = counted(|s| {
        s.menus = vec![12];
        s.middles = vec![(12, Middle::InAppOfFocusedTarget)];
    });
    assert_eq!(menu, "menu");
}

#[test]
fn a_window_of_another_app_never_counts_and_is_not_explained() {
    let mut rig = Rig::new();
    rig.session.explains = true;
    {
        let mut state = rig.demo.state();
        state.windows.reverse();
        state.listed = vec![(DECOY, listed("AXDialog", true))];
        state.middles = vec![(DECOY, Middle::InTarget)];
    }
    let list = rig.call("windows", json!({})).unwrap();
    assert_eq!(list["windows"][0]["window"], DECOY);
    assert_eq!(list["windows"][0]["belongs_as"], Value::Null);
    let all = rig.call("explain", json!({"target": 1})).unwrap();
    assert_eq!(all["on_screen"].as_array().unwrap().len(), 1);
    assert_eq!(all["on_screen"][0]["why_not"], "is_target");
}

#[test]
fn a_dialog_that_never_came_to_the_screen_is_explained() {
    let mut rig = Rig::new();
    rig.session.explains = true;
    rig.demo.state().listed = vec![(12, listed("AXDialog", true))];
    let all = rig.call("explain", json!({"target": 1})).unwrap();
    let missing = &all["not_on_screen"][0]["listed"];
    assert_eq!(
        (&missing["subrole"], &missing["modal"]),
        (&json!("AXDialog"), &json!(true))
    );
}

#[test]
fn windows_are_not_explained_unless_the_helper_was_started_for_it() {
    let mut rig = Rig::new();
    assert_eq!(
        rig.refused("explain", json!({"target": 1})),
        Code::BadRequest
    );
}

fn place([x, y, width, height]: [i32; 4]) -> Bounds {
    Bounds {
        x,
        y,
        width,
        height,
    }
}

fn shown(bounds: [i32; 4], listed: Listed) -> Shown {
    Shown {
        place: Some(place(bounds)),
        title: String::new(),
        listed,
    }
}

const ALERT: [i32; 4] = [830, 220, 260, 202];
const ALERT_WITH_MARGIN: [i32; 4] = [755, 145, 410, 352];

/// The alert of the real run on 24 December: a full-screen target, and the alert 75 points larger on every
/// side for the window server than for Accessibility.
fn alert(state: &mut State) {
    state.windows.retain(|w| w.id != 12);
    state.windows[0].bounds = place([0, 0, 1920, 1080]);
    state.windows.insert(0, window(12, APP, ALERT_WITH_MARGIN));
    state.placed = vec![shown(ALERT, listed("AXDialog", true))];
}

#[test]
fn an_alert_with_a_clear_margin_is_read_pressed_clicked_and_typed_in() {
    let mut rig = Rig::new();
    {
        let mut state = rig.demo.state();
        alert(&mut state);
        let button = node("AXButton", "Alert button", [846, 378, 228, 28]);
        state.nodes.push((12, button));
        state.focus.window = Some(12);
    }
    let list = rig.call("windows", json!({})).unwrap();
    assert_eq!(list["windows"][0]["belongs_as"], "dialog");
    assert_eq!(list["windows"][0]["bounds"], json!(ALERT));

    let button = rig.seen("Alert button");
    rig.call("press", json!({"target": 1, "control": button}))
        .unwrap();
    let look = json!({"target": 1, "window": 12, "max_width": 0, "quality": 50});
    let picture = rig.call("screenshot", look).unwrap();
    assert_eq!(
        (&picture["width"], &picture["height"]),
        (&json!(260), &json!(202)),
        "without the margin"
    );
    let click = rig.click_at(&picture, 960, 392);
    rig.call("click", click).unwrap();
    // The same place, as a pixel of the picture.
    let mut click = rig.click_at(&picture, 130, 172);
    click["image"] = json!([260, 202]);
    rig.call("click", click).unwrap();
    rig.call("type", typed("x")).unwrap();
    let expected = [
        "press 12 Alert button",
        "click 960,392 Left",
        "click 960,392 Left",
        "type x",
    ];
    assert_eq!(rig.sent(), expected);
}

#[test]
fn the_clear_margin_of_an_alert_is_neither_the_alert_nor_the_target() {
    let mut rig = Rig::new();
    alert(&mut rig.demo.state());
    let target = rig.picture();
    let look = json!({"target": 1, "window": 12, "max_width": 0, "quality": 50});
    let of_alert = rig.call("screenshot", look).unwrap();
    for (x, y) in [(829, 300), (1090, 300), (900, 219), (900, 422), (760, 150)] {
        let click = rig.click_at(&of_alert, x, y);
        assert_eq!(rig.refused("click", click), Code::OutsideWindow);
        let click = rig.click_at(&target, x, y);
        assert_eq!(rig.refused("click", click), Code::Covered);
        let scroll = json!({"target": 1, "x": x, "y": y, "clicks": 1});
        assert_eq!(rig.refused("scroll", scroll), Code::Covered);
    }
    assert!(rig.sent().is_empty());
    // Just inside the alert, and just outside its margin.
    for (x, y) in [(830, 220), (1089, 421), (754, 300)] {
        let scroll = json!({"target": 1, "x": x, "y": y, "clicks": 1});
        rig.call("scroll", scroll).unwrap();
    }
}

#[test]
fn a_window_with_a_clear_margin_counts_only_when_it_is_certain_which_one_it_is() {
    assert_eq!(counted(alert), "dialog");
    let dialog = || listed("AXDialog", true);

    let uneven = not_counted(|s| {
        alert(s);
        s.placed = vec![shown([830, 223, 260, 202], dialog())];
    });
    assert_eq!(uneven, "leads_elsewhere");
    let two_listed = not_counted(|s| {
        alert(s);
        s.placed.push(shown([800, 190, 320, 262], dialog()));
    });
    assert_eq!(two_listed, "ambiguous", "although both are dialogs");
    let two_in_one_place = not_counted(|s| {
        alert(s);
        s.placed.push(s.placed[0].clone());
    });
    assert_eq!(two_in_one_place, "ambiguous");
    let two_on_screen = not_counted(|s| {
        alert(s);
        s.windows.push(window(13, APP, [800, 190, 320, 262]));
    });
    assert_eq!(two_on_screen, "ambiguous");
    let of_another = not_counted(|s| {
        alert(s);
        s.windows.push(window(13, APP, ALERT));
    });
    assert_eq!(of_another, "ambiguous", "it is listed for window 13");
    let ordinary = not_counted(|s| {
        alert(s);
        s.placed = vec![shown(ALERT, listed("AXStandardWindow", false))];
    });
    assert_eq!(ordinary, "ordinary_window");
    let behind = not_counted(|s| {
        alert(s);
        s.windows.swap(0, 1);
    });
    assert_eq!(behind, "behind_target");
    let other_title = not_counted(|s| {
        alert(s);
        s.placed[0].title = "Another".into();
    });
    assert_eq!(other_title, "leads_elsewhere");
    let too_wide = not_counted(|s| {
        alert(s);
        s.placed = vec![shown([856, 246, 208, 150], dialog())];
    });
    assert_eq!(too_wide, "leads_elsewhere", "101 points");
}

#[test]
fn a_window_of_another_process_in_the_place_of_an_alert_does_not_count() {
    let mut rig = Rig::new();
    {
        let mut state = rig.demo.state();
        alert(&mut state);
        state.windows[0].pid = OTHER_APP;
        state.owner = Some(OTHER_APP);
    }
    let list = rig.call("windows", json!({})).unwrap();
    assert_eq!(list["windows"][0]["belongs_as"], Value::Null);
    let look = json!({"target": 1, "window": 12, "max_width": 0, "quality": 50});
    assert_eq!(rig.refused("screenshot", look), Code::WrongTarget);
    let scroll = json!({"target": 1, "x": 960, "y": 300, "clicks": 1});
    assert_eq!(rig.refused("scroll", scroll), Code::Covered);
}

#[test]
fn a_target_with_a_clear_margin_works_and_its_margin_does_not() {
    let mut rig = Rig::new();
    // Listed 20 points further in than the window server has it.
    rig.demo.state().target_place = Some(place([120, 120, 360, 260]));
    assert_eq!(rig.open(), Ok(json!({"target": 2})));
    let list = rig.call("windows", json!({})).unwrap();
    assert_eq!(list["windows"][0]["bounds"], json!([120, 120, 360, 260]));
    let look = json!({"target": 2, "max_width": 0, "quality": 50});
    let picture = rig.call("screenshot", look).unwrap();
    assert_eq!(picture["width"], 360);
    let at = |x: i32, y: i32| json!({"target": 2, "frame": picture["frame"], "x": x, "y": y, "button": "left"});
    rig.call("click", at(150, 130)).unwrap();
    assert_eq!(rig.refused("click", at(110, 130)), Code::OutsideWindow);
    let scroll = json!({"target": 2, "x": 110, "y": 130, "clicks": 1});
    assert_eq!(rig.refused("scroll", scroll), Code::OutsideWindow);
    assert_eq!(rig.sent(), ["click 150,130 Left"]);
}

#[test]
fn a_target_that_cannot_be_matched_is_not_clicked() {
    let mut rig = Rig::new();
    rig.demo.state().target_place = Some(place([120, 130, 360, 200]));
    let picture = rig.picture();
    let click = rig.click_at(&picture, 150, 140);
    assert_eq!(rig.refused("click", click), Code::Ambiguous);
    assert_eq!(rig.refused("scroll", scroll()), Code::Ambiguous);
    assert!(rig.sent().is_empty());
}

#[test]
fn an_alert_that_moves_at_the_last_moment_stops_the_input() {
    let mut rig = Rig::new();
    alert(&mut rig.demo.state());
    rig.demo.after("focus", |state| {
        state.windows[0].bounds.x += 10;
    });
    let scroll = json!({"target": 1, "x": 960, "y": 300, "clicks": 1});
    assert_eq!(rig.refused("scroll", scroll), Code::Stale);
    assert!(rig.sent().is_empty());
}

/// Over the button of the target and of the other app.
fn at_the_button() -> Value {
    json!({"x": 130.5, "y": 130.0})
}

fn through(layers: &[u32]) -> Value {
    json!({"x": 130.5, "y": 130.0, "layers": layers})
}

const LAYER: u32 = 31;

/// The app's own clear layer over the whole screen, as the app opens it to point at something.
fn open_layer(state: &mut State) {
    let mut layer = window(LAYER, OWN_APP, [0, 0, 1920, 1080]);
    layer.height = Height::Above;
    state.windows.insert(0, layer);
    state
        .nodes
        .push((LAYER, node("AXGroup", "Our own layer", [0, 0, 1920, 1080])));
    state.names.push((OWN_APP, vec!["com.example.own".into()]));
    // What macOS answers to "what is at this place".
    state.owner = Some(OWN_APP);
}

/// Refused, with nothing read and nothing of the screen in the answer.
fn refused_unread(rig: &mut Rig, texts: &[&str]) -> Code {
    let refusal = rig.call("point", at_the_button()).unwrap_err();
    assert_eq!(rig.sent(), Vec::<String>::new());
    for text in texts {
        assert!(!refusal.message.contains(text), "{}", refusal.message);
    }
    refusal.code
}

#[test]
fn pointing_gives_the_thing_and_its_parents() {
    let mut rig = Rig::new();
    let toolbar = node("AXToolbar", "Tools", [100, 100, 400, 60]);
    rig.demo.state().nodes.push((TARGET, toolbar));
    rig.demo.state().page = Some(Page {
        title: "Orders".into(),
        url: "https://example.com/orders?token=1".into(),
    });
    let found = rig.call("point", at_the_button()).unwrap();
    assert_eq!(
        found,
        json!({
            "window": TARGET,
            "pid": APP,
            "app": "App 100",
            "title": "Window 11",
            "bounds": [100, 100, 400, 300],
            "elements": [
                {
                    "role": "AXButton", "name": "Press me", "value": "", "description": "",
                    "bounds": [120, 120, 80, 30],
                },
                {
                    "role": "AXToolbar", "name": "Tools", "value": "", "description": "",
                    "bounds": [100, 100, 400, 60],
                },
            ],
            "page": {"title": "Orders", "url": "https://example.com/orders"},
        })
    );
}

#[test]
fn pointing_needs_no_open_target_and_no_screen_recording() {
    let demo = Demo::default();
    demo.state().permissions.screen_recording = false;
    let mut session = Session::new(demo);
    let request = json!({"v": 1, "id": 1, "method": "point", "params": at_the_button()});
    let request = parse(request.to_string().as_bytes()).unwrap();
    let stop = Stop::new(Arc::new(AtomicU64::new(0)), 0);
    let found = session.run(&request.call, &stop, true).unwrap();
    assert_eq!(found["window"], TARGET);
}

#[test]
fn pointing_looks_through_the_apps_own_layer() {
    let mut rig = Rig::new();
    open_layer(&mut rig.demo.state());
    // The system finds our layer there, so its answer cannot be the one that is used.
    assert_eq!(rig.demo.owner_at(130, 130), Some(OWN_APP));
    let found = rig.call("point", through(&[LAYER])).unwrap();
    assert_eq!(found["pid"], APP);
    assert_eq!(found["elements"][0]["name"], "Press me");
    assert!(!found.to_string().contains("Our own layer"));

    // The app that is seen there, not the one that is in front.
    rig.demo.state().windows.swap(1, 2);
    let found = rig.call("point", through(&[LAYER])).unwrap();
    assert_eq!(found["pid"], OTHER_APP);
}

#[test]
fn only_the_layers_of_the_app_itself_are_looked_through() {
    let mut rig = Rig::new();
    open_layer(&mut rig.demo.state());
    assert_eq!(rig.refused("point", at_the_button()), Code::OwnWindow);

    // An ordinary window of the app, below its layer.
    let own = window(32, OWN_APP, [100, 100, 50, 50]);
    rig.demo.state().windows.insert(1, own);
    assert_eq!(rig.refused("point", through(&[LAYER])), Code::OwnWindow);

    // Another app's window is not looked through, also when the app names it.
    rig.demo.state().windows.drain(..2);
    let found = rig.call("point", through(&[TARGET])).unwrap();
    assert_eq!(found["window"], TARGET);
}

#[test]
fn a_password_field_gives_no_text() {
    let mut rig = Rig::new();
    let mut field = node("AXSecureTextField", "Pass phrase", [120, 120, 80, 30]);
    field.text = "hunter2".into();
    let state = |rig: &Rig, nodes| rig.demo.state().nodes = nodes;
    state(&rig, vec![(TARGET, field.clone())]);
    assert_eq!(
        refused_unread(&mut rig, &["hunter2", "Pass"]),
        Code::Protected
    );

    // Also when it is further out than the parents that are given.
    field.w = 390;
    field.h = 290;
    let mut nodes = vec![(TARGET, field)];
    for i in 0..12 {
        nodes.push((TARGET, node("AXGroup", "", [120, 120, 20 + i, 20 + i])));
    }
    state(&rig, nodes);
    assert_eq!(
        refused_unread(&mut rig, &["hunter2", "Pass"]),
        Code::Protected
    );
}

#[test]
fn a_private_window_gives_no_text() {
    let private = "Bank - Google Chrome (Incognito)";
    let mut rig = Rig::new();
    // Only Accessibility tells the title when Screen Recording is not allowed.
    rig.demo.state().titles = vec![(TARGET, private.into())];
    assert_eq!(refused_unread(&mut rig, &["Bank"]), Code::Private);

    // Only the window server tells it.
    rig.demo.state().titles = vec![(TARGET, "Bank".into())];
    rig.demo.state().windows[0].title = private.into();
    assert_eq!(refused_unread(&mut rig, &["Bank"]), Code::Private);

    // The words are at the end of a title that is given only in part.
    rig.demo.state().titles.clear();
    rig.demo.state().windows[0].title = format!("{} {private}", "a".repeat(400));
    assert_eq!(refused_unread(&mut rig, &["Bank"]), Code::Private);
}

#[test]
fn a_password_manager_gives_no_text() {
    let mut rig = Rig::new();
    rig.demo.state().names[0].1 = vec!["com.1password.1password".into()];
    assert_eq!(refused_unread(&mut rig, &["App 100"]), Code::Private);
    // An app that is not known by any name.
    rig.demo.state().names.clear();
    assert_eq!(refused_unread(&mut rig, &["App 100"]), Code::Private);
}

#[test]
fn text_that_looks_like_a_key_is_not_given() {
    let key = "ghp_abcdefghijklmnopqrstuvwxyz0123456789AB";
    let mut rig = Rig::new();
    rig.demo.state().nodes[0].1.text = key.into();
    let refusal = rig.call("point", at_the_button()).unwrap_err();
    assert_eq!(refusal.code, Code::Secret);
    assert!(!refusal.message.contains("ghp_"));

    // In the title of the window.
    rig.demo.state().nodes[0].1.text.clear();
    rig.demo.state().windows[0].title = key.into();
    assert_eq!(rig.refused("point", at_the_button()), Code::Secret);
}

#[test]
fn at_most_eight_parents_are_given() {
    let mut rig = Rig::new();
    for i in 0..12 {
        let group = node("AXGroup", "", [120, 120, 100 + i, 100 + i]);
        rig.demo.state().nodes.push((TARGET, group));
    }
    let found = rig.call("point", at_the_button()).unwrap();
    assert_eq!(found["elements"].as_array().unwrap().len(), 9);
    assert_eq!(found["elements"][0]["role"], "AXButton");
}

#[test]
fn what_other_apps_have_over_the_screen_counts_only_where_it_shows() {
    let mut rig = Rig::new();
    let mut over = window(41, OTHER_APP, [0, 0, 1920, 1080]);
    over.height = Height::Above;
    rig.demo.state().windows.insert(0, over);
    assert_eq!(rig.refused("point", at_the_button()), Code::Ambiguous);
    rig.demo.state().clear = vec![41];
    assert_eq!(
        rig.call("point", at_the_button()).unwrap()["window"],
        TARGET
    );

    // The pointer itself is always at that place.
    let mut pointer = window(42, OTHER_APP, [120, 120, 28, 28]);
    pointer.height = Height::Pointer;
    rig.demo.state().windows.insert(0, pointer);
    assert_eq!(
        rig.call("point", at_the_button()).unwrap()["window"],
        TARGET
    );
}

#[test]
fn an_app_that_says_nothing_can_still_be_pointed_at() {
    let mut rig = Rig::new();
    rig.demo.state().silent = vec![APP];
    let found = rig.call("point", at_the_button()).unwrap();
    assert_eq!(found["title"], "Window 11");
    assert_eq!(found["elements"], json!([]));
    assert_eq!(found["page"], Value::Null);

    // But not when nothing tells whether the window is private.
    rig.demo.state().permissions.screen_recording = false;
    assert_eq!(refused_unread(&mut rig, &[]), Code::Failed);
}

#[test]
fn a_browser_window_without_a_title_gives_no_text() {
    let mut rig = Rig::new();
    rig.demo.state().names[0].1 = vec!["com.apple.Safari".into()];
    // Without Screen Recording neither title is there.
    rig.demo.state().permissions.screen_recording = false;
    rig.demo.state().windows[0].title.clear();
    assert_eq!(refused_unread(&mut rig, &["Press me"]), Code::Failed);
    rig.demo.state().titles = vec![(TARGET, " ".into())];
    assert_eq!(refused_unread(&mut rig, &["Press me"]), Code::Failed);

    // Safari does not tell the window server that a window is private, so that title is not enough.
    rig.demo.state().permissions.screen_recording = true;
    rig.demo.state().windows[0].title = "Bank".into();
    assert_eq!(refused_unread(&mut rig, &["Bank"]), Code::Failed);
    rig.demo.state().silent = vec![APP];
    assert_eq!(refused_unread(&mut rig, &["Bank"]), Code::Failed);

    rig.demo.state().silent.clear();
    rig.demo.state().titles = vec![(TARGET, "Bank".into())];
    let found = rig.call("point", at_the_button()).unwrap();
    assert_eq!(found["title"], "Bank");
}

#[test]
fn only_a_web_page_needs_a_title_in_an_app_that_is_not_known_as_a_browser() {
    let mut rig = Rig::new();
    rig.demo.state().permissions.screen_recording = false;
    rig.demo.state().windows[0].title.clear();
    rig.demo.state().page = Some(Page::default());
    assert_eq!(refused_unread(&mut rig, &["Press me"]), Code::Failed);

    rig.demo.state().page = None;
    let found = rig.call("point", at_the_button()).unwrap();
    assert_eq!(found["title"], "");
    assert_eq!(found["elements"][0]["name"], "Press me");
}

#[test]
fn nothing_is_pointed_at_when_locked_or_not_allowed_or_outside() {
    let mut rig = Rig::new();
    let nowhere = json!({"x": 5, "y": 5});
    assert_eq!(rig.refused("point", nowhere), Code::NotFound);
    let too_far = json!({"x": 1e300, "y": 5});
    assert_eq!(rig.refused("point", too_far), Code::BadRequest);
    rig.demo.state().permissions.accessibility = false;
    assert_eq!(refused_unread(&mut rig, &[]), Code::NoPermission);
    rig.demo.state().locked = true;
    assert_eq!(refused_unread(&mut rig, &[]), Code::Locked);
    assert_eq!(rig.refused("front", json!({})), Code::Locked);
    assert_eq!(rig.refused("restore", json!({})), Code::Locked);
}

/// As when the app's own window took over.
fn own_app_in_front(rig: &Rig) {
    rig.demo.state().focus.pid = OWN_APP;
}

#[test]
fn the_app_that_was_in_front_is_brought_back_once() {
    let mut rig = Rig::new();
    let restore = |rig: &mut Rig| rig.call("restore", json!({})).unwrap()["restored"].clone();
    assert_eq!(
        rig.call("front", json!({})),
        Ok(json!({"remembered": true}))
    );
    own_app_in_front(&rig);
    assert_eq!(restore(&mut rig), true);
    assert_eq!(rig.demo.state().focus.pid, APP);
    own_app_in_front(&rig);
    assert_eq!(restore(&mut rig), false);
    assert_eq!(rig.sent(), ["front 100"]);
}

#[test]
fn an_app_is_not_brought_back_when_that_is_not_wanted() {
    let mut rig = Rig::new();
    let nothing = Ok(json!({"restored": false}));
    let front = |rig: &mut Rig| rig.call("front", json!({})).unwrap()["remembered"].clone();

    // It never left, as with a panel that does not take over.
    assert_eq!(front(&mut rig), true);
    assert_eq!(rig.call("restore", json!({})), nothing);
    // The person went to another app.
    assert_eq!(front(&mut rig), true);
    rig.demo.state().focus.pid = OTHER_APP;
    assert_eq!(rig.call("restore", json!({})), nothing);
    // Another process has its number now.
    assert_eq!(front(&mut rig), true);
    own_app_in_front(&rig);
    rig.demo.state().started = vec![(APP, STARTED), (OTHER_APP, STARTED + 1)];
    assert_eq!(rig.call("restore", json!({})), nothing);
    // The app itself is nothing to go back to.
    assert_eq!(front(&mut rig), false);
    assert_eq!(rig.sent(), Vec::<String>::new());
}

/// In the target, over its button and below the app's own layer.
fn an_area() -> Value {
    json!({"x": 110, "y": 115, "width": 60, "height": 40, "layers": [LAYER]})
}

fn pixels(answer: &Value) -> image::RgbImage {
    let png = answer["png"].as_str().unwrap();
    let png = base64::engine::general_purpose::STANDARD
        .decode(png)
        .unwrap();
    image::load_from_memory(&png).unwrap().to_rgb8()
}

/// Refused, without a picture and with nothing of the screen in the answer.
fn no_picture(rig: &mut Rig) -> Code {
    let refusal = rig.call("area", an_area()).unwrap_err();
    assert_eq!(rig.sent(), Vec::<String>::new());
    for text in ["Window", "App", "Bank", "Press me"] {
        assert!(!refusal.message.contains(text), "{}", refusal.message);
    }
    refusal.code
}

#[test]
fn the_picture_of_an_area_is_exactly_that_area() {
    for scale in [1, 2] {
        let mut rig = Rig::new();
        open_layer(&mut rig.demo.state());
        rig.demo.state().screens[0].scale = scale;
        let answer = rig.call("area", an_area()).unwrap();
        assert_eq!(answer["width"], 60 * scale);
        assert_eq!(answer["height"], 40 * scale);
        let picture = pixels(&answer);
        assert_eq!(picture.dimensions(), (60 * scale, 40 * scale));
        for (x, y, pixel) in picture.enumerate_pixels() {
            // The target's own colour everywhere, and never that of our layer.
            let place = [110 + (x / scale) as u8, 115 + (y / scale) as u8];
            assert_eq!(pixel.0, [TARGET as u8, place[0], place[1]]);
        }
    }
}

/// As long as macOS gives one of a single sharpness. `area::pack` refuses any other, and then there is none.
#[test]
fn the_picture_of_an_area_on_two_screens_is_exactly_that_area() {
    let places = [
        [1900, 300, 60, 40],
        [-30, 300, 60, 40],
        [300, -20, 60, 40],
        [300, 1060, 60, 40],
    ];
    for (sharp, place) in SHARP.into_iter().zip(places) {
        let mut rig = on_two_screens(sharp, MAIN);
        let [x, y, width, height] = place;
        rig.demo.state().windows[0] = window(TARGET, APP, [x - 50, y - 50, 400, 300]);
        let area = json!({"x": x, "y": y, "width": width, "height": height});
        let picture = pixels(&rig.call("area", area).unwrap());
        assert_eq!(picture.dimensions(), (120, 80), "{sharp:?}");
        for (across, down, pixel) in picture.enumerate_pixels() {
            let place = [x + across as i32 / 2, y + down as i32 / 2].map(|at| at as u8);
            assert_eq!(pixel.0, [TARGET as u8, place[0], place[1]]);
        }
    }
}

#[test]
fn an_area_in_one_window_says_which() {
    let mut rig = Rig::new();
    rig.demo.state().titles = vec![(TARGET, "Orders, December".into())];
    rig.demo.state().page = Some(Page {
        title: "Orders".into(),
        url: "https://example.com/orders?token=1#top".into(),
    });
    let answer = rig.call("area", an_area()).unwrap();
    assert_eq!(answer["app"], "App 100");
    assert_eq!(answer["pid"], APP);
    assert_eq!(answer["title"], "Orders, December");
    let page = json!({"title": "Orders", "url": "https://example.com/orders"});
    assert_eq!(answer["page"], page);
    // What the window behind it is called is not said, and none of the texts in the area.
    let mut answer = answer;
    answer["png"].take();
    assert!(!answer.to_string().contains("22") && !answer.to_string().contains("Press me"));
}

#[test]
fn an_area_over_several_windows_does_not_say_which() {
    let mut rig = Rig::new();
    rig.demo.state().page = Some(Page {
        title: "Orders".into(),
        url: "https://example.com/orders".into(),
    });
    let second = window(33, APP, [150, 100, 100, 100]);
    rig.demo.state().windows.insert(0, second);
    let answer = rig.call("area", an_area()).unwrap();
    assert_eq!(answer["app"], "App 100");
    assert_eq!(answer["title"], Value::Null);
    assert_eq!(answer["page"], Value::Null);

    // Nor which app, when there are several.
    rig.demo.state().windows[0].pid = OTHER_APP;
    let answer = rig.call("area", an_area()).unwrap();
    assert_eq!(answer["app"], Value::Null);
    assert_eq!(answer["pid"], Value::Null);
    assert_eq!(answer["title"], Value::Null);
}

#[test]
fn an_area_refuses_without_screen_recording() {
    let mut rig = Rig::new();
    rig.demo.state().permissions.screen_recording = false;
    assert_eq!(no_picture(&mut rig), Code::NoRecording);
    rig.demo.state().permissions.screen_recording = true;
    rig.demo.state().permissions.accessibility = false;
    assert_eq!(no_picture(&mut rig), Code::NoPermission);
    rig.demo.state().locked = true;
    assert_eq!(no_picture(&mut rig), Code::Locked);
}

/// A second window beside the target, a small part of which is in the area.
fn beside(rig: &Rig) {
    let mut state = rig.demo.state();
    state
        .windows
        .insert(0, window(33, OTHER_APP, [165, 100, 90, 90]));
}

#[test]
fn one_private_window_refuses_the_whole_area() {
    let mut rig = Rig::new();
    beside(&rig);
    assert!(rig.call("area", an_area()).is_ok());
    rig.demo.state().sent.clear();

    let private = "Bank - Google Chrome (Incognito)";
    rig.demo.state().windows[0].title = private.into();
    assert_eq!(no_picture(&mut rig), Code::Private);
    // Only Accessibility says it.
    rig.demo.state().windows[0].title = "Bank".into();
    rig.demo.state().titles = vec![(33, "Bank, Private Browsing".into())];
    assert_eq!(no_picture(&mut rig), Code::Private);

    rig.demo.state().titles.clear();
    rig.demo.state().names[1].1 = vec!["com.1password.1password".into()];
    assert_eq!(no_picture(&mut rig), Code::Private);
    // A browser that does not say what the window is.
    rig.demo.state().names[1].1 = vec!["com.apple.Safari".into()];
    rig.demo.state().silent = vec![OTHER_APP];
    assert_eq!(no_picture(&mut rig), Code::Failed);
}

#[test]
fn a_password_field_in_the_area_refuses_it() {
    let mut rig = Rig::new();
    let mut field = node("AXSecureTextField", "Pass phrase", [160, 150, 80, 30]);
    rig.demo.state().nodes.push((TARGET, field.clone()));
    assert_eq!(no_picture(&mut rig), Code::Protected);

    // Beside the area it does not matter.
    field.x = 171;
    rig.demo.state().nodes.pop();
    rig.demo.state().nodes.push((TARGET, field));
    assert!(rig.call("area", an_area()).is_ok());
}

#[test]
fn an_own_window_in_the_area_refuses_it() {
    let mut rig = Rig::new();
    beside(&rig);
    rig.demo.state().windows[0].pid = OWN_APP;
    assert_eq!(no_picture(&mut rig), Code::OwnWindow);
}

#[test]
fn a_window_that_cannot_be_seen_does_not_matter_and_is_not_in_the_picture() {
    let mut rig = Rig::new();
    // Behind the target, in the same place.
    rig.demo.state().windows[1].title = "Bank (Incognito)".into();
    assert!(rig.call("area", an_area()).is_ok());
    assert_eq!(rig.sent(), ["capture [11]"]);
    // It shows below the target.
    rig.demo.state().windows[1].bounds.y = 400;
    let below = json!({"x": 110, "y": 390, "width": 60, "height": 40});
    assert_eq!(rig.refused("area", below), Code::Private);
}

#[test]
fn what_is_above_the_windows_refuses_the_area_only_where_it_shows() {
    let mut rig = Rig::new();
    let mut over = window(41, OTHER_APP, [0, 0, 1920, 1080]);
    over.height = Height::Above;
    rig.demo.state().windows.insert(0, over);
    assert_eq!(no_picture(&mut rig), Code::Ambiguous);
    // It is not in the picture even when it draws something between the places that were asked about.
    rig.demo.state().clear = vec![41];
    assert!(rig.call("area", an_area()).is_ok());
    assert_eq!(rig.sent(), ["capture [11]"]);
}

#[test]
fn a_window_that_moves_during_the_capture_gives_no_picture() {
    type Change = fn(&mut State);
    let changes: [Change; 5] = [
        |state| state.windows[0].bounds.x += 1,
        |state| state.windows[0].title = "Another".into(),
        |state| state.windows.swap(0, 1),
        |state| {
            let new = window(33, OTHER_APP, [165, 100, 90, 90]);
            state.windows.insert(0, new);
        },
        |state| state.locked = true,
    ];
    for (at, change) in changes.into_iter().enumerate() {
        let mut rig = Rig::new();
        rig.demo.after("capture_area", change);
        let code = rig.refused("area", an_area());
        let wanted = if at == 4 { Code::Locked } else { Code::Stale };
        assert_eq!(code, wanted, "change {at}");
    }
}

#[test]
fn an_area_that_is_empty_or_not_usable_is_refused() {
    let mut rig = Rig::new();
    let area = |x: i32, width: i32| json!({"x": x, "y": 115, "width": width, "height": 40});
    assert_eq!(rig.refused("area", area(110, 0)), Code::BadRequest);
    assert_eq!(rig.refused("area", area(110, -5)), Code::BadRequest);
    assert_eq!(rig.refused("area", area(i32::MIN, 40)), Code::BadRequest);
    assert_eq!(rig.refused("area", area(900, 40)), Code::NotFound);
}

/// The layers, and the panel with the answer, which stays above every other window.
#[test]
fn a_bot_reads_the_whole_window_behind_our_own() {
    let mut rig = Rig::new();
    open_layer(&mut rig.demo.state());
    let mut panel = window(77, OWN_APP, [90, 90, 480, 420]);
    panel.height = Height::Above;
    rig.demo.state().windows.insert(0, panel);
    let read = rig.call("controls", json!({"target": 1})).unwrap();
    for outside in ["Name", "Colour"] {
        assert!(read["controls"].to_string().contains(outside), "{read}");
    }
    assert!(!read.to_string().contains("Our own"), "{read}");
    assert!(rig.picture()["jpeg"].is_string());
}

/// A page with a pager, as `page` gives it.
fn invoices(rig: &Rig) {
    let mut state = rig.demo.state();
    state
        .nodes
        .push((TARGET, node("AXButton", "Next", [300, 350, 60, 25])));
    state.texts = vec![Text {
        text: "INV-1 | RM 1.50".into(),
        row: true,
    }];
}

#[test]
fn the_pager_of_a_page_is_pressed_and_its_text_is_given_apart_from_the_controls() {
    let mut rig = Rig::new();
    invoices(&rig);
    let all = rig.call("controls", json!({"target": 1})).unwrap();
    assert_eq!(
        all["texts"],
        json!([{"text": "INV-1 | RM 1.50", "row": true}])
    );
    assert_eq!(
        (&all["left_out"], &all["truncated"]),
        (&Value::Null, &json!(false))
    );
    let next = rig.seen("Next");
    rig.call("press", json!({"target": 1, "control": next}))
        .unwrap();
    assert_eq!(rig.sent(), ["press 11 Next"]);
}

#[test]
fn a_pager_that_moved_with_the_new_page_is_stale() {
    let mut rig = Rig::new();
    invoices(&rig);
    let next = rig.seen("Next");
    rig.demo.state().nodes.last_mut().unwrap().1.y += 30;
    let press = json!({"target": 1, "control": next});
    assert_eq!(rig.refused("press", press), Code::Stale);
    assert!(rig.sent().is_empty());
}

#[test]
fn what_is_missing_is_said_and_only_missing_controls_make_the_list_incomplete() {
    let mut rig = Rig::new();
    rig.demo.state().left_out = vec![LeftOut::Text, LeftOut::Unnamed];
    let all = rig.call("controls", json!({"target": 1})).unwrap();
    assert_eq!(
        (&all["left_out"], &all["truncated"]),
        (&json!(["text", "unnamed"]), &json!(false))
    );
    rig.demo.state().left_out = vec![LeftOut::Depth];
    let changed = json!({"target": 1, "since": all["revision"]});
    assert_eq!(
        rig.call("controls", changed).unwrap()["left_out"],
        json!(["depth"])
    );
    let all = rig.call("controls", json!({"target": 1})).unwrap();
    assert_eq!(all["truncated"], json!(true));
}
