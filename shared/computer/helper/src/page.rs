//! Reads a window that shows a web page: the browser's own controls and the page, each with room of its own.
//!
//! axp-cu reads a window level by level and stops at 120 things, about 3,800 bytes, 12 levels or 128 children
//! of one thing. A browser's toolbar and the first links of the page use that up. Windows without a page are
//! still read by axp-cu.
//!
//! What is on the screen is read first. Nothing here is particular to one system: see `Source`.

use std::collections::{HashSet, VecDeque};
use std::rc::Rc;
use std::time::{Duration, Instant};

use axp_cu::A11yNode;
use axp_cu::core::is_interactive_role;

use crate::area::common;
use crate::desktop::{Bounds, LeftOut, Text};

/// What axp-cu looks at, to tell when it passed something over without saying so.
const LIBRARY_DEPTH: usize = 12;
const LIBRARY_CHILDREN: usize = 128;

/// As axp-cu cuts them.
const NAME_CHARS: usize = 80;
/// So many children in a row that are not on the screen, and the rest of them wait.
const PATIENCE: usize = 32;

const LOOK_AGAIN: Duration = Duration::from_millis(50);

const PAGE: &str = "AXWebArea";

#[derive(Debug, Clone, Copy)]
pub struct Limits {
    /// For the whole window.
    pub time: Duration,
    /// How deep the page may be in the window, and other things in the page.
    pub depth: usize,
    /// How many things are looked at in the window around the page, and in the page.
    pub looks: usize,
    pub browser_controls: usize,
    pub page_controls: usize,
    /// Of all texts together, and of one.
    pub text: usize,
    pub one_text: usize,
}

/// The app takes at most 400 rows of controls. Both depths together stay below that of the check that a
/// control is still in its window.
pub const LIMITS: Limits = Limits {
    time: Duration::from_millis(1_000),
    depth: 120,
    looks: 6_000,
    browser_controls: 120,
    page_controls: 280,
    text: 12_000,
    one_text: 1_000,
};

/// One thing of a window, without its value.
#[derive(Debug, Clone)]
pub struct Thing<I> {
    pub role: String,
    /// A password field, or one whose app does not say. Neither its value nor what is in it is asked for.
    pub secure: bool,
    pub name: String,
    pub frame: Option<Bounds>,
    pub focused: bool,
    pub children: Vec<I>,
}

/// Why a thing could not be looked at.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Trouble {
    /// It went away meanwhile.
    Gone,
    /// The app did not answer in time.
    Slow,
}

pub trait Source {
    type Item: Clone;

    fn look(&self, item: &Self::Item) -> Result<Thing<Self::Item>, Trouble>;

    /// Never called for a thing that is `secure`.
    fn value(&self, item: &Self::Item) -> String;

    /// The clock the time limits go by. A test has one of its own.
    fn now(&self) -> Instant {
        Instant::now()
    }
}

/// A window around its web pages.
pub struct Around<I> {
    /// When the reading of the window has to be done.
    until: Instant,
    pub pages: Vec<(I, Thing<I>)>,
    others: Vec<(I, Thing<I>)>,
    /// What was not looked at here.
    pub left_out: Vec<LeftOut>,
    /// Controls that axp-cu passes over without a word.
    pub library_misses: Vec<LeftOut>,
}

impl<I> Around<I> {
    pub fn has_content(&self) -> bool {
        self.pages.iter().any(|(_, page)| !page.children.is_empty())
    }
}

/// What was read, with each control's own handle.
pub struct Findings<I> {
    pub controls: Vec<(A11yNode, I)>,
    pub texts: Vec<Text>,
    pub left_out: Vec<LeftOut>,
    /// Whether there is a password field, also one that is not among the controls.
    pub password: bool,
}

fn add(to: &mut Vec<LeftOut>, what: LeftOut) {
    if !to.contains(&what) {
        to.push(what);
    }
}

/// Looks for the web pages of a window, level by level, and does not go into them.
pub fn around<S: Source>(source: &S, root: S::Item, limits: &Limits) -> Around<S::Item> {
    let started = source.now();
    // The rest is for the page.
    let until = started + limits.time / 2;
    let mut found = Around {
        until: started + limits.time,
        pages: Vec::new(),
        others: Vec::new(),
        left_out: Vec::new(),
        library_misses: Vec::new(),
    };
    let mut queue = VecDeque::from([(root, 0, None)]);
    let mut looks = 0;
    while let Some((item, depth, missed)) = queue.pop_front() {
        if source.now() >= until {
            add(&mut found.left_out, LeftOut::Time);
            break;
        }
        if looks >= limits.looks {
            add(&mut found.left_out, LeftOut::Total);
            break;
        }
        looks += 1;
        let mut thing = match source.look(&item) {
            Ok(thing) => thing,
            Err(Trouble::Gone) => continue,
            Err(Trouble::Slow) => {
                add(&mut found.left_out, LeftOut::Time);
                continue;
            }
        };
        if thing.role == PAGE {
            found.pages.push((item, thing));
            continue;
        }
        if let Some(missed) = missed
            && is_interactive_role(&thing.role)
            && !thing.name.is_empty()
        {
            add(&mut found.library_misses, missed);
        }
        let children = std::mem::take(&mut thing.children);
        if thing.secure {
            // Nothing of what is in it is wanted.
        } else if depth >= limits.depth && !children.is_empty() {
            add(&mut found.left_out, LeftOut::Depth);
        } else {
            for (at, child) in children.into_iter().enumerate() {
                let missed = missed.or(if depth >= LIBRARY_DEPTH {
                    Some(LeftOut::Depth)
                } else if at >= LIBRARY_CHILDREN {
                    Some(LeftOut::Children)
                } else {
                    None
                });
                queue.push_back((child, depth + 1, missed));
            }
        }
        found.others.push((item, thing));
    }
    found
}

/// Like `around`, for half of the time. A browser may make up its page only once it is asked for it, so there
/// that is waited for, for as long as `wait`.
pub fn find<S: Source>(
    source: &S,
    root: &S::Item,
    limits: &Limits,
    wait: Option<Duration>,
) -> Around<S::Item> {
    let started = Instant::now();
    loop {
        let mut found = around(source, root.clone(), limits);
        let Some(wait) = wait else {
            return found;
        };
        if found.has_content() {
            return found;
        }
        if started.elapsed() >= wait {
            add(&mut found.left_out, LeftOut::Page);
            return found;
        }
        std::thread::sleep(LOOK_AGAIN);
    }
}

/// Reads the browser's own controls and then its pages. `window` is where the window is.
pub fn read<S: Source>(
    source: &S,
    around: Around<S::Item>,
    window: Bounds,
    limits: &Limits,
) -> Findings<S::Item> {
    let until = around.until;
    let mut reader = Reader {
        source,
        limits,
        until,
        controls: Vec::new(),
        most: limits.browser_controls,
        known: HashSet::new(),
        texts: Vec::new(),
        chars: 0,
        looks: 0,
        password: around.others.iter().any(|(_, thing)| thing.secure),
        left_out: around.left_out,
    };
    // The browser's controls may not take the time of the page.
    let now = source.now();
    let half = now + until.saturating_duration_since(now) / 2;
    for (item, thing) in around.others {
        if !is_interactive_role(&thing.role) && !thing.secure {
            continue;
        }
        if source.now() >= half {
            add(&mut reader.left_out, LeftOut::Time);
            break;
        }
        reader.control(&item, &thing);
    }
    // An app without a name for its own button is not what is asked about.
    reader.left_out.retain(|what| *what != LeftOut::Unnamed);
    reader.most = reader.controls.len() + limits.page_controls;
    for (item, thing) in around.pages {
        let view = thing.frame.and_then(|frame| common(frame, window));
        reader.page(item, thing, view.unwrap_or(window));
    }
    reader.findings()
}

/// Rows and cells hold what is to be read, and nothing happens when one is pressed.
fn is_control(role: &str) -> bool {
    is_interactive_role(role) && !matches!(role, "AXRow" | "AXCell" | "AXListItem")
}

fn clipped(text: &str, most: usize) -> String {
    text.trim().chars().take(most).collect()
}

/// Where in the page something is, for what is said of it.
#[derive(Clone, Default)]
struct Inside {
    depth: usize,
    /// The table row, by its place in `Reader::texts`.
    row: Option<usize>,
    /// What the control around it is called.
    control: Option<Rc<str>>,
}

enum Step<I> {
    One(I, Thing<I>, Inside),
    /// The children of one thing from a place on, and how many in a row were not on the screen.
    Children(Rc<Vec<I>>, usize, usize, Inside),
}

/// A text, or a table row in pieces.
struct Words {
    pieces: Vec<String>,
    row: bool,
    /// Whether there is more in it than the names of controls.
    says_more: bool,
}

struct Reader<'a, S: Source> {
    source: &'a S,
    limits: &'a Limits,
    until: Instant,
    controls: Vec<(A11yNode, S::Item)>,
    most: usize,
    /// A table gives its cells twice: in rows and in columns.
    known: HashSet<(String, String, [i32; 4])>,
    texts: Vec<Words>,
    chars: usize,
    looks: usize,
    password: bool,
    left_out: Vec<LeftOut>,
}

impl<S: Source> Reader<'_, S> {
    fn page(&mut self, item: S::Item, thing: Thing<S::Item>, view: Bounds) {
        let mut now = vec![Step::One(item, thing, Inside::default())];
        // What is not on the screen, for when all that is on it was read.
        let mut later = VecDeque::new();
        let mut is_later = false;
        loop {
            let step = match now.pop() {
                Some(step) => step,
                None => match later.pop_front() {
                    Some(step) => {
                        is_later = true;
                        step
                    }
                    None => return,
                },
            };
            match step {
                Step::One(item, thing, inside) => {
                    self.one(item, thing, inside, view, &mut now, &mut later)
                }
                Step::Children(all, at, passed, inside) => {
                    if passed >= PATIENCE && !is_later {
                        later.push_back(Step::Children(all, at, 0, inside));
                        continue;
                    }
                    let Some(child) = all.get(at).cloned() else {
                        continue;
                    };
                    if !self.may_look() {
                        return;
                    }
                    let thing = self.look(&child);
                    let is_away = thing.as_ref().is_some_and(|t| is_away(t, view));
                    let passed = if is_away { passed + 1 } else { 0 };
                    now.push(Step::Children(all, at + 1, passed, inside.clone()));
                    let Some(thing) = thing else {
                        continue;
                    };
                    let one = Step::One(child, thing, inside);
                    if is_away && !is_later {
                        later.push_back(one);
                    } else {
                        now.push(one);
                    }
                }
            }
        }
    }

    /// Whether there is time and room to look at one more thing.
    fn may_look(&mut self) -> bool {
        let why = if self.source.now() >= self.until {
            LeftOut::Time
        } else if self.looks >= self.limits.looks
            || self.controls.len() >= self.most && self.chars >= self.limits.text
        {
            LeftOut::Total
        } else {
            return true;
        };
        add(&mut self.left_out, why);
        false
    }

    fn look(&mut self, item: &S::Item) -> Option<Thing<S::Item>> {
        self.looks += 1;
        let thing = self.source.look(item);
        if thing.as_ref().is_err_and(|e| *e == Trouble::Slow) {
            add(&mut self.left_out, LeftOut::Time);
        }
        thing.ok()
    }

    fn one(
        &mut self,
        item: S::Item,
        mut thing: Thing<S::Item>,
        mut inside: Inside,
        view: Bounds,
        now: &mut Vec<Step<S::Item>>,
        later: &mut VecDeque<Step<S::Item>>,
    ) {
        let children = std::mem::take(&mut thing.children);
        // Its columns have the cells of its rows once more.
        if thing.role == "AXColumn" {
            return;
        }
        if thing.secure {
            self.control(&item, &thing);
            return;
        }
        if thing.role == "AXRow" {
            inside.row = Some(self.texts.len());
            self.texts.push(Words {
                pieces: Vec::new(),
                row: true,
                says_more: false,
            });
        }
        if is_control(&thing.role) {
            let name = self.control(&item, &thing);
            if !name.is_empty() {
                if inside.row.is_some() {
                    self.say(&name, &inside, false);
                }
                inside.control = Some(name.into());
            }
        } else if thing.role == "AXStaticText" || children.is_empty() {
            self.words(&item, &thing, &inside);
            return;
        }
        if children.is_empty() {
            return;
        }
        if inside.depth >= self.limits.depth {
            add(&mut self.left_out, LeftOut::Depth);
            return;
        }
        inside.depth += 1;
        let children = Rc::new(children);
        let start = self.first_shown(&children, view);
        if start > 0 {
            let before = children[..start].to_vec();
            later.push_back(Step::Children(Rc::new(before), 0, 0, inside.clone()));
        }
        now.push(Step::Children(children, start, 0, inside));
    }

    /// Where in a long list the screen begins. Its things are taken to be below each other. When they are not,
    /// those before are still read, only later.
    fn first_shown(&mut self, all: &[S::Item], view: Bounds) -> usize {
        if all.len() <= LIBRARY_CHILDREN {
            return 0;
        }
        let (mut from, mut to) = (0, all.len());
        while from < to {
            if !self.may_look() {
                return 0;
            }
            let middle = from + (to - from) / 2;
            let Some(frame) = self.look(&all[middle]).and_then(|t| t.frame) else {
                return 0;
            };
            if frame.y.saturating_add(frame.height) <= view.y {
                from = middle + 1;
            } else {
                to = middle;
            }
        }
        // A list that ends above the screen has nothing on it.
        if from == all.len() { 0 } else { from }
    }

    /// Keeps a control, and gives what it is called.
    fn control(&mut self, item: &S::Item, thing: &Thing<S::Item>) -> String {
        self.password |= thing.secure;
        let name = clipped(&thing.name, NAME_CHARS);
        let Some(frame) = thing.frame.filter(|f| f.width > 0 && f.height > 0) else {
            return name;
        };
        if self.controls.len() >= self.most {
            add(&mut self.left_out, LeftOut::Total);
            return name;
        }
        let text = if thing.secure {
            String::new()
        } else {
            clipped(&self.source.value(item), NAME_CHARS)
        };
        if name.is_empty() && text.is_empty() {
            add(&mut self.left_out, LeftOut::Unnamed);
            return name;
        }
        let place = frame.as_array();
        if !self.known.insert((thing.role.clone(), name.clone(), place)) {
            return name;
        }
        let editable = matches!(
            thing.role.as_str(),
            "AXTextField" | "AXTextArea" | "AXComboBox" | "AXSearchField"
        );
        let node = A11yNode {
            role: thing.role.clone(),
            text: if text == name { String::new() } else { text },
            name: name.clone(),
            x: frame.x,
            y: frame.y,
            w: frame.width,
            h: frame.height,
            editable,
            focused: thing.focused,
        };
        self.controls.push((node, item.clone()));
        name
    }

    fn words(&mut self, item: &S::Item, thing: &Thing<S::Item>, inside: &Inside) {
        let Some(frame) = thing.frame.filter(|f| f.width > 0 && f.height > 0) else {
            return;
        };
        if self.chars >= self.limits.text {
            add(&mut self.left_out, LeftOut::Text);
            return;
        }
        let value = self.source.value(item);
        let whole = if value.trim().is_empty() {
            thing.name.trim()
        } else {
            value.trim()
        };
        // The control's own row says it already.
        let is_said = |name: &Rc<str>| name.contains(whole);
        if whole.is_empty() || inside.control.as_ref().is_some_and(is_said) {
            return;
        }
        let text = clipped(whole, self.limits.one_text);
        if text.len() < whole.len() {
            add(&mut self.left_out, LeftOut::Text);
        }
        if self
            .known
            .insert((String::new(), text.clone(), frame.as_array()))
        {
            self.say(&text, inside, true);
        }
    }

    fn say(&mut self, text: &str, inside: &Inside, says_more: bool) {
        self.chars += text.chars().count();
        if self.chars > self.limits.text {
            add(&mut self.left_out, LeftOut::Text);
            return;
        }
        if let Some(row) = inside.row.and_then(|row| self.texts.get_mut(row)) {
            row.pieces.push(text.into());
            row.says_more |= says_more;
        } else {
            self.texts.push(Words {
                pieces: vec![text.into()],
                row: false,
                says_more,
            });
        }
    }

    fn findings(self) -> Findings<S::Item> {
        let texts = self.texts.into_iter().filter(|words| words.says_more);
        Findings {
            controls: self.controls,
            texts: texts
                .map(|words| Text {
                    text: words.pieces.join(" | "),
                    row: words.row,
                })
                .collect(),
            left_out: self.left_out,
            password: self.password,
        }
    }
}

/// Whether it has a place, and that is not on the screen. A thing without a size can hold some that have one.
fn is_away<I>(thing: &Thing<I>, view: Bounds) -> bool {
    thing
        .frame
        .is_some_and(|f| f.width > 0 && f.height > 0 && common(f, view).is_none())
}

#[cfg(test)]
#[path = "page_tests.rs"]
mod tests;
