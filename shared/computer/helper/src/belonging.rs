//! Which windows of the target's own process belong to it. The rule is here and knows no system; a desktop
//! only says what it sees.

use serde::Serialize;
use serde_json::{Value, json};

use crate::desktop::{Answer, Bounds, Window};
use crate::protocol::{Code, Refusal};

/// How a window other than the target belongs to it.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Kind {
    Menu,
    /// A sheet or a popover.
    Attached,
    Dialog,
}

/// Where a window is in the order of the screen.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Order {
    InFront,
    Target,
    Behind,
}

/// A window as Accessibility lists it.
#[derive(Debug, Clone, PartialEq, Eq, Default, Serialize)]
pub struct Listed {
    pub role: String,
    pub subrole: String,
    pub modal: bool,
    pub is_target: bool,
}

impl Listed {
    fn is_dialog(&self) -> bool {
        self.modal || matches!(self.subrole.as_str(), "AXDialog" | "AXSystemDialog")
    }
}

/// A window as Accessibility lists it, with its place and title.
#[derive(Debug, Clone, PartialEq, Eq, Default)]
pub struct Shown {
    pub place: Option<Bounds>,
    pub title: String,
    pub listed: Listed,
}

/// Which of the listed windows a window on the screen is, as positions in that list.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Fit {
    Nothing,
    /// In the same place. More than one when they cannot be told apart.
    Same(Vec<usize>),
    /// The only one inside it with a clear margin around it, and inside no other window on the screen.
    Margin(usize),
    /// Some have a margin around them, and it cannot be told which one it is.
    Unclear(Vec<usize>),
}

/// The widest clear margin a window may have. An alert of macOS 27 has 75 points on every side.
const WIDEST_MARGIN: i32 = 100;

/// The two lists of windows round in their own ways.
fn about(a: i32, b: i32) -> bool {
    a.abs_diff(b) <= 1
}

fn same_place(a: Bounds, b: Bounds) -> bool {
    about(a.x, b.x) && about(a.y, b.y) && about(a.width, b.width) && about(a.height, b.height)
}

/// Whether `inner` lies in `outer` with the same margin on all four sides.
fn even_margin(outer: Bounds, inner: Bounds) -> bool {
    let left = inner.x - outer.x;
    let top = inner.y - outer.y;
    let right = outer.width - inner.width - left;
    let bottom = outer.height - inner.height - top;
    let sides = [left, top, right, bottom];
    inner.width > 0
        && inner.height > 0
        && sides.iter().all(|side| (2..=WIDEST_MARGIN).contains(side))
        && sides.iter().all(|a| sides.iter().all(|b| about(*a, *b)))
}

fn may_have_margin(window: &Window, shown: &Shown) -> bool {
    let titles_agree =
        window.title.is_empty() || shown.title.is_empty() || window.title == shown.title;
    titles_agree
        && shown
            .place
            .is_some_and(|place| even_margin(window.bounds, place))
}

/// Finds `window` among the listed ones. `own` is every window on the screen of the same process.
///
/// The place decides. Some windows, such as alerts, are larger for the window server than for Accessibility,
/// by a clear margin. That counts only when one listed window fits, and fits no other window.
pub fn fit(window: &Window, own: &[&Window], shown: &[Shown]) -> Fit {
    let here = |window: &Window, s: &Shown| s.place.is_some_and(|p| same_place(p, window.bounds));
    let all = || shown.iter().enumerate();
    let mut same: Vec<usize> = all()
        .filter(|(_, s)| here(window, s))
        .map(|(i, _)| i)
        .collect();
    if !same.is_empty() {
        if same.iter().any(|i| shown[*i].title == window.title) {
            same.retain(|i| shown[*i].title == window.title);
        }
        return Fit::Same(same);
    }
    let inside: Vec<usize> = all()
        .filter(|(_, s)| may_have_margin(window, s))
        .map(|(i, _)| i)
        .collect();
    match inside.as_slice() {
        [] => Fit::Nothing,
        [only] => {
            let s = &shown[*only];
            let elsewhere = own
                .iter()
                .any(|w| w.id != window.id && (here(w, s) || may_have_margin(w, s)));
            if elsewhere {
                Fit::Unclear(inside)
            } else {
                Fit::Margin(*only)
            }
        }
        _ => Fit::Unclear(inside),
    }
}

/// Where a window really is, without a clear margin.
pub fn frame(window: &Window, own: &[&Window], shown: &[Shown]) -> Answer<Bounds> {
    match fit(window, own, shown) {
        Fit::Same(_) => Ok(window.bounds),
        Fit::Margin(i) => Ok(shown[i].place.unwrap_or(window.bounds)),
        Fit::Nothing | Fit::Unclear(_) => Err(Refusal::new(
            Code::Ambiguous,
            "Accessibility does not show one window of the app at that place",
        )),
    }
}

/// The number of the window on the screen that a listed one is, when that is certain.
pub fn window_of(at: usize, own: &[&Window], shown: &[Shown]) -> Option<u32> {
    let is_it = |w: &&&Window| match fit(w, own, shown) {
        Fit::Same(all) => all.contains(&at),
        Fit::Margin(i) => i == at,
        Fit::Nothing | Fit::Unclear(_) => false,
    };
    let mut found = own.iter().filter(|w| !w.invisible).filter(is_it);
    match (found.next(), found.next()) {
        (Some(only), None) => Some(only.id),
        _ => None,
    }
}

/// A window that belongs to the target.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Related {
    pub id: u32,
    pub kind: Kind,
    /// Without a clear margin, when Accessibility lists the window.
    pub frame: Bounds,
}

/// What the control in the middle of a window leads up to.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Middle {
    InTarget,
    /// The app and no window of it, as for the menu bar, while the target has the keyboard.
    InAppOfFocusedTarget,
    Elsewhere,
}

/// What is known of one window of the target's process.
#[derive(Debug, Clone, PartialEq)]
pub struct Own {
    pub window: Window,
    pub layer: i32,
    pub is_menu: bool,
    pub order: Order,
    /// Every window Accessibility lists that this can be. More than one when they cannot be told apart.
    pub listed: Vec<Listed>,
    /// It is larger than the listed windows it can be, and it cannot be told which one it is.
    pub unclear: bool,
    /// Without a clear margin, when Accessibility lists the window.
    pub frame: Bounds,
    /// Only looked at for a window in front that Accessibility does not list.
    pub middle: Option<Middle>,
}

#[derive(Debug, Clone, PartialEq, Default)]
pub struct OwnWindows {
    /// Front to back.
    pub on_screen: Vec<Own>,
    /// Listed by Accessibility, with no window on the screen at that place.
    pub not_on_screen: Vec<(Option<Bounds>, Listed)>,
}

/// Why a window does not belong to the target.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum Why {
    IsTarget,
    BehindTarget,
    Invisible,
    /// Listed as a window that is neither modal nor a dialog.
    OrdinaryWindow,
    /// It can be two of the listed windows, and not both are dialogs. Or one with a clear margin around it
    /// is there, and another window fits too.
    Ambiguous,
    /// Not listed as a window, and what is in its middle does not lead to the target.
    LeadsElsewhere,
}

impl Own {
    /// `middle` is asked only when it decides.
    pub fn new(
        (order, window, layer): (Order, &Window, i32),
        is_menu: bool,
        own: &[&Window],
        shown: &[Shown],
        middle: impl FnOnce() -> Middle,
    ) -> Self {
        let fit = fit(window, own, shown);
        let frame = match &fit {
            Fit::Margin(i) => shown[*i].place.unwrap_or(window.bounds),
            _ => window.bounds,
        };
        let (at, unclear) = match fit {
            Fit::Nothing => (Vec::new(), false),
            Fit::Same(at) => (at, false),
            Fit::Margin(i) => (vec![i], false),
            Fit::Unclear(at) => (at, true),
        };
        let look = at.is_empty() && order == Order::InFront && !window.invisible;
        Self {
            window: window.clone(),
            layer,
            is_menu,
            order,
            listed: at.iter().map(|i| shown[*i].listed.clone()).collect(),
            unclear,
            frame,
            middle: look.then(middle),
        }
    }

    pub fn judge(&self) -> Result<Kind, Why> {
        match self.order {
            Order::Target => return Err(Why::IsTarget),
            Order::Behind => return Err(Why::BehindTarget),
            Order::InFront => {}
        }
        if self.window.invisible {
            return Err(Why::Invisible);
        }
        if self.unclear {
            return Err(Why::Ambiguous);
        }
        if !self.listed.is_empty() {
            let dialog = |w: &Listed| !w.is_target && w.is_dialog();
            return if self.listed.iter().all(dialog) {
                Ok(Kind::Dialog)
            } else if self.listed.iter().any(dialog) {
                Err(Why::Ambiguous)
            } else {
                Err(Why::OrdinaryWindow)
            };
        }
        match self.middle {
            Some(Middle::InTarget | Middle::InAppOfFocusedTarget) if self.is_menu => Ok(Kind::Menu),
            Some(Middle::InTarget | Middle::InAppOfFocusedTarget) => Ok(Kind::Attached),
            Some(Middle::Elsewhere) | None => Err(Why::LeadsElsewhere),
        }
    }
}

impl OwnWindows {
    pub fn belonging(&self) -> Vec<Related> {
        self.on_screen
            .iter()
            .filter_map(|own| {
                Some(Related {
                    id: own.window.id,
                    kind: own.judge().ok()?,
                    frame: own.frame,
                })
            })
            .collect()
    }

    /// Whether the app has a window that a dialog could belong to instead of the target. Needs all windows.
    pub fn has_others(&self) -> bool {
        let on_screen = self.on_screen.iter().any(|own| {
            let dialogs = !own.listed.is_empty() && own.listed.iter().all(Listed::is_dialog);
            own.order != Order::Target && !own.listed.is_empty() && !dialogs
        });
        let hidden = |(_, w): &(_, Listed)| w.role == "AXWindow" && !w.is_target && !w.is_dialog();
        on_screen || self.not_on_screen.iter().any(hidden)
    }

    /// What was seen and how it was judged, without titles.
    pub fn explained(&self) -> Value {
        let on_screen: Vec<Value> = self
            .on_screen
            .iter()
            .map(|own| {
                let judged = own.judge();
                json!({
                    "window": own.window.id,
                    "layer": own.layer,
                    "order": own.order,
                    "bounds": own.window.bounds.as_array(),
                    "frame": own.frame.as_array(),
                    "listed": own.listed,
                    "middle": own.middle,
                    "counted_as": judged.ok(),
                    "why_not": judged.err(),
                })
            })
            .collect();
        let not_on_screen: Vec<Value> = self
            .not_on_screen
            .iter()
            .map(|(bounds, listed)| json!({ "bounds": bounds.map(|b| b.as_array()), "listed": listed }))
            .collect();
        json!({ "on_screen": on_screen, "not_on_screen": not_on_screen })
    }
}

/// The listed windows that no window on the screen can be.
pub fn not_on_screen(own: &[&Window], shown: Vec<Shown>) -> Vec<(Option<Bounds>, Listed)> {
    let mut found = vec![false; shown.len()];
    for window in own {
        match fit(window, own, &shown) {
            Fit::Nothing => {}
            Fit::Margin(i) => found[i] = true,
            Fit::Same(at) | Fit::Unclear(at) => at.iter().for_each(|i| found[*i] = true),
        }
    }
    let missing = shown.into_iter().zip(found).filter(|(_, found)| !found);
    missing.map(|(s, _)| (s.place, s.listed)).collect()
}

/// The windows of the target's process, front to back. Another app's window ends here, whatever it says it
/// is. Empty when the target itself is not among them: then nothing can be in front of it.
pub fn of_the_process<'a>(
    target: &Window,
    all: &'a [(Window, i32)],
) -> Vec<(Order, &'a Window, i32)> {
    let Some(at) = all.iter().position(|(w, _)| w.id == target.id) else {
        return Vec::new();
    };
    all.iter()
        .enumerate()
        .filter(|(_, (w, _))| w.pid == target.pid)
        .map(|(i, (window, layer))| {
            let order = match i.cmp(&at) {
                std::cmp::Ordering::Less => Order::InFront,
                std::cmp::Ordering::Equal => Order::Target,
                std::cmp::Ordering::Greater => Order::Behind,
            };
            (order, window, *layer)
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn window(id: u32, x: i32, width: i32, title: &str) -> Window {
        let mut window = crate::demo::window(id, 1, [x, 0, width, width]);
        window.title = title.into();
        window
    }

    fn shown(x: i32, y: i32, width: i32, title: &str) -> Shown {
        Shown {
            place: Some(Bounds {
                x,
                y,
                width,
                height: width,
            }),
            title: title.into(),
            listed: Listed::default(),
        }
    }

    #[test]
    fn the_same_window_in_both_lists_may_differ_by_rounding() {
        let w = window(1, 5, 100, "");
        assert_eq!(fit(&w, &[&w], &[shown(6, 0, 99, "")]), Fit::Same(vec![0]));
        assert_eq!(fit(&w, &[&w], &[shown(7, 0, 100, "")]), Fit::Nothing);
    }

    #[test]
    fn windows_in_one_place_are_told_apart_by_title_or_not_at_all() {
        let w = window(1, 0, 9, "One");
        let find = |all: &[Shown]| fit(&w, &[&w], all);
        let other = || shown(0, 0, 9, "Other");
        assert_eq!(find(&[other(), shown(0, 0, 9, "One")]), Fit::Same(vec![1]));
        assert_eq!(
            find(&[other(), shown(0, 0, 9, "Another")]),
            Fit::Same(vec![0, 1])
        );
        let nowhere = Shown {
            place: None,
            ..shown(0, 0, 9, "One")
        };
        assert_eq!(find(&[nowhere]), Fit::Nothing);
    }

    #[test]
    fn a_margin_is_even_within_rounding_and_not_too_wide() {
        let w = window(1, 0, 400, "");
        let find = |s: Shown| fit(&w, &[&w], &[s]);
        assert_eq!(find(shown(75, 75, 250, "")), Fit::Margin(0));
        assert_eq!(find(shown(75, 76, 249, "")), Fit::Margin(0));
        assert_eq!(find(shown(75, 77, 250, "")), Fit::Nothing);
        assert_eq!(find(shown(100, 100, 200, "")), Fit::Margin(0));
        assert_eq!(find(shown(101, 101, 198, "")), Fit::Nothing);
        // Larger for Accessibility than for the window server.
        assert_eq!(find(shown(-75, -75, 550, "")), Fit::Nothing);
    }

    #[test]
    fn a_window_in_the_same_place_goes_before_one_with_a_margin() {
        let (outer, inner) = (window(1, 0, 400, ""), window(2, 0, 400, ""));
        let all = [shown(75, 75, 250, ""), shown(0, 0, 400, "")];
        assert_eq!(fit(&outer, &[&outer], &all), Fit::Same(vec![1]));
        assert_eq!(window_of(1, &[&outer], &all), Some(1));
        assert_eq!(window_of(1, &[&outer, &inner], &all), None);
    }

    #[test]
    fn the_window_with_the_keyboard_is_found_by_its_margin_too() {
        let (alert, target) = (window(1, 0, 400, ""), window(2, 0, 900, ""));
        let all = [shown(75, 75, 250, ""), shown(0, 0, 900, "")];
        assert_eq!(window_of(0, &[&alert, &target], &all), Some(1));
        assert_eq!(window_of(1, &[&alert, &target], &all), Some(2));
    }
}
