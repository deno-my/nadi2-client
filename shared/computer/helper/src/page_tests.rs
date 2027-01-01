//! The made-up browser here has the shape of a Chromium one: a toolbar, and the page many groups deep.

use std::cell::{Cell, RefCell};
use std::collections::VecDeque;

use axp_cu::core::is_interactive_role;
use axp_cu::{A11yFilter, A11ySnapshot, compact_a11y_snapshot};

use super::*;

const WINDOW: Bounds = Bounds {
    x: 0,
    y: 0,
    width: 1000,
    height: 800,
};

#[derive(Clone)]
struct Item {
    role: &'static str,
    name: String,
    value: String,
    frame: [i32; 4],
    children: Vec<usize>,
}

/// A tree of things by number. The window is 0.
#[derive(Default)]
struct Tree {
    items: Vec<Item>,
    /// A clock that only its looks move on, by so much each. Without one it goes by the real clock.
    clock: Option<(Cell<Instant>, Duration)>,
    /// How many questions it answers before it gives its pages.
    bare_for: Cell<usize>,
    valued: RefCell<Vec<usize>>,
    looks: Cell<usize>,
}

impl Tree {
    fn add(&mut self, parent: usize, role: &'static str, name: &str, frame: [i32; 4]) -> usize {
        let at = self.items.len();
        let is_text = role == "AXStaticText";
        self.items.push(Item {
            role,
            name: if is_text { String::new() } else { name.into() },
            value: if is_text { name.into() } else { String::new() },
            frame,
            children: Vec::new(),
        });
        if at > 0 {
            self.items[parent].children.push(at);
        }
        at
    }

    fn deeper(&mut self, mut parent: usize, levels: usize) -> usize {
        for _ in 0..levels {
            let frame = self.items[parent].frame;
            parent = self.add(parent, "AXGroup", "", frame);
        }
        parent
    }

    /// A window with 12 toolbar buttons and a page 6 groups down. Gives the page.
    fn browser() -> (Self, usize) {
        let mut tree = Self::default();
        tree.add(0, "AXWindow", "Invoices", [0, 0, 1000, 800]);
        let bar = tree.add(0, "AXToolbar", "", [0, 0, 1000, 80]);
        for at in 0..12 {
            tree.add(bar, "AXButton", &format!("Tool {at}"), [at * 40, 0, 30, 30]);
        }
        let inside = tree.deeper(0, 6);
        let page = tree.add(inside, "AXWebArea", "Invoices", [0, 80, 1000, 720]);
        (tree, page)
    }

    /// 60 links, then a table of `rows` rows and its pager, `levels` groups down in the page.
    fn shop(rows: i32, levels: usize) -> Self {
        let (mut tree, page) = Self::browser();
        for at in 0..60 {
            let place = [at % 10 * 90, 90 + at / 10 * 20, 80, 15];
            tree.add(page, "AXLink", &format!("Menu link {at}"), place);
        }
        let main = tree.deeper(page, levels);
        let table = tree.add(main, "AXTable", "", [0, 220, 1000, rows * 30]);
        let mut cells = Vec::new();
        for at in 0..rows {
            let y = 220 + at * 30;
            let row = tree.add(table, "AXRow", "", [0, y, 1000, 30]);
            let cell = tree.add(row, "AXCell", "", [0, y, 200, 30]);
            let link = tree.add(cell, "AXLink", &format!("INV-{at}"), [5, y, 90, 20]);
            tree.add(link, "AXStaticText", &format!("INV-{at}"), [5, y, 90, 20]);
            cells.push(cell);
            let cell = tree.add(row, "AXCell", "", [200, y, 200, 30]);
            tree.add(
                cell,
                "AXStaticText",
                &format!("RM {at}.50"),
                [205, y, 90, 20],
            );
        }
        let column = tree.add(table, "AXColumn", "", [0, 220, 200, rows * 30]);
        tree.items[column].children = cells;
        let y = 230 + rows * 30;
        for (at, name) in ["Previous", "2", "Next"].into_iter().enumerate() {
            tree.add(main, "AXButton", name, [at as i32 * 100, y, 90, 25]);
        }
        tree
    }

    fn read(&self) -> Findings<usize> {
        self.read_with(&LIMITS)
    }

    fn read_with(&self, limits: &Limits) -> Findings<usize> {
        read(self, find(self, &0, limits, None), WINDOW, limits)
    }

    /// What axp-cu 0.20.0 reads of the same tree. It only takes real windows, so this repeats the loop of its
    /// `read_a11y_from_seeds`, with its own limits where it makes them public.
    fn as_axp_cu(&self, [depth, count, bytes]: [usize; 3]) -> A11ySnapshot {
        let mut queue = VecDeque::from([(0, 0)]);
        let (mut nodes, mut used, mut truncated) = (Vec::new(), 0, false);
        while let Some((at, level)) = queue.pop_front() {
            let item: &Item = &self.items[at];
            if level < depth {
                let children = item.children.iter().take(LIBRARY_CHILDREN);
                queue.extend(children.map(|child| (*child, level + 1)));
            }
            // Of what it finds of interest, these are the ones in this tree.
            let is_of_interest = is_interactive_role(item.role)
                || matches!(item.role, "AXStaticText" | "AXWindow" | "AXToolbar");
            if !is_of_interest || item.name.is_empty() && item.value.is_empty() {
                continue;
            }
            let size = item.role.len() + item.name.len() + item.value.len() + 48;
            if nodes.len() >= count || used + size > bytes {
                truncated = true;
                break;
            }
            used += size;
            let [x, y, w, h] = item.frame;
            nodes.push(A11yNode {
                role: item.role.into(),
                name: item.name.clone(),
                text: item.value.clone(),
                x,
                y,
                w,
                h,
                editable: false,
                focused: false,
            });
        }
        A11ySnapshot { nodes, truncated }
    }
}

impl Source for Tree {
    type Item = usize;

    fn look(&self, at: &usize) -> Result<Thing<usize>, Trouble> {
        if let Some((clock, each)) = &self.clock {
            clock.set(clock.get() + *each);
        }
        self.looks.set(self.looks.get() + 1);
        let item = &self.items[*at];
        let is_bare = item.role == PAGE && self.looks.get() <= self.bare_for.get();
        let [x, y, width, height] = item.frame;
        Ok(Thing {
            role: item.role.into(),
            secure: item.role == "AXSecureTextField",
            name: item.name.clone(),
            frame: Some(Bounds {
                x,
                y,
                width,
                height,
            }),
            focused: false,
            children: if is_bare {
                Vec::new()
            } else {
                item.children.clone()
            },
        })
    }

    fn value(&self, at: &usize) -> String {
        self.valued.borrow_mut().push(*at);
        self.items[*at].value.clone()
    }

    fn now(&self) -> Instant {
        match &self.clock {
            Some((clock, _)) => clock.get(),
            None => Instant::now(),
        }
    }
}

fn names(found: &Findings<usize>) -> Vec<&str> {
    found
        .controls
        .iter()
        .map(|(n, _)| n.name.as_str())
        .collect()
}

fn said(found: &Findings<usize>) -> Vec<&str> {
    found.texts.iter().map(|t| t.text.as_str()).collect()
}

/// With its result, and how long it took by the tree's clock.
fn timed(what: &str, tree: &Tree) -> (Findings<usize>, Duration) {
    let started = tree.now();
    let found = tree.read();
    let took = tree.now() - started;
    let (looks, controls) = (tree.looks.get(), found.controls.len());
    println!(
        "{what}: {took:?}, {looks} looks, {controls} controls, {} texts, left out {:?}",
        found.texts.len(),
        found.left_out
    );
    (found, took)
}

#[cfg(target_os = "macos")]
#[test]
fn axp_cu_is_full_after_the_first_links_and_would_miss_the_table_by_its_depth_too() {
    use axp_cu::macos::a11y_native::{MAX_A11Y_NODES, MAX_BYTES, MAX_DEPTH};
    assert_eq!(MAX_DEPTH, LIBRARY_DEPTH);
    let has = |tree: &A11ySnapshot, name: &str| tree.nodes.iter().any(|n| n.name == name);

    // Not deep at all: 6 groups to the page, and the table right in it.
    let shallow = Tree::shop(10, 0);
    let read = shallow.as_axp_cu([MAX_DEPTH, MAX_A11Y_NODES, MAX_BYTES]);
    println!(
        "axp-cu's limits: {} things of at most {MAX_A11Y_NODES}",
        read.nodes.len()
    );
    assert!(read.truncated && read.nodes.len() < 60);
    assert!(has(&read, "Tool 11") && has(&read, "Menu link 0"));
    assert!(!has(&read, "INV-0") && !has(&read, "Next"));
    // It is the size that stops it: the same tree is read whole without that limit.
    let read = shallow.as_axp_cu([MAX_DEPTH, usize::MAX, usize::MAX]);
    assert!(!read.truncated && has(&read, "INV-0") && has(&read, "Next"));

    // A deep one is also cut by the depth, and that is not said.
    let deep = Tree::shop(10, 20);
    let read = deep.as_axp_cu([MAX_DEPTH, usize::MAX, usize::MAX]);
    assert!(!read.truncated && has(&read, "Menu link 59") && !has(&read, "Next"));
}

#[test]
fn a_deep_page_gives_its_table_and_its_pager() {
    let tree = Tree::shop(10, 40);
    let (found, _) = timed("deep page", &tree);
    let names = names(&found);
    for name in [
        "Tool 0",
        "Tool 11",
        "Menu link 59",
        "INV-0",
        "INV-9",
        "Previous",
        "2",
        "Next",
    ] {
        assert_eq!(names.iter().filter(|n| **n == name).count(), 1, "{name}");
    }
    assert!(found.controls.iter().all(|(n, _)| is_control(&n.role)));
    // Once, though the column has the cells again.
    let rows: Vec<String> = (0..10).map(|at| format!("INV-{at} | RM {at}.50")).collect();
    assert_eq!(said(&found), rows);
    assert!(found.texts.iter().all(|text| text.row));
    assert_eq!(found.left_out, []);
}

#[test]
fn a_page_deeper_than_the_limit_says_so() {
    let found = Tree::shop(3, LIMITS.depth + 1).read();
    assert!(!names(&found).contains(&"Next"));
    assert_eq!(found.left_out, [LeftOut::Depth]);
}

#[test]
fn a_wide_page_is_read_past_128_children_and_from_the_screen_on() {
    let (mut tree, page) = Tree::browser();
    // Scrolled down: thing 150 is the first on the screen.
    for at in 0..270 {
        tree.add(
            page,
            "AXLink",
            &format!("Link {at}"),
            [0, 90 + (at - 150) * 30, 90, 20],
        );
    }
    let (found, _) = timed("wide page", &tree);
    let names = names(&found);
    assert_eq!(names.len(), 12 + 270);
    assert_eq!(names[12], "Link 150");
    let last_shown = names.iter().position(|n| *n == "Link 173").unwrap();
    let first_hidden = names.iter().position(|n| *n == "Link 149").unwrap();
    assert!(last_shown < first_hidden);
    assert_eq!(found.left_out, []);
}

#[test]
fn a_huge_page_gives_what_is_on_the_screen_first_and_says_that_it_was_cut() {
    let (mut tree, page) = Tree::browser();
    let table = tree.add(page, "AXTable", "", [0, 80, 1000, 600_000]);
    for at in 0..20_000 {
        let y = 90 + (at - 9_000) * 30;
        let row = tree.add(table, "AXRow", "", [0, y, 1000, 30]);
        tree.add(row, "AXButton", &format!("Open {at}"), [0, y, 90, 20]);
        tree.add(
            row,
            "AXStaticText",
            &format!("Customer {at}"),
            [200, y, 90, 20],
        );
    }
    tree.add(page, "AXButton", "Next", [0, 700, 90, 25]);
    let (found, took) = timed("huge page", &tree);
    let names = names(&found);
    assert_eq!(names[12], "Open 9000");
    assert!(
        names.contains(&"Next"),
        "it is on the screen, after the table"
    );
    assert_eq!(said(&found)[0], "Open 9000 | Customer 9000");
    assert_eq!(names.len(), LIMITS.page_controls + 12);
    assert!(found.left_out.contains(&LeftOut::Total));
    assert!(took < LIMITS.time + Duration::from_millis(300));
}

#[test]
fn a_slow_page_ends_in_time_with_what_is_on_the_screen() {
    let mut tree = Tree::shop(2_000, 5);
    let look = Duration::from_millis(4);
    tree.clock = Some((Cell::new(Instant::now()), look));
    let (found, took) = timed("slow page", &tree);
    assert!(found.left_out.contains(&LeftOut::Time));
    assert!(names(&found).contains(&"Tool 0") && names(&found).contains(&"INV-0"));
    assert!(took <= LIMITS.time + look, "{took:?}");
}

#[test]
fn much_text_leaves_the_controls_and_says_that_it_was_cut() {
    let (mut tree, page) = Tree::browser();
    for at in 0..40 {
        let text = format!("{at} {}", "word ".repeat(100));
        tree.add(page, "AXStaticText", &text, [0, 90, 500, 20 + at]);
    }
    tree.add(page, "AXButton", "Next", [0, 700, 90, 25]);
    let found = tree.read();
    assert!(names(&found).contains(&"Next"));
    let chars: usize = said(&found).iter().map(|t| t.len()).sum();
    assert!(chars > LIMITS.text / 2 && chars <= LIMITS.text);
    assert_eq!(found.left_out, [LeftOut::Text]);
}

#[test]
fn nothing_in_a_password_field_is_asked_for() {
    let (mut tree, page) = Tree::browser();
    let named = tree.add(page, "AXSecureTextField", "Password", [0, 90, 90, 20]);
    let bare = tree.add(page, "AXSecureTextField", "", [0, 120, 90, 20]);
    for field in [named, bare] {
        tree.items[field].value = "hunter2".into();
        tree.add(field, "AXStaticText", "hunter2", [0, 90, 90, 20]);
    }
    let found = tree.read();
    assert!(found.password);
    let field = found.controls.iter().find(|(n, _)| n.name == "Password");
    assert_eq!(field.map(|(n, _)| n.text.as_str()), Some(""));
    assert!(said(&found).is_empty());
    let asked = tree.valued.borrow();
    assert!(asked.iter().all(|at| *at < named), "{asked:?}");
    // Also one of the browser's own, such as in a sign-in bubble.
    let (mut tree, _) = Tree::browser();
    tree.add(0, "AXSecureTextField", "", [0, 0, 90, 20]);
    assert!(tree.read().password);
}

#[test]
fn a_button_without_a_name_is_told_of() {
    let (mut tree, page) = Tree::browser();
    tree.add(page, "AXButton", "", [0, 90, 20, 20]);
    let found = tree.read();
    assert_eq!(found.controls.len(), 12);
    assert_eq!(found.left_out, [LeftOut::Unnamed]);
}

#[test]
fn a_page_that_is_made_up_only_when_asked_for_is_waited_for() {
    let tree = Tree {
        bare_for: Cell::new(60),
        ..Tree::shop(3, 5)
    };
    assert!(!find(&tree, &0, &LIMITS, None).has_content());
    let around = find(&tree, &0, &LIMITS, Some(Duration::from_secs(5)));
    assert!(around.has_content() && around.left_out.is_empty());

    tree.bare_for.set(usize::MAX);
    let started = Instant::now();
    let around = find(&tree, &0, &LIMITS, Some(Duration::from_millis(120)));
    assert_eq!(around.left_out, [LeftOut::Page]);
    assert!(started.elapsed() < Duration::from_millis(600));
}

#[test]
fn a_window_without_a_page_is_left_to_axp_cu_and_what_that_misses_is_known() {
    let mut tree = Tree::default();
    let window = tree.add(0, "AXWindow", "Notes", [0, 0, 1000, 800]);
    tree.add(window, "AXButton", "Save", [0, 0, 90, 20]);
    let deep = tree.deeper(window, 14);
    let around = find(&tree, &0, &LIMITS, None);
    assert!(around.pages.is_empty() && around.library_misses.is_empty());
    assert!(tree.valued.borrow().is_empty());

    tree.add(deep, "AXButton", "Deep", [0, 0, 90, 20]);
    let list = tree.add(window, "AXList", "", [0, 0, 90, 800]);
    for at in 0..129 {
        tree.add(
            list,
            "AXButton",
            &format!("Item {at}"),
            [0, at * 20, 90, 20],
        );
    }
    let around = find(&tree, &0, &LIMITS, None);
    assert_eq!(around.library_misses, [LeftOut::Children, LeftOut::Depth]);
}

/// The handle that is pressed is looked up by an id the library makes, so both have to count alike.
#[cfg(target_os = "macos")]
#[test]
fn each_id_leads_to_the_control_it_was_given_for() {
    let (mut tree, page) = Tree::browser();
    // The same name in nearly the same place, which gives the same id before it is counted.
    for at in 0..6 {
        tree.add(page, "AXButton", "Next", [at, 700, 90, 25]);
    }
    let found = tree.read();
    let raw = A11ySnapshot {
        nodes: found.controls.iter().map(|(n, _)| n.clone()).collect(),
        truncated: false,
    };
    let given = compact_a11y_snapshot(&raw, A11yFilter::default());
    let kept = axp_cu::macos::a11y_native::build_node_ref_map(&found.controls);
    assert_eq!((given.nodes.len(), kept.len()), (18, 18));
    for node in given.nodes {
        let item = &tree.items[kept[&node.id]];
        assert_eq!((&node.name, node.bounds), (&item.name, item.frame));
    }
}
