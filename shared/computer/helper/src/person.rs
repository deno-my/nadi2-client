//! Notices the person at the mouse and the keyboard while a live window is open. The rule is here and knows
//! no system. It learns that something was done and never what: not where, and not which key.

use std::sync::Arc;
use std::time::{Duration, Instant};

use serde::Serialize;

/// How far the mouse has to go before that counts as the person moving it.
pub const DRIFT: f64 = 18.0;
/// A mouse that lay still for this long starts a new movement.
const REST: Duration = Duration::from_millis(500);
/// The app is told again of the same thing only after this long.
const AGAIN: Duration = Duration::from_millis(200);

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Person {
    Move,
    Click,
    Scroll,
    Key,
    /// Told besides a click or a key: which process made it, 0 for the mouse or keyboard itself.
    Press(i64),
}

/// Takes what the person does to the app, from a thread of the desktop's own or of another session.
pub type Tell = Arc<dyn Fn(Person) + Send + Sync>;

/// What was noticed lately, to tell a small shake from a movement and not to tell the same thing all the time.
#[derive(Default)]
pub struct Noticed {
    moved: (f64, f64),
    last_move: Option<Instant>,
    told: Vec<(Person, Instant)>,
}

impl Noticed {
    /// The mouse went this much further.
    pub fn moved(&mut self, by: (f64, f64), now: Instant) -> Option<Person> {
        let rested = |last: Instant| now.duration_since(last) > REST;
        if self.last_move.is_none_or(rested) {
            self.moved = (0.0, 0.0);
        }
        self.last_move = Some(now);
        self.moved = (self.moved.0 + by.0, self.moved.1 + by.1);
        if f64::hypot(self.moved.0, self.moved.1) < DRIFT {
            return None;
        }
        self.saw(Person::Move, now)
    }

    /// What to tell the app.
    pub fn saw(&mut self, what: Person, now: Instant) -> Option<Person> {
        self.told.retain(|(_, at)| now.duration_since(*at) < AGAIN);
        if self.told.iter().any(|(told, _)| *told == what) {
            return None;
        }
        self.told.push((what, now));
        Some(what)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_small_shake_is_no_movement() {
        let mut noticed = Noticed::default();
        let start = Instant::now();
        for step in 0..100 {
            let by = if step % 2 == 0 { 6.0 } else { -6.0 };
            let now = start + Duration::from_millis(step * 10);
            assert_eq!(noticed.moved((by, 0.0), now), None);
        }
        // Small moves with a rest between them do not add up.
        for step in 0..10 {
            let now = start + Duration::from_secs(10 + step);
            assert_eq!(noticed.moved((6.0, 0.0), now), None);
        }
    }

    #[test]
    fn a_movement_is_told_at_once_and_then_now_and_then() {
        let mut noticed = Noticed::default();
        let start = Instant::now();
        let told = (0..100).filter(|step| {
            let now = start + Duration::from_millis(step * 10);
            noticed.moved((0.0, 6.0), now).is_some()
        });
        assert_eq!(told.collect::<Vec<_>>(), [2, 22, 42, 62, 82]);
    }

    #[test]
    fn a_key_is_told_also_right_after_a_click() {
        let mut noticed = Noticed::default();
        let now = Instant::now();
        assert_eq!(noticed.saw(Person::Click, now), Some(Person::Click));
        assert_eq!(noticed.saw(Person::Key, now), Some(Person::Key));
        assert_eq!(noticed.saw(Person::Key, now), None);
    }

    #[test]
    fn a_press_of_a_program_does_not_hide_one_of_the_person() {
        let mut noticed = Noticed::default();
        let now = Instant::now();
        for by in [Person::Press(77), Person::Press(0)] {
            assert_eq!(noticed.saw(by, now), Some(by));
            assert_eq!(noticed.saw(by, now), None);
        }
    }
}
