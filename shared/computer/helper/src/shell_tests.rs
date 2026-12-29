use super::*;

/// The server's own examples (shell-command-safety.test.ts).
const BLOCKED: [&str; 28] = [
    "rm -rf /",
    "rm -rf /*",
    "(rm -rf /)",
    "bash -c 'rm -rf /'",
    "rm -r -f ~",
    "rm --recursive --no-preserve-root /var",
    "mkfs.ext4 /dev/sda1",
    "dd if=/dev/zero of=/dev/sda bs=1M",
    "dd if=/dev/zero of=/dev/rdisk0 bs=1M",
    "chmod -R 777 /",
    "chmod -R 777 /./",
    "chmod -R 777 /a/..",
    "find / -delete",
    "find /./ -delete",
    "find / -exec rm -rf {} \\;",
    "find /home -exec rm -rf {} +",
    "find / -exec chmod -R 777 {} +",
    "echo \"$(chmod -R 777 /)\"",
    "echo \"$(rm -rf /)\"",
    "echo \"`rm -rf /`\"",
    "env rm -rf /home",
    "env -i PATH=/bin rm -rf /",
    "sudo rm -rf /./",
    "timeout 5 mkfs.ext4 /dev/sda1",
    "command chmod -R 777 /./",
    ":(){ :|:& };:",
    "f(){ f|f& };f",
    "shutdown -h now",
];

#[test]
fn what_the_server_always_blocks_is_blocked() {
    for command in BLOCKED {
        assert!(is_blocked(command), "{command}");
    }
}

#[test]
fn other_ways_to_write_them_are_blocked_too() {
    for command in [
        "ls; sudo -u root rm -fr /Users/",
        "cd / && rm -r '/System'",
        "\"rm\" -rf \"/\"",
        "r\\m -rf /",
        "rm -rf \\\n/",
        "echo x > /dev/disk2",
        "cat x >>/dev/rdisk0",
        "env -S 'rm -rf /' ",
        "sh -lc \"sudo reboot\"",
        "eval rm -rf /",
        "/sbin/halt",
        "FOO=1 nice -n 5 rm -rf ~/",
        "find . -exec rm -rf {} +",
        "echo a | xargs -n1 ; rm -rf $HOME",
        "{ rm -rf /; }",
    ] {
        assert!(is_blocked(command), "{command}");
    }
}

#[test]
fn everyday_commands_are_not() {
    for command in [
        "",
        "ls",
        "git status",
        "rm -rf tmp/",
        "rm -rf /tmp/build",
        "rm /etc/hosts.old",
        "echo ok # $(rm -rf /)",
        "echo 'rm -rf /'",
        "echo rm -rf /",
        "bash -c 'rm -rf tmp'",
        "sudo rm -rf tmp",
        "find . -type f -name '*.tmp' -exec rm -rf {} +",
        "find . -mindepth 1 -exec rm -rf {} +",
        "chmod -R 777 build",
        "dd if=a of=b",
        "make 2>&1 >/dev/null",
        "f(){ ls|wc; };f",
        "\"unfinished",
        "é😀 $(",
        "`",
    ] {
        assert!(!is_blocked(command), "{command}");
    }
}

fn keys(keys: &[&str]) -> Vec<String> {
    keys.iter().map(|key| key.to_string()).collect()
}

#[test]
fn a_command_typed_in_pieces_is_seen_whole() {
    let typed = Typed::default().with("rm -r");
    assert!(!typed.is_blocked());
    assert!(typed.with("f /").is_blocked());
    let one_by_one = "rm -rf /".chars().fold(Typed::default(), |typed, c| {
        let key = if c == ' ' {
            "space".into()
        } else {
            c.to_string()
        };
        typed.with_keys(&[key])
    });
    assert!(one_by_one.is_blocked());
    let over_lines = Typed::default().with("rm -rf \\\n");
    assert!(!over_lines.is_blocked());
    assert!(over_lines.with("/").is_blocked());
}

#[test]
fn what_is_changed_before_enter_counts() {
    let typed = Typed::default().with("rm -rf /tmp");
    assert!(!typed.is_blocked());
    let back = keys(&["backspace"]);
    let shorter = (0..3).fold(typed.clone(), |typed, _| typed.with_keys(&back));
    assert!(shorter.is_blocked());
    let in_front = Typed::default().with("/").with_keys(&keys(&["home"]));
    assert!(in_front.with("rm -rf ").is_blocked());
    let cleared = typed.with_keys(&keys(&["ctrl", "u"])).with("ls");
    assert_eq!(cleared.line.iter().collect::<String>(), "ls");
}

#[test]
fn a_quote_that_was_left_open_hides_nothing() {
    let typed = Typed::default().with("echo 'a\nrm -rf /");
    assert!(typed.is_blocked());
    let entered = Typed::default()
        .with("echo 'a")
        .with_keys(&keys(&["Return"]));
    assert!(entered.with("rm -rf /").is_blocked());
}

#[test]
fn what_was_typed_long_ago_is_let_go() {
    let typed = Typed::default().with(&"é\n".repeat(5_000));
    assert!(typed.before.len() <= KEPT);
}

#[test]
fn terminals_are_known_by_name() {
    assert!(is_terminal(&["com.apple.Terminal".into()]));
    assert!(is_terminal(&[
        "com.googlecode.iterm2".into(),
        "iTerm2".into()
    ]));
    assert!(!is_terminal(&["com.apple.Notes".into(), "Notes".into()]));
}
