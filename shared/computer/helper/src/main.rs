//! Sees and controls one window for the Nadi Bot desktop app. See README.md.

mod alone;
mod area;
mod belonging;
mod crop;
#[cfg(any(test, feature = "demo"))]
mod demo;
mod desktop;
#[cfg(target_os = "macos")]
mod macos;
#[cfg(any(test, target_os = "macos"))]
mod page;
mod person;
mod point;
mod protocol;
mod server;
mod session;
mod shell;
mod together;

use std::io::{stdin, stdout};
use std::process::ExitCode;

#[cfg(target_os = "macos")]
use protocol::{Code, Refusal};
use session::Session;
use together::Together;

fn main() -> ExitCode {
    // A panic's own message can quote what was on the screen.
    std::panic::set_hook(Box::new(|panic| match panic.location() {
        Some(at) => eprintln!("stopped by a fault at {}:{}", at.file(), at.line()),
        None => eprintln!("stopped by a fault"),
    }));
    run()
}

/// A file that cannot be opened leaves it as it was without the lock.
fn alone() -> Option<alone::Alone> {
    alone::Alone::of_this_program()
        .inspect_err(|e| eprintln!("its file could not be opened: {:?}", e.kind()))
        .ok()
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
        // Only when asked for, as tests run many of these side by side.
        let together = Together::new(asked("--alone").then(alone).flatten());
        let demo = demo::Demo::default();
        let make = || Ok(Session::new(demo.clone()).explaining(asked("--explain")));
        return ended(server::serve(together, make, stdin().lock(), stdout()));
    }
    #[cfg(target_os = "macos")]
    {
        macos::forbid_other_programs();
        let make = || {
            let desktop = macos::Mac::new().map_err(|e| {
                eprintln!("a session could not start: {e}");
                Refusal::new(Code::Failed, "The session could not start")
            })?;
            Ok(Session::new(desktop).explaining(asked("--explain")))
        };
        let together = Together::new(alone());
        ended(server::serve(together, make, stdin().lock(), stdout()))
    }
    #[cfg(not(target_os = "macos"))]
    {
        eprintln!("this helper does not support this system yet");
        ExitCode::FAILURE
    }
}
