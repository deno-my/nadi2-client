# Design system

The look of every graphical app comes from one Compose theme and one set of components in `shared/ui`. Screens use them, not raw colours, sizes or Material components.

| Where | What |
| --- | --- |
| `ui/theme/Nadi2Tokens.kt` | Colours (light and dark), brand colours, radii, layout sizes, spacing, motion |
| `ui/theme/Nadi2Type.kt` | The type scale, touch and desktop, in the bundled Inter typeface |
| `ui/theme/Nadi2Dimens.kt` | Component sizes that differ between touch and desktop |
| `ui/theme/Nadi2Theme.kt` | `Nadi2Theme { }`, `Nadi2Theme.colors / type / dimens`, elevation, shapes |
| `ui/theme/BubbleColors.kt` | The colour of your own message bubbles |
| `ui/components/` | Avatars, buttons, fields, lists, bars, messages, composer, controls, settings, sheets and dialogs, states |
| `ui/icons/Nadi2Icons.kt` | Lucide icons as Compose vectors, stroke 1.75 |

## Touch and desktop

`Nadi2Theme(formFactor = ...)` picks one of two sets of type and component sizes: `TOUCH` on Android and iOS (iPad included), `DESKTOP` on macOS, Windows, Linux and the web. The default comes from the platform. The form factor also picks the palette: the phone keeps the merged set below, the computer uses it with a soft grey page (see [The computer's palette](#the-computers-palette)).

Touch: body 17/22, rows 52 tall with 52 avatars, 44-point targets, 51×31 switches, pill buttons 48 tall. Desktop: body 14/20, rows with 36 avatars on a 300-wide sidebar, 32-tall buttons, 32×18 switches, regular text at weight 420.

## Colours: one merged set

The design tokens have a phone palette and a Mac palette. The apps start from one set for both, in light and dark; the computer then swaps in a grey page (below). Each token takes the phone's value unless the Mac's reads better on both:

- **Text greys come from the Mac**: foreground `#111214` / `#F2F3F5`, muted foreground `#5C616A` / `#A4A8B0` and faint `#7C818A` / `#7C808A`. They are solid colours with more contrast than the phone's translucent labels, and the same on every background.
- **Primary is the foreground**: `#111214` on light, `#F2F3F5` on dark, as on the Mac. The phone's pure black and white looked harsher next to the greys.
- **The light background is white** (Mac), and the light selected-row fill is the Mac's `#1112140F`, which still shows on white.
- **Fills, separators, fields and status colours come from the phone**: secondary, accent, input, overlay, the system blues, greens and reds.
- **Your bubble in a group chat is neutral grey**: `#EBEDF1` on light (Mac) and `#5C5C5C` on dark (phone).

| Token | Light | Dark |
| --- | --- | --- |
| background | `#FFFFFF` | `#141414` |
| dialog | `#FFFFFF` | `#1E1E1E` |
| foreground | `#111214` | `#F2F3F5` |
| card | `#EFEFEF` | `#202020` |
| popover | `#FFFFFF` | `#202020` |
| glass fill / stroke (composer) | `#FFFFFF` / `#14141416` | `#2C2C2E` / `#FCFCFC26` |
| primary / on primary | `#111214` / `#FFFFFF` | `#F2F3F5` / `#111214` |
| primary hover / disabled | `#2A2C32` / `#11121426` | `#D6D8DD` / `#F2F3F521` |
| secondary | `#7676801F` | `#7676803D` |
| chat user (groups) / text | `#EBEDF1` / `#111214` | `#5C5C5C` / `#FFFFFF` |
| muted | `#F2F2F1` | `#202020` |
| muted foreground | `#5C616A` | `#A4A8B0` |
| faint foreground | `#7C818A` | `#7C808A` |
| accent | `#78788029` | `#78788052` |
| destructive (text) / fill | `#CE2C31` / `#E5484D` | `#FF9592` / `#E5484D` |
| border | `#14141414` | `#FCFCFC14` |
| input | `#3C3C434A` | `#54545899` |
| ring | `#6C6C70` | `#3B82F6` |
| sidebar | `#F7F7F7` | `#1E1E1E` |
| sidebar accent (selected row) | `#1112140F` | `#2B2B2E` |
| sidebar hover | `#78788029` | `#78788052` |
| card outline (computer groups) | `#14141414` | `#FCFCFC14` |
| link, working status | `#0C64C1` | `#459FFE` |
| menu highlight (computer) | `#0C64C1` | `#0C64C1` |
| success | `#007041` | `#3FA266` |
| warning | `#885A07` | `#DB941E` |
| unread dot | `#006CEB` | `#006CEB` |
| working dot | `#3FA266` | `#3FA266` |
| overlay | `rgba(0,0,0,0.19)` | `rgba(0,0,0,0.28)` |
| page tile / edge / line | `#ECECEE` / `#DADADD` / `#A1A1A6` | `#343434` / `#414141` / `#626262` |

Brand: accent `#3DDC97`, ink `#0B0B0F`, New bot colours `#3EC5A8 #F5A03C #6A6BF5 #9B5CF6 #3B82F6 #F2622A #D9508A`.

## The computer's palette

On a computer (`Nadi2FormFactor.DESKTOP`) `Nadi2Theme` uses `DesktopLightColors` and `DesktopDarkColors`: the set above with these changes, measured from a settings screen we like. Dialogs, menus, popovers and the composer stay white, so they stand out on the grey page.

| Token | Light | Dark |
| --- | --- | --- |
| background (panels) | `#F5F5F6` | `#141414` |
| rail (the window) | `#E8E8EB` | `#0F0F0F` |
| pane divider | `#E5E5E6` | `#262628` |
| card outline (settings and bot profile groups, and the lines between their rows) | `#E9E9EA` | `#2C2C2E` |
| sidebar accent (selected row) | `#EEEEF0` | `#2B2B2E` |
| sidebar hover | `#F1F1F3` | `#232325` |
| muted (the bot's bubble, tracks) | `#EBEBED` | `#202020` |
| chat user (groups) | `#E6E8ED` | `#5C5C5C` |
| page tile | `#EAEAEC` | `#343434` |

The selected segment of a segmented control is `primaryForeground` (white) in light mode, so it stays white on the grey page.

## Your message bubbles

In a chat with one bot, your bubbles take the bot's colour with white text. A light colour is darkened in small OKLCH lightness steps until white text reaches 3:1 contrast, so orange `#FF781C` becomes `#F16B00` and blue `#2A92FE` stays as it is. In a group chat your bubbles are the neutral grey `chatUser`. Bot replies sit on `muted`.

## Radii, spacing, elevation

Radii: 6 marks, 8 controls, 10 insets, 12 rows, 14 cards, 16 grouped settings, 18 bubbles, 20 dialogs, 22 composer, 24 page cards, 28 sheets. Spacing steps: 2, 4, 8, 12, 16, 24, 32. Hairlines are 1 point in `border`. Menus and dialogs cast a soft shadow (24 blur, 8 down, 14% black on light, 45% on dark); the selected segment a small one (2 blur, 1 down, 8%).

## The computer's window

The window is `rail` grey (`#E8E8EB` / `#0F0F0F`). Bots and Settings are each one split panel on it (`SplitPanel`): the left pane (the chat list, or the Settings sections), a 1 point line in `paneDivider` (`#E5E5E6` / `#262628`), and the right pane (the chat, or the section's page). The line can be dragged to resize the left pane from 220 to 420 points, never past 45% of the window; a double-click puts back the default (300 for the chat list, 290 for the sections), and Bots and Settings each remember their width. Collapsing the chat list leaves the right pane filling the panel. A Settings page is left-aligned in its pane (`SettingsPageWidth`): 990 wide, starting 128 from the line, when there is room; as the window narrows the space before it shrinks to 32, then the page shrinks to 480, and a narrower pane scrolls sideways. Its groups are outlined in `cardOutline` with no fill, rows parted by the same line. Panels (the split panel, a Coming soon page, the inspector) are `background` colour (`#F5F5F6` on a computer in light mode), 12 radius, no outline, 8 apart and 8 from the window's right and bottom edges (`Modifier.panel()`, `Nadi2Radius.panel`, `Nadi2Layout.panelGap`). The strip across the top is 44 tall (`WindowStrip`) and the icon bar 52 wide, icons only, each named in a tooltip.

## Avatars

A bot is drawn from its stored avatar value with the web app's rules (`botLook` in `BotLook.kt`), so the same bot looks the same everywhere. `#RRGGBB` is the body its id picks, one of ten (cloud, drop, round, star and others), with its own wobble and eye tilt. `#RRGGBB::shape_N` is one of eight chosen shapes. A photo is shown as it is. A bot whose `avatarSet` is `nadi2` is the Nadi2 tile, unless it has a shape or a photo. A colour from the palette's earlier version shows as today's. The eyes are cut-outs in the page's colour, or ink on a pale body. Group avatars stack two or three members, or show `+N`.

A bot at work moves, with the web app's values (`AvatarMotion.kt`): each shape bobs, stretches, sways or turns in its own way, its outline shifts, and its eyes look around and blink. A resting bot holds still. On a computer it turns toward the pointer while the pointer is over its row in the chat list, and back when it leaves. Nothing moves under Reduce Motion (`LocalReduceMotion`), while the window is hidden, or off screen; the green dot and "Working" still show. The motion is read only while drawing, so it does not compose the row again.

On a computer, Compose draws the whole window for every frame anything asks for, and a moving dot costs about as much as a whole avatar. So what moves while a bot works shares one 30 frames a second clock (`workingFrames`): the avatars and the spinner of a running step. Use it for anything else that moves for long. Compose's endless animations and Material's spinner ask for every frame of the display, and one of them on screen undoes the limit.

## Dates and times

Never write a date or time pattern. `ChatTimeLabels.format` (`ChatTime.kt`) asks the system through `rememberDateTimeFormat`, so the locale, the date order and the 12 or 24 hour setting are the device's. On a Mac the desktop app reads the 12 or 24 hour choice from the system's settings, because Java does not know it, and the packaged app carries `jdk.localedata` for languages other than English.

## Seeing it

`./gradlew :apps:desktop:renderScreenshots` draws every screen and a sheet of every component at iPhone and Mac size, light and dark; see [development.md](development.md).
