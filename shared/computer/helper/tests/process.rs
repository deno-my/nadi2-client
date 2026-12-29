//! The real program on the made-up desktop: `cargo test --features demo`.

use std::io::{BufRead, BufReader, Write};
use std::path::{Path, PathBuf};
use std::process::{Child, ChildStdin, ChildStdout, Command, Stdio};
use std::sync::atomic::{AtomicU32, Ordering};
use std::time::{Duration, Instant};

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
