//! The real program on the made-up desktop: `cargo test --features demo`.

use std::io::{BufRead, BufReader, Write};
use std::process::{Child, Command, Stdio};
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
