//! Which windows of the target's own process belong to it. The rule is here and knows no system; a desktop
//! only says what it sees.

use serde::Serialize;
use serde_json::{Value, json};

use crate::desktop::{Bounds, Window};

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
    /// It can be two of the listed windows, and not both are dialogs.
    Ambiguous,
    /// Not listed as a window, and what is in its middle does not lead to the target.
    LeadsElsewhere,
}

impl Own {
    pub fn judge(&self) -> Result<Kind, Why> {
        match self.order {
            Order::Target => return Err(Why::IsTarget),
            Order::Behind => return Err(Why::BehindTarget),
            Order::InFront => {}
        }
        if self.window.invisible {
            return Err(Why::Invisible);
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
    pub fn belonging(&self) -> Vec<(u32, Kind)> {
        self.on_screen
            .iter()
            .filter_map(|own| Some((own.window.id, own.judge().ok()?)))
            .collect()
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
