//! Lets only one process of this program file take pictures.
//!
//! macOS knows a program that takes pictures by its file. Two processes of one file, each of which has taken a
//! picture, push each other out of the service that makes them for as long as both live, and a capture then
//! waits without an end. So the first locks its own file and keeps that until it ends. The system lets go of the
//! lock with the process, however that ends.

use std::fs::{File, TryLockError};
use std::io;
use std::mem::ManuallyDrop;
use std::path::Path;
use std::time::{Duration, Instant};

use crate::desktop::Answer;
use crate::protocol::{Code, Refusal};

/// For another helper that is just ending. Whoever asked still waits for the answer.
const WAIT: Duration = Duration::from_secs(1);
const PAUSE: Duration = Duration::from_millis(20);

#[derive(Debug, PartialEq, Eq, Clone, Copy)]
enum State {
    Free,
    Held,
    /// A capture was asked for, so it is held until the process ends.
    Used,
}

pub struct Alone {
    /// Never closed: the lock would end shortly before the process does.
    file: ManuallyDrop<File>,
    state: State,
}

impl Alone {
    /// Opened at the start, as an update can put another file at the same path later.
    pub fn of_this_program() -> io::Result<Self> {
        Self::of(&std::env::current_exe()?)
    }

    fn of(file: &Path) -> io::Result<Self> {
        Ok(Self {
            file: ManuallyDrop::new(File::open(file)?),
            state: State::Free,
        })
    }

    /// Makes this the one that takes pictures, or refuses when another still is after a short wait.
    pub fn take(&mut self) -> Answer<()> {
        let started = Instant::now();
        while self.state == State::Free {
            match self.file.try_lock() {
                Ok(()) => self.state = State::Held,
                Err(TryLockError::WouldBlock) if started.elapsed() < WAIT => {
                    std::thread::sleep(PAUSE);
                }
                Err(TryLockError::WouldBlock) => {
                    let message = "Another helper of this app takes the pictures";
                    return Err(Refusal::new(Code::Busy, message));
                }
                // Some disks know no locks. Without one, pictures work as they do for a single helper.
                Err(TryLockError::Error(e)) => {
                    eprintln!("its file could not be locked: {:?}", e.kind());
                    return Ok(());
                }
            }
        }
        Ok(())
    }

    /// Right before a capture.
    pub fn use_it(&mut self) -> Answer<()> {
        self.take()?;
        if self.state == State::Held {
            self.state = State::Used;
        }
        Ok(())
    }

    /// Lets another have it when nothing was captured after all.
    pub fn let_go_unless_used(&mut self) {
        if self.state == State::Held && self.file.unlock().is_ok() {
            self.state = State::Free;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Two that opened one file, as two processes would.
    fn two(name: &str) -> (Alone, Alone) {
        let name = format!("nadi2-alone-{name}-{}", std::process::id());
        let path = std::env::temp_dir().join(name);
        std::fs::write(&path, "").unwrap();
        let two = (Alone::of(&path).unwrap(), Alone::of(&path).unwrap());
        std::fs::remove_file(&path).unwrap();
        two
    }

    #[test]
    fn it_is_kept_after_a_capture_and_given_back_without_one() {
        let (mut first, mut second) = two("kept");
        first.take().unwrap();
        first.let_go_unless_used();
        second.take().unwrap();
        second.let_go_unless_used();

        first.use_it().unwrap();
        first.let_go_unless_used();
        first.use_it().unwrap();
        let started = Instant::now();
        assert_eq!(second.use_it().unwrap_err().code, Code::Busy);
        assert!(started.elapsed() >= WAIT && started.elapsed() < 2 * WAIT);
    }

    #[test]
    fn dropping_it_does_not_let_go_before_the_process_ends() {
        let mut second = {
            let (mut first, second) = two("dropped");
            first.use_it().unwrap();
            second
        };
        assert_eq!(second.take().unwrap_err().code, Code::Busy);
    }
}
