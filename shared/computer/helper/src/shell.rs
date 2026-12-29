//! Commands that would destroy the computer, refused when they are typed into a terminal window. The rules are
//! the server's own for the commands it always blocks, so a change there belongs here too. Only what is typed
//! through this helper is known, so this is a net and no promise.

const RM_TARGETS: [&str; 22] = [
    "/",
    "/*",
    "/.",
    "/..",
    "~",
    "~/",
    "~/*",
    "$HOME",
    "$HOME/*",
    "${HOME}",
    "${HOME}/*",
    ".",
    "..",
    "/etc",
    "/usr",
    "/var",
    "/bin",
    "/sbin",
    "/boot",
    "/System",
    "/Users",
    "/home",
];
const DISKS: [&str; 8] = ["disk", "rdisk", "sd", "nvme", "hd", "vd", "xvd", "mmcblk"];
const SHELLS: [&str; 6] = ["sh", "bash", "zsh", "dash", "ash", "ksh"];
/// Programs that only start another one, with their flags that take a value.
const WRAPPERS: [(&str, &[&str]); 12] = [
    ("env", &["-u", "--unset", "-C", "--chdir", "-P"]),
    (
        "sudo",
        &["-u", "-g", "-h", "-p", "-r", "-t", "-C", "-D", "-R", "-T"],
    ),
    ("doas", &["-u", "-C"]),
    ("command", &[]),
    ("builtin", &[]),
    ("exec", &["-a"]),
    ("nohup", &[]),
    ("nice", &["-n", "--adjustment"]),
    ("time", &[]),
    ("timeout", &["-k", "-s", "--kill-after", "--signal"]),
    (
        "stdbuf",
        &["-i", "-o", "-e", "--input", "--output", "--error"],
    ),
    ("setsid", &[]),
];
/// How deep a command inside a command is followed.
const DEPTH: usize = 2;
const WRAPPED: usize = 8;

/// Terminals, by a part of the name.
const TERMINALS: [&str; 11] = [
    "com.apple.terminal",
    "iterm2",
    "dev.warp",
    "alacritty",
    "net.kovidgoyal.kitty",
    "wezterm",
    "ghostty",
    "co.zeit.hyper",
    "org.tabby",
    "raphaelamorim.rio",
    "com.termius",
];

/// `names` as for `point::is_private_app`.
pub fn is_terminal(names: &[String]) -> bool {
    names.iter().any(|name| {
        let name = name.to_lowercase();
        TERMINALS.iter().any(|part| name.contains(part))
    })
}

/// Whether a shell that is given this text would destroy the computer. What stands in a heredoc is read as
/// commands too.
pub fn is_blocked(text: &str) -> bool {
    blocked_at(text, 0)
}

fn blocked_at(text: &str, depth: usize) -> bool {
    has_fork_bomb(text)
        || writes_to_disk(text)
        || commands(text).iter().any(|c| blocks(c, depth))
        || depth < DEPTH
            && substitutions(text)
                .iter()
                .any(|inner| blocked_at(inner, depth + 1))
}

fn blocks(words: &[String], depth: usize) -> bool {
    let words = unwrapped(words);
    let Some((program, args)) = words.split_first() else {
        return false;
    };
    let program = program_name(program);
    let has = |wanted: &[&str]| args.iter().any(|arg| wanted.contains(&arg.as_str()));
    let over_root = || args.iter().any(|arg| is_root(arg));
    if depth < DEPTH {
        let is_shell = SHELLS.contains(&program.as_str());
        let script = if program == "eval" {
            Some(args.join(" "))
        } else {
            let at = args.iter().position(|arg| is_shell && runs_script(arg));
            at.and_then(|at| args.get(at + 1).cloned())
        };
        if script.is_some_and(|script| blocked_at(&script, depth + 1)) {
            return true;
        }
    }
    match program.as_str() {
        "shutdown" | "reboot" | "halt" | "poweroff" | "mkfs" => true,
        "dd" => args.iter().any(|arg| {
            let to = arg.get(..3).filter(|of| of.eq_ignore_ascii_case("of="));
            to.is_some() && is_disk(&arg[3..])
        }),
        "chmod" => has(&["-R", "--recursive"]) && has(&["777", "0777", "a+rwx"]) && over_root(),
        "find" => has(&["-delete"]) && over_root() || depth < DEPTH && find_runs(args, depth),
        "rm" => removes_too_much(args),
        other => other.starts_with("mkfs."),
    }
}

/// `-c`, also with other flags before it, as in `-lc`.
fn runs_script(arg: &str) -> bool {
    arg.strip_prefix('-')
        .and_then(|flags| flags.strip_suffix('c'))
        .is_some_and(|flags| flags.chars().all(|c| c.is_ascii_alphabetic()))
}

fn removes_too_much(args: &[String]) -> bool {
    let (mut all_inside, mut flags_ended) = (false, false);
    let mut targets = Vec::new();
    for arg in args {
        if !flags_ended && arg.starts_with('-') && arg.len() > 1 {
            match arg.as_str() {
                "--" => flags_ended = true,
                "--no-preserve-root" => return true,
                "--recursive" => all_inside = true,
                long if long.starts_with("--") => {}
                short => all_inside |= short.contains(['r', 'R']),
            }
        } else {
            targets.push(arg);
        }
    }
    all_inside
        && targets.into_iter().any(|target| {
            let known = |path: &str| RM_TARGETS.contains(&path);
            let plain = target.trim_end_matches('/');
            is_root(target)
                || known(target)
                || known(if plain.is_empty() { "/" } else { plain })
                || absolute(target).is_some_and(|path| known(&path))
        })
}

/// What `find` runs on what it finds, with the place it searches for `{}`.
fn find_runs(args: &[String], depth: usize) -> bool {
    let ends_places = |arg: &String| arg == "(" || arg == "!" || arg.starts_with('-');
    let first = args.iter().position(ends_places).unwrap_or(args.len());
    let (places, tests) = args.split_at(first);
    let over_root = places.iter().any(|place| is_root(place));
    let mut at = 0;
    while at < tests.len() {
        let flag = tests[at].to_lowercase();
        if !["-exec", "-execdir", "-ok", "-okdir"].contains(&flag.as_str()) {
            at += 1;
            continue;
        }
        let end = tests[at + 1..]
            .iter()
            .position(|word| word == ";" || word == "+")
            .map_or(tests.len(), |end| at + 1 + end);
        let place = if over_root {
            "/"
        } else if leaves_out_the_place(&tests[..at]) {
            "{}"
        } else {
            places.first().map_or(".", String::as_str)
        };
        let inner: Vec<String> = tests[at + 1..end]
            .iter()
            .map(|word| if word == "{}" { place } else { word }.to_string())
            .collect();
        let program = unwrapped(&inner).first().map(|word| program_name(word));
        let dangerous = program.is_some_and(|program| program == "rm" || program == "chmod");
        if over_root && dangerous || blocks(&inner, depth + 1) {
            return true;
        }
        at = end;
    }
    false
}

/// Whether these tests of `find` pass over the place it starts from.
fn leaves_out_the_place(tests: &[String]) -> bool {
    tests.windows(2).any(|pair| {
        let value = pair[1].to_lowercase();
        match pair[0].to_lowercase().as_str() {
            "-type" => ["f", "l", "p", "s"].contains(&value.as_str()),
            "-mindepth" => value.parse::<f64>().is_ok_and(|depth| depth >= 1.0),
            _ => false,
        }
    })
}

fn program_name(word: &str) -> String {
    word.rsplit('/').next().unwrap_or(word).to_lowercase()
}

/// `NAME=value` before a command.
fn is_assignment(word: &str) -> bool {
    let Some((name, _)) = word.split_once('=') else {
        return false;
    };
    !name.is_empty()
        && !name.starts_with(|c: char| c.is_ascii_digit())
        && name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_')
}

fn without_assignments(words: &[String]) -> Vec<String> {
    let rest = words.iter().skip_while(|word| is_assignment(word));
    rest.cloned().collect()
}

/// The command without `sudo`, `env` and the like in front of it.
fn unwrapped(words: &[String]) -> Vec<String> {
    let mut words = without_assignments(words);
    for _ in 0..WRAPPED {
        let Some((program, args)) = words.split_first() else {
            break;
        };
        let program = program_name(program);
        let Some((_, with_value)) = WRAPPERS.iter().find(|(name, _)| *name == program) else {
            break;
        };
        let takes_assignments = ["env", "sudo", "doas"].contains(&program.as_str());
        let mut at = 0;
        let mut split = None;
        while let Some(arg) = args.get(at) {
            if arg == "--" {
                at += 1;
                break;
            }
            if program == "env" && (arg == "-S" || arg == "--split-string") {
                if let Some(text) = args.get(at + 1) {
                    let mut inner = commands(text).into_iter().next().unwrap_or_default();
                    inner.extend_from_slice(&args[at + 2..]);
                    split = Some(inner);
                    break;
                }
                at += 2;
            } else if with_value.contains(&arg.as_str()) {
                at += 2;
            } else if arg.starts_with('-') && arg.len() > 1
                || takes_assignments && is_assignment(arg)
            {
                at += 1;
            } else {
                break;
            }
        }
        // `timeout` has the time before the command.
        let at = if program == "timeout" { at + 1 } else { at };
        words = split.unwrap_or_else(|| without_assignments(args.get(at..).unwrap_or_default()));
    }
    words
}

/// A path without `.`, `..` and doubled strokes.
fn absolute(path: &str) -> Option<String> {
    path.strip_prefix('/')?;
    let mut parts = Vec::new();
    for part in path.split('/') {
        match part {
            "" | "." => {}
            ".." => drop(parts.pop()),
            part => parts.push(part),
        }
    }
    Some(format!("/{}", parts.join("/")))
}

fn is_root(path: &str) -> bool {
    let folder = path.strip_suffix("/*").map(|folder| format!("{folder}/"));
    [Some(path.to_string()), folder]
        .into_iter()
        .flatten()
        .any(|path| absolute(&path).is_some_and(|path| path == "/"))
}

fn is_disk(path: &str) -> bool {
    let path = path.to_ascii_lowercase();
    path.strip_prefix("/dev/")
        .is_some_and(|device| DISKS.iter().any(|disk| device.starts_with(disk)))
}

fn writes_to_disk(text: &str) -> bool {
    text.match_indices('>')
        .any(|(at, _)| is_disk(text[at + 1..].trim_start()))
}

/// `f(){ f|f& };f`: a function that starts itself twice.
fn has_fork_bomb(text: &str) -> bool {
    text.match_indices('(').any(|(open, _)| {
        let body = text[open + 1..]
            .trim_start()
            .strip_prefix(')')
            .and_then(|rest| rest.trim_start().strip_prefix('{'))
            .and_then(|rest| rest.split_once('}'));
        let Some((body, _)) = body else {
            return false;
        };
        let before = text[..open].trim_end();
        let part = |c: char| c.is_ascii_alphanumeric() || c == '_' || c == ':';
        let name = &before[before.trim_end_matches(part).len()..];
        let starts = |side: &str| side.split([' ', ';', '&']).any(|word| word == name);
        let both = body
            .split_once('|')
            .is_some_and(|(a, b)| starts(a.trim()) && starts(b.trim()));
        !name.is_empty() && body.contains('&') && both
    })
}

/// The words of each command, without quotes, comments and redirections.
fn commands(text: &str) -> Vec<Vec<String>> {
    let text: Vec<char> = text.chars().collect();
    let next = |at: usize| text.get(at + 1).copied();
    let mut all = Vec::new();
    let mut words: Vec<String> = Vec::new();
    let mut word = String::new();
    // Also with nothing in it yet, as after `''`.
    let mut in_word = false;
    let mut quote = None;
    let mut at = 0;
    while let Some(&c) = text.get(at) {
        let mut ends_word = false;
        let mut ends_command = false;
        match (quote, c) {
            (Some(Quote::Single), '\'')
            | (Some(Quote::Ansi), '\'')
            | (Some(Quote::Double), '"') => {
                quote = None;
            }
            (Some(Quote::Double | Quote::Ansi) | None, '\\') if next(at).is_some() => {
                at += 1;
                // A line that goes on.
                if quote.is_some() || text[at] != '\n' {
                    word.push(text[at]);
                    in_word = true;
                }
            }
            (Some(_), c) => word.push(c),
            (None, '$') if matches!(next(at), Some('\'' | '"')) => {
                at += 1;
                in_word = true;
                quote = Some(if text[at] == '"' {
                    Quote::Double
                } else {
                    Quote::Ansi
                });
            }
            (None, '\'' | '"') => {
                in_word = true;
                quote = Some(if c == '"' {
                    Quote::Double
                } else {
                    Quote::Single
                });
            }
            (None, '#') if !in_word => {
                while next(at).is_some_and(|c| c != '\n') {
                    at += 1;
                }
                ends_command = true;
            }
            (None, '(' | ')' | '\n' | ';' | '|') => ends_command = true,
            (None, '{' | '}') => {
                let alone = !in_word
                    && (c == '}' || next(at).is_none_or(|c| c.is_whitespace() || c == ';'));
                if alone {
                    ends_command = true;
                } else {
                    word.push(c);
                    in_word = true;
                }
            }
            (None, '&') if next(at) == Some('>') => ends_word = true,
            (None, '&') => ends_command = true,
            (None, '>' | '<') => {
                // `2>` is a number of a file and no word.
                if word.chars().all(|c| c.is_ascii_digit()) {
                    word.clear();
                }
                while matches!(next(at), Some('>' | '<' | '&' | '|')) {
                    at += 1;
                }
                ends_word = true;
            }
            (None, c) if c.is_whitespace() => ends_word = true,
            (None, c) => {
                word.push(c);
                in_word = true;
            }
        }
        if ends_word || ends_command {
            if !word.is_empty() {
                words.push(std::mem::take(&mut word));
            }
            in_word = false;
        }
        if ends_command && !words.is_empty() {
            all.push(std::mem::take(&mut words));
        }
        at += 1;
    }
    if !word.is_empty() {
        words.push(word);
    }
    if !words.is_empty() {
        all.push(words);
    }
    all
}

#[derive(Clone, Copy)]
enum Quote {
    Single,
    Double,
    /// `$'…'`, where a stroke takes the next character as it is.
    Ansi,
}

/// The commands in `$(…)` and in backticks, also inside double quotes.
fn substitutions(text: &str) -> Vec<String> {
    let text: Vec<char> = text.chars().collect();
    let mut found = Vec::new();
    let (mut single, mut double, mut word_starts) = (false, false, true);
    let mut at = 0;
    while let Some(&c) = text.get(at) {
        let was_start = std::mem::replace(&mut word_starts, false);
        match c {
            '\'' if single => single = false,
            _ if single => {}
            '\\' => at += 1,
            '\'' if !double => single = true,
            '"' => double = !double,
            '#' if !double && was_start => {
                while text.get(at).is_some_and(|c| *c != '\n') {
                    at += 1;
                }
                word_starts = true;
            }
            '$' if text.get(at + 1) == Some(&'(') => {
                let end = closing(&text, at + 2);
                found.push(text[at + 2..end].iter().collect());
                at = end;
            }
            '`' => {
                let mut inner = String::new();
                at += 1;
                while text.get(at).is_some_and(|c| *c != '`') {
                    if text[at] == '\\' && at + 1 < text.len() {
                        at += 1;
                    }
                    inner.push(text[at]);
                    at += 1;
                }
                found.push(inner);
            }
            c if !double && (c.is_whitespace() || ";|&()".contains(c)) => word_starts = true,
            _ => {}
        }
        at += 1;
    }
    found
}

/// Where the bracket that opened before `at` closes, or the end.
fn closing(text: &[char], mut at: usize) -> usize {
    let (mut single, mut double, mut depth) = (false, false, 1);
    while at < text.len() {
        match text[at] {
            '\'' if single => single = false,
            _ if single => {}
            '\\' => at += 1,
            '\'' if !double => single = true,
            '"' => double = !double,
            '(' if !double => depth += 1,
            ')' if !double => depth -= 1,
            _ => {}
        }
        if depth == 0 {
            break;
        }
        at += 1;
    }
    at.min(text.len())
}

/// How much of what was entered before is kept, for a command over several lines.
const KEPT: usize = 4_000;

/// What the helper typed into a terminal, as far as it can know: a person may type there too.
#[derive(Clone, Default)]
pub struct Typed {
    /// Entered already. A command can go on over several lines.
    before: String,
    line: Vec<char>,
    cursor: usize,
}

impl Typed {
    /// With a text after it. A new line in it is Enter.
    pub fn with(&self, text: &str) -> Self {
        let mut typed = self.clone();
        for c in text.chars() {
            if matches!(c, '\n' | '\r') {
                typed.enter();
            } else {
                typed.line.insert(typed.cursor, c);
                typed.cursor += 1;
            }
        }
        typed
    }

    /// With keys pressed after it. Keys that are not known here change nothing.
    pub fn with_keys(&self, keys: &[String]) -> Self {
        let mut typed = self.clone();
        let keys: Vec<String> = keys.iter().map(|key| key.trim().to_lowercase()).collect();
        let Some((key, held)) = keys.split_last() else {
            return typed;
        };
        let control = held
            .iter()
            .any(|key| key.contains("ctrl") || key.contains("control"));
        let end = typed.line.len();
        match (control, key.as_str()) {
            (_, "return" | "enter" | "kp_enter") | (true, "j" | "m" | "o") => typed.enter(),
            (true, "c" | "d" | "g") => typed = Self::default(),
            (true, "u") => {
                typed.line.clear();
                typed.cursor = 0;
            }
            (true, "k") => typed.line.truncate(typed.cursor),
            (true, "a") | (false, "home") => typed.cursor = 0,
            (true, "e") | (false, "end") => typed.cursor = end,
            (true, "b") | (false, "left" | "arrowleft") => {
                typed.cursor = typed.cursor.saturating_sub(1);
            }
            (true, "f") | (false, "right" | "arrowright") => {
                typed.cursor = (typed.cursor + 1).min(end);
            }
            (true, "h") | (false, "backspace" | "bs" | "back") if typed.cursor > 0 => {
                typed.cursor -= 1;
                typed.line.remove(typed.cursor);
            }
            (false, "delete" | "del" | "forwarddelete") if typed.cursor < end => {
                typed.line.remove(typed.cursor);
            }
            (true, "w") => {
                while typed.cursor > 0 && typed.line[typed.cursor - 1].is_whitespace() {
                    typed.cursor -= 1;
                    typed.line.remove(typed.cursor);
                }
                while typed.cursor > 0 && !typed.line[typed.cursor - 1].is_whitespace() {
                    typed.cursor -= 1;
                    typed.line.remove(typed.cursor);
                }
            }
            // A letter, digit or sign pressed as a key is typed.
            (false, key) if held.is_empty() && key.chars().count() == 1 => return self.with(key),
            (false, "space" | "spacebar" | "") if held.is_empty() => return self.with(" "),
            _ => {}
        }
        typed
    }

    fn enter(&mut self) {
        self.before.extend(self.line.drain(..));
        self.before.push('\n');
        self.cursor = 0;
        if self.before.len() > KEPT {
            let cut = self.before.len() - KEPT;
            let cut = (cut..).find(|at| self.before.is_char_boundary(*at));
            self.before.drain(..cut.unwrap_or_default());
        }
    }

    /// Also by the line alone: a quote that was left open earlier would hide it.
    pub fn is_blocked(&self) -> bool {
        let line: String = self.line.iter().collect();
        let mut lines = self.before.lines();
        is_blocked(&line) || lines.any(is_blocked) || is_blocked(&format!("{}{line}", self.before))
    }
}

#[cfg(test)]
#[path = "shell_tests.rs"]
mod tests;
