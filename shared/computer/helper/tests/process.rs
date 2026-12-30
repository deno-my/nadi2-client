//! The real program on the made-up desktop: `cargo test --features demo`.

use std::io::{BufRead, BufReader, Write};
use std::path::{Path, PathBuf};
use std::process::{Child, ChildStdin, ChildStdout, Command, Stdio};
use std::sync::atomic::{AtomicU32, Ordering};
use std::time::{Duration, Instant};

use serde_json::{Value, json};

fn start() -> Child {
    Command::new(env!("CARGO_BIN_EXE_nadi2-computer-helper"))
        .arg("--demo")
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
        .unwrap()
}

fn ended_within(child: &mut Child, limit: Duration) -> bool {
    let start = Instant::now();
    while start.elapsed() < limit {
        if child.try_wait().unwrap().is_some() {
            return true;
        }
        std::thread::sleep(Duration::from_millis(10));
    }
    let _ = child.kill();
    false
}

#[test]
fn it_opens_no_port_and_no_socket_and_ends_with_stdin() {
    let mut child = start();
    let mut input = child.stdin.take().unwrap();
    let mut output = BufReader::new(child.stdout.take().unwrap());
    writeln!(input, r#"{{"v":1,"id":1,"method":"status"}}"#).unwrap();
    let mut line = String::new();
    output.read_line(&mut line).unwrap();
    assert!(line.starts_with(r#"{"id":1,"ok":{"#), "{line}");

    let pid = child.id().to_string();
    let files = Command::new("/usr/sbin/lsof")
        .args(["-nP", "-p", &pid])
        .output()
        .unwrap();
    let files = String::from_utf8_lossy(&files.stdout).into_owned();
    assert!(files.contains(&pid), "lsof says nothing: {files}");
    for kind in ["IPv4", "IPv6", " unix "] {
        assert!(!files.contains(kind), "{files}");
    }

    drop(input);
    assert!(ended_within(&mut child, Duration::from_secs(4)));
    assert!(child.wait().unwrap().success());
}

#[test]
fn its_log_never_has_what_was_typed() {
    let mut child = start();
    let mut input = child.stdin.take().unwrap();
    let ask = r#"{"v":1,"id":2,"method":"type","params":{"target":9,"text":"hunter2"}}"#;
    writeln!(input, "{ask}").unwrap();
    writeln!(input, "{}", ask.replace("target", "hunter2")).unwrap();
    let mut output = BufReader::new(child.stdout.take().unwrap());
    let mut line = String::new();
    output.read_line(&mut line).unwrap();
    output.read_line(&mut line).unwrap();
    drop(input);
    let log = child.wait_with_output().unwrap().stderr;
    let log = String::from_utf8_lossy(&log);
    assert!(log.contains("type: WrongTarget"), "{log}");
    assert!(!log.contains("hunter2") && !line.contains("hunter2"));
}

#[test]
fn what_was_pointed_at_is_answered_and_not_logged() {
    let mut child = start();
    let mut input = child.stdin.take().unwrap();
    let ask = r#"{"v":1,"id":3,"method":"point","params":{"x":130,"y":130}}"#;
    writeln!(input, "{ask}").unwrap();
    writeln!(input, "{}", ask.replace("130}", "3}")).unwrap();
    let mut output = BufReader::new(child.stdout.take().unwrap());
    let mut line = String::new();
    output.read_line(&mut line).unwrap();
    assert!(line.contains("Press me"), "{line}");
    output.read_line(&mut line).unwrap();
    drop(input);
    let log = child.wait_with_output().unwrap().stderr;
    let log = String::from_utf8_lossy(&log);
    assert!(log.contains("point: NotFound"), "{log}");
    assert!(
        !log.contains("Press me") && !log.contains("Window"),
        "{log}"
    );
}

#[test]
fn a_picture_is_answered_and_not_logged() {
    let mut child = start();
    let mut input = child.stdin.take().unwrap();
    let ask = r#"{"v":1,"id":4,"method":"area","params":{"x":110,"y":110,"width":60,"height":40}}"#;
    writeln!(input, "{ask}").unwrap();
    writeln!(input, "{}", ask.replace("110", "900")).unwrap();
    let mut output = BufReader::new(child.stdout.take().unwrap());
    let mut line = String::new();
    output.read_line(&mut line).unwrap();
    assert!(line.contains(r#""png":"iVBOR"#), "{line}");
    output.read_line(&mut line).unwrap();
    drop(input);
    let log = child.wait_with_output().unwrap().stderr;
    let log = String::from_utf8_lossy(&log);
    assert!(log.contains("area: NotFound"), "{log}");
    assert!(!log.contains("iVBOR") && !log.contains("Window"), "{log}");
}

/// The typed text, the titles and the names of controls of a live window, also where it refuses.
#[test]
fn a_live_window_is_not_in_the_log() {
    let mut child = start();
    let mut input = child.stdin.take().unwrap();
    let mut output = BufReader::new(child.stdout.take().unwrap());
    let mut ask = |method: &str, params: &str| {
        let line = format!(r#"{{"v":1,"id":1,"method":"{method}","params":{params}}}"#);
        writeln!(input, "{line}").unwrap();
        let mut answer = String::new();
        output.read_line(&mut answer).unwrap();
        answer
    };
    let chosen = ask("window_at", r#"{"x":130,"y":140}"#);
    assert!(chosen.contains(r#""title":"Window 11""#), "{chosen}");
    let started = chosen.split(r#""started_ms":"#).nth(1).unwrap();
    let started = started.split([',', '}']).next().unwrap();
    let open = format!(r#"{{"window":11,"pid":100,"started_ms":{started},"live":true}}"#);
    assert!(ask("open", &open).contains(r#""target":1"#));
    assert!(ask("controls", r#"{"target":1}"#).contains("Press me"));
    let typed = ask("type", r#"{"target":1,"text":"hunter2"}"#);
    assert!(typed.contains(r#""at":[220,212]"#), "{typed}");
    let click = r#"{"target":1,"frame":9,"x":150,"y":130,"button":"left"}"#;
    assert!(ask("click", click).contains("stale"));
    assert!(ask("window_at", r#"{"x":130,"y":140}"#).contains("not_allowed"));
    drop(input);
    let log = child.wait_with_output().unwrap().stderr;
    let log = String::from_utf8_lossy(&log);
    assert!(log.contains("window_at: NotAllowed"), "{log}");
    for secret in ["hunter2", "Window 11", "Press me", "App 100", "[220"] {
        assert!(!log.contains(secret), "{log}");
    }
}

/// A copy of the program for one test. The lock is for each file, and the tests run side by side.
struct Program(PathBuf);

impl Program {
    fn new() -> Self {
        static NEXT: AtomicU32 = AtomicU32::new(0);
        let number = NEXT.fetch_add(1, Ordering::SeqCst);
        let name = format!("nadi2-helper-test-{}-{number}", std::process::id());
        let path = std::env::temp_dir().join(name);
        std::fs::copy(env!("CARGO_BIN_EXE_nadi2-computer-helper"), &path).unwrap();
        Self(path)
    }
}

impl Drop for Program {
    fn drop(&mut self) {
        let _ = std::fs::remove_file(&self.0);
    }
}

/// A helper that takes pictures only while no other of its file does, with its window open.
struct Alone {
    child: Child,
    input: Option<ChildStdin>,
    output: BufReader<ChildStdout>,
}

impl Alone {
    fn start(program: &Path) -> Self {
        let mut child = Command::new(program)
            .args(["--demo", "--alone"])
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .unwrap();
        let input = child.stdin.take();
        let output = BufReader::new(child.stdout.take().unwrap());
        let mut helper = Self {
            child,
            input,
            output,
        };
        let windows = helper.ask("windows", "{}");
        let started = windows.split(r#""started_ms":"#).nth(1).unwrap();
        let started = started.split([',', '}']).next().unwrap();
        let open = format!(r#"{{"window":11,"pid":100,"started_ms":{started}}}"#);
        assert!(helper.ask("open", &open).contains(r#""target":1"#));
        helper
    }

    fn ask(&mut self, method: &str, params: &str) -> String {
        let input = self.input.as_mut().unwrap();
        let line = format!(r#"{{"v":1,"id":1,"method":"{method}","params":{params}}}"#);
        writeln!(input, "{line}").unwrap();
        let mut answer = String::new();
        self.output.read_line(&mut answer).unwrap();
        answer
    }

    fn picture(&mut self) -> String {
        self.ask("screenshot", r#"{"target":1,"max_width":200,"quality":75}"#)
    }

    fn takes_a_picture(&mut self) -> bool {
        self.picture().contains(r#""jpeg":""#)
    }

    fn is_refused(&mut self) -> bool {
        self.picture().contains(r#""code":"busy""#)
    }
}

impl Drop for Alone {
    fn drop(&mut self) {
        let _ = self.child.kill();
        let _ = self.child.wait();
    }
}

#[test]
fn a_second_helper_is_refused_a_picture_at_once_and_does_all_the_rest() {
    let program = Program::new();
    let mut first = Alone::start(&program.0);
    let mut second = Alone::start(&program.0);
    assert!(first.takes_a_picture());

    let asked = Instant::now();
    let refused = second.picture();
    assert!(refused.contains(r#""code":"busy""#), "{refused}");
    assert!(asked.elapsed() < Duration::from_secs(3));
    let area = second.ask("area", r#"{"x":110,"y":110,"width":60,"height":40}"#);
    assert!(area.contains(r#""code":"busy""#), "{area}");

    // It is not a permission that is missing, and by number everything works.
    let status = second.ask("status", "{}");
    assert!(status.contains(r#""screen_recording":true"#), "{status}");
    let controls = second.ask("controls", r#"{"target":1}"#);
    assert!(controls.contains("Press me"), "{controls}");
    assert!(first.takes_a_picture(), "the first goes on");
}

#[test]
fn the_second_takes_pictures_once_the_first_is_gone() {
    for killed in [false, true] {
        let program = Program::new();
        let mut first = Alone::start(&program.0);
        let mut second = Alone::start(&program.0);
        assert!(first.takes_a_picture());
        assert!(second.is_refused());
        if killed {
            first.child.kill().unwrap();
        } else {
            drop(first.input.take());
        }
        first.child.wait().unwrap();
        assert!(second.takes_a_picture(), "killed: {killed}");
        // Now it is the one.
        assert!(Alone::start(&program.0).is_refused());
    }
}

#[test]
fn one_that_is_just_ending_is_waited_for() {
    let program = Program::new();
    let mut first = Alone::start(&program.0);
    let mut second = Alone::start(&program.0);
    assert!(first.takes_a_picture());
    let ending = std::thread::spawn(move || {
        std::thread::sleep(Duration::from_millis(300));
        drop(first);
    });
    assert!(second.takes_a_picture());
    ending.join().unwrap();
}

#[test]
fn one_that_took_no_picture_is_in_nobodys_way() {
    let program = Program::new();
    let mut first = Alone::start(&program.0);
    assert!(first.ask("status", "{}").contains(r#""ok""#));
    assert!(
        first
            .ask("controls", r#"{"target":1}"#)
            .contains("Press me")
    );
    // Refused before anything was captured.
    let nothing = first.ask("area", r#"{"x":900,"y":900,"width":60,"height":40}"#);
    assert!(nothing.contains("not_found"), "{nothing}");
    let other = first.ask(
        "screenshot",
        r#"{"target":1,"window":21,"max_width":200,"quality":75}"#,
    );
    assert!(other.contains(r#""error""#), "{other}");
    assert!(Alone::start(&program.0).takes_a_picture());
}

#[test]
fn a_helper_of_another_file_is_not_held_up() {
    let (program, other) = (Program::new(), Program::new());
    let mut first = Alone::start(&program.0);
    assert!(first.takes_a_picture());
    assert!(Alone::start(&other.0).takes_a_picture());
}

/// One helper that several parts of the app use at the same time, each in a session of its own.
struct Together {
    child: Child,
    input: Option<ChildStdin>,
    output: BufReader<ChildStdout>,
    /// What was said without being asked, until it is looked at.
    events: Vec<Value>,
    next: u64,
}

impl Together {
    fn start(program: &Path) -> Self {
        let mut child = Command::new(program)
            .args(["--demo", "--alone"])
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .unwrap();
        Self {
            input: child.stdin.take(),
            output: BufReader::new(child.stdout.take().unwrap()),
            child,
            events: Vec::new(),
            next: 1,
        }
    }

    fn ask(&mut self, session: u64, method: &str, params: Value) -> Value {
        let id = self.next;
        self.next += 1;
        let ask = json!({"v": 1, "id": id, "session": session, "method": method, "params": params});
        writeln!(self.input.as_ref().unwrap(), "{ask}").unwrap();
        loop {
            let mut line = String::new();
            assert_ne!(self.output.read_line(&mut line).unwrap(), 0, "it ended");
            let said: Value = serde_json::from_str(&line).unwrap();
            if said["event"].is_null() {
                assert_eq!(said["id"], id, "{said}");
                assert_eq!(said["session"], session, "{said}");
                return said;
            }
            self.events.push(said);
        }
    }

    /// Opens a window of the made-up desktop and returns the number of the target.
    fn open(&mut self, session: u64, window: u32, pid: i32, live: bool) -> u64 {
        let open = json!({"window": window, "pid": pid, "started_ms": 1_700_000_000_000_u64, "live": live});
        let opened = self.ask(session, "open", open);
        opened["ok"]["target"]
            .as_u64()
            .unwrap_or_else(|| panic!("{opened}"))
    }

    fn picture(&mut self, session: u64, target: u64) -> Value {
        let look = json!({"target": target, "max_width": 200, "quality": 75});
        self.ask(session, "screenshot", look)
    }

    /// What `session` was told of input since the last look, without who made it.
    fn heard(&mut self, session: u64) -> Vec<String> {
        let (its, others) = std::mem::take(&mut self.events)
            .into_iter()
            .partition(|event: &Value| event["session"] == session);
        self.events = others;
        let its: Vec<Value> = its;
        its.iter()
            .map(|event| event["what"].as_str().unwrap().to_string())
            .collect()
    }
}

impl Drop for Together {
    fn drop(&mut self) {
        let _ = self.child.kill();
        let _ = self.child.wait();
    }
}

#[test]
fn two_sessions_of_one_helper_each_have_a_window_of_their_own() {
    let program = Program::new();
    let mut helper = Together::start(&program.0);
    let first = helper.open(1, 11, 100, false);
    let second = helper.open(2, 22, 200, false);
    assert_ne!(first, second);
    for (session, target, window) in [(1, first, "11/"), (2, second, "22/")] {
        let read = helper.ask(session, "controls", json!({"target": target}));
        let controls = read["ok"]["controls"].as_array().unwrap();
        assert!(!controls.is_empty());
        for control in controls {
            assert!(control["id"].as_str().unwrap().starts_with(window));
        }
    }

    // The number of the other's window or picture opens nothing, not even in the right window.
    let looked = helper.picture(1, first);
    let frame = looked["ok"]["frame"].as_u64().unwrap();
    let code = |answer: Value| answer["error"]["code"].as_str().unwrap_or("ok").to_string();
    for method in ["controls", "screenshot"] {
        let mut ask = json!({"target": first});
        if method == "screenshot" {
            ask = json!({"target": first, "max_width": 200, "quality": 75});
        }
        assert_eq!(code(helper.ask(2, method, ask)), "wrong_target");
    }
    let type_ = json!({"target": first, "text": "x"});
    assert_eq!(code(helper.ask(2, "type", type_)), "wrong_target");
    let same = helper.open(2, 11, 100, false);
    let click = json!({"target": same, "frame": frame, "x": 150, "y": 130, "button": "left"});
    assert_eq!(code(helper.ask(2, "click", click)), "stale");
    // And the first is where it was.
    let click = json!({"target": first, "frame": frame, "x": 150, "y": 130, "button": "left"});
    assert_eq!(code(helper.ask(1, "click", click)), "ok");
}

#[test]
fn both_sessions_of_one_helper_take_pictures_also_after_the_other_ended() {
    let program = Program::new();
    let mut helper = Together::start(&program.0);
    let first = helper.open(1, 11, 100, false);
    let second = helper.open(2, 11, 100, false);
    assert!(helper.picture(1, first)["ok"]["jpeg"].is_string());
    assert!(helper.picture(2, second)["ok"]["jpeg"].is_string());
    assert!(helper.ask(1, "end", json!({}))["error"].is_null());
    assert!(helper.picture(2, second)["ok"]["jpeg"].is_string());
    // A number is one session's for good, so a late request of the first cannot start another.
    let late = helper.ask(1, "status", json!({}));
    assert_eq!(late["error"]["code"], "not_allowed", "{late}");
    // The process still is the one that takes pictures.
    assert!(Alone::start(&program.0).is_refused());
}

/// It hears a bot in another process by way of the system. In the same process it has to be told.
#[test]
fn a_live_session_hears_the_input_of_the_other_sessions_and_not_its_own() {
    let program = Program::new();
    let mut helper = Together::start(&program.0);
    let live = helper.open(1, 11, 100, true);
    let bot = helper.open(2, 11, 100, false);
    let own = json!({"target": live, "text": "a"});
    assert!(helper.ask(1, "type", own)["error"].is_null());
    assert!(helper.heard(1).is_empty(), "its own typing");

    let frame = helper.picture(2, bot)["ok"]["frame"].clone();
    let acts = [
        ("type", json!({"text": "b"}), "key"),
        ("hotkey", json!({"keys": ["cmd", "k"]}), "key"),
        ("scroll", json!({"x": 150, "y": 150, "clicks": 1}), "scroll"),
        (
            "click",
            json!({"frame": frame, "x": 150, "y": 130, "button": "left"}),
            "click",
        ),
    ];
    for (method, mut params, what) in acts {
        params["target"] = json!(bot);
        let done = helper.ask(2, method, params);
        assert!(done["error"].is_null(), "{done}");
        let pressed = helper.events.iter().find(|e| e["what"] == "press");
        if what != "scroll" {
            // Not the person's: that would be 0, and keep the session alive.
            let by = pressed.unwrap()["by"].as_u64();
            assert_eq!(by, Some(u64::from(helper.child.id())), "{method}");
        }
        let heard = helper.heard(1);
        assert!(heard.iter().any(|h| h == what), "{method}: {heard:?}");
        assert!(helper.heard(2).is_empty(), "a bot is told of nobody");
        // The same thing is told again only after a moment.
        std::thread::sleep(Duration::from_millis(250));
    }

    // Once it is over nobody is told.
    helper.ask(1, "end", json!({}));
    let more = json!({"target": bot, "text": "c"});
    assert!(helper.ask(2, "type", more)["error"].is_null());
    assert!(helper.events.is_empty());
}

#[test]
fn a_session_that_is_no_number_is_refused_and_not_taken_for_another() {
    let mut child = start();
    let mut input = child.stdin.take().unwrap();
    for session in ["-1", "\"2\"", "null", "1.5"] {
        writeln!(
            input,
            r#"{{"v":1,"id":1,"session":{session},"method":"status"}}"#
        )
        .unwrap();
    }
    let mut output = BufReader::new(child.stdout.take().unwrap());
    for _ in 0..4 {
        let mut line = String::new();
        output.read_line(&mut line).unwrap();
        assert!(line.contains("bad_request"), "{line}");
    }
    drop(input);
    assert!(child.wait().unwrap().success());
}
