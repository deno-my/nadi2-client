//! The Mac. Reading, pressing, capturing and input are axp-cu's, unchanged. The window checks are ours,
//! because axp-cu's own answers are up to 300 ms old, leave out windows without a name, or say only which
//! app is in front. They are made with the same system calls and crates that axp-cu uses.

use std::collections::HashMap;

use accessibility_ng::{AXAttribute, AXUIElement, AXUIElementAttributes};
use accessibility_sys_ng::{AXUIElementCopyElementAtPosition, AXUIElementRef, kAXErrorSuccess};
use axp_cu::macos::MacOsBackend;
use axp_cu::macos::a11y_native::{
    NativeA11yCache, a11y_invoke_native, a11y_set_value_native, new_native_a11y_cache,
    read_a11y_for_window,
};
use axp_cu::{A11ySnapshot, ClickButton, InputInjector, RawFrame, Rect, ScreenCapture};
use core_foundation::base::{CFType, TCFType};
use core_foundation::dictionary::CFDictionary;
use core_foundation::number::CFNumber;
use core_foundation::string::CFString;
use core_foundation_09::base::TCFType as _;
use core_foundation_09::boolean::CFBoolean as CFBoolean09;
use core_foundation_09::string::CFString as CFString09;
use core_graphics::access::ScreenCaptureAccess;
use core_graphics::geometry::CGRect;
use core_graphics::window::{
    copy_window_info, kCGNullWindowID, kCGWindowListExcludeDesktopElements,
    kCGWindowListOptionOnScreenOnly,
};
use core_graphics_types_01::geometry::{CGPoint, CGSize};
use sysinfo::{Pid, ProcessRefreshKind, ProcessesToUpdate, System};
use tokio::runtime::Runtime;

use crate::belonging::{Listed, Middle, Order, Own, OwnWindows, of_the_process};
use crate::desktop::{Answer, Bounds, Desktop, Focus, Permissions, Window, failed};
use crate::protocol::{Code, Refusal};

/// `kCGPopUpMenuWindowLevel`.
const MENU_LAYER: i32 = 101;
const TIMEOUT_SECONDS: f32 = 1.0;
const MAX_DEPTH: usize = 64;
/// How many controls are asked which window they are in, in case some of them do not know.
const ASKED: usize = 8;

/// An empty folder on every Mac.
const NO_PROGRAMS: &str = "/var/empty";

/// When its own input fails, axp-cu tries again with `osascript`: long after the last check, a second time,
/// and with the typed text where any program can read it. With no programs to find that is an error instead.
/// Call it before any other thread starts.
#[allow(unsafe_code)]
pub fn forbid_other_programs() {
    // SAFETY: called first in main, while there is one thread.
    unsafe { std::env::set_var("PATH", NO_PROGRAMS) };
}

/// The controls of one window, and the window they were found in.
struct Known {
    controls: NativeA11yCache,
    window: AXUIElement,
}

pub struct Mac {
    backend: MacOsBackend,
    runtime: Runtime,
    known: HashMap<u32, Known>,
}

impl Mac {
    pub fn new() -> std::io::Result<Self> {
        let runtime = tokio::runtime::Builder::new_current_thread()
            .enable_time()
            .build()?;
        Ok(Self {
            backend: MacOsBackend::new(),
            runtime,
            known: HashMap::new(),
        })
    }

    /// A control of the last reading that is still inside the window it was read from.
    fn still_there(&self, window: u32, node: &str) -> Answer<&Known> {
        let gone = || Refusal::new(Code::Stale, "The control is not there any more");
        let known = self.known.get(&window).ok_or_else(gone)?;
        // axp-cu looks an id it does not know up in the app in front, and presses that. So the id must be
        // in this list, which only this thread changes.
        let element = known
            .controls
            .read()
            .ok()
            .and_then(|controls| controls.get(node).cloned())
            .ok_or_else(gone)?;
        if place_of(&element, &known.window) == Belongs::Window {
            Ok(known)
        } else {
            Err(gone())
        }
    }
}

#[derive(Debug, PartialEq, Eq, Clone, Copy)]
enum Belongs {
    Window,
    /// The app, and no window of it: its menu bar, and some of its open menus.
    App,
    Elsewhere,
}

fn ax(error: &accessibility_ng::Error) -> Refusal {
    failed("Asking Accessibility", error)
}

/// Follows an element up to `window`.
fn place_of(element: &AXUIElement, window: &AXUIElement) -> Belongs {
    let mut at = element.clone();
    for _ in 0..MAX_DEPTH {
        if at == *window {
            return Belongs::Window;
        }
        let _ = at.set_messaging_timeout(TIMEOUT_SECONDS);
        match role(&at).as_str() {
            "AXWindow" => return Belongs::Elsewhere,
            "AXApplication" => {
                let same = matches!((at.pid(), window.pid()), (Ok(a), Ok(b)) if a == b);
                return if same {
                    Belongs::App
                } else {
                    Belongs::Elsewhere
                };
            }
            _ => {}
        }
        let Ok(parent) = at.parent() else {
            return Belongs::Elsewhere;
        };
        at = parent;
    }
    Belongs::Elsewhere
}

fn role(element: &AXUIElement) -> String {
    element.role().map(|r| r.to_string()).unwrap_or_default()
}

fn frame(element: &AXUIElement) -> Option<Bounds> {
    let position = element.position().ok()?.get_value::<CGPoint>().ok()?;
    let size = element.size().ok()?.get_value::<CGSize>().ok()?;
    Some(Bounds {
        x: position.x.round() as i32,
        y: position.y.round() as i32,
        width: size.width.round() as i32,
        height: size.height.round() as i32,
    })
}

/// The two lists of windows round in their own ways.
fn same_place(a: Bounds, b: Bounds) -> bool {
    let near = |a: i32, b: i32| a.abs_diff(b) <= 1;
    near(a.x, b.x) && near(a.y, b.y) && near(a.width, b.width) && near(a.height, b.height)
}

fn application(pid: i32) -> AXUIElement {
    let app = AXUIElement::application(pid);
    let _ = app.set_messaging_timeout(TIMEOUT_SECONDS);
    app
}

fn ax_windows(pid: i32) -> Answer<Vec<AXUIElement>> {
    let windows = application(pid).windows().map_err(|e| ax(&e))?;
    Ok(windows
        .iter()
        .map(|w| {
            let _ = w.set_messaging_timeout(TIMEOUT_SECONDS);
            (*w).clone()
        })
        .collect())
}

/// Accessibility does not give a window's number, so this goes by its place, and by its title when two
/// windows are in the same place. When that does not settle it, nothing is done.
fn ax_window(window: &Window) -> Answer<AXUIElement> {
    let mut here: Vec<AXUIElement> = ax_windows(window.pid)?
        .into_iter()
        .filter(|w| frame(w).is_some_and(|f| same_place(f, window.bounds)))
        .collect();
    if here.len() > 1 {
        here.retain(|w| w.title().is_ok_and(|t| t == window.title.as_str()));
    }
    match (here.pop(), here.is_empty()) {
        (Some(found), true) => Ok(found),
        (Some(_), false) => Err(Refusal::new(
            Code::Ambiguous,
            "Two windows of the app are in the same place with the same title",
        )),
        (None, _) => Err(Refusal::new(
            Code::Ambiguous,
            "Accessibility does not show one window of the app at that place",
        )),
    }
}

fn focused_app() -> Answer<AXUIElement> {
    let system = AXUIElement::system_wide();
    let _ = system.set_messaging_timeout(TIMEOUT_SECONDS);
    let app = system.focused_application().map_err(|e| ax(&e))?;
    let _ = app.set_messaging_timeout(TIMEOUT_SECONDS);
    Ok(app)
}

#[allow(unsafe_code)]
fn element_at(x: i32, y: i32) -> Option<AXUIElement> {
    let system = AXUIElement::system_wide();
    let _ = system.set_messaging_timeout(TIMEOUT_SECONDS);
    let mut found: AXUIElementRef = std::ptr::null_mut();
    // SAFETY: `system` lives through the call, and `found` is only used when the call says it was set.
    // The caller owns what a function with Copy in its name returns.
    unsafe {
        let error = AXUIElementCopyElementAtPosition(
            system.as_concrete_TypeRef(),
            x as f32,
            y as f32,
            &mut found,
        );
        if error != kAXErrorSuccess || found.is_null() {
            return None;
        }
        Some(AXUIElement::wrap_under_create_rule(found))
    }
}

/// A window as Accessibility lists it, with its place and title.
struct Shown {
    place: Option<Bounds>,
    title: String,
    listed: Listed,
}

fn shown(window: &AXUIElement, target: Option<&AXUIElement>) -> Shown {
    let modal = window
        .attribute(&AXAttribute::new(&CFString09::new("AXModal")))
        .ok()
        .and_then(|v| v.downcast::<CFBoolean09>())
        .is_some_and(bool::from);
    Shown {
        place: frame(window),
        title: window.title().map(|t| t.to_string()).unwrap_or_default(),
        listed: Listed {
            role: role(window),
            subrole: window.subrole().map(|s| s.to_string()).unwrap_or_default(),
            modal,
            is_target: target == Some(window),
        },
    }
}

/// The listed windows that `window` can be: those at its place, and of these the ones with its title if
/// there are any.
fn listed_as(window: &Window, all: &[Shown]) -> Vec<Listed> {
    let here: Vec<&Shown> = all
        .iter()
        .filter(|s| {
            s.place
                .is_some_and(|place| same_place(place, window.bounds))
        })
        .collect();
    let titled = |s: &&&Shown| s.title == window.title;
    let by_title = here.iter().any(|s| titled(&s));
    here.iter()
        .filter(|s| !by_title || titled(s))
        .map(|s| s.listed.clone())
        .collect()
}

type Info = CFDictionary<CFString, CFType>;

fn number(info: &Info, key: &str) -> Option<f64> {
    let value = info.find(CFString::new(key))?;
    value.downcast::<CFNumber>()?.to_f64()
}

fn text(info: &Info, key: &str) -> String {
    info.find(CFString::new(key))
        .and_then(|value| value.downcast::<CFString>())
        .map(|value| value.to_string())
        .unwrap_or_default()
}

fn window_of(info: &Info) -> Option<(Window, i32)> {
    let bounds = info
        .find(CFString::new("kCGWindowBounds"))?
        .downcast::<CFDictionary>()?;
    let rect = CGRect::from_dict_representation(&bounds)?;
    let layer = number(info, "kCGWindowLayer")? as i32;
    let app = text(info, "kCGWindowOwnerName");
    let window = Window {
        id: number(info, "kCGWindowNumber")? as u32,
        pid: number(info, "kCGWindowOwnerPID")? as i32,
        title: text(info, "kCGWindowName"),
        bounds: Bounds {
            x: rect.origin.x.round() as i32,
            y: rect.origin.y.round() as i32,
            width: rect.size.width.round() as i32,
            height: rect.size.height.round() as i32,
        },
        invisible: number(info, "kCGWindowAlpha").is_some_and(|alpha| alpha <= 0.0),
        // These cover the screen while showing nothing. Looking through one also needs `owner_at` to agree,
        // so another app gains nothing by taking the name.
        system_overlay: layer > 0 && matches!(app.as_str(), "Dock" | "Window Server"),
        app,
    };
    Some((window, layer))
}

/// One question to the window server, so that all windows are of the same moment.
#[allow(unsafe_code)]
fn windows_and_layers() -> Answer<Vec<(Window, i32)>> {
    let which = kCGWindowListOptionOnScreenOnly | kCGWindowListExcludeDesktopElements;
    let list = copy_window_info(which, kCGNullWindowID)
        .ok_or_else(|| Refusal::new(Code::Failed, "The system gave no list of windows"))?;
    list.iter()
        .map(|item| {
            // SAFETY: this list holds dictionaries with text keys, and the list keeps them alive. Each value
            // is checked for its type before it is used.
            let info: Info = unsafe { TCFType::wrap_under_get_rule((*item).cast()) };
            // One that cannot be read may be over the target, so it cannot be left out.
            window_of(&info).ok_or_else(|| {
                Refusal::new(
                    Code::Failed,
                    "The system's list of windows was not understood",
                )
            })
        })
        .collect()
}

impl Desktop for Mac {
    fn platform(&self) -> &'static str {
        "macos"
    }

    /// Not axp-cu's own check, which captures the whole screen.
    fn permissions(&self) -> Permissions {
        Permissions {
            screen_recording: ScreenCaptureAccess.preflight(),
            accessibility: AXUIElement::application_is_trusted(),
        }
    }

    fn windows(&self) -> Answer<Vec<Window>> {
        Ok(windows_and_layers()?.into_iter().map(|(w, _)| w).collect())
    }

    fn process_start(&self, pid: i32) -> Option<u64> {
        let pid = Pid::from_u32(u32::try_from(pid).ok()?);
        let mut system = System::new().ok()?;
        system.refresh_processes_specifics(
            ProcessesToUpdate::Some(&[pid]),
            false,
            ProcessRefreshKind::nothing(),
        );
        let seconds = system.process(pid)?.start_time();
        seconds.checked_mul(1000).filter(|started| *started > 0)
    }

    fn own_windows(&self, target: &Window, all: bool) -> Answer<OwnWindows> {
        let windows = windows_and_layers()?;
        let own = of_the_process(target, &windows);
        let may_belong =
            |order: Order, window: &Window| order == Order::InFront && !window.invisible;
        if !all && !own.iter().any(|(order, w, _)| may_belong(*order, w)) {
            return Ok(OwnWindows::default());
        }
        let root = match ax_window(target) {
            Ok(root) => Some(root),
            // An explanation is wanted most when something is not as it should be.
            Err(_) if all => None,
            Err(refusal) => return Err(refusal),
        };
        let shown: Vec<Shown> = ax_windows(target.pid)?
            .iter()
            .map(|w| shown(w, root.as_ref()))
            .collect();
        let middle = |window: &Window| {
            let bounds = window.bounds;
            let (x, y) = (bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
            let (Some(element), Some(root)) = (element_at(x, y), &root) else {
                return Middle::Elsewhere;
            };
            let focused = || {
                let window = application(target.pid).focused_window();
                window.is_ok_and(|focused| focused == *root)
            };
            match place_of(&element, root) {
                Belongs::Window => Middle::InTarget,
                Belongs::App if focused() => Middle::InAppOfFocusedTarget,
                Belongs::App | Belongs::Elsewhere => Middle::Elsewhere,
            }
        };
        let on_screen: Vec<Own> = own
            .into_iter()
            .filter(|(order, window, _)| all || may_belong(*order, window))
            .map(|(order, window, layer)| {
                let listed = listed_as(window, &shown);
                let look = listed.is_empty() && may_belong(order, window);
                Own {
                    layer,
                    is_menu: layer == MENU_LAYER,
                    order,
                    middle: look.then(|| middle(window)),
                    listed,
                    window: window.clone(),
                }
            })
            .collect();
        let not_on_screen = shown
            .into_iter()
            .filter(|s| {
                let here = |own: &Own| s.place.is_some_and(|p| same_place(p, own.window.bounds));
                !on_screen.iter().any(here)
            })
            .map(|s| (s.place, s.listed))
            .collect();
        Ok(OwnWindows {
            on_screen,
            not_on_screen,
        })
    }

    fn focus(&self, windows: &[Window]) -> Answer<Focus> {
        let app = focused_app()?;
        let pid = app.pid().map_err(|e| ax(&e))?;
        let window = app.focused_window().ok().and_then(|focused| {
            let _ = focused.set_messaging_timeout(TIMEOUT_SECONDS);
            let place = frame(&focused)?;
            let mut here: Vec<&Window> = windows
                .iter()
                .filter(|w| w.pid == pid && !w.invisible && same_place(w.bounds, place))
                .collect();
            if here.len() > 1 {
                let title = focused.title().map(|t| t.to_string()).unwrap_or_default();
                here.retain(|w| w.title == title);
            }
            match here.as_slice() {
                [only] => Some(only.id),
                _ => None,
            }
        });
        Ok(Focus { pid, window })
    }

    fn owner_at(&self, x: i32, y: i32) -> Option<i32> {
        let element = element_at(x, y)?;
        let _ = element.set_messaging_timeout(TIMEOUT_SECONDS);
        // A web page can be drawn by a process of its own. Its window is still the app's.
        let window = element.window().and_then(|window| window.pid());
        window.or_else(|_| element.pid()).ok()
    }

    fn cursor(&self) -> Option<(i32, i32)> {
        let cursor = self.runtime.block_on(self.backend.cursor_state()).ok()??;
        Some((cursor.x, cursor.y))
    }

    fn read(&mut self, window: &Window) -> Answer<A11ySnapshot> {
        self.known.remove(&window.id);
        let root = ax_window(window)?;
        let bounds = Rect {
            x: window.bounds.x,
            y: window.bounds.y,
            width: window.bounds.width.unsigned_abs(),
            height: window.bounds.height.unsigned_abs(),
        };
        let controls = new_native_a11y_cache();
        let tree = read_a11y_for_window(&controls, window.pid, &window.title, Some(bounds))
            .map_err(|e| failed("Reading the controls", &e))?;
        // axp-cu picks the window by title first. It must have picked this one.
        let some: Vec<AXUIElement> = controls
            .read()
            .map(|all| all.values().take(ASKED).cloned().collect())
            .unwrap_or_default();
        let right = some
            .iter()
            .any(|element| place_of(element, &root) == Belongs::Window);
        if !tree.nodes.is_empty() && !right {
            let message = "The controls read are not those of the window";
            return Err(Refusal::new(Code::Ambiguous, message));
        }
        let known = Known {
            controls,
            window: root,
        };
        self.known.insert(window.id, known);
        Ok(tree)
    }

    fn press(&mut self, window: u32, node: &str) -> Answer<()> {
        let known = self.still_there(window, node)?;
        self.runtime
            .block_on(a11y_invoke_native(&known.controls, node))
            .map_err(|e| failed("Pressing the control", &e))
    }

    fn set_text(&mut self, window: u32, node: &str, text: &str) -> Answer<()> {
        let known = self.still_there(window, node)?;
        self.runtime
            .block_on(a11y_set_value_native(&known.controls, node, text))
            .map_err(|e| failed("Filling the control", &e))
    }

    fn capture(&mut self, window: u32) -> Answer<RawFrame> {
        self.runtime
            .block_on(self.backend.capture_window_raw(&window.to_string()))
            .map_err(|e| failed("Capturing the window", &e))?
            .ok_or_else(|| Refusal::new(Code::Failed, "The window could not be captured"))
    }

    fn click(&mut self, x: i32, y: i32, button: ClickButton, double: bool) -> Answer<()> {
        self.runtime
            .block_on(self.backend.click(x, y, button, double))
            .map(drop)
            .map_err(|e| failed("Clicking", &e))
    }

    fn scroll(&mut self, x: i32, y: i32, clicks: i32) -> Answer<()> {
        self.runtime
            .block_on(self.backend.scroll(x, y, clicks))
            .map(drop)
            .map_err(|e| failed("Scrolling", &e))
    }

    fn type_text(&mut self, text: &str) -> Answer<()> {
        self.runtime
            .block_on(self.backend.type_text(text, false))
            .map(drop)
            .map_err(|e| failed("Typing", &e))
    }

    fn hotkey(&mut self, keys: &[String]) -> Answer<()> {
        self.runtime
            .block_on(self.backend.hotkey(keys))
            .map(drop)
            .map_err(|e| failed("Pressing the shortcut", &e))
    }

    fn release(&mut self) {
        if let Err(e) = self.runtime.block_on(self.backend.release_all_inputs()) {
            eprintln!("{}", failed("Letting go of the keys", &e).message);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    // Nothing here may read, capture or control the real desktop.

    #[test]
    fn the_same_window_in_both_lists_may_differ_by_rounding() {
        let place = |x, width| Bounds {
            x,
            y: 0,
            width,
            height: 10,
        };
        assert!(same_place(place(5, 100), place(6, 99)));
        assert!(!same_place(place(5, 100), place(7, 100)));
    }

    #[test]
    fn windows_in_one_place_are_told_apart_by_title_or_not_at_all() {
        let window = crate::demo::window(1, 1, [0, 0, 9, 9]);
        let shown = |title: &str, modal| Shown {
            place: Some(window.bounds),
            title: title.into(),
            listed: Listed {
                modal,
                ..Listed::default()
            },
        };
        let modal = |all: &[Shown]| -> Vec<bool> {
            let listed = listed_as(&window, all);
            listed.into_iter().map(|l| l.modal).collect()
        };
        let other = || shown("Other", false);
        assert_eq!(modal(&[other(), shown("Window 1", true)]), [true]);
        assert_eq!(modal(&[other(), shown("Another", true)]), [false, true]);
        assert_eq!(modal(&[other()]), [false]);
        let elsewhere = Shown {
            place: None,
            ..shown("Window 1", true)
        };
        assert!(modal(&[elsewhere]).is_empty());
    }

    #[test]
    fn a_process_is_told_apart_by_its_start() {
        let mac = Mac::new().unwrap();
        let own = i32::try_from(std::process::id()).unwrap();
        let started = mac.process_start(own);
        assert!(started.is_some());
        assert_eq!(started, mac.process_start(own));
        assert_eq!(mac.process_start(i32::MAX), None);
    }

    #[test]
    fn axp_cu_finds_no_program_to_fall_back_on() {
        const CHILD: &str = "NADI2_HELPER_TEST_CHILD";
        if std::env::var_os(CHILD).is_some() {
            forbid_other_programs();
            let found = std::process::Command::new("osascript")
                .stdin(std::process::Stdio::null())
                .output();
            let error = found.expect_err("osascript was found");
            assert_eq!(error.kind(), std::io::ErrorKind::NotFound);
            return;
        }
        // In a process of its own, since it changes what every thread here sees.
        let name = "macos::tests::axp_cu_finds_no_program_to_fall_back_on";
        let child = std::process::Command::new(std::env::current_exe().unwrap())
            .args(["--exact", name, "--test-threads=1"])
            .env(CHILD, "1")
            .output()
            .unwrap();
        let printed = String::from_utf8_lossy(&child.stdout);
        assert!(
            child.status.success() && printed.contains("1 passed"),
            "{printed}"
        );
    }
}
