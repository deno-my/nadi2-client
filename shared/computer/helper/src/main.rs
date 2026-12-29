//! Sees and controls one window for the Nadi Bot desktop app. See README.md.

mod area;
mod belonging;
mod crop;
#[cfg(any(test, feature = "demo"))]
mod demo;
mod desktop;
#[cfg(target_os = "macos")]
mod macos;
mod person;
mod point;
mod protocol;
mod server;
mod session;
mod shell;

use std::io::{stdin, stdout};
use std::process::ExitCode;

use session::Session;

fn main() -> ExitCode {
    // A panic's own message can quote what was on the screen.
    std::panic::set_hook(Box::new(|panic| match panic.location() {
        Some(at) => eprintln!("stopped by a fault at {}:{}", at.file(), at.line()),
        None => eprintln!("stopped by a fault"),
    }));
    run()
}

fn ended(well: bool) -> ExitCode {
    if well {
        ExitCode::SUCCESS
    } else {
        ExitCode::FAILURE
    }
}

fn run() -> ExitCode {
    let asked = |flag: &str| std::env::args().skip(1).any(|arg| arg == flag);
    #[cfg(feature = "demo")]
    if asked("--demo") {
        return ended(server::serve(
            Session::new(demo::Demo::default()).explaining(asked("--explain")),
            stdin().lock(),
            stdout(),
        ));
    }
    #[cfg(target_os = "macos")]
    {
        macos::forbid_other_programs();
        match macos::Mac::new() {
            Ok(desktop) => {
                let session = Session::new(desktop).explaining(asked("--explain"));
                ended(server::serve(session, stdin().lock(), stdout()))
            }
            Err(e) => {
                eprintln!("could not start: {e}");
                ExitCode::FAILURE
            }
        }
    }
    #[cfg(not(target_os = "macos"))]
    {
        eprintln!("this helper does not support this system yet");
        ExitCode::FAILURE
    }
}
