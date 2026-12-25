# nadi2-computer-helper

Sees and controls one window of the desktop for the app that started it. It uses the unmodified [axp-cu](https://crates.io/crates/axp-cu) 0.20.0 library. macOS only for now. The Mac app ships it in `Contents/Helpers`, signed with the app, and the licences of its crates in `Contents/Resources/computer-helper-notices.txt`.

It talks over its own stdin and stdout and nothing else: no port, no socket, no file. It ends when stdin closes, and lets go of what it holds first. It starts no other program. Its log on stderr has method names, error codes and times only.

## Messages

One JSON object per line, at most 1 MiB. `v` is the version, 1. Answers can come in another order than the requests.

```
{"v":1,"id":7,"method":"type","params":{"target":1,"text":"hello"}}
{"v":1,"id":7,"ok":{}}
{"v":1,"id":7,"error":{"code":"not_in_front","message":"…"}}
```

A request with a field that is not known is refused. Bounds are `[x, y, width, height]` in screen points. Those of the target, and of the listed windows that belong to it, are without a clear margin (see the window rule).

| Method | Params | Answer |
| --- | --- | --- |
| `status` | | `protocol`, `helper`, `platform`, `screen_recording`, `accessibility`. Captures nothing and asks the person for nothing. |
| `windows` | | `windows`: `window`, `pid`, `started_ms`, `app`, `title`, `bounds`, `belongs_as` (`menu`, `attached`, `dialog` or null) |
| `open` | `window`, `pid`, `started_ms` | `target`, the number every later request names |
| `controls` | `target`, `since`? | `revision`, `full`, and `controls`, `truncated` or `added`, `changed`, `removed` |
| `screenshot` | `target`, `window`?, `max_width`, `quality`, `since`? | `frame`, `window`, `unchanged`, `width`, `height`, `jpeg` in base64 |
| `press` | `target`, `control` | |
| `fill` | `target`, `control`, `text` | |
| `pick` | `target`, `control`, `item` | |
| `click` | `target`, `frame`, `x`, `y`, `image`?, `button`, `double` | |
| `scroll` | `target`, `x`, `y`, `clicks` | |
| `type` | `target`, `text` | |
| `hotkey` | `target`, `keys` | |
| `cancel` | | Once nothing runs and nothing is held |
| `close` | | The same, and the target is forgotten |

`control` is `id`, `role`, `name` and `bounds` as `controls` gave them. With `image` (`[width, height]`), `x` and `y` are pixels of a picture of that size; without it, screen points.

Codes: `bad_request`, `unsupported_version`, `no_permission`, `wrong_target`, `window_gone`, `window_changed`, `not_in_front`, `covered`, `outside_window`, `stale`, `not_found`, `ambiguous`, `user_took_over`, `cancelled`, `dropped`, `failed`.

Started with `--explain`, the helper also answers `explain` with a `target`: for each window of the target's process its layer, order, bounds, its frame without a clear margin, what Accessibility lists it as, and why it was counted or not. It gives no titles. Only the pilot does this, with its own test windows.

## The window rule

The target is a window number, a process id and the time that process started. All three are checked before each action and again right before the input. If the check fails, nothing is sent. For a long text the check is repeated before every 20 characters.

- Press, fill and pick go to a control inside the target's own tree, never to "the app in front". The target may be behind another window.
- Click and scroll need the target's app in front and the target, or a window that belongs to it, on top at that place.
- Typing and shortcuts need the keyboard to be in the target or a window that belongs to it.
- The helper never brings a window to the front.

A window belongs to the target when it is of the same process, is in front of it, and one of these holds:

1. Accessibility lists it as a window that is modal, or a dialog (`dialog`). Any other window of the app does not belong. When it can be two of the listed windows, by place and title, both have to be dialogs.
2. Accessibility does not list it as a window, as with menus, sheets and popovers, and the element at its middle leads up to the target. An element that leads up to the app without passing a window, as in the menu bar, counts while the target is the app's focused window (`menu` or `attached`).

macOS puts a window at level 8 while `NSApp.runModal` runs it, whatever level it had. So the modal dialog of a window that is itself on a higher level ends up behind that window, and does not belong. Ordinary windows are at level 0.

### Which listed window it is

Accessibility gives no window number, so a window on the screen is matched to a listed one by its place, within 1 point, and by its title when several are there.

Some windows are larger for the window server than for Accessibility. An alert of macOS 27 has a clear margin of 75 points on every side. When nothing is listed in the same place, a listed window inside it counts, but only when all of this holds:

- the margin is the same on all four sides, within 1 point, and at most 100 points
- their titles do not contradict each other
- it is the only listed window that fits, and it fits no other window of the app on the screen

If two fit, the window does not belong (`ambiguous`). It still has to be modal or a dialog, of the same process, and in front of the target.

The place Accessibility gives is the one that is used: pictures are cut to it, and a click or scroll in the margin is refused, for the target too. To cover something, a window counts with its margin, because it is not known who gets a click there. A click or scroll is also refused as `ambiguous` when the target itself cannot be matched.

Menus, sheets and popovers are not listed, so a margin around one of them is not noticed.

`src/belonging.rs` has these rules.

When a window cannot be matched to one Accessibility window for certain, the action is refused as `ambiguous`.

## Out of date

- A control is read again right before it is used. Its id, role, name and bounds must be what the app saw.
- A window that moved since the check before the input is refused.
- A click names the screenshot it was chosen on. The window is captured again, and the area around the place must look the same.
- `cancel`, `open`, `close`, a changed window and a person's hand on the mouse drop the actions that wait.

## What it cannot promise

- There is a short gap between the last check and the input, in which another window can come to the front. macOS has no way to send a click to a place only if a certain window is there.
- Noticing a person is a rough check. The mouse is compared with where it was left, right before input. It misses the keyboard, clicks and scrolling without movement, and a mouse that was moved and put back. A program that moves the mouse looks like a person.
- If the helper is killed by force in the middle of a shortcut, a key can stay down.
- Shortcuts that leave the window, such as Command-Tab, are refused from a list. Shortcuts set up by the person are not known.

## Work on it

```
cargo fmt --check
cargo clippy --all-targets --features demo -- -D warnings
cargo test --features demo
cargo build --release --locked
```

The tests use a made-up desktop (`src/demo.rs`) and touch no screen, mouse or keyboard. `--features demo` also adds `--demo` to the program, which runs it on that desktop; never ship a build with it. The Kotlin side is tested against it with `NADI2_HELPER_DEMO=<that program> ./gradlew :shared:computer:test`.

`src/session.rs` has the rules and knows no system. For another system, implement `Desktop` (`src/desktop.rs`) beside `src/macos.rs`.
