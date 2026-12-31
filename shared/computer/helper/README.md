# nadi2-computer-helper

Sees and controls one window of the desktop for the app that started it, says what a person points at, and takes the picture of an area they drag over. It uses the unmodified [axp-cu](https://crates.io/crates/axp-cu) 0.20.0 library. macOS only for now. The Mac app ships it in `Contents/Helpers`, signed with the app, and the licences of its crates in `Contents/Resources/computer-helper-notices.txt`.

It talks over its own stdin and stdout and nothing else: no port, no socket, no file. It ends when stdin closes, and lets go of what it holds first. It starts no other program. Its log on stderr has method names, error codes and times only.

## Messages

One JSON object per line, at most 1 MiB. `v` is the version, 1. Answers can come in another order than the requests.

```
{"v":1,"id":7,"session":2,"method":"type","params":{"target":1,"text":"hello"}}
{"v":1,"id":7,"session":2,"ok":{}}
{"v":1,"id":7,"session":2,"error":{"code":"not_in_front","message":"…"}}
```

While a live window is open, a line without an `id` says that the person did something (see A live window):

```
{"v":1,"session":2,"event":"person","what":"key"}
{"v":1,"session":2,"event":"person","what":"press","by":0}
```

A request with a field that is not known is refused. Bounds are `[x, y, width, height]` in screen points. Those of the target, and of the listed windows that belong to it, are without a clear margin (see the window rule).

| Method | Params | Answer |
| --- | --- | --- |
| `status` | | `protocol`, `helper`, `platform`, `screen_recording`, `accessibility`. Captures nothing and asks the person for nothing. |
| `windows` | | `windows`: `window`, `pid`, `started_ms`, `app`, `title`, `bounds`, `belongs_as` (`menu`, `attached`, `dialog` or null) |
| `open` | `window`, `pid`, `started_ms`, `live`?, `switching`? | `target`, the number every later request names |
| `controls` | `target`, `since`? | `revision`, `full`, `texts`, `left_out`, and `controls`, `truncated` or `added`, `changed`, `removed` (see A web page) |
| `screenshot` | `target`, `window`?, `max_width`, `quality`, `since`? | `frame`, `window`, `unchanged`, `width`, `height`, `jpeg` in base64 |
| `press` | `target`, `control` | |
| `fill` | `target`, `control`, `text` | |
| `pick` | `target`, `control`, `item` | |
| `click` | `target`, `frame`, `x`, `y`, `image`?, `button`, `double` | |
| `scroll` | `target`, `x`, `y`, `clicks` | |
| `type` | `target`, `text` | |
| `hotkey` | `target`, `keys` | |
| `point` | `x`, `y`, `layers`? | `window`, `pid`, `app`, `title`, `bounds`, `elements`, `page` (see Pointing) |
| `area` | `x`, `y`, `width`, `height`, `layers`? | `app`, `pid`, `title`, `page`, `width`, `height`, `png` in base64 (see The picture of an area) |
| `window_at` | `x`, `y`, `layers`? | `window`, `pid`, `started_ms`, `app`, `title`, `bounds`, `spot` (`[x, y]` from the window's corner, or null) |
| `front_window` | | The same, with no `spot` |
| `window_again` | `window`, `pid`, `started_ms` | `title`, `bounds`, `hidden` |
| `forward` | `target` | Once the target is in front |
| `others` | | `windows` as for `windows`, without `belongs_as`: those a live session may go to |
| `switch` | `target`, `window`, `pid`, `started_ms` | `target` |
| `layers` | `layers` | Once clicks are taken to go through these windows of the app |
| `front` | | `remembered`: whether another app was in front, to go back to |
| `restore` | | `restored` |
| `cancel` | | Once nothing runs and nothing is held |
| `close` | | The same, and the target is forgotten |
| `end` | | The same, once the session is gone |

`control` is `id`, `role`, `name` and `bounds` as `controls` gave them. With `image` (`[width, height]`), `x` and `y` are pixels of a picture of that size; without it, screen points.

Codes: `bad_request`, `unsupported_version`, `no_permission`, `no_recording`, `wrong_target`, `window_gone`, `window_changed`, `not_in_front`, `covered`, `outside_window`, `stale`, `not_found`, `ambiguous`, `user_took_over`, `cancelled`, `dropped`, `own_window`, `protected`, `private`, `secret`, `locked`, `blocked`, `not_allowed`, `busy`, `failed`.

Started with `--explain`, the helper also answers `explain` with a `target`: for each window of the target's process its layer, order, bounds, its frame without a clear margin, what Accessibility lists it as, and why it was counted or not. It gives no titles. Only the pilot does this, with its own test windows.

## Sessions

Several parts of the app use one helper, each in a session with a number of its own. A session begins with its first request. Without a `session` it is number 0.

- Each has its own window, trees, pictures, live rules, queue and thread. What waits, stops or is refused in one does not hold up or stop another: `cancel`, `open` and `close` are for their own session only.
- The numbers of targets and pictures are never given twice, so one that gets into the wrong session is refused there.
- `end` ends a session for good. Its number is refused with `not_allowed` from then on.
- One picture is taken at a time. When one hangs, the other sessions are refused theirs with `busy` after two seconds and do the rest.
- A live session is told of the clicks, scrolling and keys of the other sessions as of those of another program, with the helper itself in `by`. `src/together.rs` has all that sessions share.

## One helper takes the pictures

macOS knows a program that takes pictures by its file. Two processes of one file that have both taken one push each other out for as long as both live, and a capture then never ends. So a helper locks its own program file before its first capture and keeps the lock until it ends. The system lets go of it also when the helper is killed.

While another helper holds the lock, `screenshot` and `area` wait up to a second for it to end and are then refused with `busy`. No permission is missing, and everything else works, `status` too. A helper that has captured nothing holds no lock. `src/alone.rs` has the lock.

## The window rule

The target is a window number, a process id and the time that process started. All three are checked before each action and again right before the input. If the check fails, nothing is sent. For a long text the check is repeated before every 20 characters.

- Press, fill and pick go to a control inside the target's own tree, never to "the app in front". The target may be behind another window.
- Click and scroll need the target's app in front and the target, or a window that belongs to it, on top at that place.
- Typing and shortcuts need the keyboard to be in the target or a window that belongs to it.
- None of these brings a window to the front. Only `forward` does. It never brings back a minimized or hidden window, except a live one. Unless the window is live, it first waits up to 3 seconds until no key was pressed for a second, and is refused (`user_took_over`) when the person goes on typing. Each action is checked afterwards as if nothing had been raised.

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

## A web page

axp-cu reads a window level by level and stops at 120 things or about 3,800 bytes, whichever comes first. It also passes over what is more than 12 levels deep and all but the first 128 children of one thing, and does not say so. In a browser, the toolbar and the first links of the page use that up.

So a window with a web page in it (`AXWebArea`) is read by `src/page.rs` instead. All other windows are read by axp-cu as before, and pressing is always axp-cu's.

- The browser's own controls (at most 120) and the page's (at most 280) each have their own room. Pages are read up to 120 levels deep, and as wide as they are.
- What is on the screen comes first, also in a long list that is scrolled down. The rest of the page follows while there is time and room.
- `texts` has the text that is on no control, at most 12,000 characters. A table row is one text with `row`, its cells and the names of its controls between ` | `. Texts have no id and cannot be pressed.
- Reading takes at most a second, and one question to the app a quarter of one. axp-cu's own reading of other windows has no such limit in all.
- Chromium makes up its pages for other programs only once its app is asked for its role, so a browser is asked that first. A page that is still empty is waited for up to 0.7 seconds, once for as long as it stays empty. No setting of the browser is changed.
- The value of a password field, and what is inside one, is never asked for. A thing whose app does not say what it is counts as one. A live window with one is not pictured, also when it has no name.

`texts` and `left_out` are only there when they hold something. `left_out` says what is missing: `depth`, `children`, `total`, `time`, `text`, `unnamed` (controls of the page without a name) and `page` (the browser gave none, or an empty one). `truncated` is true when a control with a name can be missing. For a window without a page, `depth` and `children` are what axp-cu passed over, as far as those controls have a name.

## A live window

`open` with `live` is for Live Assist: a person chose one window, and nothing else may be read, pictured or used until `close`. All the rules above hold, and these come on top. For other targets nothing changes.

**Choosing it.** `window_at` gives the window at a place, below the app's `layers`, and `front_window` the one that has the keyboard. Both read its title and nothing else of it, and take no picture. A sheet or dialog stands for its window when there is exactly one it can belong to. When the window is not certain, they refuse (`ambiguous`). The number, process and start time are compared again at the end. `window_again` looks at a chosen window once more, by its three numbers and nothing else, and says its title now and whether it is hidden. A window its app closed but kept looks hidden to the system; Accessibility does not list it, so it is refused as `ambiguous`, as is one on another desktop that the app does not list.

**Only that window.** While it is open, `open`, `point`, `area`, `window_at`, `front_window`, `front` and `restore` are `not_allowed`, `window_again` answers only about that window, and `windows` lists only the window and what belongs to it. A dialog of the app belongs to it only when the app has no other window, on the screen or hidden. Otherwise nobody can tell whose dialog it is: it is left out of the controls, what it covers is `covered`, and typing into it is `not_in_front`.

**Checked before and after each reading and picture, and before each input:**

| Code | When |
| --- | --- |
| `window_gone`, `window_changed` | It closed or is hidden, or its app was started again |
| `private` | It is a password manager or a private browser window, by the window server's title or the one Accessibility gives |
| `locked` | The screen is locked |
| `protected` | For typing, keys and pictures: a password field has the keyboard, or the system hides the app's keys from others. For pictures also: there is a password field in the window. For `fill`: the control is one. |
| `failed` | For typing and keys: the app does not say what has the keyboard |
| `blocked` | It is a terminal, and the command would destroy the computer |

**Terminals.** `src/shell.rs` has the server's list of commands that are always blocked. What the helper types is kept as one command line, in memory and only for terminals, and looked at with the new text before it is typed, and again before Return. It does not know what the person typed, what was pasted, an earlier command brought back with the arrow keys, or a terminal inside another app.

**To the front.** `forward` raises the window, also a minimized or hidden one, and waits up to a second until it has the keyboard (`not_in_front`).

**Other windows.** `others` and `switch` are `not_allowed` unless `open` had `switching`, which nothing changes until `close`. `others` leaves out the app's own windows, private ones and those above ordinary windows. `switch` opens a window by its three numbers with all the checks of the first one, and brings it to the front; when that is refused, the session stays where it was. It also works after the window closed. What was typed into a terminal is kept for when the session comes back to it.

**Our own windows over it.** The app draws a pointer over the window, in windows that let clicks through. It names them with `layers`, and a click or scroll then goes past them. Only windows of the app that started the helper count, only for this session. Its other windows are `covered` like anybody else's, so a click never reaches the bar or a question. When the system says who would get the click, it has to be the window's app; it may also name our layer, as long as nothing of the system lies there too.

**The person.** From `open` to `close` the helper listens to the mouse and keyboard and tells of `move`, `click`, `scroll` and `key`, each at most every 200 ms. A move counts from 18 points. Besides a `click` or `key` it tells of a `press`, with the process that macOS notes as its maker in `by`: 0 for the mouse or keyboard itself. Whether that is the person is up to the app. It only listens, never looks at which key it was, and leaves out its own input. Nothing stops by itself; that is up to the app. When the system does not let it listen, there is no live window (`no_permission`). It never asks for the permission.

**Where it happened.** `press`, `fill`, `pick`, `click`, `scroll`, `type` and `hotkey` answer with `at`, the point that was used or the middle of the thing, and `bounds`, the control, the field with the keyboard, or the window that was scrolled. Either can be null. Refusals have neither.

## Pointing

`point` says what a person points at in any app, for the app to outline and to ask about. It needs Accessibility, no open target and no Screen Recording, takes no picture and changes nothing. `x` and `y` are screen points.

`elements` is the thing at that place first, then up to 8 parents outwards, without the window. Each has `role`, `name`, `value`, `description` and `bounds`. `page` is the `title` and `url` of the web page around it, or null. The address is given only for https, without its query and fragment. A name, value or description has at most 4,000 characters, a title 200.

**Our own layer.** The app has a clear layer of its own over the screen while it is pointing, so the system would answer with that layer. The helper goes through the list of windows instead, and asks the app of the first one that is not in `layers`. `layers` are window numbers, and only windows of the app that started the helper are looked through. Its other windows are refused as `own_window`. A window above ordinary ones, such as a menu, the Dock or what another app draws over the screen, is `ambiguous` where it shows something, and is looked through where it does not.

What is refused, without any text of the screen in the answer:

| Code | When |
| --- | --- |
| `private` | A password manager, a password prompt, an app without a name, or a private browser window, known by the words in its title. None of its text is read. |
| `protected` | The thing or any of its parents is a password field. None of its text is read. |
| `secret` | Any text that would be given looks like a well-known kind of key |
| `locked` | The screen is locked |
| `failed` | The app took over half a second, or it cannot be known whether the window is private |

An app that does not describe what it shows gives its window and no `elements`.

**When the title is missing.** A browser window is refused unless Accessibility gives its title. The window server's title is not enough: Safari adds "Private Browsing" only to the one Accessibility gives. An app counts as a browser when its name is in the list, or when the place is in a web page. Any other app may have a window without a title, and is refused only when it also describes nothing and Screen Recording is off.

A browser that does not say in a window's title that it is private is not noticed, and nor is one that is not in the list, has no title and is pointed at outside its page. Neither is a password that is shown as ordinary text and has no known shape.

`front` remembers the app in front and `restore` goes back to it, once. It does so only when the app that started the helper is in front: any other app is one the person went to.

`src/point.rs` has these rules.

## The picture of an area

`area` takes a picture of a part of the screen, in whole screen points, for the app to show and to send when the person does. It needs Screen Recording (`no_recording` without it) and Accessibility. The picture is a PNG of at most 1,600 pixels on its longest side. It is not kept, and never written to a file.

Every window that shows in the area is checked, and one that may not be read refuses all of it: `private` and `own_window` as for `point`, and `protected` when an app has a password field there. A window that is wholly behind others does not count. Something above the ordinary windows is `ambiguous` where it shows, asked at nine places. When an app does not say what is in the area within 4 seconds, that is `failed`.

The picture is made from the list of the windows that were checked, over the wallpaper, and only of the area. So the rest of the screen, our own `layers`, the pointer and a window that came up meanwhile are not in it. Afterwards the windows are compared: when one moved, opened, closed or has another title, the picture is dropped (`stale`).

`title` and `page` are given only when the area is over a single window, by the rules of `point`, and `app` and `pid` only when it is over a single app. The page is the one in the middle of the area. Passwords written as ordinary text inside a picture are not looked for.

`src/area.rs` cuts and packs, `Session::area` has the rules.

## Out of date

- A control is read again right before it is used. Its id, role, name and bounds must be what the app saw.
- A window that moved since the check before the input is refused.
- The scale of a picture of a window is worked out from its own size, as the library gives that of the first screen the window touches. One that is more than two points off the size of the window is refused with `failed`, so no click goes by it.
- A click names the screenshot it was chosen on. The window is captured again, and the area around the place must look the same.
- `cancel`, `open`, `close`, a changed window and a person's hand on the mouse drop the actions that wait.

## What it cannot promise

- There is a short gap between the last check and the input, in which another window can come to the front. macOS has no way to send a click to a place only if a certain window is there.
- Except for a live window, noticing a person is a rough check. The mouse is compared with where it was left, right before input. It misses the keyboard, clicks and scrolling without movement, and a mouse that was moved and put back. A program that moves the mouse looks like a person.
- If the helper is killed by force in the middle of a shortcut, a key can stay down.
- Shortcuts that leave the window, such as Command-Tab, are refused from a list. Shortcuts set up by the person are not known.
- While a password field has the keyboard, macOS hides the keys from everyone, so the person's typing there is not noticed. The mouse is.
- Input that another program sends counts as the person's, except that `press` says who made it.

## Work on it

```
cargo fmt --check
cargo clippy --all-targets --features demo -- -D warnings
cargo test --features demo
cargo build --release --locked
```

The tests use a made-up desktop (`src/demo.rs`) and touch no screen, mouse or keyboard. `--features demo` also adds `--demo` to the program, which runs it on that desktop, and `--alone`, which has it lock its file there too; never ship a build with it. The Kotlin side is tested against it with `NADI2_HELPER_DEMO=<that program> ./gradlew :shared:computer:test`.

`src/session.rs` has the rules and knows no system. `src/live_tests.rs` tests those of a live window. For another system, implement `Desktop` (`src/desktop.rs`) beside `src/macos.rs`.
