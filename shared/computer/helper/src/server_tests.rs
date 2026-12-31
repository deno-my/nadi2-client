use std::io::{BufReader, PipeWriter, pipe};
use std::sync::mpsc::{Receiver, Sender, channel};
use std::thread::JoinHandle;

use serde_json::json;

use super::*;
use crate::demo::{APP, Demo, STARTED, State, TARGET};

struct Lines(Sender<String>);

impl Write for Lines {
    fn write(&mut self, bytes: &[u8]) -> std::io::Result<usize> {
        let _ = self.0.send(String::from_utf8_lossy(bytes).into_owned());
        Ok(bytes.len())
    }

    fn flush(&mut self) -> std::io::Result<()> {
        Ok(())
    }
}

struct Rig {
    demo: Demo,
    input: Option<PipeWriter>,
    answers: Receiver<String>,
    server: JoinHandle<bool>,
}

/// Two made-up desktops, for the sessions 1 and 2 of one helper. One that is held up holds up only its own.
fn apart() -> (Rig, [Demo; 2]) {
    let demos = [Demo::default(), Demo::default()];
    let (read, write) = pipe().unwrap();
    let (send, answers) = channel();
    let (made, desktops) = (AtomicU64::new(0), demos.clone());
    let server = thread::spawn(move || {
        let next = || desktops[made.fetch_add(1, Ordering::SeqCst) as usize].clone();
        let make = || Ok(Session::new(next()));
        serve(Together::new(None), make, BufReader::new(read), Lines(send))
    });
    let mut rig = Rig {
        demo: demos[0].clone(),
        input: Some(write),
        answers,
        server,
    };
    for session in [1, 2] {
        let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED});
        rig.ask_in(session, session, "open", open);
        let answer = rig.answer();
        assert_eq!(answer["ok"]["target"], session);
        assert_eq!(answer["session"], session);
    }
    (rig, demos)
}

impl Rig {
    fn new() -> Self {
        let demo = Demo::default();
        let (read, write) = pipe().unwrap();
        let (send, answers) = channel();
        let desktop = demo.clone();
        let server = thread::spawn(move || {
            let make = || Ok(Session::new(desktop.clone()));
            serve(Together::new(None), make, BufReader::new(read), Lines(send))
        });
        let mut rig = Self {
            demo,
            input: Some(write),
            answers,
            server,
        };
        let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED});
        rig.ask(1, "open", open);
        assert_eq!(rig.answer()["ok"]["target"], 1);
        rig
    }

    fn ask(&mut self, id: u64, method: &str, params: Value) {
        let line = json!({"v": 1, "id": id, "method": method, "params": params});
        writeln!(self.input.as_ref().unwrap(), "{line}").unwrap();
    }

    fn ask_in(&mut self, session: u64, id: u64, method: &str, params: Value) {
        let line =
            json!({"v": 1, "id": id, "session": session, "method": method, "params": params});
        writeln!(self.input.as_ref().unwrap(), "{line}").unwrap();
    }

    fn answer(&self) -> Value {
        let line = self.answers.recv_timeout(Duration::from_secs(5)).unwrap();
        serde_json::from_str(&line).unwrap()
    }

    /// Holds the first action in its checks until the returned sender is used or dropped, and then changes
    /// the desktop. The desktop is locked until then.
    fn hold_then(&self, change: fn(&mut State)) -> (Sender<()>, Receiver<()>) {
        let (go, wait) = channel::<()>();
        let (began, begun) = channel();
        self.demo.after("focus", move |state| {
            let _ = began.send(());
            let _ = wait.recv_timeout(Duration::from_secs(5));
            change(state);
        });
        (go, begun)
    }

    fn hold_typing(&self) -> (Sender<()>, Receiver<()>) {
        self.hold_then(|_| {})
    }

    fn end(mut self) -> bool {
        self.input = None;
        self.server.join().unwrap()
    }
}

fn typed(text: &str) -> Value {
    json!({"target": 1, "text": text})
}

fn code(answer: &Value) -> (u64, &str) {
    let code = answer["error"]["code"].as_str().unwrap_or("ok");
    (answer["id"].as_u64().unwrap(), code)
}

#[test]
fn cancel_stops_the_running_action_drops_the_waiting_ones_and_answers_last() {
    let mut rig = Rig::new();
    let (go, begun) = rig.hold_typing();
    rig.ask(2, "type", typed("one"));
    begun.recv().unwrap();
    rig.ask(3, "type", typed("two"));
    rig.ask(4, "cancel", json!({}));
    assert_eq!(code(&rig.answer()), (3, "cancelled"));
    go.send(()).unwrap();
    assert_eq!(code(&rig.answer()), (2, "cancelled"));
    assert_eq!(code(&rig.answer()), (4, "ok"));
    rig.ask(5, "type", typed("three"));
    assert_eq!(code(&rig.answer()), (5, "ok"));
    let sent = rig.demo.state().sent.clone();
    assert_eq!(sent, ["release", "release", "type three"]);
    assert!(rig.end());
}

#[test]
fn a_window_that_went_behind_drops_the_actions_that_wait_but_not_the_readings() {
    let mut rig = Rig::new();
    let (go, begun) = rig.hold_then(|state| state.windows.clear());
    rig.ask(2, "type", typed("one"));
    begun.recv().unwrap();
    rig.ask(3, "type", typed("two"));
    rig.ask(4, "status", json!({}));
    rig.ask(
        5,
        "scroll",
        json!({"target": 1, "x": 150, "y": 150, "clicks": 1}),
    );
    // An answer to this one says that the three before it were taken in.
    rig.ask(6, "nonsense", json!({}));
    assert_eq!(code(&rig.answer()), (6, "bad_request"));
    drop(go);
    assert_eq!(code(&rig.answer()), (3, "dropped"));
    assert_eq!(code(&rig.answer()), (5, "dropped"));
    let (first, reading) = (rig.answer(), rig.answer());
    assert_eq!(code(&first), (2, "window_gone"));
    assert_eq!(code(&reading), (4, "ok"));
    assert_eq!(rig.demo.state().sent, ["release"]);
    assert!(rig.end());
}

#[test]
fn opening_another_window_drops_what_waited_for_the_one_before() {
    let mut rig = Rig::new();
    let (go, begun) = rig.hold_typing();
    rig.ask(2, "type", typed("one"));
    begun.recv().unwrap();
    rig.ask(3, "type", typed("two"));
    let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED});
    rig.ask(4, "open", open);
    assert_eq!(code(&rig.answer()), (3, "cancelled"));
    drop(go);
    assert_eq!(code(&rig.answer()), (2, "cancelled"));
    assert_eq!(rig.answer()["ok"]["target"], 2);
    assert!(rig.end());
}

#[test]
fn closing_stdin_stops_the_action_and_lets_go() {
    let mut rig = Rig::new();
    let (go, begun) = rig.hold_typing();
    rig.ask(2, "type", typed("one"));
    begun.recv().unwrap();
    rig.ask(3, "type", typed("two"));
    rig.input = None;
    // Only once the end was seen, which nothing outside can tell.
    thread::sleep(Duration::from_millis(200));
    drop(go);
    let demo = rig.demo.clone();
    assert!(rig.end());
    let sent = demo.state().sent.clone();
    assert!(sent.iter().all(|s| s == "release") && !sent.is_empty());
}

#[test]
fn a_line_that_is_too_long_ends_the_helper() {
    let rig = Rig::new();
    let mut input = rig.input.as_ref().unwrap();
    // The helper may stop reading before all of it is written.
    let _ = input.write_all(&vec![b'x'; MAX_LINE + 10]);
    assert_eq!(rig.answer()["error"]["code"], "bad_request");
    assert!(rig.end());
}

#[test]
fn the_app_is_told_at_once_what_the_person_does_while_a_live_window_is_open() {
    let mut rig = Rig::new();
    assert!(rig.demo.state().watching.is_none(), "not for other windows");
    let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED, "live": true});
    rig.ask(2, "open", open);
    assert_eq!(rig.answer()["ok"]["target"], 2);
    let (go, begun) = rig.hold_typing();
    rig.ask(3, "type", json!({"target": 2, "text": "one"}));
    begun.recv().unwrap();
    // While an action runs.
    let demo = rig.demo.clone();
    let told = thread::spawn(move || {
        let tell = demo.state().watching.clone().unwrap();
        tell(crate::person::Person::Key);
    });
    drop(go);
    let lines = [rig.answer(), rig.answer()];
    told.join().unwrap();
    let event = json!({"v": 1, "session": 0, "event": "person", "what": "key"});
    assert!(lines.contains(&event), "{lines:?}");
    rig.ask(4, "close", json!({}));
    assert_eq!(code(&rig.answer()), (4, "ok"));
    assert!(rig.demo.state().watching.is_none());
    assert!(rig.end());
}

#[test]
fn what_stops_one_session_leaves_the_others_at_work() {
    let (mut rig, demos) = apart();
    let (go, begun) = rig.hold_typing();
    rig.ask_in(1, 3, "type", json!({"target": 1, "text": "one"}));
    begun.recv().unwrap();
    rig.ask_in(1, 4, "type", json!({"target": 1, "text": "two"}));
    // While the first is busy, the second does its own work and stops it in each way there is.
    let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED});
    let stops = [
        ("cancel", json!({})),
        ("open", open),
        ("close", json!({})),
        ("end", json!({})),
    ];
    for (id, (method, params)) in (5..).zip(stops) {
        rig.ask_in(2, id, method, params);
        let answer = rig.answer();
        assert_eq!((code(&answer), &answer["session"]), ((id, "ok"), &json!(2)));
    }
    go.send(()).unwrap();
    assert_eq!(code(&rig.answer()), (3, "ok"));
    assert_eq!(code(&rig.answer()), (4, "ok"));
    assert_eq!(demos[0].state().sent, ["type one", "type two"]);
    let of_second = demos[1].state().sent.clone();
    assert!(!of_second.is_empty() && of_second.iter().all(|s| s == "release"));
    assert!(rig.end());
}

#[test]
fn a_window_that_is_gone_for_one_session_drops_nothing_of_another() {
    let (mut rig, demos) = apart();
    let (go, begun) = rig.hold_typing();
    rig.ask_in(1, 3, "type", json!({"target": 1, "text": "one"}));
    begun.recv().unwrap();
    rig.ask_in(1, 4, "type", json!({"target": 1, "text": "two"}));
    demos[1].state().windows.clear();
    rig.ask_in(2, 5, "type", json!({"target": 2, "text": "x"}));
    assert_eq!(code(&rig.answer()), (5, "window_gone"));
    go.send(()).unwrap();
    assert_eq!(code(&rig.answer()), (3, "ok"));
    assert_eq!(code(&rig.answer()), (4, "ok"));
    assert!(rig.end());
}

#[test]
fn ending_a_session_stops_what_it_does_and_lets_go_before_it_is_answered() {
    let (mut rig, demos) = apart();
    let (go, begun) = rig.hold_typing();
    rig.ask_in(1, 3, "type", json!({"target": 1, "text": "one"}));
    begun.recv().unwrap();
    rig.ask_in(1, 4, "type", json!({"target": 1, "text": "two"}));
    rig.ask_in(1, 5, "end", json!({}));
    assert_eq!(code(&rig.answer()), (4, "cancelled"));
    // Its number is refused from then on, also while it still ends.
    rig.ask_in(1, 6, "cancel", json!({}));
    assert_eq!(code(&rig.answer()), (6, "not_allowed"));
    drop(go);
    assert_eq!(code(&rig.answer()), (3, "cancelled"));
    assert_eq!(code(&rig.answer()), (5, "ok"));
    let sent = demos[0].state().sent.clone();
    assert!(!sent.is_empty() && sent.iter().all(|s| s == "release"));
    rig.ask_in(2, 7, "type", json!({"target": 2, "text": "x"}));
    assert_eq!(code(&rig.answer()), (7, "ok"));
    assert!(rig.end());
}

#[test]
fn closing_stdin_lets_go_in_every_session() {
    let (rig, demos) = apart();
    assert!(rig.end());
    for demo in demos {
        assert_eq!(demo.state().sent, ["release"]);
    }
}

#[test]
fn only_the_live_session_keeps_to_its_window_and_it_is_told_who_else_typed() {
    let (mut rig, demos) = apart();
    let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED, "live": true});
    rig.ask_in(2, 3, "open", open);
    assert_eq!(rig.answer()["ok"]["target"], 3);
    // Only the live session keeps to its window: the other one still opens and looks where it wants.
    rig.ask_in(1, 4, "point", json!({"x": 130, "y": 130}));
    assert_eq!(code(&rig.answer()), (4, "ok"));
    rig.ask_in(2, 5, "point", json!({"x": 130, "y": 130}));
    assert_eq!(code(&rig.answer()), (5, "not_allowed"));

    rig.ask_in(1, 6, "type", json!({"target": 1, "text": "one"}));
    let by = std::process::id();
    let key = json!({"v": 1, "session": 2, "event": "person", "what": "key"});
    let press = json!({"v": 1, "session": 2, "event": "person", "what": "press", "by": by});
    assert_eq!([rig.answer(), rig.answer()], [key, press]);
    assert_eq!(code(&rig.answer()), (6, "ok"));
    assert_eq!(demos[0].state().sent, ["describe", "type one"]);

    // One that could not begin is told nothing.
    rig.ask_in(2, 7, "close", json!({}));
    assert_eq!(code(&rig.answer()), (7, "ok"));
    demos[1].state().can_watch = false;
    let open = json!({"window": TARGET, "pid": APP, "started_ms": STARTED, "live": true});
    rig.ask_in(2, 8, "open", open);
    assert_eq!(code(&rig.answer()), (8, "no_permission"));
    rig.ask_in(1, 9, "type", json!({"target": 1, "text": "two"}));
    assert_eq!(code(&rig.answer()), (9, "ok"));
    assert!(rig.end());
}
