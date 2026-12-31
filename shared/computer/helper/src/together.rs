//! What the sessions of one helper have in common: the numbers they give out, the turn to take a picture, and
//! word of input for a live session. Nothing of a window is here, so no session can see or use the one another
//! opened.

use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Mutex, MutexGuard, TryLockError};
use std::time::{Duration, Instant};

use crate::alone::Alone;
use crate::desktop::Answer;
use crate::person::{Noticed, Person, Tell};
use crate::protocol::{Code, Refusal};

/// How long a session waits for another one's picture. A large screen takes about a tenth of a second.
const TURN: Duration = Duration::from_secs(2);
const PAUSE: Duration = Duration::from_millis(5);

pub struct Together {
    targets: AtomicU64,
    frames: AtomicU64,
    /// Held while a picture is taken. None inside when no other process is looked out for.
    camera: Mutex<Option<Alone>>,
    listeners: Mutex<Vec<Listener>>,
}

/// A live session, which is told of all input but its own.
struct Listener {
    session: u64,
    tell: Tell,
    noticed: Noticed,
}

impl Together {
    /// With `alone` it takes pictures only while no other process of this program file does.
    pub fn new(alone: Option<Alone>) -> Self {
        Self {
            targets: AtomicU64::new(1),
            frames: AtomicU64::new(1),
            camera: Mutex::new(alone),
            listeners: Mutex::new(Vec::new()),
        }
    }

    /// Tells a session of the input of the others until `unhear`. What the system tells of the person leaves
    /// out all that this process sends, as it cannot say which session that was.
    pub fn hear(&self, session: u64, tell: Tell) {
        self.unhear(session);
        self.listeners().push(Listener {
            session,
            tell,
            noticed: Noticed::default(),
        });
    }

    pub fn unhear(&self, session: u64) {
        self.listeners().retain(|one| one.session != session);
    }

    /// Said right before a session sends input. The others hear what the system would tell them of another
    /// process: what it was, and for a click or a key also who made it.
    pub fn sends(&self, session: u64, what: Person) {
        let now = Instant::now();
        let by = Person::Press(i64::from(std::process::id()));
        let press = matches!(what, Person::Click | Person::Key).then_some(by);
        for one in &mut *self.listeners() {
            if one.session == session {
                continue;
            }
            for said in [Some(what), press].into_iter().flatten() {
                if let Some(said) = one.noticed.saw(said, now) {
                    (one.tell)(said);
                }
            }
        }
    }

    fn listeners(&self) -> MutexGuard<'_, Vec<Listener>> {
        self.listeners.lock().unwrap_or_else(|e| e.into_inner())
    }

    /// A number no session had before, so that one which gets into the wrong session is refused there.
    pub fn next_target(&self) -> u64 {
        self.targets.fetch_add(1, Ordering::SeqCst)
    }

    /// As `next_target`, for a picture.
    pub fn next_frame(&self) -> u64 {
        self.frames.fetch_add(1, Ordering::SeqCst)
    }

    /// Refuses when another process takes the pictures. Asked before the checks, as it can take a moment.
    pub fn need_camera(&self) -> Answer<()> {
        self.turn()?.as_mut().map_or(Ok(()), Alone::take)
    }

    /// Takes one picture at a time. When one hangs, the other sessions are refused theirs and do the rest.
    pub fn picture<T>(&self, take: impl FnOnce() -> Answer<T>) -> Answer<T> {
        let mut camera = self.turn()?;
        camera.as_mut().map_or(Ok(()), Alone::use_it)?;
        take()
    }

    /// Lets another process have the camera when nothing was captured. Whoever uses it now does this afterwards.
    pub fn let_go_unless_used(&self) {
        if let Ok(mut camera) = self.camera.try_lock()
            && let Some(alone) = camera.as_mut()
        {
            alone.let_go_unless_used();
        }
    }

    fn turn(&self) -> Answer<MutexGuard<'_, Option<Alone>>> {
        let started = Instant::now();
        loop {
            match self.camera.try_lock() {
                Ok(camera) => return Ok(camera),
                Err(TryLockError::Poisoned(e)) => return Ok(e.into_inner()),
                Err(TryLockError::WouldBlock) if started.elapsed() < TURN => {
                    std::thread::sleep(PAUSE);
                }
                Err(TryLockError::WouldBlock) => {
                    let message = "Another picture is still being taken";
                    return Err(Refusal::new(Code::Busy, message));
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use std::sync::mpsc::channel;

    use super::*;

    #[test]
    fn pictures_are_taken_one_after_another() {
        let together = Together::new(None);
        let taking = AtomicU64::new(0);
        std::thread::scope(|scope| {
            for _ in 0..4 {
                scope.spawn(|| {
                    for _ in 0..5 {
                        let alone = together.picture(|| {
                            let others = taking.fetch_add(1, Ordering::SeqCst);
                            std::thread::sleep(Duration::from_millis(2));
                            taking.fetch_sub(1, Ordering::SeqCst);
                            Ok(others)
                        });
                        assert_eq!(alone, Ok(0));
                    }
                });
            }
        });
    }

    #[test]
    fn a_picture_that_hangs_leaves_the_others_without_one_and_not_waiting() {
        let together = Together::new(None);
        let (go, wait) = channel::<()>();
        let (began, begun) = channel();
        std::thread::scope(|scope| {
            let together = &together;
            scope.spawn(move || {
                together.picture(|| {
                    began.send(()).unwrap();
                    let _ = wait.recv();
                    Ok(())
                })
            });
            begun.recv().unwrap();
            let started = Instant::now();
            assert_eq!(together.picture(|| Ok(())).unwrap_err().code, Code::Busy);
            assert_eq!(together.need_camera().unwrap_err().code, Code::Busy);
            together.let_go_unless_used();
            assert!(started.elapsed() < 3 * TURN);
            drop(go);
        });
        assert_eq!(together.picture(|| Ok(())), Ok(()));
    }
}
