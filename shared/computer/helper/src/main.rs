//! Sees and controls one window for the Nadi Bot desktop app. See README.md.

#[cfg(any(test, feature = "demo"))]
mod demo;
mod desktop;
#[cfg(target_os = "macos")]
mod macos;
mod protocol;
mod server;
mod session;

use std::io::{stdin, stdout};
use std::process::ExitCode;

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
    #[cfg(feature = "demo")]
    if std::env::args().nth(1).as_deref() == Some("--demo") {
        return ended(server::serve(
            demo::Demo::default(),
            stdin().lock(),
            stdout(),
        ));
    }
    #[cfg(target_os = "macos")]
    {
        macos::forbid_other_programs();
        match macos::Mac::new() {
            Ok(desktop) => ended(server::serve(desktop, stdin().lock(), stdout())),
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
