//! The Mac. Reading, pressing, capturing and input are axp-cu's, unchanged. The window checks are ours,
//! because axp-cu's own answers are up to 300 ms old, leave out windows without a name, or say only which
//! app is in front. They are made with the same system calls and crates that axp-cu uses.

use std::cell::RefCell;
use std::collections::HashMap;
use std::ffi::{CStr, c_char, c_void};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::channel;
use std::time::{Duration, Instant};

use accessibility_ng::{AXAttribute, AXUIElement, AXUIElementActions, AXUIElementAttributes};
use accessibility_sys_ng::{
    AXError, AXUIElementCopyElementAtPosition, AXUIElementRef, kAXErrorAttributeUnsupported,
    kAXErrorNoValue, kAXErrorSuccess,
};
use axp_cu::macos::MacOsBackend;
use axp_cu::macos::a11y_native::{
    NativeA11yCache, a11y_invoke_native, a11y_set_value_native, new_native_a11y_cache,
    read_a11y_for_window,
};
use axp_cu::{
    A11ySnapshot, ClickButton, InputInjector, PixelFormat, RawFrame, Rect, ScreenCapture,
};
use core_foundation::array::CFArray;
use core_foundation::base::{CFType, TCFType};
use core_foundation::boolean::CFBoolean;
use core_foundation::dictionary::{CFDictionary, CFDictionaryRef};
use core_foundation::number::CFNumber;
use core_foundation::runloop::{CFRunLoop, kCFRunLoopDefaultMode};
use core_foundation::string::{
    CFMutableStringRef, CFString, CFStringCreateMutableCopy, CFStringNormalize,
    kCFStringNormalizationFormC,
};
use core_foundation_09::base::{CFType as CFType09, TCFType as _};
use core_foundation_09::boolean::CFBoolean as CFBoolean09;
use core_foundation_09::string::CFString as CFString09;
use core_foundation_09::url::CFURL as CFURL09;
use core_graphics::access::ScreenCaptureAccess;
use core_graphics::event::{
    CGEvent, CGEventTap, CGEventTapLocation, CGEventTapOptions, CGEventTapPlacement, CGEventType,
    EventField,
};
use core_graphics::geometry::{CGPoint as CGPlace, CGRect, CGSize as CGExtent};
use core_graphics::image::CGImage;
use core_graphics::window::{
    CGWindowListOption, copy_window_info, create_image_from_array, kCGNullWindowID,
    kCGWindowImageBestResolution, kCGWindowListExcludeDesktopElements,
    kCGWindowListOptionOnScreenOnly,
};
use core_graphics_types_01::geometry::{CGPoint, CGSize};
use sysinfo::{Pid, ProcessRefreshKind, ProcessesToUpdate, System, UpdateKind};
use tokio::runtime::Runtime;

use crate::area::common;
use crate::belonging::{
    self, Fit, Listed, Middle, Order, Own, OwnWindows, Shown, fit, not_on_screen, of_the_process,
};
use crate::desktop::{Answer, Bounds, Desktop, Field, Focus, Height, Permissions, Window, failed};
use crate::person::{Noticed, Person, Tell};
use crate::point::{Described, Element, Found, MAX_ELEMENTS, Page, is_secure};
use crate::protocol::{Code, Refusal};

/// `kCGPopUpMenuWindowLevel`.
const MENU_LAYER: i32 = 101;
/// `kCGFloatingWindowLevel` and `kCGCursorWindowLevel`.
const FLOATING_LAYER: i32 = 3;
const POINTER_LAYER: i32 = 2_147_483_630;
/// `kCGDesktopIconWindowLevel`. The wallpaper is just below it.
const DESKTOP_LAYER: i32 = -2_147_483_603;
const TIMEOUT_SECONDS: f32 = 1.0;
/// Pointing follows the mouse, so it gives up early: on one question, and on all of them.
const POINT_TIMEOUT_SECONDS: f32 = 0.25;
const POINT_TIME: Duration = Duration::from_millis(500);
/// A web page can be much deeper than an app's own window.
const POINT_DEPTH: usize = 256;
const MAX_DEPTH: usize = 64;
/// How long the thread that notices the person may go on after it is told to end.
const LISTEN: Duration = Duration::from_millis(250);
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

/// The thing at a place and its parents, found but not read.
struct Pointed {
    chain: Vec<AXUIElement>,
    page: Option<AXUIElement>,
    started: Instant,
}

pub struct Mac {
    backend: MacOsBackend,
    runtime: Runtime,
    known: HashMap<u32, Known>,
    own_app: i32,
    pointed: Option<Pointed>,
    /// Ends the thread that notices the person.
    watching: Option<Arc<AtomicBool>>,
}

impl Drop for Mac {
    fn drop(&mut self) {
        self.unwatch();
    }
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
            own_app: std::os::unix::process::parent_id() as i32,
            pointed: None,
            watching: None,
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
fn ax_window(window: &Window, own: &[&Window]) -> Answer<AXUIElement> {
    let mut all = ax_windows(window.pid)?;
    let shown: Vec<Shown> = all.iter().map(placed).collect();
    match fit(window, own, &shown) {
        Fit::Same(at) if at.len() > 1 => Err(Refusal::new(
            Code::Ambiguous,
            "Two windows of the app are in the same place and cannot be told apart",
        )),
        Fit::Same(at) => Ok(all.swap_remove(at[0])),
        Fit::Margin(i) => Ok(all.swap_remove(i)),
        Fit::Nothing | Fit::Unclear(_) => Err(Refusal::new(
            Code::Ambiguous,
            "Accessibility does not show one window of the app at that place",
        )),
    }
}

/// The name axp-cu looks for when it picks the window to read. An alert has no title but is called "alert".
fn name_for_reading(window: &AXUIElement) -> String {
    [window.title(), window.description(), window.label_value()]
        .into_iter()
        .flatten()
        .map(|name| name.to_string().trim().to_string())
        .find(|name| !name.is_empty())
        .unwrap_or_default()
}

fn focused_app() -> Answer<AXUIElement> {
    let system = AXUIElement::system_wide();
    let _ = system.set_messaging_timeout(TIMEOUT_SECONDS);
    let app = system.focused_application().map_err(|e| ax(&e))?;
    let _ = app.set_messaging_timeout(TIMEOUT_SECONDS);
    Ok(app)
}

fn element_at(x: i32, y: i32) -> Option<AXUIElement> {
    let system = AXUIElement::system_wide();
    let _ = system.set_messaging_timeout(TIMEOUT_SECONDS);
    element_in(&system, x, y).ok().flatten()
}

/// What an app shows at a place, whatever other apps have over it. With the system-wide element, what
/// anything shows there.
#[allow(unsafe_code)]
fn element_in(app: &AXUIElement, x: i32, y: i32) -> Result<Option<AXUIElement>, AXError> {
    let mut found: AXUIElementRef = std::ptr::null_mut();
    // SAFETY: `app` lives through the call, and `found` is only used when the call says it was set.
    // The caller owns what a function with Copy in its name returns.
    unsafe {
        let error = AXUIElementCopyElementAtPosition(
            app.as_concrete_TypeRef(),
            x as f32,
            y as f32,
            &mut found,
        );
        if error == kAXErrorNoValue || (error == kAXErrorSuccess && found.is_null()) {
            return Ok(None);
        }
        if error != kAXErrorSuccess {
            return Err(error);
        }
        Ok(Some(AXUIElement::wrap_under_create_rule(found)))
    }
}

/// An app that is asked while the mouse moves.
fn pointed_app(pid: i32) -> AXUIElement {
    let app = AXUIElement::application(pid);
    let _ = app.set_messaging_timeout(POINT_TIMEOUT_SECONDS);
    app
}

fn unclear() -> Refusal {
    let message = "It cannot be told which window that place is in";
    Refusal::new(Code::Ambiguous, message)
}

fn in_time(started: Instant) -> Answer<()> {
    if started.elapsed() < POINT_TIME {
        return Ok(());
    }
    let message = "The app took too long to say what is there";
    Err(Refusal::new(Code::Failed, message))
}

/// A text attribute, or nothing when it is not there or is not text.
fn text_of(element: &AXUIElement, attribute: &str) -> String {
    let attribute = AXAttribute::<CFType09>::new(&CFString09::new(attribute));
    let value = element.attribute(&attribute).ok();
    let text = value.and_then(|value| value.downcast::<CFString09>());
    text.map(|text| text.to_string()).unwrap_or_default()
}

/// Not a failure: the element has no such thing.
fn is_nothing(error: &accessibility_ng::Error) -> bool {
    let none = [kAXErrorNoValue, kAXErrorAttributeUnsupported];
    matches!(error, accessibility_ng::Error::Ax(e) if none.contains(e))
}

/// Whether it is a password field. An app that does not say so is not read.
fn secure(element: &AXUIElement, role: &str) -> Answer<bool> {
    match element.subrole() {
        Ok(subrole) => Ok(is_secure(role, &subrole.to_string())),
        Err(e) if is_nothing(&e) => Ok(is_secure(role, "")),
        Err(e) => Err(ax(&e)),
    }
}

fn described(element: &AXUIElement) -> Element {
    let role = role(element);
    let mut described = Element::new(&role, frame(element));
    // The page's title is given on its own, and its value can be the whole page.
    if role != "AXWebArea" {
        let title = text_of(element, "AXTitle");
        described.name = if title.is_empty() {
            text_of(element, "AXDescription")
        } else {
            title
        };
        described.value = text_of(element, "AXValue");
        described.description = text_of(element, "AXHelp");
    }
    described
}

fn page(area: &AXUIElement) -> Page {
    let url = area
        .attribute(&AXAttribute::<CFType09>::new(&CFString09::new("AXURL")))
        .ok()
        .and_then(|url| url.downcast::<CFURL09>());
    Page {
        title: text_of(area, "AXTitle"),
        url: url
            .map(|url| url.get_string().to_string())
            .unwrap_or_default(),
    }
}

/// The composed form (NFC), so that a title can be compared with words.
#[allow(unsafe_code)]
fn composed(text: &str) -> String {
    let text = CFString::new(text);
    // SAFETY: `text` lives through the call, and the caller owns the copy, which is freed with `copy`.
    unsafe {
        let copy: CFMutableStringRef =
            CFStringCreateMutableCopy(std::ptr::null(), 0, text.as_concrete_TypeRef());
        if copy.is_null() {
            return text.to_string();
        }
        CFStringNormalize(copy, kCFStringNormalizationFormC);
        CFString::wrap_under_create_rule(copy.cast_const().cast()).to_string()
    }
}

#[link(name = "CoreGraphics", kind = "framework")]
#[allow(unsafe_code)]
unsafe extern "C" {
    fn CGSessionCopyCurrentDictionary() -> CFDictionaryRef;
    fn CGPreflightListenEventAccess() -> bool;
    fn CGEventSourceSecondsSinceLastEventType(state: i32, kind: u32) -> f64;
}

/// `kCGEventSourceStateHIDSystemState`: what came from the keyboard itself.
const HARDWARE: i32 = 1;

/// What the system says of the person's session: who it is and whether the screen is locked. It has text
/// keys.
#[allow(unsafe_code)]
fn login_session() -> Option<Info> {
    // SAFETY: the caller owns what a function with Copy in its name returns.
    unsafe {
        let session = CGSessionCopyCurrentDictionary();
        (!session.is_null()).then(|| TCFType::wrap_under_create_rule(session))
    }
}

/// Whether it is a press of a button or a key, and neither movement nor scrolling.
fn is_press(kind: CGEventType) -> bool {
    matches!(
        kind,
        CGEventType::LeftMouseDown
            | CGEventType::RightMouseDown
            | CGEventType::OtherMouseDown
            | CGEventType::KeyDown
            | CGEventType::FlagsChanged
    )
}

/// Tells of each thing the person does until `end`, on a thread of its own. It only listens: it changes no
/// event, and never asks which key it was.
fn listen(tell: &Tell, end: &AtomicBool, started: impl FnOnce(bool)) {
    let own = i64::from(std::process::id());
    let noticed = RefCell::new(Noticed::default());
    let see = |kind: CGEventType, event: &CGEvent| {
        let field = |field| event.get_integer_value_field(field);
        let now = Instant::now();
        let mut noticed = noticed.borrow_mut();
        let by = field(EventField::EVENT_SOURCE_UNIX_PROCESS_ID);
        let person = match kind {
            // The system says when it stopped listening. It is turned on again below.
            CGEventType::TapDisabledByTimeout | CGEventType::TapDisabledByUserInput => None,
            _ if by == own => None,
            CGEventType::KeyDown | CGEventType::FlagsChanged => noticed.saw(Person::Key, now),
            CGEventType::ScrollWheel => noticed.saw(Person::Scroll, now),
            CGEventType::LeftMouseDown
            | CGEventType::RightMouseDown
            | CGEventType::OtherMouseDown => noticed.saw(Person::Click, now),
            _ => {
                let across = field(EventField::MOUSE_EVENT_DELTA_X) as f64;
                let down = field(EventField::MOUSE_EVENT_DELTA_Y) as f64;
                noticed.moved((across, down), now)
            }
        };
        if let Some(person) = person {
            tell(person);
        }
        if by != own
            && is_press(kind)
            && let Some(press) = noticed.saw(Person::Press(by), now)
        {
            tell(press);
        }
    };
    let tap = CGEventTap::new(
        CGEventTapLocation::Session,
        CGEventTapPlacement::TailAppendEventTap,
        CGEventTapOptions::ListenOnly,
        vec![
            CGEventType::MouseMoved,
            CGEventType::LeftMouseDragged,
            CGEventType::RightMouseDragged,
            CGEventType::OtherMouseDragged,
            CGEventType::LeftMouseDown,
            CGEventType::RightMouseDown,
            CGEventType::OtherMouseDown,
            CGEventType::ScrollWheel,
            CGEventType::KeyDown,
            CGEventType::FlagsChanged,
        ],
        |_, kind, event| {
            see(kind, event);
            None
        },
    );
    let source = tap
        .as_ref()
        .ok()
        .and_then(|tap| tap.mach_port.create_runloop_source(0).ok());
    let (Ok(tap), Some(source)) = (&tap, source) else {
        return started(false);
    };
    #[allow(unsafe_code)]
    // SAFETY: a constant of the system's.
    let mode = unsafe { kCFRunLoopDefaultMode };
    CFRunLoop::get_current().add_source(&source, mode);
    tap.enable();
    started(true);
    while !end.load(Ordering::SeqCst) {
        CFRunLoop::run_in_mode(mode, LISTEN, false);
        tap.enable();
    }
}

#[link(name = "objc")]
#[link(name = "AppKit", kind = "framework")]
#[allow(unsafe_code)]
unsafe extern "C" {
    fn objc_getClass(name: *const c_char) -> *mut c_void;
    fn sel_registerName(name: *const c_char) -> *mut c_void;
    fn objc_msgSend();
    fn objc_autoreleasePoolPush() -> *mut c_void;
    fn objc_autoreleasePoolPop(pool: *mut c_void);
}

/// `[[NSRunningApplication runningApplicationWithProcessIdentifier:pid] bundleIdentifier]`. The Mac's own
/// record of the app: nothing is read from the app's folder, which can be on another disk.
#[allow(unsafe_code)]
fn bundle_id(pid: i32) -> Option<String> {
    type OfPid = unsafe extern "C" fn(*mut c_void, *mut c_void, i32) -> *mut c_void;
    type Plain = unsafe extern "C" fn(*mut c_void, *mut c_void) -> *mut c_void;
    // SAFETY: each message has the arguments and the result its method is declared with, and may be sent to
    // nil. The text is copied before the pool frees the objects.
    unsafe {
        let class = objc_getClass(c"NSRunningApplication".as_ptr());
        if class.is_null() {
            return None;
        }
        let of_pid: OfPid = std::mem::transmute(objc_msgSend as unsafe extern "C" fn());
        let plain: Plain = std::mem::transmute(objc_msgSend as unsafe extern "C" fn());
        let name = |name: &CStr| sel_registerName(name.as_ptr());
        let pool = objc_autoreleasePoolPush();
        let app = of_pid(
            class,
            name(c"runningApplicationWithProcessIdentifier:"),
            pid,
        );
        let id = plain(app, name(c"bundleIdentifier"));
        let id = (!id.is_null())
            .then(|| CFString::wrap_under_get_rule(id.cast_const().cast()).to_string());
        objc_autoreleasePoolPop(pool);
        id
    }
}

/// Only what `fit` needs.
fn placed(window: &AXUIElement) -> Shown {
    Shown {
        place: frame(window),
        title: window.title().map(|t| t.to_string()).unwrap_or_default(),
        listed: Listed::default(),
    }
}

fn shown(window: &AXUIElement, target: Option<&AXUIElement>) -> Shown {
    let modal = window
        .attribute(&AXAttribute::new(&CFString09::new("AXModal")))
        .ok()
        .and_then(|v| v.downcast::<CFBoolean09>())
        .is_some_and(bool::from);
    Shown {
        listed: Listed {
            role: role(window),
            subrole: window.subrole().map(|s| s.to_string()).unwrap_or_default(),
            modal,
            is_target: target == Some(window),
        },
        ..placed(window)
    }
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
        title: composed(&text(info, "kCGWindowName")),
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
        height: match layer {
            POINTER_LAYER if app == "Window Server" => Height::Pointer,
            _ if layer > FLOATING_LAYER => Height::Above,
            _ => Height::Ordinary,
        },
        app,
    };
    Some((window, layer))
}

fn on_screen(which: CGWindowListOption) -> Answer<Vec<(Window, i32)>> {
    listed_by_system(kCGWindowListOptionOnScreenOnly | which)
}

/// One question to the window server, so that all windows are of the same moment.
#[allow(unsafe_code)]
fn listed_by_system(which: CGWindowListOption) -> Answer<Vec<(Window, i32)>> {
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

fn windows_and_layers() -> Answer<Vec<(Window, i32)>> {
    on_screen(kCGWindowListExcludeDesktopElements)
}

/// Every pixel of a picture the system made, or nothing when it is of a kind the system does not make.
fn pixels(image: &CGImage) -> Option<RawFrame> {
    let row = image.width() * 4;
    let whole = image.bytes_per_row();
    if image.bits_per_pixel() != 32 || row == 0 || whole < row {
        return None;
    }
    // A row can be longer than its pixels.
    let data = image.data();
    let rows = data.bytes().chunks(whole).take(image.height());
    let rows = rows
        .map(|line| line.get(..row))
        .collect::<Option<Vec<_>>>()?;
    Some(RawFrame {
        width: u32::try_from(image.width()).ok()?,
        height: u32::try_from(image.height()).ok()?,
        format: PixelFormat::Bgra8,
        bytes: rows.concat(),
        display: None,
    })
}

fn of_process<'a>(pid: i32, windows: impl IntoIterator<Item = &'a Window>) -> Vec<&'a Window> {
    windows.into_iter().filter(|w| w.pid == pid).collect()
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
        let own_windows: Vec<&Window> = own.iter().map(|(_, window, _)| *window).collect();
        let root = match ax_window(target, &own_windows) {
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
                let is_menu = layer == MENU_LAYER;
                Own::new(
                    (order, window, layer),
                    is_menu,
                    &own_windows,
                    &shown,
                    || middle(window),
                )
            })
            .collect();
        Ok(OwnWindows {
            on_screen,
            not_on_screen: not_on_screen(&own_windows, shown),
        })
    }

    fn frame(&self, window: &Window) -> Answer<Bounds> {
        let windows = windows_and_layers()?;
        let own = of_process(window.pid, windows.iter().map(|(w, _)| w));
        let shown: Vec<Shown> = ax_windows(window.pid)?.iter().map(placed).collect();
        belonging::frame(window, &own, &shown)
    }

    fn focus(&self, windows: &[Window]) -> Answer<Focus> {
        let app = focused_app()?;
        let pid = app.pid().map_err(|e| ax(&e))?;
        let window = app.focused_window().ok().and_then(|focused| {
            let _ = focused.set_messaging_timeout(TIMEOUT_SECONDS);
            let own = of_process(pid, windows);
            // One that is not listed, such as a sheet, is looked for by its own place.
            let mut all = ax_windows(pid).ok()?;
            let at = all.iter().position(|w| *w == focused).unwrap_or_else(|| {
                all.push(focused);
                all.len() - 1
            });
            let shown: Vec<Shown> = all.iter().map(placed).collect();
            belonging::window_of(at, &own, &shown)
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

    #[allow(unsafe_code)]
    fn since_key(&self) -> Option<Duration> {
        // SAFETY: it takes two numbers, needs no permission and only answers.
        let seconds = unsafe {
            CGEventSourceSecondsSinceLastEventType(HARDWARE, CGEventType::KeyDown as u32)
        };
        Duration::try_from_secs_f64(seconds).ok()
    }

    fn read(&mut self, window: &Window) -> Answer<A11ySnapshot> {
        self.known.remove(&window.id);
        let windows = windows_and_layers()?;
        let own = of_process(window.pid, windows.iter().map(|(w, _)| w));
        let root = ax_window(window, &own)?;
        // By Accessibility's own frame and name. A larger one would overlap the window behind an alert more
        // than the alert, and axp-cu would read that window.
        let place = frame(&root).unwrap_or(window.bounds);
        let bounds = Rect {
            x: place.x,
            y: place.y,
            width: place.width.unsigned_abs(),
            height: place.height.unsigned_abs(),
        };
        let name = name_for_reading(&root);
        let controls = new_native_a11y_cache();
        let tree = read_a11y_for_window(&controls, window.pid, &name, Some(bounds))
            .map_err(|e| failed("Reading the controls", &e))?;
        // axp-cu picks the window by name first. It must have picked this one.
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

    fn own_app(&self) -> i32 {
        self.own_app
    }

    fn locked(&self) -> bool {
        let Some(session) = login_session() else {
            return true;
        };
        let says = |key: &str| {
            let value = session.find(CFString::new(key))?;
            let yes = value.downcast::<CFBoolean>().map(bool::from);
            yes.or_else(|| Some(value.downcast::<CFNumber>()?.to_i64()? != 0))
        };
        says("CGSSessionScreenIsLocked") == Some(true)
            || says("kCGSSessionOnConsoleKey") == Some(false)
    }

    fn names(&self, pid: i32) -> Vec<String> {
        let mut names: Vec<String> = bundle_id(pid).into_iter().collect();
        let Some(pid) = u32::try_from(pid).ok().map(Pid::from_u32) else {
            return names;
        };
        let Ok(mut system) = System::new() else {
            return names;
        };
        system.refresh_processes_specifics(
            ProcessesToUpdate::Some(&[pid]),
            false,
            ProcessRefreshKind::nothing().with_exe(UpdateKind::Always),
        );
        if let Some(program) = system.process(pid).and_then(|process| process.exe()) {
            // Its own name, and the apps it is inside of.
            let parts = program.iter().filter_map(|part| part.to_str()).rev();
            let apps = parts.clone().skip(1).filter_map(|p| p.strip_suffix(".app"));
            names.extend(parts.take(1).chain(apps).map(String::from));
        }
        names
    }

    fn covers(&self, window: &Window, x: i32, y: i32) -> bool {
        match element_in(&pointed_app(window.pid), x, y) {
            Ok(None) => false,
            Ok(Some(element)) => {
                let _ = element.set_messaging_timeout(POINT_TIMEOUT_SECONDS);
                match frame(&element) {
                    Some(frame) => frame.contains(x, y),
                    None => role(&element) != "AXApplication",
                }
            }
            Err(_) => true,
        }
    }

    fn find(&mut self, window: &Window, x: i32, y: i32) -> Answer<Option<Found>> {
        self.pointed = None;
        let started = Instant::now();
        let Ok(Some(mut at)) = element_in(&pointed_app(window.pid), x, y) else {
            return Ok(None);
        };
        let mut pointed = Pointed {
            chain: Vec::new(),
            page: None,
            started,
        };
        let mut is_secure = false;
        // Up to the window, also past the parents that are given: all of them can be a password field.
        let root = loop {
            in_time(started)?;
            let _ = at.set_messaging_timeout(POINT_TIMEOUT_SECONDS);
            let role = at.role().map_err(|e| ax(&e))?.to_string();
            if role == "AXWindow" {
                break at;
            }
            if role == "AXApplication" || pointed.chain.len() >= POINT_DEPTH {
                return Err(unclear());
            }
            is_secure |= secure(&at, &role)?;
            if role == "AXWebArea" && pointed.page.is_none() {
                pointed.page = Some(at.clone());
            }
            let parent = at.parent().map_err(|e| ax(&e))?;
            pointed.chain.push(at);
            at = parent;
        };
        // The app answers for all of its windows, so it has to be this one.
        let windows = windows_and_layers()?;
        let own = of_process(window.pid, windows.iter().map(|(w, _)| w));
        let listed = ax_windows(window.pid)?;
        let shown: Vec<Shown> = listed.iter().map(placed).collect();
        let is_root = |i: &usize| listed[*i] == root;
        let right = match fit(window, &own, &shown) {
            Fit::Same(at) => at.iter().any(is_root),
            Fit::Margin(i) => is_root(&i),
            // A sheet or a popover, which Accessibility has inside the window it belongs to.
            Fit::Nothing => listed.contains(&root),
            Fit::Unclear(_) => false,
        };
        if !right {
            return Err(unclear());
        }
        let page = pointed.page.is_some();
        self.pointed = Some(pointed);
        Ok(Some(Found {
            title: composed(&text_of(&root, "AXTitle")),
            secure: is_secure,
            page,
        }))
    }

    fn describe(&mut self) -> Answer<Described> {
        let Some(pointed) = self.pointed.take() else {
            return Err(Refusal::new(Code::Failed, "Nothing was found to describe"));
        };
        let mut elements = Vec::new();
        for element in pointed.chain.iter().take(MAX_ELEMENTS) {
            in_time(pointed.started)?;
            elements.push(described(element));
        }
        let page = pointed.page.as_ref().map(page);
        Ok(Described { elements, page })
    }

    fn page(&mut self) -> Option<Page> {
        self.pointed.as_ref()?.page.as_ref().map(page)
    }

    /// Only what is not in the area is passed over. An answer that is missing counts as not known.
    fn has_password_field(&self, pid: i32, area: Bounds, until: Instant) -> Answer<bool> {
        let mut rest = match pointed_app(pid).windows() {
            Ok(windows) => windows.iter().map(|w| (*w).clone()).collect(),
            Err(e) if is_nothing(&e) => Vec::new(),
            Err(e) => return Err(ax(&e)),
        };
        while let Some(element) = rest.pop() {
            if Instant::now() > until {
                let message = "The app took too long to say what is in that area";
                return Err(Refusal::new(Code::Failed, message));
            }
            let _ = element.set_messaging_timeout(POINT_TIMEOUT_SECONDS);
            if frame(&element).is_some_and(|frame| common(frame, area).is_none()) {
                continue;
            }
            let role = element.role().map_err(|e| ax(&e))?.to_string();
            if secure(&element, &role)? {
                return Ok(true);
            }
            match element.children() {
                Ok(children) => rest.extend(children.iter().map(|child| (*child).clone())),
                Err(e) if is_nothing(&e) => {}
                Err(e) => return Err(ax(&e)),
            }
        }
        Ok(false)
    }

    /// From the list of windows and not from the screen: what came up meanwhile is not in it.
    fn capture_area(&mut self, area: Bounds, windows: &[u32]) -> Answer<RawFrame> {
        let desktop = on_screen(0)?
            .into_iter()
            .filter(|(_, layer)| *layer <= DESKTOP_LAYER)
            .map(|(window, _)| window.id);
        // The list holds the numbers themselves where others hold an address.
        let ids: Vec<*const c_void> = windows
            .iter()
            .copied()
            .chain(desktop)
            .map(|id| id as usize as *const c_void)
            .collect();
        let place = CGPlace::new(f64::from(area.x), f64::from(area.y));
        let extent = CGExtent::new(f64::from(area.width), f64::from(area.height));
        create_image_from_array(
            CGRect::new(&place, &extent),
            CFArray::from_copyable(&ids),
            kCGWindowImageBestResolution,
        )
        .and_then(|image| pixels(&image))
        .ok_or_else(|| Refusal::new(Code::Failed, "The area could not be captured"))
    }

    fn front(&self) -> Answer<i32> {
        focused_app()?.pid().map_err(|e| ax(&e))
    }

    fn bring_to_front(&mut self, pid: i32) -> Answer<()> {
        let done = application(pid).set_frontmost(true);
        done.map_err(|e| failed("Bringing the app to the front", &e))
    }

    fn title(&self, window: &Window) -> Answer<String> {
        let windows = windows_and_layers()?;
        let mut own = of_process(window.pid, windows.iter().map(|(w, _)| w));
        if own.iter().all(|w| w.id != window.id) {
            own.push(window);
        }
        Ok(composed(&text_of(&ax_window(window, &own)?, "AXTitle")))
    }

    fn field(&self, pid: i32) -> Answer<Field> {
        let field = application(pid).focused_uielement().map_err(|e| ax(&e))?;
        let _ = field.set_messaging_timeout(TIMEOUT_SECONDS);
        let role = field.role().map_err(|e| ax(&e))?.to_string();
        // A browser may not say which field of a page has the keyboard. The system knows which app has it
        // hidden from others, as is done for a password.
        let hides_keys = login_session()
            .and_then(|session| number(&session, "kCGSSessionSecureInputPID"))
            .is_some_and(|by| by as i32 == pid);
        Ok(Field {
            secure: hides_keys || secure(&field, &role)?,
            bounds: frame(&field),
        })
    }

    fn is_password(&self, window: u32, node: &str) -> Answer<bool> {
        let gone = || Refusal::new(Code::Stale, "The control is not there any more");
        let known = self.known.get(&window).ok_or_else(gone)?;
        let controls = known.controls.read().map_err(|_| gone())?;
        let element = controls.get(node).ok_or_else(gone)?;
        let role = element.role().map_err(|e| ax(&e))?.to_string();
        secure(element, &role)
    }

    fn hidden_window(&self, id: u32) -> Answer<Option<Window>> {
        let all = listed_by_system(kCGWindowListExcludeDesktopElements)?;
        Ok(all.into_iter().map(|(w, _)| w).find(|w| w.id == id))
    }

    fn raise(&mut self, window: &Window) -> Answer<()> {
        let windows = windows_and_layers()?;
        let mut own = of_process(window.pid, windows.iter().map(|(w, _)| w));
        let is_hidden = own.iter().all(|w| w.id != window.id);
        if is_hidden {
            own.push(window);
        }
        // An app keeps some of its closed windows. Accessibility does not list those.
        let element = ax_window(window, &own)?;
        let app = application(window.pid);
        if is_hidden {
            let no = CFBoolean09::false_value().as_CFType();
            let hidden = AXAttribute::<CFType09>::new(&CFString09::new("AXHidden"));
            let minimized = AXAttribute::<CFType09>::new(&CFString09::new("AXMinimized"));
            let _ = app.set_attribute(&hidden, no.clone());
            let _ = element.set_attribute(&minimized, no);
        }
        let raising = |e| failed("Bringing the window to the front", &e);
        element.raise().map_err(raising)?;
        // The app may have another main window. Whether this one has the keyboard is looked at afterwards.
        let _ = element.set_main(true);
        app.set_frontmost(true).map_err(raising)
    }

    /// Asks for nothing: where the system would have to ask the person, it is a refusal.
    #[allow(unsafe_code)]
    fn watch(&mut self, tell: Tell) -> Answer<()> {
        self.unwatch();
        // SAFETY: it takes nothing and only answers.
        if !unsafe { CGPreflightListenEventAccess() } {
            let message = "The system does not let this app notice the mouse and keyboard";
            return Err(Refusal::new(Code::NoPermission, message));
        }
        let end = Arc::new(AtomicBool::new(false));
        let (says, began) = channel();
        let ends = Arc::clone(&end);
        std::thread::spawn(move || {
            listen(&tell, &ends, |well| {
                let _ = says.send(well);
            });
        });
        if began.recv() != Ok(true) {
            let message = "The mouse and keyboard could not be watched";
            return Err(Refusal::new(Code::Failed, message));
        }
        self.watching = Some(end);
        Ok(())
    }

    fn unwatch(&mut self) {
        if let Some(end) = self.watching.take() {
            end.store(true, Ordering::SeqCst);
        }
    }

    fn release(&mut self) {
        if let Err(e) = self.runtime.block_on(self.backend.release_all_inputs()) {
            eprintln!("{}", failed("Letting go of the keys", &e).message);
        }
    }
}

#[cfg(test)]
mod tests {
    use std::sync::Arc;

    use core_graphics::base::{kCGBitmapByteOrder32Little, kCGImageAlphaNoneSkipFirst};
    use core_graphics::color_space::CGColorSpace;
    use core_graphics::data_provider::CGDataProvider;

    use super::*;

    // Nothing here may read, capture or control the real desktop.

    #[test]
    fn moving_and_scrolling_are_no_press() {
        use core_graphics::event::CGEventType as Kind;
        for kind in [Kind::LeftMouseDown, Kind::OtherMouseDown, Kind::KeyDown] {
            assert!(super::is_press(kind));
        }
        for kind in [Kind::MouseMoved, Kind::LeftMouseDragged, Kind::ScrollWheel] {
            assert!(!super::is_press(kind));
        }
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
    fn an_app_is_known_by_its_program_too() {
        let mac = Mac::new().unwrap();
        let own = i32::try_from(std::process::id()).unwrap();
        let program = std::env::current_exe().unwrap();
        let program = program.file_name().unwrap().to_str().unwrap();
        assert_eq!(mac.names(own), [program]);
        assert_eq!(mac.names(i32::MAX), Vec::<String>::new());
    }

    /// The Mac's own apps are only known by their bundle id. The Dock runs wherever someone is signed in.
    #[test]
    fn an_app_is_known_by_its_bundle_id() {
        let mut system = System::new().unwrap();
        system.refresh_processes_specifics(
            ProcessesToUpdate::All,
            false,
            ProcessRefreshKind::nothing(),
        );
        let dock = system.processes_by_exact_name("Dock".as_ref()).next();
        let Some(dock) = dock.map(|process| process.pid().as_u32()) else {
            return;
        };
        let names = Mac::new().unwrap().names(i32::try_from(dock).unwrap());
        assert_eq!(names, ["com.apple.dock", "Dock", "Dock"]);
    }

    #[test]
    fn a_title_in_pieces_is_put_together_before_it_is_judged() {
        let title = "Banque \u{2014} Navigation prive\u{301}e";
        assert!(!crate::point::is_private_title(title));
        assert!(crate::point::is_private_title(&composed(title)));
    }

    #[test]
    fn a_picture_with_longer_rows_loses_only_what_is_after_them() {
        let image = CGImage::new(
            2,
            2,
            8,
            32,
            12,
            &CGColorSpace::create_device_rgb(),
            kCGImageAlphaNoneSkipFirst | kCGBitmapByteOrder32Little,
            &CGDataProvider::from_buffer(Arc::new((0..24).collect::<Vec<u8>>())),
            false,
            0,
        );
        let frame = pixels(&image).unwrap();
        assert_eq!((frame.width, frame.height), (2, 2));
        assert_eq!(frame.format, PixelFormat::Bgra8);
        let wanted = [0, 1, 2, 3, 4, 5, 6, 7, 12, 13, 14, 15, 16, 17, 18, 19];
        assert_eq!(frame.bytes, wanted);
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
